package com.skybound.wildhorizons

import android.app.Activity
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import com.skybound.wildhorizons.audio.AudioEngine
import com.skybound.wildhorizons.core.BiomeId
import com.skybound.wildhorizons.core.FlightInputState
import com.skybound.wildhorizons.core.Game
import com.skybound.wildhorizons.core.GameStatus
import com.skybound.wildhorizons.gl.SceneRenderer
import com.skybound.wildhorizons.ui.GameOverlay
import com.skybound.wildhorizons.ui.Screen
import kotlin.math.abs
import kotlin.math.max

// ---------------------------------------------------------------------------
// Native Android shell: GLSurfaceView game surface + Canvas HUD overlay.
// ---------------------------------------------------------------------------

class MainActivity : Activity() {

    private lateinit var game: Game
    private lateinit var renderer: SceneRenderer
    private lateinit var audio: AudioEngine
    private lateinit var surface: GameSurface
    private lateinit var overlay: GameOverlay

    private val input = FlightInputState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enterImmersive()

        game = Game(this)
        audio = AudioEngine()
        audio.configure(game.save.settings.audio)
        renderer = SceneRenderer(game, input, audio)
        overlay = GameOverlay(this)

        surface = GameSurface(this, input)
        surface.setEGLContextClientVersion(3)
        surface.setEGLConfigChooser(8, 8, 8, 0, 16, 0)
        surface.preserveEGLContextOnPause = true
        surface.setRenderer(renderer)
        surface.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY

        overlay.game = game
        game.actionDispatcher = { action -> surface.queueEvent { action() } }
        overlay.onStartRun = { mode, challengeId, biomeName ->
            val biome = biomeName?.let { name ->
                BiomeId.values().firstOrNull { it.name == name }
            }
            game.dispatch {
                game.startRun(mode, challengeId, biome)
                game.refreshTelemetry()
            }
            audio.start()
        }
        overlay.onRequestRigRebuild = {
            game.dispatch { renderer.recreateBirdRig() }
        }
        overlay.onApplySettings = {
            audio.configure(game.save.settings.audio)
        }
        game.onRunEnded = { summary ->
            overlay.showResults(summary)
        }

        val root = FrameLayout(this)
        root.addView(
            surface,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        root.addView(
            overlay,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        setContentView(root)
        keepImmersive()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterImmersive()
    }

    private fun enterImmersive() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun keepImmersive() {
        window.decorView.postDelayed({ enterImmersive() }, 1200)
    }

    override fun onResume() {
        super.onResume()
        surface.onResume()
        if (game.status == GameStatus.PAUSED) game.setPaused(false)
        if (game.status == GameStatus.PLAYING) audio.start()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onPause() {
        super.onPause()
        if (game.status == GameStatus.PLAYING) game.setPaused(true)
        surface.onPause()
        audio.stop()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onDestroy() {
        super.onDestroy()
        audio.stop()
        renderer.releaseAll()
        game.persist()
    }
}

/**
 * GL surface that turns raw touch gestures into flight input:
 * tap = flap, hold = lift, horizontal drag = steer, swipes = evasion bursts,
 * double tap = barrel roll.
 */
class GameSurface(context: android.content.Context, private val input: FlightInputState) :
    GLSurfaceView(context) {

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var steered = 0f
    private var downTime = 0L
    private var lastTapTime = 0L
    private var moved = false
    private var pointerActive = false

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastX = event.x
                steered = 0f
                downTime = System.currentTimeMillis()
                moved = false
                pointerActive = true
                input.holdingLift = true
                input.flapJustPressed = true
                input.airbrakeHeld = false
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!pointerActive) return true
                val dx = event.x - downX
                val dy = event.y - downY
                val width = width.coerceAtLeast(1).toFloat()
                val steer = (dx / (width * 0.22f)).coerceIn(-1f, 1f)
                if (abs(steer - steered) > 0.02f) {
                    input.steerX = steer
                    steered = steer
                }
                if (abs(dx) > dp(18f) || abs(dy) > dp(18f)) moved = true
                lastX = event.x
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (!pointerActive) return true
                pointerActive = false
                input.holdingLift = false
                input.steerX = 0f

                val dx = event.x - downX
                val dy = event.y - downY
                val heldMs = System.currentTimeMillis() - downTime
                val now = System.currentTimeMillis()

                val swipeX = abs(dx) > width * 0.06f
                val swipeY = abs(dy) > height * 0.07f

                if (!moved && heldMs < 220L) {
                    if (now - lastTapTime < 300L) {
                        input.barrelRollJustPressed = true
                    } else {
                        input.flapJustPressed = true
                    }
                    lastTapTime = now
                } else if (swipeX && abs(dx) > abs(dy)) {
                    if (dx < 0f) input.dodgeLeftJustPressed = true
                    else input.dodgeRightJustPressed = true
                } else if (swipeY) {
                    if (dy > 0f) input.diveBurstJustPressed = true
                    else input.climbBurstJustPressed = true
                }
                if (lastX.isNaN()) Unit
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                pointerActive = false
                input.holdingLift = false
                input.steerX = 0f
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean = super.onGenericMotionEvent(event)

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    private fun widthSafe(): Int = max(1, width)
}

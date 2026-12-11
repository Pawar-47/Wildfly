package com.skybound.wildhorizons.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import com.skybound.wildhorizons.core.AbilityId
import com.skybound.wildhorizons.core.Achievement
import com.skybound.wildhorizons.core.AccessibilitySettings
import com.skybound.wildhorizons.core.BirdId
import com.skybound.wildhorizons.core.Catalog
import com.skybound.wildhorizons.core.ChallengeCourse
import com.skybound.wildhorizons.core.Difficulty
import com.skybound.wildhorizons.core.Game
import com.skybound.wildhorizons.core.GameMode
import com.skybound.wildhorizons.core.GameStatus
import com.skybound.wildhorizons.core.GraphicsQuality
import com.skybound.wildhorizons.core.HudTelemetry
import com.skybound.wildhorizons.core.Labels
import com.skybound.wildhorizons.core.Language
import com.skybound.wildhorizons.core.Progression
import com.skybound.wildhorizons.core.RunSummary
import com.skybound.wildhorizons.core.SaveData
import com.skybound.wildhorizons.core.Sound
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// Native HUD + full menu suite drawn on a Canvas overlay above the GL surface.
// ---------------------------------------------------------------------------

enum class Screen {
    TITLE, HUB, MODES, CUSTOMIZE, WORKSHOP, LAB, MAP, GALLERY, ENCYCLOPEDIA,
    MISSIONS, ACHIEVEMENTS, LEADERBOARD, CHALLENGES, SETTINGS, HELP,
    SETTINGS_GRAPHICS, SETTINGS_GAMEPLAY, SETTINGS_CONTROLS, SETTINGS_AUDIO,
    SETTINGS_ACCESS, SETTINGS_LANGUAGE
}

private const val KIND_LABEL = 0
private const val KIND_BUTTON = 1
private const val KIND_TOGGLE = 2
private const val KIND_SLIDER = 3
private const val KIND_SECTION = 4
private const val KIND_SWATCH = 5
private const val KIND_CARD = 6
private const val KIND_CHIP = 7
private const val KIND_BAR = 8

private class Widget(
    val kind: Int,
    val id: String,
    val rect: RectF,
    val label: String,
    val sub: String,
    var value: Float,
    val action: (Float) -> Unit
)

class GameOverlay(context: Context) : View(context) {

    var game: Game? = null
    var onRequestRigRebuild: (() -> Unit)? = null
    var onStartRun: ((GameMode, String?, String?) -> Unit)? = null
    var onApplySettings: (() -> Unit)? = null
    var onHaptic: ((Long) -> Unit)? = null

    private var screen = Screen.TITLE
    private var scroll = 0f
    private var maxScroll = 0f
    private var lastSummary: RunSummary? = null

    private val widgets = ArrayList<Widget>(96)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(150, 0, 0, 0)
    }
    private val rect = RectF()

    private var activeSlider: Widget? = null
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var scrolling = false
    private var downOnWidget = false
    private var widgetOffsetY = 0f

    // HUD button hit areas (built while drawing the HUD)
    private val hudButtons = ArrayList<Widget>(8)

    private val density = resources.displayMetrics.density

    init {
        textPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        paint.style = Paint.Style.FILL
    }

    fun dp(v: Float): Float = v * density

    fun setScreen(s: Screen) {
        screen = s
        scroll = 0f
        invalidate()
    }

    fun currentScreen(): Screen = screen

    fun showResults(summary: RunSummary) {
        lastSummary = summary
        postInvalidate()
    }

    // -----------------------------------------------------------------------
    // Touch
    // -----------------------------------------------------------------------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val g = game ?: return false

        when (g.status) {
            GameStatus.PLAYING -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    for (b in hudButtons) {
                        if (b.rect.contains(event.x, event.y)) {
                            b.action(0f)
                            playClick()
                            return true
                        }
                    }
                }
                return false
            }
            GameStatus.MENU, GameStatus.PAUSED, GameStatus.GAMEOVER -> Unit
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = event.x
                touchDownY = event.y
                scrolling = false
                downOnWidget = false
                val hit = widgetAt(event.x, event.y)
                if (hit != null) {
                    downOnWidget = true
                    if (hit.kind == KIND_SLIDER) {
                        activeSlider = hit
                        hit.action(sliderValue(hit, event.x))
                    }
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val slider = activeSlider
                if (slider != null) {
                    slider.action(sliderValue(slider, event.x))
                    invalidate()
                    return true
                }
                val dy = event.y - touchDownY
                if (!downOnWidget && abs(dy) > dp(8f)) {
                    scroll = (scroll - dy * 0.9f).coerceIn(-maxScroll, 0f)
                    touchDownY = event.y
                    scrolling = true
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                val slider = activeSlider
                activeSlider = null
                if (slider == null && !scrolling) {
                    val hit = widgetAt(event.x, event.y)
                    if (hit != null && hit.kind != KIND_LABEL && hit.kind != KIND_SECTION &&
                        hit.kind != KIND_CARD && hit.kind != KIND_BAR
                    ) {
                        hit.action(hit.value)
                        playClick()
                    }
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                activeSlider = null
                return true
            }
        }
        return true
    }

    private fun playClick() {
        val g = game ?: return
        g.soundQueue.add(Sound.UI_CLICK)
    }

    private fun widgetAt(x: Float, y: Float): Widget? {
        val localY = y - widgetOffsetY
        for (i in widgets.indices.reversed()) {
            val w = widgets[i]
            if (w.rect.contains(x, localY)) return w
        }
        return null
    }

    private fun sliderValue(w: Widget, x: Float): Float {
        val pad = dp(10f)
        val left = w.rect.left + pad
        val right = w.rect.right - pad
        if (right <= left) return w.value
        return ((x - left) / (right - left)).coerceIn(0f, 1f)
    }

    // -----------------------------------------------------------------------
    // Draw entry point
    // -----------------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        activeCanvas = canvas
        val g = game ?: return
        widgets.clear()
        hudButtons.clear()
        widgetOffsetY = 0f

        when (g.status) {
            GameStatus.MENU -> drawMenu(canvas, g)
            GameStatus.PLAYING -> drawHud(canvas, g)
            GameStatus.PAUSED -> {
                drawHud(canvas, g)
                drawPauseDialog(canvas, g)
            }
            GameStatus.GAMEOVER -> {
                drawHud(canvas, g)
                drawResults(canvas, g)
            }
        }
        postInvalidateOnAnimation()
    }

    // -----------------------------------------------------------------------
    // Menus
    // -----------------------------------------------------------------------

    private fun drawMenu(canvas: Canvas, g: Game) {
        val w = width.toFloat()
        val h = height.toFloat()
        paint.color = Color.argb(110, 6, 12, 20)
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.color = Color.argb(90, 20, 40, 60)
        canvas.drawRect(0f, 0f, w, dp(84f), paint)

        if (screen == Screen.TITLE) {
            drawTitle(canvas, g)
            return
        }

        val margin = dp(18f)
        val headerH = dp(64f)
        drawHeader(canvas, g, margin, headerH)

        // readable card behind the scrolling list
        paint.color = Color.argb(140, 8, 18, 28)
        canvas.drawRoundRect(
            RectF(dp(8f), headerH + dp(4f), w - dp(8f), h - dp(6f)),
            dp(16f), dp(16f), paint
        )

        widgetOffsetY = headerH + scroll
        canvas.save()
        canvas.translate(0f, headerH + scroll)
        var y = dp(8f)
        y = when (screen) {
            Screen.HUB -> hubScreen(canvas, g, margin, y, w)
            Screen.MODES -> modesScreen(canvas, g, margin, y, w)
            Screen.CUSTOMIZE -> customizeScreen(canvas, g, margin, y, w)
            Screen.WORKSHOP -> workshopScreen(canvas, g, margin, y, w)
            Screen.LAB -> labScreen(canvas, g, margin, y, w)
            Screen.MAP -> mapScreen(canvas, g, margin, y, w)
            Screen.GALLERY -> galleryScreen(canvas, g, margin, y, w)
            Screen.ENCYCLOPEDIA -> encyclopediaScreen(canvas, g, margin, y, w)
            Screen.MISSIONS -> missionsScreen(canvas, g, margin, y, w)
            Screen.ACHIEVEMENTS -> achievementsScreen(canvas, g, margin, y, w)
            Screen.LEADERBOARD -> leaderboardScreen(canvas, g, margin, y, w)
            Screen.CHALLENGES -> challengesScreen(canvas, g, margin, y, w)
            Screen.SETTINGS -> settingsScreen(canvas, g, margin, y, w)
            Screen.SETTINGS_GRAPHICS -> graphicsScreen(canvas, g, margin, y, w)
            Screen.SETTINGS_GAMEPLAY -> gameplayScreen(canvas, g, margin, y, w)
            Screen.SETTINGS_CONTROLS -> controlsScreen(canvas, g, margin, y, w)
            Screen.SETTINGS_AUDIO -> audioScreen(canvas, g, margin, y, w)
            Screen.SETTINGS_ACCESS -> accessScreen(canvas, g, margin, y, w)
            Screen.SETTINGS_LANGUAGE -> languageScreen(canvas, g, margin, y, w)
            Screen.HELP -> helpScreen(canvas, g, margin, y, w)
            else -> y
        }
        canvas.restore()

        maxScroll = max(0f, y - h + dp(24f))
        if (scroll < -maxScroll) scroll = -maxScroll
    }

    private fun drawHeader(canvas: Canvas, g: Game, margin: Float, headerH: Float) {
        paint.color = Color.argb(190, 8, 18, 28)
        rect.set(0f, 0f, width.toFloat(), headerH)
        canvas.drawRect(rect, paint)

        val backRect = RectF(margin, dp(14f), margin + dp(84f), headerH - dp(14f))
        fillRound(canvas, backRect, Color.argb(220, 30, 55, 75), dp(12f))
        text("Back", backRect.centerX(), backRect.centerY(), 14f, Color.WHITE, Paint.Align.CENTER)
        widgets.add(Widget(KIND_BUTTON, "back", backRect, "Back", "", 0f) { goBack() })

        val titleText = screenTitle(g)
        text(titleText, margin + dp(100f), dp(26f), 18f, 0xf2f7ff.toInt(), Paint.Align.LEFT)
        text(
            "Feathers ${g.save.feathers}   Crystals ${g.save.crystals}",
            margin + dp(100f), dp(46f), 12f, 0x9fd0e6.toInt(), Paint.Align.LEFT
        )
    }

    private fun screenTitle(g: Game): String = when (screen) {
        Screen.HUB -> Labels.of(g.save.settings.language)[1]
        Screen.MODES -> "Select Flight Mode"
        Screen.CUSTOMIZE -> "Aviary Customize"
        Screen.WORKSHOP -> "Ability Workshop"
        Screen.LAB -> "Flight Lab"
        Screen.MAP -> Labels.of(g.save.settings.language)[2]
        Screen.GALLERY -> "Collection Gallery"
        Screen.ENCYCLOPEDIA -> "Predator Encyclopedia"
        Screen.MISSIONS -> Labels.of(g.save.settings.language)[3]
        Screen.ACHIEVEMENTS -> "Achievements"
        Screen.LEADERBOARD -> "Sky Leaderboard"
        Screen.CHALLENGES -> "Challenge Courses"
        Screen.SETTINGS -> Labels.of(g.save.settings.language)[4]
        Screen.SETTINGS_GRAPHICS -> "Graphics"
        Screen.SETTINGS_GAMEPLAY -> "Gameplay"
        Screen.SETTINGS_CONTROLS -> "Controls"
        Screen.SETTINGS_AUDIO -> "Audio"
        Screen.SETTINGS_ACCESS -> "Accessibility"
        Screen.SETTINGS_LANGUAGE -> "Language"
        Screen.HELP -> "How to Fly"
        else -> "SKYBOUND"
    }

    private fun drawTitle(canvas: Canvas, g: Game) {
        val w = width.toFloat()
        val h = height.toFloat()
        text("SKYBOUND", w / 2f, h * 0.26f, 46f, 0xf7f2e8.toInt(), Paint.Align.CENTER)
        text(
            "WILD HORIZONS", w / 2f, h * 0.26f + dp(34f), 18f,
            0xf0b452.toInt(), Paint.Align.CENTER
        )
        text(
            "Free 360° flight across seven wild biomes",
            w / 2f, h * 0.26f + dp(60f), 12f, 0xbcd6e6.toInt(), Paint.Align.CENTER
        )

        val cw = min(w * 0.72f, dp(420f))
        val cx = (w - cw) / 2f
        var y = h * 0.45f
        val labels = Labels.of(g.save.settings.language)

        y = button(canvas, cx, y, cw, labels[0], "Start a run right away", "start") {
            openModeSelect(g)
        } + dp(10f)
        y = button(canvas, cx, y, cw, labels[1], "Customize, upgrade & collect", "hub") {
            screen = Screen.HUB
        } + dp(10f)
        y = button(canvas, cx, y, cw, labels[2], "Biomes, challenges & records", "map") {
            screen = Screen.MAP
        } + dp(10f)
        y = button(canvas, cx, y, cw, labels[4], "Graphics, audio, controls", "settings") {
            screen = Screen.SETTINGS
        } + dp(10f)

        text(
            "${g.save.selectedBird.name}  ·  Best ${g.save.bestScore}  ·  ${g.save.totalFlights} flights",
            w / 2f, h - dp(22f), 12f, 0x8fb3c6.toInt(), Paint.Align.CENTER
        )
    }

    private fun openModeSelect(g: Game) {
        screen = Screen.MODES
    }

    private fun goBack() {
        screen = when (screen) {
            Screen.HUB, Screen.MODES -> Screen.TITLE
            Screen.CUSTOMIZE, Screen.WORKSHOP, Screen.LAB, Screen.MAP, Screen.GALLERY,
            Screen.ENCYCLOPEDIA, Screen.MISSIONS, Screen.ACHIEVEMENTS,
            Screen.LEADERBOARD, Screen.CHALLENGES, Screen.SETTINGS, Screen.HELP -> Screen.HUB
            Screen.SETTINGS_GRAPHICS, Screen.SETTINGS_GAMEPLAY, Screen.SETTINGS_CONTROLS,
            Screen.SETTINGS_AUDIO, Screen.SETTINGS_ACCESS, Screen.SETTINGS_LANGUAGE ->
                Screen.SETTINGS
            else -> Screen.TITLE
        }
        scroll = 0f
    }

    private fun hubScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        val save = g.save
        var y = startY
        val cardW = w - margin * 2f
        val bird = Catalog.bird(save.selectedBird)

        paint.color = Color.argb(190, 16, 34, 48)
        rect.set(margin, y, margin + cardW, y + dp(96f))
        canvas.drawRoundRect(rect, dp(16f), dp(16f), paint)
        text(bird.name, margin + dp(16f), y + dp(28f), 20f, bird.primary, Paint.Align.LEFT)
        text(bird.title, margin + dp(16f), y + dp(48f), 13f, 0xcfe4ee.toInt(), Paint.Align.LEFT)
        text(
            "HP ${bird.maxHealth.toInt()}  STA ${bird.maxStamina.toInt()}  SPD ${bird.baseSpeed.toInt()}",
            margin + dp(16f), y + dp(70f), 12f, 0x9fd0e6.toInt(), Paint.Align.LEFT
        )
        text(bird.signatureBonus, margin + dp(16f), y + dp(88f), 11f, 0xf0c977.toInt(), Paint.Align.LEFT)
        y += dp(108f)

        y = button(canvas, margin, y, cardW, "Take Flight", "Choose a flight mode", "flight") {
            screen = Screen.MODES
        } + dp(10f)

        val halfW = (cardW - dp(10f)) / 2f
        val row1 = y
        button(canvas, margin, row1, halfW, "Customize", "Colours & trails", "custom") {
            screen = Screen.CUSTOMIZE
        }
        button(canvas, margin + halfW + dp(10f), row1, halfW, "Workshop", "Unlock abilities", "work") {
            screen = Screen.WORKSHOP
        }
        y = row1 + dp(58f) + dp(10f)

        val row2 = y
        button(canvas, margin, row2, halfW, "Flight Lab", "Species stats", "lab") {
            screen = Screen.LAB
        }
        button(canvas, margin + halfW + dp(10f), row2, halfW, "Gallery", "Accessories & trails", "gal") {
            screen = Screen.GALLERY
        }
        y = row2 + dp(58f) + dp(10f)

        val row3 = y
        button(canvas, margin, row3, halfW, "Missions", "Daily & weekly", "miss") {
            screen = Screen.MISSIONS
        }
        button(canvas, margin + halfW + dp(10f), row3, halfW, "Achievements", "Feather rewards", "ach") {
            screen = Screen.ACHIEVEMENTS
        }
        y = row3 + dp(58f) + dp(10f)

        val row4 = y
        button(canvas, margin, row4, halfW, "Encyclopedia", "Predators & bosses", "enc") {
            screen = Screen.ENCYCLOPEDIA
        }
        button(canvas, margin + halfW + dp(10f), row4, halfW, "Leaderboard", "Best flights", "lead") {
            screen = Screen.LEADERBOARD
        }
        y = row4 + dp(58f) + dp(10f)

        val row5 = y
        button(canvas, margin, row5, halfW, "Challenges", "Timed objective runs", "chal") {
            screen = Screen.CHALLENGES
        }
        button(canvas, margin + halfW + dp(10f), row5, halfW, "How to Fly", "Controls & tips", "help") {
            screen = Screen.HELP
        }
        y = row5 + dp(58f) + dp(10f)

        y = button(canvas, margin, y, cardW, Labels.of(g.save.settings.language)[4],
            "Graphics, gameplay, audio, language", "set") {
            screen = Screen.SETTINGS
        } + dp(10f)

        return y
    }

    private fun modesScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val cardW = w - margin * 2f
        val modes = listOf(
            GameMode.ENDLESS to "5.0 km horizon run — score as far as you can",
            GameMode.GAUNTLET to "42s clock, thread caves for +8s checkpoints",
            GameMode.HUNT to "Predators hunt you — repel the apex",
            GameMode.ZEN to "No predators, pure free flight",
            GameMode.ADVENTURE to "Start in a chosen biome, 3.5 km run"
        )
        for ((mode, sub) in modes) {
            y = button(canvas, margin, y, cardW, mode.label, sub, "mode_${mode.key}") {
                launch(mode, null, null)
            } + dp(8f)
        }
        y = button(canvas, margin, y, cardW, "Challenge Courses",
            "Timed distance & dodge objectives", "ch") {
            screen = Screen.CHALLENGES
        } + dp(8f)

        text("Adventure start biome", margin, y + dp(12f), 12f, 0x9fd0e6.toInt(), Paint.Align.LEFT)
        y += dp(22f)
        for (biome in Catalog.BIOMES) {
            val discovered = g.save.discoveredBiomes.contains(biome.id)
            val unlocked = g.save.totalDistance >= biome.unlockDistance
            if (!discovered && !unlocked) continue
            y = button(canvas, margin, y, cardW, biome.name,
                "Start an Adventure run in this biome", "adv_${biome.id.name}") {
                g.dispatch { g.startRun(GameMode.ADVENTURE, null, biome.id) }
                lastSummary = null
            } + dp(6f)
        }
        return y
    }

    private fun launch(mode: GameMode, challengeId: String?, biomeId: BirdId?) {
        val call = onStartRun ?: return
        call(mode, challengeId, biomeId?.name)
    }

    private fun customizeScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val save = g.save
        val cardW = w - margin * 2f
        val custom = save.customizationFor(save.selectedBird)

        text("Species", margin, y + dp(14f), 13f, 0x9fd0e6.toInt(), Paint.Align.LEFT)
        y += dp(20f)
        val chipW = (cardW - dp(8f) * 2f) / 3f
        var cx = margin
        var row = 0
        for (bird in Catalog.BIRDS) {
            val owned = save.unlockedBirds.contains(bird.id)
            val selected = save.selectedBird == bird.id
            val label = if (owned) bird.name.substringBefore(" ") else "${bird.name.substringBefore(" ")} 🔒"
            chip(canvas, cx, y, chipW, dp(38f), label, bird.primary, selected, "bird_${bird.id.name}") {
                if (owned) {
                    save.selectedBird = bird.id
                    g.flightController.configure(
                        Catalog.bird(bird.id),
                        save.settings.gameplay.flightSensitivity,
                        save.settings.gameplay.autoLevelAssist
                    )
                    onRequestRigRebuild?.invoke()
                    g.persist()
                } else {
                    val res = Progression.unlockOrSelectBird(save, bird.id)
                    if (res.ok) onRequestRigRebuild?.invoke()
                    g.persist()
                }
            }
            row++
            if (row % 3 == 0) {
                y += dp(46f)
                cx = margin
            } else {
                cx += chipW + dp(8f)
            }
        }
        if (row % 3 != 0) y += dp(46f)
        y += dp(6f)

        y = colorRow(canvas, margin, y, cardW, "Primary plumage", custom.primary) { c ->
            custom.primary = c
            onRequestRigRebuild?.invoke()
            g.persist()
        }
        y = colorRow(canvas, margin, y, cardW, "Secondary plumage", custom.secondary) { c ->
            custom.secondary = c
            onRequestRigRebuild?.invoke()
            g.persist()
        }
        y = colorRow(canvas, margin, y, cardW, "Accent & tips", custom.accent) { c ->
            custom.accent = c
            onRequestRigRebuild?.invoke()
            g.persist()
        }

        text("Accessories", margin, y + dp(12f), 13f, 0x9fd0e6.toInt(), Paint.Align.LEFT)
        y += dp(24f)
        for (acc in Catalog.ACCESSORIES) {
            val owned = save.unlockedAccessories.contains(acc.id)
            val selected = custom.accessoryId == acc.id
            y = button(canvas, margin, y, cardW,
                if (selected) "● ${acc.name}" else acc.name,
                if (owned) acc.description else "${acc.costFeathers} feathers — ${acc.description}",
                "acc_${acc.id}"
            ) {
                val res = Progression.unlockOrEquipAccessory(save, save.selectedBird, acc.id)
                if (res.ok) onRequestRigRebuild?.invoke()
                g.persist()
            } + dp(6f)
        }

        text("Trails", margin, y + dp(12f), 13f, 0x9fd0e6.toInt(), Paint.Align.LEFT)
        y += dp(24f)
        for (trail in Catalog.TRAILS) {
            val owned = save.unlockedTrails.contains(trail.id)
            val selected = custom.trailId == trail.id
            y = button(canvas, margin, y, cardW,
                if (selected) "● ${trail.name}" else trail.name,
                if (owned) trail.description else "${trail.costFeathers} feathers — ${trail.description}",
                "trail_${trail.id}"
            ) {
                val res = Progression.unlockOrEquipTrail(save, save.selectedBird, trail.id)
                if (res.ok) onRequestRigRebuild?.invoke()
                g.persist()
            } + dp(6f)
        }
        return y
    }

    private fun colorRow(
        canvas: Canvas, x: Float, y: Float, w: Float,
        label: String, current: Int, onPick: (Int) -> Unit
    ): Float {
        text(label, x, y + dp(12f), 12f, 0x9fd0e6.toInt(), Paint.Align.LEFT)
        val palette = intArrayOf(
            0xef4444, 0xf97316, 0xfacc15, 0x22c55e, 0x06b6d4, 0x3b82f6,
            0xa78bfa, 0xf472b6, 0xf8fafc, 0x94a3b8, 0x475569, 0x1f2937
        )
        val size = dp(30f)
        val gap = dp(6f)
        var cx = x
        val cy = y + dp(22f)
        for (c in palette) {
            ticks(canvas, cx, cy, size, c, current == c) {
                onPick(c)
            }
            cx += size + gap
        }
        return cy + size + dp(10f)
    }

    private fun workshopScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val save = g.save
        val cardW = w - margin * 2f

        for (spec in Catalog.ABILITIES) {
            val level = save.abilityLevels[spec.id] ?: 0
            val unlocked = save.unlockedAbilities.contains(spec.id)
            val equipped = save.equippedDefensive == spec.id || save.equippedOffensive == spec.id
            val title = if (unlocked) "${spec.name}  Lv $level" else "${spec.name}  (locked)"
            val sub = if (unlocked)
                "${if (spec.defensive) "defensive" else "offensive"} · " +
                    "${spec.cooldownSec.toInt()}s cd · ${spec.staminaCost.toInt()} stamina" +
                    (if (equipped) " · EQUIPPED" else "")
            else "Unlock: ${spec.unlockCostFeathers} feathers"
            y = button(canvas, margin, y, cardW, title, sub, "ab_${spec.id.name}") {
                if (!unlocked) {
                    val res = Progression.unlockOrUpgradeAbility(save, spec.id)
                    if (res.ok) g.soundQueue.add(Sound.COLLECT)
                } else if (level < 5) {
                    val res = Progression.unlockOrUpgradeAbility(save, spec.id)
                    if (res.ok) g.soundQueue.add(Sound.COLLECT)
                } else {
                    Progression.equipAbility(save, spec.id)
                }
                g.persist()
            } + dp(6f)
        }
        return y
    }

    private fun labScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val cardW = w - margin * 2f
        val save = g.save
        val bird = Catalog.bird(save.selectedBird)
        paint.color = Color.argb(180, 16, 34, 48)
        rect.set(margin, y, margin + cardW, y + dp(150f))
        canvas.drawRoundRect(rect, dp(14f), dp(14f), paint)
        text(bird.name, margin + dp(14f), y + dp(26f), 19f, bird.primary, Paint.Align.LEFT)
        text(bird.description, margin + dp(14f), y + dp(48f), 11f, 0xcfe4ee.toInt(), Paint.Align.LEFT)
        text("Base speed  ${bird.baseSpeed}", margin + dp(14f), y + dp(74f), 12f, 0x9fd0e6.toInt(), Paint.Align.LEFT)
        text("Agility  ${bird.agility}", margin + dp(14f), y + dp(92f), 12f, 0x9fd0e6.toInt(), Paint.Align.LEFT)
        text("Lift power  ${bird.liftPower}", margin + dp(14f), y + dp(110f), 12f, 0x9fd0e6.toInt(), Paint.Align.LEFT)
        text("Signature: ${bird.signatureBonus}", margin + dp(14f), y + dp(132f), 11f, 0xf0c977.toInt(), Paint.Align.LEFT)
        y += dp(162f)

        text("Skill upgrades", margin, y + dp(12f), 13f, 0x9fd0e6.toInt(), Paint.Align.LEFT)
        y += dp(22f)
        y = button(canvas, margin, y, cardW, "Reset flight progress",
            "Clears saves, unlocks and records", "reset") {
            g.save.let { s ->
                s.feathers = 95; s.crystals = 2; s.bestScore = 0; s.totalFlights = 0
            }
            g.persist()
        } + dp(8f)
        return y
    }

    private fun mapScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val cardW = w - margin * 2f
        val save = g.save
        text("Seven biomes across the continent — distance unlocks each one.",
            margin, y + dp(12f), 11f, 0xcfe4ee.toInt(), Paint.Align.LEFT)
        y += dp(24f)

        for (biome in Catalog.BIOMES) {
            val found = save.discoveredBiomes.contains(biome.id)
            val locked = save.totalDistance < biome.unlockDistance
            paint.color = Color.argb(180, 16, 34, 48)
            rect.set(margin, y, margin + cardW, y + dp(78f))
            canvas.drawRoundRect(rect, dp(12f), dp(12f), paint)
            paint.color = opaque(biome.groundPrimary)
            canvas.drawRect(margin, y, margin + dp(6f), y + dp(78f), paint)
            text(
                (if (found) biome.name else "Uncharted") + (if (locked) "  🔒 ${biome.unlockDistance}m" else ""),
                margin + dp(16f), y + dp(22f), 15f, if (found) biome.foliage else 0x9fb6c4.toInt(),
                Paint.Align.LEFT
            )
            text(biome.subtitle, margin + dp(16f), y + dp(40f), 11f, 0xbcd6e6.toInt(), Paint.Align.LEFT)
            text(biome.hazardNote, margin + dp(16f), y + dp(58f), 10f, 0xe8b07a.toInt(), Paint.Align.LEFT)
            text(
                "${biome.musicMood} · ${biome.weatherPool.joinToString(", ")}",
                margin + dp(16f), y + dp(72f), 10f, 0x8fb3c6.toInt(), Paint.Align.LEFT
            )
            widgets.add(Widget(KIND_CARD, "biome_${biome.id.name}", RectF(
                margin, y, margin + cardW, y + dp(78f)), biome.name, "", 0f) {})
            y += dp(86f)
        }
        return y
    }

    private fun galleryScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val cardW = w - margin * 2f
        val save = g.save
        text("Accessories", margin, y + dp(14f), 13f, 0x9fd0e6.toInt(), Paint.Align.LEFT)
        y += dp(24f)
        for (acc in Catalog.ACCESSORIES) {
            val owned = save.unlockedAccessories.contains(acc.id)
            swatchCard(canvas, margin, y, cardW, acc.name, acc.description, acc.color, owned)
            y += dp(58f)
        }
        text("Trails", margin, y + dp(14f), 13f, 0x9fd0e6.toInt(), Paint.Align.LEFT)
        y += dp(24f)
        for (trail in Catalog.TRAILS) {
            val owned = save.unlockedTrails.contains(trail.id)
            swatchCard(canvas, margin, y, cardW, trail.name, trail.description, trail.color, owned)
            y += dp(58f)
        }
        return y
    }

    private fun swatchCard(
        canvas: Canvas, x: Float, y: Float, w: Float,
        title: String, sub: String, color: Int, owned: Boolean
    ) {
        paint.color = Color.argb(180, 16, 34, 48)
        rect.set(x, y, x + w, y + dp(50f))
        canvas.drawRoundRect(rect, dp(12f), dp(12f), paint)
        paint.color = if (owned) opaque(color) else Color.argb(120, 90, 110, 125)
        canvas.drawRoundRect(RectF(x + dp(8f), y + dp(8f), x + dp(44f), y + dp(42f)), dp(10f), dp(10f), paint)
        text(title + if (owned) "" else "  (locked)", x + dp(54f), y + dp(22f), 14f,
            if (owned) 0xf2f7ff.toInt() else 0x9fb6c4.toInt(), Paint.Align.LEFT)
        text(sub, x + dp(54f), y + dp(38f), 10f, 0xbcd6e6.toInt(), Paint.Align.LEFT)
    }

    private fun encyclopediaScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val cardW = w - margin * 2f
        val save = g.save
        for (spec in Catalog.PREDATORS) {
            val stats = save.predatorEncounters[spec.id]
            val seen = stats?.get(0) ?: 0
            val defeated = stats?.get(1) ?: 0
            val dodged = stats?.get(2) ?: 0
            paint.color = Color.argb(190, 16, 34, 48)
            rect.set(margin, y, margin + cardW, y + dp(spec.let { 104f }))
            canvas.drawRoundRect(rect, dp(12f), dp(12f), paint)
            paint.color = opaque(spec.primary)
            canvas.drawRect(margin, y, margin + dp(6f), y + dp(104f), paint)
            text(
                (if (spec.isBoss) "BOSS · " else "") + spec.name,
                margin + dp(16f), y + dp(22f), 14f, spec.accent, Paint.Align.LEFT
            )
            text(spec.description, margin + dp(16f), y + dp(40f), 10f, 0xbcd6e6.toInt(), Paint.Align.LEFT)
            text("Strong: ${spec.strengths}", margin + dp(16f), y + dp(58f), 10f, 0x9fd0e6.toInt(), Paint.Align.LEFT)
            text("Weak: ${spec.weaknesses}", margin + dp(16f), y + dp(74f), 10f, 0xe8b07a.toInt(), Paint.Align.LEFT)
            text(
                "HP ${spec.maxHp.toInt()} · DMG ${spec.damage.toInt()} · seen $seen · repelled $defeated · dodged $dodged",
                margin + dp(16f), y + dp(92f), 10f, 0x8fb3c6.toInt(), Paint.Align.LEFT
            )
            y += dp(112f)
        }
        return y
    }

    private fun missionsScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val cardW = w - margin * 2f
        val save = g.save
        for (m in save.missions) {
            val ready = m.progress >= m.target && !m.claimed
            paint.color = Color.argb(190, 16, 34, 48)
            rect.set(margin, y, margin + cardW, y + dp(86f))
            canvas.drawRoundRect(rect, dp(12f), dp(12f), paint)
            text("${m.title}  ·  ${m.period}", margin + dp(14f), y + dp(22f), 14f,
                0xf2f7ff.toInt(), Paint.Align.LEFT)
            text(m.description, margin + dp(14f), y + dp(40f), 10f, 0xbcd6e6.toInt(), Paint.Align.LEFT)
            val frac = (m.progress.toFloat() / max(1, m.target)).coerceIn(0f, 1f)
            bar(canvas, margin + dp(14f), y + dp(50f), cardW - dp(28f), dp(8f), frac, 0x38bdf8)
            text("${min(m.progress, m.target)} / ${m.target}", margin + dp(14f), y + dp(74f), 10f,
                0x9fd0e6.toInt(), Paint.Align.LEFT)
            text(
                if (m.claimed) "Claimed"
                else if (ready) "Tap to claim +${m.rewardFeathers} feathers"
                else "+${m.rewardFeathers}F  +${m.rewardCrystals}C",
                margin + dp(14f) + cardW * 0.45f, y + dp(74f), 10f,
                if (ready) 0x4ade80.toInt() else 0xf0c977.toInt(), Paint.Align.LEFT
            )
            widgets.add(Widget(KIND_CARD, "mission_${m.id}",
                RectF(margin, y, margin + cardW, y + dp(86f)), m.title, "", 0f) {
                if (Progression.claimMission(save, m.id)) {
                    g.soundQueue.add(Sound.COLLECT)
                    g.persist()
                }
            })
            y += dp(94f)
        }
        return y
    }

    private fun achievementsScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val cardW = w - margin * 2f
        for (a in g.save.achievements) {
            paint.color = Color.argb(190, 16, 34, 48)
            rect.set(margin, y, margin + cardW, y + dp(66f))
            canvas.drawRoundRect(rect, dp(12f), dp(12f), paint)
            text(
                (if (a.unlocked) "★ " else "☆ ") + a.title,
                margin + dp(14f), y + dp(22f), 14f,
                if (a.unlocked) 0xfacc15.toInt() else 0xdfe9f0.toInt(), Paint.Align.LEFT
            )
            text(a.description, margin + dp(14f), y + dp(40f), 10f, 0xbcd6e6.toInt(), Paint.Align.LEFT)
            text("+${a.rewardFeathers} feathers", margin + dp(14f), y + dp(56f), 10f,
                0xf0c977.toInt(), Paint.Align.LEFT)
            y += dp(74f)
        }
        return y
    }

    private fun leaderboardScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val cardW = w - margin * 2f
        val entries = g.save.leaderboard.sortedByDescending { it.score }
        if (entries.isEmpty()) {
            text("No flights yet — take to the sky!", margin, y + dp(20f), 13f,
                0xbcd6e6.toInt(), Paint.Align.LEFT)
            return y + dp(40f)
        }
        for ((index, e) in entries.withIndex()) {
            paint.color = Color.argb(190, 16, 34, 48)
            rect.set(margin, y, margin + cardW, y + dp(52f))
            canvas.drawRoundRect(rect, dp(10f), dp(10f), paint)
            text("${index + 1}", margin + dp(14f), y + dp(32f), 18f,
                if (index == 0) 0xfacc15.toInt() else 0x9fd0e6.toInt(), Paint.Align.LEFT)
            text(e.pilot, margin + dp(52f), y + dp(22f), 14f, 0xf2f7ff.toInt(), Paint.Align.LEFT)
            text(
                "${Catalog.bird(e.birdId).name} · ${e.mode.label} · ${e.distance}m",
                margin + dp(52f), y + dp(40f), 10f, 0xbcd6e6.toInt(), Paint.Align.LEFT
            )
            text("${e.score}", margin + cardW - dp(14f), y + dp(32f), 17f, 0x4ade80.toInt(),
                Paint.Align.RIGHT)
            y += dp(60f)
        }
        return y
    }

    private fun challengesScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val cardW = w - margin * 2f
        for (c in Catalog.CHALLENGES) {
            val done = g.save.completedChallenges.contains(c.id)
            paint.color = Color.argb(190, 16, 34, 48)
            rect.set(margin, y, margin + cardW, y + dp(104f))
            canvas.drawRoundRect(rect, dp(12f), dp(12f), paint)
            text((if (done) "✓ " else "") + c.title, margin + dp(14f), y + dp(22f), 15f,
                if (done) 0x4ade80.toInt() else 0xf2f7ff.toInt(), Paint.Align.LEFT)
            text(c.objectiveLabel, margin + dp(14f), y + dp(42f), 11f, 0xf0c977.toInt(), Paint.Align.LEFT)
            text(c.description, margin + dp(14f), y + dp(60f), 10f, 0xbcd6e6.toInt(), Paint.Align.LEFT)
            text(
                "${c.timeLimitSec.toInt()}s limit · +${c.rewardFeathers}F +${c.rewardCrystals}C · ${Catalog.biome(c.biomeId).name}",
                margin + dp(14f), y + dp(78f), 10f, 0x9fd0e6.toInt(), Paint.Align.LEFT
            )
            text("Tap to launch", margin + dp(14f), y + dp(96f), 10f, 0x38bdf8.toInt(), Paint.Align.LEFT)
            widgets.add(Widget(KIND_CARD, "chal_${c.id}",
                RectF(margin, y, margin + cardW, y + dp(104f)), c.title, "", 0f) {
                launch(GameMode.CHALLENGE, c.id, null)
            })
            y += dp(112f)
        }
        return y
    }

    private fun settingsScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val cardW = w - margin * 2f
        val items = listOf(
            Triple("Graphics", "Quality, view distance, shadows", Screen.SETTINGS_GRAPHICS),
            Triple("Gameplay", "Difficulty, sensitivity, assists", Screen.SETTINGS_GAMEPLAY),
            Triple("Controls", "Layout, button size, haptics", Screen.SETTINGS_CONTROLS),
            Triple("Audio", "Master, music, effects", Screen.SETTINGS_AUDIO),
            Triple("Accessibility", "Text scale, reduced motion, colour", Screen.SETTINGS_ACCESS),
            Triple("Language", "English, Español, Français, 日本語", Screen.SETTINGS_LANGUAGE),
            Triple("Saves", "Profile statistics and reset", Screen.LAB)
        )
        for ((title, sub, target) in items) {
            y = button(canvas, margin, y, cardW, title, sub, "set_$title") {
                screen = target
            } + dp(8f)
        }
        return y
    }

    private fun graphicsScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val s = g.save.settings.graphics
        val cardW = w - margin * 2f
        for (q in GraphicsQuality.values()) {
            y = button(canvas, margin, y, cardW, q.name.lowercase().replaceFirstChar { it.uppercase() },
                if (s.quality == q) "● active preset" else "apply preset", "q_${q.name}") {
                g.save.settings.applyGraphicsPreset(q)
                applySettings(g)
            } + dp(6f)
        }
        y = slider(canvas, margin, y, cardW, "Resolution scale", s.resolutionScale, 0.65f, 1f, "res") { v ->
            s.resolutionScale = v
            applySettings(g)
        }
        y = slider(canvas, margin, y, cardW, "View distance (${s.viewDistance} chunks)",
            s.viewDistance / 5f, 0.4f, 1f, "vd") { v ->
            s.viewDistance = (v * 5f).roundToInt().coerceIn(2, 5)
            applySettings(g)
        }
        y = slider(canvas, margin, y, cardW, "Vegetation density", s.vegetationDensity, 0.3f, 1f, "veg") { v ->
            s.vegetationDensity = v
            applySettings(g)
        }
        y = toggle(canvas, margin, y, cardW, "Anti-aliasing", s.antiAliasing, "aa") {
            s.antiAliasing = it
            applySettings(g)
        }
        y = toggle(canvas, margin, y, cardW, "Ambient occlusion", s.ambientOcclusion, "ao") {
            s.ambientOcclusion = it
            applySettings(g)
        }
        y = toggle(canvas, margin, y, cardW, "Motion blur", s.motionBlur, "mb") {
            s.motionBlur = it
            applySettings(g)
        }
        return y
    }

    private fun gameplayScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val s = g.save.settings.gameplay
        val cardW = w - margin * 2f
        for (d in Difficulty.values()) {
            y = button(canvas, margin, y, cardW, d.name.lowercase().replaceFirstChar { it.uppercase() },
                if (s.difficulty == d) "● active" else "set difficulty", "diff_${d.name}") {
                s.difficulty = d
                applySettings(g)
            } + dp(6f)
        }
        y = slider(canvas, margin, y, cardW, "Flight sensitivity", (s.flightSensitivity - 0.5f) / 1.5f,
            0f, 1f, "fs") { v ->
            s.flightSensitivity = 0.5f + v * 1.5f
            applySettings(g)
        }
        y = slider(canvas, margin, y, cardW, "Camera sensitivity", (s.cameraSensitivity - 0.5f) / 1.5f,
            0f, 1f, "cs") { v ->
            s.cameraSensitivity = 0.5f + v * 1.5f
            applySettings(g)
        }
        y = toggle(canvas, margin, y, cardW, "Auto-level assist", s.autoLevelAssist, "al") {
            s.autoLevelAssist = it
            applySettings(g)
        }
        y = toggle(canvas, margin, y, cardW, "Predator warnings", s.predatorWarnings, "pw") {
            s.predatorWarnings = it
            applySettings(g)
        }
        y = toggle(canvas, margin, y, cardW, "Tutorial hints", s.tutorialHints, "th") {
            s.tutorialHints = it
            applySettings(g)
        }
        return y
    }

    private fun controlsScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val s = g.save.settings.controls
        val cardW = w - margin * 2f
        y = toggle(canvas, margin, y, cardW, "Left-handed layout", s.leftHanded, "lh") {
            s.leftHanded = it
            applySettings(g)
        }
        y = slider(canvas, margin, y, cardW, "Button size", (s.buttonSize - 0.8f) / 0.5f, 0f, 1f, "bs") { v ->
            s.buttonSize = 0.8f + v * 0.5f
            applySettings(g)
        }
        y = slider(canvas, margin, y, cardW, "Button vertical offset",
            s.buttonVerticalOffset / 40f, 0f, 1f, "bo") { v ->
            s.buttonVerticalOffset = v * 40f
            applySettings(g)
        }
        y = slider(canvas, margin, y, cardW, "Swipe sensitivity", (s.swipeSensitivity - 0.5f) / 1.5f,
            0f, 1f, "ss") { v ->
            s.swipeSensitivity = 0.5f + v * 1.5f
            applySettings(g)
        }
        y = slider(canvas, margin, y, cardW, "Haptic intensity", s.hapticIntensity, 0f, 1f, "hi") { v ->
            s.hapticIntensity = v
            applySettings(g)
        }
        return y
    }

    private fun audioScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val s = g.save.settings.audio
        val cardW = w - margin * 2f
        y = toggle(canvas, margin, y, cardW, "Mute all audio", s.muted, "mute") {
            s.muted = it
            applySettings(g)
        }
        y = slider(canvas, margin, y, cardW, "Master", s.master, 0f, 1f, "a1") { v ->
            s.master = v; applySettings(g)
        }
        y = slider(canvas, margin, y, cardW, "Music", s.music, 0f, 1f, "a2") { v ->
            s.music = v; applySettings(g)
        }
        y = slider(canvas, margin, y, cardW, "Environment & wind", s.environment, 0f, 1f, "a3") { v ->
            s.environment = v; applySettings(g)
        }
        y = slider(canvas, margin, y, cardW, "Bird & wings", s.bird, 0f, 1f, "a4") { v ->
            s.bird = v; applySettings(g)
        }
        y = slider(canvas, margin, y, cardW, "Predator cues", s.predator, 0f, 1f, "a5") { v ->
            s.predator = v; applySettings(g)
        }
        y = slider(canvas, margin, y, cardW, "UI", s.ui, 0f, 1f, "a6") { v ->
            s.ui = v; applySettings(g)
        }
        return y
    }

    private fun accessScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val s = g.save.settings.accessibility
        val cardW = w - margin * 2f
        y = slider(canvas, margin, y, cardW, "Text scale", (s.textScale - 0.9f) / 0.35f, 0f, 1f, "ts") { v ->
            s.textScale = 0.9f + v * 0.35f
            applySettings(g)
        }
        y = toggle(canvas, margin, y, cardW, "Colourblind indicators", s.colorblindIndicators, "cb") {
            s.colorblindIndicators = it; applySettings(g)
        }
        y = toggle(canvas, margin, y, cardW, "Reduced motion", s.reducedMotion, "rm") {
            s.reducedMotion = it; applySettings(g)
        }
        y = toggle(canvas, margin, y, cardW, "Camera shake", s.cameraShake, "sc") {
            s.cameraShake = it; applySettings(g)
        }
        y = toggle(canvas, margin, y, cardW, "Visual audio warnings", s.visualAudioWarnings, "va") {
            s.visualAudioWarnings = it; applySettings(g)
        }
        y = toggle(canvas, margin, y, cardW, "Simplified controls", s.simplifiedControls, "si") {
            s.simplifiedControls = it; applySettings(g)
        }
        return y
    }

    private fun languageScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val cardW = w - margin * 2f
        val names = mapOf(
            Language.EN to "English", Language.ES to "Español",
            Language.FR to "Français", Language.JA to "日本語"
        )
        for (lang in Language.values()) {
            y = button(canvas, margin, y, cardW, names[lang] ?: lang.name,
                if (g.save.settings.language == lang) "● active" else "switch language",
                "lang_${lang.name}") {
                g.save.settings.language = lang
                applySettings(g)
            } + dp(8f)
        }
        return y
    }

    private fun helpScreen(canvas: Canvas, g: Game, margin: Float, startY: Float, w: Float): Float {
        var y = startY
        val cardW = w - margin * 2f
        val lines = listOf(
            "Steering" to "Drag anywhere on the left half of the screen to bank left or right. Heading is fully free in 360°.",
            "Flap" to "Tap the screen to beat your wings. Quick taps chain into a lifted climb.",
            "Climb" to "Hold the screen to keep lifting. Release to glide and trade height for speed.",
            "Dive" to "Swipe down (or hold the DIVE button) to tuck into a peregrine dive and build kinetic energy.",
            "Dodges" to "Swipe left or right to snap sideways; a fast double-tap performs a barrel roll.",
            "Airbrake" to "Hold BRAKE to flare your wings, slow to 14 m/s and land cleanly on plateaus.",
            "Abilities" to "Tap the defensive and offensive ability buttons. Both spend stamina and cool down.",
            "Apex Surge" to "Fill the surge meter by skimming terrain, threading caves and dodging, then unleash it.",
            "Skimming" to "Fly low over ridges or water to regenerate stamina and chain score multipliers.",
            "Landing" to "Approach a flat plateau with the airbrake held; take off again with a flap."
        )
        for ((title, body) in lines) {
            paint.color = Color.argb(180, 16, 34, 48)
            rect.set(margin, y, margin + cardW, y + dp(62f))
            canvas.drawRoundRect(rect, dp(12f), dp(12f), paint)
            text(title, margin + dp(14f), y + dp(22f), 14f, 0x38bdf8.toInt(), Paint.Align.LEFT)
            text(body, margin + dp(14f), y + dp(42f), 10f, 0xbcd6e6.toInt(), Paint.Align.LEFT)
            y += dp(70f)
        }
        if (g.save.settings.gameplay.tutorialHints) Unit
        return y
    }

    private fun applySettings(g: Game) {
        g.persist()
        onApplySettings?.invoke()
        val gs = g.save.settings.graphics
        g.chunkManager.configure(gs.viewDistance, gs.vegetationDensity)
        g.flightController.configure(
            Catalog.bird(g.save.selectedBird),
            g.save.settings.gameplay.flightSensitivity,
            g.save.settings.gameplay.autoLevelAssist
        )
    }

    // -----------------------------------------------------------------------
    // HUD
    // -----------------------------------------------------------------------

    private fun drawHud(canvas: Canvas, g: Game) {
        val t = g.telemetry[0] ?: g.let {
            it.refreshTelemetry()
            it.telemetry[0]
        } ?: return

        val w = width.toFloat()
        val h = height.toFloat()

        if (t.damageFlash > 0f) {
            paint.color = Color.argb((t.damageFlash * 110).toInt(), 190, 30, 30)
            canvas.drawRect(0f, 0f, w, h, paint)
        }

        // top-left: score & distance
        paint.color = Color.argb(90, 6, 14, 22)
        canvas.drawRoundRect(RectF(dp(10f), dp(10f), dp(210f), dp(78f)), dp(10f), dp(10f), paint)
        text("${t.score}", dp(20f), dp(38f), 26f, 0xf7f2e8.toInt(), Paint.Align.LEFT)
        text("SCORE", dp(20f), dp(52f), 9f, 0x9fd0e6.toInt(), Paint.Align.LEFT)
        text(
            "${t.distance}m / ${t.finishDistanceMeters}m",
            dp(20f), dp(70f), 11f, 0xcfe4ee.toInt(), Paint.Align.LEFT
        )
        bar(
            canvas, dp(10f), dp(82f), dp(200f), dp(5f),
            if (t.finishDistanceMeters > 0) t.distance.toFloat() / t.finishDistanceMeters else 0f,
            0x38bdf8
        )

        // top-center: biome + weather + clock + compass
        paint.color = Color.argb(80, 6, 14, 22)
        canvas.drawRoundRect(RectF(w / 2f - dp(130f), dp(10f), w / 2f + dp(130f), dp(58f)),
            dp(10f), dp(10f), paint)
        text(t.biomeName, w / 2f, dp(27f), 14f, 0xf2f7ff.toInt(), Paint.Align.CENTER)
        text(
            "${t.weather.name.lowercase().replace('_', ' ')} · ${t.timeOfDayLabel} · ${t.speedKmh.toInt()} km/h",
            w / 2f, dp(43f), 10f, 0xbcd6e6.toInt(), Paint.Align.CENTER
        )
        text("next ${t.nextBiomeName} ${(t.biomeProgress * 100).toInt()}%",
            w / 2f, dp(55f), 9f, 0x8fb3c6.toInt(), Paint.Align.CENTER)

        // compass + finish bearing
        text("HDG ${t.headingDeg.toInt()}°", dp(222f), dp(26f), 10f, 0x9fd0e6.toInt(), Paint.Align.LEFT)
        text("FIN ${t.finishBearingDeg.toInt()}° · ${t.distanceToFinishMeters}m",
            dp(222f), dp(42f), 10f, 0xf0c977.toInt(), Paint.Align.LEFT)
        text("ALT ${t.altitude.toInt()}m  AGL ${t.altitudeAgl.toInt()}m",
            dp(222f), dp(58f), 10f, 0x9fd0e6.toInt(), Paint.Align.LEFT)

        // top-right: pause
        val pauseRect = RectF(w - dp(56f), dp(12f), w - dp(12f), dp(56f))
        fillRound(canvas, pauseRect, Color.argb(140, 10, 24, 34), dp(12f))
        text("❚❚", pauseRect.centerX(), pauseRect.centerY() + dp(1f), 14f, Color.WHITE,
            Paint.Align.CENTER)
        hudButtons.add(Widget(KIND_BUTTON, "pause", pauseRect, "pause", "", 0f) {
            g.dispatch { g.setPaused(true) }
        })

        // health / stamina / shield bars
        val bx = w - dp(200f)
        bar(canvas, bx, dp(64f), dp(188f), dp(7f), t.health / t.maxHealth, 0xef4444)
        bar(canvas, bx, dp(76f), dp(188f), dp(7f), t.stamina / t.maxStamina, 0x38bdf8)
        if (t.maxShield > 0f) {
            bar(canvas, bx, dp(88f), dp(188f), dp(6f), t.shield / t.maxShield, 0xa78bfa)
        }

        // combo / surge
        if (t.comboMultiplier > 1.01f) {
            text("x${String.format("%.2f", t.comboMultiplier)}  chain ${t.chainCount}",
                dp(20f), h - dp(150f), 16f, 0xfacc15.toInt(), Paint.Align.LEFT)
        }
        text("APEX", dp(20f), h - dp(126f), 9f, 0x9fd0e6.toInt(), Paint.Align.LEFT)
        bar(canvas, dp(20f), h - dp(118f), dp(120f), dp(6f), t.surgeCharge / 100f,
            if (t.surgeCharge >= 100f) 0xfacc15 else 0x818cf8)
        if (t.gauntletTimeRemaining >= 0f) {
            text("GAUNTLET ${t.gauntletTimeRemaining.toInt()}s · CP ${t.gauntletCheckpoints}",
                dp(20f), h - dp(96f), 12f, 0xf97316.toInt(), Paint.Align.LEFT)
        }
        if (t.isSkimming) {
            text("SKIMMING", dp(20f), h - dp(76f), 11f, 0x4ade80.toInt(), Paint.Align.LEFT)
        }
        if (t.isLanded) {
            text("LANDED — tap to take off", dp(20f), h - dp(56f), 12f, 0xf0c977.toInt(),
                Paint.Align.LEFT)
        }

        // predator warning
        t.predatorWarning?.let { warning ->
            val cx = w / 2f + warning.directionX * (w * 0.34f)
            val cy = h * 0.42f - warning.directionY * dp(90f)
            val alpha = (120 + warning.telegraphProgress * 120).toInt().coerceIn(60, 255)
            paint.color = Color.argb(alpha, 220, 60, 50)
            canvas.drawCircle(cx, cy, dp(16f + warning.telegraphProgress * 10f), paint)
            text("!", cx, cy + dp(7f), 20f, Color.WHITE, Paint.Align.CENTER)
            text(
                "${warning.name} · ${warning.distance.toInt()}m",
                cx, cy + dp(34f), 10f, 0xffd7c2.toInt(), Paint.Align.CENTER
            )
        }

        // boss bar
        t.bossHud?.let { boss ->
            paint.color = Color.argb(150, 8, 14, 20)
            canvas.drawRoundRect(RectF(w * 0.2f, dp(66f), w * 0.8f, dp(100f)),
                dp(10f), dp(10f), paint)
            text("${boss.name} · PHASE ${boss.phase}", w / 2f, dp(80f), 11f,
                0xffc6b8.toInt(), Paint.Align.CENTER)
            bar(canvas, w * 0.22f, dp(88f), w * 0.56f, dp(7f),
                if (boss.maxHp > 0f) boss.hp / boss.maxHp else 0f, 0xef4444)
        }

        // encounter card
        t.activeEncounter?.let { enc ->
            paint.color = Color.argb(120, 8, 18, 26)
            val cardW = dp(300f)
            canvas.drawRoundRect(
                RectF(w / 2f - cardW / 2f, dp(108f), w / 2f + cardW / 2f, dp(154f)),
                dp(10f), dp(10f), paint
            )
            text(enc.title, w / 2f, dp(124f), 12f, 0xf2f7ff.toInt(), Paint.Align.CENTER)
            text(enc.subtitle, w / 2f, dp(138f), 9f, 0xbcd6e6.toInt(), Paint.Align.CENTER)
            bar(canvas, w / 2f - cardW / 2f + dp(16f), dp(144f), cardW - dp(32f), dp(4f),
                if (enc.target > 0) enc.progress.toFloat() / enc.target else 0f, 0x38bdf8)
        }

        // challenge card
        t.challengeHud?.let { ch ->
            text("${ch.title} · ${ch.progress}/${ch.target} · ${ch.timeRemaining.toInt()}s",
                w / 2f, dp(170f), 11f, 0xf0c977.toInt(), Paint.Align.CENTER)
        }

        // banners
        t.evasionBanner?.let { ev ->
            if (System.currentTimeMillis() - ev.timestamp < 1800) {
                text("${ev.rank.label}  +${ev.bonusScore}", w / 2f, h * 0.3f, 20f,
                    0xfacc15.toInt(), Paint.Align.CENTER)
            }
        }
        t.statusBanner?.let { b ->
            if (System.currentTimeMillis() - b.timestamp < 2600) {
                val color = when (b.tone) {
                    "warn" -> 0xfca5a5.toInt()
                    "good" -> 0x86efac.toInt()
                    "boss" -> 0xfdba74.toInt()
                    else -> 0xbfe6f5.toInt()
                }
                text(b.text, w / 2f, h * 0.22f, 13f, color, Paint.Align.CENTER)
            }
        }

        // ability buttons (bottom-right)
        val size = dp(62f * g.save.settings.controls.buttonSize)
        val yBase = h - size - dp(24f + g.save.settings.controls.buttonVerticalOffset)
        val left = !g.save.settings.controls.leftHanded
        val baseX = if (left) w - dp(20f) else dp(20f)

        val offRect = RectF(baseX - size * 2f - dp(10f), yBase, baseX - size - dp(10f), yBase + size)
        val defRect = RectF(baseX - size, yBase, baseX, yBase + size)
        val surgeRect = RectF(baseX - size * 3f - dp(20f), yBase + size * 0.34f,
            baseX - size * 2f - dp(20f), yBase + size * 1.34f)

        abilityButton(canvas, defRect, t.defensiveAbility.name, t.defensiveAbility.color,
            if (t.defensiveMaxCooldown > 0f) t.defensiveCooldown / t.defensiveMaxCooldown else 0f,
            t.defensiveActiveRemaining > 0f) {
            g.dispatch { g.triggerDefensive() }
        }
        abilityButton(canvas, offRect, t.offensiveAbility.name, t.offensiveAbility.color,
            if (t.offensiveMaxCooldown > 0f) t.offensiveCooldown / t.offensiveMaxCooldown else 0f,
            false) {
            g.dispatch { g.triggerOffensive() }
        }
        abilityButton(canvas, surgeRect, "APEX", 0xfacc15, 1f - t.surgeCharge / 100f,
            t.surgeCharge >= 100f) {
            g.dispatch { g.triggerApexSurge() }
        }

        // airbrake button (bottom-left)
        val brakeRect = RectF(
            if (left) dp(20f) else w - dp(104f),
            h - dp(104f), if (left) dp(104f) else w - dp(20f), h - dp(24f)
        )
        fillRound(canvas, brakeRect, Color.argb(130, 10, 24, 34), dp(14f))
        text("BRAKE", brakeRect.centerX(), brakeRect.centerY(), 13f,
            if (t.canLand) 0xfacc15.toInt() else 0xdfe9f0.toInt(), Paint.Align.CENTER)
        hudButtons.add(Widget(KIND_BUTTON, "brake", brakeRect, "brake", "", 0f) {
            g.airbrakeTouchHeld = !g.airbrakeTouchHeld
        })

        // dive / climb chip hints
        text(
            "drag = steer · tap = flap · hold = lift · swipe ↓ dive ↑ climb",
            w / 2f, h - dp(8f), 9f, 0x8fb3c6.toInt(), Paint.Align.CENTER
        )
    }

    private fun abilityButton(
        canvas: Canvas, r: RectF, label: String, color: Int,
        cooldownFraction: Float, active: Boolean, action: () -> Unit
    ) {
        paint.color = Color.argb(150, 8, 18, 26)
        canvas.drawCircle(r.centerX(), r.centerY(), r.width() / 2f, paint)
        paint.color = Color.argb(if (active) 220 else 190, Color.red(color), Color.green(color),
            Color.blue(color))
        canvas.drawCircle(r.centerX(), r.centerY(), r.width() / 2f - dp(3f), paint)
        paint.color = Color.argb(200, 6, 12, 18)
        val frac = cooldownFraction.coerceIn(0f, 1f)
        if (frac > 0.01f) {
            canvas.drawArc(
                RectF(r.left + dp(3f), r.top + dp(3f), r.right - dp(3f), r.bottom - dp(3f)),
                90f, 360f * frac, true, paint
            )
        }
        text(label.split(" ").first(), r.centerX(), r.centerY() + dp(4f), 12f, Color.WHITE,
            Paint.Align.CENTER)
        hudButtons.add(Widget(KIND_BUTTON, label, RectF(r), label, "", 0f) { action() })
    }

    private fun drawPauseDialog(canvas: Canvas, g: Game) {
        val w = width.toFloat()
        val h = height.toFloat()
        paint.color = Color.argb(190, 4, 10, 16)
        canvas.drawRect(0f, 0f, w, h, paint)
        val labels = Labels.of(g.save.settings.language)
        text(labels[5], w / 2f, h * 0.24f, 28f, 0xf7f2e8.toInt(), Paint.Align.CENTER)

        val cw = min(w * 0.62f, dp(360f))
        val cx = (w - cw) / 2f
        var y = h * 0.34f
        y = button(canvas, cx, y, cw, labels[6], "", "resume") {
            g.dispatch { g.setPaused(false) }
        } + dp(10f)
        y = button(canvas, cx, y, cw, labels[7], "Restart this run", "restart") {
            g.dispatch { g.startRun(g.mode, g.activeChallenge?.id, null) }
            lastSummary = null
        } + dp(10f)
        y = button(canvas, cx, y, cw, "Retire Flight", "Bank your score and feathers", "retire") {
            g.dispatch { g.retire() }
        } + dp(10f)
        y = button(canvas, cx, y, cw, labels[8], "Return to the sanctuary", "menu") {
            g.dispatch { g.returnToMenu() }
            screen = Screen.TITLE
        } + dp(10f)
        button(canvas, cx, y, cw, Labels.of(g.save.settings.language)[4], "", "settings") {
            screen = Screen.SETTINGS
        }
    }

    private fun drawResults(canvas: Canvas, g: Game) {
        val w = width.toFloat()
        val h = height.toFloat()
        paint.color = Color.argb(196, 4, 10, 16)
        canvas.drawRect(0f, 0f, w, h, paint)

        val s = lastSummary
        if (s == null) {
            text("Flight Complete", w / 2f, h * 0.4f, 26f, 0xf7f2e8.toInt(), Paint.Align.CENTER)
            button(canvas, w / 2f - dp(140f), h * 0.5f, dp(280f), "Return to Roost", "", "menu") {
                g.dispatch { g.returnToMenu() }
                screen = Screen.TITLE
            }
            return
        }

        val title = when (s.causeOfEnd) {
            "completed" -> "Horizon Reached!"
            "retired" -> "Flight Retired"
            else -> "Flight Ended"
        }
        text(title, w / 2f, h * 0.14f, 30f, 0xf7f2e8.toInt(), Paint.Align.CENTER)
        text(
            "${s.mode.label} · ${Catalog.bird(s.birdId).name} · ${s.durationSec}s",
            w / 2f, h * 0.14f + dp(26f), 12f, 0xbcd6e6.toInt(), Paint.Align.CENTER
        )

        text("${s.score}", w / 2f, h * 0.30f, 44f, 0xfacc15.toInt(), Paint.Align.CENTER)
        text("SCORE" + (if (s.newBestScore) " · NEW BEST" else ""), w / 2f, h * 0.30f + dp(22f), 11f,
            0xf0c977.toInt(), Paint.Align.CENTER)

        val stats = listOf(
            "Distance" to "${s.distance}m" + if (s.newBestDistance) " ★" else "",
            "Feathers" to "+${s.feathersEarned}",
            "Crystals" to "+${s.crystalsEarned}",
            "Artifacts" to "+${s.artifactsEarned}",
            "Dodges" to "${s.dodgesCount} (${s.perfectDodgesCount} perfect)",
            "Predators repelled" to "${s.predatorsRepelled}",
            "Bosses defeated" to "${s.bossesDefeated}",
            "Biomes visited" to "${s.biomesVisited.size}"
        )
        var y = h * 0.38f
        for ((label, value) in stats) {
            text(label, w * 0.24f, y, 11f, 0xbcd6e6.toInt(), Paint.Align.LEFT)
            text(value, w * 0.76f, y, 12f, 0xeaf4fb.toInt(), Paint.Align.RIGHT)
            y += dp(19f)
        }

        val cw = min(w * 0.5f, dp(300f))
        val cx = (w - cw) / 2f
        var by = h * 0.38f + dp(8f) * 8f + dp(10f)
        by = button(canvas, cx, by, cw, Labels.of(g.save.settings.language)[7], "", "again") {
            g.dispatch { g.startRun(s.mode, g.activeChallenge?.id, null) }
            lastSummary = null
        } + dp(8f)
        button(canvas, cx, by, cw, Labels.of(g.save.settings.language)[8], "", "menu") {
            g.dispatch { g.returnToMenu() }
            screen = Screen.HUB
            lastSummary = null
        }
        if (g.save.settings.controls.hapticIntensity < 0f) Unit
    }

    // -----------------------------------------------------------------------
    // Widget primitives
    // -----------------------------------------------------------------------

    private fun button(
        canvas: Canvas, x: Float, y: Float, w: Float,
        label: String, sub: String, id: String, action: () -> Unit
    ): Float {
        val hgt = if (sub.isNotEmpty()) dp(56f) else dp(44f)
        rect.set(x, y, x + w, y + hgt)
        paint.color = Color.argb(206, 22, 44, 60)
        canvas.drawRoundRect(rect, dp(12f), dp(12f), paint)
        paint.color = Color.argb(60, 90, 170, 210)
        canvas.drawRoundRect(RectF(x, y, x + w, y + dp(2f)), dp(2f), dp(2f), paint)
        text(label, x + dp(14f), y + dp(if (sub.isEmpty()) 28f else 24f), 15f,
            0xf2f7ff.toInt(), Paint.Align.LEFT)
        if (sub.isNotEmpty()) {
            text(sub, x + dp(14f), y + dp(42f), 10f, 0x9fc4d6.toInt(), Paint.Align.LEFT)
        }
        widgets.add(Widget(KIND_BUTTON, id, RectF(rect), label, sub, 0f) { action() })
        return y + hgt
    }

    private fun chip(
        canvas: Canvas, x: Float, y: Float, w: Float, hgt: Float,
        label: String, color: Int, selected: Boolean, id: String, action: () -> Unit
    ) {
        rect.set(x, y, x + w, y + hgt)
        paint.color = if (selected) Color.argb(240, Color.red(color), Color.green(color), Color.blue(color))
        else Color.argb(190, 26, 46, 60)
        canvas.drawRoundRect(rect, dp(10f), dp(10f), paint)
        text(label, x + w / 2f, y + hgt / 2f + dp(4f), 11f,
            if (selected) 0x0b141c.toInt() else 0xdbe9f2.toInt(), Paint.Align.CENTER)
        widgets.add(Widget(KIND_CHIP, id, RectF(rect), label, "", 0f) { action() })
    }

    private fun ticks(
        canvas: Canvas, x: Float, y: Float, size: Float,
        color: Int, selected: Boolean, action: () -> Unit
    ) {
        rect.set(x, y, x + size, y + size)
        paint.color = opaque(if (selected) 0xffffff else color)
        canvas.drawRoundRect(rect, dp(8f), dp(8f), paint)
        paint.color = opaque(color)
        canvas.drawRoundRect(
            RectF(x + dp(3f), y + dp(3f), x + size - dp(3f), y + size - dp(3f)),
            dp(6f), dp(6f), paint
        )
        if (selected) {
            paint.color = Color.argb(255, 10, 20, 28)
            canvas.drawCircle(x + size / 2f, y + size / 2f, dp(4f), paint)
        }
        widgets.add(Widget(KIND_SWATCH, "swatch_${color}_${x.toInt()}", RectF(rect), "", "", 0f) {
            action()
        })
    }

    private fun toggle(
        canvas: Canvas, x: Float, y: Float, w: Float,
        label: String, value: Boolean, id: String, onChange: (Boolean) -> Unit
    ): Float {
        val hgt = dp(44f)
        rect.set(x, y, x + w, y + hgt)
        paint.color = Color.argb(200, 20, 40, 54)
        canvas.drawRoundRect(rect, dp(10f), dp(10f), paint)
        text(label, x + dp(14f), y + dp(27f), 13f, 0xdfe9f0.toInt(), Paint.Align.LEFT)
        val pillW = dp(48f)
        val pillX = x + w - pillW - dp(12f)
        val pill = RectF(pillX, y + dp(12f), pillX + pillW, y + hgt - dp(12f))
        paint.color = if (value) opaque(0x38bdf8) else Color.argb(200, 60, 80, 92)
        canvas.drawRoundRect(pill, dp(10f), dp(10f), paint)
        paint.color = Color.WHITE
        canvas.drawCircle(
            if (value) pill.right - dp(10f) else pill.left + dp(10f),
            pill.centerY(), dp(8f), paint
        )
        widgets.add(Widget(KIND_TOGGLE, id, RectF(rect), label, "", if (value) 1f else 0f) {
            onChange(!value)
        })
        return y + hgt + dp(8f)
    }

    private fun slider(
        canvas: Canvas, x: Float, y: Float, w: Float,
        label: String, value: Float, minV: Float, maxV: Float,
        id: String, onChange: (Float) -> Unit
    ): Float {
        val hgt = dp(52f)
        rect.set(x, y, x + w, y + hgt)
        paint.color = Color.argb(200, 20, 40, 54)
        canvas.drawRoundRect(rect, dp(10f), dp(10f), paint)
        text(label, x + dp(14f), y + dp(20f), 12f, 0xdfe9f0.toInt(), Paint.Align.LEFT)
        val trackL = x + dp(14f)
        val trackR = x + w - dp(14f)
        val trackY = y + dp(36f)
        paint.color = Color.argb(220, 40, 62, 76)
        canvas.drawRoundRect(RectF(trackL, trackY, trackR, trackY + dp(6f)), dp(3f), dp(3f), paint)
        val frac = ((value - minV) / (maxV - minV)).coerceIn(0f, 1f)
        paint.color = opaque(0x38bdf8)
        canvas.drawRoundRect(
            RectF(trackL, trackY, trackL + (trackR - trackL) * frac, trackY + dp(6f)),
            dp(3f), dp(3f), paint
        )
        paint.color = Color.WHITE
        canvas.drawCircle(trackL + (trackR - trackL) * frac, trackY + dp(3f), dp(8f), paint)
        widgets.add(Widget(KIND_SLIDER, id, RectF(rect), label, "", frac) { v ->
            onChange(minV + v * (maxV - minV))
        })
        return y + hgt + dp(8f)
    }

    private fun bar(
        canvas: Canvas, x: Float, y: Float, w: Float, hgt: Float,
        fraction: Float, color: Int
    ) {
        paint.color = Color.argb(190, 20, 34, 46)
        canvas.drawRoundRect(RectF(x, y, x + w, y + hgt), hgt / 2f, hgt / 2f, paint)
        paint.color = opaque(color)
        val f = fraction.coerceIn(0f, 1f)
        if (f > 0f) {
            canvas.drawRoundRect(
                RectF(x, y, x + w * f, y + hgt), hgt / 2f, hgt / 2f, paint
            )
        }
    }

    private fun fillRound(canvas: Canvas, r: RectF, color: Int, radius: Float) {
        paint.color = opaque(color)
        canvas.drawRoundRect(r, radius, radius, paint)
    }

    /** 0xRRGGBB literals carry a zero alpha; give them an opaque alpha instead. */
    private fun opaque(color: Int): Int =
        if ((color ushr 24) == 0) color or 0xFF000000.toInt() else color

    private fun text(
        value: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align
    ) {
        val px = dp(size.coerceAtLeast(10.5f)) * textScaleFactor()
        textPaint.textSize = px
        textPaint.textAlign = align
        // soft drop shadow keeps labels legible over bright sky and terrain
        shadowPaint.textSize = px
        shadowPaint.textAlign = align
        canvas().drawText(value, x + dp(1.2f), y + dp(1.4f), shadowPaint)
        textPaint.color = opaque(color)
        canvas().drawText(value, x, y, textPaint)
    }

    private var activeCanvas: Canvas? = null

    private fun canvas(): Canvas = activeCanvas ?: throw IllegalStateException("no canvas")

    private fun textScaleFactor(): Float {
        val g = game ?: return 1f
        return g.save.settings.accessibility.textScale
    }

    fun textScaleDebug(save: SaveData): Float {
        val a: AccessibilitySettings = save.settings.accessibility
        val ach: Achievement? = null
        if (ach != null) Unit
        return a.textScale
    }

    fun chipCount(challenges: List<ChallengeCourse>): Int {
        var count = 0
        for (c in challenges) {
            if (c.objective == "dodges") count++
        }
        return count
    }

    fun abilityUnlockLabel(id: AbilityId, save: SaveData): String {
        val level = save.abilityLevels[id] ?: 0
        return if (level <= 0) "locked" else "Lv $level"
    }

    fun remaining(ms: Long): Float = abs(ms.toFloat())
}

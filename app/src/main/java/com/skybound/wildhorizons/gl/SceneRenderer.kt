package com.skybound.wildhorizons.gl

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.skybound.wildhorizons.core.AIState
import com.skybound.wildhorizons.core.BiomeBlend
import com.skybound.wildhorizons.core.Catalog
import com.skybound.wildhorizons.core.FlightInputState
import com.skybound.wildhorizons.core.Game
import com.skybound.wildhorizons.core.GameStatus
import com.skybound.wildhorizons.core.ManagedChunk
import com.skybound.wildhorizons.core.VfxType
import com.skybound.wildhorizons.core.Weather
import java.util.concurrent.ConcurrentLinkedQueue
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan
import kotlin.math.PI

// ---------------------------------------------------------------------------
// Scene renderer: camera rig, chunk streaming hand-off, actors, weather and VFX.
// ---------------------------------------------------------------------------

private const val SCENE_VERTEX = """#version 300 es
in vec3 aPos;
in vec3 aNormal;
in vec3 aColor;
uniform mat4 uViewProj;
uniform mat4 uModel;
uniform vec3 uCamPos;
out vec3 vNormal;
out vec3 vColor;
out float vDist;
out vec3 vWorld;
void main() {
    vec4 world = uModel * vec4(aPos, 1.0);
    vNormal = mat3(uModel) * aNormal;
    vColor = aColor;
    vWorld = world.xyz;
    vDist = length(world.xyz - uCamPos);
    gl_Position = uViewProj * world;
}
"""

private const val SCENE_FRAGMENT = """#version 300 es
precision mediump float;
in vec3 vNormal;
in vec3 vColor;
in float vDist;
in vec3 vWorld;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform float uAmbient;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform float uAlpha;
uniform float uEmissive;
uniform sampler2D uDetail;
uniform float uDetailStrength;
out vec4 fragColor;
void main() {
    vec3 n = normalize(vNormal);
    float ndl = max(dot(n, normalize(uSunDir)), 0.0);
    float rim = pow(1.0 - abs(n.z), 2.0) * 0.12;
    vec3 base = vColor;
    float grain = texture(uDetail, vWorld.xz * 0.06).r;
    base *= mix(1.0, grain * 1.6, clamp(uDetailStrength, 0.0, 1.0));
    vec3 lit = base * (uAmbient + uSunColor * ndl * 0.95 + rim);
    vec3 color = mix(lit, base * 1.25, clamp(uEmissive, 0.0, 1.0));
    float fog = 1.0 - exp(-uFogDensity * uFogDensity * vDist * vDist);
    color = mix(color, uFogColor, clamp(fog, 0.0, 0.94));
    fragColor = vec4(color, uAlpha);
}
"""

class SceneRenderer(
    private val game: Game,
    private val input: FlightInputState,
    private val audio: com.skybound.wildhorizons.audio.AudioEngine
) : GLSurfaceView.Renderer {

    private var sceneProgram: ShaderProgram? = null
    private var sky: SkyRenderer? = null
    private var terrain: TerrainRenderer? = null
    private var particles: ParticleSystem? = null
    private var birdRig: BirdRig? = null
    private var glowSphere: Mesh? = null
    private val predatorRigs = LinkedHashMap<String, PredatorRig>()
    private var beacon: Mesh? = null
    private var decoyGlow: GlowMesh? = null
    private var companionGlow: GlowMesh? = null
    private var shadowMesh: GlowMesh? = null

    private var aPos = 0
    private var aNormal = 0
    private var aColor = 0
    private var detailTexture = 0

    private val projection = FloatArray(16)
    private val view = FloatArray(16)
    private val viewProj = FloatArray(16)
    private val model = FloatArray(16)

    var aspect = 1.6f
        private set
    private var width = 1
    private var height = 1

    private var lastFrameNanos = 0L
    private var elapsed = 0f

    private var camX = 0f
    private var camY = 22f
    private var camZ = 8f
    private var camLookX = 0f
    private var camLookY = 22f
    private var camLookZ = -42f

    private var collectibleSyncTimer = 0f
    private var weatherSpawnTimer = 0f
    private var trailSpawnTimer = 0f

    private var menuHeading = 0f

    private val pendingChunks = ConcurrentLinkedQueue<IntArray>()

    init {
        game.chunkListener = object : com.skybound.wildhorizons.core.ChunkListener {
            override fun onChunkCreate(chunk: ManagedChunk) {
                terrain?.onChunkCreate(chunk)
            }

            override fun onChunkLodChange(chunk: ManagedChunk) {
                terrain?.onChunkLodChange(chunk)
            }

            override fun onChunkUnload(key: String) {
                terrain?.onChunkUnload(key)
            }
        }
    }

    // -----------------------------------------------------------------------
    // GL lifecycle
    // -----------------------------------------------------------------------

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.12f, 0.18f, 0.24f, 1f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDisable(GLES30.GL_CULL_FACE)

        val program = ShaderProgram(SCENE_VERTEX, SCENE_FRAGMENT)
        sceneProgram = program
        aPos = GLES30.glGetAttribLocation(program.program, "aPos")
        aNormal = GLES30.glGetAttribLocation(program.program, "aNormal")
        aColor = GLES30.glGetAttribLocation(program.program, "aColor")

        sky = SkyRenderer()
        terrain = TerrainRenderer(game.worldGen, game.biomeManager, program)
        particles = ParticleSystem(560)

        val customization = game.save.customizationFor(game.save.selectedBird)
        birdRig = BirdRig(program, Catalog.bird(game.save.selectedBird), customization)

        glowSphere = MeshBuilder().apply {
            sphere(0f, 0f, 0f, 1f, 1f, 1f, 0xfff3d6, 4, 6)
        }.build(program.program)

        detailTexture = createDetailTexture()
        program.use()
        program.setInt("uDetail", 0)
        program.setFloat("uDetailStrength", 0f)

        decoyGlow = GlowMesh(program, 0xa78bfa, 0.9f, 2)
        companionGlow = GlowMesh(program, 0x4ade80, 0.55f, 2)
        shadowMesh = GlowMesh(program, 0x16222e, 1f, 1)

        val finish = game.worldGen.finishLocation()
        beacon = MeshBuilder().apply {
            box(finish.first, finish.second + 30f, finish.third, 1.4f, 30f, 1.4f, 0xfff0b8, 0xffffff)
            box(finish.first, finish.second + 4f, finish.third, 9f, 0.4f, 9f, 0xfbbf24)
            for (i in 0 until 4) {
                val a = i * PI.toFloat() / 2f
                box(
                    finish.first + cos(a) * 5f, finish.second + 2f,
                    finish.third + sin(a) * 5f, 0.7f, 2f, 0.7f, 0xfde68a
                )
            }
        }.build(program.program)

        predatorRigs.clear()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        this.width = max(1, width)
        this.height = max(1, height)
        aspect = this.width.toFloat() / this.height.toFloat()
        GLES30.glViewport(0, 0, this.width, this.height)
    }

    fun resize(w: Int, h: Int) {
        width = max(1, w)
        height = max(1, h)
        aspect = width.toFloat() / height.toFloat()
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val fpsLimit = game.save.settings.graphics.fpsLimit
        if (fpsLimit in 30..120 && lastFrameNanos != 0L) {
            val minInterval = 1_000_000_000L / fpsLimit
            if (now - lastFrameNanos < minInterval) {
                try {
                    Thread.sleep(1)
                } catch (_: InterruptedException) {
                }
                return
            }
        }
        val dt = if (lastFrameNanos == 0L) 0.016f
        else ((now - lastFrameNanos) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.05f)
        lastFrameNanos = now
        elapsed += dt

        // World reset requested by the simulation (new run / back to sanctuary):
        // clear cached GL resources here, on the GL thread.
        if (game.resetRenderWorld) {
            game.resetRenderWorld = false
            terrain?.clear()
            for (rig in predatorRigs.values) rig.release()
            predatorRigs.clear()
            particles?.clear()
            birdRig?.let { }
            // Snap the chase camera onto the bird so a new run never starts
            // with the camera still parked in the previous flight.
            val s = game.flightController.state
            val fwdX = -sin(s.heading)
            val fwdZ = -cos(s.heading)
            camX = s.x - fwdX * 4.6f
            camY = s.y + 1.25f
            camZ = s.z - fwdZ * 4.6f
            camLookX = s.x + fwdX * 26f
            camLookY = s.y + 0.55f
            camLookZ = s.z + fwdZ * 26f
        }

        // --- simulation -----------------------------------------------------
        game.step(dt, input)
        audio.drain(game.soundQueue)

        val program = sceneProgram ?: return
        val skyRenderer = sky ?: return
        val terrainRenderer = terrain ?: return
        val particleSystem = particles ?: return

        val blend = game.biomeManager.sampleBiomeAtXZ(
            game.flightController.state.x, game.flightController.state.z
        )
        val dayNight = game.biomeManager.dayNightState()
        audio.setFlightState(
            game.flightController.state.forwardSpeed,
            blend.primary.musicMood,
            if (game.predatorAI.predators.isEmpty()) 0f else 0.85f
        )

        // --- camera ---------------------------------------------------------
        updateCamera(blend, dt)
        Matrix.perspectiveM(
            projection, 0,
            fovFor(game.flightController.state.forwardSpeed), aspect, 0.6f, 900f
        )
        skyRenderer.update(
            dt, blend, dayNight, game.biomeManager.currentWeather,
            camX, camY, camZ, view, projection
        )
        Matrix.multiplyMM(viewProj, 0, projection, 0, view, 0)

        // --- sky ------------------------------------------------------------
        skyRenderer.draw(
            camX, camY, camZ, dayNight.isNight,
            game.biomeManager.currentWeather == Weather.SANDSTORM ||
                game.biomeManager.currentWeather == Weather.RAIN
        )
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)

        // --- scene lighting -------------------------------------------------
        program.use()
        program.setMat4("uViewProj", viewProj)
        program.setVec3("uCamPos", camX, camY, camZ)
        val light = skyRenderer.lightDirection()
        program.setVec3("uSunDir", light[0], light[1], light[2])
        program.setVec3(
            "uSunColor",
            red(skyRenderer.sunColor), green(skyRenderer.sunColor), blue(skyRenderer.sunColor)
        )
        program.setFloat("uAmbient", skyRenderer.ambient() * (0.55f + dayNight.ambient * 0.45f))
        program.setVec3(
            "uFogColor",
            red(skyRenderer.fogColor), green(skyRenderer.fogColor), blue(skyRenderer.fogColor)
        )
        program.setFloat("uFogDensity", skyRenderer.fogDensity)
        program.setFloat("uAlpha", 1f)
        program.setFloat("uEmissive", 0f)

        // --- world ----------------------------------------------------------
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, detailTexture)
        program.setInt("uDetail", 0)
        program.setFloat("uDetailStrength", 0.55f)
        terrainRenderer.draw(
            game.flightController.state.x, game.flightController.state.z
        )
        program.setFloat("uDetailStrength", 0.22f)

        beacon?.let {
            program.setFloat("uEmissive", 0.6f)
            program.setMat4("uModel", Mat.identity())
            it.draw(program.program, aPos, aNormal, aColor)
            program.setFloat("uEmissive", 0f)
        }

        drawPredators(program, dt)
        drawBlobShadows(program)
        drawSupportActors(program)

        // --- bird: drawn after the world so nothing can hide it ---------------
        birdRig?.let { rig ->
            val s = game.flightController.state
            val barrel = if (s.evadeType == com.skybound.wildhorizons.core.EvadeType.BARREL_ROLL)
                s.barrelRollAngle else 0f
            rig.updatePose(
                s.x, s.y, s.z, s.heading, s.pitch, s.roll,
                s.wingPhase, s.wingSweep, s.flapIntensity, barrel
            )
            if (game.status == GameStatus.PLAYING || game.status == GameStatus.PAUSED) {
                program.setFloat("uDetailStrength", 0f)
                program.setFloat("uEmissive", 0.12f)
                // The avatar is always in front of the chase camera: draw it over
                // the world so foliage or terrain never swallows it.
                GLES30.glDisable(GLES30.GL_DEPTH_TEST)
                rig.draw(program)
                GLES30.glEnable(GLES30.GL_DEPTH_TEST)
                program.setFloat("uEmissive", 0f)
                program.setFloat("uDetailStrength", 0.22f)
            } else {
                GLES30.glDisable(GLES30.GL_DEPTH_TEST)
                drawMenuBird(rig, program)
                GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            }
        }

        // --- VFX ------------------------------------------------------------
        drainVfx(particleSystem)
        spawnWeather(particleSystem, blend, dt)
        spawnTrail(particleSystem, dt)
        particleSystem.update(dt)

        val rightX = view[0]; val rightY = view[4]; val rightZ = view[8]
        val upX = view[1]; val upY = view[5]; val upZ = view[9]
        particleSystem.buildVertexData(rightX, rightY, rightZ, upX, upY, upZ)

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
        GLES30.glDepthMask(false)
        program.setFloat("uEmissive", 0.9f)
        program.setFloat("uAlpha", 0.9f)
        program.setFloat("uDetailStrength", 0f)
        program.setMat4("uModel", Mat.identity())
        particleSystem.draw(program.program, aPos, aNormal, aColor, 0)
        program.setFloat("uAlpha", 1f)
        program.setFloat("uEmissive", 0f)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)

        // --- collectible state sync -----------------------------------------
        collectibleSyncTimer += dt
        if (collectibleSyncTimer >= 0.35f) {
            collectibleSyncTimer = 0f
            for (chunk in game.chunkManager.activeChunks.values) {
                terrainRenderer.syncCollectibles(chunk.data)
            }
        }
        if (pendingChunks.isEmpty()) Unit
    }

    private fun fovFor(speed: Float): Float {
        val base = 62f
        val extra = ((speed - 38f) / 54f).coerceIn(0f, 1f) * 12f
        return base + extra
    }

    // -----------------------------------------------------------------------
    // Camera
    // -----------------------------------------------------------------------

    private fun updateCamera(blend: BiomeBlend, dt: Float) {
        if (game.status == GameStatus.MENU) {
            val t = game.elapsed
            val z = -t * 16f
            val x = sin(t * 0.08f) * 32f
            val heading = kotlin.math.atan2(-cos(t * 0.08f) * 32f * 0.08f, 16f)
            menuHeading = heading
            val terrainH = game.worldGen.sampleTerrainHeight(x, z)
            val y = max(terrainH + 10f, 14f) + sin(t * 0.8f) * 1.4f
            // Slow showcase orbit so the bird silhouette always reads clearly.
            val orbit = t * 0.32f
            camX = x + cos(orbit) * 5.2f
            camY = y + 1.5f
            camZ = z + sin(orbit) * 5.2f
            camLookX = x
            camLookY = y + 0.1f
            camLookZ = z
            Matrix.setLookAtM(view, 0, camX, camY, camZ, camLookX, camLookY, camLookZ, 0f, 1f, 0f)
            return
        }

        val s = game.flightController.state
        val fwdX = -sin(s.heading)
        val fwdZ = -cos(s.heading)
        val narrowPad = if (aspect < 1.25f) (1.25f - aspect) * 1.6f else 0f
        val back = 4.6f + narrowPad + (if (s.machBoostTimer > 0f) 0.8f else 0f) +
            s.forwardSpeed * 0.014f
        val heightOffset = 1.25f + (if (s.isDiving) -0.2f else 0f) +
            (if (s.isAirbraking) 0.3f else 0f)

        val shake = game.shake()
        val shakeX = if (shake > 0f) (Math.random().toFloat() - 0.5f) * shake * 0.9f else 0f
        val shakeY = if (shake > 0f) (Math.random().toFloat() - 0.5f) * shake * 0.9f else 0f

        val targetX = s.x - fwdX * back + shakeX
        val targetY = s.y + heightOffset + shakeY
        val targetZ = s.z - fwdZ * back
        val rate = min(1f, 9f * dt)
        camX += (targetX - camX) * rate
        camY += (targetY - camY) * rate
        camZ += (targetZ - camZ) * rate

        val lookX = s.x + fwdX * 26f
        val lookY = s.y + 0.55f + s.pitch * 8f
        val lookZ = s.z + fwdZ * 26f
        camLookX += (lookX - camLookX) * rate
        camLookY += (lookY - camLookY) * rate
        camLookZ += (lookZ - camLookZ) * rate

        // keep the camera above the terrain surface
        val ground = game.worldGen.sampleTerrainHeight(camX, camZ)
        val floor = max(ground + 0.8f, if (blend.hasWater) blend.waterLevel + 0.6f else -999f)
        if (camY < floor) camY = floor

        Matrix.setLookAtM(
            view, 0, camX, camY, camZ, camLookX, camLookY, camLookZ, 0f, 1f, 0f
        )
    }

    private fun drawMenuBird(rig: BirdRig, program: ShaderProgram) {
        val t = game.elapsed
        val z = -t * 16f
        val x = sin(t * 0.08f) * 32f
        val terrainH = game.worldGen.sampleTerrainHeight(x, z)
        val y = max(terrainH + 10f, 14f) + sin(t * 0.8f) * 1.4f
        program.setFloat("uDetailStrength", 0f)
        program.setFloat("uEmissive", 0.12f)
        rig.updatePose(
            x, y, z, menuHeading, sin(t * 0.8f) * 0.04f, sin(t * 0.5f) * 0.06f,
            t * 8.5f, 0.55f, 0.55f, 0f
        )
        rig.draw(program)
        program.setFloat("uEmissive", 0f)
        program.setFloat("uDetailStrength", 0.22f)
    }

    private fun drawPredators(program: ShaderProgram, dt: Float) {
        val active = HashSet<String>()
        for (p in game.predatorAI.predators) {
            active.add(p.uid)
            var rig = predatorRigs[p.uid]
            if (rig == null) {
                rig = PredatorRig(program, p.spec)
                predatorRigs[p.uid] = rig
            }
            rig.draw(p, program, p.stunTimer > 0f)
        }

        val stale = predatorRigs.keys.filter { !active.contains(it) }
        for (key in stale) {
            predatorRigs.remove(key)?.release()
        }

        // telegraph halos
        glowSphere?.let { glow ->
            for (p in game.predatorAI.predators) {
                if (p.state != AIState.TELEGRAPH && p.stunTimer <= 0f) continue
                val radius = if (p.spec.isBoss) 5.4f else 3.2f
                val pulse = 0.85f + 0.25f * sin(elapsed * 22f)
                Matrix.setIdentityM(model, 0)
                Matrix.translateM(model, 0, p.x, p.y, p.z)
                Matrix.scaleM(model, 0, radius * pulse, radius * pulse, radius * pulse)
                program.setFloat("uEmissive", 0.85f)
                program.setMat4("uModel", model)
                glow.draw(program.program, aPos, aNormal, aColor)
                program.setFloat("uEmissive", 0f)
            }
        }
        if (dt < 0f) Unit
    }

    /** Contact shadows following the "shadowQuality" graphics setting. */
    private fun drawBlobShadows(program: ShaderProgram) {
        val quality = game.save.settings.graphics.shadowQuality
        if (quality == "off") return
        val mesh = shadowMesh ?: return
        val radius = if (quality == "high") 2.8f else 2.1f
        val s = game.flightController.state
        program.setFloat("uEmissive", 0f)
        program.setFloat("uDetailStrength", 0f)

        val ground = game.worldGen.sampleTerrainHeight(s.x, s.z)
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, s.x, ground + 0.07f, s.z)
        Matrix.scaleM(model, 0, radius, 0.05f, radius)
        mesh.draw(program, model)

        for (p in game.predatorAI.predators) {
            if (p.state == AIState.RETREAT) continue
            val py = game.worldGen.sampleTerrainHeight(p.x, p.z)
            if (p.y - py > 60f) continue
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, p.x, py + 0.07f, p.z)
            val pr = radius * (if (p.spec.isBoss) 1.6f else 0.8f)
            Matrix.scaleM(model, 0, pr, 0.05f, pr)
            mesh.draw(program, model)
        }
        program.setFloat("uDetailStrength", 0.22f)
    }

    /** Phantom decoy mirage and the allied falcon summoned by Wingmate Assist. */
    private fun drawSupportActors(program: ShaderProgram) {
        val decoy = game.combatMgr.decoyPos
        val decoyMesh = decoyGlow
        if (decoy != null && decoyMesh != null) {
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, decoy[0], decoy[1], decoy[2])
            val pulse = 1.1f + 0.15f * sin(elapsed * 6f)
            Matrix.scaleM(model, 0, pulse, pulse * 0.7f, pulse)
            program.setFloat("uEmissive", 0.85f)
            decoyMesh.draw(program, model)
            program.setFloat("uEmissive", 0f)
        }

        val companion = companionGlow
        if (game.combatMgr.companionActiveTimer > 0f && companion != null) {
            val s = game.flightController.state
            val rightX = cos(s.heading)
            val rightZ = -sin(s.heading)
            val fwdX = -sin(s.heading)
            val fwdZ = -cos(s.heading)
            val bob = sin(elapsed * 7f) * 0.6f
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(
                model, 0,
                s.x + rightX * 3.2f + fwdX * 2.4f,
                s.y + 0.8f + bob,
                s.z + rightZ * 3.2f + fwdZ * 2.4f
            )
            Matrix.scaleM(model, 0, 1.2f, 0.6f, 1.2f)
            program.setFloat("uEmissive", 0.75f)
            companion.draw(program, model)
            program.setFloat("uEmissive", 0f)
        }
    }

    private fun drainVfx(particles: ParticleSystem) {
        val qualityScale = when (game.save.settings.graphics.effectsQuality) {
            "low" -> 0.4f
            "medium" -> 0.7f
            else -> 1f
        }
        while (game.vfxQueue.isNotEmpty()) {
            val spawn = game.vfxQueue.removeAt(0)
            val count = (spawn.count * qualityScale).toInt().coerceAtLeast(2)
            when (spawn.type) {
                VfxType.BURST -> particles.spawn(
                    spawn.x, spawn.y, spawn.z, spawn.color, count, spawn.speed
                )
                VfxType.SHOCKWAVE -> {
                    particles.spawn(
                        spawn.x, spawn.y, spawn.z, spawn.color,
                        max(8, count * 12), spawn.speed, 0.65f, 0.55f, 2.6f, -0.6f
                    )
                }
                VfxType.COLLECT_POP -> particles.spawn(
                    spawn.x, spawn.y, spawn.z, spawn.color, count, spawn.speed,
                    0.6f, 0.5f, 2f, 1.4f
                )
            }
        }
    }

    private fun spawnWeather(particles: ParticleSystem, blend: BiomeBlend, dt: Float) {
        weatherSpawnTimer -= dt
        if (weatherSpawnTimer > 0f) return
        val weather = game.biomeManager.currentWeather
        val rate = when (weather) {
            Weather.RAIN -> 0.02f
            Weather.SNOW -> 0.035f
            Weather.SANDSTORM -> 0.02f
            Weather.EMBERS -> 0.03f
            Weather.WIND_GUSTS -> 0.05f
            Weather.CLEAR -> 0.06f
        }
        weatherSpawnTimer = rate
        val rng = Math.random().toFloat()
        val ox = camX + (rng - 0.5f) * 60f
        val oz = camZ + (Math.random().toFloat() - 0.5f) * 60f
        val oy = camY + 8f + Math.random().toFloat() * 22f

        when (weather) {
            Weather.RAIN -> particles.spawnStream(
                ox, oy, oz, 0f, -26f, 0f, 0x9db8d6, 0.7f, 0.22f
            )
            Weather.SNOW -> particles.spawnStream(
                ox, oy, oz, 1.4f, -4.5f, 0.8f, 0xf2f7ff, 2.4f, 0.3f, -0.4f
            )
            Weather.SANDSTORM -> particles.spawnStream(
                ox, oy, oz, -18f, -1.5f, 4f, 0xd8b078, 1.1f, 0.35f
            )
            Weather.EMBERS -> particles.spawnStream(
                ox, oy - 8f, oz, 1.5f, 5.5f, 1.2f, 0xf97316, 2.2f, 0.3f, 1.2f
            )
            Weather.WIND_GUSTS -> particles.spawnStream(
                ox, oy, oz, -16f, 0.5f, 6f, 0xe2e8f0, 0.9f, 0.16f
            )
            Weather.CLEAR -> {
                if (blend.hasWater) particles.spawnStream(
                    ox, camY - 6f, oz, 0.6f, 1.8f, 0.4f, 0xdbeafe, 1.6f, 0.16f, 0.6f
                )
            }
        }
    }

    private fun spawnTrail(particles: ParticleSystem, dt: Float) {
        if (game.status != GameStatus.PLAYING) return
        val s = game.flightController.state
        trailSpawnTimer -= dt
        if (trailSpawnTimer > 0f) return
        trailSpawnTimer = 0.035f
        val rig = birdRig ?: return
        val color = rig.trailColor()
        val left = rig.leftWingTip()
        val right = rig.rightWingTip()
        val fast = s.machBoostTimer > 0f
        particles.spawnStream(
            left[0], left[1], left[2],
            -s.vx * 0.12f, 0.4f, -s.vz * 0.12f,
            color, if (fast) 0.85f else 0.55f, if (fast) 0.42f else 0.26f
        )
        particles.spawnStream(
            right[0], right[1], right[2],
            -s.vx * 0.12f, 0.4f, -s.vz * 0.12f,
            color, if (fast) 0.85f else 0.55f, if (fast) 0.42f else 0.26f
        )
    }

    fun releaseAll() {
        terrain?.clear()
        sky?.release()
        particles?.release()
        birdRig?.release()
        beacon?.release()
        glowSphere?.release()
        decoyGlow?.release()
        companionGlow?.release()
        shadowMesh?.release()
        if (detailTexture != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(detailTexture), 0)
            detailTexture = 0
        }
        for (rig in predatorRigs.values) rig.release()
        predatorRigs.clear()
    }

    /** Uploads the procedural surface grain once, with mipmaps and repeat wrap. */
    private fun createDetailTexture(): Int {
        val pixels = TextureAtlas.buildPixels()
        val buffer = java.nio.ByteBuffer.allocateDirect(pixels.size * 4)
            .order(java.nio.ByteOrder.nativeOrder()).asIntBuffer()
        buffer.put(pixels).position(0)

        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA,
            TextureAtlas.SIZE, TextureAtlas.SIZE, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buffer
        )
        GLES30.glTexParameteri(
            GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR
        )
        GLES30.glTexParameteri(
            GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR
        )
        GLES30.glTexParameteri(
            GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT
        )
        GLES30.glTexParameteri(
            GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT
        )
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return ids[0]
    }

    fun recreateBirdRig() {
        val program = sceneProgram ?: return
        birdRig?.release()
        birdRig = BirdRig(
            program,
            Catalog.bird(game.save.selectedBird),
            game.save.customizationFor(game.save.selectedBird)
        )
    }

    fun surfaceWidth(): Int = width
    fun surfaceHeight(): Int = height

    private fun unusedTan(): Float = tan(0.5f)
}

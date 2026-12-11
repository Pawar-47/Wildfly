package com.skybound.wildhorizons.gl

import android.opengl.GLES30
import com.skybound.wildhorizons.core.AIState
import com.skybound.wildhorizons.core.ActivePredator
import com.skybound.wildhorizons.core.BirdCustomization
import com.skybound.wildhorizons.core.BirdId
import com.skybound.wildhorizons.core.BirdSpec
import com.skybound.wildhorizons.core.Catalog
import com.skybound.wildhorizons.core.FlightTelemetry
import com.skybound.wildhorizons.core.PredatorId
import com.skybound.wildhorizons.core.PredatorSpec
import com.skybound.wildhorizons.core.Pattern
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

// ---------------------------------------------------------------------------
// Procedural articulated bird & predator models — native port of the original
// BirdMeshBuilder / PredatorMeshBuilder silhouettes.
// ---------------------------------------------------------------------------

class BirdRig(
    program: ShaderProgram,
    private val species: BirdSpec,
    customization: BirdCustomization
) {

    private val aPos = GLES30.glGetAttribLocation(program.program, "aPos")
    private val aNormal = GLES30.glGetAttribLocation(program.program, "aNormal")
    private val aColor = GLES30.glGetAttribLocation(program.program, "aColor")
    private val prog = program.program

    private val body: Mesh
    private val head: Mesh
    private val beak: Mesh
    private val leftWing: Mesh
    private val rightWing: Mesh
    private val leftWingOuter: Mesh
    private val rightWingOuter: Mesh
    private val tail: Mesh
    private val crest: Mesh?
    private val collar: Mesh?
    private val ribbon: Mesh?
    private val speciesExtras: Mesh?

    var primaryColor: Int = customization.primary
        private set
    var secondaryColor: Int = customization.secondary
        private set
    var accentColor: Int = customization.accent
        private set

    private val accessoryId = customization.accessoryId
    private val trailId = customization.trailId

    init {
        val primary = customization.primary
        val secondary = customization.secondary
        val accent = customization.accent

        body = MeshBuilder().apply {
            sphere(0f, 0f, 0f, 0.30f, 0.26f, 0.86f, primary, 5, 8)
            // chest plumage
            sphere(0f, -0.06f, -0.34f, 0.24f, 0.2f, 0.34f, secondary, 4, 6)
            // shoulders
            box(-0.24f, 0.04f, -0.1f, 0.1f, 0.09f, 0.24f, shade(primary, 0.92f))
            box(0.24f, 0.04f, -0.1f, 0.1f, 0.09f, 0.24f, shade(primary, 0.92f))
        }.build(prog)

        head = MeshBuilder().apply {
            sphere(0f, 0.1f, -0.62f, 0.19f, 0.18f, 0.22f, shade(primary, 1.1f), 4, 6)
            // eye band
            box(0f, 0.14f, -0.7f, 0.16f, 0.03f, 0.06f, accent)
        }.build(prog)

        beak = MeshBuilder().apply {
            box(0f, 0.08f, -0.86f, 0.06f, 0.05f, 0.12f, 0xf5b942)
        }.build(prog)

        leftWing = MeshBuilder().apply {
            box(-0.36f, 0f, 0.02f, 0.36f, 0.022f, 0.42f, secondary)
            box(-0.5f, 0.0f, -0.24f, 0.22f, 0.02f, 0.18f, shade(secondary, 1.06f))
            box(-0.24f, 0f, 0.36f, 0.18f, 0.02f, 0.14f, accent, accent)
        }.build(prog)

        rightWing = MeshBuilder().apply {
            box(0.36f, 0f, 0.02f, 0.36f, 0.022f, 0.42f, secondary)
            box(0.5f, 0.0f, -0.24f, 0.22f, 0.02f, 0.18f, shade(secondary, 1.06f))
            box(0.24f, 0f, 0.36f, 0.18f, 0.02f, 0.14f, accent, accent)
        }.build(prog)

        leftWingOuter = MeshBuilder().apply {
            box(-0.34f, 0f, 0f, 0.34f, 0.018f, 0.3f, shade(secondary, 0.96f))
            box(-0.6f, 0f, 0.1f, 0.24f, 0.016f, 0.16f, accent, accent)
            box(-0.66f, 0f, -0.1f, 0.16f, 0.014f, 0.12f, accent, accent)
        }.build(prog)

        rightWingOuter = MeshBuilder().apply {
            box(0.34f, 0f, 0f, 0.34f, 0.018f, 0.3f, shade(secondary, 0.96f))
            box(0.6f, 0f, 0.1f, 0.24f, 0.016f, 0.16f, accent, accent)
            box(0.66f, 0f, -0.1f, 0.16f, 0.014f, 0.12f, accent, accent)
        }.build(prog)

        tail = MeshBuilder().apply {
            box(0f, 0f, 0.86f, 0.1f, 0.02f, 0.3f, shade(primary, 1.04f))
            box(-0.16f, 0f, 0.9f, 0.1f, 0.018f, 0.24f, accent)
            box(0.16f, 0f, 0.9f, 0.1f, 0.018f, 0.24f, accent)
        }.build(prog)

        crest = when (accessoryId) {
            "sun_crest" -> MeshBuilder().apply {
                cone(0f, 0.24f, -0.62f, 0.07f, 0.22f, 0xfbbf24, 5)
            }.build(prog)
            else -> null
        }

        collar = when (accessoryId) {
            "sky_scarf" -> MeshBuilder().apply {
                box(0f, 0.02f, -0.42f, 0.2f, 0.08f, 0.16f, 0x38bdf8)
            }.build(prog)
            "jade_amulet" -> MeshBuilder().apply {
                box(0f, -0.02f, -0.44f, 0.14f, 0.06f, 0.12f, 0x10b981)
            }.build(prog)
            else -> null
        }

        ribbon = if (accessoryId == "ribbon_tail") MeshBuilder().apply {
            box(-0.14f, 0f, 1.1f, 0.05f, 0.012f, 0.22f, 0xe879f9)
            box(0.14f, 0f, 1.1f, 0.05f, 0.012f, 0.22f, 0xe879f9)
        }.build(prog) else null

        // Species-specific silhouette details
        speciesExtras = when (species.id) {
            BirdId.HUMMINGBIRD -> MeshBuilder().apply {
                box(0f, 0.08f, -1.02f, 0.03f, 0.03f, 0.24f, 0xf5d47a)
                box(0f, 0.02f, -0.22f, 0.12f, 0.1f, 0.28f, shade(secondary, 1.18f))
            }.build(prog)
            BirdId.EAGLE -> MeshBuilder().apply {
                box(-0.36f, 0.02f, -0.12f, 0.18f, 0.06f, 0.34f, shade(secondary, 0.9f))
                box(0.36f, 0.02f, -0.12f, 0.18f, 0.06f, 0.34f, shade(secondary, 0.9f))
                box(0f, 0.06f, -0.88f, 0.08f, 0.06f, 0.14f, 0xd9a03a)
            }.build(prog)
            BirdId.OWL -> MeshBuilder().apply {
                sphere(0f, 0.12f, -0.74f, 0.245f, 0.225f, 0.06f, shade(primary, 1.16f), 3, 6)
                box(-0.17f, 0.13f, -0.79f, 0.05f, 0.04f, 0.03f, 0x111827)
                box(0.17f, 0.13f, -0.79f, 0.05f, 0.04f, 0.03f, 0x111827)
            }.build(prog)
            BirdId.PARROT -> MeshBuilder().apply {
                box(0f, 0.04f, -0.94f, 0.06f, 0.1f, 0.13f, 0xfacc15)
                box(0f, 0.2f, -0.62f, 0.12f, 0.06f, 0.16f, 0x3b82f6)
            }.build(prog)
            BirdId.PHOENIX -> MeshBuilder().apply {
                box(-0.1f, 0f, 1.24f, 0.05f, 0.02f, 0.44f, 0xf97316)
                box(0.1f, 0f, 1.24f, 0.05f, 0.02f, 0.44f, 0xfbbf24)
                box(0f, 0.23f, -0.6f, 0.06f, 0.13f, 0.1f, 0xfde047)
            }.build(prog)
            else -> null
        }
    }

    fun trailColor(): Int = Catalog.trail(trailId).color

    private val scratchRoot = FloatArray(16)
    private val scratchPart = FloatArray(16)
    private val scratchOuter = FloatArray(16)
    private val scratchTmp = FloatArray(16)

    private var poseCache: FloatArray = Mat.identity()
    private var wingFlap = 0f
    private var wingSweep = 0f

    fun updatePose(
        x: Float, y: Float, z: Float,
        heading: Float, pitch: Float, roll: Float,
        wingPhase: Float, wingSweep: Float, flapIntensity: Float, barrelRoll: Float
    ) {
        val scale = species.wingspanScale * 1.35f
        val lengthScale = species.bodyLengthScale * 1.35f
        val handedness = 1f

        val yawDeg = (heading * 180f / PI.toFloat())
        for (i in 0..15) scratchRoot[i] = 0f
        scratchRoot[15] = 1f
        android.opengl.Matrix.translateM(scratchRoot, 0, x, y, z)
        android.opengl.Matrix.rotateM(scratchRoot, 0, yawDeg, 0f, 1f, 0f)
        android.opengl.Matrix.rotateM(scratchRoot, 0, roll * 180f / PI.toFloat(), 0f, 0f, 1f)
        android.opengl.Matrix.rotateM(
            scratchRoot, 0, (barrelRoll * 180f / PI.toFloat()), 0f, 0f, 1f
        )
        android.opengl.Matrix.rotateM(scratchRoot, 0, pitch * 180f / PI.toFloat(), 1f, 0f, 0f)
        android.opengl.Matrix.scaleM(scratchRoot, 0, scale, scale, lengthScale)

        poseCache = scratchRoot.copyOf()
        this.wingSweep = wingSweep
        val amplitude = 0.35f + flapIntensity * 0.75f
        wingFlap = sin(wingPhase) * amplitude * handedness
    }

    fun draw(program: ShaderProgram) {
        val root = poseCache
        program.setMat4("uModel", root)
        body.draw(prog, aPos, aNormal, aColor)
        head.draw(prog, aPos, aNormal, aColor)
        beak.draw(prog, aPos, aNormal, aColor)
        tail.draw(prog, aPos, aNormal, aColor)
        crest?.let {
            program.setMat4("uModel", root)
            it.draw(prog, aPos, aNormal, aColor)
        }
        collar?.let {
            program.setMat4("uModel", root)
            it.draw(prog, aPos, aNormal, aColor)
        }
        ribbon?.let {
            program.setMat4("uModel", root)
            it.draw(prog, aPos, aNormal, aColor)
        }
        speciesExtras?.let {
            program.setMat4("uModel", root)
            it.draw(prog, aPos, aNormal, aColor)
        }

        val sweepAngle = wingSweep * 48f
        val flapDeg = wingFlap * 180f / PI.toFloat()

        // left wing chain
        android.opengl.Matrix.setIdentityM(scratchPart, 0)
        android.opengl.Matrix.translateM(scratchPart, 0, -0.2f, 0.03f, -0.05f)
        android.opengl.Matrix.rotateM(scratchPart, 0, sweepAngle, 0f, 1f, 0f)
        android.opengl.Matrix.rotateM(scratchPart, 0, flapDeg, 0f, 0f, 1f)
        android.opengl.Matrix.multiplyMM(scratchTmp, 0, root, 0, scratchPart, 0)
        program.setMat4("uModel", scratchTmp)
        leftWing.draw(prog, aPos, aNormal, aColor)

        android.opengl.Matrix.setIdentityM(scratchOuter, 0)
        android.opengl.Matrix.translateM(scratchOuter, 0, -0.7f, 0f, 0f)
        android.opengl.Matrix.rotateM(scratchOuter, 0, flapDeg * 0.42f, 0f, 0f, 1f)
        android.opengl.Matrix.multiplyMM(scratchPart, 0, scratchTmp, 0, scratchOuter, 0)
        program.setMat4("uModel", scratchPart)
        leftWingOuter.draw(prog, aPos, aNormal, aColor)

        // right wing chain
        android.opengl.Matrix.setIdentityM(scratchPart, 0)
        android.opengl.Matrix.translateM(scratchPart, 0, 0.2f, 0.03f, -0.05f)
        android.opengl.Matrix.rotateM(scratchPart, 0, -sweepAngle, 0f, 1f, 0f)
        android.opengl.Matrix.rotateM(scratchPart, 0, -flapDeg, 0f, 0f, 1f)
        android.opengl.Matrix.multiplyMM(scratchTmp, 0, root, 0, scratchPart, 0)
        program.setMat4("uModel", scratchTmp)
        rightWing.draw(prog, aPos, aNormal, aColor)

        android.opengl.Matrix.setIdentityM(scratchOuter, 0)
        android.opengl.Matrix.translateM(scratchOuter, 0, 0.7f, 0f, 0f)
        android.opengl.Matrix.rotateM(scratchOuter, 0, -flapDeg * 0.42f, 0f, 0f, 1f)
        android.opengl.Matrix.multiplyMM(scratchPart, 0, scratchTmp, 0, scratchOuter, 0)
        program.setMat4("uModel", scratchPart)
        rightWingOuter.draw(prog, aPos, aNormal, aColor)
    }

    fun leftWingTip(): FloatArray {
        val p = Mat.transformPoint(poseCache, -1.35f * species.wingspanScale, 0f, 0f)
        return floatArrayOf(p[0], p[1], p[2])
    }

    fun rightWingTip(): FloatArray {
        val p = Mat.transformPoint(poseCache, 1.35f * species.wingspanScale, 0f, 0f)
        return floatArrayOf(p[0], p[1], p[2])
    }

    fun release() {
        body.release(); head.release(); beak.release()
        leftWing.release(); rightWing.release()
        leftWingOuter.release(); rightWingOuter.release()
        tail.release(); crest?.release(); collar?.release(); ribbon?.release()
        speciesExtras?.release()
    }

    fun pose(): FloatArray = poseCache
}

// ---------------------------------------------------------------------------
// Predator rigs
// ---------------------------------------------------------------------------

class PredatorRig(program: ShaderProgram, private val spec: PredatorSpec) {

    private val aPos = GLES30.glGetAttribLocation(program.program, "aPos")
    private val aNormal = GLES30.glGetAttribLocation(program.program, "aNormal")
    private val aColor = GLES30.glGetAttribLocation(program.program, "aColor")
    private val prog = program.program

    private val body: Mesh
    private val head: Mesh
    private val leftWing: Mesh
    private val rightWing: Mesh
    private val tail: Mesh
    private val crest: Mesh?
    private val speciesExtras: Mesh?

    init {
        val primary = spec.primary
        val accent = spec.accent

        body = MeshBuilder().apply {
            sphere(0f, 0f, 0f, 0.34f, 0.3f, 0.95f, primary, 4, 7)
            box(0f, -0.1f, -0.3f, 0.24f, 0.12f, 0.3f, shade(primary, 1.12f))
            box(-0.28f, 0.06f, -0.05f, 0.12f, 0.1f, 0.26f, shade(accent, 0.9f))
            box(0.28f, 0.06f, -0.05f, 0.12f, 0.1f, 0.26f, shade(accent, 0.9f))
        }.build(prog)

        head = MeshBuilder().apply {
            sphere(0f, 0.12f, -0.72f, 0.2f, 0.19f, 0.24f, shade(primary, 1.16f), 4, 6)
            box(0f, 0.16f, -0.84f, 0.16f, 0.04f, 0.05f, accent)
            box(0f, 0.06f, -0.95f, 0.05f, 0.05f, 0.13f, 0xe0b25a)
        }.build(prog)

        leftWing = MeshBuilder().apply {
            box(-0.5f, 0f, 0.05f, 0.5f, 0.03f, 0.55f, shade(accent, 0.92f))
            box(-1.0f, 0f, 0.16f, 0.34f, 0.024f, 0.4f, accent)
            box(-0.4f, 0f, 0.5f, 0.2f, 0.02f, 0.22f, shade(accent, 0.8f))
        }.build(prog)

        rightWing = MeshBuilder().apply {
            box(0.5f, 0f, 0.05f, 0.5f, 0.03f, 0.55f, shade(accent, 0.92f))
            box(1.0f, 0f, 0.16f, 0.34f, 0.024f, 0.4f, accent)
            box(0.4f, 0f, 0.5f, 0.2f, 0.02f, 0.22f, shade(accent, 0.8f))
        }.build(prog)

        tail = MeshBuilder().apply {
            box(0f, 0f, 0.95f, 0.16f, 0.02f, 0.42f, shade(primary, 1.05f))
            box(0f, 0f, 1.2f, 0.3f, 0.02f, 0.18f, accent)
        }.build(prog)

        crest = if (spec.isBoss) MeshBuilder().apply {
            cone(0f, 0.26f, -0.7f, 0.09f, 0.45f, accent, 5)
            cone(-0.14f, 0.26f, -0.6f, 0.07f, 0.3f, shade(accent, 0.9f), 4)
            cone(0.14f, 0.26f, -0.6f, 0.07f, 0.3f, shade(accent, 0.9f), 4)
        }.build(prog) else null

        // Species-specific silhouettes
        speciesExtras = when (spec.id) {
            PredatorId.GIANT_BAT -> MeshBuilder().apply {
                box(-0.5f, 0f, 0.1f, 0.5f, 0.012f, 0.44f, shade(accent, 0.78f))
                box(0.5f, 0f, 0.1f, 0.5f, 0.012f, 0.44f, shade(accent, 0.78f))
                box(-0.09f, 0.26f, -0.72f, 0.02f, 0.13f, 0.04f, 0x2b1e24)
                box(0.09f, 0.26f, -0.72f, 0.02f, 0.13f, 0.04f, 0x2b1e24)
            }.build(prog)
            PredatorId.OWL_PREDATOR -> MeshBuilder().apply {
                sphere(0f, 0.14f, -0.8f, 0.24f, 0.22f, 0.06f, shade(accent, 1.1f), 3, 6)
            }.build(prog)
            PredatorId.RAVEN -> MeshBuilder().apply {
                box(0f, 0f, 1.34f, 0.22f, 0.02f, 0.2f, shade(primary, 0.9f))
            }.build(prog)
            PredatorId.FALCON -> MeshBuilder().apply {
                box(0f, -0.04f, -0.22f, 0.22f, 0.06f, 0.3f, shade(accent, 1.05f))
            }.build(prog)
            else -> null
        }
    }

    private val rootM = FloatArray(16)
    private val wingM = FloatArray(16)
    private val tmpM = FloatArray(16)

    fun draw(
        p: ActivePredator,
        program: ShaderProgram,
        flashing: Boolean
    ) {
        val scale = spec.scale
        android.opengl.Matrix.setIdentityM(rootM, 0)
        android.opengl.Matrix.translateM(rootM, 0, p.x, p.y, p.z)
        android.opengl.Matrix.rotateM(rootM, 0, p.yaw * 180f / PI.toFloat(), 0f, 1f, 0f)
        android.opengl.Matrix.rotateM(rootM, 0, p.roll * 180f / PI.toFloat(), 0f, 0f, 1f)
        android.opengl.Matrix.rotateM(rootM, 0, p.pitch * 180f / PI.toFloat(), 1f, 0f, 0f)
        android.opengl.Matrix.scaleM(rootM, 0, scale, scale, scale)

        val flap = sin(p.wingPhase) * 0.5f * 180f / PI.toFloat()
        val telegraph = p.state == AIState.TELEGRAPH
        val emissive = when {
            p.stunTimer > 0f -> 0.75f
            telegraph -> 0.55f + 0.35f * (1f - min(1f, max(0f, p.stateTimer / max(0.01f, p.telegraphDuration))))
            p.confusedTimer > 0f -> 0.5f
            flashing -> 0.8f
            else -> 0f
        }
        program.setFloat("uEmissive", emissive)

        program.setMat4("uModel", rootM)
        body.draw(prog, aPos, aNormal, aColor)
        head.draw(prog, aPos, aNormal, aColor)
        tail.draw(prog, aPos, aNormal, aColor)
        crest?.let { it.draw(prog, aPos, aNormal, aColor) }
        speciesExtras?.let { it.draw(prog, aPos, aNormal, aColor) }

        android.opengl.Matrix.setIdentityM(wingM, 0)
        android.opengl.Matrix.translateM(wingM, 0, -0.24f, 0.02f, 0f)
        android.opengl.Matrix.rotateM(wingM, 0, flap, 0f, 0f, 1f)
        val sweepDeg = if (p.state == AIState.ATTACK) 26f else 8f
        android.opengl.Matrix.rotateM(wingM, 0, sweepDeg, 0f, 1f, 0f)
        android.opengl.Matrix.multiplyMM(tmpM, 0, rootM, 0, wingM, 0)
        program.setMat4("uModel", tmpM)
        leftWing.draw(prog, aPos, aNormal, aColor)

        android.opengl.Matrix.setIdentityM(wingM, 0)
        android.opengl.Matrix.translateM(wingM, 0, 0.24f, 0.02f, 0f)
        android.opengl.Matrix.rotateM(wingM, 0, -flap, 0f, 0f, 1f)
        android.opengl.Matrix.rotateM(wingM, 0, -sweepDeg, 0f, 1f, 0f)
        android.opengl.Matrix.multiplyMM(tmpM, 0, rootM, 0, wingM, 0)
        program.setMat4("uModel", tmpM)
        rightWing.draw(prog, aPos, aNormal, aColor)

        program.setFloat("uEmissive", 0f)
    }

    fun release() {
        body.release(); head.release(); leftWing.release(); rightWing.release()
        tail.release(); crest?.release()
        speciesExtras?.release()
    }
}

/** Small shared billboard-free glow sphere used for telegraphs and beacons. */
class GlowMesh(program: ShaderProgram, color: Int, radius: Float, detail: Int = 3) {
    private val aPos = GLES30.glGetAttribLocation(program.program, "aPos")
    private val aNormal = GLES30.glGetAttribLocation(program.program, "aNormal")
    private val aColor = GLES30.glGetAttribLocation(program.program, "aColor")
    private val prog = program.program
    private val mesh = MeshBuilder().apply {
        sphere(0f, 0f, 0f, radius, radius, radius, color, detail + 1, 6)
    }.build(prog)

    fun draw(program: ShaderProgram, m: FloatArray) {
        program.setMat4("uModel", m)
        mesh.draw(prog, aPos, aNormal, aColor)
    }

    fun release() = mesh.release()
}

/** Species-independent colour lookup used by the menu and character screens. */
object BirdPalette {
    fun colorsFor(birdId: BirdId): Triple<Int, Int, Int> {
        val spec = Catalog.bird(birdId)
        return Triple(spec.primary, spec.secondary, spec.accent)
    }
}

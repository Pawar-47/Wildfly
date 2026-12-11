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
// Procedural articulated bird & predator models.
// Bird geometry rewritten for closer visual parity with the original
// Three.js BirdMeshBuilder (multi-part body, tapered wings, head detail).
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
    private val leftWingInner: Mesh
    private val rightWingInner: Mesh
    private val leftWingOuter: Mesh
    private val rightWingOuter: Mesh
    private val tail: Mesh
    private val legs: Mesh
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
        val beakColor = when (species.id) {
            BirdId.PARROT -> 0xe09020
            BirdId.HUMMINGBIRD -> 0xd97706
            else -> 0xd99b26
        }
        val irisColor = when (species.id) {
            BirdId.OWL -> 0xf59e0b
            else -> 0x5c3a1e
        }

        body = MeshBuilder().apply {
            sphere(0f, 0.02f, 0.05f, 0.28f, 0.24f, 0.78f, primary, 6, 10)
            sphere(0f, -0.08f, -0.28f, 0.22f, 0.18f, 0.36f, secondary, 5, 8)
            sphere(0f, 0.10f, 0.18f, 0.24f, 0.14f, 0.30f, shade(primary, 0.94f), 4, 8)
            sphere(-0.22f, 0.06f, -0.05f, 0.12f, 0.10f, 0.18f, shade(primary, 0.90f), 3, 6)
            sphere(0.22f, 0.06f, -0.05f, 0.12f, 0.10f, 0.18f, shade(primary, 0.90f), 3, 6)
        }.build(prog)

        head = MeshBuilder().apply {
            sphere(0f, 0.12f, -0.72f, 0.20f, 0.18f, 0.24f, shade(primary, 1.08f), 5, 8)
            sphere(0f, 0.02f, -0.48f, 0.16f, 0.12f, 0.18f, secondary, 4, 6)
            for (side in listOf(-1f, 1f)) {
                sphere(side * 0.14f, 0.16f, -0.86f, 0.045f, 0.045f, 0.035f, irisColor, 3, 5)
                sphere(side * 0.155f, 0.165f, -0.90f, 0.028f, 0.028f, 0.022f, 0x0a0c12, 2, 4)
                sphere(side * 0.16f, 0.175f, -0.91f, 0.012f, 0.012f, 0.010f, 0xffffff, 2, 3)
                box(side * 0.12f, 0.20f, -0.82f, 0.05f, 0.018f, 0.06f, shade(primary, 0.85f))
            }
            cone(0f, 0.08f, -0.96f, 0.055f, 0.22f, beakColor, 8)
            box(0f, 0.02f, -0.98f, 0.04f, 0.025f, 0.12f, shade(beakColor, 0.82f))
        }.build(prog)

        leftWingInner = buildWingSegment(-1f, secondary, primary, accent, false)
        rightWingInner = buildWingSegment(1f, secondary, primary, accent, false)
        leftWingOuter = buildWingSegment(-1f, primary, accent, accent, true)
        rightWingOuter = buildWingSegment(1f, primary, accent, accent, true)

        tail = MeshBuilder().apply {
            taperedBlade(0f, 0f, 0.85f, 0.10f, 0.02f, 0.55f, shade(primary, 1.05f))
            for (i in 1..3) {
                val t = i / 3.5f
                val x = 0.08f + t * 0.18f
                val z = 0.88f + t * 0.08f
                val len = 0.48f - t * 0.10f
                val col = if (i % 2 == 0) accent else shade(primary, 0.96f)
                taperedBlade(-x, 0f, z, 0.07f - t * 0.015f, 0.016f, len, col)
                taperedBlade(x, 0f, z, 0.07f - t * 0.015f, 0.016f, len, col)
            }
            box(0f, 0.025f, 0.78f, 0.14f, 0.012f, 0.18f, secondary)
        }.build(prog)

        legs = MeshBuilder().apply {
            for (side in listOf(-1f, 1f)) {
                box(side * 0.10f, -0.22f, 0.05f, 0.04f, 0.08f, 0.06f, shade(primary, 0.78f))
                box(side * 0.10f, -0.36f, 0.02f, 0.03f, 0.08f, 0.04f, shade(0x3b2f26, 1.0f))
                box(side * 0.10f, -0.44f, -0.02f, 0.05f, 0.02f, 0.06f, 0x2a2118)
            }
        }.build(prog)

        crest = when (accessoryId) {
            "sun_crest" -> MeshBuilder().apply {
                cone(0f, 0.28f, -0.70f, 0.06f, 0.22f, 0xfbbf24, 6)
                cone(-0.06f, 0.26f, -0.66f, 0.04f, 0.14f, 0xf59e0b, 5)
                cone(0.06f, 0.26f, -0.66f, 0.04f, 0.14f, 0xf59e0b, 5)
            }.build(prog)
            "royal_crest" -> MeshBuilder().apply {
                cone(0f, 0.30f, -0.68f, 0.05f, 0.26f, accent, 5)
            }.build(prog)
            else -> null
        }

        collar = when (accessoryId) {
            "gold_collar" -> MeshBuilder().apply {
                sphere(0f, 0.02f, -0.42f, 0.20f, 0.06f, 0.10f, 0xfbbf24, 3, 8)
            }.build(prog)
            else -> null
        }

        ribbon = when (accessoryId) {
            "sky_ribbon" -> MeshBuilder().apply {
                taperedBlade(-0.08f, 0.08f, 0.70f, 0.04f, 0.01f, 0.40f, 0x38bdf8)
                taperedBlade(0.08f, 0.08f, 0.70f, 0.04f, 0.01f, 0.40f, 0x38bdf8)
            }.build(prog)
            else -> null
        }

        speciesExtras = when (species.id) {
            BirdId.OWL -> MeshBuilder().apply {
                sphere(0f, 0.14f, -0.78f, 0.26f, 0.22f, 0.08f, shade(primary, 1.15f), 4, 8)
                cone(-0.12f, 0.30f, -0.68f, 0.04f, 0.16f, shade(primary, 0.9f), 4)
                cone(0.12f, 0.30f, -0.68f, 0.04f, 0.16f, shade(primary, 0.9f), 4)
            }.build(prog)
            BirdId.PARROT -> MeshBuilder().apply {
                box(0f, 0.10f, -0.88f, 0.12f, 0.08f, 0.06f, 0x3b82f6)
            }.build(prog)
            BirdId.PHOENIX -> MeshBuilder().apply {
                taperedBlade(-0.12f, 0.02f, 1.15f, 0.05f, 0.015f, 0.55f, 0xf97316)
                taperedBlade(0.12f, 0.02f, 1.15f, 0.05f, 0.015f, 0.55f, 0xfbbf24)
                taperedBlade(0f, 0.04f, 1.25f, 0.04f, 0.012f, 0.48f, 0xfde047)
                cone(0f, 0.28f, -0.62f, 0.05f, 0.18f, 0xfde047, 5)
            }.build(prog)
            BirdId.HUMMINGBIRD -> MeshBuilder().apply {
                sphere(0f, 0.02f, -0.55f, 0.10f, 0.08f, 0.08f, 0x22d3ee, 3, 6)
            }.build(prog)
            BirdId.EAGLE -> MeshBuilder().apply {
                box(0f, 0.22f, -0.80f, 0.18f, 0.03f, 0.08f, shade(primary, 0.75f))
            }.build(prog)
            else -> null
        }
    }

    private fun buildWingSegment(
        side: Float,
        primary: Int,
        secondary: Int,
        accent: Int,
        outer: Boolean
    ): Mesh {
        return MeshBuilder().apply {
            val dir = side
            if (!outer) {
                taperedBlade(dir * 0.35f, 0.01f, 0.02f, 0.38f, 0.018f, 0.55f, primary)
                taperedBlade(dir * 0.28f, 0.025f, -0.18f, 0.22f, 0.014f, 0.28f, shade(primary, 1.08f))
                for (i in 0 until 5) {
                    val t = i / 4.5f
                    val x = dir * (0.20f + t * 0.55f)
                    val z = -0.05f + t * 0.08f
                    val col = if (i % 2 == 0) primary else secondary
                    taperedBlade(x, 0.005f + t * 0.008f, z, 0.10f - t * 0.012f, 0.012f, 0.42f - t * 0.06f, col)
                }
                for (i in 0 until 4) {
                    val t = i / 3.5f
                    val x = dir * (0.18f + t * 0.40f)
                    taperedBlade(x, 0.03f, -0.10f + t * 0.05f, 0.08f, 0.010f, 0.22f, accent)
                }
            } else {
                taperedBlade(dir * 0.40f, 0.01f, 0.05f, 0.32f, 0.015f, 0.48f, primary)
                taperedBlade(dir * 0.55f, 0.008f, 0.12f, 0.22f, 0.012f, 0.36f, shade(primary, 0.95f))
                for (i in 0 until 6) {
                    val t = i / 5.5f
                    val x = dir * (0.15f + t * 0.70f)
                    val z = -0.08f + t * 0.18f
                    val col = if (i >= 3) accent else primary
                    taperedBlade(x, 0.002f, z, 0.07f - t * 0.02f, 0.011f, 0.38f - t * 0.08f, col)
                }
                taperedBlade(dir * 0.12f, 0.04f, -0.22f, 0.06f, 0.010f, 0.18f, accent)
            }
        }.build(prog)
    }

    private fun MeshBuilder.taperedBlade(
        cx: Float, cy: Float, cz: Float,
        halfWidth: Float, halfThick: Float, length: Float,
        color: Int
    ) {
        val tipW = halfWidth * 0.18f
        val y0 = cy - halfThick
        val y1 = cy + halfThick
        val z0 = cz
        val z1 = cz + length * 0.55f
        val z2 = cz + length

        val r0 = floatArrayOf(cx - halfWidth, y0, z0)
        val r1 = floatArrayOf(cx + halfWidth, y0, z0)
        val r2 = floatArrayOf(cx + halfWidth, y1, z0)
        val r3 = floatArrayOf(cx - halfWidth, y1, z0)
        val m0 = floatArrayOf(cx - halfWidth * 0.7f, y0, z1)
        val m1 = floatArrayOf(cx + halfWidth * 0.7f, y0, z1)
        val m2 = floatArrayOf(cx + halfWidth * 0.7f, y1, z1)
        val m3 = floatArrayOf(cx - halfWidth * 0.7f, y1, z1)
        val t0 = floatArrayOf(cx - tipW, y0, z2)
        val t1 = floatArrayOf(cx + tipW, y0, z2)
        val t2 = floatArrayOf(cx + tipW, y1, z2)
        val t3 = floatArrayOf(cx - tipW, y1, z2)

        quad(r3, r2, m2, m3, shade(color, 1.12f), floatArrayOf(0f, 1f, 0f))
        quad(m3, m2, t2, t3, shade(color, 1.06f), floatArrayOf(0f, 1f, 0f))
        quad(r0, m0, m1, r1, shade(color, 0.78f), floatArrayOf(0f, -1f, 0f))
        quad(m0, t0, t1, m1, shade(color, 0.72f), floatArrayOf(0f, -1f, 0f))
        quad(r0, r3, m3, m0, shade(color, 0.90f))
        quad(m0, m3, t3, t0, shade(color, 0.88f))
        quad(r1, m1, m2, r2, shade(color, 0.92f))
        quad(m1, t1, t2, m2, shade(color, 0.90f))
        quad(t0, t3, t2, t1, shade(color, 0.85f))
        quad(r0, r1, r2, r3, shade(color, 0.95f))
    }

    fun trailColor(): Int = Catalog.trail(trailId).color

    private val scratchRoot = FloatArray(16)
    private val scratchPart = FloatArray(16)
    private val scratchOuter = FloatArray(16)
    private val scratchTmp = FloatArray(16)

    private var poseCache: FloatArray = Mat.identity()
    private var wingFlap = 0f
    private var wingSweep = 0f
    private var flapIntensity = 0f

    fun updatePose(
        x: Float, y: Float, z: Float,
        heading: Float, pitch: Float, roll: Float,
        wingPhase: Float, wingSweep: Float, flapIntensity: Float, barrelRoll: Float
    ) {
        val scale = species.wingspanScale * 1.45f
        val lengthScale = species.bodyLengthScale * 1.40f
        val yawDeg = (heading * 180f / PI.toFloat())
        for (i in 0..15) scratchRoot[i] = 0f
        scratchRoot[15] = 1f
        android.opengl.Matrix.translateM(scratchRoot, 0, x, y, z)
        android.opengl.Matrix.rotateM(scratchRoot, 0, yawDeg, 0f, 1f, 0f)
        android.opengl.Matrix.rotateM(scratchRoot, 0, roll * 180f / PI.toFloat(), 0f, 0f, 1f)
        android.opengl.Matrix.rotateM(scratchRoot, 0, (barrelRoll * 180f / PI.toFloat()), 0f, 0f, 1f)
        android.opengl.Matrix.rotateM(scratchRoot, 0, pitch * 180f / PI.toFloat(), 1f, 0f, 0f)
        android.opengl.Matrix.scaleM(scratchRoot, 0, scale, scale, lengthScale)
        poseCache = scratchRoot.copyOf()
        this.wingSweep = wingSweep
        this.flapIntensity = flapIntensity
        val amplitude = 0.42f + flapIntensity * 0.85f
        wingFlap = sin(wingPhase) * amplitude
    }

    fun draw(program: ShaderProgram) {
        val root = poseCache
        program.setMat4("uModel", root)
        body.draw(prog, aPos, aNormal, aColor)
        head.draw(prog, aPos, aNormal, aColor)
        tail.draw(prog, aPos, aNormal, aColor)
        legs.draw(prog, aPos, aNormal, aColor)
        crest?.let { program.setMat4("uModel", root); it.draw(prog, aPos, aNormal, aColor) }
        collar?.let { program.setMat4("uModel", root); it.draw(prog, aPos, aNormal, aColor) }
        ribbon?.let { program.setMat4("uModel", root); it.draw(prog, aPos, aNormal, aColor) }
        speciesExtras?.let { program.setMat4("uModel", root); it.draw(prog, aPos, aNormal, aColor) }

        val sweepAngle = wingSweep * 52f
        val flapDeg = wingFlap * 180f / PI.toFloat()
        val dihedral = 8f + flapIntensity * 6f

        android.opengl.Matrix.setIdentityM(scratchPart, 0)
        android.opengl.Matrix.translateM(scratchPart, 0, -0.18f, 0.04f, -0.02f)
        android.opengl.Matrix.rotateM(scratchPart, 0, sweepAngle, 0f, 1f, 0f)
        android.opengl.Matrix.rotateM(scratchPart, 0, flapDeg, 0f, 0f, 1f)
        android.opengl.Matrix.rotateM(scratchPart, 0, dihedral, 1f, 0f, 0f)
        android.opengl.Matrix.multiplyMM(scratchTmp, 0, root, 0, scratchPart, 0)
        program.setMat4("uModel", scratchTmp)
        leftWingInner.draw(prog, aPos, aNormal, aColor)

        android.opengl.Matrix.setIdentityM(scratchOuter, 0)
        android.opengl.Matrix.translateM(scratchOuter, 0, -0.72f, 0f, 0.02f)
        android.opengl.Matrix.rotateM(scratchOuter, 0, flapDeg * 0.55f, 0f, 0f, 1f)
        android.opengl.Matrix.rotateM(scratchOuter, 0, sweepAngle * 0.35f, 0f, 1f, 0f)
        android.opengl.Matrix.multiplyMM(scratchPart, 0, scratchTmp, 0, scratchOuter, 0)
        program.setMat4("uModel", scratchPart)
        leftWingOuter.draw(prog, aPos, aNormal, aColor)

        android.opengl.Matrix.setIdentityM(scratchPart, 0)
        android.opengl.Matrix.translateM(scratchPart, 0, 0.18f, 0.04f, -0.02f)
        android.opengl.Matrix.rotateM(scratchPart, 0, -sweepAngle, 0f, 1f, 0f)
        android.opengl.Matrix.rotateM(scratchPart, 0, -flapDeg, 0f, 0f, 1f)
        android.opengl.Matrix.rotateM(scratchPart, 0, dihedral, 1f, 0f, 0f)
        android.opengl.Matrix.multiplyMM(scratchTmp, 0, root, 0, scratchPart, 0)
        program.setMat4("uModel", scratchTmp)
        rightWingInner.draw(prog, aPos, aNormal, aColor)

        android.opengl.Matrix.setIdentityM(scratchOuter, 0)
        android.opengl.Matrix.translateM(scratchOuter, 0, 0.72f, 0f, 0.02f)
        android.opengl.Matrix.rotateM(scratchOuter, 0, -flapDeg * 0.55f, 0f, 0f, 1f)
        android.opengl.Matrix.rotateM(scratchOuter, 0, -sweepAngle * 0.35f, 0f, 1f, 0f)
        android.opengl.Matrix.multiplyMM(scratchPart, 0, scratchTmp, 0, scratchOuter, 0)
        program.setMat4("uModel", scratchPart)
        rightWingOuter.draw(prog, aPos, aNormal, aColor)
    }

    fun leftWingTip(): FloatArray {
        val m = poseCache
        val lx = -1.15f; val ly = 0.05f; val lz = 0.15f
        return floatArrayOf(
            m[0] * lx + m[4] * ly + m[8] * lz + m[12],
            m[1] * lx + m[5] * ly + m[9] * lz + m[13],
            m[2] * lx + m[6] * ly + m[10] * lz + m[14]
        )
    }

    fun rightWingTip(): FloatArray {
        val m = poseCache
        val lx = 1.15f; val ly = 0.05f; val lz = 0.15f
        return floatArrayOf(
            m[0] * lx + m[4] * ly + m[8] * lz + m[12],
            m[1] * lx + m[5] * ly + m[9] * lz + m[13],
            m[2] * lx + m[6] * ly + m[10] * lz + m[14]
        )
    }

    fun release() {
        body.release(); head.release()
        leftWingInner.release(); rightWingInner.release()
        leftWingOuter.release(); rightWingOuter.release()
        tail.release(); legs.release()
        crest?.release(); collar?.release(); ribbon?.release(); speciesExtras?.release()
    }
}

class PredatorRig(
    program: ShaderProgram,
    private val spec: PredatorSpec
) {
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
                box(0f, 0.06f, -0.88f, 0.08f, 0.06f, 0.14f, 0xd9a03a)
            }.build(prog)
            else -> null
        }
    }

    private val rootM = FloatArray(16)
    private val wingM = FloatArray(16)
    private val tmpM = FloatArray(16)

    fun draw(program: ShaderProgram, p: ActivePredator, emissive: Float = 0f) {
        for (i in 0..15) rootM[i] = 0f
        rootM[15] = 1f
        android.opengl.Matrix.translateM(rootM, 0, p.x, p.y, p.z)
        android.opengl.Matrix.rotateM(rootM, 0, p.yaw * 180f / PI.toFloat(), 0f, 1f, 0f)
        android.opengl.Matrix.rotateM(rootM, 0, p.pitch * 180f / PI.toFloat(), 1f, 0f, 0f)
        val scale = p.spec.scale
        android.opengl.Matrix.scaleM(rootM, 0, scale, scale, scale)

        val flap = sin(p.wingPhase) * 28f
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
        tail.release(); crest?.release(); speciesExtras?.release()
    }
}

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

object BirdPalette {
    fun colorsFor(birdId: BirdId): Triple<Int, Int, Int> {
        val spec = Catalog.bird(birdId)
        return Triple(spec.primary, spec.secondary, spec.accent)
    }
}

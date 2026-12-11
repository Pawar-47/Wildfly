package com.skybound.wildhorizons.gl

import android.opengl.GLES30
import com.skybound.wildhorizons.core.AIState
import com.skybound.wildhorizons.core.ActivePredator
import com.skybound.wildhorizons.core.BirdCustomization
import com.skybound.wildhorizons.core.BirdId
import com.skybound.wildhorizons.core.BirdSpec
import com.skybound.wildhorizons.core.Catalog
import com.skybound.wildhorizons.core.PredatorId
import com.skybound.wildhorizons.core.PredatorSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Procedural bird and predator models.
//
// The web build has no imported meshes either — BirdMeshBuilder and
// PredatorMeshBuilder sculpt every feather, wing and beak in code. The native
// port does the same with a small primitive kit: tapered feather blades, layered
// wing fans, articulated wing chains and jointed bodies.
// ---------------------------------------------------------------------------

/** A tapered feather blade fanned around its root. */
private fun MeshBuilder.feather(
    rootX: Float, rootY: Float, rootZ: Float,
    length: Float, width: Float, yawDeg: Float, pitchDeg: Float,
    color: Int, tipColor: Int
) {
    val yaw = yawDeg * PI.toFloat() / 180f
    val pitch = pitchDeg * PI.toFloat() / 180f
    val dirX = cos(yaw) * cos(pitch)
    val dirZ = sin(yaw) * cos(pitch)
    val dirY = sin(pitch)

    val tipX = rootX + dirX * length
    val tipY = rootY + dirY * length
    val tipZ = rootZ + dirZ * length
    val perpX = -dirZ * width
    val perpZ = dirX * width
    val midX = rootX + dirX * length * 0.55f
    val midY = rootY + dirY * length * 0.55f
    val midZ = rootZ + dirZ * length * 0.55f

    val r0 = floatArrayOf(rootX, rootY, rootZ)
    val r1 = floatArrayOf(rootX + perpX * 0.35f, rootY, rootZ + perpZ * 0.35f)
    val m1 = floatArrayOf(midX + perpX, midY, midZ + perpZ)
    val t = floatArrayOf(tipX, tipY, tipZ)
    val m0 = floatArrayOf(midX - perpX, midY, midZ - perpZ)
    val r2 = floatArrayOf(rootX - perpX * 0.35f, rootY, rootZ - perpZ * 0.35f)

    // root fan out to the two mid corners, then the taper to the tip
    triangle(r0, r1, m1, color)
    triangle(r0, m1, m0, color)
    triangle(r0, m0, r2, color)
    triangle(m0, m1, t, tipColor)
    triangle(r2, m0, t, tipColor)
}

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

    private val trailId = customization.trailId

    init {
        val primary = customization.primary
        val secondary = customization.secondary
        val accent = customization.accent
        val belly = shade(secondary, 1.05f)
        val dark = shade(primary, 0.72f)

        body = MeshBuilder().apply {
            sphere(0f, 0f, 0f, 0.30f, 0.27f, 0.82f, primary, 6, 9)
            sphere(0f, -0.09f, -0.26f, 0.25f, 0.2f, 0.4f, belly, 5, 8)
            box(-0.22f, 0.05f, -0.08f, 0.12f, 0.1f, 0.26f, shade(primary, 0.94f))
            box(0.22f, 0.05f, -0.08f, 0.12f, 0.1f, 0.26f, shade(primary, 0.94f))
            sphere(0f, 0.1f, 0.1f, 0.26f, 0.12f, 0.42f, shade(primary, 1.08f), 4, 7)
            for (i in 0 until 3) {
                box(0f, 0.2f, -0.1f + i * 0.22f, 0.13f, 0.02f, 0.05f, accent)
            }
            box(-0.09f, -0.24f, 0.18f, 0.03f, 0.05f, 0.1f, 0xb08a52)
            box(0.09f, -0.24f, 0.18f, 0.03f, 0.05f, 0.1f, 0xb08a52)
        }.build(prog)

        head = MeshBuilder().apply {
            sphere(0f, 0.12f, -0.62f, 0.2f, 0.19f, 0.23f, shade(primary, 1.12f), 5, 8)
            box(0f, 0.21f, -0.66f, 0.15f, 0.03f, 0.1f, dark)
            box(-0.15f, 0.15f, -0.72f, 0.06f, 0.05f, 0.05f, 0x101820)
            box(0.15f, 0.15f, -0.72f, 0.06f, 0.05f, 0.05f, 0x101820)
            box(-0.15f, 0.155f, -0.735f, 0.02f, 0.02f, 0.02f, 0xf8fafc)
            box(0.15f, 0.155f, -0.735f, 0.02f, 0.02f, 0.02f, 0xf8fafc)
            sphere(0f, 0.08f, -0.42f, 0.17f, 0.14f, 0.16f, shade(primary, 0.95f), 4, 7)
        }.build(prog)

        beak = MeshBuilder().apply {
            box(0f, 0.08f, -0.9f, 0.05f, 0.045f, 0.11f, 0xf7c65c, 0xf2b544)
            box(0f, 0.055f, -0.97f, 0.03f, 0.025f, 0.06f, 0xe8a63a)
        }.build(prog)

        // Inner wing: arm section with a covert fan.
        leftWing = MeshBuilder().apply {
            box(-0.32f, 0f, 0.04f, 0.32f, 0.028f, 0.4f, secondary)
            box(-0.46f, 0f, -0.2f, 0.2f, 0.024f, 0.2f, shade(secondary, 1.08f))
            for (i in 0 until 4) {
                feather(
                    -0.24f - i * 0.05f, 0f, 0.18f, 0.42f, 0.09f,
                    150f + i * 7f, 0f, shade(secondary, 0.95f + i * 0.02f), accent
                )
            }
        }.build(prog)

        rightWing = MeshBuilder().apply {
            box(0.32f, 0f, 0.04f, 0.32f, 0.028f, 0.4f, secondary)
            box(0.46f, 0f, -0.2f, 0.2f, 0.024f, 0.2f, shade(secondary, 1.08f))
            for (i in 0 until 4) {
                feather(
                    0.24f + i * 0.05f, 0f, 0.18f, 0.42f, 0.09f,
                    30f - i * 7f, 0f, shade(secondary, 0.95f + i * 0.02f), accent
                )
            }
        }.build(prog)

        // Outer wing: long primary feathers fanned from the wrist.
        leftWingOuter = MeshBuilder().apply {
            box(-0.3f, 0f, 0.02f, 0.3f, 0.02f, 0.28f, shade(secondary, 0.96f))
            for (i in 0 until 6) {
                feather(
                    -0.3f, 0f, 0.16f - i * 0.06f, 0.62f - i * 0.05f, 0.075f,
                    168f + i * 6f, 0f, shade(secondary, 1.02f), accent
                )
            }
        }.build(prog)

        rightWingOuter = MeshBuilder().apply {
            box(0.3f, 0f, 0.02f, 0.3f, 0.02f, 0.28f, shade(secondary, 0.96f))
            for (i in 0 until 6) {
                feather(
                    0.3f, 0f, 0.16f - i * 0.06f, 0.62f - i * 0.05f, 0.075f,
                    12f - i * 6f, 0f, shade(secondary, 1.02f), accent
                )
            }
        }.build(prog)

        tail = MeshBuilder().apply {
            for (i in -2..2) {
                val tone = if (i == 0) accent else shade(primary, 1.05f)
                feather(
                    0f, 0f, 0.72f, 0.5f - abs(i) * 0.06f, 0.11f,
                    90f + i * 13f, 0f, tone, accent
                )
            }
        }.build(prog)

        val accessoryId = customization.accessoryId

        crest = when (accessoryId) {
            "sun_crest" -> MeshBuilder().apply {
                for (i in 0 until 3) {
                    feather(
                        0f, 0.26f, -0.62f + i * 0.06f, 0.3f - i * 0.05f, 0.05f,
                        -90f, 62f + i * 8f, 0xfbbf24, 0xfde68a
                    )
                }
            }.build(prog)
            else -> null
        }

        collar = when (accessoryId) {
            "sky_scarf" -> MeshBuilder().apply {
                box(0f, 0f, -0.44f, 0.21f, 0.09f, 0.16f, 0x38bdf8)
                box(0.2f, -0.08f, -0.3f, 0.03f, 0.16f, 0.12f, 0x0ea5e9)
            }.build(prog)
            "jade_amulet" -> MeshBuilder().apply {
                box(0f, -0.04f, -0.46f, 0.14f, 0.07f, 0.12f, 0x10b981)
                box(0f, -0.12f, -0.5f, 0.06f, 0.07f, 0.06f, 0x34d399)
            }.build(prog)
            else -> null
        }

        ribbon = if (accessoryId == "ribbon_tail") MeshBuilder().apply {
            feather(-0.12f, 0f, 1.1f, 0.5f, 0.05f, 96f, 0f, 0xe879f9, 0xf5d0fe)
            feather(0.12f, 0f, 1.1f, 0.5f, 0.05f, 84f, 0f, 0xe879f9, 0xf5d0fe)
        }.build(prog) else null

        // Species-specific silhouette details
        speciesExtras = when (species.id) {
            BirdId.HUMMINGBIRD -> MeshBuilder().apply {
                box(0f, 0.07f, -1.0f, 0.03f, 0.03f, 0.26f, 0xf5d47a)
                sphere(0f, 0.02f, -0.3f, 0.16f, 0.13f, 0.3f, 0x10b981, 4, 7)
                sphere(0f, 0.06f, -0.14f, 0.1f, 0.2f, 0.12f, 0x22d3ee, 3, 6)
            }.build(prog)
            BirdId.EAGLE -> MeshBuilder().apply {
                box(-0.38f, 0.02f, -0.1f, 0.2f, 0.07f, 0.36f, shade(secondary, 0.9f))
                box(0.38f, 0.02f, -0.1f, 0.2f, 0.07f, 0.36f, shade(secondary, 0.9f))
                box(0f, 0.06f, -0.94f, 0.09f, 0.06f, 0.16f, 0xd9a03a)
            }.build(prog)
            BirdId.OWL -> MeshBuilder().apply {
                sphere(0f, 0.1f, -0.78f, 0.26f, 0.24f, 0.08f, shade(primary, 1.16f), 4, 7)
                box(-0.1f, 0.12f, -0.84f, 0.04f, 0.05f, 0.03f, 0x111827)
                box(0.1f, 0.12f, -0.84f, 0.04f, 0.05f, 0.03f, 0x111827)
            }.build(prog)
            BirdId.PARROT -> MeshBuilder().apply {
                box(0f, 0.02f, -0.96f, 0.07f, 0.11f, 0.14f, 0xfacc15)
                box(0f, 0.22f, -0.6f, 0.13f, 0.07f, 0.18f, 0x3b82f6)
            }.build(prog)
            BirdId.PHOENIX -> MeshBuilder().apply {
                for (i in -2..2) {
                    feather(0f, 0f, 1.3f, 0.6f, 0.07f, 90f + i * 16f, 0f, 0xf97316, 0xfde047)
                }
                box(0f, 0.25f, -0.6f, 0.07f, 0.14f, 0.1f, 0xfde047)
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
        val scale = species.wingspanScale * 1.2f
        val lengthScale = species.bodyLengthScale * 1.2f

        for (i in 0..15) scratchRoot[i] = 0f
        scratchRoot[15] = 1f
        android.opengl.Matrix.translateM(scratchRoot, 0, x, y, z)
        android.opengl.Matrix.rotateM(
            scratchRoot, 0, heading * 180f / PI.toFloat(), 0f, 1f, 0f
        )
        android.opengl.Matrix.rotateM(
            scratchRoot, 0, roll * 180f / PI.toFloat(), 0f, 0f, 1f
        )
        android.opengl.Matrix.rotateM(
            scratchRoot, 0, barrelRoll * 180f / PI.toFloat(), 0f, 0f, 1f
        )
        android.opengl.Matrix.rotateM(
            scratchRoot, 0, pitch * 180f / PI.toFloat(), 1f, 0f, 0f
        )
        android.opengl.Matrix.scaleM(scratchRoot, 0, scale, scale, lengthScale)

        poseCache = scratchRoot.copyOf()
        this.wingSweep = wingSweep
        val amplitude = 0.32f + flapIntensity * 0.78f
        wingFlap = sin(wingPhase) * amplitude
    }

    fun draw(program: ShaderProgram) {
        val root = poseCache
        program.setMat4("uModel", root)
        body.draw(prog, aPos, aNormal, aColor)
        head.draw(prog, aPos, aNormal, aColor)
        beak.draw(prog, aPos, aNormal, aColor)
        tail.draw(prog, aPos, aNormal, aColor)
        crest?.let { it.draw(prog, aPos, aNormal, aColor) }
        collar?.let { it.draw(prog, aPos, aNormal, aColor) }
        ribbon?.let { it.draw(prog, aPos, aNormal, aColor) }
        speciesExtras?.let { it.draw(prog, aPos, aNormal, aColor) }

        val sweepAngle = wingSweep * 52f
        val flapDeg = wingFlap * 180f / PI.toFloat()

        // left wing chain
        android.opengl.Matrix.setIdentityM(scratchPart, 0)
        android.opengl.Matrix.translateM(scratchPart, 0, -0.2f, 0.04f, -0.04f)
        android.opengl.Matrix.rotateM(scratchPart, 0, sweepAngle, 0f, 1f, 0f)
        android.opengl.Matrix.rotateM(scratchPart, 0, flapDeg, 0f, 0f, 1f)
        android.opengl.Matrix.multiplyMM(scratchTmp, 0, root, 0, scratchPart, 0)
        program.setMat4("uModel", scratchTmp)
        leftWing.draw(prog, aPos, aNormal, aColor)

        android.opengl.Matrix.setIdentityM(scratchOuter, 0)
        android.opengl.Matrix.translateM(scratchOuter, 0, -0.62f, 0f, 0f)
        android.opengl.Matrix.rotateM(scratchOuter, 0, flapDeg * 0.45f, 0f, 0f, 1f)
        android.opengl.Matrix.multiplyMM(scratchPart, 0, scratchTmp, 0, scratchOuter, 0)
        program.setMat4("uModel", scratchPart)
        leftWingOuter.draw(prog, aPos, aNormal, aColor)

        // right wing chain
        android.opengl.Matrix.setIdentityM(scratchPart, 0)
        android.opengl.Matrix.translateM(scratchPart, 0, 0.2f, 0.04f, -0.04f)
        android.opengl.Matrix.rotateM(scratchPart, 0, -sweepAngle, 0f, 1f, 0f)
        android.opengl.Matrix.rotateM(scratchPart, 0, -flapDeg, 0f, 0f, 1f)
        android.opengl.Matrix.multiplyMM(scratchTmp, 0, root, 0, scratchPart, 0)
        program.setMat4("uModel", scratchTmp)
        rightWing.draw(prog, aPos, aNormal, aColor)

        android.opengl.Matrix.setIdentityM(scratchOuter, 0)
        android.opengl.Matrix.translateM(scratchOuter, 0, 0.62f, 0f, 0f)
        android.opengl.Matrix.rotateM(scratchOuter, 0, -flapDeg * 0.45f, 0f, 0f, 1f)
        android.opengl.Matrix.multiplyMM(scratchPart, 0, scratchTmp, 0, scratchOuter, 0)
        program.setMat4("uModel", scratchPart)
        rightWingOuter.draw(prog, aPos, aNormal, aColor)
    }

    fun leftWingTip(): FloatArray {
        val p = Mat.transformPoint(poseCache, -1.5f * species.wingspanScale, 0f, 0.1f)
        return floatArrayOf(p[0], p[1], p[2])
    }

    fun rightWingTip(): FloatArray {
        val p = Mat.transformPoint(poseCache, 1.5f * species.wingspanScale, 0f, 0.1f)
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
// Predators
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
        val dark = shade(primary, 0.7f)

        body = MeshBuilder().apply {
            sphere(0f, 0f, 0f, 0.36f, 0.31f, 0.95f, primary, 5, 9)
            sphere(0f, -0.1f, -0.3f, 0.26f, 0.16f, 0.36f, shade(accent, 1.05f), 4, 7)
            box(-0.3f, 0.07f, -0.04f, 0.13f, 0.11f, 0.27f, shade(accent, 0.92f))
            box(0.3f, 0.07f, -0.04f, 0.13f, 0.11f, 0.27f, shade(accent, 0.92f))
            for (i in 0 until 4) {
                box(-0.16f + i * 0.1f, 0.22f, 0.16f, 0.05f, 0.03f, 0.5f, dark)
            }
            for (i in -1..1) {
                box(i * 0.1f, -0.3f, 0.1f, 0.03f, 0.08f, 0.14f, 0xe0b25a)
            }
        }.build(prog)

        head = MeshBuilder().apply {
            sphere(0f, 0.13f, -0.74f, 0.22f, 0.2f, 0.26f, shade(primary, 1.15f), 5, 8)
            box(0f, 0.22f, -0.84f, 0.16f, 0.035f, 0.08f, accent)
            box(-0.11f, 0.2f, -0.88f, 0.05f, 0.04f, 0.05f, 0x0b1116)
            box(0.11f, 0.2f, -0.88f, 0.05f, 0.04f, 0.05f, 0x0b1116)
            box(0f, 0.08f, -0.96f, 0.06f, 0.06f, 0.14f, 0xe0b25a)
            box(0f, 0.02f, -1.02f, 0.04f, 0.04f, 0.06f, 0xd2a24c)
            box(-0.14f, 0.3f, -0.74f, 0.05f, 0.05f, 0.18f, dark)
            box(0.14f, 0.3f, -0.74f, 0.05f, 0.05f, 0.18f, dark)
        }.build(prog)

        leftWing = MeshBuilder().apply {
            box(-0.55f, 0f, 0.06f, 0.55f, 0.032f, 0.55f, shade(accent, 0.92f))
            for (i in 0 until 5) {
                feather(
                    -0.55f, 0f, 0.2f - i * 0.08f, 0.7f - i * 0.06f, 0.1f,
                    168f + i * 6f, 0f, accent, shade(accent, 1.2f)
                )
            }
        }.build(prog)

        rightWing = MeshBuilder().apply {
            box(0.55f, 0f, 0.06f, 0.55f, 0.032f, 0.55f, shade(accent, 0.92f))
            for (i in 0 until 5) {
                feather(
                    0.55f, 0f, 0.2f - i * 0.08f, 0.7f - i * 0.06f, 0.1f,
                    12f - i * 6f, 0f, accent, shade(accent, 1.2f)
                )
            }
        }.build(prog)

        tail = MeshBuilder().apply {
            for (i in -2..2) {
                feather(
                    0f, 0f, 0.9f, 0.55f - abs(i) * 0.05f, 0.12f,
                    90f + i * 12f, 0f, shade(primary, 1.05f), accent
                )
            }
        }.build(prog)

        crest = if (spec.isBoss) MeshBuilder().apply {
            for (i in -2..2) {
                feather(
                    0f, 0.28f, -0.74f, 0.42f - abs(i) * 0.06f, 0.06f,
                    -90f, 52f + i * 6f, accent, shade(accent, 1.25f)
                )
            }
        }.build(prog) else null

        speciesExtras = when (spec.id) {
            PredatorId.GIANT_BAT -> MeshBuilder().apply {
                box(-0.55f, 0f, 0.14f, 0.55f, 0.012f, 0.46f, shade(accent, 0.72f))
                box(0.55f, 0f, 0.14f, 0.55f, 0.012f, 0.46f, shade(accent, 0.72f))
                box(-0.1f, 0.3f, -0.76f, 0.02f, 0.16f, 0.04f, primary)
                box(0.1f, 0.3f, -0.76f, 0.02f, 0.16f, 0.04f, primary)
            }.build(prog)
            PredatorId.OWL_PREDATOR -> MeshBuilder().apply {
                sphere(0f, 0.14f, -0.84f, 0.26f, 0.24f, 0.07f, shade(accent, 1.1f), 4, 7)
            }.build(prog)
            PredatorId.RAVEN -> MeshBuilder().apply {
                for (i in -1..1) {
                    feather(0f, 0f, 1.3f, 0.4f, 0.09f, 90f + i * 18f, 0f, shade(primary, 0.9f), accent)
                }
            }.build(prog)
            PredatorId.FALCON -> MeshBuilder().apply {
                box(0f, -0.04f, -0.24f, 0.24f, 0.07f, 0.32f, shade(accent, 1.05f))
            }.build(prog)
            else -> null
        }
    }

    private val rootM = FloatArray(16)
    private val wingM = FloatArray(16)
    private val tmpM = FloatArray(16)

    fun draw(p: ActivePredator, program: ShaderProgram, flashing: Boolean) {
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
            telegraph -> 0.5f + 0.35f * (1f - min(1f, max(0f, p.stateTimer / max(0.01f, p.telegraphDuration))))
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

        val sweepDeg = if (p.state == AIState.ATTACK) 26f else 8f
        android.opengl.Matrix.setIdentityM(wingM, 0)
        android.opengl.Matrix.translateM(wingM, 0, -0.26f, 0.02f, 0f)
        android.opengl.Matrix.rotateM(wingM, 0, flap, 0f, 0f, 1f)
        android.opengl.Matrix.rotateM(wingM, 0, sweepDeg, 0f, 1f, 0f)
        android.opengl.Matrix.multiplyMM(tmpM, 0, rootM, 0, wingM, 0)
        program.setMat4("uModel", tmpM)
        leftWing.draw(prog, aPos, aNormal, aColor)

        android.opengl.Matrix.setIdentityM(wingM, 0)
        android.opengl.Matrix.translateM(wingM, 0, 0.26f, 0.02f, 0f)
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

/** Small shared sphere used for telegraph halos, decoys and contact shadows. */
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

/** Species-independent colour lookup used by menus and previews. */
object BirdPalette {
    fun colorsFor(birdId: BirdId): Triple<Int, Int, Int> {
        val spec = Catalog.bird(birdId)
        return Triple(spec.primary, spec.secondary, spec.accent)
    }
}

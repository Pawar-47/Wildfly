package com.skybound.wildhorizons.gl

import android.opengl.GLES30
import com.skybound.wildhorizons.core.BiomeId
import com.skybound.wildhorizons.core.BiomeManager
import com.skybound.wildhorizons.core.CHUNK_SIZE
import com.skybound.wildhorizons.core.ChunkData
import com.skybound.wildhorizons.core.ChunkLod
import com.skybound.wildhorizons.core.CollectibleKind
import com.skybound.wildhorizons.core.ManagedChunk
import com.skybound.wildhorizons.core.PropVariant
import com.skybound.wildhorizons.core.WorldGenerator
import com.skybound.wildhorizons.core.clamp
import com.skybound.wildhorizons.core.fbm2D
import com.skybound.wildhorizons.core.lerp
import com.skybound.wildhorizons.core.lerpColor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.PI

// ---------------------------------------------------------------------------
// Native terrain streaming renderer: chunk heightfields, instanced-look flora,
// rivers/lakes, caves, collectibles and horizon landmarks.
// ---------------------------------------------------------------------------

private class ChunkMeshes(
    val lod: ChunkLod,
    var terrain: Mesh?,
    var water: Mesh?,
    var props: Mesh?,
    var collectibles: Mesh?,
    var collectedMask: BooleanArray?
)

class TerrainRenderer(
    private val worldGen: WorldGenerator,
    private val biomeManager: BiomeManager,
    private val program: ShaderProgram
) {

    private val chunks = LinkedHashMap<String, ChunkMeshes>()
    private val aPos: Int = GLES30.glGetAttribLocation(program.program, "aPos")
    private val aNormal: Int = GLES30.glGetAttribLocation(program.program, "aNormal")
    private val aColor: Int = GLES30.glGetAttribLocation(program.program, "aColor")

    private val identity = Mat.identity()

    fun onChunkCreate(chunk: ManagedChunk) {
        val existing = chunks[chunk.data.key]
        if (existing != null && existing.lod == chunk.lod) return
        if (existing != null) releaseChunk(existing)
        chunks[chunk.data.key] = buildChunk(chunk.data, chunk.lod)
    }

    fun onChunkLodChange(chunk: ManagedChunk) {
        val existing = chunks[chunk.data.key] ?: return
        if (existing.lod == chunk.lod) return
        releaseChunk(existing)
        chunks[chunk.data.key] = buildChunk(chunk.data, chunk.lod)
    }

    fun onChunkUnload(key: String) {
        chunks.remove(key)?.let { releaseChunk(it) }
    }

    fun clear() {
        for (c in chunks.values) releaseChunk(c)
        chunks.clear()
    }

    private fun releaseChunk(c: ChunkMeshes) {
        c.terrain?.release()
        c.water?.release()
        c.props?.release()
        c.collectibles?.release()
    }

    // -----------------------------------------------------------------------
    // Chunk build
    // -----------------------------------------------------------------------

    private fun buildChunk(data: ChunkData, lod: ChunkLod): ChunkMeshes {
        val resolution = when (lod) {
            ChunkLod.NEAR -> 26
            ChunkLod.MID -> 14
            ChunkLod.FAR -> 7
        }
        val terrain = buildTerrain(data, resolution)
        val water = if (data.hasRiver || biomeManager.biomeById(data.biomeId).hasWater)
            buildWater(data) else null
        val props = if (lod == ChunkLod.FAR) buildLowProps(data) else buildProps(data, lod)
        val collectibles = buildCollectibles(data)
        val mask = BooleanArray(data.collectibles.size) { data.collectibles[it].collected }
        return ChunkMeshes(lod, terrain, water, props, collectibles, mask)
    }

    private fun buildTerrain(data: ChunkData, res: Int): Mesh {
        val b = MeshBuilder()
        val step = CHUNK_SIZE / res
        val heights = Array(res + 1) { FloatArray(res + 1) }
        for (z in 0..res) {
            for (x in 0..res) {
                heights[z][x] = worldGen.sampleTerrainHeight(
                    data.worldX + x * step, data.worldZ + z * step
                )
            }
        }

        val blend = biomeManager.sampleBiomeAtXZ(
            data.worldX + CHUNK_SIZE * 0.5f, data.worldZ + CHUNK_SIZE * 0.5f
        )

        for (z in 0..res) {
            for (x in 0..res) {
                val wx = data.worldX + x * step
                val wz = data.worldZ + z * step
                val h = heights[z][x]

                val hl = heights[z][max(0, x - 1)]
                val hr = heights[z][min(res, x + 1)]
                val hd = heights[max(0, z - 1)][x]
                val hu = heights[min(res, z + 1)][x]
                val nx0 = hl - hr
                val nz0 = hd - hu
                val ny0 = 2f * step
                val len = kotlin.math.sqrt(nx0 * nx0 + ny0 * ny0 + nz0 * nz0)
                val nx = nx0 / len
                val ny = ny0 / len
                val nz = nz0 / len

                val slope = kotlin.math.sqrt((hr - hl) * (hr - hl) + (hu - hd) * (hu - hd)) / (2f * step)
                val tint = fbm2D(wx * 0.031f, wz * 0.031f, 4211, 2) * 0.5f + 0.5f

                var color = lerpColor(blend.groundSecondary, blend.groundPrimary, tint)
                if (slope > 0.36f) color = lerpColor(color, blend.rock, clamp((slope - 0.36f) / 0.7f, 0f, 1f))
                if (h > 34f) color = lerpColor(color, 0xeaf2ff, clamp((h - 34f) / 26f, 0f, 0.6f))
                if (blend.hasWater && h < blend.waterLevel + 1.2f)
                    color = lerpColor(color, blend.groundSecondary, 0.55f)
                // sun-facing warm highlight and valley shadow for depth
                val light = 0.9f + 0.16f * ny - 0.06f * nz
                color = shade(color, light)
                if (ny < 0.55f) color = shade(color, 0.94f)

                b.vertex(wx, h, wz, nx, ny, nz, color)
            }
        }

        val width = res + 1
        for (z in 0 until res) {
            for (x in 0 until res) {
                val i0 = z * width + x
                val i1 = i0 + 1
                val i2 = i0 + width
                val i3 = i2 + 1
                bTriangleIndices(b, i0, i2, i1)
                bTriangleIndices(b, i2, i3, i1)
            }
        }

        return b.build(program.program)
    }

    // The indexed builder needs explicit vertex indices, which MeshBuilder hides;
    // terrain is assembled through a dedicated indexed path instead.
    private fun bTriangleIndices(b: MeshBuilder, a: Int, c: Int, d: Int) {
        b.addIndexedTriangle(a, c, d)
    }

    private fun buildWater(data: ChunkData): Mesh {
        val b = MeshBuilder()
        val level = data.waterLevel
        val c = data.waterColor
        val top = shade(c, 1.18f)
        val x0 = data.worldX
        val x1 = data.worldX + CHUNK_SIZE
        val z0 = data.worldZ
        val z1 = data.worldZ + CHUNK_SIZE
        b.quad(
            floatArrayOf(x0, level, z0), floatArrayOf(x0, level, z1),
            floatArrayOf(x1, level, z1), floatArrayOf(x1, level, z0),
            top, floatArrayOf(0f, 1f, 0f)
        )
        return b.build(program.program)
    }

    private fun buildProps(data: ChunkData, lod: ChunkLod): Mesh {
        val b = MeshBuilder()
        val blend = biomeManager.sampleBiomeAtXZ(
            data.worldX + CHUNK_SIZE * 0.5f, data.worldZ + CHUNK_SIZE * 0.5f
        )
        for (prop in data.vegetation) {
            val tint = lerpColor(blend.foliage, blend.groundPrimary, prop.tint * 0.55f)
            when (prop.variant) {
                PropVariant.BOULDER -> {
                    b.sphere(
                        prop.x, prop.y + prop.crownRadius * 0.45f, prop.z,
                        prop.crownRadius, prop.crownRadius * 0.8f, prop.crownRadius,
                        blend.rock, 4, 6
                    )
                }
                PropVariant.ROCK_SPIRE, PropVariant.CRYSTAL -> {
                    b.cone(
                        prop.x, prop.y, prop.z, prop.trunkRadius, prop.trunkHeight,
                        if (prop.variant == PropVariant.CRYSTAL) shade(tint, 1.15f) else blend.rock,
                        6
                    )
                    b.cone(
                        prop.x, prop.y + prop.trunkHeight * 0.55f, prop.z,
                        prop.trunkRadius * 0.6f, prop.crownYOffset, tint, 5
                    )
                }
                PropVariant.PALM -> {
                    b.box(
                        prop.x, prop.y + prop.trunkHeight * 0.5f, prop.z,
                        prop.trunkRadius, prop.trunkHeight * 0.5f, prop.trunkRadius,
                        0x6b4a2f
                    )
                    for (i in 0 until 5) {
                        val a = (i.toFloat() / 5f) * 2f * PI.toFloat() + prop.rotationY
                        val fx = prop.x + kotlin.math.cos(a) * prop.crownRadius * 0.9f
                        val fz = prop.z + kotlin.math.sin(a) * prop.crownRadius * 0.9f
                        b.box(
                            fx, prop.y + prop.crownYOffset, fz,
                            prop.crownRadius * 0.45f, 0.18f, prop.crownRadius * 0.45f,
                            tint
                        )
                    }
                }
                PropVariant.PINE -> {
                    b.box(
                        prop.x, prop.y + prop.trunkHeight * 0.5f, prop.z,
                        prop.trunkRadius * 0.7f, prop.trunkHeight * 0.5f, prop.trunkRadius * 0.7f,
                        0x4a3327
                    )
                    val tiers = if (prop.scale > 1.2f) 3 else 2
                    for (t in 0 until tiers) {
                        val baseY = prop.y + prop.trunkHeight * 0.45f + t * prop.crownRadius * 0.9f
                        b.cone(
                            prop.x, baseY, prop.z,
                            prop.crownRadius * (1f - t * 0.22f),
                            prop.crownRadius * 1.9f,
                            shade(tint, 1f - t * 0.06f), 6
                        )
                    }
                }
                PropVariant.BROADLEAF, PropVariant.AUTUMN_TREE -> {
                    b.box(
                        prop.x, prop.y + prop.trunkHeight * 0.5f, prop.z,
                        prop.trunkRadius * 0.8f, prop.trunkHeight * 0.5f, prop.trunkRadius * 0.8f,
                        0x53402e
                    )
                    b.sphere(
                        prop.x, prop.y + prop.crownYOffset, prop.z,
                        prop.crownRadius, prop.crownRadius * 0.86f, prop.crownRadius,
                        tint, 4, 6
                    )
                    b.sphere(
                        prop.x + prop.crownRadius * 0.55f, prop.y + prop.crownYOffset + prop.crownRadius * 0.35f,
                        prop.z - prop.crownRadius * 0.3f,
                        prop.crownRadius * 0.6f, prop.crownRadius * 0.5f, prop.crownRadius * 0.6f,
                        shade(tint, 1.08f), 3, 5
                    )
                }
            }
        }

        // Stone arch / cave mouth rings, so gorge tunnels read visually
        for (cave in data.caves) {
            val segments = if (lod == ChunkLod.FAR) 8 else 12
            val ringColor = shade(blend.rock, 0.94f)
            val axisX = kotlin.math.cos(cave.rotationY)
            val axisZ = kotlin.math.sin(cave.rotationY)
            val ringRadius = cave.radius + cave.wallThickness * 0.4f
            for (i in 0 until segments) {
                val a = (i.toFloat() / segments) * 2f * PI.toFloat()
                val lateral = kotlin.math.cos(a) * ringRadius
                val vertical = kotlin.math.sin(a) * ringRadius
                b.box(
                    cave.x - axisZ * lateral,
                    cave.y + cave.radius * 0.42f + vertical,
                    cave.z + axisX * lateral,
                    1.35f, 1.35f, 1.35f,
                    ringColor
                )
            }
            b.box(
                cave.x, cave.y - 0.25f, cave.z,
                cave.radius * 1.15f, 0.55f, cave.radius * 0.55f,
                shade(ringColor, 0.88f)
            )
        }
        return b.build(program.program)
    }

    private fun buildLowProps(data: ChunkData): Mesh {
        val b = MeshBuilder()
        val blend = biomeManager.sampleBiomeAtXZ(
            data.worldX + CHUNK_SIZE * 0.5f, data.worldZ + CHUNK_SIZE * 0.5f
        )
        val biome = biomeManager.biomeById(data.biomeId)
        for (prop in data.vegetation) {
            val tint = when (biome.id) {
                BiomeId.AUTUMN_VALLEY -> lerpColor(0xa84824, 0xd97706, prop.tint)
                BiomeId.FROZEN_HIGHLANDS -> lerpColor(0x2f6b5a, 0xdfe9f2, prop.tint * 0.5f)
                BiomeId.TROPICAL_ISLANDS -> lerpColor(0x28693b, 0x3f9e57, prop.tint)
                BiomeId.DESERT_CANYON -> lerpColor(0x6b7a3b, 0x9a8c4a, prop.tint * 0.5f)
                BiomeId.VOLCANIC_LANDS -> lerpColor(0x7a2f1c, 0x2a2226, prop.tint)
                BiomeId.SKY_KINGDOM -> lerpColor(0x5fe3d0, 0xd6f5f2, prop.tint)
                else -> lerpColor(blend.foliage, blend.groundPrimary, prop.tint * 0.5f)
            }
            when (prop.variant) {
                PropVariant.BOULDER, PropVariant.ROCK_SPIRE, PropVariant.CRYSTAL -> {
                    b.cone(
                        prop.x, prop.y, prop.z,
                        prop.crownRadius * 0.8f, prop.trunkHeight + prop.crownRadius,
                        if (prop.variant == PropVariant.CRYSTAL) tint else blend.rock, 4
                    )
                }
                PropVariant.PALM -> {
                    b.box(
                        prop.x, prop.y + prop.trunkHeight * 0.5f, prop.z,
                        prop.trunkRadius, prop.trunkHeight * 0.5f, prop.trunkRadius, 0x6b4a2f
                    )
                    b.sphere(
                        prop.x, prop.y + prop.crownYOffset, prop.z,
                        prop.crownRadius, prop.crownRadius * 0.35f, prop.crownRadius, tint, 2, 4
                    )
                }
                PropVariant.PINE -> {
                    b.cone(
                        prop.x, prop.y + prop.trunkHeight * 0.35f, prop.z,
                        prop.crownRadius, prop.crownRadius * 2.1f, tint, 5
                    )
                }
                else -> {
                    b.sphere(
                        prop.x, prop.y + prop.crownYOffset, prop.z,
                        prop.crownRadius, prop.crownRadius * 0.9f, prop.crownRadius, tint, 2, 5
                    )
                }
            }
        }
        return b.build(program.program)
    }

    private fun buildCollectibles(data: ChunkData): Mesh {
        val b = MeshBuilder()
        for (c in data.collectibles) {
            val color = when (c.kind) {
                CollectibleKind.GOLDEN_FEATHER -> 0xfbbf24
                CollectibleKind.RARE_CRYSTAL -> 0x38bdf8
                CollectibleKind.ANCIENT_ARTIFACT -> 0xa78bfa
                CollectibleKind.ENERGY_ORB -> 0x4ade80
                CollectibleKind.HIDDEN_EGG -> 0xf472b6
                CollectibleKind.HEALING_BERRY -> 0xef4444
                CollectibleKind.NECTAR -> 0xf59e0b
                CollectibleKind.PROTECTIVE_FEATHER -> 0xe2e8f0
            }
            b.sphere(c.x, c.y, c.z, 0.9f, 1.5f, 0.9f, color, 3, 5)
            b.sphere(c.x, c.y, c.z, 1.5f, 0.22f, 1.5f, shade(color, 1.4f), 2, 5)
        }
        return b.build(program.program)
    }

    // -----------------------------------------------------------------------
    // Drawing
    // -----------------------------------------------------------------------

    fun draw(cameraNearX: Float, cameraNearZ: Float) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(true)

        for (c in chunks.values) {
            c.terrain?.let {
                program.setMat4("uModel", identity)
                it.draw(program.program, aPos, aNormal, aColor)
            }
        }
        for (c in chunks.values) {
            c.props?.let {
                program.setMat4("uModel", identity)
                it.draw(program.program, aPos, aNormal, aColor)
            }
        }
        for (c in chunks.values) {
            c.collectibles?.let {
                program.setMat4("uModel", identity)
                program.setFloat("uEmissive", 0.65f)
                it.draw(program.program, aPos, aNormal, aColor)
                program.setFloat("uEmissive", 0f)
            }
        }

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)
        program.setFloat("uAlpha", 0.58f)
        program.setFloat("uEmissive", 0.15f)
        for (c in chunks.values) {
            c.water?.let {
                program.setMat4("uModel", identity)
                it.draw(program.program, aPos, aNormal, aColor)
            }
        }
        program.setFloat("uAlpha", 1f)
        program.setFloat("uEmissive", 0f)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
        if (cameraNearX.isNaN()) Unit
        if (cameraNearZ.isNaN()) Unit
    }

    /** Rebuilds a chunk's collectible mesh when the simulation consumes one. */
    fun syncCollectibles(data: ChunkData) {
        val entry = chunks[data.key] ?: return
        val mask = entry.collectedMask ?: return
        var changed = false
        for (i in data.collectibles.indices) {
            if (i >= mask.size) continue
            if (mask[i] != data.collectibles[i].collected) {
                changed = true
                break
            }
        }
        if (!changed) return
        entry.collectibles?.release()
        entry.collectibles = buildCollectibles(data)
        entry.collectedMask = BooleanArray(data.collectibles.size) { data.collectibles[it].collected }
    }

    fun chunkCount(): Int = chunks.size
}

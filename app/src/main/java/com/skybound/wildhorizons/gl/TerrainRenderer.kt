package com.skybound.wildhorizons.gl

import android.opengl.GLES30
import com.skybound.wildhorizons.core.BiomeBlend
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
        c.terrain?.release(); c.water?.release(); c.props?.release(); c.collectibles?.release()
    }

    fun draw(camX: Float, camZ: Float) {
        program.setMat4("uModel", identity)
        for (c in chunks.values) {
            c.terrain?.draw(program.program, aPos, aNormal, aColor)
            c.water?.draw(program.program, aPos, aNormal, aColor)
            c.props?.draw(program.program, aPos, aNormal, aColor)
            c.collectibles?.draw(program.program, aPos, aNormal, aColor)
        }
    }

    private fun buildChunk(data: ChunkData, lod: ChunkLod): ChunkMeshes {
        val terrain = buildTerrain(data, lod)
        val water = if (data.hasRiver || biomeManager.biomeById(data.biomeId).hasWater)
            buildWater(data) else null
        val props = buildProps(data, lod)
        val collectibles = buildCollectibles(data)
        return ChunkMeshes(lod, terrain, water, props, collectibles, null)
    }

    private fun buildTerrain(data: ChunkData, lod: ChunkLod): Mesh {
        val res = when (lod) {
            ChunkLod.NEAR -> 24
            ChunkLod.MID -> 16
            ChunkLod.FAR -> 10
        }
        val step = CHUNK_SIZE / res
        val heights = Array(res + 1) { FloatArray(res + 1) }
        for (z in 0..res) {
            for (x in 0..res) {
                val wx = data.worldX + x * step
                val wz = data.worldZ + z * step
                heights[z][x] = worldGen.sampleTerrainHeight(wx, wz)
            }
        }

        val b = MeshBuilder()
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
                // Soft large-scale tint only — avoids noisy speckled ground (stylized realism)
                val tint = fbm2D(wx * 0.012f, wz * 0.012f, 4211, 2) * 0.35f + 0.5f

                var color = lerpColor(blend.groundSecondary, blend.groundPrimary, tint)
                // Rock only on clearly steep faces so plains stay clean
                if (slope > 0.48f) color = lerpColor(color, blend.rock, clamp((slope - 0.48f) / 0.85f, 0f, 0.85f))
                if (h > 38f) color = lerpColor(color, 0xeaf2ff, clamp((h - 38f) / 28f, 0f, 0.55f))
                if (blend.hasWater && h < blend.waterLevel + 1.4f)
                    color = lerpColor(color, blend.groundSecondary, 0.48f)
                // Gentle sun-facing lift — readable, not noisy
                val light = 0.92f + 0.12f * ny - 0.04f * nz
                color = shade(color, light)
                if (ny < 0.48f) color = shade(color, 0.93f)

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

    private fun bTriangleIndices(b: MeshBuilder, a: Int, bIdx: Int, c: Int) {
        b.addIndexedTriangle(a, bIdx, c)
    }

    private fun buildWater(data: ChunkData): Mesh {
        val b = MeshBuilder()
        val level = data.waterLevel
        val top = shade(data.waterColor, 1.08f)
        val x0 = data.worldX
        val z0 = data.worldZ
        val x1 = data.worldX + CHUNK_SIZE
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
        val biome = biomeManager.biomeById(data.biomeId)
        for (prop in data.vegetation) {
            val tint = biomeFoliage(biome.id, prop.tint, blend)
            when (prop.variant) {
                PropVariant.BOULDER -> {
                    b.sphere(
                        prop.x, prop.y + prop.crownRadius * 0.45f, prop.z,
                        prop.crownRadius, prop.crownRadius * 0.8f, prop.crownRadius,
                        blend.rock, 4, 6
                    )
                    if (biome.id == BiomeId.SKY_KINGDOM) {
                        b.cone(
                            prop.x, prop.y + prop.crownRadius * 0.7f, prop.z,
                            prop.crownRadius * 0.35f, prop.crownRadius * 1.5f,
                            shade(tint, 1.25f), 5
                        )
                    }
                }
                PropVariant.ROCK_SPIRE, PropVariant.CRYSTAL -> {
                    b.cone(
                        prop.x, prop.y, prop.z, prop.trunkRadius, prop.trunkHeight,
                        if (prop.variant == PropVariant.CRYSTAL) shade(tint, 1.25f) else blend.rock,
                        6
                    )
                    b.cone(
                        prop.x, prop.y + prop.trunkHeight * 0.55f, prop.z,
                        prop.trunkRadius * 0.6f, prop.crownYOffset, tint, 5
                    )
                    if (biome.id == BiomeId.VOLCANIC_LANDS) {
                        b.cone(
                            prop.x, prop.y + 0.1f, prop.z,
                            prop.trunkRadius * 0.45f, prop.trunkRadius * 0.9f, 0xf97316, 5
                        )
                    }
                }
                PropVariant.PALM -> {
                    b.box(
                        prop.x, prop.y + prop.trunkHeight * 0.5f, prop.z,
                        prop.trunkRadius, prop.trunkHeight * 0.5f, prop.trunkRadius,
                        0x6b4a2f
                    )
                    b.sphere(
                        prop.x, prop.y + prop.crownYOffset, prop.z,
                        prop.crownRadius, prop.crownRadius * 0.55f, prop.crownRadius,
                        tint, 4, 6
                    )
                    if (biome.id == BiomeId.TROPICAL_ISLANDS) {
                        for (i in 0 until 4) {
                            val ang = i * (PI.toFloat() * 0.5f)
                            b.box(
                                prop.x + kotlin.math.cos(ang) * prop.crownRadius * 0.55f,
                                prop.y + prop.crownYOffset + 0.2f,
                                prop.z + kotlin.math.sin(ang) * prop.crownRadius * 0.55f,
                                prop.crownRadius * 0.35f, 0.08f, prop.crownRadius * 0.12f,
                                shade(tint, 1.1f)
                            )
                        }
                    }
                }
                PropVariant.PINE -> {
                    b.box(
                        prop.x, prop.y + prop.trunkHeight * 0.5f, prop.z,
                        prop.trunkRadius * 0.7f, prop.trunkHeight * 0.5f, prop.trunkRadius * 0.7f,
                        0x4a3728
                    )
                    val tiers = 3
                    for (t in 0 until tiers) {
                        val y = prop.y + prop.trunkHeight * 0.45f + t * prop.crownRadius * 0.9f
                        val r = prop.crownRadius * (1f - t * 0.28f)
                        b.cone(prop.x, y, prop.z, r, prop.crownRadius * 1.1f, shade(tint, 1f - t * 0.06f), 6)
                    }
                    if (biome.id == BiomeId.FROZEN_HIGHLANDS) {
                        b.cone(
                            prop.x, prop.y + prop.trunkHeight * 0.45f + (tiers - 1) * prop.crownRadius * 0.9f,
                            prop.z, prop.crownRadius * 0.62f, prop.crownRadius * 0.9f,
                            0xeef6ff, 6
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

    private fun biomeFoliage(biomeId: BiomeId, tint: Float, blend: BiomeBlend): Int =
        when (biomeId) {
            BiomeId.EMERALD_FOREST -> lerpColor(0x2d6a4f, blend.foliage, 0.55f + tint * 0.25f)
            BiomeId.FROZEN_HIGHLANDS -> lerpColor(0x8ecae6, 0xd8f3dc, tint)
            BiomeId.DESERT_CANYON -> lerpColor(0xc9a66b, 0xa3b18a, tint * 0.4f)
            BiomeId.TROPICAL_ISLANDS -> lerpColor(0x40916c, 0x95d5b2, tint)
            BiomeId.AUTUMN_VALLEY -> lerpColor(0xd4a373, 0xe76f51, tint)
            BiomeId.VOLCANIC_LANDS -> lerpColor(0x6c757d, 0xad2831, tint * 0.5f)
            BiomeId.SKY_KINGDOM -> lerpColor(0x90e0ef, 0xcaf0f8, tint)
            else -> blend.foliage
        }

    private fun buildCollectibles(data: ChunkData): Mesh {
        val b = MeshBuilder()
        for (c in data.collectibles) {
            if (c.collected) continue
            val color = when (c.kind) {
                CollectibleKind.GOLDEN_FEATHER -> 0xfbbf24
                CollectibleKind.RARE_CRYSTAL -> 0xa78bfa
                else -> 0x38bdf8
            }
            b.sphere(c.x, c.y, c.z, 0.55f, 0.55f, 0.55f, color, 3, 5)
        }
        return b.build(program.program)
    }
}

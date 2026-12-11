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
            ChunkLod.NEAR -> 34
            ChunkLod.MID -> 18
            ChunkLod.FAR -> 9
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
        val biome = biomeManager.biomeById(data.biomeId)
        for (prop in data.vegetation) {
            val tint = biomeFoliage(biome.id, prop.tint, blend)
            when (prop.variant) {
                PropVariant.CACTUS -> {
                    val cactus = 0x3f7d4a
                    b.box(
                        prop.x, prop.y + prop.trunkHeight * 0.5f, prop.z,
                        prop.trunkRadius, prop.trunkHeight * 0.5f, prop.trunkRadius, cactus
                    )
                    b.box(
                        prop.x + prop.trunkRadius * 1.6f, prop.y + prop.trunkHeight * 0.62f, prop.z,
                        prop.trunkRadius * 0.9f, prop.trunkRadius * 0.5f, prop.trunkRadius * 0.9f,
                        shade(cactus, 1.12f)
                    )
                    b.box(
                        prop.x - prop.trunkRadius * 1.4f, prop.y + prop.trunkHeight * 0.78f, prop.z,
                        prop.trunkRadius * 0.75f, prop.trunkRadius * 0.45f, prop.trunkRadius * 0.75f,
                        shade(cactus, 0.94f)
                    )
                    b.sphere(
                        prop.x, prop.y + prop.trunkHeight + prop.trunkRadius * 0.2f, prop.z,
                        prop.trunkRadius * 0.9f, prop.trunkRadius * 0.6f, prop.trunkRadius * 0.9f,
                        0xf472b6, 2, 4
                    )
                }
                PropVariant.SHRUB -> {
                    b.sphere(
                        prop.x, prop.y + prop.crownRadius * 0.6f, prop.z,
                        prop.crownRadius, prop.crownRadius * 0.72f, prop.crownRadius,
                        tint, 3, 5
                    )
                    b.sphere(
                        prop.x + prop.crownRadius * 0.5f, prop.y + prop.crownRadius * 0.4f,
                        prop.z + prop.crownRadius * 0.3f,
                        prop.crownRadius * 0.62f, prop.crownRadius * 0.5f, prop.crownRadius * 0.62f,
                        shade(tint, 1.12f), 2, 4
                    )
                }
                PropVariant.FLOWER -> {
                    b.box(
                        prop.x, prop.y + 0.22f * prop.scale, prop.z,
                        0.03f, 0.24f * prop.scale, 0.03f, 0x4b7f3a
                    )
                    b.sphere(
                        prop.x, prop.y + 0.52f * prop.scale, prop.z,
                        0.17f * prop.scale, 0.13f * prop.scale, 0.17f * prop.scale,
                        flowerColor(prop.tint), 3, 5
                    )
                }
                PropVariant.GRASS -> {
                    for (k in 0 until 3) {
                        val a = prop.rotationY + k * 2.094f
                        b.box(
                            prop.x + kotlin.math.cos(a) * 0.2f,
                            prop.y + 0.32f * prop.scale,
                            prop.z + kotlin.math.sin(a) * 0.2f,
                            0.05f, 0.34f * prop.scale, 0.05f,
                            shade(tint, 1.18f)
                        )
                    }
                }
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
                        // glowing magma seam at the base of basalt spires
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
                    if (biome.id == BiomeId.TROPICAL_ISLANDS) {
                        b.sphere(
                            prop.x, prop.y + prop.crownYOffset - 0.35f, prop.z,
                            0.42f, 0.42f, 0.42f, 0x9a6b3a, 3, 5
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
                    if (biome.id == BiomeId.FROZEN_HIGHLANDS) {
                        // snow load on the top tier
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

    /** Wildflower palette keyed off the prop's random tint. */
    private fun flowerColor(tint: Float): Int = when {
        tint < 0.2f -> 0xfacc15
        tint < 0.4f -> 0xf472b6
        tint < 0.6f -> 0xe879f9
        tint < 0.75f -> 0xf8fafc
        tint < 0.9f -> 0xfb923c
        else -> 0x60a5fa
    }

    /** Per-biome foliage palette: each biome reads as its own ecosystem. */
    private fun biomeFoliage(biomeId: BiomeId, tint: Float, blend: BiomeBlend): Int =
        when (biomeId) {
            BiomeId.EMERALD_FOREST ->
                lerpColor(0x1f4d2c, 0x4f8f45, tint)
            BiomeId.FROZEN_HIGHLANDS ->
                lerpColor(0x2f6b5a, 0x9ec4b8, tint * 0.8f)
            BiomeId.DESERT_CANYON ->
                lerpColor(0x6b7a3b, 0xa89a58, tint * 0.7f)
            BiomeId.TROPICAL_ISLANDS ->
                lerpColor(0x1f7a45, 0x4fbf6d, tint)
            BiomeId.AUTUMN_VALLEY ->
                lerpColor(0xa84824, 0xe0a23c, tint)
            BiomeId.VOLCANIC_LANDS ->
                lerpColor(0x6b2416, 0x2a2226, tint)
            BiomeId.SKY_KINGDOM ->
                lerpColor(0x3b8078, 0x9fe8de, tint)
            else -> lerpColor(blend.foliage, blend.groundPrimary, tint * 0.55f)
        }

    private fun buildLowProps(data: ChunkData): Mesh {
        val b = MeshBuilder()
        val blend = biomeManager.sampleBiomeAtXZ(
            data.worldX + CHUNK_SIZE * 0.5f, data.worldZ + CHUNK_SIZE * 0.5f
        )
        val biome = biomeManager.biomeById(data.biomeId)
        for (prop in data.vegetation) {
            val tint = biomeFoliage(biome.id, prop.tint, blend)
            when (prop.variant) {
                PropVariant.CACTUS -> {
                    b.box(
                        prop.x, prop.y + prop.trunkHeight * 0.5f, prop.z,
                        prop.trunkRadius, prop.trunkHeight * 0.5f, prop.trunkRadius, 0x3f7d4a
                    )
                }
                PropVariant.SHRUB, PropVariant.GRASS -> {
                    b.sphere(
                        prop.x, prop.y + 0.28f * prop.scale, prop.z,
                        prop.crownRadius, prop.crownRadius * 0.6f, prop.crownRadius, tint, 2, 4
                    )
                }
                PropVariant.FLOWER -> {
                    b.sphere(
                        prop.x, prop.y + 0.4f * prop.scale, prop.z,
                        0.18f * prop.scale, 0.14f * prop.scale, 0.18f * prop.scale,
                        flowerColor(prop.tint), 2, 4
                    )
                }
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

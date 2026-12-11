package com.skybound.wildhorizons.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.atan2
import kotlin.math.PI

// Biome climate blending, day/night, world generation, chunk streaming.

data class BiomeBlend(
    val primary: BiomeSpec,
    val secondary: BiomeSpec,
    val blendFactor: Float,
    val skyTop: Int,
    val skyHorizon: Int,
    val fog: Int,
    val fogDensity: Float,
    val sun: Int,
    val groundPrimary: Int,
    val groundSecondary: Int,
    val rock: Int,
    val foliage: Int,
    val water: Int,
    val amplitude: Float,
    val frequency: Float,
    val ridgeSharpness: Float,
    val waterLevel: Float,
    val hasWater: Boolean
)

data class DayNightState(
    val phase: Float,
    val label: String,
    val sunElevation: Float,
    val sunAzimuth: Float,
    val ambient: Float,
    val skyTint: Int,
    val isNight: Boolean
)

private const val BIOME_SPAN_METERS = 720f
private const val TRANSITION_METERS = 180f

class BiomeManager {
    private var pinned: BiomeId? = null
    private var weatherTimer = 0f
    var currentWeather: Weather = Weather.CLEAR
        private set
    private var dayTimeSeconds = 52f
    private val dayCycleDuration = 210f

    fun setPinnedBiome(id: BiomeId?) { pinned = id }
    fun reset(pinnedBiome: BiomeId? = null) {
        pinned = pinnedBiome; weatherTimer = 18f; currentWeather = Weather.CLEAR; dayTimeSeconds = 52f
    }

    fun update(dt: Float, distanceMeters: Float): Pair<Weather, DayNightState> {
        dayTimeSeconds = (dayTimeSeconds + dt) % dayCycleDuration
        weatherTimer -= dt
        if (weatherTimer <= 0f) {
            val blend = sampleBiomeAtDistance(distanceMeters)
            val pool = blend.primary.weatherPool
            val frac = ((distanceMeters * 0.13f + dayTimeSeconds) % 1f + 1f) % 1f
            val idx = floor(frac * pool.size).toInt()
            currentWeather = pool[abs(idx) % pool.size]
            weatherTimer = 24f + (distanceMeters * 7f) % 16f
        }
        return currentWeather to dayNightState()
    }

    fun dayNightState(): DayNightState {
        val phase = dayTimeSeconds / dayCycleDuration
        val sunElevation = sin(phase * 2f * PI.toFloat()) * 1.15f
        val sunAzimuth = phase * 2f * PI.toFloat() * 0.5f + 0.6f
        val daylight = clamp((sin(phase * 2f * PI.toFloat()) + 0.35f) / 1.35f, 0.2f, 1f)
        var label = "High Noon"; var tint = 0xffffff
        if (phase < 0.12f || phase > 0.92f) { label = "Sunrise"; tint = 0xffc89a }
        else if (phase < 0.38f) { label = "Daylight"; tint = 0xffffff }
        else if (phase < 0.55f) { label = "Golden Sunset"; tint = 0xff9f75 }
        else if (phase < 0.85f) { label = "Starlit Night"; tint = 0x5c72a8 }
        else { label = "First Light"; tint = 0xd8a8c8 }
        return DayNightState(phase, label, sunElevation, sunAzimuth, daylight, tint, phase >= 0.58f && phase <= 0.88f)
    }

    fun biomeById(id: BiomeId): BiomeSpec = Catalog.biome(id)
    fun sampleBiomeAtZ(worldZ: Float): BiomeBlend = sampleBiomeAtXZ(0f, worldZ)

    fun sampleBiomeAtXZ(worldX: Float, worldZ: Float): BiomeBlend {
        pinned?.let { return singleBlend(biomeById(it)) }
        val radial = hypot(worldX, worldZ)
        val climateWarp = sin(worldX * 0.0022f + 0.4f) * 165f + cos(worldZ * 0.0019f - 0.7f) * 135f
        val effectiveDist = max(0f, radial + max(-radial * 0.35f, climateWarp))
        return sampleBiomeAtDistance(effectiveDist)
    }

    fun sampleBiomeAtDistance(distanceMeters: Float): BiomeBlend {
        pinned?.let { return singleBlend(biomeById(it)) }
        val total = Catalog.BIOMES.size
        val rawSegment = max(0f, distanceMeters) / BIOME_SPAN_METERS
        val indexA = (floor(rawSegment).toInt() % total + total) % total
        val indexB = (indexA + 1) % total
        val within = distanceMeters % BIOME_SPAN_METERS
        val transitionStart = BIOME_SPAN_METERS - TRANSITION_METERS
        val t = if (within > transitionStart) smoothstep(transitionStart, BIOME_SPAN_METERS, within) else 0f
        val a = Catalog.BIOMES[indexA]; val b = Catalog.BIOMES[indexB]
        return BiomeBlend(
            primary = a, secondary = b, blendFactor = t,
            skyTop = lerpColor(a.skyTop, b.skyTop, t), skyHorizon = lerpColor(a.skyHorizon, b.skyHorizon, t),
            fog = lerpColor(a.fog, b.fog, t), fogDensity = lerp(a.fogDensity, b.fogDensity, t),
            sun = lerpColor(a.sun, b.sun, t),
            groundPrimary = lerpColor(a.groundPrimary, b.groundPrimary, t),
            groundSecondary = lerpColor(a.groundSecondary, b.groundSecondary, t),
            rock = lerpColor(a.rock, b.rock, t), foliage = lerpColor(a.foliage, b.foliage, t),
            water = lerpColor(a.water, b.water, t),
            amplitude = lerp(a.amplitude, b.amplitude, t), frequency = lerp(a.frequency, b.frequency, t),
            ridgeSharpness = lerp(a.ridgeSharpness, b.ridgeSharpness, t),
            waterLevel = lerp(a.waterLevel, b.waterLevel, t),
            hasWater = if (t < 0.5f) a.hasWater else b.hasWater
        )
    }

    fun progressInCurrentBiome(distanceMeters: Float): Float {
        if (pinned != null) return 1f
        return (distanceMeters % BIOME_SPAN_METERS) / BIOME_SPAN_METERS
    }

    private fun singleBlend(b: BiomeSpec) = BiomeBlend(
        primary = b, secondary = b, blendFactor = 0f,
        skyTop = b.skyTop, skyHorizon = b.skyHorizon, fog = b.fog, fogDensity = b.fogDensity, sun = b.sun,
        groundPrimary = b.groundPrimary, groundSecondary = b.groundSecondary,
        rock = b.rock, foliage = b.foliage, water = b.water,
        amplitude = b.amplitude, frequency = b.frequency, ridgeSharpness = b.ridgeSharpness,
        waterLevel = b.waterLevel, hasWater = b.hasWater
    )
}

enum class PropVariant { PINE, BROADLEAF, PALM, CRYSTAL, ROCK_SPIRE, AUTUMN_TREE, BOULDER }

data class PropInstance(
    val x: Float, val y: Float, val z: Float, val scale: Float, val rotationY: Float,
    val variant: PropVariant, val tint: Float,
    val trunkHeight: Float, val trunkRadius: Float, val crownYOffset: Float, val crownRadius: Float
)

data class CaveFormation(
    val id: String, val x: Float, val y: Float, val z: Float,
    val radius: Float, val length: Float, val rotationY: Float, val biomeId: BiomeId, val wallThickness: Float
)

data class CollectibleNode(
    val id: String, val kind: CollectibleKind, val x: Float, val y: Float, val z: Float,
    var collected: Boolean, val value: Int
)

data class ThermalUpdraft(
    val id: String, val x: Float, val y: Float, val z: Float, val radius: Float, val height: Float
)

data class ChunkData(
    val key: String, val cx: Int, val cz: Int, val worldX: Float, val worldZ: Float, val biomeId: BiomeId,
    val vegetation: MutableList<PropInstance> = mutableListOf(),
    val caves: MutableList<CaveFormation> = mutableListOf(),
    val collectibles: MutableList<CollectibleNode> = mutableListOf(),
    val updrafts: MutableList<ThermalUpdraft> = mutableListOf(),
    val hasRiver: Boolean = false, val waterLevel: Float = -6f, val waterColor: Int = 0x1b5c73,
    var isFinishChunk: Boolean = false
)

const val CHUNK_SIZE = 96f

class WorldGenerator(seed: Int, private val biomeManager: BiomeManager) {
    private var seed = seed
    private var finishX = 0f
    private var finishZ = -5000f

    fun setSeed(s: Int) { seed = s }
    fun setFinishLocation(x: Float, z: Float) { finishX = x; finishZ = z }
    fun finishLocation(): Triple<Float, Float, Float> = Triple(finishX, sampleTerrainHeight(finishX, finishZ), finishZ)
    fun finishX() = finishX
    fun finishZ() = finishZ

    fun sampleRiverFactor(worldX: Float, worldZ: Float): Float {
        val riverWave = fbm2D(worldX * 0.0021f, worldZ * 0.0021f, seed + 55, 3)
        val branchWave = fbm2D(worldX * 0.0014f + 42f, worldZ * 0.0014f - 28f, seed + 131, 2)
        val d1 = abs(riverWave) / 0.075f
        val d2 = abs(branchWave - 0.16f) / 0.065f
        return min(d1, d2)
    }

    fun sampleTerrainSlope(worldX: Float, worldZ: Float): Float {
        val eps = 2.0f
        val hl = sampleTerrainHeight(worldX - eps, worldZ)
        val hr = sampleTerrainHeight(worldX + eps, worldZ)
        val hd = sampleTerrainHeight(worldX, worldZ - eps)
        val hu = sampleTerrainHeight(worldX, worldZ + eps)
        return hypot(hr - hl, hu - hd) / (2f * eps)
    }

    fun sampleTerrainHeight(worldX: Float, worldZ: Float): Float {
        val blend = biomeManager.sampleBiomeAtXZ(worldX, worldZ)
        val freq = blend.frequency; val amp = blend.amplitude
        val warpX = fbm2D(worldX * freq * 0.45f, worldZ * freq * 0.45f, seed + 19, 2) * 34f
        val warpZ = fbm2D(worldX * freq * 0.45f + 31f, worldZ * freq * 0.45f - 17f, seed + 41, 2) * 34f
        val wx = worldX + warpX; val wz = worldZ + warpZ
        val continental = fbm2D(wx * freq * 0.42f, wz * freq * 0.42f, seed + 7, 3)
        val hills = fbm2D(wx * freq, wz * freq, seed, 4)
        val ridges = ridgedFbm2D(wx * freq * 0.72f, wz * freq * 0.72f, seed + 77, 4)
        val micro = fbm2D(worldX * 0.042f, worldZ * 0.042f, seed + 211, 2) * 1.9f
        val mountainBelt = smoothstep(-0.15f, 0.55f, continental)
        val rawMountain = hills * amp * 0.75f + ridges.pow(blend.ridgeSharpness) * amp * (0.45f + mountainBelt * 1.35f) + continental * 14f
        val terraceStep = 9.0f
        val terraced = rawMountain + sin((rawMountain / terraceStep) * 2f * PI.toFloat()) * (terraceStep * 0.08f)
        val riverDist = sampleRiverFactor(worldX, worldZ)
        val riverBank = smoothstep(0.45f, 2.2f, riverDist)
        val riverCut = (1f - riverBank) * (if (blend.hasWater) 14.5f else 8.5f)
        var h = terraced * (0.35f + 0.65f * riverBank) + micro - riverCut + 5.5f
        if (blend.hasWater && riverDist < 1.35f) {
            val centerMask = 1f - smoothstep(0.25f, 1.35f, riverDist)
            val riverBed = blend.waterLevel - 2.8f
            h = h * (1f - centerMask * 0.72f) + riverBed * (centerMask * 0.72f)
        }
        if (blend.primary.id == BiomeId.SKY_KINGDOM && blend.blendFactor < 0.5f) {
            val islandNoise = fbm2D(wx * 0.015f, wz * 0.015f, seed + 909, 3)
            val cliffEdge = smoothstep(-0.1f, 0.2f, islandNoise)
            h = -22f + cliffEdge * (28f + ridges * 30f)
        }
        val distOrigin = hypot(worldX, worldZ)
        if (distOrigin < 95f) {
            val originFlat = 1f - smoothstep(28f, 95f, distOrigin)
            val meadowH = 8f + hills * 2.5f
            h = h * (1f - originFlat) + meadowH * originFlat
        }
        val distFinish = hypot(worldX - finishX, worldZ - finishZ)
        if (distFinish < 78f) {
            val plateauMask = 1f - smoothstep(28f, 78f, distFinish)
            h = h * (1f - plateauMask) + 18f * plateauMask
        }
        return h
    }

    fun generateChunkData(cx: Int, cz: Int, vegetationDensity: Float = 1f): ChunkData {
        val worldX = cx * CHUNK_SIZE; val worldZ = cz * CHUNK_SIZE
        val centerX = worldX + CHUNK_SIZE * 0.5f; val centerZ = worldZ + CHUNK_SIZE * 0.5f
        val blend = biomeManager.sampleBiomeAtXZ(centerX, centerZ)
        val biome = blend.primary
        val chunkSeed = (seed xor (cx * 73856093) xor (cz * 19349663))
        val rng = Rng(chunkSeed)
        val data = ChunkData(
            key = "$cx,$cz", cx = cx, cz = cz, worldX = worldX, worldZ = worldZ,
            biomeId = biome.id, hasRiver = biome.hasWater, waterLevel = blend.waterLevel, waterColor = blend.water
        )
        val distFinish = hypot(centerX - finishX, centerZ - finishZ)
        val isFinishChunk = distFinish <= CHUNK_SIZE * 0.85f

        // Sparse, readable landmarks — stylized realistic density
        val density = clamp(vegetationDensity, 0.25f, 1f)
        val baseCount = when (biome.id) {
            BiomeId.EMERALD_FOREST -> 18
            BiomeId.TROPICAL_ISLANDS -> 14
            BiomeId.FROZEN_HIGHLANDS -> 12
            BiomeId.VOLCANIC_LANDS -> 10
            BiomeId.DESERT_CANYON -> 8
            BiomeId.SKY_KINGDOM -> 6
            else -> 12
        }
        val propCount = (baseCount * density).toInt().coerceAtLeast(2)
        var placed = 0; var attempts = 0; val maxAttempts = propCount * 4
        while (placed < propCount && attempts < maxAttempts) {
            attempts++
            val px = worldX + rng.next() * CHUNK_SIZE
            val pz = worldZ + rng.next() * CHUNK_SIZE
            if (hypot(px - finishX, pz - finishZ) < 40f) continue
            val py = sampleTerrainHeight(px, pz)
            if (biome.hasWater && py < blend.waterLevel - 0.1f) continue
            if (py < -12f) continue
            val slope = sampleTerrainSlope(px, pz)
            if (slope > 0.85f) continue
            var tooClose = false
            for (existing in data.vegetation) {
                if (hypot(px - existing.x, pz - existing.z) < 9.5f) { tooClose = true; break }
            }
            if (tooClose) continue
            val isShoreline = biome.hasWater && py >= blend.waterLevel - 0.15f && py < blend.waterLevel + 1.8f
            val isHighCrag = py > 30f || slope > 0.65f
            var variant = PropVariant.PINE
            if (isShoreline || rng.next() < 0.14f) variant = PropVariant.BOULDER
            else if (isHighCrag) variant = if (rng.next() > 0.40f) PropVariant.ROCK_SPIRE else PropVariant.BOULDER
            else when (biome.id) {
                BiomeId.EMERALD_FOREST -> variant = if (rng.next() > 0.35f) PropVariant.PINE else PropVariant.BROADLEAF
                BiomeId.FROZEN_HIGHLANDS -> variant = if (rng.next() > 0.28f) PropVariant.PINE else PropVariant.ROCK_SPIRE
                BiomeId.DESERT_CANYON -> variant = if (rng.next() > 0.35f) PropVariant.ROCK_SPIRE else PropVariant.BOULDER
                BiomeId.TROPICAL_ISLANDS -> variant = if (rng.next() > 0.3f) PropVariant.PALM else PropVariant.BROADLEAF
                BiomeId.AUTUMN_VALLEY -> variant = if (rng.next() > 0.2f) PropVariant.AUTUMN_TREE else PropVariant.BROADLEAF
                BiomeId.VOLCANIC_LANDS -> variant = if (rng.next() > 0.35f) PropVariant.ROCK_SPIRE else PropVariant.BOULDER
                BiomeId.SKY_KINGDOM -> variant = if (rng.next() > 0.4f) PropVariant.CRYSTAL else PropVariant.BROADLEAF
            }
            val scale = if (variant == PropVariant.BOULDER) 1.05f + rng.next() * 1.55f else 1.15f + rng.next() * 1.15f
            var trunkHeight = 5.2f * scale; var trunkRadius = 0.45f * scale
            var crownYOffset = 6.2f * scale; var crownRadius = 2.45f * scale
            when (variant) {
                PropVariant.BOULDER -> { trunkHeight = 0f; trunkRadius = 0f; crownYOffset = 0.85f * scale; crownRadius = 1.65f * scale }
                PropVariant.ROCK_SPIRE, PropVariant.CRYSTAL -> { trunkHeight = 8.4f * scale; trunkRadius = 1.6f * scale; crownYOffset = 4.2f * scale; crownRadius = 1.7f * scale }
                PropVariant.PALM -> { trunkHeight = 6.2f * scale; trunkRadius = 0.34f * scale; crownYOffset = 6.1f * scale; crownRadius = 2.3f * scale }
                PropVariant.BROADLEAF, PropVariant.AUTUMN_TREE -> { trunkHeight = 4.0f * scale; trunkRadius = 0.46f * scale; crownYOffset = 5.4f * scale; crownRadius = 2.75f * scale }
                else -> Unit
            }
            data.vegetation.add(PropInstance(px, py - 0.3f, pz, scale, rng.next() * 2f * PI.toFloat(), variant, rng.next(), trunkHeight, trunkRadius, crownYOffset, crownRadius))
            placed++
        }

        if (hypot(centerX, centerZ) > 120f && !isFinishChunk && rng.next() > 0.68f) {
            val caveX = worldX + CHUNK_SIZE * (0.3f + rng.next() * 0.4f)
            val caveZ = worldZ + CHUNK_SIZE * (0.3f + rng.next() * 0.4f)
            val floorY = sampleTerrainHeight(caveX, caveZ)
            if (floorY > (if (biome.hasWater) blend.waterLevel + 1.5f else -10f) && floorY < 34f) {
                val radius = 8.2f + rng.next() * 3.4f; val length = 26f + rng.next() * 14f
                data.caves.add(CaveFormation("cave_${cx}_$cz", caveX, floorY - 1.2f, caveZ, radius, length, rng.next() * PI.toFloat(), biome.id, 3.4f))
                data.collectibles.add(CollectibleNode("cave_col_${cx}_$cz", if (rng.next() > 0.45f) CollectibleKind.RARE_CRYSTAL else CollectibleKind.GOLDEN_FEATHER, caveX, floorY + radius * 0.42f, caveZ, false, 3))
            }
        }

        if (rng.next() > 0.52f) {
            val ux = worldX + CHUNK_SIZE * (0.25f + rng.next() * 0.5f)
            val uz = worldZ + CHUNK_SIZE * (0.25f + rng.next() * 0.5f)
            val uy = max(sampleTerrainHeight(ux, uz), blend.waterLevel)
            data.updrafts.add(ThermalUpdraft("upd_${cx}_$cz", ux, uy + 1f, uz, 12f, 46f))
        }

        val collectCount = 2 + (rng.next() * 3f).toInt()
        for (i in 0 until collectCount) {
            val px = worldX + rng.next() * CHUNK_SIZE; val pz = worldZ + rng.next() * CHUNK_SIZE
            val py = sampleTerrainHeight(px, pz) + 2.5f + rng.next() * 4f
            if (biome.hasWater && py < blend.waterLevel + 1f) continue
            data.collectibles.add(CollectibleNode("col_${cx}_${cz}_$i", CollectibleKind.GOLDEN_FEATHER, px, py, pz, false, 1))
        }

        if (isFinishChunk) data.isFinishChunk = true
        return data
    }
}

data class ManagedChunk(val data: ChunkData, var lod: ChunkLod)

enum class ChunkLod { NEAR, MID, FAR }

class ChunkManager(private val worldGen: WorldGenerator, private val biomeManager: BiomeManager) {
    private val loaded = LinkedHashMap<String, ManagedChunk>()
    private var viewDistanceChunks = 4
    private var vegetationDensity = 1f

    fun configure(viewDistanceChunks: Int, density: Float) {
        this.viewDistanceChunks = viewDistanceChunks
        vegetationDensity = density
    }

    fun update(playerX: Float, playerZ: Float, callback: ChunkLifecycle) {
        val pcx = floor(playerX / CHUNK_SIZE).toInt()
        val pcz = floor(playerZ / CHUNK_SIZE).toInt()
        val needed = HashSet<String>()
        val toCreate = ArrayList<IntArray>()
        for (dz in -viewDistanceChunks..viewDistanceChunks) {
            for (dx in -viewDistanceChunks..viewDistanceChunks) {
                val cx = pcx + dx; val cz = pcz + dz
                val key = "$cx,$cz"
                needed.add(key)
                if (!loaded.containsKey(key)) toCreate.add(intArrayOf(cx, cz))
            }
        }
        for (item in toCreate) {
            val data = worldGen.generateChunkData(item[0], item[1], vegetationDensity)
            val dist = max(abs(item[0] - pcx), abs(item[1] - pcz))
            val lod = when {
                dist <= 1 -> ChunkLod.NEAR
                dist <= 3 -> ChunkLod.MID
                else -> ChunkLod.FAR
            }
            val managed = ManagedChunk(data, lod)
            loaded[data.key] = managed
            callback.onChunkCreate(managed)
        }
        val toRemove = loaded.keys.filter { it !in needed }
        for (key in toRemove) {
            loaded.remove(key)
            callback.onChunkUnload(key)
        }
        for ((key, chunk) in loaded) {
            val parts = key.split(",")
            val cx = parts[0].toInt(); val cz = parts[1].toInt()
            val dist = max(abs(cx - pcx), abs(cz - pcz))
            val lod = when {
                dist <= 1 -> ChunkLod.NEAR
                dist <= 3 -> ChunkLod.MID
                else -> ChunkLod.FAR
            }
            if (chunk.lod != lod) {
                chunk.lod = lod
                callback.onChunkLodChange(chunk)
            }
        }
    }

    fun allChunks(): Collection<ManagedChunk> = loaded.values
    fun clear() { loaded.clear() }
}

interface ChunkLifecycle {
    fun onChunkCreate(chunk: ManagedChunk)
    fun onChunkLodChange(chunk: ManagedChunk)
    fun onChunkUnload(key: String)
}

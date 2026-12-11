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

// ---------------------------------------------------------------------------
// Biome climate blending, day/night state, procedural world generation and
// streaming chunk lifecycle — native port of BiomeManager / WorldGenerator /
// ChunkManager.
// ---------------------------------------------------------------------------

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

    fun setPinnedBiome(id: BiomeId?) {
        pinned = id
    }

    fun reset(pinnedBiome: BiomeId? = null) {
        pinned = pinnedBiome
        weatherTimer = 18f
        currentWeather = Weather.CLEAR
        dayTimeSeconds = 52f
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

        var label = "High Noon"
        var tint = 0xffffff
        if (phase < 0.12f || phase > 0.92f) {
            label = "Sunrise"; tint = 0xffc89a
        } else if (phase < 0.38f) {
            label = "Daylight"; tint = 0xffffff
        } else if (phase < 0.55f) {
            label = "Golden Sunset"; tint = 0xff9f75
        } else if (phase < 0.85f) {
            label = "Starlit Night"; tint = 0x5c72a8
        } else {
            label = "First Light"; tint = 0xd8a8c8
        }

        return DayNightState(
            phase = phase,
            label = label,
            sunElevation = sunElevation,
            sunAzimuth = sunAzimuth,
            ambient = daylight,
            skyTint = tint,
            isNight = phase >= 0.58f && phase <= 0.88f
        )
    }

    fun biomeById(id: BiomeId): BiomeSpec = Catalog.biome(id)

    fun sampleBiomeAtZ(worldZ: Float): BiomeBlend = sampleBiomeAtXZ(0f, worldZ)

    /** True 2D spatial climate biome sampling across the open 360-degree continent. */
    fun sampleBiomeAtXZ(worldX: Float, worldZ: Float): BiomeBlend {
        pinned?.let { return singleBlend(biomeById(it)) }
        val radial = hypot(worldX, worldZ)
        val climateWarp =
            sin(worldX * 0.0022f + 0.4f) * 165f + cos(worldZ * 0.0019f - 0.7f) * 135f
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
        val t = if (within > transitionStart)
            smoothstep(transitionStart, BIOME_SPAN_METERS, within) else 0f

        val a = Catalog.BIOMES[indexA]
        val b = Catalog.BIOMES[indexB]
        return BiomeBlend(
            primary = a,
            secondary = b,
            blendFactor = t,
            skyTop = lerpColor(a.skyTop, b.skyTop, t),
            skyHorizon = lerpColor(a.skyHorizon, b.skyHorizon, t),
            fog = lerpColor(a.fog, b.fog, t),
            fogDensity = lerp(a.fogDensity, b.fogDensity, t),
            sun = lerpColor(a.sun, b.sun, t),
            groundPrimary = lerpColor(a.groundPrimary, b.groundPrimary, t),
            groundSecondary = lerpColor(a.groundSecondary, b.groundSecondary, t),
            rock = lerpColor(a.rock, b.rock, t),
            foliage = lerpColor(a.foliage, b.foliage, t),
            water = lerpColor(a.water, b.water, t),
            amplitude = lerp(a.amplitude, b.amplitude, t),
            frequency = lerp(a.frequency, b.frequency, t),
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
        skyTop = b.skyTop, skyHorizon = b.skyHorizon, fog = b.fog,
        fogDensity = b.fogDensity, sun = b.sun,
        groundPrimary = b.groundPrimary, groundSecondary = b.groundSecondary,
        rock = b.rock, foliage = b.foliage, water = b.water,
        amplitude = b.amplitude, frequency = b.frequency,
        ridgeSharpness = b.ridgeSharpness, waterLevel = b.waterLevel,
        hasWater = b.hasWater
    )
}

// ---------------------------------------------------------------------------
// World generation
// ---------------------------------------------------------------------------

enum class PropVariant {
    PINE, BROADLEAF, PALM, CRYSTAL, ROCK_SPIRE, AUTUMN_TREE, BOULDER,
    CACTUS, SHRUB, FLOWER, GRASS
}

data class PropInstance(
    val x: Float,
    val y: Float,
    val z: Float,
    val scale: Float,
    val rotationY: Float,
    val variant: PropVariant,
    val tint: Float,
    val trunkHeight: Float,
    val trunkRadius: Float,
    val crownYOffset: Float,
    val crownRadius: Float
)

data class CaveFormation(
    val id: String,
    val x: Float,
    val y: Float,
    val z: Float,
    val radius: Float,
    val length: Float,
    val rotationY: Float,
    val biomeId: BiomeId,
    val wallThickness: Float
)

data class CollectibleNode(
    val id: String,
    val kind: CollectibleKind,
    val x: Float,
    val y: Float,
    val z: Float,
    var collected: Boolean,
    val value: Int
)

data class ThermalUpdraft(
    val id: String,
    val x: Float,
    val y: Float,
    val z: Float,
    val radius: Float,
    val height: Float
)

data class ChunkData(
    val key: String,
    val cx: Int,
    val cz: Int,
    val worldX: Float,
    val worldZ: Float,
    val biomeId: BiomeId,
    val vegetation: MutableList<PropInstance> = mutableListOf(),
    val caves: MutableList<CaveFormation> = mutableListOf(),
    val collectibles: MutableList<CollectibleNode> = mutableListOf(),
    val updrafts: MutableList<ThermalUpdraft> = mutableListOf(),
    val hasRiver: Boolean = false,
    val waterLevel: Float = -6f,
    val waterColor: Int = 0x1b5c73,
    var isFinishChunk: Boolean = false
)

const val CHUNK_SIZE = 96f

class WorldGenerator(seed: Int, private val biomeManager: BiomeManager) {

    private var seed = seed
    private var finishX = 0f
    private var finishZ = -5000f

    fun setSeed(s: Int) {
        seed = s
    }

    fun setFinishLocation(x: Float, z: Float) {
        finishX = x
        finishZ = z
    }

    fun finishLocation(): Triple<Float, Float, Float> =
        Triple(finishX, sampleTerrainHeight(finishX, finishZ), finishZ)

    fun finishX() = finishX
    fun finishZ() = finishZ

    /** Organic 2D river meander metric: 0 = river centerline, >1 = upland. */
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

    /** Continuous natural continent heightfield: hills, rivers, gorges, cliffs and alpine peaks. */
    fun sampleTerrainHeight(worldX: Float, worldZ: Float): Float {
        val blend = biomeManager.sampleBiomeAtXZ(worldX, worldZ)
        val freq = blend.frequency
        val amp = blend.amplitude

        val warpX = fbm2D(worldX * freq * 0.45f, worldZ * freq * 0.45f, seed + 19, 2) * 34f
        val warpZ = fbm2D(worldX * freq * 0.45f + 31f, worldZ * freq * 0.45f - 17f, seed + 41, 2) * 34f
        val wx = worldX + warpX
        val wz = worldZ + warpZ

        val continental = fbm2D(wx * freq * 0.42f, wz * freq * 0.42f, seed + 7, 3)
        val hills = fbm2D(wx * freq, wz * freq, seed, 4)
        val ridges = ridgedFbm2D(wx * freq * 0.72f, wz * freq * 0.72f, seed + 77, 4)
        val micro = fbm2D(worldX * 0.042f, worldZ * 0.042f, seed + 211, 2) * 1.9f

        val mountainBelt = smoothstep(-0.15f, 0.55f, continental)
        val rawMountain = hills * amp * 0.75f +
            ridges.pow(blend.ridgeSharpness) * amp * (0.45f + mountainBelt * 1.35f) +
            continental * 14f

        val terraceStep = 9.0f
        val terraced = rawMountain +
            sin((rawMountain / terraceStep) * 2f * PI.toFloat()) * (terraceStep * 0.08f)

        val riverDist = sampleRiverFactor(worldX, worldZ)
        val riverBank = smoothstep(0.45f, 2.2f, riverDist)
        val riverCut = (1f - riverBank) * (if (blend.hasWater) 14.5f else 8.5f)

        // Large-scale landform mask: broad lowland plains and highland ranges,
        // rather than uniformly noisy hills everywhere.
        val macro = fbm2D(wx * 0.0016f, wz * 0.0016f, seed + 301, 2)
        val macroFactor = 0.42f + (macro * 0.5f + 0.5f) * 1.35f

        var h = (terraced * (0.35f + 0.65f * riverBank) + micro - riverCut + 5.5f) *
            macroFactor
        h = shapeBiome(blend.primary.id, h, blend, wx, wz, ridges, hills, continental)

        if (blend.hasWater && riverDist < 1.35f) {
            val centerMask = 1f - smoothstep(0.25f, 1.35f, riverDist)
            val riverBed = blend.waterLevel - 2.8f
            h = h * (1f - centerMask * 0.72f) + riverBed * (centerMask * 0.72f)
        }

        // Sky Kingdom islands suspended above the misty horizon
        if (blend.primary.id == BiomeId.SKY_KINGDOM && blend.blendFactor < 0.5f) {
            val islandNoise = fbm2D(wx * 0.015f, wz * 0.015f, seed + 909, 3)
            val cliffEdge = smoothstep(-0.1f, 0.2f, islandNoise)
            h = -22f + cliffEdge * (28f + ridges * 30f)
        }

        // Smooth starting meadow around the origin so the spawn is scenic and clear
        val distOrigin = hypot(worldX, worldZ)
        if (distOrigin < 95f) {
            val originFlat = 1f - smoothstep(28f, 95f, distOrigin)
            val meadowH = 8f + hills * 2.5f
            h = h * (1f - originFlat) + meadowH * originFlat
        }

        // Horizon Sanctuary landing plateau around the finish target
        val distFinish = hypot(worldX - finishX, worldZ - finishZ)
        if (distFinish < 78f) {
            val plateauMask = 1f - smoothstep(28f, 78f, distFinish)
            h = h * (1f - plateauMask) + 18f * plateauMask
        }

        return h
    }

    /**
     * Biome landform shaping: every biome gets the silhouette it is known for —
     * meadow plains, alpine ranges, mesas and canyons, island chains, gentle
     * valleys, volcanic cones and floating plateaus.
     */
    private fun shapeBiome(
        biomeId: BiomeId,
        height: Float,
        blend: BiomeBlend,
        wx: Float,
        wz: Float,
        ridges: Float,
        hills: Float,
        continental: Float
    ): Float {
        var h = height
        when (biomeId) {
            BiomeId.EMERALD_FOREST -> {
                // rolling meadows with broad flat pasture between the hills
                val pasture = smoothstep(0.62f, 0.28f, ridges)
                h = lerp(h, 6.5f + hills * 4.5f, pasture * 0.72f)
                h += ridges * 10f
            }
            BiomeId.FROZEN_HIGHLANDS -> {
                // tall sharp alpine ranges
                val range = smoothstep(-0.1f, 0.5f, continental)
                h = h * 0.85f + ridges * ridges * 46f * range + ridges * 12f - 3f
            }
            BiomeId.DESERT_CANYON -> {
                // stepped mesas cut by deep canyons
                val step = 8f
                val quantised = kotlin.math.floor(h / step) * step +
                    smoothstep(0.55f, 0.95f, (h / step) - kotlin.math.floor(h / step)) * step
                val canyon = 1f - smoothstep(
                    0.05f, 0.22f, kotlin.math.abs(fbm2D(wx * 0.0024f, wz * 0.0024f, seed + 57, 2))
                )
                h = lerp(h, quantised, 0.8f) - canyon * 20f
            }
            BiomeId.TROPICAL_ISLANDS -> {
                // turquoise seas punctuated by steep island chains
                val island = fbm2D(wx * 0.0055f, wz * 0.0055f, seed + 611, 3)
                val land = smoothstep(-0.08f, 0.22f, island)
                h = lerp(blend.waterLevel - 9f, 8f + ridges * 22f + hills * 5f, land)
            }
            BiomeId.AUTUMN_VALLEY -> {
                // sheltered terraced valley floors
                val valley = smoothstep(0.58f, 0.22f, ridges)
                h = lerp(h, 5f + hills * 5f, valley * 0.68f)
                h += ridges * 12f
            }
            BiomeId.VOLCANIC_LANDS -> {
                // basalt cones and fissured slopes
                h = h * 1.12f + ridges * ridges * 34f - 4f
                val fissure = 1f - smoothstep(
                    0.04f, 0.14f, kotlin.math.abs(fbm2D(wx * 0.0038f, wz * 0.0038f, seed + 88, 2))
                )
                h -= fissure * 12f
            }
            BiomeId.SKY_KINGDOM -> {
                // suspended plateaus with sheer cliff edges
                val plateau = smoothstep(0.05f, 0.3f, ridges)
                h = lerp(-20f, 16f + ridges * 26f, plateau)
            }
        }
        return h
    }

    fun generateChunkData(cx: Int, cz: Int, vegetationDensity: Float = 1f): ChunkData {
        val worldX = cx * CHUNK_SIZE
        val worldZ = cz * CHUNK_SIZE
        val centerX = worldX + CHUNK_SIZE * 0.5f
        val centerZ = worldZ + CHUNK_SIZE * 0.5f
        val blend = biomeManager.sampleBiomeAtXZ(centerX, centerZ)
        val biome = blend.primary

        val chunkSeed = (seed xor (cx * 73856093) xor (cz * 19349663))
        val rng = Rng(chunkSeed)

        val data = ChunkData(
            key = "$cx,$cz",
            cx = cx,
            cz = cz,
            worldX = worldX,
            worldZ = worldZ,
            biomeId = biome.id,
            hasRiver = biome.hasWater,
            waterLevel = blend.waterLevel,
            waterColor = blend.water
        )

        val distFinish = hypot(centerX - finishX, centerZ - finishZ)
        val isFinishChunk = distFinish <= CHUNK_SIZE * 0.85f

        // 1. Trees grow in groves instead of an even carpet
        val groveCount = (52f * clamp(vegetationDensity, 0.3f, 1f)).toInt()
        val groveThreshold = when (biome.id) {
            BiomeId.EMERALD_FOREST -> -0.30f
            BiomeId.AUTUMN_VALLEY -> -0.26f
            BiomeId.TROPICAL_ISLANDS -> -0.15f
            BiomeId.FROZEN_HIGHLANDS -> -0.05f
            BiomeId.SKY_KINGDOM -> -0.10f
            BiomeId.VOLCANIC_LANDS -> 0.05f
            BiomeId.DESERT_CANYON -> 0.22f
        }
        for (i in 0 until groveCount) {
            val px = worldX + rng.next() * CHUNK_SIZE
            val pz = worldZ + rng.next() * CHUNK_SIZE

            if (hypot(px - finishX, pz - finishZ) < 34f) continue

            val grove = fbm2D(px * 0.0055f, pz * 0.0055f, seed + 811, 2)
            if (grove < groveThreshold) continue

            val py = sampleTerrainHeight(px, pz)
            if (biome.hasWater && py < blend.waterLevel - 0.15f) continue
            if (py < -16f) continue

            val slope = sampleTerrainSlope(px, pz)
            if (slope > 1.15f) continue

            val isShoreline = biome.hasWater && py >= blend.waterLevel - 0.15f &&
                py < blend.waterLevel + 1.6f
            val isHighCrag = py > 28f || slope > 0.72f

            var variant = PropVariant.PINE
            if (isShoreline || rng.next() < 0.12f) {
                variant = PropVariant.BOULDER
            } else if (isHighCrag) {
                variant = if (rng.next() > 0.45f) PropVariant.ROCK_SPIRE else PropVariant.BOULDER
            } else when (biome.id) {
                BiomeId.EMERALD_FOREST -> variant =
                    if (rng.next() > 0.35f) PropVariant.PINE else PropVariant.BROADLEAF
                BiomeId.FROZEN_HIGHLANDS -> variant =
                    if (rng.next() > 0.2f) PropVariant.PINE else PropVariant.ROCK_SPIRE
                BiomeId.DESERT_CANYON -> variant = PropVariant.CACTUS
                BiomeId.TROPICAL_ISLANDS -> variant =
                    if (rng.next() > 0.25f) PropVariant.PALM else PropVariant.BROADLEAF
                BiomeId.AUTUMN_VALLEY -> variant =
                    if (rng.next() > 0.18f) PropVariant.AUTUMN_TREE else PropVariant.BROADLEAF
                BiomeId.VOLCANIC_LANDS -> variant =
                    if (rng.next() > 0.45f) PropVariant.ROCK_SPIRE else PropVariant.BOULDER
                BiomeId.SKY_KINGDOM -> variant =
                    if (rng.next() > 0.4f) PropVariant.CRYSTAL else PropVariant.BROADLEAF
            }

            val scale = if (variant == PropVariant.BOULDER) 0.9f + rng.next() * 1.6f
            else 1.25f + rng.next() * 1.15f

            var trunkHeight = 5.2f * scale
            var trunkRadius = 0.45f * scale
            var crownYOffset = 6.2f * scale
            var crownRadius = 2.45f * scale

            when (variant) {
                PropVariant.CACTUS -> {
                    trunkHeight = 3.4f * scale
                    trunkRadius = 0.42f * scale
                    crownYOffset = 3.2f * scale
                    crownRadius = 0.62f * scale
                }
                PropVariant.BOULDER -> {
                    trunkHeight = 0f; trunkRadius = 0f
                    crownYOffset = 0.85f * scale; crownRadius = 1.65f * scale
                }
                PropVariant.ROCK_SPIRE, PropVariant.CRYSTAL -> {
                    trunkHeight = 8.4f * scale; trunkRadius = 1.6f * scale
                    crownYOffset = 4.2f * scale; crownRadius = 1.7f * scale
                }
                PropVariant.PALM -> {
                    trunkHeight = 6.2f * scale; trunkRadius = 0.34f * scale
                    crownYOffset = 6.1f * scale; crownRadius = 2.3f * scale
                }
                PropVariant.BROADLEAF, PropVariant.AUTUMN_TREE -> {
                    trunkHeight = 4.0f * scale; trunkRadius = 0.46f * scale
                    crownYOffset = 5.4f * scale; crownRadius = 2.75f * scale
                }
                else -> Unit
            }

            data.vegetation.add(
                PropInstance(
                    x = px, y = py - 0.3f, z = pz, scale = scale,
                    rotationY = rng.next() * 2f * PI.toFloat(), variant = variant,
                    tint = rng.next(), trunkHeight = trunkHeight, trunkRadius = trunkRadius,
                    crownYOffset = crownYOffset, crownRadius = crownRadius
                )
            )
        }

        // 2. Understory: flowers, shrubs, grass tufts and desert scrub
        val underCount = (80f * clamp(vegetationDensity, 0.3f, 1f)).toInt()
        for (i in 0 until underCount) {
            val px = worldX + rng.next() * CHUNK_SIZE
            val pz = worldZ + rng.next() * CHUNK_SIZE
            if (hypot(px - finishX, pz - finishZ) < 24f) continue

            val py = sampleTerrainHeight(px, pz)
            if (biome.hasWater && py < blend.waterLevel + 0.1f) continue
            if (py < -14f) continue
            if (sampleTerrainSlope(px, pz) > 0.85f) continue

            val variant = when (biome.id) {
                BiomeId.EMERALD_FOREST ->
                    if (rng.next() > 0.45f) PropVariant.FLOWER else PropVariant.GRASS
                BiomeId.FROZEN_HIGHLANDS ->
                    if (rng.next() > 0.78f) PropVariant.FLOWER else PropVariant.SHRUB
                BiomeId.DESERT_CANYON ->
                    if (rng.next() > 0.7f) PropVariant.SHRUB else PropVariant.CACTUS
                BiomeId.TROPICAL_ISLANDS ->
                    if (rng.next() > 0.4f) PropVariant.FLOWER else PropVariant.GRASS
                BiomeId.AUTUMN_VALLEY ->
                    if (rng.next() > 0.5f) PropVariant.FLOWER else PropVariant.SHRUB
                BiomeId.VOLCANIC_LANDS -> PropVariant.SHRUB
                BiomeId.SKY_KINGDOM ->
                    if (rng.next() > 0.5f) PropVariant.FLOWER else PropVariant.GRASS
            }

            val scale = 0.75f + rng.next() * 0.85f
            val isCactus = variant == PropVariant.CACTUS
            data.vegetation.add(
                PropInstance(
                    x = px, y = py - 0.12f, z = pz, scale = scale,
                    rotationY = rng.next() * 2f * PI.toFloat(), variant = variant,
                    tint = rng.next(),
                    trunkHeight = if (isCactus) 1.6f * scale else 0f,
                    trunkRadius = if (isCactus) 0.3f * scale else 0f,
                    crownYOffset = if (isCactus) 1.5f * scale else 0.3f * scale,
                    crownRadius = if (isCactus) 0.4f * scale else 0.45f * scale
                )
            )
        }

        // 3. Natural hollow mountain caves embedded into ridges and passes
        if (hypot(centerX, centerZ) > 120f && !isFinishChunk && rng.next() > 0.68f) {
            val caveX = worldX + CHUNK_SIZE * (0.3f + rng.next() * 0.4f)
            val caveZ = worldZ + CHUNK_SIZE * (0.3f + rng.next() * 0.4f)
            val floorY = sampleTerrainHeight(caveX, caveZ)
            if (floorY > (if (biome.hasWater) blend.waterLevel + 1.5f else -10f) && floorY < 34f) {
                val radius = 8.2f + rng.next() * 3.4f
                val length = 26f + rng.next() * 14f
                data.caves.add(
                    CaveFormation(
                        "cave_${cx}_$cz", caveX, floorY - 1.2f, caveZ, radius, length,
                        rng.next() * PI.toFloat(), biome.id, 3.4f
                    )
                )
                data.collectibles.add(
                    CollectibleNode(
                        "cave_col_${cx}_$cz",
                        if (rng.next() > 0.45f) CollectibleKind.RARE_CRYSTAL
                        else CollectibleKind.GOLDEN_FEATHER,
                        caveX, floorY + radius * 0.42f, caveZ, false, 3
                    )
                )
            }
        }

        // 3. Rising thermal currents over sun-warmed valleys and ridges
        if (rng.next() > 0.52f) {
            val ux = worldX + CHUNK_SIZE * (0.25f + rng.next() * 0.5f)
            val uz = worldZ + CHUNK_SIZE * (0.25f + rng.next() * 0.5f)
            val uy = max(sampleTerrainHeight(ux, uz), blend.waterLevel)
            data.updrafts.add(
                ThermalUpdraft("upd_${cx}_$cz", ux, uy + 1f, uz, 12f, 46f)
            )
        }

        // 4. Scattered naturally-placed collectibles along the flight corridor
        val collectibleCount = 2 + (rng.next() * 3f).toInt()
        for (i in 0 until collectibleCount) {
            val cx2 = worldX + CHUNK_SIZE * (0.15f + rng.next() * 0.7f)
            val cz2 = worldZ + CHUNK_SIZE * (0.15f + rng.next() * 0.7f)
            val ground = sampleTerrainHeight(cx2, cz2)
            val cy2 = max(ground, blend.waterLevel) + 9f + rng.next() * 16f
            val roll = rng.next()
            val kind = when {
                roll > 0.94f -> CollectibleKind.ANCIENT_ARTIFACT
                roll > 0.86f -> CollectibleKind.HIDDEN_EGG
                roll > 0.74f -> CollectibleKind.RARE_CRYSTAL
                roll > 0.64f -> CollectibleKind.PROTECTIVE_FEATHER
                roll > 0.52f -> CollectibleKind.HEALING_BERRY
                roll > 0.40f -> CollectibleKind.ENERGY_ORB
                else -> CollectibleKind.GOLDEN_FEATHER
            }
            val value = when (kind) {
                CollectibleKind.GOLDEN_FEATHER -> 1
                CollectibleKind.RARE_CRYSTAL -> 1
                CollectibleKind.ANCIENT_ARTIFACT -> 1
                CollectibleKind.ENERGY_ORB -> 12
                CollectibleKind.HIDDEN_EGG -> 1
                CollectibleKind.HEALING_BERRY -> 14
                CollectibleKind.NECTAR -> 16
                CollectibleKind.PROTECTIVE_FEATHER -> 18
            }
            data.collectibles.add(
                CollectibleNode(
                    "col_${cx}_${cz}_$i", kind, cx2, cy2, cz2, false, value
                )
            )
        }

        data.isFinishChunk = isFinishChunk
        return data
    }
}

// ---------------------------------------------------------------------------
// Streaming chunk lifecycle with 3-tier LOD
// ---------------------------------------------------------------------------

enum class ChunkLod { NEAR, MID, FAR }

class ManagedChunk(
    val data: ChunkData,
    var lod: ChunkLod,
    var lastTouchedFrame: Int
)

class ChunkManager(private val worldGen: WorldGenerator) {

    val activeChunks = LinkedHashMap<String, ManagedChunk>()
    private var viewRadius = 4
    private var frameCounter = 0
    private var vegetationDensity = 1f

    fun configure(viewDistanceChunks: Int, density: Float) {
        viewRadius = clampInt(viewDistanceChunks, 2, 4)
        vegetationDensity = density
    }

    fun reset(onUnload: ((String) -> Unit)? = null) {
        if (onUnload != null) for (key in activeChunks.keys.toList()) onUnload(key)
        activeChunks.clear()
        frameCounter = 0
    }

    fun getChunk(cx: Int, cz: Int): ManagedChunk? = activeChunks["$cx,$cz"]

    fun update(
        playerX: Float,
        playerZ: Float,
        onCreate: (ManagedChunk) -> Unit,
        onLodChange: (ManagedChunk) -> Unit,
        onUnload: (String) -> Unit,
        maxNewChunksPerFrame: Int = 1
    ) {
        frameCounter++
        val centerCx = floor(playerX / CHUNK_SIZE).toInt()
        val centerCz = floor(playerZ / CHUNK_SIZE).toInt()

        val needed = HashSet<String>()
        val toCreate = ArrayList<IntArray>() // cx, cz, distSq, lodOrdinal

        for (dz in -viewRadius..viewRadius) {
            for (dx in -viewRadius..viewRadius) {
                val distSq = dx * dx + dz * dz
                if (distSq > (viewRadius + 0.5f) * (viewRadius + 0.5f)) continue

                val cx = centerCx + dx
                val cz = centerCz + dz
                val key = "$cx,$cz"
                needed.add(key)

                val chunkDist = kotlin.math.sqrt(distSq.toFloat())
                val lod = when {
                    chunkDist <= 1.55f -> ChunkLod.NEAR
                    chunkDist <= 2.65f -> ChunkLod.MID
                    else -> ChunkLod.FAR
                }

                val existing = activeChunks[key]
                if (existing != null) {
                    existing.lastTouchedFrame = frameCounter
                    if (existing.lod != lod) {
                        existing.lod = lod
                        onLodChange(existing)
                    }
                } else {
                    toCreate.add(intArrayOf(cx, cz, distSq, lod.ordinal))
                }
            }
        }

        toCreate.sortBy { it[2] }
        val limit = min(maxNewChunksPerFrame, toCreate.size)
        for (i in 0 until limit) {
            val item = toCreate[i]
            val data = worldGen.generateChunkData(item[0], item[1], vegetationDensity)
            val managed = ManagedChunk(data, ChunkLod.values()[item[3]], frameCounter)
            activeChunks[data.key] = managed
            onCreate(managed)
        }

        val dropped = ArrayList<String>()
        for (key in activeChunks.keys) if (!needed.contains(key)) dropped.add(key)
        for (key in dropped) {
            activeChunks.remove(key)
            onUnload(key)
        }
    }
}

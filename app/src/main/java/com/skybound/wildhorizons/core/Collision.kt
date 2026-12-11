package com.skybound.wildhorizons.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// ---------------------------------------------------------------------------
// 3D collision science: terrain & cliff faces, water plunges, tree trunks and
// canopies, boulders, rock spires, cave walls, cave threading and mid-air bird
// collisions — a native port of CollisionSystem.ts.
// ---------------------------------------------------------------------------

enum class HitSource {
    TERRAIN, CLIFF, WATER, TREE_TRUNK, TREE_CANOPY, BOULDER, ROCK_SPIRE,
    CAVE_WALL, PREDATOR
}

class CollisionHitEvent(
    val source: HitSource,
    val label: String,
    val damage: Float,
    val pushX: Float,
    val pushY: Float,
    val pushZ: Float,
    val x: Float,
    val y: Float,
    val z: Float,
    val color: Int,
    val predator: ActivePredator? = null
)

class CaveThreadEvent(val caveId: String, val x: Float, val y: Float, val z: Float)

class CollisionResult(
    val hits: MutableList<CollisionHitEvent> = ArrayList(),
    var clampedPos: FloatArray? = null,
    val threadedCaves: MutableList<CaveThreadEvent> = ArrayList()
)

class CollisionSystem {

    private var lastGlobalHitTime = -999f
    private val hitEntityCooldowns = HashMap<String, Float>()
    private val threadedCaves = HashSet<String>()

    fun reset() {
        lastGlobalHitTime = -999f
        hitEntityCooldowns.clear()
        threadedCaves.clear()
    }

    private fun canTakeImpact(id: String, cooldownSec: Float, elapsed: Float): Boolean {
        val prev = hitEntityCooldowns[id]
        if (prev != null && elapsed - prev < cooldownSec) return false
        hitEntityCooldowns[id] = elapsed
        return true
    }

    fun evaluate(
        elapsed: Float,
        birdX: Float, birdY: Float, birdZ: Float,
        birdVx: Float, birdVy: Float, birdVz: Float,
        birdRadius: Float,
        isLanded: Boolean,
        isEvading: Boolean,
        canLandSafely: Boolean,
        worldGen: WorldGenerator,
        chunks: Collection<ManagedChunk>,
        predators: List<ActivePredator>,
        hasWater: Boolean,
        waterLevel: Float
    ): CollisionResult {
        val result = CollisionResult()
        if (isLanded) return result

        // 1. Continuous terrain & steep cliff wall collision
        val eps = 1.6f
        val hCenter = worldGen.sampleTerrainHeight(birdX, birdZ)
        val hl = worldGen.sampleTerrainHeight(birdX - eps, birdZ)
        val hr = worldGen.sampleTerrainHeight(birdX + eps, birdZ)
        val hd = worldGen.sampleTerrainHeight(birdX, birdZ - eps)
        val hu = worldGen.sampleTerrainHeight(birdX, birdZ + eps)

        var nx = hl - hr
        var ny = 2f * eps
        var nz = hd - hu
        val invN = 1f / sqrt(nx * nx + ny * ny + nz * nz)
        nx *= invN; ny *= invN; nz *= invN

        val minClearY = hCenter + birdRadius * 0.9f
        val speed = sqrt(birdVx * birdVx + birdVy * birdVy + birdVz * birdVz)

        val probeX = birdX + birdVx * 0.09f
        val probeZ = birdZ + birdVz * 0.09f
        val hProbe = worldGen.sampleTerrainHeight(probeX, probeZ)
        val intoSurfaceSpeed = -(birdVx * nx + birdVy * ny + birdVz * nz)
        val isSteepCliff = ny < 0.72f

        if (birdY < minClearY || (birdY < hProbe + birdRadius * 0.5f && intoSurfaceSpeed > 10f)) {
            if (!(canLandSafely && !isSteepCliff && birdVy > -8f)) {
                val impactDmg = min(38f, max(12f, 9f + intoSurfaceSpeed * 0.55f))
                val pushMag = max(14f, intoSurfaceSpeed * 0.75f)
                if (elapsed - lastGlobalHitTime > 0.45f) {
                    lastGlobalHitTime = elapsed
                    result.hits.add(
                        CollisionHitEvent(
                            if (isSteepCliff) HitSource.CLIFF else HitSource.TERRAIN,
                            if (isSteepCliff) "Cliff Face Impact" else "Ground Collision",
                            impactDmg, nx * pushMag, max(9f, ny * pushMag), nz * pushMag,
                            birdX, birdY, birdZ, 0xd6c7b2
                        )
                    )
                }
                result.clampedPos = floatArrayOf(
                    birdX + nx * 0.65f,
                    max(birdY, minClearY + 0.35f),
                    birdZ + nz * 0.65f
                )
            }
        }

        // 2. Water surface slam (skimming 1.2..4.8m above water is safe)
        if (hasWater && birdY < waterLevel + 0.35f && hCenter < waterLevel) {
            if (elapsed - lastGlobalHitTime > 0.45f) {
                lastGlobalHitTime = elapsed
                result.hits.add(
                    CollisionHitEvent(
                        HitSource.WATER, "River Water Impact",
                        min(24f, max(10f, 8f + abs(birdVy) * 0.65f)),
                        -birdVx * 0.2f, max(12f, abs(birdVy) * 0.8f), -birdVz * 0.2f,
                        birdX, waterLevel + 0.3f, birdZ, 0x7dd3fc
                    )
                )
            }
            val prevX = result.clampedPos?.get(0) ?: birdX
            val prevY = result.clampedPos?.get(1) ?: birdY
            val prevZ = result.clampedPos?.get(2) ?: birdZ
            result.clampedPos = floatArrayOf(prevX, max(prevY, waterLevel + 1.1f), prevZ)
        }

        // 3. Props and natural caves in nearby active chunks
        for (chunk in chunks) {
            val cx = chunk.data.worldX + CHUNK_SIZE * 0.5f
            val cz = chunk.data.worldZ + CHUNK_SIZE * 0.5f
            if (abs(cx - birdX) > CHUNK_SIZE * 0.72f ||
                abs(cz - birdZ) > CHUNK_SIZE * 0.72f
            ) continue

            for (cave in chunk.data.caves) {
                val dx = birdX - cave.x
                val dy = birdY - (cave.y + cave.radius * 0.42f)
                val dz = birdZ - cave.z
                if (abs(dx) > cave.length && abs(dz) > cave.length) continue

                val cosR = cos(-cave.rotationY)
                val sinR = sin(-cave.rotationY)
                val lx = dx * cosR - dz * sinR
                val lz = dx * sinR + dz * cosR

                if (abs(lz) <= cave.length * 0.52f) {
                    val radial = hypot(lx, dy)
                    if (radial < cave.radius - birdRadius * 0.8f) {
                        if (threadedCaves.add(cave.id)) {
                            result.threadedCaves.add(
                                CaveThreadEvent(cave.id, cave.x, birdY, cave.z)
                            )
                        }
                    } else if (radial >= cave.radius - birdRadius * 0.8f &&
                        radial <= cave.radius + cave.wallThickness
                    ) {
                        if (canTakeImpact(cave.id, 0.55f, elapsed)) {
                            val invR = 1f / max(0.01f, radial)
                            val isInside = radial < cave.radius + cave.wallThickness * 0.5f
                            val pushSign = if (isInside) -1f else 1f
                            val lPushX = lx * invR * pushSign * 16f
                            val pushY = dy * invR * pushSign * 12f
                            val wPushX = lPushX * cos(cave.rotationY)
                            val wPushZ = lPushX * sin(cave.rotationY)
                            result.hits.add(
                                CollisionHitEvent(
                                    HitSource.CAVE_WALL, "Cave Rock Wall Collision",
                                    min(28f, 14f + speed * 0.25f),
                                    wPushX, max(4f, pushY), wPushZ,
                                    birdX, birdY, birdZ, 0x94a3b8
                                )
                            )
                        }
                    }
                }
            }

            val vegetation = chunk.data.vegetation
            for (i in vegetation.indices) {
                val v = vegetation[i]
                val dx = birdX - v.x
                val dz = birdZ - v.z
                val maxRange = v.crownRadius + birdRadius + 2f
                if (abs(dx) > maxRange || abs(dz) > maxRange) continue

                val propKey = "${chunk.data.key}_v_$i"
                val horizDist = hypot(dx, dz)

                if (v.trunkHeight > 0f && birdY >= v.y && birdY <= v.y + v.trunkHeight) {
                    if (horizDist < v.trunkRadius + birdRadius * 0.72f) {
                        if (canTakeImpact(propKey, 0.55f, elapsed)) {
                            val invH = 1f / max(0.01f, horizDist)
                            val isRock = v.variant == PropVariant.ROCK_SPIRE ||
                                v.variant == PropVariant.CRYSTAL
                            result.hits.add(
                                CollisionHitEvent(
                                    if (isRock) HitSource.ROCK_SPIRE else HitSource.TREE_TRUNK,
                                    if (isRock) "Rock Spire Impact" else "Tree Trunk Impact",
                                    if (isRock) 22f else 20f,
                                    dx * invH * 20f, 6f, dz * invH * 20f,
                                    birdX, birdY, birdZ,
                                    if (isRock) 0x94a3b8 else 0x78350f
                                )
                            )
                        }
                        continue
                    }
                }

                val cy = v.y + v.crownYOffset
                val dy = birdY - cy
                val dist3D = sqrt(dx * dx + dy * dy + dz * dz)
                if (dist3D < v.crownRadius + birdRadius * 0.55f) {
                    if (canTakeImpact(propKey, 0.55f, elapsed)) {
                        val invD = 1f / max(0.01f, dist3D)
                        val isBoulder = v.variant == PropVariant.BOULDER
                        result.hits.add(
                            CollisionHitEvent(
                                if (isBoulder) HitSource.BOULDER else HitSource.TREE_CANOPY,
                                if (isBoulder) "Boulder Collision" else "Tree Canopy Crash",
                                if (isBoulder) 20f else 12f,
                                dx * invD * (if (isBoulder) 18f else 13f),
                                max(5f, dy * invD * 10f),
                                dz * invD * (if (isBoulder) 18f else 13f),
                                birdX, birdY, birdZ,
                                if (isBoulder) 0x94a3b8 else 0x22c55e
                            )
                        )
                    }
                }
            }
        }

        // 4. Mid-air collisions with rival birds (not while mid-evade)
        if (!isEvading) {
            for (p in predators) {
                if (p.state == AIState.RETREAT) continue
                val dx = birdX - p.x
                val dy = birdY - p.y
                val dz = birdZ - p.z
                val dist = sqrt(dx * dx + dy * dy + dz * dz)
                val combinedR = p.spec.scale * 1.25f + birdRadius
                if (dist <= combinedR && canTakeImpact("bird_${p.uid}", 0.75f, elapsed)) {
                    val inv = 1f / max(0.01f, dist)
                    result.hits.add(
                        CollisionHitEvent(
                            HitSource.PREDATOR, "${p.spec.name} Mid-Air Collision",
                            p.spec.damage * 0.85f,
                            dx * inv * 16f, max(4f, dy * inv * 12f), dz * inv * 16f,
                            birdX, birdY, birdZ, 0xef4444, p
                        )
                    )
                }
            }
        }

        return result
    }
}

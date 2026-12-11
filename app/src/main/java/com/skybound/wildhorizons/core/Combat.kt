package com.skybound.wildhorizons.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.cos

// ---------------------------------------------------------------------------
// Predator state machines, player abilities and dynamic encounter direction.
// ---------------------------------------------------------------------------

class ActivePredator(
    val uid: String,
    val spec: PredatorSpec,
    var state: AIState,
    var pattern: Pattern,
    var x: Float,
    var y: Float,
    var z: Float,
    var vx: Float,
    var vy: Float,
    var vz: Float,
    var yaw: Float,
    var pitch: Float,
    var roll: Float,
    var wingPhase: Float,
    var hp: Float,
    val maxHp: Float,
    var stateTimer: Float,
    var telegraphDuration: Float,
    var stunTimer: Float,
    var confusedTimer: Float,
    var targetOffsetX: Float,
    var targetOffsetY: Float,
    var attackPhaseCount: Int,
    var bossPhase: Int,
    var feintTriggered: Boolean,
    var hitPlayerThisAttack: Boolean
)

class PredatorUpdateResult {
    var playerHit: Pair<ActivePredator, Float>? = null
    val evadedPredators = ArrayList<ActivePredator>()
    var telegraphStarted: ActivePredator? = null
    var bossDefeated: ActivePredator? = null
}

class PredatorAIManager {

    val predators = ArrayList<ActivePredator>()
    private var nextUid = 1
    private var spawnCooldown = 5.5f
    private var decoyPos: FloatArray? = null
    private var difficulty: Difficulty = Difficulty.BALANCED

    fun reset(diff: Difficulty) {
        predators.clear()
        nextUid = 1
        spawnCooldown = 5.5f
        decoyPos = null
        difficulty = diff
    }

    fun setDecoyPosition(pos: FloatArray?) {
        decoyPos = pos
    }

    private fun sideOf(p: ActivePredator, x: Float, z: Float, heading: Float): Float {
        val rightX = cos(heading)
        val rightZ = -sin(heading)
        return (p.x - x) * rightX + (p.z - z) * rightZ
    }

    fun spawnPredator(
        speciesId: PredatorId,
        playerX: Float,
        playerY: Float,
        playerZ: Float,
        playerHeading: Float = 0f,
        lateralOffset: Float? = null
    ): ActivePredator {
        val spec = Catalog.predator(speciesId)
        val side = when {
            lateralOffset != null -> if (lateralOffset < 0f) -1f else 1f
            Math.random() > 0.5 -> 1f
            else -> -1f
        }
        val xOffset = lateralOffset ?: (side * (22f + Math.random().toFloat() * 14f))
        val isRear = spec.patterns.contains(Pattern.REAR_PURSUIT) ||
            spec.patterns.contains(Pattern.AMBUSH)

        val fwdX = -sin(playerHeading)
        val fwdZ = -cos(playerHeading)
        val rightX = cos(playerHeading)
        val rightZ = -sin(playerHeading)

        val forwardDist = if (isRear) -44f else 110f + Math.random().toFloat() * 28f
        val spawnX = playerX + fwdX * forwardDist + rightX * xOffset
        val spawnZ = playerZ + fwdZ * forwardDist + rightZ * xOffset
        val spawnY = playerY + (if (spec.isBoss) 14f else 8f + Math.random().toFloat() * 10f)

        val pattern = spec.patterns[(Math.random() * spec.patterns.size).toInt().coerceIn(0, spec.patterns.size - 1)]

        val p = ActivePredator(
            uid = "p_${nextUid++}",
            spec = spec,
            state = AIState.PATROL,
            pattern = pattern,
            x = spawnX,
            y = clamp(spawnY, 12f, 74f),
            z = spawnZ,
            vx = fwdX * spec.baseSpeed * 0.5f,
            vy = 0f,
            vz = fwdZ * spec.baseSpeed * 0.5f,
            yaw = playerHeading + Math.PI.toFloat(),
            pitch = 0f,
            roll = 0f,
            wingPhase = (Math.random() * Math.PI * 2).toFloat(),
            hp = spec.maxHp,
            maxHp = spec.maxHp,
            stateTimer = 0.9f,
            telegraphDuration = spec.telegraphSec,
            stunTimer = 0f,
            confusedTimer = 0f,
            targetOffsetX = side * 4f,
            targetOffsetY = 3f,
            attackPhaseCount = 0,
            bossPhase = 1,
            feintTriggered = false,
            hitPlayerThisAttack = false
        )
        predators.add(p)
        return p
    }

    fun spawnSwarmGroup(biomeId: BiomeId, x: Float, y: Float, z: Float, heading: Float = 0f) {
        val species = if (biomeId == BiomeId.VOLCANIC_LANDS) PredatorId.GIANT_BAT else PredatorId.RAVEN
        spawnPredator(species, x, y, z, heading, -20f)
        spawnPredator(species, x, y, z, heading, 20f)
    }

    fun confuseAll(durationSec: Float) {
        for (p in predators) {
            p.confusedTimer = max(p.confusedTimer, durationSec)
            if (p.state == AIState.TELEGRAPH || p.state == AIState.ATTACK) {
                p.state = AIState.REPOSITION
                p.stateTimer = 1.8f
            }
        }
    }

    fun damagePredator(p: ActivePredator, damage: Float, stunSec: Float = 0f,
                       knockX: Float = 0f, knockY: Float = 0f): Boolean {
        p.hp = max(0f, p.hp - damage)
        if (stunSec > 0f) {
            p.stunTimer = max(p.stunTimer, stunSec)
            if (p.state == AIState.TELEGRAPH || p.state == AIState.ATTACK) {
                p.state = AIState.REPOSITION
                p.stateTimer = 1.6f
            }
        }
        p.x += knockX
        p.y += knockY

        if (p.spec.isBoss) {
            val ratio = p.hp / p.maxHp
            p.bossPhase = when {
                ratio < 0.35f -> 3
                ratio < 0.7f -> 2
                else -> 1
            }
        }

        if (p.hp <= 0f) {
            p.state = AIState.RETREAT
            p.stateTimer = 2f
            return true
        }
        return false
    }

    fun update(
        dt: Float,
        playerX: Float,
        playerY: Float,
        playerZ: Float,
        playerHeading: Float,
        playerForwardSpeed: Float,
        biomePredators: List<PredatorId>,
        birdId: BirdId,
        allowSpawning: Boolean,
        distanceMeters: Float
    ): PredatorUpdateResult {
        val result = PredatorUpdateResult()

        val fwdX = -sin(playerHeading)
        val fwdZ = -cos(playerHeading)
        val rightX = cos(playerHeading)
        val rightZ = -sin(playerHeading)

        val hasActiveBoss = predators.any { it.spec.isBoss && it.state != AIState.RETREAT }
        val maxConcurrent = when (difficulty) {
            Difficulty.CASUAL -> 2
            Difficulty.FIERCE -> 4
            Difficulty.BALANCED -> 3
        }

        if (allowSpawning && !hasActiveBoss && predators.size < maxConcurrent) {
            spawnCooldown -= dt
            if (spawnCooldown <= 0f && biomePredators.isNotEmpty()) {
                val pick = biomePredators[(Math.random() * biomePredators.size).toInt()
                    .coerceIn(0, biomePredators.size - 1)]
                if (pick == PredatorId.RAVEN && Math.random() > 0.45 &&
                    predators.size <= maxConcurrent - 2
                ) {
                    spawnPredator(PredatorId.RAVEN, playerX, playerY, playerZ, playerHeading, -18f)
                    spawnPredator(PredatorId.RAVEN, playerX, playerY, playerZ, playerHeading, 18f)
                } else {
                    spawnPredator(pick, playerX, playerY, playerZ, playerHeading)
                }
                val diffInterval = when (difficulty) {
                    Difficulty.CASUAL -> 12f
                    Difficulty.FIERCE -> 6.8f
                    Difficulty.BALANCED -> 9f
                }
                val distFactor = max(0.65f, 1f - distanceMeters / 9000f)
                spawnCooldown = diffInterval * distFactor
            }
        }

        val targetX = decoyPos?.get(0) ?: playerX
        val targetY = decoyPos?.get(1) ?: playerY
        val targetZ = decoyPos?.get(2) ?: playerZ

        val toRemove = HashSet<String>()

        for (p in predators) {
            p.wingPhase += (if (p.state == AIState.ATTACK) 17f else 10f) * dt

            if (p.stunTimer > 0f) {
                p.stunTimer = max(0f, p.stunTimer - dt)
                p.x += fwdX * playerForwardSpeed * 0.65f * dt
                p.z += fwdZ * playerForwardSpeed * 0.65f * dt
                p.roll = sin(p.wingPhase * 2f) * 0.6f
                continue
            }

            if (p.confusedTimer > 0f) {
                p.confusedTimer = max(0f, p.confusedTimer - dt)
                p.x += rightX * sin(p.wingPhase) * 14f * dt + fwdX * playerForwardSpeed * 0.75f * dt
                p.z += rightZ * sin(p.wingPhase) * 14f * dt + fwdZ * playerForwardSpeed * 0.75f * dt
                continue
            }

            val detectScale = if (birdId == BirdId.OWL) 0.78f else 1f
            val telegraphBonus = if (birdId == BirdId.OWL) 1.18f else 1f

            p.stateTimer -= dt

            when (p.state) {
                AIState.PATROL -> {
                    p.x += fwdX * p.spec.baseSpeed * 0.48f * dt +
                        rightX * sin(p.wingPhase * 0.25f) * 6f * dt
                    p.z += fwdZ * p.spec.baseSpeed * 0.48f * dt +
                        rightZ * sin(p.wingPhase * 0.25f) * 6f * dt
                    val dist = hypot(p.x - targetX, p.z - targetZ)
                    if (dist < 115f * detectScale || p.stateTimer <= 0f) {
                        p.state = AIState.DETECT
                        p.stateTimer = 0.55f
                    }
                }

                AIState.DETECT -> {
                    val desiredX = targetX + fwdX * 34f + rightX * p.targetOffsetX * 3.2f
                    val desiredZ = targetZ + fwdZ * 34f + rightZ * p.targetOffsetX * 3.2f
                    p.x = lerpVal(p.x, desiredX, 2.4f * dt)
                    p.z = lerpVal(p.z, desiredZ, 2.4f * dt)
                    p.y = lerpVal(p.y, targetY + 9f, 2.5f * dt)
                    if (p.stateTimer <= 0f) {
                        p.state = AIState.APPROACH
                        p.stateTimer = if (p.spec.isBoss) 1.5f else 1.3f
                        p.hitPlayerThisAttack = false
                        p.feintTriggered = false
                    }
                }

                AIState.APPROACH -> {
                    var fwdOffset = 26f
                    var latOffset = 0f
                    var vertOffset = 8f

                    when (p.pattern) {
                        Pattern.SIDE_INTERCEPT -> {
                            val sideSign =
                                if (sideOf(p, targetX, targetZ, playerHeading) >= 0f) 1f else -1f
                            fwdOffset = 16f
                            latOffset = sideSign * 20f
                            vertOffset = 2f
                        }
                        Pattern.REAR_PURSUIT, Pattern.AMBUSH -> {
                            fwdOffset = -18f
                            latOffset = p.targetOffsetX * 2f
                            vertOffset = 5f
                        }
                        Pattern.GROUP_SWARM -> {
                            fwdOffset = 22f
                            latOffset = p.targetOffsetX * 3.2f
                            vertOffset = 3f
                        }
                        else -> Unit
                    }

                    val desiredX = targetX + fwdX * fwdOffset + rightX * latOffset
                    val desiredZ = targetZ + fwdZ * fwdOffset + rightZ * latOffset

                    p.x = lerpVal(p.x, desiredX, 4.2f * dt)
                    p.y = lerpVal(p.y, targetY + vertOffset, 4.2f * dt)
                    p.z = lerpVal(p.z, desiredZ, 4.2f * dt)
                    p.yaw = atan2(targetX - p.x, targetZ - p.z)

                    if (p.stateTimer <= 0f) {
                        p.state = AIState.TELEGRAPH
                        val bossSpeedup = if (p.spec.isBoss) 1f - (p.bossPhase - 1) * 0.14f else 1f
                        p.telegraphDuration = p.spec.telegraphSec * telegraphBonus * bossSpeedup
                        p.stateTimer = p.telegraphDuration
                        result.telegraphStarted = p
                    }
                }

                AIState.TELEGRAPH -> {
                    p.x += fwdX * playerForwardSpeed * 0.94f * dt
                    p.z += fwdZ * playerForwardSpeed * 0.94f * dt
                    p.roll = sin(p.stateTimer * 18f) * 0.25f
                    p.yaw = atan2(targetX - p.x, targetZ - p.z)

                    if (p.stateTimer <= 0f) {
                        p.state = AIState.ATTACK
                        p.stateTimer = 1.05f
                        p.attackPhaseCount++

                        val dx = targetX - p.x
                        val dy = targetY - p.y
                        val dz = targetZ - p.z
                        val len = max(1f, kotlin.math.sqrt(dx * dx + dy * dy + dz * dz))
                        val strikeSpeed = p.spec.baseSpeed * (if (p.spec.isBoss) 1.18f else 1.08f)
                        p.vx = fwdX * playerForwardSpeed * 0.65f + (dx / len) * strikeSpeed
                        p.vy = (dy / len) * strikeSpeed
                        p.vz = fwdZ * playerForwardSpeed * 0.65f + (dz / len) * strikeSpeed
                    }
                }

                AIState.ATTACK -> {
                    if (p.pattern == Pattern.FAKE_FEINT && !p.feintTriggered && p.stateTimer < 0.65f) {
                        p.feintTriggered = true
                        p.vx = -p.vx * 0.85f + rightX * 16f
                        p.vz = -p.vz * 0.85f + rightZ * 16f
                        p.vy += 6f
                    }

                    p.x += p.vx * dt
                    p.y += p.vy * dt
                    p.z += p.vz * dt
                    p.yaw = atan2(p.vx, p.vz)
                    p.pitch = clamp(-p.vy / 45f, -0.7f, 0.7f)
                    p.roll = clamp(-((p.vx * rightX + p.vz * rightZ) / 35f), -0.9f, 0.9f)

                    if (decoyPos == null && !p.hitPlayerThisAttack) {
                        val hitRadius = if (p.spec.isBoss) 4.3f else 3f
                        val dist = kotlin.math.sqrt(
                            (p.x - playerX) * (p.x - playerX) +
                                (p.y - playerY) * (p.y - playerY) +
                                (p.z - playerZ) * (p.z - playerZ)
                        )
                        if (dist <= hitRadius) {
                            p.hitPlayerThisAttack = true
                            result.playerHit = p to p.spec.damage
                        }
                    }

                    val relFwd = (p.x - playerX) * fwdX + (p.z - playerZ) * fwdZ
                    if (p.stateTimer <= 0f || relFwd < -22f) {
                        if (!p.hitPlayerThisAttack) result.evadedPredators.add(p)
                        if (p.spec.isBoss && p.hp > 0f) {
                            p.state = AIState.REPOSITION
                            p.stateTimer = if (p.bossPhase == 3) 1.1f else 1.7f
                            val patterns = p.spec.patterns
                            p.pattern = patterns[p.attackPhaseCount % patterns.size]
                        } else if (p.attackPhaseCount >= 2) {
                            p.state = AIState.RETREAT
                            p.stateTimer = 2f
                        } else {
                            p.state = AIState.REPOSITION
                            p.stateTimer = 1.6f
                        }
                    }
                }

                AIState.REPOSITION -> {
                    val desiredX = targetX + fwdX * 38f +
                        rightX * (if (p.targetOffsetX >= 0f) 22f else -22f)
                    val desiredZ = targetZ + fwdZ * 38f +
                        rightZ * (if (p.targetOffsetX >= 0f) 22f else -22f)
                    p.x = lerpVal(p.x, desiredX, 2.8f * dt)
                    p.y = lerpVal(p.y, targetY + 13f, 2.8f * dt)
                    p.z = lerpVal(p.z, desiredZ, 2.8f * dt)
                    p.roll = lerpVal(p.roll, 0f, 5f * dt)
                    if (p.stateTimer <= 0f) {
                        p.state = AIState.APPROACH
                        p.stateTimer = 1.25f
                        p.hitPlayerThisAttack = false
                    }
                }

                AIState.RETREAT -> {
                    p.y += 18f * dt
                    p.x -= fwdX * 22f * dt
                    p.z -= fwdZ * 22f * dt
                    val distOut = hypot(p.x - playerX, p.z - playerZ)
                    if (p.stateTimer <= 0f || distOut > 120f) {
                        toRemove.add(p.uid)
                        if (p.spec.isBoss && p.hp <= 0f) result.bossDefeated = p
                    }
                }
            }

            if (p.state != AIState.RETREAT && hypot(p.x - playerX, p.z - playerZ) > 165f) {
                toRemove.add(p.uid)
            }
        }

        if (toRemove.isNotEmpty()) {
            predators.removeAll { toRemove.contains(it.uid) }
        }

        return result
    }

    private fun lerpVal(a: Float, b: Float, t: Float) = a + (b - a) * clamp(t, 0f, 1f)
}

// ---------------------------------------------------------------------------
// Combat: abilities, projectiles, companion assist
// ---------------------------------------------------------------------------

class ActiveProjectile(
    val id: String,
    val kind: String,
    var x: Float,
    var y: Float,
    var z: Float,
    var vx: Float,
    var vy: Float,
    var vz: Float,
    val damage: Float,
    var life: Float,
    val color: Int
)

class CombatEffectEvent(
    val type: String,
    val abilityId: AbilityId,
    val x: Float,
    val y: Float,
    val z: Float,
    val color: Int,
    val predator: ActivePredator? = null
)

class CombatManager {

    var defensiveId: AbilityId = AbilityId.FEATHER_SHIELD
    var offensiveId: AbilityId = AbilityId.SONIC_PULSE
    var defensiveCooldown = 0f
    var offensiveCooldown = 0f
    var defensiveActiveTimer = 0f
    var companionActiveTimer = 0f
    var decoyPos: FloatArray? = null
    val projectiles = ArrayList<ActiveProjectile>()
    var repelledCount = 0

    private var abilityLevels: Map<AbilityId, Int> = emptyMap()
    private var nextProjId = 1
    private var companionStrikeCooldown = 0f

    fun configure(def: AbilityId, off: AbilityId, levels: Map<AbilityId, Int>) {
        defensiveId = def
        offensiveId = off
        abilityLevels = levels
    }

    fun reset() {
        defensiveCooldown = 0f
        offensiveCooldown = 0f
        defensiveActiveTimer = 0f
        companionActiveTimer = 0f
        decoyPos = null
        projectiles.clear()
        repelledCount = 0
        companionStrikeCooldown = 0f
    }

    fun spec(id: AbilityId): AbilitySpec = Catalog.ability(id)

    private fun levelMultiplier(id: AbilityId): Float =
        1f + ((abilityLevels[id] ?: 1) - 1) * 0.22f

    fun activateDefensive(
        playerX: Float,
        playerY: Float,
        playerZ: Float,
        healthSys: HealthAndStaminaSystem,
        predatorAI: PredatorAIManager
    ): CombatEffectEvent? {
        if (defensiveCooldown > 0f) return null
        val spec = spec(defensiveId)
        if (!healthSys.spendStamina(spec.staminaCost)) return null

        val lvlMult = levelMultiplier(spec.id)
        defensiveCooldown = spec.cooldownSec
        defensiveActiveTimer = spec.durationSec * (1f + (lvlMult - 1f) * 0.35f)

        when (spec.id) {
            AbilityId.FEATHER_SHIELD -> healthSys.addShield(spec.basePower * lvlMult)
            AbilityId.SMOKE_BURST -> predatorAI.confuseAll(defensiveActiveTimer)
            AbilityId.PHANTOM_DECOY -> {
                val pos = floatArrayOf(playerX + 14f, playerY + 3f, playerZ - 6f)
                decoyPos = pos
                predatorAI.setDecoyPosition(pos)
            }
            AbilityId.GUARDIAN_AURA -> healthSys.heal(12f * lvlMult)
            else -> Unit
        }

        return CombatEffectEvent(
            "defensive_activated", spec.id, playerX, playerY, playerZ, spec.color
        )
    }

    fun activateOffensive(
        playerX: Float,
        playerY: Float,
        playerZ: Float,
        playerHeading: Float,
        birdId: BirdId,
        healthSys: HealthAndStaminaSystem,
        predatorAI: PredatorAIManager
    ): List<CombatEffectEvent> {
        val events = ArrayList<CombatEffectEvent>()
        if (offensiveCooldown > 0f) return events
        val spec = spec(offensiveId)
        if (!healthSys.spendStamina(spec.staminaCost)) return events

        val lvlMult = levelMultiplier(spec.id)
        val eagleBonus = if (birdId == BirdId.EAGLE) 1.25f else 1f
        val power = spec.basePower * lvlMult * eagleBonus
        val fwdX = -sin(playerHeading)
        val fwdZ = -cos(playerHeading)
        val rightX = cos(playerHeading)
        val rightZ = -sin(playerHeading)

        offensiveCooldown = spec.cooldownSec
        events.add(
            CombatEffectEvent("offensive_activated", spec.id, playerX, playerY, playerZ, spec.color)
        )

        when (spec.id) {
            AbilityId.SONIC_PULSE, AbilityId.ELECTRIC_BURST, AbilityId.PHOENIX_BURST -> {
                val radius = when (spec.id) {
                    AbilityId.PHOENIX_BURST -> 68f
                    AbilityId.ELECTRIC_BURST -> 58f
                    else -> 52f
                }
                var hitAny = false
                for (p in predatorAI.predators) {
                    if (p.state == AIState.RETREAT) continue
                    val dist = kotlin.math.sqrt(
                        (p.x - playerX) * (p.x - playerX) +
                            (p.y - playerY) * (p.y - playerY) +
                            (p.z - playerZ) * (p.z - playerZ)
                    )
                    if (dist <= radius) {
                        hitAny = true
                        val stun = if (spec.id == AbilityId.SONIC_PULSE) 2.2f else 1.4f
                        val defeated = predatorAI.damagePredator(p, power, stun)
                        events.add(
                            CombatEffectEvent(
                                if (defeated) "predator_repelled" else "predator_damaged",
                                spec.id, p.x, p.y, p.z, spec.color, p
                            )
                        )
                        if (defeated) repelledCount++
                    }
                }
                if (spec.id == AbilityId.PHOENIX_BURST && hitAny) healthSys.addStamina(24f)
            }

            AbilityId.WIND_BLAST -> {
                for (p in predatorAI.predators) {
                    if (p.state == AIState.RETREAT) continue
                    val dist = kotlin.math.sqrt(
                        (p.x - playerX) * (p.x - playerX) +
                            (p.y - playerY) * (p.y - playerY) +
                            (p.z - playerZ) * (p.z - playerZ)
                    )
                    if (dist <= 64f) {
                        val knockX = if (p.x >= playerX) 14f else -14f
                        val defeated = predatorAI.damagePredator(p, power, 1.5f, knockX, 8f)
                        events.add(
                            CombatEffectEvent(
                                if (defeated) "predator_repelled" else "predator_damaged",
                                spec.id, p.x, p.y, p.z, spec.color, p
                            )
                        )
                        if (defeated) repelledCount++
                    }
                }
                projectiles.add(
                    ActiveProjectile(
                        "proj_${nextProjId++}", "wind_wave",
                        playerX + fwdX * 4f, playerY, playerZ + fwdZ * 4f,
                        fwdX * 95f, 0f, fwdZ * 95f,
                        power * 0.7f, 1.4f, spec.color
                    )
                )
            }

            AbilityId.FEATHER_DART -> {
                for (i in -1..1) {
                    projectiles.add(
                        ActiveProjectile(
                            "proj_${nextProjId++}", "feather_dart",
                            playerX + fwdX * 3f + rightX * i * 1.4f, playerY,
                            playerZ + fwdZ * 3f + rightZ * i * 1.4f,
                            fwdX * 108f + rightX * i * 9f, 0f,
                            fwdZ * 108f + rightZ * i * 9f,
                            power * 0.55f, 1.8f, spec.color
                        )
                    )
                }
            }

            AbilityId.COMPANION_ASSIST -> {
                companionActiveTimer = spec.durationSec * (1f + (lvlMult - 1f) * 0.25f)
                companionStrikeCooldown = 0.4f
            }

            else -> Unit
        }

        return events
    }

    class UpdateResult(
        val turboMultiplier: Float,
        val guardianHealPerSec: Float,
        val events: List<CombatEffectEvent>
    )

    fun update(
        dt: Float,
        playerX: Float,
        playerY: Float,
        playerZ: Float,
        playerHeading: Float,
        predatorAI: PredatorAIManager
    ): UpdateResult {
        val events = ArrayList<CombatEffectEvent>()

        if (defensiveCooldown > 0f) defensiveCooldown = max(0f, defensiveCooldown - dt)
        if (offensiveCooldown > 0f) offensiveCooldown = max(0f, offensiveCooldown - dt)

        var turboMultiplier = 1f
        var guardianHealPerSec = 0f

        if (defensiveActiveTimer > 0f) {
            defensiveActiveTimer = max(0f, defensiveActiveTimer - dt)
            when (defensiveId) {
                AbilityId.TURBO_WINGS -> turboMultiplier = 1.42f
                AbilityId.GUARDIAN_AURA ->
                    guardianHealPerSec = 7.5f * levelMultiplier(AbilityId.GUARDIAN_AURA)
                AbilityId.PHANTOM_DECOY -> {
                    val decoy = decoyPos
                    if (decoy != null) {
                        val fwdX = -sin(playerHeading)
                        val fwdZ = -cos(playerHeading)
                        val rightX = cos(playerHeading)
                        val rightZ = -sin(playerHeading)
                        decoy[0] = playerX + fwdX * 8f + rightX * 12f
                        decoy[2] = playerZ + fwdZ * 8f + rightZ * 12f
                        predatorAI.setDecoyPosition(decoy)
                    }
                }
                else -> Unit
            }
            if (defensiveActiveTimer <= 0f) {
                decoyPos = null
                predatorAI.setDecoyPosition(null)
            }
        }

        // Companion bird assist periodic strikes
        if (companionActiveTimer > 0f) {
            companionActiveTimer = max(0f, companionActiveTimer - dt)
            companionStrikeCooldown -= dt
            if (companionStrikeCooldown <= 0f) {
                val target = predatorAI.predators.firstOrNull { it.state != AIState.RETREAT }
                if (target != null) {
                    val power = 32f * levelMultiplier(AbilityId.COMPANION_ASSIST)
                    val defeated = predatorAI.damagePredator(target, power, 0.8f)
                    events.add(
                        CombatEffectEvent(
                            if (defeated) "predator_repelled" else "predator_damaged",
                            AbilityId.COMPANION_ASSIST, target.x, target.y, target.z,
                            0x4ade80, target
                        )
                    )
                    if (defeated) repelledCount++
                    companionStrikeCooldown = 1.45f
                } else {
                    companionStrikeCooldown = 0.5f
                }
            }
        }

        // Projectiles with soft homing toward the nearest predator ahead
        val remaining = ArrayList<ActiveProjectile>()
        for (proj in projectiles) {
            proj.life -= dt
            if (proj.life <= 0f) continue

            if (proj.kind == "feather_dart") {
                var best: ActivePredator? = null
                var bestDist = 85f
                for (p in predatorAI.predators) {
                    if (p.state == AIState.RETREAT) continue
                    val d = kotlin.math.sqrt(
                        (p.x - proj.x) * (p.x - proj.x) +
                            (p.y - proj.y) * (p.y - proj.y) +
                            (p.z - proj.z) * (p.z - proj.z)
                    )
                    if (d < bestDist) {
                        bestDist = d
                        best = p
                    }
                }
                if (best != null) {
                    proj.vx += (best.x - proj.x) * 8f * dt
                    proj.vy += (best.y - proj.y) * 8f * dt
                    proj.vz += (best.z - proj.z) * 5f * dt
                }
            }

            proj.x += proj.vx * dt
            proj.y += proj.vy * dt
            proj.z += proj.vz * dt

            var hit = false
            for (p in predatorAI.predators) {
                if (p.state == AIState.RETREAT) continue
                val d = kotlin.math.sqrt(
                    (p.x - proj.x) * (p.x - proj.x) +
                        (p.y - proj.y) * (p.y - proj.y) +
                        (p.z - proj.z) * (p.z - proj.z)
                )
                if (d < (if (p.spec.isBoss) 6.5f else 4.6f)) {
                    val defeated = predatorAI.damagePredator(p, proj.damage, 0.7f)
                    events.add(
                        CombatEffectEvent(
                            if (defeated) "predator_repelled" else "predator_damaged",
                            AbilityId.FEATHER_DART, p.x, p.y, p.z, proj.color, p
                        )
                    )
                    if (defeated) repelledCount++
                    hit = true
                    break
                }
            }

            if (!hit) remaining.add(proj)
        }
        projectiles.clear()
        projectiles.addAll(remaining)

        return UpdateResult(turboMultiplier, guardianHealPerSec, events)
    }
}

// ---------------------------------------------------------------------------
// Dynamic encounters, bosses and elite showdowns
// ---------------------------------------------------------------------------

class ActiveEncounter(
    val kind: EncounterKind,
    val title: String,
    val subtitle: String,
    var progress: Int,
    val target: Int,
    var timeRemaining: Float,
    val rewardFeathers: Int,
    val rewardScore: Int
)

class EncounterDirector {

    var activeEncounter: ActiveEncounter? = null
    var bossesDefeated = 0

    private var nextEncounterDist = 360f
    private var nextBossDist = 1150f
    private var encounterIndex = 0

    fun reset() {
        activeEncounter = null
        bossesDefeated = 0
        nextEncounterDist = 360f
        nextBossDist = 1150f
        encounterIndex = 0
    }

    class UpdateResult(
        val completedEncounter: ActiveEncounter?,
        val startedBanner: String?,
        val isBossEvent: Boolean
    )

    fun update(
        dt: Float,
        mode: GameMode,
        distanceMeters: Float,
        biomeId: BiomeId,
        playerX: Float,
        playerY: Float,
        playerZ: Float,
        playerHeading: Float,
        predatorAI: PredatorAIManager
    ): UpdateResult {
        var completed: ActiveEncounter? = null
        var banner: String? = null
        var isBoss = false

        if (mode == GameMode.ZEN || mode == GameMode.CHALLENGE) {
            return UpdateResult(null, null, false)
        }

        val active = activeEncounter
        if (active != null) {
            active.timeRemaining -= dt
            if (active.kind == EncounterKind.ESCAPE_CHALLENGE ||
                active.kind == EncounterKind.FLOCK_PROTECTION ||
                active.kind == EncounterKind.NEST_RESCUE
            ) {
                active.progress = min(active.target, active.progress + dt.toInt())
            }
            if (active.progress >= active.target) {
                completed = active
                activeEncounter = null
            } else if (active.timeRemaining <= 0f) {
                activeEncounter = null
            }
            return UpdateResult(completed, null, false)
        }

        if (distanceMeters >= nextBossDist) {
            val bossId = pickBossForBiome(biomeId)
            val boss = predatorAI.spawnPredator(bossId, playerX, playerY, playerZ, playerHeading, 0f)
            activeEncounter = ActiveEncounter(
                EncounterKind.PREDATOR_SHOWDOWN, "Boss: ${boss.spec.name}",
                "Evade multi-phase dives & strike with offensive abilities!",
                0, 1, 55f, 45, boss.spec.scoreReward
            )
            nextBossDist = distanceMeters + 1350f
            nextEncounterDist = distanceMeters + 420f
            banner = "${boss.spec.name} Enters the Sky!"
            isBoss = true
            return UpdateResult(null, banner, isBoss)
        }

        if (distanceMeters >= nextEncounterDist) {
            nextEncounterDist = distanceMeters + 380f
            val rotation = listOf(
                EncounterKind.PREDATOR_HUNT, EncounterKind.ESCAPE_CHALLENGE,
                EncounterKind.FLOCK_PROTECTION, EncounterKind.NEST_RESCUE,
                EncounterKind.HIDDEN_CAVE, EncounterKind.RARE_TREASURE
            )
            val kind = rotation[encounterIndex % rotation.size]
            encounterIndex++

            activeEncounter = when (kind) {
                EncounterKind.PREDATOR_HUNT -> {
                    val hunter = if (biomeId == BiomeId.DESERT_CANYON) PredatorId.FALCON
                    else PredatorId.HAWK
                    predatorAI.spawnPredator(hunter, playerX, playerY, playerZ, playerHeading, -14f)
                    ActiveEncounter(
                        kind, "Predator Hunt Sequence",
                        "Repel or dodge the pursuing hunter 2 times",
                        0, 2, 24f, 18, 450
                    )
                }
                EncounterKind.ESCAPE_CHALLENGE -> {
                    predatorAI.spawnSwarmGroup(biomeId, playerX, playerY, playerZ, playerHeading)
                    ActiveEncounter(
                        kind, "Escape Challenge",
                        "Survive 14s against twin interceptors",
                        0, 14, 16f, 20, 500
                    )
                }
                EncounterKind.FLOCK_PROTECTION -> {
                    predatorAI.spawnPredator(PredatorId.RAVEN, playerX, playerY, playerZ, playerHeading, 12f)
                    ActiveEncounter(
                        kind, "Flock Protection",
                        "Escort migrating songbirds safely for 12s",
                        0, 12, 14f, 22, 520
                    )
                }
                EncounterKind.NEST_RESCUE -> ActiveEncounter(
                    kind, "Cliff Nest Rescue",
                    "Hold altitude & collect 4 feathers along the ridge",
                    0, 4, 18f, 24, 550
                )
                EncounterKind.HIDDEN_CAVE -> ActiveEncounter(
                    kind, "Hidden Cavern Passage",
                    "Thread an arch or perform 2 dodges in the gorge",
                    0, 2, 20f, 20, 480
                )
                else -> ActiveEncounter(
                    EncounterKind.RARE_TREASURE, "Rare Sky Treasure",
                    "Gather 5 sky collectibles before the wind shifts",
                    0, 5, 18f, 25, 600
                )
            }
            banner = activeEncounter?.title
        }

        return UpdateResult(completed, banner, isBoss)
    }

    fun notifyEvent(eventType: String) {
        val active = activeEncounter ?: return
        val k = active.kind
        if ((k == EncounterKind.PREDATOR_HUNT &&
                (eventType == "dodge" || eventType == "predator_repelled")) ||
            (k == EncounterKind.HIDDEN_CAVE && eventType == "dodge") ||
            ((k == EncounterKind.NEST_RESCUE || k == EncounterKind.RARE_TREASURE) &&
                eventType == "collectible")
        ) {
            active.progress = min(active.target, active.progress + 1)
        } else if (k == EncounterKind.PREDATOR_SHOWDOWN && eventType == "boss_defeated") {
            active.progress = 1
            bossesDefeated++
        }
    }

    private fun pickBossForBiome(biomeId: BiomeId): PredatorId = when (biomeId) {
        BiomeId.FROZEN_HIGHLANDS, BiomeId.DESERT_CANYON, BiomeId.SKY_KINGDOM ->
            PredatorId.MOUNTAIN_KING
        BiomeId.VOLCANIC_LANDS, BiomeId.AUTUMN_VALLEY -> PredatorId.NIGHT_STALKER
        else -> PredatorId.RAVEN_SWARM
    }
}

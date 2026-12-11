package com.skybound.wildhorizons.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Aerodynamic flight model, stamina/health system and evasion scoring.
// ---------------------------------------------------------------------------

class FlightInputState(
    var steerX: Float = 0f,
    var pitchInput: Float = 0f,
    var holdingLift: Boolean = false,
    var airbrakeHeld: Boolean = false,
    var flapJustPressed: Boolean = false,
    var dodgeLeftJustPressed: Boolean = false,
    var dodgeRightJustPressed: Boolean = false,
    var diveBurstJustPressed: Boolean = false,
    var climbBurstJustPressed: Boolean = false,
    var barrelRollJustPressed: Boolean = false
) {
    fun clearEdges() {
        flapJustPressed = false
        dodgeLeftJustPressed = false
        dodgeRightJustPressed = false
        diveBurstJustPressed = false
        climbBurstJustPressed = false
        barrelRollJustPressed = false
    }
}

enum class EvadeType { NONE, DODGE_LEFT, DODGE_RIGHT, BARREL_ROLL, DIVE_BURST, CLIMB_BURST }

class FlightTelemetry {
    var x = 0f
    var y = 22f
    var z = 0f
    var vx = 0f
    var vy = 0f
    var vz = -38f
    var heading = 0f
    var forwardSpeed = 38f
    var pitch = 0f
    var roll = 0f
    var yaw = 0f
    var wingPhase = 0f
    var wingSweep = 0f
    var flapIntensity = 0.4f
    var isGliding = false
    var isDiving = false
    var isSkimming = false
    var isLanded = false
    var canLand = false
    var isAirbraking = false
    var kineticEnergy = 0f
    var machBoostTimer = 0f
    var isEvading = false
    var evadeType = EvadeType.NONE
    var evadeTimer = 0f
    var barrelRollAngle = 0f
    var totalDistanceFlown = 0f
}

data class FlightResult(
    val didFlap: Boolean,
    val didEvade: Boolean,
    val didPulloutBoost: Boolean,
    val didLand: Boolean,
    val didTakeoff: Boolean
)

class FlightController(private var species: BirdSpec) {

    val state = FlightTelemetry()

    private var flapBurstTimer = 0f
    private var turboMultiplier = 1.0f
    private var sensitivity = 1.0f
    private var autoLevelAssist = true
    private var knockbackVx = 0f
    private var knockbackVy = 0f
    private var knockbackVz = 0f
    private var evadeLateralVel = 0f

    fun configure(newSpecies: BirdSpec, newSensitivity: Float, autoLevel: Boolean) {
        species = newSpecies
        sensitivity = newSensitivity
        autoLevelAssist = autoLevel
    }

    fun reset(startX: Float = 0f, startY: Float = 22f, startZ: Float = 0f, startHeading: Float = 0f) {
        val fwdX = -sin(startHeading)
        val fwdZ = -cos(startHeading)
        val s = state
        s.x = startX; s.y = startY; s.z = startZ
        s.vx = fwdX * species.baseSpeed
        s.vy = 0f
        s.vz = fwdZ * species.baseSpeed
        s.heading = startHeading
        s.forwardSpeed = species.baseSpeed
        s.pitch = 0f; s.roll = 0f; s.yaw = 0f
        s.wingPhase = 0f; s.wingSweep = 0f; s.flapIntensity = 0.35f
        s.isGliding = false; s.isDiving = false; s.isSkimming = false
        s.isLanded = false; s.canLand = false; s.isAirbraking = false
        s.kineticEnergy = 0f; s.machBoostTimer = 0f
        s.isEvading = false; s.evadeType = EvadeType.NONE
        s.evadeTimer = 0f; s.barrelRollAngle = 0f; s.totalDistanceFlown = 0f
        flapBurstTimer = 0f
        turboMultiplier = 1f
        knockbackVx = 0f; knockbackVy = 0f; knockbackVz = 0f
        evadeLateralVel = 0f
    }

    fun setTurboMultiplier(mult: Float) {
        turboMultiplier = mult
    }

    fun applyImpactImpulse(kx: Float, ky: Float, kz: Float = 0f) {
        knockbackVx += kx
        knockbackVy += ky
        knockbackVz += kz
        if (state.isLanded && ky > 2f) state.isLanded = false
    }

    fun applyUpdraft(liftAccel: Float, dt: Float) {
        if (state.isLanded) return
        state.vy += liftAccel * dt
        state.machBoostTimer = max(state.machBoostTimer, 0.75f)
    }

    fun applyWindRingBoost() {
        state.machBoostTimer = max(state.machBoostTimer, 2.4f)
        state.forwardSpeed = min(92f, state.forwardSpeed + 16f)
        state.kineticEnergy = min(1f, state.kineticEnergy + 0.45f)
    }

    fun update(
        dt: Float,
        input: FlightInputState,
        terrainHeightAtBird: Float,
        terrainSlopeAtBird: Float,
        waterLevel: Float,
        hasWater: Boolean,
        canSpendStamina: (Float) -> Boolean
    ): FlightResult {
        var didFlap = false
        var didEvade = false
        var didPulloutBoost = false
        var didLand = false
        var didTakeoff = false

        val s = state
        val agility = species.agility * sensitivity

        // Grounded / perched landed state — calm idle until the player takes off
        if (s.isLanded) {
            s.vx = 0f; s.vz = 0f; s.vy = 0f
            s.forwardSpeed = 0f
            s.pitch = 0.04f
            s.roll *= exp(-10f * dt)
            s.yaw = 0f
            s.isGliding = true
            s.isDiving = false
            s.isSkimming = false
            s.canLand = false
            s.flapIntensity = 0.02f
            s.wingPhase += 1.2f * dt

            if (abs(input.steerX) > 0.05f) s.heading -= input.steerX * 1.45f * dt

            val groundY = max(terrainHeightAtBird, if (hasWater) waterLevel else -999f)
            s.y = groundY + 0.48f

            if (input.flapJustPressed || input.holdingLift || input.pitchInput > 0.35f ||
                input.climbBurstJustPressed
            ) {
                s.isLanded = false
                s.vy = 14.5f * species.liftPower
                s.forwardSpeed = max(26f, species.baseSpeed * 0.78f)
                flapBurstTimer = 0.38f
                s.y += 0.65f
                didFlap = true
                didTakeoff = true
            }
            return FlightResult(didFlap, didEvade, didPulloutBoost, didLand, didTakeoff)
        }

        // 360-degree free heading steering
        val turnRate = (if (s.isAirbraking) 1.85f else 1.42f) * agility
        s.heading -= input.steerX * turnRate * dt

        val fwdX = -sin(s.heading)
        val fwdZ = -cos(s.heading)
        val rightX = cos(s.heading)
        val rightZ = -sin(s.heading)

        s.isAirbraking = input.airbrakeHeld

        val speedRamp = 1f + min(0.4f, s.totalDistanceFlown / 6000f)
        val cruiseSpeed = species.baseSpeed * speedRamp * turboMultiplier

        if (s.machBoostTimer > 0f) s.machBoostTimer = max(0f, s.machBoostTimer - dt)

        // Tap flap
        if (input.flapJustPressed) {
            flapBurstTimer = 0.28f
            val kineticLift = if (s.kineticEnergy > 0.35f) 1f + s.kineticEnergy * 0.45f else 1f
            s.vy = max(
                s.vy + 7.8f * species.liftPower * kineticLift,
                10.5f * species.liftPower
            )
            if (s.kineticEnergy > 0.48f) {
                s.machBoostTimer = max(s.machBoostTimer, 1.45f * s.kineticEnergy)
                s.kineticEnergy *= 0.25f
                didPulloutBoost = true
            }
            didFlap = true
        }

        // Hold lift vs glide vs dive
        if (input.holdingLift) {
            s.vy += 24f * species.liftPower * dt
            s.flapIntensity = clamp(s.flapIntensity + dt * 5.5f, 0f, 1f)
            s.isGliding = false
        } else if (flapBurstTimer > 0f) {
            flapBurstTimer -= dt
            s.flapIntensity = clamp(s.flapIntensity + dt * 6f, 0f, 1f)
            s.isGliding = false
        } else {
            val gravity = if (input.pitchInput < -0.1f) 18f else if (s.isAirbraking) 5.2f else 7.8f
            s.vy -= gravity * dt
            s.flapIntensity = clamp(
                s.flapIntensity - dt * 3.8f,
                if (s.isAirbraking) 0.55f else 0.08f,
                1f
            )
            s.isGliding = true
        }

        if (abs(input.pitchInput) > 0.05f) {
            s.vy += input.pitchInput * 24f * species.liftPower * dt
        }

        // Evasive maneuvers aligned to the current heading
        if (s.evadeTimer <= 0f) {
            if (input.dodgeLeftJustPressed && canSpendStamina(10f)) {
                s.evadeType = EvadeType.DODGE_LEFT
                s.evadeTimer = 0.38f
                evadeLateralVel = -42f * agility
                s.forwardSpeed = min(92f, s.forwardSpeed + 6f)
                didEvade = true
            } else if (input.dodgeRightJustPressed && canSpendStamina(10f)) {
                s.evadeType = EvadeType.DODGE_RIGHT
                s.evadeTimer = 0.38f
                evadeLateralVel = 42f * agility
                s.forwardSpeed = min(92f, s.forwardSpeed + 6f)
                didEvade = true
            } else if (input.barrelRollJustPressed && canSpendStamina(14f)) {
                s.evadeType = EvadeType.BARREL_ROLL
                s.evadeTimer = 0.42f
                s.barrelRollAngle = 0f
                evadeLateralVel = (if (input.steerX != 0f) Math.signum(input.steerX) else 1f) *
                    24f * agility
                s.forwardSpeed = min(92f, s.forwardSpeed + 8f)
                didEvade = true
            } else if (input.diveBurstJustPressed && canSpendStamina(9f)) {
                s.evadeType = EvadeType.DIVE_BURST
                s.evadeTimer = 0.36f
                s.vy = -29f
                s.forwardSpeed = min(92f, s.forwardSpeed + 9f)
                s.kineticEnergy = clamp(s.kineticEnergy + 0.32f, 0f, 1f)
                didEvade = true
            } else if (input.climbBurstJustPressed && canSpendStamina(10f)) {
                s.evadeType = EvadeType.CLIMB_BURST
                s.evadeTimer = 0.38f
                s.vy = 27f * species.liftPower
                s.forwardSpeed = min(92f, s.forwardSpeed + 4f)
                didEvade = true
            }
        }

        if (s.evadeTimer > 0f) {
            s.evadeTimer = max(0f, s.evadeTimer - dt)
            s.isEvading = true
            if (s.evadeType == EvadeType.BARREL_ROLL) {
                s.barrelRollAngle += (2f * Math.PI.toFloat() / 0.42f) * dt
            }
            evadeLateralVel *= exp(-4.2f * dt)
            if (s.evadeTimer <= 0f) {
                s.isEvading = false
                s.evadeType = EvadeType.NONE
                s.barrelRollAngle = 0f
                evadeLateralVel = 0f
            }
        } else {
            s.isEvading = false
        }

        // Dive-to-soar kinetic energy
        if (s.vy < -5f) {
            s.kineticEnergy = clamp(s.kineticEnergy + abs(s.vy) * 0.018f * dt, 0f, 1f)
        } else if (s.vy > 4f && s.kineticEnergy > 0.55f) {
            s.machBoostTimer = max(s.machBoostTimer, 1.35f * s.kineticEnergy)
            s.kineticEnergy *= 0.25f
            didPulloutBoost = true
        } else {
            s.kineticEnergy = clamp(s.kineticEnergy - 0.14f * dt, 0f, 1f)
        }

        val effectiveFloor = max(terrainHeightAtBird, if (hasWater) waterLevel else -999f)
        val agl = s.y - effectiveFloor
        s.isSkimming = agl <= 4.8f && agl >= 1.2f && s.forwardSpeed >= 30f

        // Airspeed (airbrake slows smoothly to ~14 m/s for landing approaches)
        val diveSpeedBonus = clamp(-s.vy * 0.55f, -5f, 22f)
        val machBonus = if (s.machBoostTimer > 0f) 15f else 0f
        val skimBonus = if (s.isSkimming) 7f else 0f
        val brakeTarget = if (s.isAirbraking) 14f
        else cruiseSpeed + diveSpeedBonus + machBonus + skimBonus
        val targetForward = clamp(brakeTarget, if (s.isAirbraking) 13f else 24f, 92f)
        s.forwardSpeed += (targetForward - s.forwardSpeed) *
            min(1f, (if (s.isAirbraking) 5.5f else 3.8f) * dt)

        // Auto-level subtle cruise assist
        if (autoLevelAssist && !input.holdingLift && abs(input.pitchInput) < 0.05f &&
            s.evadeTimer <= 0f && !s.isAirbraking
        ) {
            s.vy += (-0.8f - s.vy) * min(1f, 1.3f * dt)
        }
        s.vy = clamp(s.vy, -34f, 32f)

        // World velocity from heading + lateral evade + knockback
        s.vx = fwdX * s.forwardSpeed + rightX * evadeLateralVel + knockbackVx
        s.vz = fwdZ * s.forwardSpeed + rightZ * evadeLateralVel + knockbackVz
        s.vy += knockbackVy * dt * 5f

        knockbackVx *= exp(-5.5f * dt)
        knockbackVy *= exp(-5.5f * dt)
        knockbackVz *= exp(-5.5f * dt)

        val prevX = s.x
        val prevZ = s.z
        s.x += s.vx * dt
        s.y += s.vy * dt
        s.z += s.vz * dt
        s.totalDistanceFlown += hypot(s.x - prevX, s.z - prevZ)

        // Guided landing check: calm descent near solid ground or plateau
        val isDryLand = !hasWater || terrainHeightAtBird >= waterLevel - 0.05f
        val landingZone = isDryLand && terrainSlopeAtBird < 0.72f
        val newAgl = s.y - terrainHeightAtBird
        s.canLand = landingZone && newAgl < 6.5f &&
            (s.isAirbraking || (s.forwardSpeed < 34f && s.vy > -8.5f))

        if (landingZone && newAgl <= 1.2f &&
            (s.isAirbraking || (s.vy > -7.8f && s.forwardSpeed < 32f))
        ) {
            s.isLanded = true
            s.y = terrainHeightAtBird + 0.48f
            s.vy = 0f; s.vx = 0f; s.vz = 0f
            s.forwardSpeed = 0f
            s.wingSweep = 0f
            didLand = true
        }

        if (s.y > 92f) {
            s.y = 92f
            if (s.vy > 0f) s.vy = -2f
        }

        // Visual orientation & swept-wing peregrine tuck
        val evadeRollSnap = when (s.evadeType) {
            EvadeType.DODGE_LEFT -> 0.52f
            EvadeType.DODGE_RIGHT -> -0.52f
            else -> 0f
        }
        val targetPitch = clamp(s.vy / max(16f, s.forwardSpeed), -0.72f, 0.65f) +
            (if (s.isAirbraking) 0.22f else 0f)
        val targetRoll = clamp(
            -input.steerX * 0.74f - evadeLateralVel * 0.02f + evadeRollSnap,
            -1.18f, 1.18f
        )
        val targetYaw = clamp(-input.steerX * 0.16f, -0.25f, 0.25f)

        val targetSweep = when {
            s.isAirbraking -> 0f
            s.evadeType == EvadeType.DIVE_BURST -> 0.96f
            s.evadeType == EvadeType.BARREL_ROLL -> 0.78f
            s.evadeType == EvadeType.DODGE_LEFT || s.evadeType == EvadeType.DODGE_RIGHT -> 0.62f
            s.vy < -6f -> clamp((-s.vy - 6f) / 22f, 0f, 0.86f)
            s.machBoostTimer > 0f -> 0.34f
            else -> 0.06f
        }

        s.pitch += (targetPitch - s.pitch) * min(1f, 10.5f * dt)
        s.roll += (targetRoll - s.roll) * min(1f, 12f * dt)
        s.yaw += (targetYaw - s.yaw) * min(1f, 8.5f * dt)
        s.wingSweep += (targetSweep - s.wingSweep) * min(1f, 12.5f * dt)
        s.isDiving = s.pitch < -0.22f

        val flapSpeed = if (s.isGliding && !s.isAirbraking) 2.2f else 12f + s.flapIntensity * 7.2f
        s.wingPhase += flapSpeed * dt

        return FlightResult(didFlap, didEvade, didPulloutBoost, didLand, didTakeoff)
    }

    private fun hypot(a: Float, b: Float): Float = kotlin.math.sqrt(a * a + b * b)
}

// ---------------------------------------------------------------------------
// Health, shield & stamina
// ---------------------------------------------------------------------------

class HealthAndStaminaSystem(private var species: BirdSpec) {

    var health = 100f
    var maxHealth = 100f
    var stamina = 100f
    var maxStamina = 100f
    var shield = 0f
    var maxShield = 80f
    var invulnerableTimer = 0f
    var damageFlashTimer = 0f

    private var difficulty: Difficulty = Difficulty.BALANCED

    fun reset(newSpecies: BirdSpec, newDifficulty: Difficulty) {
        species = newSpecies
        difficulty = newDifficulty
        maxHealth = species.maxHealth
        health = newSpecies.maxHealth
        maxStamina = species.maxStamina
        stamina = species.maxStamina
        shield = 0f
        invulnerableTimer = 0f
        damageFlashTimer = 0f
    }

    fun update(dt: Float, isGliding: Boolean, guardianHealPerSec: Float) {
        if (invulnerableTimer > 0f) invulnerableTimer = max(0f, invulnerableTimer - dt)
        if (damageFlashTimer > 0f) damageFlashTimer = max(0f, damageFlashTimer - dt)

        var regenRate = if (isGliding) 15f else 8.5f
        if (species.id == BirdId.SPARROW && isGliding) regenRate *= 1.15f
        stamina = clamp(stamina + regenRate * dt, 0f, maxStamina)

        if (guardianHealPerSec > 0f) heal(guardianHealPerSec * dt)

        if (species.id == BirdId.PHOENIX && shield < 25f) {
            shield = min(25f, shield + 2.2f * dt)
        }
    }

    fun spendStamina(cost: Float): Boolean {
        if (stamina < cost) return false
        stamina = max(0f, stamina - cost)
        return true
    }

    fun addStamina(amount: Float) {
        stamina = clamp(stamina + amount, 0f, maxStamina)
    }

    fun heal(amount: Float) {
        health = clamp(health + amount, 0f, maxHealth)
    }

    fun addShield(amount: Float) {
        shield = clamp(shield + amount, 0f, maxShield)
    }

    class DamageResult(val applied: Boolean, val absorbedByShield: Boolean, val fatal: Boolean)

    fun applyDamage(rawDamage: Float): DamageResult {
        if (invulnerableTimer > 0f) return DamageResult(false, false, false)

        val diffScale = when (difficulty) {
            Difficulty.CASUAL -> 0.72f
            Difficulty.FIERCE -> 1.28f
            Difficulty.BALANCED -> 1f
        }
        var dmg = rawDamage * diffScale

        var absorbedByShield = false
        if (shield > 0f) {
            val absorbed = min(shield, dmg)
            shield -= absorbed
            dmg -= absorbed
            absorbedByShield = absorbed > 0f
        }

        if (dmg > 0f) {
            health = max(0f, health - dmg)
            damageFlashTimer = 0.42f
        }

        invulnerableTimer = 0.85f
        return DamageResult(true, absorbedByShield, health <= 0f)
    }
}

// ---------------------------------------------------------------------------
// Evasion, combo & surge scoring
// ---------------------------------------------------------------------------

class EvasionEvent(
    val rank: EvasionRank,
    val bonusScore: Int,
    val energyRestored: Float,
    val reason: String
)

class EvasionController {

    var comboMultiplier = 1f
    var comboTimer = 0f
    var chainCount = 0
    var surgeCharge = 0f
    var totalDodges = 0
    var perfectDodges = 0
    var masterEvasions = 0

    private val awarded = HashSet<String>()

    fun reset() {
        comboMultiplier = 1f
        comboTimer = 0f
        chainCount = 0
        surgeCharge = 25f
        totalDodges = 0
        perfectDodges = 0
        masterEvasions = 0
        awarded.clear()
    }

    fun update(dt: Float, birdId: BirdId, isSkimming: Boolean) {
        if (isSkimming) {
            surgeCharge = min(100f, surgeCharge + dt * 9.5f)
            if (comboTimer > 0f) comboTimer = min(7.5f, comboTimer + dt * 0.45f)
        }

        if (comboTimer > 0f) {
            val decay = if (birdId == BirdId.PARROT) 0.68f else 0.95f
            comboTimer = max(0f, comboTimer - dt * decay)
            if (comboTimer <= 0f) {
                comboMultiplier = 1f
                chainCount = 0
            }
        }
    }

    fun addSurgeCharge(amount: Float) {
        surgeCharge = min(100f, max(0f, surgeCharge + amount))
    }

    fun consumeApexSurge(): Boolean {
        if (surgeCharge < 100f) return false
        surgeCharge = 0f
        return true
    }

    fun evaluatePredatorDodge(
        predatorId: PredatorId,
        distanceToPlayer: Float,
        playerIsEvading: Boolean,
        birdId: BirdId
    ): EvasionEvent? {
        val key = "pred_$predatorId"
        if (awarded.contains(key)) return null

        val perfectRange = if (birdId == BirdId.HUMMINGBIRD) 12f else 9f
        val masterRange = if (birdId == BirdId.HUMMINGBIRD) 7.6f else 5.8f

        if (distanceToPlayer > 15.5f) return null

        awarded.add(key)
        totalDodges++
        chainCount++

        var rank = EvasionRank.STANDARD
        var bonusScore = 110f
        var energyRestored = 14f

        if (playerIsEvading && distanceToPlayer <= masterRange) {
            rank = EvasionRank.MASTER
            bonusScore = 380f
            energyRestored = 35f
            perfectDodges++
            masterEvasions++
            comboMultiplier = min(8f, comboMultiplier + 1f)
            addSurgeCharge(24f)
        } else if (playerIsEvading || distanceToPlayer <= perfectRange) {
            rank = EvasionRank.PERFECT
            bonusScore = 220f
            energyRestored = 22f
            perfectDodges++
            comboMultiplier = min(8f, comboMultiplier + 0.5f)
            addSurgeCharge(16f)
        } else {
            comboMultiplier = min(8f, comboMultiplier + 0.25f)
            addSurgeCharge(8f)
        }

        comboTimer = 7f
        return EvasionEvent(
            rank, (bonusScore * comboMultiplier).toInt(), energyRestored,
            "Predator Strike Evaded"
        )
    }

    fun evaluateArchPassage(archId: String): EvasionEvent? {
        val key = "arch_$archId"
        if (awarded.contains(key)) return null
        awarded.add(key)
        totalDodges++
        chainCount++
        comboMultiplier = min(8f, comboMultiplier + 0.6f)
        comboTimer = 7f
        addSurgeCharge(18f)
        return EvasionEvent(
            EvasionRank.PERFECT, (250f * comboMultiplier).toInt(), 22f, "Arch Thread Chain"
        )
    }

    fun evaluateRingThread(ringId: String): EvasionEvent? {
        val key = "ring_$ringId"
        if (awarded.contains(key)) return null
        awarded.add(key)
        chainCount++
        comboMultiplier = min(8f, comboMultiplier + 0.5f)
        comboTimer = 7.5f
        addSurgeCharge(15f)
        return EvasionEvent(
            EvasionRank.PERFECT, (220f * comboMultiplier).toInt(), 26f, "Slipstream Ring Chain"
        )
    }

    fun evaluateNearMiss(pillarId: String): EvasionEvent? {
        val key = "near_$pillarId"
        if (awarded.contains(key)) return null
        awarded.add(key)
        chainCount++
        comboMultiplier = min(8f, comboMultiplier + 0.4f)
        comboTimer = 6.5f
        addSurgeCharge(12f)
        return EvasionEvent(
            EvasionRank.PERFECT, (175f * comboMultiplier).toInt(), 14f, "Razor Near-Miss"
        )
    }

    fun clearPredatorLock(predatorId: PredatorId) {
        awarded.remove("pred_$predatorId")
    }
}

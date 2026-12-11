package com.skybound.wildhorizons.core

import android.content.Context
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.PI

// ---------------------------------------------------------------------------
// Run orchestration: fixed-step simulation, collision, scoring, telemetry.
// ---------------------------------------------------------------------------

enum class GameStatus { MENU, PLAYING, PAUSED, GAMEOVER }

enum class Sound {
    FLAP, WHOOSH, BOOST, DAMAGE, COLLECT, RING_CHAIN, WARNING, UI_CLICK,
    BOSS_ROAR, DEFENSIVE, OFFENSIVE, SURGE, LAND, TAKEOFF, GAME_OVER
}

enum class VfxType { BURST, SHOCKWAVE, COLLECT_POP }

class VfxSpawn(
    val type: VfxType,
    val x: Float,
    val y: Float,
    val z: Float,
    val color: Int,
    val count: Int,
    val speed: Float
)

class PredatorWarning(
    val active: Boolean,
    val directionX: Float,
    val directionY: Float,
    val distance: Float,
    val name: String,
    val telegraphProgress: Float,
    val pattern: Pattern,
    val isBoss: Boolean
)

class BossHud(val name: String, val hp: Float, val maxHp: Float, val phase: Int)

class EncounterHud(
    val kind: EncounterKind,
    val title: String,
    val subtitle: String,
    val progress: Int,
    val target: Int,
    val timeRemaining: Float
)

class EvasionBanner(val rank: EvasionRank, val bonusScore: Int, val timestamp: Long)

class StatusBanner(val text: String, val tone: String, val timestamp: Long)

class ChallengeHud(
    val title: String,
    val objective: String,
    val progress: Int,
    val target: Int,
    val timeRemaining: Float
)

class HudTelemetry(
    val score: Int,
    val distance: Int,
    val finishDistanceMeters: Int,
    val distanceToFinishMeters: Int,
    val finishBearingDeg: Float,
    val headingDeg: Float,
    val altitude: Float,
    val altitudeAgl: Float,
    val speedKmh: Float,
    val isLanded: Boolean,
    val canLand: Boolean,
    val health: Float,
    val maxHealth: Float,
    val stamina: Float,
    val maxStamina: Float,
    val shield: Float,
    val maxShield: Float,
    val comboMultiplier: Float,
    val comboTimer: Float,
    val chainCount: Int,
    val surgeCharge: Float,
    val isSkimming: Boolean,
    val machBoostTimer: Float,
    val gauntletTimeRemaining: Float,
    val gauntletCheckpoints: Int,
    val predatorsCleared: Int,
    val feathersCollected: Int,
    val crystalsCollected: Int,
    val artifactsCollected: Int,
    val biomeId: BiomeId,
    val biomeName: String,
    val nextBiomeName: String,
    val biomeProgress: Float,
    val weather: Weather,
    val timeOfDayLabel: String,
    val defensiveCooldown: Float,
    val defensiveMaxCooldown: Float,
    val defensiveActiveRemaining: Float,
    val offensiveCooldown: Float,
    val offensiveMaxCooldown: Float,
    val defensiveAbility: AbilitySpec,
    val offensiveAbility: AbilitySpec,
    val predatorWarning: PredatorWarning?,
    val bossHud: BossHud?,
    val activeEncounter: EncounterHud?,
    val evasionBanner: EvasionBanner?,
    val statusBanner: StatusBanner?,
    val challengeHud: ChallengeHud?,
    val damageFlash: Float,
    val isNight: Boolean
)

interface ChunkListener {
    fun onChunkCreate(chunk: ManagedChunk)
    fun onChunkLodChange(chunk: ManagedChunk)
    fun onChunkUnload(key: String)
}

class Game(private val context: Context) {

    var save: SaveData = SaveStore.load(context)
        private set

    var status = GameStatus.MENU
        private set
    var mode = GameMode.ENDLESS
    var activeChallenge: ChallengeCourse? = null
        private set

    val biomeManager = BiomeManager()
    var worldGen = WorldGenerator(1741, biomeManager)
    val chunkManager = ChunkManager(worldGen)
    var flightController = FlightController(Catalog.bird(save.selectedBird))
    val healthSys = HealthAndStaminaSystem(Catalog.bird(save.selectedBird))
    val evasionCtrl = EvasionController()
    val predatorAI = PredatorAIManager()
    val combatMgr = CombatManager()
    val encounterDir = EncounterDirector()

    var chunkListener: ChunkListener? = null
    val vfxQueue = ArrayList<VfxSpawn>(64)
    val soundQueue = ArrayList<Sound>(16)

    /** Held while the on-screen airbrake button is pressed. */
    var airbrakeTouchHeld = false

    /**
     * Set when a run starts or the sanctuary is re-entered; the GL renderer
     * clears its cached chunk meshes on its own thread so GL state is never
     * touched from the UI thread.
     */
    var resetRenderWorld = true

    var score = 0f
        private set
    var feathersCollected = 0
    var crystalsCollected = 0
    var artifactsCollected = 0
    var eggsCollected = 0
    var predatorsCleared = 0
    var gauntletTimeRemaining = 42f
    var gauntletCheckpoints = 0
    var runDuration = 0f
    var elapsed = 0f
    var finishDistanceMeters = 5000f

    private var challengeTimer = 0f
    private var challengeProgress = 0
    private var damageFlash = 0f
    private var hitstopTimer = 0f
    private var shakeIntensity = 0f
    private var skimFeatherAcc = 0f
    private var skimFxTimer = 0f
    private var hudEmitTimer = 0f

    private var lastBanner: StatusBanner? = null
    private var lastEvasionBanner: EvasionBanner? = null

    private val biomesVisited = LinkedHashSet<BiomeId>()
    val predatorStatsDelta = LinkedHashMap<PredatorId, IntArray>()

    var onRunEnded: ((RunSummary) -> Unit)? = null
    var onFlap: (() -> Unit)? = null

    val telemetry = arrayOfNulls<HudTelemetry>(1)

    fun reloadSave() {
        save = SaveStore.load(context)
    }

    fun persist() {
        SaveStore.save(context, save)
    }

    private fun chunks() = object : ChunkListener {
        override fun onChunkCreate(chunk: ManagedChunk) = chunkListener?.onChunkCreate(chunk) ?: Unit
        override fun onChunkLodChange(chunk: ManagedChunk) =
            chunkListener?.onChunkLodChange(chunk) ?: Unit
        override fun onChunkUnload(key: String) = chunkListener?.onChunkUnload(key) ?: Unit
    }

    // -----------------------------------------------------------------------
    // Run lifecycle
    // -----------------------------------------------------------------------

    fun startRun(newMode: GameMode, challengeId: String? = null, startBiome: BiomeId? = null) {
        mode = newMode
        activeChallenge =
            if (newMode == GameMode.CHALLENGE) Catalog.challenge(challengeId) else null

        finishDistanceMeters = activeChallenge?.target?.toFloat()
            ?: MODE_FINISH_METERS[newMode] ?: 5000f

        val pinned = activeChallenge?.biomeId
            ?: if (newMode == GameMode.ADVENTURE) startBiome else null

        biomeManager.reset(pinned)
        worldGen.setSeed(if (newMode == GameMode.CHALLENGE) 77421 else (System.currentTimeMillis() % 1000000).toInt())
        worldGen.setFinishLocation(0f, -finishDistanceMeters)

        chunkManager.configure(save.settings.graphics.viewDistance, save.settings.graphics.vegetationDensity)
        chunkManager.reset(null)
        resetRenderWorld = true

        val species = Catalog.bird(save.selectedBird)
        flightController = FlightController(species)
        val startY = worldGen.sampleTerrainHeight(0f, 0f) + 12.5f
        flightController.reset(0f, startY, 0f, 0f)
        flightController.configure(
            species,
            save.settings.gameplay.flightSensitivity,
            save.settings.gameplay.autoLevelAssist
        )

        healthSys.reset(species, save.settings.gameplay.difficulty)
        evasionCtrl.reset()
        predatorAI.reset(save.settings.gameplay.difficulty)
        combatMgr.reset()
        combatMgr.configure(
            save.equippedDefensive, save.equippedOffensive, save.abilityLevels
        )
        encounterDir.reset()

        score = 0f
        feathersCollected = 0
        crystalsCollected = 0
        artifactsCollected = 0
        eggsCollected = 0
        gauntletTimeRemaining = if (newMode == GameMode.GAUNTLET) 42f else 0f
        gauntletCheckpoints = 0
        predatorsCleared = 0
        runDuration = 0f
        damageFlash = 0f
        hitstopTimer = 0f
        shakeIntensity = 0f
        skimFeatherAcc = 0f
        skimFxTimer = 0f
        hudEmitTimer = 0f
        predatorStatsDelta.clear()
        biomesVisited.clear()
        biomesVisited.add(pinned ?: BiomeId.EMERALD_FOREST)
        challengeTimer = activeChallenge?.timeLimitSec ?: 0f
        challengeProgress = 0
        elapsed = 0f
        vfxQueue.clear()

        if (newMode == GameMode.HUNT) {
            predatorAI.spawnPredator(PredatorId.HAWK, 0f, startY, 0f, 0f, -14f)
        }

        val finishKm = String.format("%.1f", finishDistanceMeters / 1000f)
        val banner = when {
            activeChallenge != null ->
                "${activeChallenge!!.title} — ${activeChallenge!!.objectiveLabel}"
            newMode == GameMode.ZEN ->
                "Zen Soar — Open wild exploration ($finishKm km Sanctuary)"
            newMode == GameMode.GAUNTLET ->
                "Sky Gauntlet — Thread caves & dodge hunters before the clock expires!"
            newMode == GameMode.HUNT ->
                "Apex Hunt — Track & repel predators across the wild frontier!"
            else ->
                "Free 360° Flight — Follow the Horizon Sanctuary beacon ($finishKm km North)"
        }
        lastBanner = StatusBanner(banner, "info", System.currentTimeMillis())
        lastEvasionBanner = null
        status = GameStatus.PLAYING
    }

    fun setPaused(paused: Boolean) {

        if (status == GameStatus.PLAYING && paused) status = GameStatus.PAUSED
        else if (status == GameStatus.PAUSED && !paused) status = GameStatus.PLAYING
    }

    fun returnToMenu() {
        status = GameStatus.MENU
        biomeManager.reset(null)
        predatorAI.reset(save.settings.gameplay.difficulty)
    }

    fun retire() {
        if (status == GameStatus.PLAYING || status == GameStatus.PAUSED) finishRun("retired")
    }

    private fun primeChunks() {
        val s = flightController.state
        chunkManager.update(
            s.x, s.z,
            { c -> chunkListener?.onChunkCreate(c) },
            { c -> chunkListener?.onChunkLodChange(c) },
            { k -> chunkListener?.onChunkUnload(k) },
            12
        )
    }

    // -----------------------------------------------------------------------
    // Abilities & gestures from the HUD
    // -----------------------------------------------------------------------

    fun triggerDefensive() {
        val s = flightController.state
        val ev = combatMgr.activateDefensive(s.x, s.y, s.z, healthSys, predatorAI)
        if (ev != null) {
            soundQueue.add(Sound.DEFENSIVE)
            vfxQueue.add(VfxSpawn(VfxType.SHOCKWAVE, s.x, s.y, s.z, ev.color, 1, 12f))
            triggerHaptic(22)
        }
    }

    fun triggerOffensive() {
        val s = flightController.state
        val events = combatMgr.activateOffensive(
            s.x, s.y, s.z, s.heading, save.selectedBird, healthSys, predatorAI
        )
        if (events.isEmpty()) return
        soundQueue.add(Sound.OFFENSIVE)
        handleCombatEvents(events)
    }

    fun triggerApexSurge() {
        if (!evasionCtrl.consumeApexSurge()) return
        val s = flightController.state
        evasionCtrl.addSurgeCharge(0f)
        flightController.applyWindRingBoost()
        combatMgr.offensiveCooldown = 0f
        combatMgr.defensiveCooldown = 0f
        soundQueue.add(Sound.SURGE)
        vfxQueue.add(VfxSpawn(VfxType.SHOCKWAVE, s.x, s.y, s.z, 0xfbbf24, 1, 26f))
        lastBanner = StatusBanner("Apex Surge Unleashed!", "good", System.currentTimeMillis())
        triggerHaptic(45)
    }

    fun triggerHaptic(ms: Long) {
        val intensity = save.settings.controls.hapticIntensity
        if (intensity <= 0f) return
        Haptics.buzz(context, (ms * (0.4f + intensity)).toLong())
    }

    private fun handleCombatEvents(events: List<CombatEffectEvent>) {
        for (ev in events) {
            when (ev.type) {
                "offensive_activated", "defensive_activated" ->
                    vfxQueue.add(VfxSpawn(VfxType.SHOCKWAVE, ev.x, ev.y, ev.z, ev.color, 1, 18f))
                "predator_damaged" -> {
                    vfxQueue.add(VfxSpawn(VfxType.BURST, ev.x, ev.y, ev.z, ev.color, 8, 14f))
                    soundQueue.add(Sound.COLLECT)
                }
                "predator_repelled" -> {
                    val p = ev.predator ?: continue
                    score += p.spec.scoreReward * evasionCtrl.comboMultiplier
                    predatorsCleared++
                    recordPredatorStat(p.spec.id, "defeated")
                    vfxQueue.add(VfxSpawn(VfxType.BURST, ev.x, ev.y, ev.z, p.spec.accent, 16, 20f))
                    vfxQueue.add(VfxSpawn(VfxType.SHOCKWAVE, ev.x, ev.y, ev.z, ev.color, 1, 22f))
                    soundQueue.add(Sound.BOSS_ROAR)
                    encounterDir.notifyEvent("predator_repelled")
                    triggerHaptic(30)
                }
            }
        }
    }

    private fun recordPredatorStat(id: PredatorId, field: String) {
        val delta = predatorStatsDelta.getOrPut(id) { intArrayOf(0, 0, 0) }
        when (field) {
            "seen" -> delta[0]++
            "defeated" -> delta[1]++
            "dodged" -> delta[2]++
        }
    }

    // -----------------------------------------------------------------------
    // Simulation step
    // -----------------------------------------------------------------------

    fun step(rawDt: Float, input: FlightInputState) {
        var dt = rawDt.coerceIn(0f, 0.05f)

        if (status == GameStatus.MENU) {
            elapsed += dt
            val z = -elapsed * 16f
            val x = sin(elapsed * 0.08f) * 32f
            chunkManager.update(
                x, z,
                { c -> chunkListener?.onChunkCreate(c) },
                { c -> chunkListener?.onChunkLodChange(c) },
                { k -> chunkListener?.onChunkUnload(k) }
            )
            biomeManager.update(dt * 0.4f, hypot(x, z))
            return
        }

        if (status != GameStatus.PLAYING) {
            input.clearEdges()
            return
        }

        if (hitstopTimer > 0f) {
            hitstopTimer = max(0f, hitstopTimer - dt)
            input.clearEdges()
            return
        }

        elapsed += dt
        runDuration += dt
        input.airbrakeHeld = input.airbrakeHeld || airbrakeTouchHeld
        val s = flightController.state
        val blend = biomeManager.sampleBiomeAtXZ(s.x, s.z)
        val (weather, _) = biomeManager.update(dt, s.totalDistanceFlown)

        if (!biomesVisited.contains(blend.primary.id)) {
            biomesVisited.add(blend.primary.id)
            lastBanner = StatusBanner(
                "Entered ${blend.primary.name}", "info", System.currentTimeMillis()
            )
        }

        val terrainY = worldGen.sampleTerrainHeight(s.x, s.z)
        val terrainSlope = worldGen.sampleTerrainSlope(s.x, s.z)

        val combatUpdate = combatMgr.update(dt, s.x, s.y, s.z, s.heading, predatorAI)
        flightController.setTurboMultiplier(combatUpdate.turboMultiplier)
        handleCombatEvents(combatUpdate.events)

        val flightRes = flightController.update(
            dt, input, terrainY, terrainSlope, blend.waterLevel, blend.hasWater
        ) { cost -> healthSys.spendStamina(cost) }

        if (flightRes.didFlap) {
            soundQueue.add(Sound.FLAP)
            onFlap?.invoke()
        }
        if (flightRes.didEvade) {
            soundQueue.add(Sound.WHOOSH)
            vfxQueue.add(VfxSpawn(VfxType.BURST, s.x, s.y, s.z, 0xe2e8f0, 8, 10f))
            triggerHaptic(12)
        }
        if (flightRes.didPulloutBoost) {
            soundQueue.add(Sound.BOOST)
            vfxQueue.add(VfxSpawn(VfxType.SHOCKWAVE, s.x, s.y, s.z, 0xfbbf24, 1, 16f))
            evasionCtrl.addSurgeCharge(8f)
        }
        if (flightRes.didLand) {
            vfxQueue.add(VfxSpawn(VfxType.BURST, s.x, s.y - 0.3f, s.z, 0xd6c7b2, 8, 8f))
            soundQueue.add(Sound.LAND)
            lastBanner = StatusBanner(
                "Landed Safely — Tap or Flap to Take Off", "good", System.currentTimeMillis()
            )
        }
        if (flightRes.didTakeoff) {
            vfxQueue.add(VfxSpawn(VfxType.BURST, s.x, s.y - 0.3f, s.z, 0xe2e8f0, 8, 9f))
            soundQueue.add(Sound.TAKEOFF)
        }

        evaluateCollisions(dt, blend)

        // Skimming reward: stamina, combo preservation, spray VFX, feathers & score
        if (flightController.state.isSkimming) {
            healthSys.addStamina(16f * dt)
            score += 32f * dt * evasionCtrl.comboMultiplier
            skimFeatherAcc += dt
            if (skimFeatherAcc >= 2.5f) {
                skimFeatherAcc -= 2.5f
                feathersCollected += 1
            }
            skimFxTimer -= dt
            if (skimFxTimer <= 0f) {
                skimFxTimer = 0.14f
                val overWater = blend.hasWater && terrainY <= blend.waterLevel + 0.6f
                vfxQueue.add(
                    VfxSpawn(
                        VfxType.BURST, s.x, s.y - 1.1f, s.z,
                        if (overWater) 0xdbeafe else 0xe7e5e4, 4, 9f
                    )
                )
            }
        }

        healthSys.update(dt, s.isGliding, combatUpdate.guardianHealPerSec)
        evasionCtrl.update(dt, save.selectedBird, s.isSkimming)

        val phoenixBonus = if (save.selectedBird == BirdId.PHOENIX) 1.2f else 1.0f
        score += s.forwardSpeed * dt * 0.48f * evasionCtrl.comboMultiplier * phoenixBonus

        chunkManager.update(
            s.x, s.z,
            { c -> chunkListener?.onChunkCreate(c) },
            { c -> chunkListener?.onChunkLodChange(c) },
            { k -> chunkListener?.onChunkUnload(k) }
        )

        checkWorldInteractions(dt, blend)

        // Horizon Sanctuary finish point
        val distToFinish = hypot(worldGen.finishX() - s.x, worldGen.finishZ() - s.z)
        if (mode != GameMode.CHALLENGE && distToFinish <= 34f) {
            feathersCollected += 40
            crystalsCollected += 4
            score += 2000f
            finishRun("completed")
            return
        }

        // Gauntlet countdown
        if (mode == GameMode.GAUNTLET) {
            gauntletTimeRemaining = max(0f, gauntletTimeRemaining - dt)
            if (gauntletTimeRemaining <= 0f) {
                finishRun(if (gauntletCheckpoints >= 3) "completed" else "defeated")
                return
            }
        }

        // Predator AI & bosses (disabled in Zen)
        if (mode != GameMode.ZEN) {
            val allowSpawning = mode != GameMode.CHALLENGE ||
                activeChallenge?.objective == "dodges"
            val predRes = predatorAI.update(
                dt, s.x, s.y, s.z, s.heading, s.forwardSpeed,
                blend.primary.predators, save.selectedBird, allowSpawning,
                s.totalDistanceFlown
            )

            for (p in predRes.evadedPredators) {
                val ev = evasionCtrl.evaluatePredatorDodge(
                    p.spec.id, distance2D(p.x, p.z, s.x, s.z), s.isEvading, save.selectedBird
                )
                if (ev != null) awardEvasion(ev)
            }

            if (predRes.telegraphStarted != null) {
                soundQueue.add(Sound.WARNING)
                triggerHaptic(18)
            }

            predRes.playerHit?.let { (predator, damage) ->
                val applied = if (mode == GameMode.ZEN) max(4f, damage * 0.35f) else damage
                val res = healthSys.applyDamage(applied)
                flightController.applyImpactImpulse(
                    if (s.x > predator.x) 6f else -6f, 4f
                )
                vfxQueue.add(
                    VfxSpawn(VfxType.BURST, predator.x, predator.y, predator.z, predator.spec.accent, 14, 16f)
                )
                if (res.applied) {
                    soundQueue.add(Sound.DAMAGE)
                    damageFlash = 0.88f
                    hitstopTimer = if (save.settings.accessibility.reducedMotion) 0f else 0.04f
                    shakeIntensity = if (save.settings.accessibility.cameraShake) 0.9f else 0f
                    lastBanner = StatusBanner(
                        "${predator.spec.name} (-${applied.toInt()} HP)", "warn",
                        System.currentTimeMillis()
                    )
                    triggerHaptic(60)
                    if (res.fatal) {
                        finishRun("defeated")
                        return
                    }
                }
            }

            for (p in predatorAI.predators) recordPredatorStat(p.spec.id, "seen")

            if (predRes.bossDefeated != null) {
                score += 1500f
                encounterDir.notifyEvent("boss_defeated")
                lastBanner = StatusBanner(
                    "Boss Defeated! +1500", "boss", System.currentTimeMillis()
                )
                soundQueue.add(Sound.BOSS_ROAR)
                recordPredatorStat(predRes.bossDefeated.spec.id, "defeated")
            }

            val enc = encounterDir.update(
                dt, mode, s.totalDistanceFlown, blend.primary.id,
                s.x, s.y, s.z, s.heading, predatorAI
            )
            enc.startedBanner?.let {
                lastBanner = StatusBanner(it, if (enc.isBossEvent) "boss" else "info",
                    System.currentTimeMillis())
                if (enc.isBossEvent) soundQueue.add(Sound.BOSS_ROAR)
            }
            enc.completedEncounter?.let {
                score += it.rewardScore
                feathersCollected += it.rewardFeathers
                lastBanner = StatusBanner(
                    "${it.title} Complete! +${it.rewardScore}", "good", System.currentTimeMillis()
                )
                soundQueue.add(Sound.COLLECT)
            }
        }

        // Challenge objective tracking
        val challenge = activeChallenge
        if (challenge != null) {
            challengeTimer = max(0f, challengeTimer - dt)
            if (challenge.objective == "distance") {
                challengeProgress = s.totalDistanceFlown.toInt()
            }
            if (challengeProgress >= challenge.target) {
                save.completedChallenges.add(challenge.id)
                score += 1000f
                feathersCollected += challenge.rewardFeathers
                crystalsCollected += challenge.rewardCrystals
                finishRun("completed")
                return
            }
            if (challengeTimer <= 0f) {
                finishRun("defeated")
                return
            }
        }

        if (damageFlash > 0f) damageFlash = max(0f, damageFlash - dt * 2.2f)
        if (shakeIntensity > 0f) shakeIntensity = max(0f, shakeIntensity - dt * 2.4f)

        hudEmitTimer += dt
        if (hudEmitTimer >= 0.05f) {
            hudEmitTimer = 0f
            refreshTelemetry()
        }
        input.clearEdges()
    }

    // -----------------------------------------------------------------------
    // Collision science: terrain, cliffs, water, trees, boulders, caves, arches
    // -----------------------------------------------------------------------

    private fun evaluateCollisions(dt: Float, blend: BiomeBlend) {
        val s = flightController.state
        val terrainY = worldGen.sampleTerrainHeight(s.x, s.z)
        val floorY = max(terrainY, if (blend.hasWater) blend.waterLevel else -999f)

        if (s.y < floorY + 0.5f) {
            val impactSpeed = -s.vy
            s.y = floorY + 0.5f
            if (s.vy < -12f) {
                val dmg = min(34f, (-s.vy - 8f) * 1.4f)
                val res = healthSys.applyDamage(dmg)
                if (res.applied) {
                    damageFlash = 0.9f
                    shakeIntensity = 0.8f
                    soundQueue.add(Sound.DAMAGE)
                    lastBanner = StatusBanner(
                        if (blend.hasWater) "Water Plunge (-${dmg.toInt()} HP)"
                        else "Ground Impact (-${dmg.toInt()} HP)",
                        "warn", System.currentTimeMillis()
                    )
                    vfxQueue.add(
                        VfxSpawn(
                            VfxType.BURST, s.x, s.y, s.z,
                            if (blend.hasWater) 0xdbeafe else 0xd6c7b2, 14, 14f
                        )
                    )
                    triggerHaptic(50)
                    if (res.fatal) {
                        finishRun("defeated")
                        return
                    }
                }
            }
            s.vy = max(0f, s.vy)
            s.kineticEnergy *= 0.2f
        }

        if (s.y > 92f) {
            s.y = 92f
            s.vy = min(s.vy, 0f)
        }

        // Prop collisions: tree trunks, boulders and spires inside nearby chunks
        val chunk = chunkManager.getChunk(
            kotlin.math.floor(s.x / CHUNK_SIZE).toInt(),
            kotlin.math.floor(s.z / CHUNK_SIZE).toInt()
        )
        if (chunk != null) {
            for (prop in chunk.data.vegetation) {
                if (s.y < prop.y - 1f) continue
                if (abs(prop.x - s.x) > 8f || abs(prop.z - s.z) > 8f) continue

                val topY = prop.y + (if (prop.trunkHeight > 0f) prop.trunkHeight else prop.crownRadius * 2f)
                if (s.y > topY + 1.5f) continue

                val dx = s.x - prop.x
                val dz = s.z - prop.z
                val dist = sqrt(dx * dx + dz * dz)
                val radius = if (prop.variant == PropVariant.BOULDER)
                    prop.crownRadius * 0.75f
                else max(0.55f, prop.trunkRadius * 1.1f)

                val inCrown = prop.trunkHeight > 0f &&
                    s.y > prop.y + prop.crownYOffset * 0.55f
                val collideRadius = if (inCrown)
                    prop.crownRadius * 0.8f + 0.9f else radius

                if (dist < collideRadius) {
                    val nx = if (dist < 0.001f) 1f else dx / dist
                    val nz = if (dist < 0.001f) 0f else dz / dist
                    val push = collideRadius - dist
                    s.x += nx * push
                    s.z += nz * push
                    flightController.applyImpactImpulse(nx * 9f, 3f, nz * 9f)
                    val res = healthSys.applyDamage(if (s.forwardSpeed > 34f) 12f else 6f)
                    if (res.applied) {
                        soundQueue.add(Sound.DAMAGE)
                        damageFlash = 0.8f
                        shakeIntensity = 0.7f
                        lastBanner = StatusBanner(
                            "${propName(prop)} Impact", "warn", System.currentTimeMillis()
                        )
                        vfxQueue.add(
                            VfxSpawn(VfxType.BURST, prop.x, prop.y + 2f, prop.z, blend.foliage, 10, 12f)
                        )
                        triggerHaptic(40)
                        if (res.fatal) {
                            finishRun("defeated")
                            return
                        }
                    } else {
                        // Grazing a trunk grants a razor near-miss dodge
                        val ev = evasionCtrl.evaluateNearMiss(prop.x.toInt().toString() + prop.z.toInt())
                        if (ev != null) awardEvasion(ev)
                    }
                }
            }

            // Cave / arch threading
            for (cave in chunk.data.caves) {
                val dx = s.x - cave.x
                val dz = s.z - cave.z
                val horiz = sqrt(dx * dx + dz * dz)
                if (horiz < cave.radius * 0.92f &&
                    s.y > cave.y + 1f && s.y < cave.y + cave.radius * 1.7f
                ) {
                    val ev = evasionCtrl.evaluateArchPassage(cave.id + "@" + (s.z / 24f).toInt())
                    if (ev != null) {
                        awardEvasion(ev)
                        flightController.applyWindRingBoost()
                        soundQueue.add(Sound.RING_CHAIN)
                        vfxQueue.add(
                            VfxSpawn(VfxType.SHOCKWAVE, cave.x, cave.y + 3f, cave.z, 0x38bdf8, 1, 14f)
                        )
                        encounterDir.notifyEvent("dodge")
                        if (mode == GameMode.GAUNTLET) {
                            gauntletTimeRemaining = min(99f, gauntletTimeRemaining + 8f)
                            gauntletCheckpoints++
                            lastBanner = StatusBanner(
                                "Checkpoint $gauntletCheckpoints! +8s", "good",
                                System.currentTimeMillis()
                            )
                        }
                    }
                } else if (horiz < cave.radius + cave.wallThickness * 0.6f &&
                    s.y > cave.y - 1f && s.y < cave.y + cave.radius * 1.7f
                ) {
                    val res = healthSys.applyDamage(14f)
                    if (res.applied) {
                        val nx = if (horiz < 0.001f) 1f else dx / horiz
                        val nz = if (horiz < 0.001f) 0f else dz / horiz
                        flightController.applyImpactImpulse(nx * 12f, -2f, nz * 12f)
                        soundQueue.add(Sound.DAMAGE)
                        damageFlash = 0.9f
                        shakeIntensity = 0.9f
                        lastBanner = StatusBanner(
                            "Cavern Wall (-14 HP)", "warn", System.currentTimeMillis()
                        )
                        vfxQueue.add(
                            VfxSpawn(VfxType.BURST, s.x, s.y, s.z, 0x8c7355, 12, 14f)
                        )
                        triggerHaptic(55)
                        if (res.fatal) {
                            finishRun("defeated")
                            return
                        }
                    }
                }
            }
        }

        // Ceiling of the flight envelope also prevents runaway climbs
        if (!dt.isNaN()) Unit
    }

    private fun propName(prop: PropInstance): String = when (prop.variant) {
        PropVariant.PINE -> "Pine Canopy"
        PropVariant.BROADLEAF -> "Broadleaf Groves"
        PropVariant.PALM -> "Palm Frond"
        PropVariant.CRYSTAL -> "Crystal Spire"
        PropVariant.ROCK_SPIRE -> "Rock Spire"
        PropVariant.AUTUMN_TREE -> "Autumn Boughs"
        PropVariant.BOULDER -> "Boulder"
    }

    private fun checkWorldInteractions(dt: Float, blend: BiomeBlend) {
        val s = flightController.state
        val magnetRadius = if (save.selectedBird == BirdId.PARROT) 6.8f else 4.5f

        for (chunk in chunkManager.activeChunks.values) {
            val cx = chunk.data.worldX + CHUNK_SIZE * 0.5f
            val cz = chunk.data.worldZ + CHUNK_SIZE * 0.5f
            if (abs(cx - s.x) > CHUNK_SIZE * 0.9f || abs(cz - s.z) > CHUNK_SIZE * 0.9f) continue

            for (col in chunk.data.collectibles) {
                if (col.collected) continue
                val d = hypot3(col.x - s.x, col.y - s.y, col.z - s.z)
                if (d <= magnetRadius) {
                    col.collected = true
                    soundQueue.add(Sound.COLLECT)
                    vfxQueue.add(VfxSpawn(VfxType.BURST, col.x, col.y, col.z, 0xfbbf24, 10, 12f))
                    encounterDir.notifyEvent("collectible")
                    evasionCtrl.addSurgeCharge(4f)

                    when (col.kind) {
                        CollectibleKind.GOLDEN_FEATHER -> {
                            feathersCollected += col.value
                            score += 50f * evasionCtrl.comboMultiplier
                            if (activeChallenge?.objective == "feathers") challengeProgress++
                        }
                        CollectibleKind.RARE_CRYSTAL -> {
                            crystalsCollected += col.value
                            score += 140f * evasionCtrl.comboMultiplier
                            evasionCtrl.addSurgeCharge(10f)
                        }
                        CollectibleKind.ANCIENT_ARTIFACT -> {
                            artifactsCollected += col.value
                            score += 350f
                            evasionCtrl.addSurgeCharge(15f)
                        }
                        CollectibleKind.ENERGY_ORB -> {
                            healthSys.addStamina(col.value.toFloat())
                            score += 65f
                        }
                        CollectibleKind.HEALING_BERRY, CollectibleKind.NECTAR -> {
                            healthSys.heal(col.value.toFloat())
                            score += 60f
                        }
                        CollectibleKind.PROTECTIVE_FEATHER -> {
                            healthSys.addShield(col.value.toFloat())
                            score += 80f
                        }
                        CollectibleKind.HIDDEN_EGG -> {
                            eggsCollected++
                            score += 500f
                            lastBanner = StatusBanner(
                                "Hidden Relic Egg Discovered! +500", "good",
                                System.currentTimeMillis()
                            )
                        }
                    }
                    if (activeChallenge?.objective == "dodges") challengeProgress++
                }
            }

            for (upd in chunk.data.updrafts) {
                val horiz = hypot(upd.x - s.x, upd.z - s.z)
                if (horiz <= upd.radius && s.y >= upd.y && s.y <= upd.y + upd.height) {
                    flightController.applyUpdraft(26f, dt)
                    healthSys.addStamina(14f * dt)
                }
            }
        }
        if (!blend.hasWater) Unit
    }

    private fun awardEvasion(ev: EvasionEvent) {
        score += ev.bonusScore
        healthSys.addStamina(ev.energyRestored)
        lastEvasionBanner = EvasionBanner(ev.rank, ev.bonusScore, System.currentTimeMillis())
        soundQueue.add(Sound.RING_CHAIN)
        triggerHaptic(24)
    }

    // -----------------------------------------------------------------------
    // Finish & telemetry
    // -----------------------------------------------------------------------

    fun finishRun(cause: String) {
        if (status == GameStatus.GAMEOVER) return
        status = GameStatus.GAMEOVER

        val s = flightController.state
        val dist = s.totalDistanceFlown.toInt()
        val finalScore = score.toInt()

        val summary = RunSummary(
            mode = mode,
            birdId = save.selectedBird,
            score = finalScore,
            distance = dist,
            feathersEarned = feathersCollected,
            crystalsEarned = crystalsCollected,
            artifactsEarned = artifactsCollected,
            dodgesCount = evasionCtrl.totalDodges,
            perfectDodgesCount = evasionCtrl.perfectDodges,
            predatorsRepelled = combatMgr.repelledCount,
            bossesDefeated = encounterDir.bossesDefeated,
            biomesVisited = biomesVisited.toList(),
            causeOfEnd = cause,
            newBestScore = finalScore > save.bestScore,
            newBestDistance = dist > save.bestDistance,
            durationSec = runDuration.toInt()
        )

        Progression.recordRunCompletion(
            save, summary, predatorStatsDelta, eggsCollected
        )
        persist()
        soundQueue.add(Sound.GAME_OVER)
        onRunEnded?.invoke(summary)
        refreshTelemetry()
    }

    fun refreshTelemetry() {
        val s = flightController.state
        val dist = s.totalDistanceFlown
        val blend = biomeManager.sampleBiomeAtXZ(s.x, s.z)
        val dayNight = biomeManager.dayNightState()
        val defSpec = combatMgr.spec(combatMgr.defensiveId)
        val offSpec = combatMgr.spec(combatMgr.offensiveId)
        val terrainY = worldGen.sampleTerrainHeight(s.x, s.z)

        val dxFinish = worldGen.finishX() - s.x
        val dzFinish = worldGen.finishZ() - s.z

        val headingDeg = (((-s.heading * 180f / PI.toFloat()) % 360f) + 360f) % 360f
        val finishBearing = (((atan2(dxFinish, -dzFinish) * 180f / PI.toFloat()) % 360f) + 360f) % 360f

        var warning: PredatorWarning? = null
        if (save.settings.gameplay.predatorWarnings) {
            val threatening = predatorAI.predators.firstOrNull {
                it.state == AIState.TELEGRAPH || it.state == AIState.ATTACK ||
                    it.state == AIState.APPROACH
            }
            if (threatening != null) {
                val dx = threatening.x - s.x
                val dy = threatening.y - s.y
                val dz = threatening.z - s.z
                val distP = hypot3(dx, dy, dz)
                val rightX = cos(s.heading)
                val rightZ = -sin(s.heading)
                val relRight = dx * rightX + dz * rightZ
                val prog = when (threatening.state) {
                    AIState.TELEGRAPH ->
                        if (threatening.telegraphDuration <= 0f) 0f
                        else max(0f, min(1f, 1f - threatening.stateTimer / threatening.telegraphDuration))
                    AIState.ATTACK -> 1f
                    else -> 0.25f
                }
                warning = PredatorWarning(
                    true,
                    min(1f, max(-1f, relRight / 25f)),
                    min(1f, max(-1f, dy / 15f)),
                    distP,
                    threatening.spec.name,
                    prog,
                    threatening.pattern,
                    threatening.spec.isBoss
                )
            }
        }

        val boss = predatorAI.predators.firstOrNull { it.spec.isBoss && it.hp > 0f }
        val bossHud = boss?.let { BossHud(it.spec.name, it.hp, it.maxHp, it.bossPhase) }

        val enc = encounterDir.activeEncounter
        val encounterHud = enc?.let {
            EncounterHud(it.kind, it.title, it.subtitle, it.progress, it.target, it.timeRemaining)
        }

        val ch = activeChallenge
        val challengeHud = ch?.let {
            ChallengeHud(it.title, it.objectiveLabel, challengeProgress, it.target, challengeTimer)
        }

        telemetry[0] = HudTelemetry(
            score = score.toInt(),
            distance = dist.toInt(),
            finishDistanceMeters = finishDistanceMeters.toInt(),
            distanceToFinishMeters = hypot(dxFinish, dzFinish).toInt(),
            finishBearingDeg = finishBearing,
            headingDeg = headingDeg,
            altitude = s.y,
            altitudeAgl = s.y - terrainY,
            speedKmh = s.forwardSpeed * 3.6f,
            isLanded = s.isLanded,
            canLand = s.canLand,
            health = healthSys.health,
            maxHealth = healthSys.maxHealth,
            stamina = healthSys.stamina,
            maxStamina = healthSys.maxStamina,
            shield = healthSys.shield,
            maxShield = healthSys.maxShield,
            comboMultiplier = evasionCtrl.comboMultiplier,
            comboTimer = evasionCtrl.comboTimer,
            chainCount = evasionCtrl.chainCount,
            surgeCharge = evasionCtrl.surgeCharge,
            isSkimming = s.isSkimming,
            machBoostTimer = s.machBoostTimer,
            gauntletTimeRemaining = if (mode == GameMode.GAUNTLET) gauntletTimeRemaining else -1f,
            gauntletCheckpoints = gauntletCheckpoints,
            predatorsCleared = predatorsCleared,
            feathersCollected = feathersCollected,
            crystalsCollected = crystalsCollected,
            artifactsCollected = artifactsCollected,
            biomeId = blend.primary.id,
            biomeName = blend.primary.name,
            nextBiomeName = blend.secondary.name,
            biomeProgress = biomeManager.progressInCurrentBiome(dist),
            weather = biomeManager.currentWeather,
            timeOfDayLabel = dayNight.label,
            defensiveCooldown = combatMgr.defensiveCooldown,
            defensiveMaxCooldown = defSpec.cooldownSec,
            defensiveActiveRemaining = combatMgr.defensiveActiveTimer,
            offensiveCooldown = combatMgr.offensiveCooldown,
            offensiveMaxCooldown = offSpec.cooldownSec,
            defensiveAbility = defSpec,
            offensiveAbility = offSpec,
            predatorWarning = warning,
            bossHud = bossHud,
            activeEncounter = encounterHud,
            evasionBanner = lastEvasionBanner,
            statusBanner = lastBanner,
            challengeHud = challengeHud,
            damageFlash = damageFlash,
            isNight = dayNight.isNight
        )
    }

    fun shake(): Float = shakeIntensity

    private fun hypot3(a: Float, b: Float, c: Float) = sqrt(a * a + b * b + c * c)

    private fun distance2D(ax: Float, az: Float, bx: Float, bz: Float) =
        hypot(ax - bx, az - bz)
}

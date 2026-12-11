package com.skybound.wildhorizons.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

// ---------------------------------------------------------------------------
// Versioned persistence, progression economy and player profile.
// ---------------------------------------------------------------------------

class BirdCustomization(
    var primary: Int,
    var secondary: Int,
    var accent: Int,
    var accessoryId: String,
    var trailId: String
)

class SaveData {
    var version = 1
    var feathers = 95
    var crystals = 2
    var artifacts = 0
    var hiddenEggs = 0
    var totalDistance = 0
    var bestScore = 0
    var bestDistance = 0
    var totalFlights = 0
    var selectedBird: BirdId = BirdId.SPARROW
    val unlockedBirds = mutableListOf(BirdId.SPARROW)
    val birdCustomization = LinkedHashMap<BirdId, BirdCustomization>()
    val unlockedAccessories = mutableListOf("none")
    val unlockedTrails = mutableListOf("wind_wisp")
    var equippedDefensive: AbilityId = AbilityId.FEATHER_SHIELD
    var equippedOffensive: AbilityId = AbilityId.SONIC_PULSE
    val unlockedAbilities = mutableListOf(AbilityId.FEATHER_SHIELD, AbilityId.SONIC_PULSE)
    val abilityLevels = LinkedHashMap<AbilityId, Int>()
    val discoveredBiomes = mutableListOf(BiomeId.EMERALD_FOREST)
    val predatorEncounters = LinkedHashMap<PredatorId, IntArray>()
    var missions = initialMissions()
    var achievements = initialAchievements()
    val leaderboard = ArrayList<LeaderboardEntry>()
    var completedChallenges = ArrayList<String>()
    var settings = GameSettings()

    fun customizationFor(birdId: BirdId): BirdCustomization {
        return birdCustomization.getOrPut(birdId) {
            val spec = Catalog.bird(birdId)
            BirdCustomization(
                spec.primary, spec.secondary, spec.accent, "none", "wind_wisp"
            )
        }
    }
}

object SaveStore {

    private const val PREFS = "skybound_wild_horizons"
    private const val KEY = "save_v1"

    fun freshSave(): SaveData {
        val save = SaveData()
        for (b in Catalog.BIRDS) {
            save.birdCustomization[b.id] = BirdCustomization(
                b.primary, b.secondary, b.accent, "none", "wind_wisp"
            )
        }
        save.abilityLevels[AbilityId.FEATHER_SHIELD] = 1
        save.abilityLevels[AbilityId.SONIC_PULSE] = 1
        val now = System.currentTimeMillis()
        save.leaderboard.add(
            LeaderboardEntry("seed_1", "Kestrel Aria", BirdId.EAGLE, GameMode.ENDLESS,
                4820, 1940, BiomeId.TROPICAL_ISLANDS, now - 3 * 86400000L)
        )
        save.leaderboard.add(
            LeaderboardEntry("seed_2", "Zephyr Kai", BirdId.HUMMINGBIRD, GameMode.ADVENTURE,
                3250, 1320, BiomeId.DESERT_CANYON, now - 2 * 86400000L)
        )
        save.leaderboard.add(
            LeaderboardEntry("seed_3", "Frostwing Rin", BirdId.OWL, GameMode.ENDLESS,
                2140, 880, BiomeId.FROZEN_HIGHLANDS, now - 86400000L)
        )
        return save
    }

    fun load(context: Context): SaveData {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY, null) ?: return freshSave()
        return try {
            fromJson(JSONObject(raw))
        } catch (t: Throwable) {
            freshSave()
        }
    }

    fun save(context: Context, data: SaveData) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, toJson(data).toString()).apply()
        } catch (_: Throwable) {
        }
    }

    fun resetAll(context: Context): SaveData {
        val fresh = freshSave()
        save(context, fresh)
        return fresh
    }

    // -----------------------------------------------------------------------
    // JSON (native SharedPreferences store, same shape as the web save)
    // -----------------------------------------------------------------------

    fun toJson(save: SaveData): JSONObject {
        val o = JSONObject()
        o.put("version", save.version)
        o.put("feathers", save.feathers)
        o.put("crystals", save.crystals)
        o.put("artifacts", save.artifacts)
        o.put("hiddenEggs", save.hiddenEggs)
        o.put("totalDistance", save.totalDistance)
        o.put("bestScore", save.bestScore)
        o.put("bestDistance", save.bestDistance)
        o.put("totalFlights", save.totalFlights)
        o.put("selectedBird", save.selectedBird.name)
        o.put("unlockedBirds", JSONArray(save.unlockedBirds.map { it.name }))
        o.put("unlockedAccessories", JSONArray(save.unlockedAccessories))
        o.put("unlockedTrails", JSONArray(save.unlockedTrails))
        o.put("equippedDefensive", save.equippedDefensive.name)
        o.put("equippedOffensive", save.equippedOffensive.name)
        o.put("unlockedAbilities", JSONArray(save.unlockedAbilities.map { it.name }))
        o.put("discoveredBiomes", JSONArray(save.discoveredBiomes.map { it.name }))
        o.put("completedChallenges", JSONArray(save.completedChallenges))

        val levels = JSONObject()
        for ((id, lvl) in save.abilityLevels) levels.put(id.name, lvl)
        o.put("abilityLevels", levels)

        val customs = JSONObject()
        for ((id, c) in save.birdCustomization) {
            customs.put(id.name, JSONObject().apply {
                put("primary", c.primary)
                put("secondary", c.secondary)
                put("accent", c.accent)
                put("accessoryId", c.accessoryId)
                put("trailId", c.trailId)
            })
        }
        o.put("birdCustomization", customs)

        val preds = JSONObject()
        for ((id, stats) in save.predatorEncounters) {
            preds.put(id.name, JSONObject().apply {
                put("seen", stats[0]); put("defeated", stats[1]); put("dodged", stats[2])
            })
        }
        o.put("predatorEncounters", preds)

        o.put("missions", JSONArray().apply {
            for (m in save.missions) put(JSONObject().apply {
                put("id", m.id); put("progress", m.progress); put("claimed", m.claimed)
            })
        })
        o.put("achievements", JSONArray().apply {
            for (a in save.achievements) put(JSONObject().apply {
                put("id", a.id); put("unlocked", a.unlocked); put("unlockedAt", a.unlockedAt)
            })
        })
        o.put("leaderboard", JSONArray().apply {
            for (e in save.leaderboard) put(JSONObject().apply {
                put("id", e.id); put("pilot", e.pilot); put("bird", e.birdId.name)
                put("mode", e.mode.key); put("score", e.score); put("distance", e.distance)
                put("biome", e.biome.name); put("timestamp", e.timestamp)
            })
        })

        val s = save.settings
        o.put("settings", JSONObject().apply {
            put("language", s.language.name)
            put("graphics", JSONObject().apply {
                put("quality", s.graphics.quality.name)
                put("resolutionScale", s.graphics.resolutionScale.toDouble())
                put("viewDistance", s.graphics.viewDistance)
                put("shadowQuality", s.graphics.shadowQuality)
                put("vegetationDensity", s.graphics.vegetationDensity.toDouble())
                put("effectsQuality", s.graphics.effectsQuality)
                put("antiAliasing", s.graphics.antiAliasing)
                put("ambientOcclusion", s.graphics.ambientOcclusion)
                put("motionBlur", s.graphics.motionBlur)
                put("fpsLimit", s.graphics.fpsLimit)
            })
            put("gameplay", JSONObject().apply {
                put("difficulty", s.gameplay.difficulty.name)
                put("flightSensitivity", s.gameplay.flightSensitivity.toDouble())
                put("cameraSensitivity", s.gameplay.cameraSensitivity.toDouble())
                put("autoLevelAssist", s.gameplay.autoLevelAssist)
                put("aimAssist", s.gameplay.aimAssist)
                put("predatorWarnings", s.gameplay.predatorWarnings)
                put("tutorialHints", s.gameplay.tutorialHints)
            })
            put("controls", JSONObject().apply {
                put("leftHanded", s.controls.leftHanded)
                put("buttonSize", s.controls.buttonSize.toDouble())
                put("buttonVerticalOffset", s.controls.buttonVerticalOffset.toDouble())
                put("swipeSensitivity", s.controls.swipeSensitivity.toDouble())
                put("hapticIntensity", s.controls.hapticIntensity.toDouble())
            })
            put("audio", JSONObject().apply {
                put("master", s.audio.master.toDouble())
                put("music", s.audio.music.toDouble())
                put("environment", s.audio.environment.toDouble())
                put("bird", s.audio.bird.toDouble())
                put("predator", s.audio.predator.toDouble())
                put("ui", s.audio.ui.toDouble())
                put("muted", s.audio.muted)
            })
            put("accessibility", JSONObject().apply {
                put("colorblindIndicators", s.accessibility.colorblindIndicators)
                put("textScale", s.accessibility.textScale.toDouble())
                put("reducedMotion", s.accessibility.reducedMotion)
                put("cameraShake", s.accessibility.cameraShake)
                put("visualAudioWarnings", s.accessibility.visualAudioWarnings)
                put("simplifiedControls", s.accessibility.simplifiedControls)
            })
        })
        return o
    }

    fun fromJson(o: JSONObject): SaveData {
        val save = freshSave()
        save.feathers = o.optInt("feathers", save.feathers)
        save.crystals = o.optInt("crystals", save.crystals)
        save.artifacts = o.optInt("artifacts", 0)
        save.hiddenEggs = o.optInt("hiddenEggs", 0)
        save.totalDistance = o.optInt("totalDistance", 0)
        save.bestScore = o.optInt("bestScore", 0)
        save.bestDistance = o.optInt("bestDistance", 0)
        save.totalFlights = o.optInt("totalFlights", 0)

        o.optString("selectedBird").let { id ->
            BirdId.values().firstOrNull { it.name == id }?.let { save.selectedBird = it }
        }

        readEnums(o.optJSONArray("unlockedBirds"), BirdId.values()) { list ->
            if (list.isNotEmpty()) {
                save.unlockedBirds.clear()
                save.unlockedBirds.addAll(list)
            }
        }
        readEnums(o.optJSONArray("discoveredBiomes"), BiomeId.values()) { list ->
            if (list.isNotEmpty()) {
                save.discoveredBiomes.clear()
                save.discoveredBiomes.addAll(list)
            }
        }
        readEnums(o.optJSONArray("unlockedAbilities"), AbilityId.values()) { list ->
            if (list.isNotEmpty()) {
                save.unlockedAbilities.clear()
                save.unlockedAbilities.addAll(list)
            }
        }
        o.optString("equippedDefensive").let { id ->
            AbilityId.values().firstOrNull { it.name == id }?.let { save.equippedDefensive = it }
        }
        o.optString("equippedOffensive").let { id ->
            AbilityId.values().firstOrNull { it.name == id }?.let { save.equippedOffensive = it }
        }
        o.optJSONArray("unlockedAccessories")?.let { arr ->
            for (i in 0 until arr.length()) save.unlockedAccessories.add(arr.optString(i))
        }
        o.optJSONArray("unlockedTrails")?.let { arr ->
            for (i in 0 until arr.length()) save.unlockedTrails.add(arr.optString(i))
        }
        o.optJSONArray("completedChallenges")?.let { arr ->
            for (i in 0 until arr.length()) save.completedChallenges.add(arr.optString(i))
        }

        o.optJSONObject("abilityLevels")?.let { levels ->
            for (key in levels.keys()) {
                AbilityId.values().firstOrNull { it.name == key }?.let {
                    save.abilityLevels[it] = levels.optInt(key, 1)
                }
            }
        }

        o.optJSONObject("birdCustomization")?.let { customs ->
            for (key in customs.keys()) {
                val id = BirdId.values().firstOrNull { it.name == key } ?: continue
                val c = customs.optJSONObject(key) ?: continue
                val fallback = save.customizationFor(id)
                save.birdCustomization[id] = BirdCustomization(
                    c.optInt("primary", fallback.primary),
                    c.optInt("secondary", fallback.secondary),
                    c.optInt("accent", fallback.accent),
                    c.optString("accessoryId", fallback.accessoryId),
                    c.optString("trailId", fallback.trailId)
                )
            }
        }

        o.optJSONObject("predatorEncounters")?.let { preds ->
            for (key in preds.keys()) {
                val id = PredatorId.values().firstOrNull { it.name == key } ?: continue
                val stats = preds.optJSONObject(key) ?: continue
                save.predatorEncounters[id] = intArrayOf(
                    stats.optInt("seen", 0), stats.optInt("defeated", 0), stats.optInt("dodged", 0)
                )
            }
        }

        o.optJSONArray("missions")?.let { arr ->
            for (i in 0 until arr.length()) {
                val m = arr.optJSONObject(i) ?: continue
                val target = save.missions.firstOrNull { it.id == m.optString("id") } ?: continue
                target.progress = m.optInt("progress", target.progress)
                target.claimed = m.optBoolean("claimed", target.claimed)
            }
        }

        o.optJSONArray("achievements")?.let { arr ->
            for (i in 0 until arr.length()) {
                val a = arr.optJSONObject(i) ?: continue
                val target = save.achievements.firstOrNull { it.id == a.optString("id") } ?: continue
                target.unlocked = a.optBoolean("unlocked", false)
                target.unlockedAt = a.optLong("unlockedAt", 0L)
            }
        }

        o.optJSONArray("leaderboard")?.let { arr ->
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                val bird = BirdId.values().firstOrNull { it.name == e.optString("bird") }
                    ?: BirdId.SPARROW
                val mode = GameMode.values().firstOrNull { it.key == e.optString("mode") }
                    ?: GameMode.ENDLESS
                val biome = BiomeId.values().firstOrNull { it.name == e.optString("biome") }
                    ?: BiomeId.EMERALD_FOREST
                save.leaderboard.add(
                    LeaderboardEntry(
                        e.optString("id"), e.optString("pilot"), bird, mode,
                        e.optInt("score"), e.optInt("distance"), biome, e.optLong("timestamp")
                    )
                )
            }
            save.leaderboard.sortByDescending { it.score }
        }

        o.optJSONObject("settings")?.let { s ->
            val st = save.settings
            Language.values().firstOrNull { it.name == s.optString("language") }?.let {
                st.language = it
            }
            s.optJSONObject("graphics")?.let { g ->
                GraphicsQuality.values().firstOrNull { it.name == g.optString("quality") }?.let {
                    st.graphics.quality = it
                }
                st.graphics.resolutionScale = g.optDouble("resolutionScale", 1.0).toFloat()
                st.graphics.viewDistance = g.optInt("viewDistance", 4)
                st.graphics.shadowQuality = g.optString("shadowQuality", "soft")
                st.graphics.vegetationDensity =
                    g.optDouble("vegetationDensity", 0.9).toFloat()
                st.graphics.effectsQuality = g.optString("effectsQuality", "high")
                st.graphics.antiAliasing = g.optBoolean("antiAliasing", true)
                st.graphics.ambientOcclusion = g.optBoolean("ambientOcclusion", true)
                st.graphics.motionBlur = g.optBoolean("motionBlur", false)
                st.graphics.fpsLimit = g.optInt("fpsLimit", 60)
            }
            s.optJSONObject("gameplay")?.let { g ->
                Difficulty.values().firstOrNull { it.name == g.optString("difficulty") }?.let {
                    st.gameplay.difficulty = it
                }
                st.gameplay.flightSensitivity =
                    g.optDouble("flightSensitivity", 1.0).toFloat()
                st.gameplay.cameraSensitivity =
                    g.optDouble("cameraSensitivity", 1.0).toFloat()
                st.gameplay.autoLevelAssist = g.optBoolean("autoLevelAssist", true)
                st.gameplay.aimAssist = g.optBoolean("aimAssist", true)
                st.gameplay.predatorWarnings = g.optBoolean("predatorWarnings", true)
                st.gameplay.tutorialHints = g.optBoolean("tutorialHints", true)
            }
            s.optJSONObject("controls")?.let { c ->
                st.controls.leftHanded = c.optBoolean("leftHanded", false)
                st.controls.buttonSize = c.optDouble("buttonSize", 1.0).toFloat()
                st.controls.buttonVerticalOffset =
                    c.optDouble("buttonVerticalOffset", 0.0).toFloat()
                st.controls.swipeSensitivity = c.optDouble("swipeSensitivity", 1.0).toFloat()
                st.controls.hapticIntensity = c.optDouble("hapticIntensity", 0.7).toFloat()
            }
            s.optJSONObject("audio")?.let { a ->
                st.audio.master = a.optDouble("master", 0.85).toFloat()
                st.audio.music = a.optDouble("music", 0.65).toFloat()
                st.audio.environment = a.optDouble("environment", 0.75).toFloat()
                st.audio.bird = a.optDouble("bird", 0.85).toFloat()
                st.audio.predator = a.optDouble("predator", 0.9).toFloat()
                st.audio.ui = a.optDouble("ui", 0.7).toFloat()
                st.audio.muted = a.optBoolean("muted", false)
            }
            s.optJSONObject("accessibility")?.let { a ->
                st.accessibility.colorblindIndicators =
                    a.optBoolean("colorblindIndicators", false)
                st.accessibility.textScale = a.optDouble("textScale", 1.0).toFloat()
                st.accessibility.reducedMotion = a.optBoolean("reducedMotion", false)
                st.accessibility.cameraShake = a.optBoolean("cameraShake", true)
                st.accessibility.visualAudioWarnings =
                    a.optBoolean("visualAudioWarnings", false)
                st.accessibility.simplifiedControls =
                    a.optBoolean("simplifiedControls", false)
            }
        }

        return save
    }

    private fun <T> readEnums(arr: JSONArray?, values: Array<T>, consume: (List<T>) -> Unit) where T : Enum<T> {
        if (arr == null) return
        val out = ArrayList<T>()
        for (i in 0 until arr.length()) {
            val name = arr.optString(i)
            values.firstOrNull { it.name == name }?.let { out.add(it) }
        }
        consume(out)
    }
}

// ---------------------------------------------------------------------------
// Store, unlocks and run completion
// ---------------------------------------------------------------------------

object Progression {

    class Result(val ok: Boolean, val message: String)

    fun unlockOrSelectBird(save: SaveData, birdId: BirdId): Result {
        val spec = Catalog.bird(birdId)
        if (save.unlockedBirds.contains(birdId)) {
            save.selectedBird = birdId
            return Result(true, "${spec.name} selected for flight.")
        }
        if (save.feathers < spec.unlockCostFeathers || save.crystals < spec.unlockCostCrystals) {
            return Result(
                false,
                "Requires ${spec.unlockCostFeathers} Feathers & ${spec.unlockCostCrystals} Crystals."
            )
        }
        save.feathers -= spec.unlockCostFeathers
        save.crystals -= spec.unlockCostCrystals
        save.unlockedBirds.add(birdId)
        save.selectedBird = birdId
        evaluateAchievements(save)
        return Result(true, "Unlocked ${spec.name}!")
    }

    fun unlockOrUpgradeAbility(save: SaveData, abilityId: AbilityId): Result {
        val spec = Catalog.ability(abilityId)
        if (!save.unlockedAbilities.contains(abilityId)) {
            if (save.feathers < spec.unlockCostFeathers) {
                return Result(false, "Need ${spec.unlockCostFeathers} Golden Feathers.")
            }
            save.feathers -= spec.unlockCostFeathers
            save.unlockedAbilities.add(abilityId)
            save.abilityLevels[abilityId] = 1
            if (spec.defensive) save.equippedDefensive = abilityId
            else save.equippedOffensive = abilityId
            return Result(true, "${spec.name} unlocked and equipped!")
        }

        val level = save.abilityLevels[abilityId] ?: 1
        if (level >= 5) return Result(false, "${spec.name} is already at Max Level 5.")
        val cost = (spec.upgradeBaseCost * Math.pow(1.45, (level - 1).toDouble())).toInt()
        if (save.feathers < cost) return Result(false, "Upgrade requires $cost Golden Feathers.")
        save.feathers -= cost
        save.abilityLevels[abilityId] = level + 1
        return Result(true, "${spec.name} upgraded to Level ${level + 1}!")
    }

    fun equipAbility(save: SaveData, abilityId: AbilityId) {
        val spec = Catalog.ability(abilityId)
        if (!save.unlockedAbilities.contains(abilityId)) return
        if (spec.defensive) save.equippedDefensive = abilityId
        else save.equippedOffensive = abilityId
    }

    fun unlockOrEquipAccessory(save: SaveData, birdId: BirdId, accessoryId: String): Result {
        val spec = Catalog.accessory(accessoryId)
        if (!save.unlockedAccessories.contains(accessoryId)) {
            if (save.feathers < spec.costFeathers) {
                return Result(false, "Need ${spec.costFeathers} Golden Feathers.")
            }
            save.feathers -= spec.costFeathers
            save.unlockedAccessories.add(accessoryId)
        }
        save.customizationFor(birdId).accessoryId = accessoryId
        return Result(true, "Equipped ${spec.name}")
    }

    fun unlockOrEquipTrail(save: SaveData, birdId: BirdId, trailId: String): Result {
        val spec = Catalog.trail(trailId)
        if (!save.unlockedTrails.contains(trailId)) {
            if (save.feathers < spec.costFeathers) {
                return Result(false, "Need ${spec.costFeathers} Golden Feathers.")
            }
            save.feathers -= spec.costFeathers
            save.unlockedTrails.add(trailId)
        }
        save.customizationFor(birdId).trailId = trailId
        return Result(true, "Equipped ${spec.name}")
    }

    fun claimMission(save: SaveData, missionId: String): Boolean {
        val mission = save.missions.firstOrNull { it.id == missionId } ?: return false
        if (mission.claimed || mission.progress < mission.target) return false
        save.feathers += mission.rewardFeathers
        save.crystals += mission.rewardCrystals
        mission.claimed = true
        return true
    }

    fun recordRunCompletion(
        save: SaveData,
        summary: RunSummary,
        predatorStatsDelta: Map<PredatorId, IntArray>,
        eggsEarned: Int
    ) {
        val discovered = LinkedHashSet(save.discoveredBiomes)
        discovered.addAll(summary.biomesVisited)
        save.discoveredBiomes.clear()
        save.discoveredBiomes.addAll(discovered)

        for ((pid, delta) in predatorStatsDelta) {
            val prev = save.predatorEncounters[pid] ?: intArrayOf(0, 0, 0)
            save.predatorEncounters[pid] = intArrayOf(
                prev[0] + delta[0], prev[1] + delta[1], prev[2] + delta[2]
            )
        }

        for (m in save.missions) {
            val add = when (m.kind) {
                MissionKind.DISTANCE -> summary.distance
                MissionKind.FEATHERS -> summary.feathersEarned
                MissionKind.DODGES -> summary.dodgesCount
                MissionKind.PREDATORS_REPELLED -> summary.predatorsRepelled
                MissionKind.BOSSES -> summary.bossesDefeated
                MissionKind.BIOMES -> {
                    m.progress = minInt(m.target, save.discoveredBiomes.size)
                    continue
                }
            }
            m.progress = minInt(m.target, m.progress + add)
        }

        if (summary.score > 0) {
            save.leaderboard.add(
                LeaderboardEntry(
                    "run_${System.currentTimeMillis()}", "You", summary.birdId, summary.mode,
                    summary.score, summary.distance,
                    summary.biomesVisited.lastOrNull() ?: BiomeId.EMERALD_FOREST,
                    System.currentTimeMillis()
                )
            )
            save.leaderboard.sortByDescending { it.score }
            while (save.leaderboard.size > 12) save.leaderboard.removeAt(save.leaderboard.size - 1)
        }

        save.feathers += summary.feathersEarned
        save.crystals += summary.crystalsEarned
        save.artifacts += summary.artifactsEarned
        save.hiddenEggs += eggsEarned
        save.totalDistance += summary.distance
        save.bestScore = maxOf(save.bestScore, summary.score)
        save.bestDistance = maxOf(save.bestDistance, summary.distance)
        save.totalFlights += 1

        evaluateAchievements(save, summary)
    }

    fun evaluateAchievements(save: SaveData, summary: RunSummary? = null) {
        fun unlock(id: String) {
            val target = save.achievements.firstOrNull { it.id == id } ?: return
            if (!target.unlocked) {
                target.unlocked = true
                target.unlockedAt = System.currentTimeMillis()
                save.feathers += target.rewardFeathers
            }
        }
        if (save.totalFlights >= 1) unlock("ach_maiden_flight")
        if (summary != null && summary.perfectDodgesCount > 0) unlock("ach_perfect_dodge")
        if (save.discoveredBiomes.size >= 3) unlock("ach_three_biomes")
        if (save.bestScore >= 5000) unlock("ach_five_k")
        if (save.unlockedBirds.size >= 3) unlock("ach_flock_collector")
        if (summary != null && summary.bossesDefeated > 0) unlock("ach_boss_victor")
    }

    private fun minInt(a: Int, b: Int) = if (a < b) a else b
}

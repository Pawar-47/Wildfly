package com.skybound.wildhorizons.core

// Data model & catalogs — native Kotlin port.

enum class GameMode(val key: String) {
    ENDLESS("endless"), GAUNTLET("gauntlet"), HUNT("hunt"), ZEN("zen"), ADVENTURE("adventure"), CHALLENGE("challenge");
    val label: String get() = when (this) {
        ENDLESS -> "Endless Flight"; GAUNTLET -> "Sky Gauntlet"; HUNT -> "Apex Hunt"
        ZEN -> "Zen Soar"; ADVENTURE -> "Adventure"; CHALLENGE -> "Challenges"
    }
}

val MODE_FINISH_METERS = mapOf(
    GameMode.ENDLESS to 5000f, GameMode.GAUNTLET to 3000f, GameMode.HUNT to 4000f,
    GameMode.ZEN to 5000f, GameMode.ADVENTURE to 3500f, GameMode.CHALLENGE to 1000f
)

enum class BirdId { SPARROW, HUMMINGBIRD, EAGLE, OWL, PARROT, PHOENIX }
enum class BiomeId {
    EMERALD_FOREST, FROZEN_HIGHLANDS, DESERT_CANYON, TROPICAL_ISLANDS,
    AUTUMN_VALLEY, VOLCANIC_LANDS, SKY_KINGDOM
}
enum class Weather { CLEAR, RAIN, SNOW, SANDSTORM, EMBERS, WIND_GUSTS }
enum class PredatorId {
    HAWK, FALCON, EAGLE_PREDATOR, OWL_PREDATOR, RAVEN, GIANT_BAT,
    MOUNTAIN_KING, NIGHT_STALKER, RAVEN_SWARM
}
enum class AIState { PATROL, DETECT, APPROACH, TELEGRAPH, ATTACK, REPOSITION, RETREAT }
enum class Pattern { DIVE, SIDE_INTERCEPT, REAR_PURSUIT, FAKE_FEINT, AMBUSH, GROUP_SWARM, MULTI_STAGE }
enum class AbilityId {
    FEATHER_SHIELD, TURBO_WINGS, SMOKE_BURST, PHANTOM_DECOY, GUARDIAN_AURA,
    SONIC_PULSE, WIND_BLAST, FEATHER_DART, ELECTRIC_BURST, PHOENIX_BURST, COMPANION_ASSIST
}
enum class CollectibleKind {
    GOLDEN_FEATHER, RARE_CRYSTAL, ANCIENT_ARTIFACT, ENERGY_ORB,
    HIDDEN_EGG, HEALING_BERRY, NECTAR, PROTECTIVE_FEATHER
}
enum class EncounterKind {
    PREDATOR_HUNT, ESCAPE_CHALLENGE, FLOCK_PROTECTION, PREDATOR_SHOWDOWN,
    NEST_RESCUE, HIDDEN_CAVE, RARE_TREASURE
}
enum class EvasionRank(val label: String) {
    STANDARD("Standard Dodge"), PERFECT("Perfect Dodge"), MASTER("Master Evasion")
}
enum class GraphicsQuality { LOW, MEDIUM, HIGH, ULTRA }
enum class Difficulty { CASUAL, BALANCED, FIERCE }
enum class Language { EN, ES, FR, JA }

data class BirdSpec(
    val id: BirdId, val name: String, val title: String, val description: String,
    val unlockCostFeathers: Int, val unlockCostCrystals: Int,
    val baseSpeed: Float, val agility: Float, val liftPower: Float,
    val maxHealth: Float, val maxStamina: Float, val signatureBonus: String,
    val primary: Int, val secondary: Int, val accent: Int,
    val wingspanScale: Float, val bodyLengthScale: Float
)

data class BiomeSpec(
    val id: BiomeId, val name: String, val subtitle: String, val description: String,
    val skyTop: Int, val skyHorizon: Int, val fog: Int, val fogDensity: Float, val sun: Int,
    val groundPrimary: Int, val groundSecondary: Int, val rock: Int, val foliage: Int, val water: Int,
    val hasWater: Boolean, val waterLevel: Float, val amplitude: Float, val frequency: Float,
    val ridgeSharpness: Float, val weatherPool: List<Weather>, val predators: List<PredatorId>,
    val hazardNote: String, val musicMood: String, val unlockDistance: Int
)

data class AbilitySpec(
    val id: AbilityId, val defensive: Boolean, val name: String, val description: String,
    val cooldownSec: Float, val staminaCost: Float, val durationSec: Float, val basePower: Float,
    val unlockCostFeathers: Int, val upgradeBaseCost: Int, val color: Int
)

data class PredatorSpec(
    val id: PredatorId, val name: String, val isBoss: Boolean, val habitat: List<BiomeId>,
    val description: String, val strengths: String, val weaknesses: String,
    val baseSpeed: Float, val telegraphSec: Float, val damage: Float, val maxHp: Float,
    val scoreReward: Int, val primary: Int, val accent: Int, val scale: Float, val patterns: List<Pattern>
)

data class AccessorySpec(val id: String, val name: String, val slot: String, val costFeathers: Int, val color: Int, val description: String)
data class TrailSpec(val id: String, val name: String, val costFeathers: Int, val color: Int, val secondary: Int, val description: String)
data class ChallengeCourse(
    val id: String, val title: String, val biomeId: BiomeId, val objectiveLabel: String,
    val objective: String, val target: Int, val timeLimitSec: Float,
    val rewardFeathers: Int, val rewardCrystals: Int, val description: String
)

object Catalog {
    val BIRDS: List<BirdSpec> = listOf(
        BirdSpec(BirdId.SPARROW, "Crested Sparrow", "Agile Canyon Hopper", "Nimble starter songbird.", 0, 0, 38f, 1.05f, 1.0f, 100f, 100f, "+15% Stamina recovery", 0xc97b42, 0xf3e5d0, 0x2d3748, 1.0f, 1.0f),
        BirdSpec(BirdId.HUMMINGBIRD, "Emerald Hummingbird", "Iridescent Dart", "Hyper-maneuverable flyer.", 120, 0, 41f, 1.35f, 1.18f, 85f, 125f, "Extended Perfect Dodge", 0x10b981, 0x06b6d4, 0xfacc15, 0.82f, 0.85f),
        BirdSpec(BirdId.EAGLE, "Golden Sky Eagle", "Apex Soarer", "Heavy wingspan for high glides.", 280, 4, 43f, 0.92f, 1.05f, 135f, 110f, "+25% Offensive impact", 0x784824, 0xf8fafc, 0xf59e0b, 1.35f, 1.2f),
        BirdSpec(BirdId.OWL, "Frost Veil Owl", "Silent Night Watcher", "Quiet plumage, stable dives.", 420, 8, 39f, 1.12f, 1.08f, 115f, 115f, "Predators detect later", 0xcbd5e1, 0x475569, 0xfbbf24, 1.18f, 1.05f),
        BirdSpec(BirdId.PARROT, "Suncrest Macaw", "Tropical Stormrider", "Collectible magnetism.", 550, 12, 42f, 1.18f, 1.06f, 110f, 120f, "+30% Collectible radius", 0xef4444, 0x3b82f6, 0xfacc15, 1.12f, 1.08f),
        BirdSpec(BirdId.PHOENIX, "Solaris Phoenix", "Mythic Ember Sovereign", "Blazing trails and high speed.", 950, 24, 46f, 1.22f, 1.15f, 145f, 135f, "Ember shield & +20% scores", 0xf97316, 0xfde047, 0xdc2626, 1.3f, 1.22f)
    )

    val BIOMES: List<BiomeSpec> = listOf(
        BiomeSpec(BiomeId.EMERALD_FOREST, "Emerald Forest", "Sun-dappled canopy", "Lush valleys and rivers.", 0x265c96, 0x9ec9e2, 0xa6cede, 0.0014f, 0xfff3d6, 0x2f5936, 0x4b7040, 0x5c6266, 0x264f30, 0x1b5c73, true, -4.5f, 21f, 0.011f, 1.18f, listOf(Weather.CLEAR, Weather.WIND_GUSTS, Weather.RAIN), listOf(PredatorId.HAWK, PredatorId.RAVEN), "Canopy gusts", "serene", 0),
        BiomeSpec(BiomeId.FROZEN_HIGHLANDS, "Frozen Highlands", "Glacial peaks", "Snow ridges and ice fjords.", 0x274d7a, 0xc2d8eb, 0xc8dceb, 0.0015f, 0xf4f7fc, 0xd9e4ef, 0x9ab2c7, 0x4b5866, 0x284d42, 0x2b6280, true, -6.0f, 30f, 0.013f, 1.45f, listOf(Weather.SNOW, Weather.CLEAR, Weather.WIND_GUSTS), listOf(PredatorId.EAGLE_PREDATOR, PredatorId.OWL_PREDATOR), "Ice arches", "icy", 450),
        BiomeSpec(BiomeId.DESERT_CANYON, "Desert Canyon", "Sandstone mesas", "Terracotta ridges and thermals.", 0x2f6496, 0xe6c8a1, 0xe0c19b, 0.0015f, 0xffe5b8, 0xb87648, 0x995331, 0x7d3c25, 0x4d6b3b, 0x2a6f82, false, -12f, 27f, 0.012f, 1.35f, listOf(Weather.CLEAR, Weather.SANDSTORM, Weather.WIND_GUSTS), listOf(PredatorId.FALCON, PredatorId.HAWK), "Falcon intercepts", "canyon", 950),
        BiomeSpec(BiomeId.TROPICAL_ISLANDS, "Tropical Islands", "Turquoise lagoons", "Palm sea stacks.", 0x2269a6, 0xa6dbe6, 0xacdce6, 0.0013f, 0xfff6e0, 0xd6c494, 0x3b7844, 0x5c635c, 0x28693b, 0x176f7d, true, -1.8f, 23f, 0.014f, 1.25f, listOf(Weather.CLEAR, Weather.RAIN), listOf(PredatorId.FALCON, PredatorId.RAVEN), "Sea-stack tunnels", "tropical", 1500),
        BiomeSpec(BiomeId.AUTUMN_VALLEY, "Autumn Valley", "Amber woodlands", "Crimson and ochre groves.", 0x365582, 0xe3ba91, 0xdfb78e, 0.0014f, 0xffd9a3, 0xa16935, 0x677539, 0x61554d, 0xa84824, 0x296378, true, -4.2f, 20f, 0.011f, 1.15f, listOf(Weather.CLEAR, Weather.WIND_GUSTS, Weather.RAIN), listOf(PredatorId.OWL_PREDATOR, PredatorId.HAWK, PredatorId.RAVEN), "Raven flocks", "warm", 2100),
        BiomeSpec(BiomeId.VOLCANIC_LANDS, "Volcanic Lands", "Basalt calderas", "Magma fissures and ash.", 0x261a21, 0x823e2c, 0x733527, 0.0018f, 0xffa66b, 0x30292b, 0x4f3028, 0x1e1a1c, 0x8c3c22, 0xd94616, true, -5.5f, 32f, 0.013f, 1.55f, listOf(Weather.EMBERS, Weather.WIND_GUSTS, Weather.CLEAR), listOf(PredatorId.GIANT_BAT, PredatorId.FALCON, PredatorId.EAGLE_PREDATOR), "Magma rivers", "intense", 2700),
        BiomeSpec(BiomeId.SKY_KINGDOM, "Sky Kingdom", "Floating sanctuaries", "Cloud islands and windways.", 0x23447d, 0xb3d6f0, 0xb8d9f0, 0.0012f, 0xfff5db, 0xc2d6ce, 0x6b9e93, 0xc9d3de, 0x3b8078, 0x3d8ca1, false, -16f, 26f, 0.012f, 1.3f, listOf(Weather.CLEAR, Weather.WIND_GUSTS), listOf(PredatorId.EAGLE_PREDATOR, PredatorId.FALCON, PredatorId.OWL_PREDATOR), "Floating monoliths", "ethereal", 3300)
    )

    val ABILITIES: List<AbilitySpec> = listOf(
        AbilitySpec(AbilityId.FEATHER_SHIELD, true, "Feather Shield", "Absorbs predator strikes.", 12f, 18f, 5.5f, 55f, 0, 80, 0x38bdf8),
        AbilitySpec(AbilityId.TURBO_WINGS, true, "Turbo Wings", "Speed surge and lock break.", 10f, 22f, 3.5f, 1.45f, 90, 90, 0xf59e0b),
        AbilitySpec(AbilityId.SMOKE_BURST, true, "Cloud Smoke Burst", "Confuses pursuers.", 13f, 16f, 4f, 1f, 150, 100, 0xcbd5e1),
        AbilitySpec(AbilityId.PHANTOM_DECOY, true, "Phantom Decoy", "Lures dives away.", 14f, 20f, 4.5f, 1f, 240, 120, 0xa78bfa),
        AbilitySpec(AbilityId.GUARDIAN_AURA, true, "Guardian Aura", "Heals and deflects.", 18f, 25f, 5f, 28f, 340, 140, 0x34d399),
        AbilitySpec(AbilityId.SONIC_PULSE, false, "Sonic Pulse", "Stuns nearby predators.", 7f, 15f, 0.8f, 38f, 0, 75, 0x22d3ee),
        AbilitySpec(AbilityId.WIND_BLAST, false, "Gale Wind Blast", "Knocks predators off-course.", 6.5f, 16f, 1f, 46f, 110, 90, 0x60a5fa),
        AbilitySpec(AbilityId.FEATHER_DART, false, "Quill Volley", "Homing feather darts.", 5.5f, 14f, 1.4f, 52f, 180, 110, 0xfbbf24),
        AbilitySpec(AbilityId.ELECTRIC_BURST, false, "Storm Static Burst", "Chains through swarms.", 9f, 20f, 1.1f, 64f, 280, 130, 0x818cf8),
        AbilitySpec(AbilityId.PHOENIX_BURST, false, "Solar Flare Nova", "Heavy boss damage.", 12f, 24f, 1.4f, 88f, 420, 160, 0xfb7185),
        AbilitySpec(AbilityId.COMPANION_ASSIST, false, "Wingmate Assist", "Allied falcon guard.", 15f, 22f, 8f, 34f, 360, 150, 0x4ade80)
    )

    val PREDATORS: List<PredatorSpec> = listOf(
        PredatorSpec(PredatorId.HAWK, "Red-Tail Skyhawk", false, listOf(BiomeId.EMERALD_FOREST, BiomeId.DESERT_CANYON, BiomeId.AUTUMN_VALLEY), "Diving hunter.", "Accurate dives.", "Lateral dodges.", 46f, 1.15f, 20f, 60f, 150, 0x6e4327, 0xc27d42, 1.25f, listOf(Pattern.DIVE, Pattern.REAR_PURSUIT)),
        PredatorSpec(PredatorId.FALCON, "Peregrine Interceptor", false, listOf(BiomeId.DESERT_CANYON, BiomeId.TROPICAL_ISLANDS, BiomeId.VOLCANIC_LANDS, BiomeId.SKY_KINGDOM), "Side intercepts.", "Burst speed.", "Overshoots on dive.", 54f, 0.95f, 22f, 55f, 190, 0x3b4959, 0xd9d3c7, 1.18f, listOf(Pattern.SIDE_INTERCEPT, Pattern.FAKE_FEINT)),
        PredatorSpec(PredatorId.EAGLE_PREDATOR, "Alpine Crag Eagle", false, listOf(BiomeId.FROZEN_HIGHLANDS, BiomeId.VOLCANIC_LANDS, BiomeId.SKY_KINGDOM), "Armored swoops.", "High HP.", "Slow turns.", 45f, 1.25f, 28f, 95f, 240, 0x453124, 0xded4c3, 1.55f, listOf(Pattern.DIVE, Pattern.MULTI_STAGE)),
        PredatorSpec(PredatorId.OWL_PREDATOR, "Shadowcrest Owl", false, listOf(BiomeId.FROZEN_HIGHLANDS, BiomeId.AUTUMN_VALLEY, BiomeId.SKY_KINGDOM), "Silent ambush.", "Blind-spot approach.", "Low poise.", 44f, 1.05f, 24f, 65f, 210, 0x6b7075, 0xc2b9a7, 1.3f, listOf(Pattern.AMBUSH, Pattern.DIVE)),
        PredatorSpec(PredatorId.RAVEN, "Stormcrow Marauder", false, listOf(BiomeId.EMERALD_FOREST, BiomeId.TROPICAL_ISLANDS, BiomeId.AUTUMN_VALLEY), "Flock hunter.", "Pincer attacks.", "Fragile alone.", 43f, 1.1f, 15f, 40f, 130, 0x1e242b, 0x3b4454, 1.08f, listOf(Pattern.GROUP_SWARM, Pattern.SIDE_INTERCEPT)),
        PredatorSpec(PredatorId.GIANT_BAT, "Obsidian Cavern Bat", false, listOf(BiomeId.VOLCANIC_LANDS), "Zigzag rushes.", "Erratic altitude.", "Disoriented by pulse.", 47f, 1.0f, 21f, 58f, 200, 0x2b1e24, 0x5c3638, 1.35f, listOf(Pattern.AMBUSH, Pattern.FAKE_FEINT)),
        PredatorSpec(PredatorId.MOUNTAIN_KING, "Mountain King — Dread Condor", true, listOf(BiomeId.FROZEN_HIGHLANDS, BiomeId.DESERT_CANYON, BiomeId.SKY_KINGDOM), "Boss multi-phase.", "Dive barrages.", "Hover after 3rd dive.", 48f, 1.25f, 30f, 280f, 1200, 0x38281e, 0xba8b4a, 2.35f, listOf(Pattern.MULTI_STAGE, Pattern.DIVE, Pattern.SIDE_INTERCEPT)),
        PredatorSpec(PredatorId.NIGHT_STALKER, "Night Stalker — Void Wyvern", true, listOf(BiomeId.VOLCANIC_LANDS, BiomeId.SKY_KINGDOM), "Shadow phase boss.", "Phase shifts.", "Bright flares.", 50f, 1.15f, 32f, 260f, 1100, 0x1a1024, 0x7c3aed, 2.2f, listOf(Pattern.AMBUSH, Pattern.MULTI_STAGE, Pattern.FAKE_FEINT)),
        PredatorSpec(PredatorId.RAVEN_SWARM, "The Raven Swarm — Flock Sovereign", true, listOf(BiomeId.EMERALD_FOREST, BiomeId.AUTUMN_VALLEY), "Swarm boss.", "Many bodies.", "AoE scatter.", 44f, 1.0f, 18f, 220f, 1000, 0x111827, 0x64748b, 1.9f, listOf(Pattern.GROUP_SWARM, Pattern.SIDE_INTERCEPT, Pattern.MULTI_STAGE))
    )

    val ACCESSORIES: List<AccessorySpec> = listOf(
        AccessorySpec("none", "None", "crest", 0, 0x888888, "No accessory"),
        AccessorySpec("sun_crest", "Sun Crest", "crest", 80, 0xfbbf24, "Golden head crest"),
        AccessorySpec("royal_crest", "Royal Crest", "crest", 160, 0xa78bfa, "Regal plumage"),
        AccessorySpec("gold_collar", "Gold Collar", "collar", 120, 0xfbbf24, "Neck band"),
        AccessorySpec("sky_ribbon", "Sky Ribbon", "ribbon", 100, 0x38bdf8, "Trailing ribbons")
    )

    val TRAILS: List<TrailSpec> = listOf(
        TrailSpec("default", "Soft Wake", 0, 0xffffff, 0xa5f3fc, "Subtle wingtip mist"),
        TrailSpec("ember", "Ember Trail", 150, 0xf97316, 0xfde047, "Warm sparks"),
        TrailSpec("aurora", "Aurora Ribbon", 220, 0x34d399, 0x22d3ee, "Northern lights"),
        TrailSpec("void", "Void Dust", 280, 0xa78bfa, 0x6366f1, "Purple motes")
    )

    val CHALLENGES: List<ChallengeCourse> = listOf(
        ChallengeCourse("ring_run", "Ring Run", BiomeId.EMERALD_FOREST, "Pass rings", "rings", 12, 90f, 40, 1, "Fly through sky rings"),
        ChallengeCourse("speed_dash", "Speed Dash", BiomeId.DESERT_CANYON, "Reach distance", "distance", 800, 60f, 50, 1, "Cover ground fast"),
        ChallengeCourse("predator_gauntlet", "Predator Gauntlet", BiomeId.VOLCANIC_LANDS, "Survive", "survive", 1, 120f, 80, 2, "Endure the hunt")
    )

    fun bird(id: BirdId): BirdSpec = BIRDS.first { it.id == id }
    fun biome(id: BiomeId): BiomeSpec = BIOMES.first { it.id == id }
    fun predator(id: PredatorId): PredatorSpec = PREDATORS.first { it.id == id }
    fun ability(id: AbilityId): AbilitySpec = ABILITIES.first { it.id == id }
    fun accessory(id: String): AccessorySpec = ACCESSORIES.firstOrNull { it.id == id } ?: ACCESSORIES[0]
    fun trail(id: String): TrailSpec = TRAILS.firstOrNull { it.id == id } ?: TRAILS[0]
}

class GraphicsSettings {
    var quality = GraphicsQuality.HIGH
    var resolutionScale = 1.0f
    var viewDistance = 4
    var shadowQuality = "soft"
    var vegetationDensity = 0.55f
    var effectsQuality = "high"
    var antiAliasing = true
    var ambientOcclusion = true
    var motionBlur = false
    var fpsLimit = 60
}

class AudioSettings {
    var master = 0.85f
    var music = 0.7f
    var sfx = 0.9f
    var ambient = 0.75f
}

class ControlSettings {
    var sensitivity = 1.0f
    var invertY = false
    var leftHanded = false
}

class GameSettings {
    var difficulty = Difficulty.BALANCED
    var language = Language.EN
    val graphics = GraphicsSettings()
    val audio = AudioSettings()
    val controls = ControlSettings()

    fun applyQuality(q: GraphicsQuality) {
        graphics.quality = q
        when (q) {
            GraphicsQuality.LOW -> {
                graphics.resolutionScale = 0.75f; graphics.viewDistance = 2
                graphics.shadowQuality = "off"; graphics.vegetationDensity = 0.35f
                graphics.effectsQuality = "low"; graphics.antiAliasing = false
                graphics.ambientOcclusion = false; graphics.motionBlur = false; graphics.fpsLimit = 30
            }
            GraphicsQuality.MEDIUM -> {
                graphics.resolutionScale = 0.85f; graphics.viewDistance = 3
                graphics.shadowQuality = "soft"; graphics.vegetationDensity = 0.50f
                graphics.effectsQuality = "medium"; graphics.antiAliasing = true
                graphics.ambientOcclusion = false; graphics.motionBlur = false; graphics.fpsLimit = 60
            }
            GraphicsQuality.HIGH -> {
                graphics.resolutionScale = 1.0f; graphics.viewDistance = 4
                graphics.shadowQuality = "soft"; graphics.vegetationDensity = 0.60f
                graphics.effectsQuality = "high"; graphics.antiAliasing = true
                graphics.ambientOcclusion = true; graphics.motionBlur = false; graphics.fpsLimit = 60
            }
            GraphicsQuality.ULTRA -> {
                graphics.resolutionScale = 1.0f; graphics.viewDistance = 5
                graphics.shadowQuality = "high"; graphics.vegetationDensity = 0.75f
                graphics.effectsQuality = "high"; graphics.antiAliasing = true
                graphics.ambientOcclusion = true; graphics.motionBlur = true; graphics.fpsLimit = 120
            }
        }
    }
}

package com.skybound.wildhorizons.core

// ---------------------------------------------------------------------------
// Data model & catalogs — native Kotlin port of the game's pure simulation types.
// ---------------------------------------------------------------------------

enum class GameMode(val key: String) {
    ENDLESS("endless"),
    GAUNTLET("gauntlet"),
    HUNT("hunt"),
    ZEN("zen"),
    ADVENTURE("adventure"),
    CHALLENGE("challenge");

    val label: String
        get() = when (this) {
            ENDLESS -> "Endless Flight"
            GAUNTLET -> "Sky Gauntlet"
            HUNT -> "Apex Hunt"
            ZEN -> "Zen Soar"
            ADVENTURE -> "Adventure"
            CHALLENGE -> "Challenges"
        }
}

val MODE_FINISH_METERS = mapOf(
    GameMode.ENDLESS to 5000f,
    GameMode.GAUNTLET to 3000f,
    GameMode.HUNT to 4000f,
    GameMode.ZEN to 5000f,
    GameMode.ADVENTURE to 3500f,
    GameMode.CHALLENGE to 1000f
)

enum class BirdId {
    SPARROW, HUMMINGBIRD, EAGLE, OWL, PARROT, PHOENIX
}

enum class BiomeId {
    EMERALD_FOREST, FROZEN_HIGHLANDS, DESERT_CANYON, TROPICAL_ISLANDS,
    AUTUMN_VALLEY, VOLCANIC_LANDS, SKY_KINGDOM
}

enum class Weather {
    CLEAR, RAIN, SNOW, SANDSTORM, EMBERS, WIND_GUSTS
}

enum class PredatorId {
    HAWK, FALCON, EAGLE_PREDATOR, OWL_PREDATOR, RAVEN, GIANT_BAT,
    MOUNTAIN_KING, NIGHT_STALKER, RAVEN_SWARM
}

enum class AIState {
    PATROL, DETECT, APPROACH, TELEGRAPH, ATTACK, REPOSITION, RETREAT
}

enum class Pattern {
    DIVE, SIDE_INTERCEPT, REAR_PURSUIT, FAKE_FEINT, AMBUSH, GROUP_SWARM, MULTI_STAGE
}

enum class AbilityId {
    // defensive
    FEATHER_SHIELD, TURBO_WINGS, SMOKE_BURST, PHANTOM_DECOY, GUARDIAN_AURA,
    // offensive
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
    STANDARD("Standard Dodge"),
    PERFECT("Perfect Dodge"),
    MASTER("Master Evasion")
}

enum class GraphicsQuality { LOW, MEDIUM, HIGH, ULTRA }
enum class Difficulty { CASUAL, BALANCED, FIERCE }
enum class Language { EN, ES, FR, JA }

data class BirdSpec(
    val id: BirdId,
    val name: String,
    val title: String,
    val description: String,
    val unlockCostFeathers: Int,
    val unlockCostCrystals: Int,
    val baseSpeed: Float,
    val agility: Float,
    val liftPower: Float,
    val maxHealth: Float,
    val maxStamina: Float,
    val signatureBonus: String,
    val primary: Int,
    val secondary: Int,
    val accent: Int,
    val wingspanScale: Float,
    val bodyLengthScale: Float
)

data class BiomeSpec(
    val id: BiomeId,
    val name: String,
    val subtitle: String,
    val description: String,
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
    val hasWater: Boolean,
    val waterLevel: Float,
    val amplitude: Float,
    val frequency: Float,
    val ridgeSharpness: Float,
    val weatherPool: List<Weather>,
    val predators: List<PredatorId>,
    val hazardNote: String,
    val musicMood: String,
    val unlockDistance: Int
)

data class AbilitySpec(
    val id: AbilityId,
    val defensive: Boolean,
    val name: String,
    val description: String,
    val cooldownSec: Float,
    val staminaCost: Float,
    val durationSec: Float,
    val basePower: Float,
    val unlockCostFeathers: Int,
    val upgradeBaseCost: Int,
    val color: Int
)

data class PredatorSpec(
    val id: PredatorId,
    val name: String,
    val isBoss: Boolean,
    val habitat: List<BiomeId>,
    val description: String,
    val strengths: String,
    val weaknesses: String,
    val baseSpeed: Float,
    val telegraphSec: Float,
    val damage: Float,
    val maxHp: Float,
    val scoreReward: Int,
    val primary: Int,
    val accent: Int,
    val scale: Float,
    val patterns: List<Pattern>
)

data class AccessorySpec(
    val id: String,
    val name: String,
    val slot: String,
    val costFeathers: Int,
    val color: Int,
    val description: String
)

data class TrailSpec(
    val id: String,
    val name: String,
    val costFeathers: Int,
    val color: Int,
    val secondary: Int,
    val description: String
)

data class ChallengeCourse(
    val id: String,
    val title: String,
    val biomeId: BiomeId,
    val objectiveLabel: String,
    val objective: String,
    val target: Int,
    val timeLimitSec: Float,
    val rewardFeathers: Int,
    val rewardCrystals: Int,
    val description: String
)

object Catalog {

    val BIRDS: List<BirdSpec> = listOf(
        BirdSpec(
            BirdId.SPARROW, "Crested Sparrow", "Agile Canyon Hopper",
            "Nimble starter songbird with responsive lateral snaps and balanced glide.",
            0, 0, 38f, 1.05f, 1.0f, 100f, 100f,
            "+15% Stamina recovery during level glides", 0xc97b42, 0xf3e5d0, 0x2d3748, 1.0f, 1.0f
        ),
        BirdSpec(
            BirdId.HUMMINGBIRD, "Emerald Hummingbird", "Iridescent Dart",
            "Hyper-maneuverable flyer with rapid micro-flaps and tight dodge windows.",
            120, 0, 41f, 1.35f, 1.18f, 85f, 125f,
            "Extended Perfect Dodge window (+35%)", 0x10b981, 0x06b6d4, 0xfacc15, 0.82f, 0.85f
        ),
        BirdSpec(
            BirdId.EAGLE, "Golden Sky Eagle", "Apex Soarer",
            "Heavy wingspan built for long high-altitude glides and strong dive momentum.",
            280, 4, 43f, 0.92f, 1.05f, 135f, 110f,
            "+25% Offensive ability impact & knockback", 0x784824, 0xf8fafc, 0xf59e0b, 1.35f, 1.2f
        ),
        BirdSpec(
            BirdId.OWL, "Frost Veil Owl", "Silent Night Watcher",
            "Whisper-quiet plumage dampens predator detection radius and stabilizes dives.",
            420, 8, 39f, 1.12f, 1.08f, 115f, 115f,
            "Predators detect 22% later & wider telegraph cue", 0xcbd5e1, 0x475569, 0xfbbf24, 1.18f, 1.05f
        ),
        BirdSpec(
            BirdId.PARROT, "Suncrest Macaw", "Tropical Stormrider",
            "Vibrant canopy flyer tuned for collectible magnetism and combo mastery.",
            550, 12, 42f, 1.18f, 1.06f, 110f, 120f,
            "+30% Collectible attraction radius & combo hold", 0xef4444, 0x3b82f6, 0xfacc15, 1.12f, 1.08f
        ),
        BirdSpec(
            BirdId.PHOENIX, "Solaris Phoenix", "Mythic Ember Sovereign",
            "Radiant sky legend with blazing trails, high cruising speed, and ember aura.",
            950, 24, 46f, 1.22f, 1.15f, 145f, 135f,
            "Passive ember shield regen & +20% all scores", 0xf97316, 0xfde047, 0xdc2626, 1.3f, 1.22f
        )
    )

    val BIOMES: List<BiomeSpec> = listOf(
        BiomeSpec(
            BiomeId.EMERALD_FOREST, "Emerald Forest",
            "Sun-dappled ancient canopy & winding emerald rivers",
            "Lush rolling valleys carpeted in pine and broadleaf groves, broken by curved stone arches and misting waterfalls.",
            0x265c96, 0x9ec9e2, 0xa6cede, 0.0014f, 0xfff3d6,
            0x2f5936, 0x4b7040, 0x5c6266, 0x264f30, 0x1b5c73,
            true, -4.5f, 21f, 0.011f, 1.18f,
            listOf(Weather.CLEAR, Weather.WIND_GUSTS, Weather.RAIN),
            listOf(PredatorId.HAWK, PredatorId.RAVEN),
            "Dense canopy spires & sudden valley gusts", "serene", 0
        ),
        BiomeSpec(
            BiomeId.FROZEN_HIGHLANDS, "Frozen Highlands",
            "Glacial peaks & crystalline alpine winds",
            "Snow-blanketed ridgelines, frozen blue fjords, and ice-clad conifers rising above crisp mountain air.",
            0x274d7a, 0xc2d8eb, 0xc8dceb, 0.0015f, 0xf4f7fc,
            0xd9e4ef, 0x9ab2c7, 0x4b5866, 0x284d42, 0x2b6280,
            true, -6.0f, 30f, 0.013f, 1.45f,
            listOf(Weather.SNOW, Weather.CLEAR, Weather.WIND_GUSTS),
            listOf(PredatorId.EAGLE_PREDATOR, PredatorId.OWL_PREDATOR),
            "High-altitude ice arches & mountain eagle dives", "icy", 450
        ),
        BiomeSpec(
            BiomeId.DESERT_CANYON, "Desert Canyon",
            "Sculpted sandstone mesas & golden thermals",
            "Sweeping terracotta ridges, wind-carved natural sandstone arches, and shimmering dust thermals.",
            0x2f6496, 0xe6c8a1, 0xe0c19b, 0.0015f, 0xffe5b8,
            0xb87648, 0x995331, 0x7d3c25, 0x4d6b3b, 0x2a6f82,
            false, -12f, 27f, 0.012f, 1.35f,
            listOf(Weather.CLEAR, Weather.SANDSTORM, Weather.WIND_GUSTS),
            listOf(PredatorId.FALCON, PredatorId.HAWK),
            "High-speed falcon intercepts & canyon sandstorms", "canyon", 950
        ),
        BiomeSpec(
            BiomeId.TROPICAL_ISLANDS, "Tropical Islands",
            "Turquoise lagoons & palm-crowned sea stacks",
            "Sunlit archipelagos surrounded by clear turquoise surf, volcanic sea arches, and lush swaying palms.",
            0x2269a6, 0xa6dbe6, 0xacdce6, 0.0013f, 0xfff6e0,
            0xd6c494, 0x3b7844, 0x5c635c, 0x28693b, 0x176f7d,
            true, -1.8f, 23f, 0.014f, 1.25f,
            listOf(Weather.CLEAR, Weather.RAIN),
            listOf(PredatorId.FALCON, PredatorId.RAVEN),
            "Sea-stack tunnels & monsoon squalls", "tropical", 1500
        ),
        BiomeSpec(
            BiomeId.AUTUMN_VALLEY, "Autumn Valley",
            "Amber woodlands & harvest-lit river bends",
            "Warm crimson and ochre groves blanketing terraced hills under golden afternoon light and drifting leaves.",
            0x365582, 0xe3ba91, 0xdfb78e, 0.0014f, 0xffd9a3,
            0xa16935, 0x677539, 0x61554d, 0xa84824, 0x296378,
            true, -4.2f, 20f, 0.011f, 1.15f,
            listOf(Weather.CLEAR, Weather.WIND_GUSTS, Weather.RAIN),
            listOf(PredatorId.OWL_PREDATOR, PredatorId.HAWK, PredatorId.RAVEN),
            "Coordinated raven flocks & dusk owl ambushes", "warm", 2100
        ),
        BiomeSpec(
            BiomeId.VOLCANIC_LANDS, "Volcanic Lands",
            "Basalt calderas, obsidian spires & ember updrafts",
            "Dramatic dark basalt slopes laced with glowing magma fissures, ash plumes, and cavern bat swarms.",
            0x261a21, 0x823e2c, 0x733527, 0.0018f, 0xffa66b,
            0x30292b, 0x4f3028, 0x1e1a1c, 0x8c3c22, 0xd94616,
            true, -5.5f, 32f, 0.013f, 1.55f,
            listOf(Weather.EMBERS, Weather.WIND_GUSTS, Weather.CLEAR),
            listOf(PredatorId.GIANT_BAT, PredatorId.FALCON, PredatorId.EAGLE_PREDATOR),
            "Magma rivers, falling embers & Giant Bat ambushes", "intense", 2700
        ),
        BiomeSpec(
            BiomeId.SKY_KINGDOM, "Sky Kingdom",
            "Floating marble sanctuaries & aurora windways",
            "Luminous high-altitude cloud islands, weathered limestone pillars, and golden windways suspended above the horizon.",
            0x23447d, 0xb3d6f0, 0xb8d9f0, 0.0012f, 0xfff5db,
            0xc2d6ce, 0x6b9e93, 0xc9d3de, 0x3b8078, 0x3d8ca1,
            false, -16f, 26f, 0.012f, 1.3f,
            listOf(Weather.CLEAR, Weather.WIND_GUSTS),
            listOf(PredatorId.EAGLE_PREDATOR, PredatorId.FALCON, PredatorId.OWL_PREDATOR),
            "Floating monoliths & apex sky guardians", "ethereal", 3300
        )
    )

    val ABILITIES: List<AbilitySpec> = listOf(
        AbilitySpec(
            AbilityId.FEATHER_SHIELD, true, "Feather Shield",
            "Weaves a rotating lattice of luminous feathers that absorbs incoming predator strikes and impacts.",
            12f, 18f, 5.5f, 55f, 0, 80, 0x38bdf8
        ),
        AbilitySpec(
            AbilityId.TURBO_WINGS, true, "Turbo Wings",
            "Surges forward with golden slipstream lift, breaking predator locks and boosting speed.",
            10f, 22f, 3.5f, 1.45f, 90, 90, 0xf59e0b
        ),
        AbilitySpec(
            AbilityId.SMOKE_BURST, true, "Cloud Smoke Burst",
            "Releases a dense mist cloud that confuses pursuing predators and forces them to break off.",
            13f, 16f, 4f, 1f, 150, 100, 0xcbd5e1
        ),
        AbilitySpec(
            AbilityId.PHANTOM_DECOY, true, "Phantom Decoy",
            "Projects a shimmering spectral mirage beside your flight path, luring predator dives away.",
            14f, 20f, 4.5f, 1f, 240, 120, 0xa78bfa
        ),
        AbilitySpec(
            AbilityId.GUARDIAN_AURA, true, "Guardian Aura",
            "Bathes the bird in restorative sky-light, steadily healing health and deflecting minor grazes.",
            18f, 25f, 5f, 28f, 340, 140, 0x34d399
        ),
        AbilitySpec(
            AbilityId.SONIC_PULSE, false, "Sonic Pulse",
            "Emits an expanding resonant screech that stuns nearby predators and interrupts telegraphed dives.",
            7f, 15f, 0.8f, 38f, 0, 75, 0x22d3ee
        ),
        AbilitySpec(
            AbilityId.WIND_BLAST, false, "Gale Wind Blast",
            "Sweeps a high-pressure wing vortex forward, knocking predators off-course and clearing light hazards.",
            6.5f, 16f, 1f, 46f, 110, 90, 0x60a5fa
        ),
        AbilitySpec(
            AbilityId.FEATHER_DART, false, "Quill Volley",
            "Launches homing golden feather darts toward locked-on predators ahead.",
            5.5f, 14f, 1.4f, 52f, 180, 110, 0xfbbf24
        ),
        AbilitySpec(
            AbilityId.ELECTRIC_BURST, false, "Storm Static Burst",
            "Discharges crackling sky-static around your wings, chaining damage across raven swarms.",
            9f, 20f, 1.1f, 64f, 280, 130, 0x818cf8
        ),
        AbilitySpec(
            AbilityId.PHOENIX_BURST, false, "Solar Flare Nova",
            "Unleashes a radiant wave of solar embers that heavily damages bosses and restores stamina on hit.",
            12f, 24f, 1.4f, 88f, 420, 160, 0xfb7185
        ),
        AbilitySpec(
            AbilityId.COMPANION_ASSIST, false, "Wingmate Assist",
            "Summons an allied swift falcon to intercept attackers and guard your flank for 8 seconds.",
            15f, 22f, 8f, 34f, 360, 150, 0x4ade80
        )
    )

    val PREDATORS: List<PredatorSpec> = listOf(
        PredatorSpec(
            PredatorId.HAWK, "Red-Tail Skyhawk", false,
            listOf(BiomeId.EMERALD_FOREST, BiomeId.DESERT_CANYON, BiomeId.AUTUMN_VALLEY),
            "Relentless aerial hunter that climbs above the flight corridor before executing steep diving strikes.",
            "Accurate vertical dive tracking and persistent pursuit.",
            "Vulnerable to lateral dodges during the final dive telegraph.",
            46f, 1.15f, 20f, 60f, 150, 0x6e4327, 0xc27d42, 1.25f,
            listOf(Pattern.DIVE, Pattern.REAR_PURSUIT)
        ),
        PredatorSpec(
            PredatorId.FALCON, "Peregrine Interceptor", false,
            listOf(BiomeId.DESERT_CANYON, BiomeId.TROPICAL_ISLANDS, BiomeId.VOLCANIC_LANDS, BiomeId.SKY_KINGDOM),
            "Razor-fast predator specializing in high-velocity side-interception passes and sudden feints.",
            "Explosive burst speed across lateral airspace.",
            "Overshoots cleanly when countered by a timed dive or barrel roll.",
            54f, 0.95f, 22f, 55f, 190, 0x3b4959, 0xd9d3c7, 1.18f,
            listOf(Pattern.SIDE_INTERCEPT, Pattern.FAKE_FEINT)
        ),
        PredatorSpec(
            PredatorId.EAGLE_PREDATOR, "Alpine Crag Eagle", false,
            listOf(BiomeId.FROZEN_HIGHLANDS, BiomeId.VOLCANIC_LANDS, BiomeId.SKY_KINGDOM),
            "Heavy mountain sovereign capable of armored multi-stage swoops and powerful wing-gust knocks.",
            "High health pool and punishing direct collision force.",
            "Slower turn rate; Sonic Pulse or Wind Blast breaks its dive lock.",
            45f, 1.25f, 28f, 95f, 240, 0x453124, 0xded4c3, 1.55f,
            listOf(Pattern.DIVE, Pattern.MULTI_STAGE)
        ),
        PredatorSpec(
            PredatorId.OWL_PREDATOR, "Shadowcrest Owl", false,
            listOf(BiomeId.FROZEN_HIGHLANDS, BiomeId.AUTUMN_VALLEY, BiomeId.SKY_KINGDOM),
            "Stealth nocturnal ambush hunter that shadows from blind spots with minimal sound until striking.",
            "Silent approach from upper and rear angles.",
            "Low poise; bright abilities like Solar Flare or Sonic Pulse repel instantly.",
            44f, 1.05f, 24f, 65f, 210, 0x6b7075, 0xc2b9a7, 1.3f,
            listOf(Pattern.AMBUSH, Pattern.DIVE)
        ),
        PredatorSpec(
            PredatorId.RAVEN, "Stormcrow Marauder", false,
            listOf(BiomeId.EMERALD_FOREST, BiomeId.TROPICAL_ISLANDS, BiomeId.AUTUMN_VALLEY),
            "Clever flock hunter that coordinates pincer movements with nearby ravens.",
            "Group pincer attacks compress lateral flight space.",
            "Individually fragile; Static Burst and Wind Blast scatter the flock.",
            43f, 1.1f, 15f, 40f, 130, 0x1e242b, 0x3b4454, 1.08f,
            listOf(Pattern.GROUP_SWARM, Pattern.SIDE_INTERCEPT)
        ),
        PredatorSpec(
            PredatorId.GIANT_BAT, "Obsidian Cavern Bat", false,
            listOf(BiomeId.VOLCANIC_LANDS),
            "Erratic leathery predator emerging near basalt arches with zigzagging sonic rushes.",
            "Unpredictable altitude oscillations during approach.",
            "Disoriented by Sonic Pulse and bright flare attacks.",
            47f, 1.0f, 21f, 58f, 200, 0x2b1e24, 0x5c3638, 1.35f,
            listOf(Pattern.AMBUSH, Pattern.FAKE_FEINT)
        ),
        PredatorSpec(
            PredatorId.MOUNTAIN_KING, "Mountain King — Dread Condor", true,
            listOf(BiomeId.FROZEN_HIGHLANDS, BiomeId.DESERT_CANYON, BiomeId.SKY_KINGDOM),
            "Colossal crowned raptor commanding the high peaks across three escalating combat phases.",
            "Sweeping multi-vector dive barrages and armored wingbeats.",
            "Brief recovery hover after every 3rd dive exposes its crest to offensive bursts.",
            48f, 1.25f, 30f, 280f, 1200, 0x38281e, 0xba8b4a, 2.35f,
            listOf(Pattern.MULTI_STAGE, Pattern.DIVE, Pattern.SIDE_INTERCEPT)
        ),
        PredatorSpec(
            PredatorId.NIGHT_STALKER, "Night Stalker — Abyssal Owl", true,
            listOf(BiomeId.AUTUMN_VALLEY, BiomeId.VOLCANIC_LANDS),
            "Ancient phantom predator that cloaks in dusk mist before launching twin-angle ambush strikes.",
            "Deceptive feint dives followed by sudden lateral sweeps.",
            "Sonic Pulse reveals and stuns it mid-cloak for bonus damage.",
            50f, 1.1f, 28f, 260f, 1350, 0x252a38, 0x7691ab, 2.2f,
            listOf(Pattern.AMBUSH, Pattern.FAKE_FEINT, Pattern.MULTI_STAGE)
        ),
        PredatorSpec(
            PredatorId.RAVEN_SWARM, "The Raven Swarm — Flock Sovereign", true,
            listOf(BiomeId.EMERALD_FOREST, BiomeId.TROPICAL_ISLANDS, BiomeId.AUTUMN_VALLEY),
            "A synchronized tempest of armored storm-ravens led by an obsidian matriarch.",
            "Alternating wave walls and tight corridor pincers.",
            "Area abilities deal multiplied damage across the tightly packed formation.",
            47f, 1.2f, 24f, 240f, 1150, 0x161b24, 0x4c536e, 2.05f,
            listOf(Pattern.GROUP_SWARM, Pattern.MULTI_STAGE)
        )
    )

    val ACCESSORIES: List<AccessorySpec> = listOf(
        AccessorySpec("none", "Natural Plumage", "crown", 0, 0x94a3b8, "Clean unadorned wild bird silhouette."),
        AccessorySpec("sun_crest", "Solar Crown Crest", "crown", 75, 0xfbbf24, "Radiant golden crest feathers worn by canyon champions."),
        AccessorySpec("sky_scarf", "Zephyr Collar", "collar", 110, 0x38bdf8, "Woven azure wind-band fluttering softly around the neck."),
        AccessorySpec("jade_amulet", "Emerald Talon Charm", "collar", 160, 0x10b981, "Polished forest jade crest ornament."),
        AccessorySpec("ribbon_tail", "Aurora Tail Streamers", "tail_ribbon", 210, 0xe879f9, "Twin ceremonial tail ribbons catching high-altitude winds.")
    )

    val TRAILS: List<TrailSpec> = listOf(
        TrailSpec("wind_wisp", "Pure Slipstream", 0, 0xe2e8f0, 0x94a3b8, "Crisp aerodynamic wingtip condensation lines."),
        TrailSpec("emerald_leaf", "Canopy Breeze", 85, 0x34d399, 0xa7f3d0, "Vibrant emerald mist sparkling off each wingbeat."),
        TrailSpec("solar_gold", "Gilded Sunstream", 140, 0xfbbf24, 0xfef08a, "Warm golden shimmer left behind during dives and bursts."),
        TrailSpec("frost_crystal", "Glacial Shimmer", 180, 0x38bdf8, 0xe0f2fe, "Icy cyan vapor trail inspired by the Frozen Highlands."),
        TrailSpec("ember_wake", "Volcanic Ember Wake", 260, 0xf97316, 0xef4444, "Glowing cinder sparks cascading from wingtip vortices.")
    )

    val CHALLENGES: List<ChallengeCourse> = listOf(
        ChallengeCourse(
            "canyon_slalom", "Sandstone Slalom", BiomeId.DESERT_CANYON,
            "Fly 900m through Canyon arches", "distance", 900, 55f, 110, 2,
            "Thread natural desert arches under fierce falcon interception pressure."
        ),
        ChallengeCourse(
            "glacier_evasion", "Alpine Evasion Trial", BiomeId.FROZEN_HIGHLANDS,
            "Perform 5 Precision Dodges", "dodges", 5, 65f, 150, 3,
            "Bait Alpine Crag Eagles and Owls into late-second dodges above frozen peaks."
        ),
        ChallengeCourse(
            "sky_harvest", "Cloud Spire Expedition", BiomeId.SKY_KINGDOM,
            "Soar 1100m across Cloud Spires", "distance", 1100, 60f, 190, 4,
            "Ride high-altitude sky currents across floating limestone sanctuaries before time expires."
        )
    )

    fun bird(id: BirdId): BirdSpec = BIRDS.first { it.id == id }
    fun biome(id: BiomeId): BiomeSpec = BIOMES.first { it.id == id }
    fun ability(id: AbilityId): AbilitySpec = ABILITIES.first { it.id == id }
    fun predator(id: PredatorId): PredatorSpec = PREDATORS.first { it.id == id }
    fun accessory(id: String): AccessorySpec = ACCESSORIES.firstOrNull { it.id == id } ?: ACCESSORIES[0]
    fun trail(id: String): TrailSpec = TRAILS.firstOrNull { it.id == id } ?: TRAILS[0]
    fun challenge(id: String?): ChallengeCourse =
        CHALLENGES.firstOrNull { it.id == id } ?: CHALLENGES[0]

    val defensiveAbilities: List<AbilitySpec> get() = ABILITIES.filter { it.defensive }
    val offensiveAbilities: List<AbilitySpec> get() = ABILITIES.filter { !it.defensive }
}

// ---------------------------------------------------------------------------
// Missions, achievements, leaderboard
// ---------------------------------------------------------------------------

enum class MissionKind(val label: String) {
    DISTANCE("Distance"), FEATHERS("Feathers"), DODGES("Dodges"),
    PREDATORS_REPELLED("Predators Repelled"), BIOMES("Biomes"), BOSSES("Bosses")
}

data class MissionProgress(
    val id: String,
    val title: String,
    val description: String,
    val target: Int,
    var progress: Int,
    val rewardFeathers: Int,
    val rewardCrystals: Int,
    var claimed: Boolean,
    val kind: MissionKind,
    val period: String
)

data class Achievement(
    val id: String,
    val title: String,
    val description: String,
    val rewardFeathers: Int,
    var unlocked: Boolean = false,
    var unlockedAt: Long = 0L
)

data class LeaderboardEntry(
    val id: String,
    val pilot: String,
    val birdId: BirdId,
    val mode: GameMode,
    val score: Int,
    val distance: Int,
    val biome: BiomeId,
    val timestamp: Long
)

data class RunSummary(
    val mode: GameMode,
    val birdId: BirdId,
    val score: Int,
    val distance: Int,
    val feathersEarned: Int,
    val crystalsEarned: Int,
    val artifactsEarned: Int,
    val dodgesCount: Int,
    val perfectDodgesCount: Int,
    val predatorsRepelled: Int,
    val bossesDefeated: Int,
    val biomesVisited: List<BiomeId>,
    val causeOfEnd: String,
    val newBestScore: Boolean,
    val newBestDistance: Boolean,
    val durationSec: Int
)

fun initialMissions(): MutableList<MissionProgress> = mutableListOf(
    MissionProgress("m_first_horizon", "Horizon Explorer", "Fly a cumulative 1,500m across wild skies.", 1500, 0, 60, 1, false, MissionKind.DISTANCE, "story"),
    MissionProgress("m_feather_gather", "Gilded Harvester", "Collect 45 Golden Feathers during flights.", 45, 0, 75, 2, false, MissionKind.FEATHERS, "daily"),
    MissionProgress("m_wind_dancer", "Wind Dancer", "Execute 8 successful predator dodges.", 8, 0, 90, 2, false, MissionKind.DODGES, "daily"),
    MissionProgress("m_sky_defender", "Talon Counterstrike", "Repel 5 aggressive predators with abilities.", 5, 0, 120, 3, false, MissionKind.PREDATORS_REPELLED, "weekly"),
    MissionProgress("m_biome_cartographer", "Seven Horizons", "Discover 4 distinct biomes in Adventure or Endless flights.", 4, 1, 180, 5, false, MissionKind.BIOMES, "story"),
    MissionProgress("m_boss_slayer", "Sovereign Challenger", "Defeat an Elite Sky Boss in battle.", 1, 0, 250, 8, false, MissionKind.BOSSES, "weekly")
)

fun initialAchievements(): MutableList<Achievement> = mutableListOf(
    Achievement("ach_maiden_flight", "First Wingbeats", "Complete your inaugural flight in Wild Horizons.", 40),
    Achievement("ach_perfect_dodge", "Feather-Hair Margin", "Execute a Perfect Dodge or Master Evasion.", 75),
    Achievement("ach_three_biomes", "Continental Wanderer", "Reach 3 distinct biomes across your adventures.", 120),
    Achievement("ach_five_k", "High Horizon Pioneer", "Achieve a score above 5,000 in a single flight.", 160),
    Achievement("ach_flock_collector", "Avian Sanctuary", "Unlock 3 distinct bird species.", 200),
    Achievement("ach_boss_victor", "Apex Aerialist", "Overcome an Elite Boss encounter.", 300)
)

// ---------------------------------------------------------------------------
// Settings
// ---------------------------------------------------------------------------

class GraphicsSettings {
    var quality = GraphicsQuality.HIGH
    var resolutionScale = 1.0f
    var viewDistance = 4
    var shadowQuality = "soft"          // off | soft | high
    var vegetationDensity = 0.9f
    var effectsQuality = "high"         // low | medium | high
    var antiAliasing = true
    var ambientOcclusion = true
    var motionBlur = false
    var fpsLimit = 60
}

class GameplaySettings {
    var difficulty = Difficulty.BALANCED
    var flightSensitivity = 1.0f
    var cameraSensitivity = 1.0f
    var autoLevelAssist = true
    var aimAssist = true
    var predatorWarnings = true
    var tutorialHints = true
}

class ControlSettings {
    var leftHanded = false
    var buttonSize = 1.0f
    var buttonVerticalOffset = 0f
    var swipeSensitivity = 1.0f
    var hapticIntensity = 0.7f
}

class AudioSettings {
    var master = 0.85f
    var music = 0.65f
    var environment = 0.75f
    var bird = 0.85f
    var predator = 0.9f
    var ui = 0.7f
    var muted = false
}

class AccessibilitySettings {
    var colorblindIndicators = false
    var textScale = 1.0f
    var reducedMotion = false
    var cameraShake = true
    var visualAudioWarnings = false
    var simplifiedControls = false
}

class GameSettings {
    val graphics = GraphicsSettings()
    val gameplay = GameplaySettings()
    val controls = ControlSettings()
    val audio = AudioSettings()
    val accessibility = AccessibilitySettings()
    var language = Language.EN

    fun applyGraphicsPreset(q: GraphicsQuality) {
        graphics.quality = q
        when (q) {
            GraphicsQuality.LOW -> {
                graphics.resolutionScale = 0.75f; graphics.viewDistance = 2
                graphics.shadowQuality = "off"; graphics.vegetationDensity = 0.45f
                graphics.effectsQuality = "low"; graphics.antiAliasing = false
                graphics.ambientOcclusion = false; graphics.motionBlur = false
                graphics.fpsLimit = 30
            }
            GraphicsQuality.MEDIUM -> {
                graphics.resolutionScale = 0.85f; graphics.viewDistance = 3
                graphics.shadowQuality = "soft"; graphics.vegetationDensity = 0.7f
                graphics.effectsQuality = "medium"; graphics.antiAliasing = true
                graphics.ambientOcclusion = false; graphics.motionBlur = false
                graphics.fpsLimit = 60
            }
            GraphicsQuality.HIGH -> {
                graphics.resolutionScale = 1.0f; graphics.viewDistance = 4
                graphics.shadowQuality = "soft"; graphics.vegetationDensity = 0.9f
                graphics.effectsQuality = "high"; graphics.antiAliasing = true
                graphics.ambientOcclusion = true; graphics.motionBlur = false
                graphics.fpsLimit = 60
            }
            GraphicsQuality.ULTRA -> {
                graphics.resolutionScale = 1.0f; graphics.viewDistance = 5
                graphics.shadowQuality = "high"; graphics.vegetationDensity = 1.0f
                graphics.effectsQuality = "high"; graphics.antiAliasing = true
                graphics.ambientOcclusion = true; graphics.motionBlur = true
                graphics.fpsLimit = 120
            }
        }
    }
}

object Labels {
    fun of(lang: Language): List<String> = when (lang) {
        Language.ES -> listOf("Volar Ahora", "Santuario de Aves", "Mapa del Mundo", "Misiones y Premios", "Ajustes", "Vuelo en Pausa", "Reanudar Vuelo", "Volar de Nuevo", "Menú Principal")
        Language.FR -> listOf("Prendre son Envol", "Sanctuaire", "Carte du Monde", "Missions", "Paramètres", "Vol en Pause", "Reprendre", "Rejouer", "Menu Principal")
        Language.JA -> listOf("大空へ飛び立つ", "バードサンクチュアリ", "ワールドマップ", "ミッションと報酬", "設定", "一時停止", "飛行を再開", "もう一度飛ぶ", "タイトルへ戻る")
        Language.EN -> listOf("Take Flight", "Bird Sanctuary", "World Map", "Missions & Rewards", "Settings", "Flight Paused", "Resume Flight", "Fly Again", "Return to Roost")
    }
}

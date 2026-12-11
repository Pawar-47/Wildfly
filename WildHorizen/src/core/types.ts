// Pure TypeScript Data Models & Catalogs (Zero DOM/WebGL dependencies for Android portability)

export type GameModeId = 'endless' | 'gauntlet' | 'hunt' | 'zen' | 'adventure' | 'challenge';

export type BirdSpeciesId =
  | 'sparrow'
  | 'hummingbird'
  | 'eagle'
  | 'owl'
  | 'parrot'
  | 'phoenix';

export type BiomeId =
  | 'emerald_forest'
  | 'frozen_highlands'
  | 'desert_canyon'
  | 'tropical_islands'
  | 'autumn_valley'
  | 'volcanic_lands'
  | 'sky_kingdom';

export type WeatherType = 'clear' | 'rain' | 'snow' | 'sandstorm' | 'embers' | 'wind_gusts';

export type PredatorSpeciesId =
  | 'hawk'
  | 'falcon'
  | 'eagle_predator'
  | 'owl_predator'
  | 'raven'
  | 'giant_bat';

export type BossId = 'mountain_king' | 'night_stalker' | 'raven_swarm';

export type PredatorAIState =
  | 'patrol'
  | 'detect'
  | 'approach'
  | 'telegraph'
  | 'attack'
  | 'reposition'
  | 'retreat';

export type AttackPattern =
  | 'dive'
  | 'side_intercept'
  | 'rear_pursuit'
  | 'fake_feint'
  | 'ambush'
  | 'group_swarm'
  | 'multi_stage';

export type DefensiveAbilityId =
  | 'feather_shield'
  | 'turbo_wings'
  | 'smoke_burst'
  | 'phantom_decoy'
  | 'guardian_aura';

export type OffensiveAbilityId =
  | 'sonic_pulse'
  | 'wind_blast'
  | 'feather_dart'
  | 'electric_burst'
  | 'phoenix_burst'
  | 'companion_assist';

export type CollectibleKind =
  | 'golden_feather'
  | 'rare_crystal'
  | 'ancient_artifact'
  | 'energy_orb'
  | 'hidden_egg'
  | 'healing_berry'
  | 'nectar'
  | 'protective_feather';

export type EncounterKind =
  | 'predator_hunt'
  | 'escape_challenge'
  | 'flock_protection'
  | 'predator_showdown'
  | 'nest_rescue'
  | 'hidden_cave'
  | 'rare_treasure';

export type EvasionRank = 'Standard Dodge' | 'Perfect Dodge' | 'Master Evasion';

export type GraphicsQuality = 'low' | 'medium' | 'high' | 'ultra';
export type DifficultyLevel = 'casual' | 'balanced' | 'fierce';
export type AppLanguage = 'en' | 'es' | 'fr' | 'ja';

export interface BirdSpeciesSpec {
  id: BirdSpeciesId;
  name: string;
  title: string;
  description: string;
  unlockCostFeathers: number;
  unlockCostCrystals: number;
  baseSpeed: number;
  agility: number;
  liftPower: number;
  maxHealth: number;
  maxStamina: number;
  signatureBonus: string;
  defaultPrimaryColor: string;
  defaultSecondaryColor: string;
  defaultAccentColor: string;
  wingspanScale: number;
  bodyLengthScale: number;
}

export interface BiomeConfig {
  id: BiomeId;
  name: string;
  subtitle: string;
  description: string;
  skyTopHex: number;
  skyHorizonHex: number;
  fogHex: number;
  fogDensity: number;
  sunHex: number;
  groundPrimaryHex: number;
  groundSecondaryHex: number;
  rockHex: number;
  foliageHex: number;
  waterHex: number;
  hasWater: boolean;
  waterLevel: number;
  terrainAmplitude: number;
  terrainFrequency: number;
  ridgeSharpness: number;
  weatherPool: WeatherType[];
  predators: PredatorSpeciesId[];
  hazardNote: string;
  musicMood: 'serene' | 'icy' | 'canyon' | 'tropical' | 'warm' | 'intense' | 'ethereal';
  unlockDistance: number;
}

export interface AbilitySpec {
  id: DefensiveAbilityId | OffensiveAbilityId;
  category: 'defensive' | 'offensive';
  name: string;
  description: string;
  cooldownSec: number;
  staminaCost: number;
  durationSec: number;
  basePower: number;
  unlockCostFeathers: number;
  upgradeBaseCost: number;
  colorHex: string;
}

export interface PredatorSpec {
  id: PredatorSpeciesId | BossId;
  name: string;
  isBoss: boolean;
  habitatBiomes: BiomeId[];
  description: string;
  strengths: string;
  weaknesses: string;
  baseSpeed: number;
  telegraphSec: number;
  damage: number;
  maxHp: number;
  scoreReward: number;
  primaryHex: number;
  accentHex: number;
  scale: number;
  preferredPatterns: AttackPattern[];
}

export interface AccessorySpec {
  id: string;
  name: string;
  slot: 'crown' | 'collar' | 'tail_ribbon';
  costFeathers: number;
  colorHex: string;
  description: string;
}

export interface TrailSpec {
  id: string;
  name: string;
  costFeathers: number;
  colorHex: string;
  secondaryHex: string;
  description: string;
}

export interface GameSettings {
  graphics: {
    quality: GraphicsQuality;
    resolutionScale: number; // 0.65 - 1.0
    viewDistance: number; // 2 - 4 chunks forward
    shadowQuality: 'off' | 'soft' | 'high';
    vegetationDensity: number; // 0.3 - 1.0
    effectsQuality: 'low' | 'medium' | 'high';
    antiAliasing: boolean;
    ambientOcclusion: boolean;
    motionBlur: boolean;
    fpsLimit: 30 | 60 | 120;
  };
  gameplay: {
    difficulty: DifficultyLevel;
    flightSensitivity: number; // 0.5 - 2.0
    cameraSensitivity: number; // 0.5 - 2.0
    autoLevelAssist: boolean;
    aimAssist: boolean;
    predatorWarnings: boolean;
    tutorialHints: boolean;
  };
  controls: {
    leftHanded: boolean;
    buttonSize: number; // 0.8 - 1.3
    buttonVerticalOffset: number; // 0 - 40 px
    swipeSensitivity: number; // 0.5 - 2.0
    hapticIntensity: number; // 0 - 1
  };
  audio: {
    master: number;
    music: number;
    environment: number;
    bird: number;
    predator: number;
    ui: number;
    muted: boolean;
  };
  accessibility: {
    colorblindIndicators: boolean;
    textScale: number; // 0.9 - 1.25
    reducedMotion: boolean;
    cameraShake: boolean;
    visualAudioWarnings: boolean;
    simplifiedControls: boolean;
  };
  language: AppLanguage;
}

export interface MissionProgress {
  id: string;
  title: string;
  description: string;
  target: number;
  progress: number;
  rewardFeathers: number;
  rewardCrystals: number;
  claimed: boolean;
  kind: 'distance' | 'feathers' | 'dodges' | 'predators_repelled' | 'biomes' | 'bosses';
  period: 'story' | 'daily' | 'weekly';
}

export interface AchievementSpec {
  id: string;
  title: string;
  description: string;
  rewardFeathers: number;
  unlocked: boolean;
  unlockedAt?: number;
}

export interface LeaderboardEntry {
  id: string;
  pilotName: string;
  birdId: BirdSpeciesId;
  mode: GameModeId;
  score: number;
  distance: number;
  biomeReached: BiomeId;
  timestamp: number;
}

export interface SaveData {
  version: number;
  feathers: number;
  crystals: number;
  artifacts: number;
  hiddenEggs: number;
  totalDistance: number;
  bestScore: number;
  bestDistance: number;
  totalFlights: number;
  selectedBird: BirdSpeciesId;
  unlockedBirds: BirdSpeciesId[];
  birdCustomization: Record<
    BirdSpeciesId,
    {
      primaryColor: string;
      secondaryColor: string;
      accentColor: string;
      accessoryId: string;
      trailId: string;
    }
  >;
  unlockedAccessories: string[];
  unlockedTrails: string[];
  equippedDefensive: DefensiveAbilityId;
  equippedOffensive: OffensiveAbilityId;
  unlockedAbilities: (DefensiveAbilityId | OffensiveAbilityId)[];
  abilityLevels: Record<string, number>;
  discoveredBiomes: BiomeId[];
  predatorEncounters: Record<string, { seen: number; defeated: number; dodged: number }>;
  missions: MissionProgress[];
  achievements: AchievementSpec[];
  leaderboard: LeaderboardEntry[];
  completedChallenges: string[];
  settings: GameSettings;
}

export const MODE_FINISH_METERS: Record<GameModeId, number> = {
  endless: 5000,
  gauntlet: 3000,
  hunt: 4000,
  zen: 5000,
  adventure: 3500,
  challenge: 1000,
};

export interface HUDTelemetry {
  score: number;
  distance: number;
  finishDistanceMeters: number;
  distanceToFinishMeters: number;
  finishBearingDeg: number;
  headingDeg: number;
  altitude: number;
  altitudeAgl: number;
  speedKmh: number;
  isLanded: boolean;
  canLand: boolean;
  health: number;
  maxHealth: number;
  stamina: number;
  maxStamina: number;
  shield: number;
  maxShield: number;
  comboMultiplier: number;
  comboTimer: number;
  chainCount: number;
  surgeCharge: number; // 0..100 Apex Surge ultimate
  isSkimming: boolean;
  machBoostTimer: number;
  gauntletTimeRemaining: number | null;
  gauntletCheckpoints: number;
  predatorsCleared: number;
  feathersCollected: number;
  crystalsCollected: number;
  artifactsCollected: number;
  biomeId: BiomeId;
  biomeName: string;
  nextBiomeName: string;
  biomeProgress: number;
  weather: WeatherType;
  timeOfDayLabel: string;
  defensiveCooldown: number;
  defensiveMaxCooldown: number;
  defensiveActiveRemaining: number;
  offensiveCooldown: number;
  offensiveMaxCooldown: number;
  predatorWarning: {
    active: boolean;
    directionX: number; // -1 left, 0 center, +1 right
    directionY: number;
    distance: number;
    predatorName: string;
    telegraphProgress: number; // 0..1
    pattern: AttackPattern;
    isBoss: boolean;
  } | null;
  bossHud: {
    name: string;
    hp: number;
    maxHp: number;
    phase: number;
  } | null;
  activeEncounter: {
    kind: EncounterKind;
    title: string;
    subtitle: string;
    progress: number;
    target: number;
    timeRemaining: number;
  } | null;
  evasionBanner: {
    rank: EvasionRank;
    bonusScore: number;
    timestamp: number;
  } | null;
  statusBanner: {
    text: string;
    tone: 'info' | 'warn' | 'good' | 'boss';
    timestamp: number;
  } | null;
  challengeProgress: {
    title: string;
    objective: string;
    progress: number;
    target: number;
    timeRemaining: number;
  } | null;
}

export interface RunSummary {
  mode: GameModeId;
  birdId: BirdSpeciesId;
  score: number;
  distance: number;
  feathersEarned: number;
  crystalsEarned: number;
  artifactsEarned: number;
  dodgesCount: number;
  perfectDodgesCount: number;
  predatorsRepelled: number;
  bossesDefeated: number;
  biomesVisited: BiomeId[];
  causeOfEnd: 'defeated' | 'completed' | 'retired';
  newBestScore: boolean;
  newBestDistance: boolean;
  durationSec: number;
}

export const BIRD_SPECIES: BirdSpeciesSpec[] = [
  {
    id: 'sparrow',
    name: 'Crested Sparrow',
    title: 'Agile Canyon Hopper',
    description: 'Nimble starter songbird with responsive lateral snaps and balanced glide.',
    unlockCostFeathers: 0,
    unlockCostCrystals: 0,
    baseSpeed: 38,
    agility: 1.05,
    liftPower: 1.0,
    maxHealth: 100,
    maxStamina: 100,
    signatureBonus: '+15% Stamina recovery during level glides',
    defaultPrimaryColor: '#c97b42',
    defaultSecondaryColor: '#f3e5d0',
    defaultAccentColor: '#2d3748',
    wingspanScale: 1.0,
    bodyLengthScale: 1.0,
  },
  {
    id: 'hummingbird',
    name: 'Emerald Hummingbird',
    title: 'Iridescent Dart',
    description: 'Hyper-maneuverable flyer with rapid micro-flaps and tight dodge windows.',
    unlockCostFeathers: 120,
    unlockCostCrystals: 0,
    baseSpeed: 41,
    agility: 1.35,
    liftPower: 1.18,
    maxHealth: 85,
    maxStamina: 125,
    signatureBonus: 'Extended Perfect Dodge window (+35%)',
    defaultPrimaryColor: '#10b981',
    defaultSecondaryColor: '#06b6d4',
    defaultAccentColor: '#facc15',
    wingspanScale: 0.82,
    bodyLengthScale: 0.85,
  },
  {
    id: 'eagle',
    name: 'Golden Sky Eagle',
    title: 'Apex Soarer',
    description: 'Heavy wingspan built for long high-altitude glides and strong dive momentum.',
    unlockCostFeathers: 280,
    unlockCostCrystals: 4,
    baseSpeed: 43,
    agility: 0.92,
    liftPower: 1.05,
    maxHealth: 135,
    maxStamina: 110,
    signatureBonus: '+25% Offensive ability impact & knockback',
    defaultPrimaryColor: '#784824',
    defaultSecondaryColor: '#f8fafc',
    defaultAccentColor: '#f59e0b',
    wingspanScale: 1.35,
    bodyLengthScale: 1.2,
  },
  {
    id: 'owl',
    name: 'Frost Veil Owl',
    title: 'Silent Night Watcher',
    description: 'Whisper-quiet plumage dampens predator detection radius and stabilizes dives.',
    unlockCostFeathers: 420,
    unlockCostCrystals: 8,
    baseSpeed: 39,
    agility: 1.12,
    liftPower: 1.08,
    maxHealth: 115,
    maxStamina: 115,
    signatureBonus: 'Predators detect 22% later & wider telegraph cue',
    defaultPrimaryColor: '#cbd5e1',
    defaultSecondaryColor: '#475569',
    defaultAccentColor: '#fbbf24',
    wingspanScale: 1.18,
    bodyLengthScale: 1.05,
  },
  {
    id: 'parrot',
    name: 'Suncrest Macaw',
    title: 'Tropical Stormrider',
    description: 'Vibrant canopy flyer tuned for collectible magnetism and combo mastery.',
    unlockCostFeathers: 550,
    unlockCostCrystals: 12,
    baseSpeed: 42,
    agility: 1.18,
    liftPower: 1.06,
    maxHealth: 110,
    maxStamina: 120,
    signatureBonus: '+30% Collectible attraction radius & combo hold',
    defaultPrimaryColor: '#ef4444',
    defaultSecondaryColor: '#3b82f6',
    defaultAccentColor: '#facc15',
    wingspanScale: 1.12,
    bodyLengthScale: 1.08,
  },
  {
    id: 'phoenix',
    name: 'Solaris Phoenix',
    title: 'Mythic Ember Sovereign',
    description: 'Radiant sky legend with blazing trails, high cruising speed, and ember aura.',
    unlockCostFeathers: 950,
    unlockCostCrystals: 24,
    baseSpeed: 46,
    agility: 1.22,
    liftPower: 1.15,
    maxHealth: 145,
    maxStamina: 135,
    signatureBonus: 'Passive ember shield regen & +20% all scores',
    defaultPrimaryColor: '#f97316',
    defaultSecondaryColor: '#fde047',
    defaultAccentColor: '#dc2626',
    wingspanScale: 1.3,
    bodyLengthScale: 1.22,
  },
];

export const BIOME_CATALOG: BiomeConfig[] = [
  {
    id: 'emerald_forest',
    name: 'Emerald Forest',
    subtitle: 'Sun-dappled ancient canopy & winding emerald rivers',
    description:
      'Lush rolling valleys carpeted in pine and broadleaf groves, broken by curved stone arches and misting waterfalls.',
    skyTopHex: 0x265c96,
    skyHorizonHex: 0x9ec9e2,
    fogHex: 0xa6cede,
    fogDensity: 0.0014,
    sunHex: 0xfff3d6,
    groundPrimaryHex: 0x2f5936,
    groundSecondaryHex: 0x4b7040,
    rockHex: 0x5c6266,
    foliageHex: 0x264f30,
    waterHex: 0x1b5c73,
    hasWater: true,
    waterLevel: -4.5,
    terrainAmplitude: 21,
    terrainFrequency: 0.011,
    ridgeSharpness: 1.18,
    weatherPool: ['clear', 'wind_gusts', 'rain'],
    predators: ['hawk', 'raven'],
    hazardNote: 'Dense canopy spires & sudden valley gusts',
    musicMood: 'serene',
    unlockDistance: 0,
  },
  {
    id: 'frozen_highlands',
    name: 'Frozen Highlands',
    subtitle: 'Glacial peaks & crystalline alpine winds',
    description:
      'Snow-blanketed ridgelines, frozen blue fjords, and ice-clad conifers rising above crisp mountain air.',
    skyTopHex: 0x274d7a,
    skyHorizonHex: 0xc2d8eb,
    fogHex: 0xc8dceb,
    fogDensity: 0.0015,
    sunHex: 0xf4f7fc,
    groundPrimaryHex: 0xd9e4ef,
    groundSecondaryHex: 0x9ab2c7,
    rockHex: 0x4b5866,
    foliageHex: 0x284d42,
    waterHex: 0x2b6280,
    hasWater: true,
    waterLevel: -6.0,
    terrainAmplitude: 30,
    terrainFrequency: 0.013,
    ridgeSharpness: 1.45,
    weatherPool: ['snow', 'clear', 'wind_gusts'],
    predators: ['eagle_predator', 'owl_predator'],
    hazardNote: 'High-altitude ice arches & mountain eagle dives',
    musicMood: 'icy',
    unlockDistance: 450,
  },
  {
    id: 'desert_canyon',
    name: 'Desert Canyon',
    subtitle: 'Sculpted sandstone mesas & golden thermals',
    description:
      'Sweeping terracotta ridges, wind-carved natural sandstone arches, and shimmering dust thermals.',
    skyTopHex: 0x2f6496,
    skyHorizonHex: 0xe6c8a1,
    fogHex: 0xe0c19b,
    fogDensity: 0.0015,
    sunHex: 0xffe5b8,
    groundPrimaryHex: 0xb87648,
    groundSecondaryHex: 0x995331,
    rockHex: 0x7d3c25,
    foliageHex: 0x4d6b3b,
    waterHex: 0x2a6f82,
    hasWater: false,
    waterLevel: -12,
    terrainAmplitude: 27,
    terrainFrequency: 0.012,
    ridgeSharpness: 1.35,
    weatherPool: ['clear', 'sandstorm', 'wind_gusts'],
    predators: ['falcon', 'hawk'],
    hazardNote: 'High-speed falcon intercepts & canyon sandstorms',
    musicMood: 'canyon',
    unlockDistance: 950,
  },
  {
    id: 'tropical_islands',
    name: 'Tropical Islands',
    subtitle: 'Turquoise lagoons & palm-crowned sea stacks',
    description:
      'Sunlit archipelagos surrounded by clear turquoise surf, volcanic sea arches, and lush swaying palms.',
    skyTopHex: 0x2269a6,
    skyHorizonHex: 0xa6dbe6,
    fogHex: 0xacdce6,
    fogDensity: 0.0013,
    sunHex: 0xfff6e0,
    groundPrimaryHex: 0xd6c494,
    groundSecondaryHex: 0x3b7844,
    rockHex: 0x5c635c,
    foliageHex: 0x28693b,
    waterHex: 0x176f7d,
    hasWater: true,
    waterLevel: -1.8,
    terrainAmplitude: 23,
    terrainFrequency: 0.014,
    ridgeSharpness: 1.25,
    weatherPool: ['clear', 'rain'],
    predators: ['falcon', 'raven'],
    hazardNote: 'Sea-stack tunnels & monsoon squalls',
    musicMood: 'tropical',
    unlockDistance: 1500,
  },
  {
    id: 'autumn_valley',
    name: 'Autumn Valley',
    subtitle: 'Amber woodlands & harvest-lit river bends',
    description:
      'Warm crimson and ochre groves blanketing terraced hills under golden afternoon light and drifting leaves.',
    skyTopHex: 0x365582,
    skyHorizonHex: 0xe3ba91,
    fogHex: 0xdfb78e,
    fogDensity: 0.0014,
    sunHex: 0xffd9a3,
    groundPrimaryHex: 0xa16935,
    groundSecondaryHex: 0x677539,
    rockHex: 0x61554d,
    foliageHex: 0xa84824,
    waterHex: 0x296378,
    hasWater: true,
    waterLevel: -4.2,
    terrainAmplitude: 20,
    terrainFrequency: 0.011,
    ridgeSharpness: 1.15,
    weatherPool: ['clear', 'wind_gusts', 'rain'],
    predators: ['owl_predator', 'hawk', 'raven'],
    hazardNote: 'Coordinated raven flocks & dusk owl ambushes',
    musicMood: 'warm',
    unlockDistance: 2100,
  },
  {
    id: 'volcanic_lands',
    name: 'Volcanic Lands',
    subtitle: 'Basalt calderas, obsidian spires & ember updrafts',
    description:
      'Dramatic dark basalt slopes laced with glowing magma fissures, ash plumes, and cavern bat swarms.',
    skyTopHex: 0x261a21,
    skyHorizonHex: 0x823e2c,
    fogHex: 0x733527,
    fogDensity: 0.0018,
    sunHex: 0xffa66b,
    groundPrimaryHex: 0x30292b,
    groundSecondaryHex: 0x4f3028,
    rockHex: 0x1e1a1c,
    foliageHex: 0x8c3c22,
    waterHex: 0xd94616,
    hasWater: true,
    waterLevel: -5.5,
    terrainAmplitude: 32,
    terrainFrequency: 0.013,
    ridgeSharpness: 1.55,
    weatherPool: ['embers', 'wind_gusts', 'clear'],
    predators: ['giant_bat', 'falcon', 'eagle_predator'],
    hazardNote: 'Magma rivers, falling embers & Giant Bat ambushes',
    musicMood: 'intense',
    unlockDistance: 2700,
  },
  {
    id: 'sky_kingdom',
    name: 'Sky Kingdom',
    subtitle: 'Floating marble sanctuaries & aurora windways',
    description:
      'Luminous high-altitude cloud islands, weathered limestone pillars, and golden windways suspended above the horizon.',
    skyTopHex: 0x23447d,
    skyHorizonHex: 0xb3d6f0,
    fogHex: 0xb8d9f0,
    fogDensity: 0.0012,
    sunHex: 0xfff5db,
    groundPrimaryHex: 0xc2d6ce,
    groundSecondaryHex: 0x6b9e93,
    rockHex: 0xc9d3de,
    foliageHex: 0x3b8078,
    waterHex: 0x3d8ca1,
    hasWater: false,
    waterLevel: -16,
    terrainAmplitude: 26,
    terrainFrequency: 0.012,
    ridgeSharpness: 1.3,
    weatherPool: ['clear', 'wind_gusts'],
    predators: ['eagle_predator', 'falcon', 'owl_predator'],
    hazardNote: 'Floating monoliths & apex sky guardians',
    musicMood: 'ethereal',
    unlockDistance: 3300,
  },
];

export const ABILITIES_CATALOG: AbilitySpec[] = [
  // Defensive
  {
    id: 'feather_shield',
    category: 'defensive',
    name: 'Feather Shield',
    description: 'Weaves a rotating lattice of luminous feathers that absorbs incoming predator strikes and impacts.',
    cooldownSec: 12,
    staminaCost: 18,
    durationSec: 5.5,
    basePower: 55,
    unlockCostFeathers: 0,
    upgradeBaseCost: 80,
    colorHex: '#38bdf8',
  },
  {
    id: 'turbo_wings',
    category: 'defensive',
    name: 'Turbo Wings',
    description: 'Surges forward with golden slipstream lift, breaking predator locks and boosting speed.',
    cooldownSec: 10,
    staminaCost: 22,
    durationSec: 3.5,
    basePower: 1.45,
    unlockCostFeathers: 90,
    upgradeBaseCost: 90,
    colorHex: '#f59e0b',
  },
  {
    id: 'smoke_burst',
    category: 'defensive',
    name: 'Cloud Smoke Burst',
    description: 'Releases a dense mist cloud that confuses pursuing predators and forces them to break off.',
    cooldownSec: 13,
    staminaCost: 16,
    durationSec: 4.0,
    basePower: 1,
    unlockCostFeathers: 150,
    upgradeBaseCost: 100,
    colorHex: '#cbd5e1',
  },
  {
    id: 'phantom_decoy',
    category: 'defensive',
    name: 'Phantom Decoy',
    description: 'Projects a shimmering spectral mirage beside your flight path, luring predator dives away.',
    cooldownSec: 14,
    staminaCost: 20,
    durationSec: 4.5,
    basePower: 1,
    unlockCostFeathers: 240,
    upgradeBaseCost: 120,
    colorHex: '#a78bfa',
  },
  {
    id: 'guardian_aura',
    category: 'defensive',
    name: 'Guardian Aura',
    description: 'Bathes the bird in restorative sky-light, steadily healing health and deflecting minor grazes.',
    cooldownSec: 18,
    staminaCost: 25,
    durationSec: 5.0,
    basePower: 28,
    unlockCostFeathers: 340,
    upgradeBaseCost: 140,
    colorHex: '#34d399',
  },
  // Offensive
  {
    id: 'sonic_pulse',
    category: 'offensive',
    name: 'Sonic Pulse',
    description: 'Emits an expanding resonant screech that stuns nearby predators and interrupts telegraphed dives.',
    cooldownSec: 7,
    staminaCost: 15,
    durationSec: 0.8,
    basePower: 38,
    unlockCostFeathers: 0,
    upgradeBaseCost: 75,
    colorHex: '#22d3ee',
  },
  {
    id: 'wind_blast',
    category: 'offensive',
    name: 'Gale Wind Blast',
    description: 'Sweeps a high-pressure wing vortex forward, knocking predators off-course and clearing light hazards.',
    cooldownSec: 6.5,
    staminaCost: 16,
    durationSec: 1.0,
    basePower: 46,
    unlockCostFeathers: 110,
    upgradeBaseCost: 90,
    colorHex: '#60a5fa',
  },
  {
    id: 'feather_dart',
    category: 'offensive',
    name: 'Quill Volley',
    description: 'Launches homing golden feather darts toward locked-on predators ahead.',
    cooldownSec: 5.5,
    staminaCost: 14,
    durationSec: 1.4,
    basePower: 52,
    unlockCostFeathers: 180,
    upgradeBaseCost: 110,
    colorHex: '#fbbf24',
  },
  {
    id: 'electric_burst',
    category: 'offensive',
    name: 'Storm Static Burst',
    description: 'Discharges crackling sky-static around your wings, chaining damage across raven swarms.',
    cooldownSec: 9,
    staminaCost: 20,
    durationSec: 1.1,
    basePower: 64,
    unlockCostFeathers: 280,
    upgradeBaseCost: 130,
    colorHex: '#818cf8',
  },
  {
    id: 'phoenix_burst',
    category: 'offensive',
    name: 'Solar Flare Nova',
    description: 'Unleashes a radiant wave of solar embers that heavily damages bosses and restores stamina on hit.',
    cooldownSec: 12,
    staminaCost: 24,
    durationSec: 1.4,
    basePower: 88,
    unlockCostFeathers: 420,
    upgradeBaseCost: 160,
    colorHex: '#fb7185',
  },
  {
    id: 'companion_assist',
    category: 'offensive',
    name: 'Wingmate Assist',
    description: 'Summons an allied swift falcon to intercept attackers and guard your flank for 8 seconds.',
    cooldownSec: 15,
    staminaCost: 22,
    durationSec: 8.0,
    basePower: 34,
    unlockCostFeathers: 360,
    upgradeBaseCost: 150,
    colorHex: '#4ade80',
  },
];

export const PREDATOR_CATALOG: PredatorSpec[] = [
  {
    id: 'hawk',
    name: 'Red-Tail Skyhawk',
    isBoss: false,
    habitatBiomes: ['emerald_forest', 'desert_canyon', 'autumn_valley'],
    description: 'Relentless aerial hunter that climbs above the flight corridor before executing steep diving strikes.',
    strengths: 'Accurate vertical dive tracking and persistent pursuit.',
    weaknesses: 'Vulnerable to lateral dodges during final dive telegraph.',
    baseSpeed: 46,
    telegraphSec: 1.15,
    damage: 20,
    maxHp: 60,
    scoreReward: 150,
    primaryHex: 0x6e4327,
    accentHex: 0xc27d42,
    scale: 1.25,
    preferredPatterns: ['dive', 'rear_pursuit'],
  },
  {
    id: 'falcon',
    name: 'Peregrine Interceptor',
    isBoss: false,
    habitatBiomes: ['desert_canyon', 'tropical_islands', 'volcanic_lands', 'sky_kingdom'],
    description: 'Razor-fast predator specializing in high-velocity side-interception passes and sudden feints.',
    strengths: 'Explosive burst speed across lateral airspace.',
    weaknesses: 'Overshoots cleanly when countered by a timed dive or barrel roll.',
    baseSpeed: 54,
    telegraphSec: 0.95,
    damage: 22,
    maxHp: 55,
    scoreReward: 190,
    primaryHex: 0x3b4959,
    accentHex: 0xd9d3c7,
    scale: 1.18,
    preferredPatterns: ['side_intercept', 'fake_feint'],
  },
  {
    id: 'eagle_predator',
    name: 'Alpine Crag Eagle',
    isBoss: false,
    habitatBiomes: ['frozen_highlands', 'volcanic_lands', 'sky_kingdom'],
    description: 'Heavy mountain sovereign capable of armored multi-stage swoops and powerful wing-gust knocks.',
    strengths: 'High health pool and punishing direct collision force.',
    weaknesses: 'Slower turn rate; Sonic Pulse or Wind Blast breaks its dive lock.',
    baseSpeed: 45,
    telegraphSec: 1.25,
    damage: 28,
    maxHp: 95,
    scoreReward: 240,
    primaryHex: 0x453124,
    accentHex: 0xded4c3,
    scale: 1.55,
    preferredPatterns: ['dive', 'multi_stage'],
  },
  {
    id: 'owl_predator',
    name: 'Shadowcrest Owl',
    isBoss: false,
    habitatBiomes: ['frozen_highlands', 'autumn_valley', 'sky_kingdom'],
    description: 'Stealth nocturnal ambush hunter that shadows from blind spots with minimal sound until striking.',
    strengths: 'Silent approach from upper/rear angles.',
    weaknesses: 'Low poise; bright abilities like Phoenix Burst or Sonic Pulse repel instantly.',
    baseSpeed: 44,
    telegraphSec: 1.05,
    damage: 24,
    maxHp: 65,
    scoreReward: 210,
    primaryHex: 0x6b7075,
    accentHex: 0xc2b9a7,
    scale: 1.3,
    preferredPatterns: ['ambush', 'dive'],
  },
  {
    id: 'raven',
    name: 'Stormcrow Marauder',
    isBoss: false,
    habitatBiomes: ['emerald_forest', 'tropical_islands', 'autumn_valley'],
    description: 'Clever flock hunter that coordinates pincer movements with nearby ravens.',
    strengths: 'Group pincer attacks compress lateral flight space.',
    weaknesses: 'Individually fragile; Electric Burst and Wind Blast scatter the flock.',
    baseSpeed: 43,
    telegraphSec: 1.1,
    damage: 15,
    maxHp: 40,
    scoreReward: 130,
    primaryHex: 0x1e242b,
    accentHex: 0x3b4454,
    scale: 1.08,
    preferredPatterns: ['group_swarm', 'side_intercept'],
  },
  {
    id: 'giant_bat',
    name: 'Obsidian Cavern Bat',
    isBoss: false,
    habitatBiomes: ['volcanic_lands'],
    description: 'Erratic leathery predator emerging near basalt arches with zigzagging sonic rushes.',
    strengths: 'Unpredictable altitude oscillations during approach.',
    weaknesses: 'Disoriented by Sonic Pulse and bright flare attacks.',
    baseSpeed: 47,
    telegraphSec: 1.0,
    damage: 21,
    maxHp: 58,
    scoreReward: 200,
    primaryHex: 0x2b1e24,
    accentHex: 0x5c3638,
    scale: 1.35,
    preferredPatterns: ['ambush', 'fake_feint'],
  },
  // Bosses
  {
    id: 'mountain_king',
    name: 'Mountain King — Dread Condor',
    isBoss: true,
    habitatBiomes: ['frozen_highlands', 'desert_canyon', 'sky_kingdom'],
    description: 'Colossal crowned raptor commanding the high peaks across three escalating combat phases.',
    strengths: 'Sweeping multi-vector dive barrages and armored wingbeats.',
    weaknesses: 'Brief recovery hover after every 3rd dive exposes its crest to offensive bursts.',
    baseSpeed: 48,
    telegraphSec: 1.25,
    damage: 30,
    maxHp: 280,
    scoreReward: 1200,
    primaryHex: 0x38281e,
    accentHex: 0xba8b4a,
    scale: 2.35,
    preferredPatterns: ['multi_stage', 'dive', 'side_intercept'],
  },
  {
    id: 'night_stalker',
    name: 'Night Stalker — Abyssal Owl',
    isBoss: true,
    habitatBiomes: ['autumn_valley', 'volcanic_lands'],
    description: 'Ancient phantom predator that cloaks in dusk mist before launching twin-angle ambush strikes.',
    strengths: 'Deceptive feint dives followed by sudden lateral sweeps.',
    weaknesses: 'Sonic Pulse reveals and stuns it mid-cloak for bonus damage.',
    baseSpeed: 50,
    telegraphSec: 1.1,
    damage: 28,
    maxHp: 260,
    scoreReward: 1350,
    primaryHex: 0x252a38,
    accentHex: 0x7691ab,
    scale: 2.2,
    preferredPatterns: ['ambush', 'fake_feint', 'multi_stage'],
  },
  {
    id: 'raven_swarm',
    name: 'The Raven Swarm — Flock Sovereign',
    isBoss: true,
    habitatBiomes: ['emerald_forest', 'tropical_islands', 'autumn_valley'],
    description: 'A synchronized tempest of armored storm-ravens led by an obsidian matriarch.',
    strengths: 'Alternating wave walls and tight corridor pincers.',
    weaknesses: 'AoE abilities deal multiplied damage across the tightly packed formation.',
    baseSpeed: 47,
    telegraphSec: 1.2,
    damage: 24,
    maxHp: 240,
    scoreReward: 1150,
    primaryHex: 0x161b24,
    accentHex: 0x4c536e,
    scale: 2.05,
    preferredPatterns: ['group_swarm', 'multi_stage'],
  },
];

export const ACCESSORIES_CATALOG: AccessorySpec[] = [
  {
    id: 'none',
    name: 'Natural Plumage',
    slot: 'crown',
    costFeathers: 0,
    colorHex: '#94a3b8',
    description: 'Clean unadorned wild bird silhouette.',
  },
  {
    id: 'sun_crest',
    name: 'Solar Crown Crest',
    slot: 'crown',
    costFeathers: 75,
    colorHex: '#fbbf24',
    description: 'Radiant golden crest feathers worn by canyon champions.',
  },
  {
    id: 'sky_scarf',
    name: 'Zephyr Collar',
    slot: 'collar',
    costFeathers: 110,
    colorHex: '#38bdf8',
    description: 'Woven azure wind-band fluttering softly around the neck.',
  },
  {
    id: 'jade_amulet',
    name: 'Emerald Talon Charm',
    slot: 'collar',
    costFeathers: 160,
    colorHex: '#10b981',
    description: 'Polished forest jade crest ornament.',
  },
  {
    id: 'ribbon_tail',
    name: 'Aurora Tail Streamers',
    slot: 'tail_ribbon',
    costFeathers: 210,
    colorHex: '#e879f9',
    description: 'Twin ceremonial tail ribbons catching high-altitude winds.',
  },
];

export const TRAILS_CATALOG: TrailSpec[] = [
  {
    id: 'wind_wisp',
    name: 'Pure Slipstream',
    costFeathers: 0,
    colorHex: '#e2e8f0',
    secondaryHex: '#94a3b8',
    description: 'Crisp aerodynamic wingtip condensation lines.',
  },
  {
    id: 'emerald_leaf',
    name: 'Canopy Breeze',
    costFeathers: 85,
    colorHex: '#34d399',
    secondaryHex: '#a7f3d0',
    description: 'Vibrant emerald mist sparkling off each wingbeat.',
  },
  {
    id: 'solar_gold',
    name: 'Gilded Sunstream',
    costFeathers: 140,
    colorHex: '#fbbf24',
    secondaryHex: '#fef08a',
    description: 'Warm golden shimmer left behind during dives and bursts.',
  },
  {
    id: 'frost_crystal',
    name: 'Glacial Shimmer',
    costFeathers: 180,
    colorHex: '#38bdf8',
    secondaryHex: '#e0f2fe',
    description: 'Icy cyan vapor trail inspired by the Frozen Highlands.',
  },
  {
    id: 'ember_wake',
    name: 'Volcanic Ember Wake',
    costFeathers: 260,
    colorHex: '#f97316',
    secondaryHex: '#ef4444',
    description: 'Glowing cinder sparks cascading from wingtip vortices.',
  },
];

export interface ChallengeCourse {
  id: string;
  title: string;
  biomeId: BiomeId;
  objectiveLabel: string;
  objectiveType: 'distance' | 'feathers' | 'dodges';
  target: number;
  timeLimitSec: number;
  rewardFeathers: number;
  rewardCrystals: number;
  description: string;
}

export const CHALLENGE_COURSES: ChallengeCourse[] = [
  {
    id: 'canyon_slalom',
    title: 'Sandstone Slalom',
    biomeId: 'desert_canyon',
    objectiveLabel: 'Fly 900m through Canyon arches',
    objectiveType: 'distance',
    target: 900,
    timeLimitSec: 55,
    rewardFeathers: 110,
    rewardCrystals: 2,
    description: 'Thread natural desert arches under fierce falcon interception pressure.',
  },
  {
    id: 'glacier_evasion',
    title: 'Alpine Evasion Trial',
    biomeId: 'frozen_highlands',
    objectiveLabel: 'Perform 5 Precision Dodges',
    objectiveType: 'dodges',
    target: 5,
    timeLimitSec: 65,
    rewardFeathers: 150,
    rewardCrystals: 3,
    description: 'Bait Alpine Crag Eagles and Owls into late-second dodges above frozen peaks.',
  },
  {
    id: 'sky_harvest',
    title: 'Cloud Spire Expedition',
    biomeId: 'sky_kingdom',
    objectiveLabel: 'Soar 1100m across Cloud Spires',
    objectiveType: 'distance',
    target: 1100,
    timeLimitSec: 60,
    rewardFeathers: 190,
    rewardCrystals: 4,
    description: 'Ride high-altitude sky currents across floating limestone sanctuaries before time expires.',
  },
];

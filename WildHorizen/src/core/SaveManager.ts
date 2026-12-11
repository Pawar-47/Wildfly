import {
  AchievementSpec,
  BIRD_SPECIES,
  BirdSpeciesId,
  MissionProgress,
  SaveData,
} from './types';
import { createDefaultSettings } from './SettingsManager';
import { AndroidBridge } from '../platform/AndroidBridge';

const SAVE_STORAGE_KEY = 'skybound_wild_horizons_save_v1';

export function createInitialMissions(): MissionProgress[] {
  return [
    {
      id: 'm_first_horizon',
      title: 'Horizon Explorer',
      description: 'Fly a cumulative 1,500m across wild skies.',
      target: 1500,
      progress: 0,
      rewardFeathers: 60,
      rewardCrystals: 1,
      claimed: false,
      kind: 'distance',
      period: 'story',
    },
    {
      id: 'm_feather_gather',
      title: 'Gilded Harvester',
      description: 'Collect 45 Golden Feathers during flights.',
      target: 45,
      progress: 0,
      rewardFeathers: 75,
      rewardCrystals: 2,
      claimed: false,
      kind: 'feathers',
      period: 'daily',
    },
    {
      id: 'm_wind_dancer',
      title: 'Wind Dancer',
      description: 'Execute 8 successful predator dodges.',
      target: 8,
      progress: 0,
      rewardFeathers: 90,
      rewardCrystals: 2,
      claimed: false,
      kind: 'dodges',
      period: 'daily',
    },
    {
      id: 'm_sky_defender',
      title: 'Talon Counterstrike',
      description: 'Repel 5 aggressive predators with abilities.',
      target: 5,
      progress: 0,
      rewardFeathers: 120,
      rewardCrystals: 3,
      claimed: false,
      kind: 'predators_repelled',
      period: 'weekly',
    },
    {
      id: 'm_biome_cartographer',
      title: 'Seven Horizons',
      description: 'Discover 4 distinct biomes in Adventure or Endless flights.',
      target: 4,
      progress: 1,
      rewardFeathers: 180,
      rewardCrystals: 5,
      claimed: false,
      kind: 'biomes',
      period: 'story',
    },
    {
      id: 'm_boss_slayer',
      title: 'Sovereign Challenger',
      description: 'Defeat an Elite Sky Boss in battle.',
      target: 1,
      progress: 0,
      rewardFeathers: 250,
      rewardCrystals: 8,
      claimed: false,
      kind: 'bosses',
      period: 'weekly',
    },
  ];
}

export function createInitialAchievements(): AchievementSpec[] {
  return [
    {
      id: 'ach_maiden_flight',
      title: 'First Wingbeats',
      description: 'Complete your inaugural flight in Wild Horizons.',
      rewardFeathers: 40,
      unlocked: false,
    },
    {
      id: 'ach_perfect_dodge',
      title: 'Feather-Hair Margin',
      description: 'Execute a Perfect Dodge or Master Evasion.',
      rewardFeathers: 75,
      unlocked: false,
    },
    {
      id: 'ach_three_biomes',
      title: 'Continental Wanderer',
      description: 'Reach 3 distinct biomes across your adventures.',
      rewardFeathers: 120,
      unlocked: false,
    },
    {
      id: 'ach_five_k',
      title: 'High Horizon Pioneer',
      description: 'Achieve a score above 5,000 in a single flight.',
      rewardFeathers: 160,
      unlocked: false,
    },
    {
      id: 'ach_flock_collector',
      title: 'Avian Sanctuary',
      description: 'Unlock 3 distinct bird species.',
      rewardFeathers: 200,
      unlocked: false,
    },
    {
      id: 'ach_boss_victor',
      title: 'Apex Aerialist',
      description: 'Overcome an Elite Boss encounter.',
      rewardFeathers: 300,
      unlocked: false,
    },
  ];
}

export function createFreshSaveData(): SaveData {
  const customization = {} as SaveData['birdCustomization'];
  for (const b of BIRD_SPECIES) {
    customization[b.id] = {
      primaryColor: b.defaultPrimaryColor,
      secondaryColor: b.defaultSecondaryColor,
      accentColor: b.defaultAccentColor,
      accessoryId: 'none',
      trailId: 'wind_wisp',
    };
  }

  return {
    version: 1,
    feathers: 95,
    crystals: 2,
    artifacts: 0,
    hiddenEggs: 0,
    totalDistance: 0,
    bestScore: 0,
    bestDistance: 0,
    totalFlights: 0,
    selectedBird: 'sparrow',
    unlockedBirds: ['sparrow'],
    birdCustomization: customization,
    unlockedAccessories: ['none'],
    unlockedTrails: ['wind_wisp'],
    equippedDefensive: 'feather_shield',
    equippedOffensive: 'sonic_pulse',
    unlockedAbilities: ['feather_shield', 'sonic_pulse'],
    abilityLevels: {
      feather_shield: 1,
      sonic_pulse: 1,
    },
    discoveredBiomes: ['emerald_forest'],
    predatorEncounters: {},
    missions: createInitialMissions(),
    achievements: createInitialAchievements(),
    leaderboard: [
      {
        id: 'seed_1',
        pilotName: 'Kestrel Aria',
        birdId: 'eagle',
        mode: 'endless',
        score: 4820,
        distance: 1940,
        biomeReached: 'tropical_islands',
        timestamp: Date.now() - 86400000 * 3,
      },
      {
        id: 'seed_2',
        pilotName: 'Zephyr Kai',
        birdId: 'hummingbird',
        mode: 'adventure',
        score: 3250,
        distance: 1320,
        biomeReached: 'desert_canyon',
        timestamp: Date.now() - 86400000 * 2,
      },
      {
        id: 'seed_3',
        pilotName: 'Frostwing Rin',
        birdId: 'owl',
        mode: 'endless',
        score: 2140,
        distance: 880,
        biomeReached: 'frozen_highlands',
        timestamp: Date.now() - 86400000,
      },
    ],
    completedChallenges: [],
    settings: createDefaultSettings(),
  };
}

export class SaveManager {
  public static load(): SaveData {
    const fresh = createFreshSaveData();
    const raw = AndroidBridge.loadPersistent(SAVE_STORAGE_KEY);
    if (!raw) return fresh;

    try {
      const parsed = JSON.parse(raw) as Partial<SaveData>;
      return {
        ...fresh,
        ...parsed,
        birdCustomization: {
          ...fresh.birdCustomization,
          ...(parsed.birdCustomization ?? {}),
        },
        settings: {
          ...fresh.settings,
          ...(parsed.settings ?? {}),
          graphics: { ...fresh.settings.graphics, ...(parsed.settings?.graphics ?? {}) },
          gameplay: { ...fresh.settings.gameplay, ...(parsed.settings?.gameplay ?? {}) },
          controls: { ...fresh.settings.controls, ...(parsed.settings?.controls ?? {}) },
          audio: { ...fresh.settings.audio, ...(parsed.settings?.audio ?? {}) },
          accessibility: { ...fresh.settings.accessibility, ...(parsed.settings?.accessibility ?? {}) },
        },
      };
    } catch {
      return fresh;
    }
  }

  public static save(data: SaveData): void {
    try {
      AndroidBridge.savePersistent(SAVE_STORAGE_KEY, JSON.stringify(data));
    } catch {
      // Ignore serialization issues
    }
  }

  public static resetAll(): SaveData {
    const fresh = createFreshSaveData();
    SaveManager.save(fresh);
    return fresh;
  }

  public static exportJson(data: SaveData): string {
    return JSON.stringify(data, null, 2);
  }
}

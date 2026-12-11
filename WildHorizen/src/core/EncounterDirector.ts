import { BiomeId, BossId, EncounterKind, GameModeId, PredatorSpeciesId } from './types';
import { PredatorAIManager } from './PredatorAIManager';

export interface ActiveEncounterState {
  kind: EncounterKind;
  title: string;
  subtitle: string;
  progress: number;
  target: number;
  timeRemaining: number;
  rewardFeathers: number;
  rewardScore: number;
}

export class EncounterDirector {
  public activeEncounter: ActiveEncounterState | null = null;
  public bossesDefeated = 0;

  private nextEncounterDist = 360;
  private nextBossDist = 1150;
  private encounterIndex = 0;

  public reset(): void {
    this.activeEncounter = null;
    this.bossesDefeated = 0;
    this.nextEncounterDist = 360;
    this.nextBossDist = 1150;
    this.encounterIndex = 0;
  }

  public update(
    dt: number,
    mode: GameModeId,
    distanceMeters: number,
    biomeId: BiomeId,
    playerX: number,
    playerY: number,
    playerZ: number,
    playerHeading: number,
    predatorAI: PredatorAIManager
  ): {
    completedEncounter: ActiveEncounterState | null;
    startedBanner: string | null;
    isBossEvent: boolean;
  } {
    let completedEncounter: ActiveEncounterState | null = null;
    let startedBanner: string | null = null;
    let isBossEvent = false;

    if (mode === 'zen' || mode === 'challenge') {
      return { completedEncounter, startedBanner, isBossEvent };
    }

    // Update active timed encounter
    if (this.activeEncounter) {
      this.activeEncounter.timeRemaining -= dt;

      if (
        this.activeEncounter.kind === 'escape_challenge' ||
        this.activeEncounter.kind === 'flock_protection' ||
        this.activeEncounter.kind === 'nest_rescue'
      ) {
        this.activeEncounter.progress = Math.min(
          this.activeEncounter.target,
          this.activeEncounter.progress + dt
        );
      }

      if (this.activeEncounter.progress >= this.activeEncounter.target) {
        completedEncounter = { ...this.activeEncounter };
        this.activeEncounter = null;
      } else if (this.activeEncounter.timeRemaining <= 0) {
        this.activeEncounter = null;
      }
      return { completedEncounter, startedBanner, isBossEvent };
    }

    // Trigger Elite Boss Showdown at milestone distances
    if (distanceMeters >= this.nextBossDist) {
      const bossId = this.pickBossForBiome(biomeId);
      const boss = predatorAI.spawnPredator(bossId, playerX, playerY, playerZ, playerHeading, 0);
      this.activeEncounter = {
        kind: 'predator_showdown',
        title: `Boss: ${boss.spec.name}`,
        subtitle: 'Evade multi-phase dives & strike with offensive abilities!',
        progress: 0,
        target: 1,
        timeRemaining: 55,
        rewardFeathers: 45,
        rewardScore: boss.spec.scoreReward,
      };
      this.nextBossDist = distanceMeters + 1350;
      this.nextEncounterDist = distanceMeters + 420;
      startedBanner = `${boss.spec.name} Enters the Sky!`;
      isBossEvent = true;
      return { completedEncounter, startedBanner, isBossEvent };
    }

    // Trigger Dynamic Special Encounters
    if (distanceMeters >= this.nextEncounterDist) {
      this.nextEncounterDist = distanceMeters + 380;
      const rotation: EncounterKind[] = [
        'predator_hunt',
        'escape_challenge',
        'flock_protection',
        'nest_rescue',
        'hidden_cave',
        'rare_treasure',
      ];
      const kind = rotation[this.encounterIndex % rotation.length];
      this.encounterIndex++;

      if (kind === 'predator_hunt') {
        const hunter: PredatorSpeciesId = biomeId === 'desert_canyon' ? 'falcon' : 'hawk';
        predatorAI.spawnPredator(hunter, playerX, playerY, playerZ, playerHeading, -14);
        this.activeEncounter = {
          kind,
          title: 'Predator Hunt Sequence',
          subtitle: 'Repel or dodge the pursuing hunter 2 times',
          progress: 0,
          target: 2,
          timeRemaining: 24,
          rewardFeathers: 18,
          rewardScore: 450,
        };
      } else if (kind === 'escape_challenge') {
        predatorAI.spawnSwarmGroup(biomeId, playerX, playerY, playerZ, playerHeading);
        this.activeEncounter = {
          kind,
          title: 'Escape Challenge',
          subtitle: 'Survive 14s against twin interceptors',
          progress: 0,
          target: 14,
          timeRemaining: 16,
          rewardFeathers: 20,
          rewardScore: 500,
        };
      } else if (kind === 'flock_protection') {
        predatorAI.spawnPredator('raven', playerX, playerY, playerZ, playerHeading, 12);
        this.activeEncounter = {
          kind,
          title: 'Flock Protection',
          subtitle: 'Escort migrating songbirds safely for 12s',
          progress: 0,
          target: 12,
          timeRemaining: 14,
          rewardFeathers: 22,
          rewardScore: 520,
        };
      } else if (kind === 'nest_rescue') {
        this.activeEncounter = {
          kind,
          title: 'Cliff Nest Rescue',
          subtitle: 'Hold altitude & collect 4 feathers along the ridge',
          progress: 0,
          target: 4,
          timeRemaining: 18,
          rewardFeathers: 24,
          rewardScore: 550,
        };
      } else if (kind === 'hidden_cave') {
        this.activeEncounter = {
          kind,
          title: 'Hidden Cavern Passage',
          subtitle: 'Thread an arch or perform 2 dodges in the gorge',
          progress: 0,
          target: 2,
          timeRemaining: 20,
          rewardFeathers: 20,
          rewardScore: 480,
        };
      } else {
        this.activeEncounter = {
          kind: 'rare_treasure',
          title: 'Rare Sky Treasure',
          subtitle: 'Gather 5 sky collectibles before the wind shifts',
          progress: 0,
          target: 5,
          timeRemaining: 18,
          rewardFeathers: 25,
          rewardScore: 600,
        };
      }

      startedBanner = this.activeEncounter.title;
    }

    return { completedEncounter, startedBanner, isBossEvent };
  }

  public notifyEvent(
    eventType: 'dodge' | 'collectible' | 'predator_repelled' | 'boss_defeated'
  ): void {
    if (!this.activeEncounter) return;
    const k = this.activeEncounter.kind;
    if (
      (k === 'predator_hunt' && (eventType === 'dodge' || eventType === 'predator_repelled')) ||
      (k === 'hidden_cave' && eventType === 'dodge') ||
      ((k === 'nest_rescue' || k === 'rare_treasure') && eventType === 'collectible')
    ) {
      this.activeEncounter.progress = Math.min(
        this.activeEncounter.target,
        this.activeEncounter.progress + 1
      );
    } else if (k === 'predator_showdown' && eventType === 'boss_defeated') {
      this.activeEncounter.progress = 1;
      this.bossesDefeated++;
    }
  }

  private pickBossForBiome(biomeId: BiomeId): BossId {
    if (biomeId === 'frozen_highlands' || biomeId === 'desert_canyon' || biomeId === 'sky_kingdom') {
      return 'mountain_king';
    }
    if (biomeId === 'volcanic_lands' || biomeId === 'autumn_valley') {
      return 'night_stalker';
    }
    return 'raven_swarm';
  }
}

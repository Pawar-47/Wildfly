import {
  ABILITIES_CATALOG,
  ACCESSORIES_CATALOG,
  BIRD_SPECIES,
  BirdSpeciesId,
  DefensiveAbilityId,
  OffensiveAbilityId,
  RunSummary,
  SaveData,
  TRAILS_CATALOG,
} from './types';
import { SaveManager } from './SaveManager';

export class ProgressionManager {
  public static unlockOrSelectBird(
    save: SaveData,
    birdId: BirdSpeciesId
  ): { save: SaveData; ok: boolean; message: string } {
    const spec = BIRD_SPECIES.find((b) => b.id === birdId);
    if (!spec) return { save, ok: false, message: 'Unknown bird species' };

    if (save.unlockedBirds.includes(birdId)) {
      const next = { ...save, selectedBird: birdId };
      SaveManager.save(next);
      return { save: next, ok: true, message: `${spec.name} selected for flight.` };
    }

    if (save.feathers < spec.unlockCostFeathers || save.crystals < spec.unlockCostCrystals) {
      return {
        save,
        ok: false,
        message: `Requires ${spec.unlockCostFeathers} Feathers & ${spec.unlockCostCrystals} Crystals.`,
      };
    }

    const unlockedBirds = [...save.unlockedBirds, birdId];
    const next: SaveData = {
      ...save,
      feathers: save.feathers - spec.unlockCostFeathers,
      crystals: save.crystals - spec.unlockCostCrystals,
      unlockedBirds,
      selectedBird: birdId,
    };

    ProgressionManager.evaluateAchievements(next);
    SaveManager.save(next);
    return { save: next, ok: true, message: `Unlocked ${spec.name}!` };
  }

  public static unlockOrUpgradeAbility(
    save: SaveData,
    abilityId: DefensiveAbilityId | OffensiveAbilityId
  ): { save: SaveData; ok: boolean; message: string } {
    const spec = ABILITIES_CATALOG.find((a) => a.id === abilityId);
    if (!spec) return { save, ok: false, message: 'Unknown ability.' };

    const isUnlocked = save.unlockedAbilities.includes(abilityId);
    if (!isUnlocked) {
      if (save.feathers < spec.unlockCostFeathers) {
        return { save, ok: false, message: `Need ${spec.unlockCostFeathers} Golden Feathers.` };
      }
      const next: SaveData = {
        ...save,
        feathers: save.feathers - spec.unlockCostFeathers,
        unlockedAbilities: [...save.unlockedAbilities, abilityId],
        abilityLevels: { ...save.abilityLevels, [abilityId]: 1 },
        equippedDefensive:
          spec.category === 'defensive' ? (abilityId as DefensiveAbilityId) : save.equippedDefensive,
        equippedOffensive:
          spec.category === 'offensive' ? (abilityId as OffensiveAbilityId) : save.equippedOffensive,
      };
      SaveManager.save(next);
      return { save: next, ok: true, message: `${spec.name} unlocked and equipped!` };
    }

    const currentLevel = save.abilityLevels[abilityId] ?? 1;
    if (currentLevel >= 5) {
      return { save, ok: false, message: `${spec.name} is already at Max Level 5.` };
    }
    const cost = Math.round(spec.upgradeBaseCost * Math.pow(1.45, currentLevel - 1));
    if (save.feathers < cost) {
      return { save, ok: false, message: `Upgrade requires ${cost} Golden Feathers.` };
    }

    const next: SaveData = {
      ...save,
      feathers: save.feathers - cost,
      abilityLevels: { ...save.abilityLevels, [abilityId]: currentLevel + 1 },
    };
    SaveManager.save(next);
    return { save: next, ok: true, message: `${spec.name} upgraded to Level ${currentLevel + 1}!` };
  }

  public static equipAbility(
    save: SaveData,
    abilityId: DefensiveAbilityId | OffensiveAbilityId
  ): SaveData {
    const spec = ABILITIES_CATALOG.find((a) => a.id === abilityId);
    if (!spec || !save.unlockedAbilities.includes(abilityId)) return save;
    const next: SaveData = {
      ...save,
      equippedDefensive:
        spec.category === 'defensive' ? (abilityId as DefensiveAbilityId) : save.equippedDefensive,
      equippedOffensive:
        spec.category === 'offensive' ? (abilityId as OffensiveAbilityId) : save.equippedOffensive,
    };
    SaveManager.save(next);
    return next;
  }

  public static unlockOrEquipAccessory(
    save: SaveData,
    birdId: BirdSpeciesId,
    accessoryId: string
  ): { save: SaveData; ok: boolean; message: string } {
    const spec = ACCESSORIES_CATALOG.find((a) => a.id === accessoryId);
    if (!spec) return { save, ok: false, message: 'Accessory not found' };

    let unlockedAccessories = save.unlockedAccessories;
    let feathers = save.feathers;

    if (!unlockedAccessories.includes(accessoryId)) {
      if (feathers < spec.costFeathers) {
        return { save, ok: false, message: `Need ${spec.costFeathers} Golden Feathers.` };
      }
      feathers -= spec.costFeathers;
      unlockedAccessories = [...unlockedAccessories, accessoryId];
    }

    const next: SaveData = {
      ...save,
      feathers,
      unlockedAccessories,
      birdCustomization: {
        ...save.birdCustomization,
        [birdId]: {
          ...save.birdCustomization[birdId],
          accessoryId,
        },
      },
    };
    SaveManager.save(next);
    return { save: next, ok: true, message: `Equipped ${spec.name}` };
  }

  public static unlockOrEquipTrail(
    save: SaveData,
    birdId: BirdSpeciesId,
    trailId: string
  ): { save: SaveData; ok: boolean; message: string } {
    const spec = TRAILS_CATALOG.find((t) => t.id === trailId);
    if (!spec) return { save, ok: false, message: 'Trail not found' };

    let unlockedTrails = save.unlockedTrails;
    let feathers = save.feathers;

    if (!unlockedTrails.includes(trailId)) {
      if (feathers < spec.costFeathers) {
        return { save, ok: false, message: `Need ${spec.costFeathers} Golden Feathers.` };
      }
      feathers -= spec.costFeathers;
      unlockedTrails = [...unlockedTrails, trailId];
    }

    const next: SaveData = {
      ...save,
      feathers,
      unlockedTrails,
      birdCustomization: {
        ...save.birdCustomization,
        [birdId]: {
          ...save.birdCustomization[birdId],
          trailId,
        },
      },
    };
    SaveManager.save(next);
    return { save: next, ok: true, message: `Equipped ${spec.name}` };
  }

  public static claimMission(save: SaveData, missionId: string): SaveData {
    const mission = save.missions.find((m) => m.id === missionId);
    if (!mission || mission.claimed || mission.progress < mission.target) return save;

    const next: SaveData = {
      ...save,
      feathers: save.feathers + mission.rewardFeathers,
      crystals: save.crystals + mission.rewardCrystals,
      missions: save.missions.map((m) => (m.id === missionId ? { ...m, claimed: true } : m)),
    };
    SaveManager.save(next);
    return next;
  }

  public static recordRunCompletion(
    save: SaveData,
    summary: RunSummary,
    predatorStatsDelta: Record<string, { seen: number; defeated: number; dodged: number }>,
    eggsEarned: number
  ): SaveData {
    const discoveredSet = new Set([...save.discoveredBiomes, ...summary.biomesVisited]);
    const discoveredBiomes = Array.from(discoveredSet);

    const predatorEncounters = { ...save.predatorEncounters };
    for (const [pid, delta] of Object.entries(predatorStatsDelta)) {
      const prev = predatorEncounters[pid] ?? { seen: 0, defeated: 0, dodged: 0 };
      predatorEncounters[pid] = {
        seen: prev.seen + delta.seen,
        defeated: prev.defeated + delta.defeated,
        dodged: prev.dodged + delta.dodged,
      };
    }

    const missions = save.missions.map((m) => {
      let add = 0;
      if (m.kind === 'distance') add = Math.round(summary.distance);
      else if (m.kind === 'feathers') add = summary.feathersEarned;
      else if (m.kind === 'dodges') add = summary.dodgesCount;
      else if (m.kind === 'predators_repelled') add = summary.predatorsRepelled;
      else if (m.kind === 'bosses') add = summary.bossesDefeated;
      else if (m.kind === 'biomes') {
        return { ...m, progress: Math.min(m.target, discoveredBiomes.length) };
      }
      return { ...m, progress: Math.min(m.target, m.progress + add) };
    });

    const leaderboard = [...save.leaderboard];
    if (summary.score > 0) {
      leaderboard.push({
        id: `run_${Date.now()}`,
        pilotName: 'You',
        birdId: summary.birdId,
        mode: summary.mode,
        score: summary.score,
        distance: Math.round(summary.distance),
        biomeReached: summary.biomesVisited[summary.biomesVisited.length - 1] ?? 'emerald_forest',
        timestamp: Date.now(),
      });
      leaderboard.sort((a, b) => b.score - a.score);
    }

    const next: SaveData = {
      ...save,
      feathers: save.feathers + summary.feathersEarned,
      crystals: save.crystals + summary.crystalsEarned,
      artifacts: save.artifacts + summary.artifactsEarned,
      hiddenEggs: save.hiddenEggs + eggsEarned,
      totalDistance: save.totalDistance + Math.round(summary.distance),
      bestScore: Math.max(save.bestScore, summary.score),
      bestDistance: Math.max(save.bestDistance, Math.round(summary.distance)),
      totalFlights: save.totalFlights + 1,
      discoveredBiomes,
      predatorEncounters,
      missions,
      leaderboard: leaderboard.slice(0, 12),
    };

    ProgressionManager.evaluateAchievements(next, summary);
    SaveManager.save(next);
    return next;
  }

  private static evaluateAchievements(save: SaveData, summary?: RunSummary): void {
    const unlock = (id: string) => {
      const target = save.achievements.find((a) => a.id === id);
      if (target && !target.unlocked) {
        target.unlocked = true;
        target.unlockedAt = Date.now();
        save.feathers += target.rewardFeathers;
      }
    };

    if (save.totalFlights >= 1) unlock('ach_maiden_flight');
    if (summary && summary.perfectDodgesCount > 0) unlock('ach_perfect_dodge');
    if (save.discoveredBiomes.length >= 3) unlock('ach_three_biomes');
    if (save.bestScore >= 5000) unlock('ach_five_k');
    if (save.unlockedBirds.length >= 3) unlock('ach_flock_collector');
    if (summary && summary.bossesDefeated > 0) unlock('ach_boss_victor');
  }
}

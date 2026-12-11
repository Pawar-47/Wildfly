import {
  ABILITIES_CATALOG,
  AbilitySpec,
  BirdSpeciesId,
  DefensiveAbilityId,
  OffensiveAbilityId,
} from './types';
import { ActivePredator, PredatorAIManager } from './PredatorAIManager';
import { HealthAndStaminaSystem } from './HealthAndStaminaSystem';

export interface ActiveProjectile {
  id: string;
  kind: 'feather_dart' | 'wind_wave' | 'companion_strike';
  x: number;
  y: number;
  z: number;
  vx: number;
  vy: number;
  vz: number;
  damage: number;
  life: number;
  colorHex: string;
}

export interface CombatEffectEvent {
  type:
    | 'defensive_activated'
    | 'offensive_activated'
    | 'predator_damaged'
    | 'predator_repelled';
  abilityId: string;
  x: number;
  y: number;
  z: number;
  colorHex: string;
  predator?: ActivePredator;
}

export class CombatManager {
  public defensiveId: DefensiveAbilityId = 'feather_shield';
  public offensiveId: OffensiveAbilityId = 'sonic_pulse';
  public defensiveCooldown = 0;
  public offensiveCooldown = 0;
  public defensiveActiveTimer = 0;
  public companionActiveTimer = 0;
  public decoyPos: { x: number; y: number; z: number } | null = null;
  public projectiles: ActiveProjectile[] = [];
  public repelledCount = 0;

  private abilityLevels: Record<string, number> = {};
  private nextProjId = 1;
  private companionStrikeCooldown = 0;

  public configure(
    defensiveId: DefensiveAbilityId,
    offensiveId: OffensiveAbilityId,
    abilityLevels: Record<string, number>
  ): void {
    this.defensiveId = defensiveId;
    this.offensiveId = offensiveId;
    this.abilityLevels = abilityLevels;
  }

  public reset(): void {
    this.defensiveCooldown = 0;
    this.offensiveCooldown = 0;
    this.defensiveActiveTimer = 0;
    this.companionActiveTimer = 0;
    this.decoyPos = null;
    this.projectiles = [];
    this.repelledCount = 0;
    this.companionStrikeCooldown = 0;
  }

  public getSpec(id: DefensiveAbilityId | OffensiveAbilityId): AbilitySpec {
    return ABILITIES_CATALOG.find((a) => a.id === id) ?? ABILITIES_CATALOG[0];
  }

  private getLevelMultiplier(id: string): number {
    const lvl = this.abilityLevels[id] ?? 1;
    return 1 + (lvl - 1) * 0.22;
  }

  public activateDefensive(
    playerX: number,
    playerY: number,
    playerZ: number,
    healthSys: HealthAndStaminaSystem,
    predatorAI: PredatorAIManager
  ): CombatEffectEvent | null {
    if (this.defensiveCooldown > 0) return null;
    const spec = this.getSpec(this.defensiveId);
    if (!healthSys.spendStamina(spec.staminaCost)) return null;

    const lvlMult = this.getLevelMultiplier(spec.id);
    this.defensiveCooldown = spec.cooldownSec;
    this.defensiveActiveTimer = spec.durationSec * (1 + (lvlMult - 1) * 0.35);

    if (spec.id === 'feather_shield') {
      healthSys.addShield(spec.basePower * lvlMult);
    } else if (spec.id === 'smoke_burst') {
      predatorAI.confuseAll(this.defensiveActiveTimer);
    } else if (spec.id === 'phantom_decoy') {
      this.decoyPos = { x: playerX + 14, y: playerY + 3, z: playerZ - 6 };
      predatorAI.setDecoyPosition(this.decoyPos);
    } else if (spec.id === 'guardian_aura') {
      healthSys.heal(12 * lvlMult);
    }

    return {
      type: 'defensive_activated',
      abilityId: spec.id,
      x: playerX,
      y: playerY,
      z: playerZ,
      colorHex: spec.colorHex,
    };
  }

  public activateOffensive(
    playerX: number,
    playerY: number,
    playerZ: number,
    playerHeading: number,
    birdId: BirdSpeciesId,
    healthSys: HealthAndStaminaSystem,
    predatorAI: PredatorAIManager
  ): CombatEffectEvent[] {
    const events: CombatEffectEvent[] = [];
    if (this.offensiveCooldown > 0) return events;
    const spec = this.getSpec(this.offensiveId);
    if (!healthSys.spendStamina(spec.staminaCost)) return events;

    const lvlMult = this.getLevelMultiplier(spec.id);
    const eagleBonus = birdId === 'eagle' ? 1.25 : 1.0;
    const power = spec.basePower * lvlMult * eagleBonus;
    const fwdX = -Math.sin(playerHeading);
    const fwdZ = -Math.cos(playerHeading);
    const rightX = Math.cos(playerHeading);
    const rightZ = -Math.sin(playerHeading);

    this.offensiveCooldown = spec.cooldownSec;
    events.push({
      type: 'offensive_activated',
      abilityId: spec.id,
      x: playerX,
      y: playerY,
      z: playerZ,
      colorHex: spec.colorHex,
    });

    if (spec.id === 'sonic_pulse' || spec.id === 'electric_burst' || spec.id === 'phoenix_burst') {
      const radius = spec.id === 'phoenix_burst' ? 68 : spec.id === 'electric_burst' ? 58 : 52;
      let hitAny = false;
      for (const p of predatorAI.predators) {
        if (p.state === 'retreat') continue;
        const dist = Math.hypot(p.x - playerX, p.y - playerY, p.z - playerZ);
        if (dist <= radius) {
          hitAny = true;
          const stun = spec.id === 'sonic_pulse' ? 2.2 : 1.4;
          const defeated = predatorAI.damagePredator(p, power, stun);
          events.push({
            type: defeated ? 'predator_repelled' : 'predator_damaged',
            abilityId: spec.id,
            x: p.x,
            y: p.y,
            z: p.z,
            colorHex: spec.colorHex,
            predator: p,
          });
          if (defeated) this.repelledCount++;
        }
      }
      if (spec.id === 'phoenix_burst' && hitAny) {
        healthSys.addStamina(24);
      }
    } else if (spec.id === 'wind_blast') {
      for (const p of predatorAI.predators) {
        if (p.state === 'retreat') continue;
        const dist = Math.hypot(p.x - playerX, p.y - playerY, p.z - playerZ);
        if (dist <= 64) {
          const knockX = (p.x >= playerX ? 1 : -1) * 14;
          const defeated = predatorAI.damagePredator(p, power, 1.5, knockX, 8);
          events.push({
            type: defeated ? 'predator_repelled' : 'predator_damaged',
            abilityId: spec.id,
            x: p.x,
            y: p.y,
            z: p.z,
            colorHex: spec.colorHex,
            predator: p,
          });
          if (defeated) this.repelledCount++;
        }
      }
      this.projectiles.push({
        id: `proj_${this.nextProjId++}`,
        kind: 'wind_wave',
        x: playerX + fwdX * 4,
        y: playerY,
        z: playerZ + fwdZ * 4,
        vx: fwdX * 95,
        vy: 0,
        vz: fwdZ * 95,
        damage: power * 0.7,
        life: 1.4,
        colorHex: spec.colorHex,
      });
    } else if (spec.id === 'feather_dart') {
      for (let i = -1; i <= 1; i++) {
        this.projectiles.push({
          id: `proj_${this.nextProjId++}`,
          kind: 'feather_dart',
          x: playerX + fwdX * 3 + rightX * i * 1.4,
          y: playerY,
          z: playerZ + fwdZ * 3 + rightZ * i * 1.4,
          vx: fwdX * 108 + rightX * i * 9,
          vy: 0,
          vz: fwdZ * 108 + rightZ * i * 9,
          damage: power * 0.55,
          life: 1.8,
          colorHex: spec.colorHex,
        });
      }
    } else if (spec.id === 'companion_assist') {
      this.companionActiveTimer = spec.durationSec * (1 + (lvlMult - 1) * 0.25);
      this.companionStrikeCooldown = 0.4;
    }

    return events;
  }

  public update(
    dt: number,
    playerX: number,
    playerY: number,
    playerZ: number,
    playerHeading: number,
    predatorAI: PredatorAIManager
  ): {
    turboMultiplier: number;
    guardianHealPerSec: number;
    events: CombatEffectEvent[];
  } {
    const events: CombatEffectEvent[] = [];

    if (this.defensiveCooldown > 0) {
      this.defensiveCooldown = Math.max(0, this.defensiveCooldown - dt);
    }
    if (this.offensiveCooldown > 0) {
      this.offensiveCooldown = Math.max(0, this.offensiveCooldown - dt);
    }

    let turboMultiplier = 1.0;
    let guardianHealPerSec = 0;

    if (this.defensiveActiveTimer > 0) {
      this.defensiveActiveTimer = Math.max(0, this.defensiveActiveTimer - dt);
      if (this.defensiveId === 'turbo_wings') {
        turboMultiplier = 1.42;
      } else if (this.defensiveId === 'guardian_aura') {
        guardianHealPerSec = 7.5 * this.getLevelMultiplier('guardian_aura');
      } else if (this.defensiveId === 'phantom_decoy' && this.decoyPos) {
        const fwdX = -Math.sin(playerHeading);
        const fwdZ = -Math.cos(playerHeading);
        const rightX = Math.cos(playerHeading);
        const rightZ = -Math.sin(playerHeading);
        this.decoyPos.x = playerX + fwdX * 8 + rightX * 12;
        this.decoyPos.z = playerZ + fwdZ * 8 + rightZ * 12;
        predatorAI.setDecoyPosition(this.decoyPos);
      }

      if (this.defensiveActiveTimer <= 0) {
        this.decoyPos = null;
        predatorAI.setDecoyPosition(null);
      }
    }

    // Companion Bird Assist periodic attacks
    if (this.companionActiveTimer > 0) {
      this.companionActiveTimer = Math.max(0, this.companionActiveTimer - dt);
      this.companionStrikeCooldown -= dt;
      if (this.companionStrikeCooldown <= 0) {
        const target = predatorAI.predators.find((p) => p.state !== 'retreat');
        if (target) {
          const power = 32 * this.getLevelMultiplier('companion_assist');
          const defeated = predatorAI.damagePredator(target, power, 0.8);
          events.push({
            type: defeated ? 'predator_repelled' : 'predator_damaged',
            abilityId: 'companion_assist',
            x: target.x,
            y: target.y,
            z: target.z,
            colorHex: '#4ade80',
            predator: target,
          });
          if (defeated) this.repelledCount++;
          this.companionStrikeCooldown = 1.45;
        } else {
          this.companionStrikeCooldown = 0.5;
        }
      }
    }

    // Update projectiles with soft homing toward nearest predator ahead
    const remaining: ActiveProjectile[] = [];
    for (const proj of this.projectiles) {
      proj.life -= dt;
      if (proj.life <= 0) continue;

      if (proj.kind === 'feather_dart') {
        let best: ActivePredator | null = null;
        let bestDist = 85;
        for (const p of predatorAI.predators) {
          if (p.state === 'retreat') continue;
          const d = Math.hypot(p.x - proj.x, p.y - proj.y, p.z - proj.z);
          if (d < bestDist) {
            bestDist = d;
            best = p;
          }
        }
        if (best) {
          proj.vx += (best.x - proj.x) * 8 * dt;
          proj.vy += (best.y - proj.y) * 8 * dt;
          proj.vz += (best.z - proj.z) * 5 * dt;
        }
      }

      proj.x += proj.vx * dt;
      proj.y += proj.vy * dt;
      proj.z += proj.vz * dt;

      let hit = false;
      for (const p of predatorAI.predators) {
        if (p.state === 'retreat') continue;
        const d = Math.hypot(p.x - proj.x, p.y - proj.y, p.z - proj.z);
        if (d < (p.spec.isBoss ? 6.5 : 4.6)) {
          const defeated = predatorAI.damagePredator(p, proj.damage, 0.7);
          events.push({
            type: defeated ? 'predator_repelled' : 'predator_damaged',
            abilityId: proj.kind,
            x: p.x,
            y: p.y,
            z: p.z,
            colorHex: proj.colorHex,
            predator: p,
          });
          if (defeated) this.repelledCount++;
          hit = true;
          break;
        }
      }

      if (!hit) {
        remaining.push(proj);
      }
    }
    this.projectiles = remaining;

    return {
      turboMultiplier,
      guardianHealPerSec,
      events,
    };
  }
}

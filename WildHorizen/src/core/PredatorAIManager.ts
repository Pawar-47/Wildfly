import {
  AttackPattern,
  BiomeId,
  BirdSpeciesId,
  BossId,
  DifficultyLevel,
  PREDATOR_CATALOG,
  PredatorAIState,
  PredatorSpec,
  PredatorSpeciesId,
} from './types';
import { clamp } from './noise';

export interface ActivePredator {
  uid: string;
  spec: PredatorSpec;
  state: PredatorAIState;
  pattern: AttackPattern;
  x: number;
  y: number;
  z: number;
  vx: number;
  vy: number;
  vz: number;
  yaw: number;
  pitch: number;
  roll: number;
  wingPhase: number;
  hp: number;
  maxHp: number;
  stateTimer: number;
  telegraphDuration: number;
  stunTimer: number;
  confusedTimer: number;
  targetOffsetX: number;
  targetOffsetY: number;
  attackPhaseCount: number;
  bossPhase: 1 | 2 | 3;
  feintTriggered: boolean;
  hitPlayerThisAttack: boolean;
}

export interface PredatorUpdateResult {
  playerHit: { predator: ActivePredator; damage: number } | null;
  evadedPredators: ActivePredator[];
  telegraphStarted: ActivePredator | null;
  bossDefeated: ActivePredator | null;
}

export class PredatorAIManager {
  public predators: ActivePredator[] = [];
  private nextUid = 1;
  private spawnCooldown = 5.5;
  private decoyPosition: { x: number; y: number; z: number } | null = null;
  private difficulty: DifficultyLevel = 'balanced';

  public reset(difficulty: DifficultyLevel): void {
    this.predators = [];
    this.nextUid = 1;
    this.spawnCooldown = 5.5;
    this.decoyPosition = null;
    this.difficulty = difficulty;
  }

  public setDecoyPosition(pos: { x: number; y: number; z: number } | null): void {
    this.decoyPosition = pos;
  }

  public getSpec(id: PredatorSpeciesId | BossId): PredatorSpec {
    return PREDATOR_CATALOG.find((p) => p.id === id) ?? PREDATOR_CATALOG[0];
  }

  public spawnPredator(
    speciesId: PredatorSpeciesId | BossId,
    playerX: number,
    playerY: number,
    playerZ: number,
    playerHeading = 0,
    lateralOffset?: number
  ): ActivePredator {
    const spec = this.getSpec(speciesId);
    const side =
      lateralOffset !== undefined ? Math.sign(lateralOffset) || 1 : Math.random() > 0.5 ? 1 : -1;
    const xOffset = lateralOffset ?? side * (22 + Math.random() * 14);
    const isRear =
      spec.preferredPatterns.includes('rear_pursuit') ||
      spec.preferredPatterns.includes('ambush');

    const fwdX = -Math.sin(playerHeading);
    const fwdZ = -Math.cos(playerHeading);
    const rightX = Math.cos(playerHeading);
    const rightZ = -Math.sin(playerHeading);

    const forwardDist = isRear ? -44 : 110 + Math.random() * 28;
    const spawnX = playerX + fwdX * forwardDist + rightX * xOffset;
    const spawnZ = playerZ + fwdZ * forwardDist + rightZ * xOffset;
    const spawnY = playerY + (spec.isBoss ? 14 : 8 + Math.random() * 10);

    const pattern =
      spec.preferredPatterns[Math.floor(Math.random() * spec.preferredPatterns.length)] ?? 'dive';

    const predator: ActivePredator = {
      uid: `p_${this.nextUid++}`,
      spec,
      state: 'patrol',
      pattern,
      x: spawnX,
      y: clamp(spawnY, 12, 74),
      z: spawnZ,
      vx: fwdX * spec.baseSpeed * 0.5,
      vy: 0,
      vz: fwdZ * spec.baseSpeed * 0.5,
      yaw: playerHeading + Math.PI,
      pitch: 0,
      roll: 0,
      wingPhase: Math.random() * Math.PI * 2,
      hp: spec.maxHp,
      maxHp: spec.maxHp,
      stateTimer: 0.9,
      telegraphDuration: spec.telegraphSec,
      stunTimer: 0,
      confusedTimer: 0,
      targetOffsetX: side * 4,
      targetOffsetY: 3,
      attackPhaseCount: 0,
      bossPhase: 1,
      feintTriggered: false,
      hitPlayerThisAttack: false,
    };

    this.predators.push(predator);
    return predator;
  }

  public spawnSwarmGroup(
    biomeId: BiomeId,
    playerX: number,
    playerY: number,
    playerZ: number,
    playerHeading = 0
  ): void {
    const species: PredatorSpeciesId = biomeId === 'volcanic_lands' ? 'giant_bat' : 'raven';
    this.spawnPredator(species, playerX, playerY, playerZ, playerHeading, -20);
    this.spawnPredator(species, playerX, playerY, playerZ, playerHeading, 20);
  }

  public confuseAll(durationSec: number): void {
    for (const p of this.predators) {
      p.confusedTimer = Math.max(p.confusedTimer, durationSec);
      if (p.state === 'telegraph' || p.state === 'attack') {
        p.state = 'reposition';
        p.stateTimer = 1.8;
      }
    }
  }

  public damagePredator(
    p: ActivePredator,
    damage: number,
    stunSec = 0,
    knockX = 0,
    knockY = 0
  ): boolean {
    p.hp = Math.max(0, p.hp - damage);
    if (stunSec > 0) {
      p.stunTimer = Math.max(p.stunTimer, stunSec);
      if (p.state === 'telegraph' || p.state === 'attack') {
        p.state = 'reposition';
        p.stateTimer = 1.6;
      }
    }
    p.x += knockX;
    p.y += knockY;

    if (p.spec.isBoss) {
      const ratio = p.hp / p.maxHp;
      p.bossPhase = ratio < 0.35 ? 3 : ratio < 0.7 ? 2 : 1;
    }

    if (p.hp <= 0) {
      p.state = 'retreat';
      p.stateTimer = 2.0;
      return true;
    }
    return false;
  }

  public update(
    dt: number,
    playerX: number,
    playerY: number,
    playerZ: number,
    playerHeading: number,
    playerForwardSpeed: number,
    biomePredators: PredatorSpeciesId[],
    birdId: BirdSpeciesId,
    allowSpawning: boolean,
    distanceMeters: number
  ): PredatorUpdateResult {
    const result: PredatorUpdateResult = {
      playerHit: null,
      evadedPredators: [],
      telegraphStarted: null,
      bossDefeated: null,
    };

    const fwdX = -Math.sin(playerHeading);
    const fwdZ = -Math.cos(playerHeading);
    const rightX = Math.cos(playerHeading);
    const rightZ = -Math.sin(playerHeading);

    const hasActiveBoss = this.predators.some((p) => p.spec.isBoss && p.state !== 'retreat');
    const maxConcurrent = this.difficulty === 'casual' ? 2 : this.difficulty === 'fierce' ? 4 : 3;

    if (allowSpawning && !hasActiveBoss && this.predators.length < maxConcurrent) {
      this.spawnCooldown -= dt;
      if (this.spawnCooldown <= 0 && biomePredators.length > 0) {
        const pick = biomePredators[Math.floor(Math.random() * biomePredators.length)];
        if (pick === 'raven' && Math.random() > 0.45 && this.predators.length <= maxConcurrent - 2) {
          this.spawnPredator('raven', playerX, playerY, playerZ, playerHeading, -18);
          this.spawnPredator('raven', playerX, playerY, playerZ, playerHeading, 18);
        } else {
          this.spawnPredator(pick, playerX, playerY, playerZ, playerHeading);
        }
        const diffInterval =
          this.difficulty === 'casual' ? 12.0 : this.difficulty === 'fierce' ? 6.8 : 9.0;
        const distFactor = Math.max(0.65, 1 - distanceMeters / 9000);
        this.spawnCooldown = diffInterval * distFactor;
      }
    }

    const targetX = this.decoyPosition ? this.decoyPosition.x : playerX;
    const targetY = this.decoyPosition ? this.decoyPosition.y : playerY;
    const targetZ = this.decoyPosition ? this.decoyPosition.z : playerZ;

    const toRemove = new Set<string>();

    for (const p of this.predators) {
      p.wingPhase += (p.state === 'attack' ? 17 : 10) * dt;

      if (p.stunTimer > 0) {
        p.stunTimer = Math.max(0, p.stunTimer - dt);
        p.x += fwdX * playerForwardSpeed * 0.65 * dt;
        p.z += fwdZ * playerForwardSpeed * 0.65 * dt;
        p.roll = Math.sin(p.wingPhase * 2) * 0.6;
        continue;
      }

      if (p.confusedTimer > 0) {
        p.confusedTimer = Math.max(0, p.confusedTimer - dt);
        p.x += rightX * Math.sin(p.wingPhase) * 14 * dt + fwdX * playerForwardSpeed * 0.75 * dt;
        p.z += rightZ * Math.sin(p.wingPhase) * 14 * dt + fwdZ * playerForwardSpeed * 0.75 * dt;
        continue;
      }

      const detectScale = birdId === 'owl' ? 0.78 : 1.0;
      const telegraphBonus = birdId === 'owl' ? 1.18 : 1.0;

      p.stateTimer -= dt;

      switch (p.state) {
        case 'patrol': {
          p.x += fwdX * p.spec.baseSpeed * 0.48 * dt + rightX * Math.sin(p.wingPhase * 0.25) * 6 * dt;
          p.z += fwdZ * p.spec.baseSpeed * 0.48 * dt + rightZ * Math.sin(p.wingPhase * 0.25) * 6 * dt;
          const dist = Math.hypot(p.x - targetX, p.z - targetZ);
          if (dist < 115 * detectScale || p.stateTimer <= 0) {
            p.state = 'detect';
            p.stateTimer = 0.55;
          }
          break;
        }

        case 'detect': {
          const desiredX = targetX + fwdX * 34 + rightX * p.targetOffsetX * 3.2;
          const desiredZ = targetZ + fwdZ * 34 + rightZ * p.targetOffsetX * 3.2;
          p.x = lerpVal(p.x, desiredX, 2.4 * dt);
          p.z = lerpVal(p.z, desiredZ, 2.4 * dt);
          p.y = lerpVal(p.y, targetY + 9, 2.5 * dt);
          if (p.stateTimer <= 0) {
            p.state = 'approach';
            p.stateTimer = p.spec.isBoss ? 1.5 : 1.3;
            p.hitPlayerThisAttack = false;
            p.feintTriggered = false;
          }
          break;
        }

        case 'approach': {
          let fwdOffset = 26;
          let latOffset = 0;
          let vertOffset = 8;

          if (p.pattern === 'side_intercept') {
            const sideSign = ((p.x - targetX) * rightX + (p.z - targetZ) * rightZ) >= 0 ? 1 : -1;
            fwdOffset = 16;
            latOffset = sideSign * 20;
            vertOffset = 2;
          } else if (p.pattern === 'rear_pursuit' || p.pattern === 'ambush') {
            fwdOffset = -18;
            latOffset = p.targetOffsetX * 2;
            vertOffset = 5;
          } else if (p.pattern === 'group_swarm') {
            fwdOffset = 22;
            latOffset = p.targetOffsetX * 3.2;
            vertOffset = 3;
          }

          const desiredX = targetX + fwdX * fwdOffset + rightX * latOffset;
          const desiredZ = targetZ + fwdZ * fwdOffset + rightZ * latOffset;

          p.x = lerpVal(p.x, desiredX, 4.2 * dt);
          p.y = lerpVal(p.y, targetY + vertOffset, 4.2 * dt);
          p.z = lerpVal(p.z, desiredZ, 4.2 * dt);
          p.yaw = Math.atan2(targetX - p.x, targetZ - p.z);

          if (p.stateTimer <= 0) {
            p.state = 'telegraph';
            const bossSpeedup = p.spec.isBoss ? 1 - (p.bossPhase - 1) * 0.14 : 1;
            p.telegraphDuration = p.spec.telegraphSec * telegraphBonus * bossSpeedup;
            p.stateTimer = p.telegraphDuration;
            result.telegraphStarted = p;
          }
          break;
        }

        case 'telegraph': {
          p.x += fwdX * playerForwardSpeed * 0.94 * dt;
          p.z += fwdZ * playerForwardSpeed * 0.94 * dt;
          p.roll = Math.sin(p.stateTimer * 18) * 0.25;
          p.yaw = Math.atan2(targetX - p.x, targetZ - p.z);

          if (p.stateTimer <= 0) {
            p.state = 'attack';
            p.stateTimer = 1.05;
            p.attackPhaseCount++;

            const dx = targetX - p.x;
            const dy = targetY - p.y;
            const dz = targetZ - p.z;
            const len = Math.max(1, Math.hypot(dx, dy, dz));
            const strikeSpeed = p.spec.baseSpeed * (p.spec.isBoss ? 1.18 : 1.08);
            p.vx = fwdX * playerForwardSpeed * 0.65 + (dx / len) * strikeSpeed;
            p.vy = (dy / len) * strikeSpeed;
            p.vz = fwdZ * playerForwardSpeed * 0.65 + (dz / len) * strikeSpeed;
          }
          break;
        }

        case 'attack': {
          if (p.pattern === 'fake_feint' && !p.feintTriggered && p.stateTimer < 0.65) {
            p.feintTriggered = true;
            p.vx = -p.vx * 0.85 + rightX * 16;
            p.vz = -p.vz * 0.85 + rightZ * 16;
            p.vy += 6;
          }

          p.x += p.vx * dt;
          p.y += p.vy * dt;
          p.z += p.vz * dt;
          p.yaw = Math.atan2(p.vx, p.vz);
          p.pitch = clamp(-p.vy / 45, -0.7, 0.7);
          p.roll = clamp(-((p.vx * rightX + p.vz * rightZ) / 35), -0.9, 0.9);

          if (!this.decoyPosition && !p.hitPlayerThisAttack) {
            const hitRadius = p.spec.isBoss ? 4.3 : 3.0;
            const dist = Math.hypot(p.x - playerX, p.y - playerY, p.z - playerZ);
            if (dist <= hitRadius) {
              p.hitPlayerThisAttack = true;
              result.playerHit = { predator: p, damage: p.spec.damage };
            }
          }

          const relFwd = (p.x - playerX) * fwdX + (p.z - playerZ) * fwdZ;
          if (p.stateTimer <= 0 || relFwd < -22) {
            if (!p.hitPlayerThisAttack) {
              result.evadedPredators.push(p);
            }
            if (p.spec.isBoss && p.hp > 0) {
              p.state = 'reposition';
              p.stateTimer = p.bossPhase === 3 ? 1.1 : 1.7;
              const patterns = p.spec.preferredPatterns;
              p.pattern = patterns[p.attackPhaseCount % patterns.length];
            } else if (p.attackPhaseCount >= 2) {
              p.state = 'retreat';
              p.stateTimer = 2.0;
            } else {
              p.state = 'reposition';
              p.stateTimer = 1.6;
            }
          }
          break;
        }

        case 'reposition': {
          const desiredX = targetX + fwdX * 38 + rightX * (p.targetOffsetX >= 0 ? 22 : -22);
          const desiredZ = targetZ + fwdZ * 38 + rightZ * (p.targetOffsetX >= 0 ? 22 : -22);
          p.x = lerpVal(p.x, desiredX, 2.8 * dt);
          p.y = lerpVal(p.y, targetY + 13, 2.8 * dt);
          p.z = lerpVal(p.z, desiredZ, 2.8 * dt);
          p.roll = lerpVal(p.roll, 0, 5 * dt);
          if (p.stateTimer <= 0) {
            p.state = 'approach';
            p.stateTimer = 1.25;
            p.hitPlayerThisAttack = false;
          }
          break;
        }

        case 'retreat': {
          p.y += 18 * dt;
          p.x -= fwdX * 22 * dt;
          p.z -= fwdZ * 22 * dt;
          const distOut = Math.hypot(p.x - playerX, p.z - playerZ);
          if (p.stateTimer <= 0 || distOut > 120) {
            toRemove.add(p.uid);
            if (p.spec.isBoss && p.hp <= 0) {
              result.bossDefeated = p;
            }
          }
          break;
        }
      }

      if (p.state !== 'retreat' && Math.hypot(p.x - playerX, p.z - playerZ) > 165) {
        toRemove.add(p.uid);
      }
    }

    if (toRemove.size > 0) {
      this.predators = this.predators.filter((p) => !toRemove.has(p.uid));
    }

    return result;
  }
}

function lerpVal(a: number, b: number, t: number): number {
  return a + (b - a) * Math.min(1, Math.max(0, t));
}

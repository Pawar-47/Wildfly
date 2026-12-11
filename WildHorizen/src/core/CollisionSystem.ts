import { ManagedChunk } from './ChunkManager';
import { CHUNK_SIZE, WorldGenerator } from './WorldGenerator';
import { ActivePredator } from './PredatorAIManager';

export interface CollisionHitEvent {
  source: 'terrain' | 'cliff' | 'water' | 'tree_trunk' | 'tree_canopy' | 'boulder' | 'rock_spire' | 'cave_wall' | 'predator';
  label: string;
  damage: number;
  pushX: number;
  pushY: number;
  pushZ: number;
  x: number;
  y: number;
  z: number;
  colorHex: number;
  predator?: ActivePredator;
}

export interface CaveThreadEvent {
  caveId: string;
  x: number;
  y: number;
  z: number;
}

export class CollisionSystem {
  private lastGlobalHitTime = -999;
  private hitEntityCooldowns = new Map<string, number>();
  private threadedCaves = new Set<string>();

  public reset(): void {
    this.lastGlobalHitTime = -999;
    this.hitEntityCooldowns.clear();
    this.threadedCaves.clear();
  }

  public evaluate(
    elapsed: number,
    birdX: number,
    birdY: number,
    birdZ: number,
    birdVx: number,
    birdVy: number,
    birdVz: number,
    birdRadius: number,
    isLanded: boolean,
    isEvading: boolean,
    canLandSafely: boolean,
    worldGen: WorldGenerator,
    activeChunks: IterableIterator<ManagedChunk>,
    predators: ActivePredator[],
    hasWater: boolean,
    waterLevel: number
  ): {
    hits: CollisionHitEvent[];
    clampedPos: { x: number; y: number; z: number } | null;
    threadedCaves: CaveThreadEvent[];
  } {
    const hits: CollisionHitEvent[] = [];
    const threadedCaves: CaveThreadEvent[] = [];
    let clampedPos: { x: number; y: number; z: number } | null = null;

    if (isLanded) {
      return { hits, clampedPos, threadedCaves };
    }

    const canTakeImpact = (id: string, cooldownSec: number) => {
      const prev = this.hitEntityCooldowns.get(id);
      if (prev !== undefined && elapsed - prev < cooldownSec) return false;
      this.hitEntityCooldowns.set(id, elapsed);
      return true;
    };

    // 1. Continuous 3D Terrain & Steep Cliff Wall Collision (Probes directly under + velocity lookahead)
    const eps = 1.6;
    const hCenter = worldGen.sampleTerrainHeight(birdX, birdZ);
    const hl = worldGen.sampleTerrainHeight(birdX - eps, birdZ);
    const hr = worldGen.sampleTerrainHeight(birdX + eps, birdZ);
    const hd = worldGen.sampleTerrainHeight(birdX, birdZ - eps);
    const hu = worldGen.sampleTerrainHeight(birdX, birdZ + eps);

    // Surface normal pointing outward from terrain
    let nx = hl - hr;
    let ny = 2 * eps;
    let nz = hd - hu;
    const invN = 1 / Math.hypot(nx, ny, nz);
    nx *= invN;
    ny *= invN;
    nz *= invN;

    const minClearY = hCenter + birdRadius * 0.9;
    const speed = Math.hypot(birdVx, birdVy, birdVz);

    // Check forward terrain penetration (flying into a cliff or mountain slope)
    const probeX = birdX + birdVx * 0.09;
    const probeZ = birdZ + birdVz * 0.09;
    const hProbe = worldGen.sampleTerrainHeight(probeX, probeZ);
    const intoSurfaceSpeed = -(birdVx * nx + birdVy * ny + birdVz * nz);
    const isSteepCliff = ny < 0.72;

    if (birdY < minClearY || (birdY < hProbe + birdRadius * 0.5 && intoSurfaceSpeed > 10)) {
      // If calm landing flare is active on gentle terrain, FlightController handles landing smoothly
      if (!(canLandSafely && !isSteepCliff && birdVy > -8.0)) {
        const impactDmg = Math.round(Math.min(38, Math.max(12, 9 + intoSurfaceSpeed * 0.55)));
        const pushMag = Math.max(14, intoSurfaceSpeed * 0.75);
        if (elapsed - this.lastGlobalHitTime > 0.45) {
          this.lastGlobalHitTime = elapsed;
          hits.push({
            source: isSteepCliff ? 'cliff' : 'terrain',
            label: isSteepCliff ? 'Cliff Face Impact' : 'Ground Collision',
            damage: impactDmg,
            pushX: nx * pushMag,
            pushY: Math.max(9, ny * pushMag),
            pushZ: nz * pushMag,
            x: birdX,
            y: birdY,
            z: birdZ,
            colorHex: 0xd6c7b2,
          });
        }
        clampedPos = {
          x: birdX + nx * 0.65,
          y: Math.max(birdY, minClearY + 0.35),
          z: birdZ + nz * 0.65,
        };
      }
    }

    // 2. Water Surface Slam (skimming 1.2..4.8m above water is safe; plunging into water hurts & splashes)
    if (hasWater && birdY < waterLevel + 0.35 && hCenter < waterLevel) {
      if (elapsed - this.lastGlobalHitTime > 0.45) {
        this.lastGlobalHitTime = elapsed;
        hits.push({
          source: 'water',
          label: 'River Water Impact',
          damage: Math.round(Math.min(24, Math.max(10, 8 + Math.abs(birdVy) * 0.65))),
          pushX: -birdVx * 0.2,
          pushY: Math.max(12, Math.abs(birdVy) * 0.8),
          pushZ: -birdVz * 0.2,
          x: birdX,
          y: waterLevel + 0.3,
          z: birdZ,
          colorHex: 0x7dd3fc,
        });
      }
      clampedPos = {
        x: clampedPos ? clampedPos.x : birdX,
        y: Math.max(clampedPos ? clampedPos.y : birdY, waterLevel + 1.1),
        z: clampedPos ? clampedPos.z : birdZ,
      };
    }

    // 3. Trees, Boulders, Rock Spires & Natural Caves in Nearby Active Chunks
    for (const chunk of activeChunks) {
      const cx = chunk.data.worldX + CHUNK_SIZE * 0.5;
      const cz = chunk.data.worldZ + CHUNK_SIZE * 0.5;
      if (Math.abs(cx - birdX) > CHUNK_SIZE * 0.72 || Math.abs(cz - birdZ) > CHUNK_SIZE * 0.72) {
        continue;
      }

      // Natural Mountain Caves & Gorge Tunnels
      for (const cave of chunk.data.caves) {
        const dx = birdX - cave.x;
        const dy = birdY - (cave.y + cave.radius * 0.42);
        const dz = birdZ - cave.z;
        if (Math.abs(dx) > cave.length && Math.abs(dz) > cave.length) continue;

        const cosR = Math.cos(-cave.rotationY);
        const sinR = Math.sin(-cave.rotationY);
        const lx = dx * cosR - dz * sinR;
        const lz = dx * sinR + dz * cosR;

        if (Math.abs(lz) <= cave.length * 0.52) {
          const radial = Math.hypot(lx, dy);
          if (radial < cave.radius - birdRadius * 0.8) {
            if (!this.threadedCaves.has(cave.id)) {
              this.threadedCaves.add(cave.id);
              threadedCaves.push({ caveId: cave.id, x: cave.x, y: birdY, z: cave.z });
            }
          } else if (
            radial >= cave.radius - birdRadius * 0.8 &&
            radial <= cave.radius + cave.wallThickness
          ) {
            if (canTakeImpact(cave.id, 0.55)) {
              const invR = 1 / Math.max(0.01, radial);
              const isInside = radial < cave.radius + cave.wallThickness * 0.5;
              const pushSign = isInside ? -1 : 1;
              const lPushX = lx * invR * pushSign * 16;
              const pushY = dy * invR * pushSign * 12;
              const wPushX = lPushX * Math.cos(cave.rotationY);
              const wPushZ = lPushX * Math.sin(cave.rotationY);
              hits.push({
                source: 'cave_wall',
                label: 'Cave Rock Wall Collision',
                damage: Math.round(Math.min(28, 14 + speed * 0.25)),
                pushX: wPushX,
                pushY: Math.max(4, pushY),
                pushZ: wPushZ,
                x: birdX,
                y: birdY,
                z: birdZ,
                colorHex: 0x94a3b8,
              });
            }
          }
        }
      }

      // Trees, Boulders, Spires & Crystal Clusters
      for (let i = 0; i < chunk.data.vegetation.length; i++) {
        const v = chunk.data.vegetation[i];
        const dx = birdX - v.x;
        const dz = birdZ - v.z;
        const maxRange = v.crownRadius + birdRadius + 2;
        if (Math.abs(dx) > maxRange || Math.abs(dz) > maxRange) continue;

        const propKey = `${chunk.data.key}_v_${i}`;
        const horizDist = Math.hypot(dx, dz);

        // Check Trunk / Spire Cylinder
        if (v.trunkHeight > 0 && birdY >= v.y && birdY <= v.y + v.trunkHeight) {
          if (horizDist < v.trunkRadius + birdRadius * 0.72) {
            if (canTakeImpact(propKey, 0.55)) {
              const invH = 1 / Math.max(0.01, horizDist);
              const isRock = v.variant === 'rock_spire' || v.variant === 'crystal';
              hits.push({
                source: isRock ? 'rock_spire' : 'tree_trunk',
                label: isRock ? 'Rock Spire Impact' : 'Tree Trunk Impact',
                damage: isRock ? 22 : 20,
                pushX: dx * invH * 20,
                pushY: 6,
                pushZ: dz * invH * 20,
                x: birdX,
                y: birdY,
                z: birdZ,
                colorHex: isRock ? 0x94a3b8 : 0x78350f,
              });
            }
            continue;
          }
        }

        // Check Canopy Sphere / Boulder Sphere
        const cy = v.y + v.crownYOffset;
        const dy = birdY - cy;
        const dist3D = Math.hypot(dx, dy, dz);
        if (dist3D < v.crownRadius + birdRadius * 0.55) {
          if (canTakeImpact(propKey, 0.55)) {
            const invD = 1 / Math.max(0.01, dist3D);
            const isBoulder = v.variant === 'boulder';
            hits.push({
              source: isBoulder ? 'boulder' : 'tree_canopy',
              label: isBoulder ? 'Boulder Collision' : 'Tree Canopy Crash',
              damage: isBoulder ? 20 : 12,
              pushX: dx * invD * (isBoulder ? 18 : 13),
              pushY: Math.max(5, dy * invD * 10),
              pushZ: dz * invD * (isBoulder ? 18 : 13),
              x: birdX,
              y: birdY,
              z: birdZ,
              colorHex: isBoulder ? 0x94a3b8 : 0x22c55e,
            });
          }
        }
      }
    }

    // 4. Mid-Air Collisions with Other Birds / Predators (in any state unless mid-evade)
    if (!isEvading) {
      for (const p of predators) {
        if (p.state === 'retreat') continue;
        const dx = birdX - p.x;
        const dy = birdY - p.y;
        const dz = birdZ - p.z;
        const dist = Math.hypot(dx, dy, dz);
        const combinedR = p.spec.scale * 1.25 + birdRadius;
        if (dist <= combinedR && canTakeImpact(`bird_${p.uid}`, 0.75)) {
          const inv = 1 / Math.max(0.01, dist);
          hits.push({
            source: 'predator',
            label: `${p.spec.name} Mid-Air Collision`,
            damage: Math.round(p.spec.damage * 0.85),
            pushX: dx * inv * 16,
            pushY: Math.max(4, dy * inv * 12),
            pushZ: dz * inv * 16,
            x: birdX,
            y: birdY,
            z: birdZ,
            colorHex: 0xef4444,
            predator: p,
          });
        }
      }
    }

    return { hits, clampedPos, threadedCaves };
  }
}

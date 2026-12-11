import { BiomeId, CollectibleKind } from './types';
import { BiomeManager } from './BiomeManager';
import { clamp, fbm2D, mulberry32, ridgedFbm2D, smoothstep } from './noise';

export interface VegetationInstance {
  x: number;
  y: number;
  z: number;
  scale: number;
  rotationY: number;
  variant: 'pine' | 'broadleaf' | 'palm' | 'crystal' | 'rock_spire' | 'autumn_tree' | 'boulder';
  tintFactor: number;
  trunkHeight: number;
  trunkRadius: number;
  crownYOffset: number;
  crownRadius: number;
}

export interface CaveFormation {
  id: string;
  x: number;
  y: number; // Floor height inside tunnel
  z: number;
  radius: number; // Inner flight tunnel radius
  length: number;
  rotationY: number;
  biomeId: BiomeId;
  wallThickness: number;
}

export interface CollectibleNode {
  id: string;
  kind: CollectibleKind;
  x: number;
  y: number;
  z: number;
  collected: boolean;
  value: number;
}

export interface ThermalUpdraft {
  id: string;
  x: number;
  y: number;
  z: number;
  radius: number;
  height: number;
}

export interface ChunkData {
  key: string;
  cx: number;
  cz: number;
  worldX: number;
  worldZ: number;
  biomeId: BiomeId;
  vegetation: VegetationInstance[];
  caves: CaveFormation[];
  collectibles: CollectibleNode[];
  updrafts: ThermalUpdraft[];
  hasRiver: boolean;
  waterLevel: number;
  waterHex: number;
  isFinishChunk: boolean;
}

export const CHUNK_SIZE = 96;

export class WorldGenerator {
  private seed: number;
  private biomeManager: BiomeManager;
  private finishTarget = { x: 0, z: -5000 };

  constructor(seed: number, biomeManager: BiomeManager) {
    this.seed = seed;
    this.biomeManager = biomeManager;
  }

  public setSeed(seed: number): void {
    this.seed = seed;
  }

  public setFinishLocation(x: number, z: number): void {
    this.finishTarget = { x, z };
  }

  public getFinishLocation(): { x: number; y: number; z: number } {
    const y = this.sampleTerrainHeight(this.finishTarget.x, this.finishTarget.z);
    return { x: this.finishTarget.x, y, z: this.finishTarget.z };
  }

  // Organic 2D river meander metric (0 = river centerline, >1 = upland)
  public sampleRiverFactor(worldX: number, worldZ: number): number {
    const riverWave = fbm2D(worldX * 0.0021, worldZ * 0.0021, this.seed + 55, 3);
    const branchWave = fbm2D(worldX * 0.0014 + 42, worldZ * 0.0014 - 28, this.seed + 131, 2);
    const d1 = Math.abs(riverWave) / 0.075;
    const d2 = Math.abs(branchWave - 0.16) / 0.065;
    return Math.min(d1, d2);
  }

  public sampleTerrainSlope(worldX: number, worldZ: number): number {
    const eps = 2.0;
    const hl = this.sampleTerrainHeight(worldX - eps, worldZ);
    const hr = this.sampleTerrainHeight(worldX + eps, worldZ);
    const hd = this.sampleTerrainHeight(worldX, worldZ - eps);
    const hu = this.sampleTerrainHeight(worldX, worldZ + eps);
    return Math.hypot(hr - hl, hu - hd) / (2 * eps);
  }

  // True 360-degree natural continent heightfield: rolling hills, winding rivers, gorges, cliffs & alpine peaks
  public sampleTerrainHeight(worldX: number, worldZ: number): number {
    const blend = this.biomeManager.sampleBiomeAtXZ(worldX, worldZ);
    const freq = blend.terrainFrequency;
    const amp = blend.terrainAmplitude;

    // Domain warp for authentic geological ridges and winding mountain passes
    const warpX = fbm2D(worldX * freq * 0.45, worldZ * freq * 0.45, this.seed + 19, 2) * 34;
    const warpZ = fbm2D(worldX * freq * 0.45 + 31, worldZ * freq * 0.45 - 17, this.seed + 41, 2) * 34;
    const wx = worldX + warpX;
    const wz = worldZ + warpZ;

    const continental = fbm2D(wx * freq * 0.42, wz * freq * 0.42, this.seed + 7, 3);
    const hills = fbm2D(wx * freq, wz * freq, this.seed, 4);
    const ridges = ridgedFbm2D(wx * freq * 0.72, wz * freq * 0.72, this.seed + 77, 4);
    const micro = fbm2D(worldX * 0.042, worldZ * 0.042, this.seed + 211, 2) * 1.9;

    // Mountain pass / saddle mask carves breathable valleys between high alpine ranges
    const mountainBelt = smoothstep(-0.15, 0.55, continental);
    const rawMountain =
      hills * amp * 0.75 +
      Math.pow(ridges, blend.ridgeSharpness) * amp * (0.45 + mountainBelt * 1.35) +
      continental * 14;

    // Gentle geological terrace strata on cliffs
    const terraceStep = 9.0;
    const terraced =
      rawMountain +
      Math.sin((rawMountain / terraceStep) * Math.PI * 2) * (terraceStep * 0.08);

    // Winding natural river channels carved across valleys
    const riverDist = this.sampleRiverFactor(worldX, worldZ);
    const riverBank = smoothstep(0.45, 2.2, riverDist);
    const riverCut = (1 - riverBank) * (blend.hasWater ? 14.5 : 8.5);

    let h = terraced * (0.35 + 0.65 * riverBank) + micro - riverCut + 5.5;

    if (blend.hasWater && riverDist < 1.35) {
      const centerMask = 1 - smoothstep(0.25, 1.35, riverDist);
      const riverBed = blend.waterLevel - 2.8;
      h = h * (1 - centerMask * 0.72) + riverBed * (centerMask * 0.72);
    }

    // Sky Kingdom islands suspended above misty horizons
    if (blend.primary.id === 'sky_kingdom' && blend.blendFactor < 0.5) {
      const islandNoise = fbm2D(wx * 0.015, wz * 0.015, this.seed + 909, 3);
      const cliffEdge = smoothstep(-0.1, 0.2, islandNoise);
      h = -22 + cliffEdge * (28 + ridges * 30);
    }

    // Smooth starting meadow around origin (0,0) so initial spawn & landing strip are scenic and clear
    const distOrigin = Math.hypot(worldX, worldZ);
    if (distOrigin < 95) {
      const originFlat = 1 - smoothstep(28, 95, distOrigin);
      const meadowH = 8.0 + hills * 2.5;
      h = h * (1 - originFlat) + meadowH * originFlat;
    }

    // Smooth Horizon Sanctuary landing plateau around finishTarget
    const distFinish = Math.hypot(worldX - this.finishTarget.x, worldZ - this.finishTarget.z);
    if (distFinish < 78) {
      const plateauMask = 1 - smoothstep(28, 78, distFinish);
      const plateauH = 18.0;
      h = h * (1 - plateauMask) + plateauH * plateauMask;
    }

    return h;
  }

  public generateChunkData(cx: number, cz: number, vegetationDensity = 1.0): ChunkData {
    const worldX = cx * CHUNK_SIZE;
    const worldZ = cz * CHUNK_SIZE;
    const centerX = worldX + CHUNK_SIZE * 0.5;
    const centerZ = worldZ + CHUNK_SIZE * 0.5;
    const blend = this.biomeManager.sampleBiomeAtXZ(centerX, centerZ);
    const biome = blend.primary;

    const chunkSeed =
      (this.seed ^ Math.imul(cx, 73856093) ^ Math.imul(cz, 19349663)) >>> 0;
    const rand = mulberry32(chunkSeed);

    const vegetation: VegetationInstance[] = [];
    const caves: CaveFormation[] = [];
    const collectibles: CollectibleNode[] = [];
    const updrafts: ThermalUpdraft[] = [];

    const distFinish = Math.hypot(centerX - this.finishTarget.x, centerZ - this.finishTarget.z);
    const isFinishChunk = distFinish <= CHUNK_SIZE * 0.85;

    // 1. Natural Forests, Riverside Boulders & Cliff Spires (respecting waterlines & steep cliffs)
    const propCount = Math.floor(38 * clamp(vegetationDensity, 0.3, 1.0));
    for (let i = 0; i < propCount; i++) {
      const px = worldX + rand() * CHUNK_SIZE;
      const pz = worldZ + rand() * CHUNK_SIZE;

      // Keep Finish Sanctuary landing zone clear of trees
      if (Math.hypot(px - this.finishTarget.x, pz - this.finishTarget.z) < 34) continue;

      const py = this.sampleTerrainHeight(px, pz);
      if (biome.hasWater && py < blend.waterLevel - 0.15) continue;
      if (py < -16) continue;

      const slope = this.sampleTerrainSlope(px, pz);
      if (slope > 1.15) continue; // Do not plant trees sideways on sheer vertical cliffs

      const isShoreline =
        biome.hasWater && py >= blend.waterLevel - 0.15 && py < blend.waterLevel + 1.6;
      const isHighCrag = py > 28 || slope > 0.72;

      let variant: VegetationInstance['variant'] = 'pine';
      if (isShoreline || rand() < 0.18) {
        variant = 'boulder';
      } else if (isHighCrag) {
        variant = rand() > 0.45 ? 'rock_spire' : 'boulder';
      } else if (biome.id === 'emerald_forest') {
        variant = rand() > 0.35 ? 'pine' : 'broadleaf';
      } else if (biome.id === 'frozen_highlands') {
        variant = rand() > 0.28 ? 'pine' : 'rock_spire';
      } else if (biome.id === 'desert_canyon') {
        variant = rand() > 0.35 ? 'rock_spire' : 'boulder';
      } else if (biome.id === 'tropical_islands') {
        variant = rand() > 0.3 ? 'palm' : 'broadleaf';
      } else if (biome.id === 'autumn_valley') {
        variant = rand() > 0.2 ? 'autumn_tree' : 'broadleaf';
      } else if (biome.id === 'volcanic_lands') {
        variant = rand() > 0.35 ? 'rock_spire' : 'boulder';
      } else if (biome.id === 'sky_kingdom') {
        variant = rand() > 0.4 ? 'crystal' : 'broadleaf';
      }

      const scale = variant === 'boulder' ? 0.75 + rand() * 1.45 : 0.9 + rand() * 1.0;

      // Exact physical bounding geometry metrics for 3D Collision Science
      let trunkHeight = 5.2 * scale;
      let trunkRadius = 0.45 * scale;
      let crownYOffset = 6.2 * scale;
      let crownRadius = 2.45 * scale;

      if (variant === 'boulder') {
        trunkHeight = 0;
        trunkRadius = 0;
        crownYOffset = 0.85 * scale;
        crownRadius = 1.65 * scale;
      } else if (variant === 'rock_spire' || variant === 'crystal') {
        trunkHeight = 8.4 * scale;
        trunkRadius = 1.6 * scale;
        crownYOffset = 4.2 * scale;
        crownRadius = 1.7 * scale;
      } else if (variant === 'palm') {
        trunkHeight = 6.2 * scale;
        trunkRadius = 0.34 * scale;
        crownYOffset = 6.1 * scale;
        crownRadius = 2.3 * scale;
      } else if (variant === 'broadleaf' || variant === 'autumn_tree') {
        trunkHeight = 4.0 * scale;
        trunkRadius = 0.46 * scale;
        crownYOffset = 5.4 * scale;
        crownRadius = 2.75 * scale;
      }

      vegetation.push({
        x: px,
        y: py - 0.3,
        z: pz,
        scale,
        rotationY: rand() * Math.PI * 2,
        variant,
        tintFactor: rand(),
        trunkHeight,
        trunkRadius,
        crownYOffset,
        crownRadius,
      });
    }

    // 2. Natural Hollow Mountain Caves & Gorge Tunnels embedded organically into ridges/passes
    if (Math.hypot(centerX, centerZ) > 120 && !isFinishChunk && rand() > 0.68) {
      const caveX = worldX + CHUNK_SIZE * (0.3 + rand() * 0.4);
      const caveZ = worldZ + CHUNK_SIZE * (0.3 + rand() * 0.4);
      const floorY = this.sampleTerrainHeight(caveX, caveZ);
      if (floorY > (biome.hasWater ? blend.waterLevel + 1.5 : -10) && floorY < 34) {
        const radius = 8.2 + rand() * 3.4;
        const length = 26 + rand() * 14;
        caves.push({
          id: `cave_${cx}_${cz}`,
          x: caveX,
          y: floorY - 1.2,
          z: caveZ,
          radius,
          length,
          rotationY: rand() * Math.PI,
          biomeId: biome.id,
          wallThickness: 3.4,
        });

        // Subtle natural relic tucked exclusively inside mountain cave hearts
        collectibles.push({
          id: `cave_col_${cx}_${cz}`,
          kind: rand() > 0.45 ? 'rare_crystal' : 'golden_feather',
          x: caveX,
          y: floorY + radius * 0.42,
          z: caveZ,
          collected: false,
          value: 3,
        });
      }
    }

    // 3. Natural Rising Thermal Currents over Sun-Warmed Valleys & Ridges (invisible rising warm air columns)
    if (rand() > 0.52) {
      const ux = worldX + CHUNK_SIZE * (0.25 + rand() * 0.5);
      const uz = worldZ + CHUNK_SIZE * (0.25 + rand() * 0.5);
      const uy = Math.max(this.sampleTerrainHeight(ux, uz), blend.waterLevel);
      updrafts.push({
        id: `upd_${cx}_${cz}`,
        x: ux,
        y: uy + 1,
        z: uz,
        radius: 12.0,
        height: 46,
      });
    }

    return {
      key: `${cx},${cz}`,
      cx,
      cz,
      worldX,
      worldZ,
      biomeId: biome.id,
      vegetation,
      caves,
      collectibles,
      updrafts,
      hasRiver: biome.hasWater,
      waterLevel: blend.waterLevel,
      waterHex: blend.waterHex,
      isFinishChunk,
    };
  }
}

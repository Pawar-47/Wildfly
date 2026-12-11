import { CHUNK_SIZE, ChunkData, WorldGenerator } from './WorldGenerator';

export type ChunkLOD = 'near' | 'mid' | 'far';

export interface ManagedChunk {
  data: ChunkData;
  lod: ChunkLOD;
  lastTouchedFrame: number;
}

export interface ChunkLifecycleCallbacks {
  onChunkCreate: (chunk: ManagedChunk) => void;
  onChunkLodChange: (chunk: ManagedChunk) => void;
  onChunkUnload: (key: string) => void;
}

export class ChunkManager {
  private worldGen: WorldGenerator;
  private activeChunks = new Map<string, ManagedChunk>();
  private viewRadius = 3; // Symmetric 360-degree radial chunk window around bird
  private frameCounter = 0;
  private vegetationDensity = 1.0;

  constructor(worldGen: WorldGenerator) {
    this.worldGen = worldGen;
  }

  public configure(viewDistanceChunks: number, vegetationDensity: number): void {
    this.viewRadius = Math.max(2, Math.min(4, Math.round(viewDistanceChunks)));
    this.vegetationDensity = vegetationDensity;
  }

  public reset(callbacks?: ChunkLifecycleCallbacks): void {
    if (callbacks) {
      for (const key of this.activeChunks.keys()) {
        callbacks.onChunkUnload(key);
      }
    }
    this.activeChunks.clear();
    this.frameCounter = 0;
  }

  public getActiveChunks(): IterableIterator<ManagedChunk> {
    return this.activeChunks.values();
  }

  public getChunk(cx: number, cz: number): ManagedChunk | undefined {
    return this.activeChunks.get(`${cx},${cz}`);
  }

  public getChunkCount(): number {
    return this.activeChunks.size;
  }

  public update(
    playerX: number,
    playerZ: number,
    callbacks: ChunkLifecycleCallbacks,
    maxNewChunksPerFrame = 3
  ): void {
    this.frameCounter++;
    const centerCx = Math.floor(playerX / CHUNK_SIZE);
    const centerCz = Math.floor(playerZ / CHUNK_SIZE);

    const neededKeys = new Set<string>();
    const toCreate: { cx: number; cz: number; distSq: number; lod: ChunkLOD; key: string }[] = [];

    for (let dz = -this.viewRadius; dz <= this.viewRadius; dz++) {
      for (let dx = -this.viewRadius; dx <= this.viewRadius; dx++) {
        const distSq = dx * dx + dz * dz;
        if (distSq > (this.viewRadius + 0.5) * (this.viewRadius + 0.5)) continue;

        const cx = centerCx + dx;
        const cz = centerCz + dz;
        const key = `${cx},${cz}`;
        neededKeys.add(key);

        const chunkDist = Math.sqrt(distSq);
        const lod: ChunkLOD =
          chunkDist <= 1.55 ? 'near' : chunkDist <= 2.65 ? 'mid' : 'far';

        const existing = this.activeChunks.get(key);
        if (existing) {
          existing.lastTouchedFrame = this.frameCounter;
          if (existing.lod !== lod) {
            existing.lod = lod;
            callbacks.onChunkLodChange(existing);
          }
        } else {
          toCreate.push({ cx, cz, distSq, lod, key });
        }
      }
    }

    // Build nearest chunks first so immediate terrain & trees always pop in seamlessly
    toCreate.sort((a, b) => a.distSq - b.distSq);
    const limit = Math.min(maxNewChunksPerFrame, toCreate.length);
    for (let i = 0; i < limit; i++) {
      const item = toCreate[i];
      const data = this.worldGen.generateChunkData(item.cx, item.cz, this.vegetationDensity);
      const managed: ManagedChunk = {
        data,
        lod: item.lod,
        lastTouchedFrame: this.frameCounter,
      };
      this.activeChunks.set(item.key, managed);
      callbacks.onChunkCreate(managed);
    }

    for (const [key] of this.activeChunks) {
      if (!neededKeys.has(key)) {
        this.activeChunks.delete(key);
        callbacks.onChunkUnload(key);
      }
    }
  }
}

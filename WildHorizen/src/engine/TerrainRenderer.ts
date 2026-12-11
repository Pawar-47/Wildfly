import * as THREE from 'three';
import { mergeGeometries } from 'three/examples/jsm/utils/BufferGeometryUtils.js';
import { BiomeManager } from '../core/BiomeManager';
import { CHUNK_SIZE, ChunkData, WorldGenerator } from '../core/WorldGenerator';
import { ChunkLOD, ManagedChunk } from '../core/ChunkManager';
import { ProceduralTextureSet } from './TextureAtlas';

interface RenderedChunk {
  key: string;
  group: THREE.Group;
  terrainMesh: THREE.Mesh;
  lod: ChunkLOD;
  collectibleMeshes: Map<string, THREE.Object3D>;
  waterMesh: THREE.Mesh | null;
  waterMat: THREE.ShaderMaterial | null;
}

const _colorA = new THREE.Color();
const _colorB = new THREE.Color();
const _colorRock = new THREE.Color();
const _colorShore = new THREE.Color();
const _colorPeak = new THREE.Color();
const _colorOut = new THREE.Color();
const _dummy = new THREE.Object3D();
const _instColor = new THREE.Color();
const _waterShallow = new THREE.Color();
const _waterDeep = new THREE.Color();

export class TerrainRenderer {
  private parentGroup = new THREE.Group();
  private renderedChunks = new Map<string, RenderedChunk>();
  private worldGen: WorldGenerator;
  private biomeManager: BiomeManager;
  private textures: ProceduralTextureSet;

  private terrainMat: THREE.MeshStandardMaterial;
  private rockObstacleMatBase: THREE.MeshStandardMaterial;

  private pineTrunkGeo: THREE.BufferGeometry;
  private broadleafTrunkGeo: THREE.BufferGeometry;
  private pineCrownGeo: THREE.BufferGeometry;
  private broadleafCrownGeo: THREE.BufferGeometry;
  private palmTrunkGeo: THREE.BufferGeometry;
  private palmCrownGeo: THREE.BufferGeometry;
  private boulderGeo: THREE.BufferGeometry;
  private spireGeo: THREE.BufferGeometry;
  private quartzGeo: THREE.BufferGeometry;
  private caveTunnelGeo: THREE.BufferGeometry;
  private stalactiteGeo: THREE.BufferGeometry;

  private sanctuaryPadGeo: THREE.CylinderGeometry;
  private sanctuaryStepGeo: THREE.CylinderGeometry;
  private sanctuaryPillarGeo: THREE.CylinderGeometry;
  private sanctuaryBrazierGeo: THREE.CylinderGeometry;
  private sanctuaryEmberGeo: THREE.DodecahedronGeometry;

  private trunkMat: THREE.MeshStandardMaterial;
  private pineMat: THREE.MeshStandardMaterial;
  private broadleafMat: THREE.MeshStandardMaterial;
  private palmMat: THREE.MeshStandardMaterial;
  private boulderMat: THREE.MeshStandardMaterial;
  private rockMat: THREE.MeshStandardMaterial;
  private quartzMat: THREE.MeshStandardMaterial;
  private sanctuaryStoneMat: THREE.MeshStandardMaterial;
  private sanctuaryEmberMat: THREE.MeshStandardMaterial;

  // Natural cave-only subtle collectibles (sculpted feather plume & raw mineral shard)
  private featherGeo: THREE.ExtrudeGeometry;
  private shardGeo: THREE.DodecahedronGeometry;
  private featherMat: THREE.MeshStandardMaterial;
  private shardMat: THREE.MeshStandardMaterial;

  private sharedGeos: THREE.BufferGeometry[] = [];
  private sharedMats: THREE.Material[] = [];

  private sunDirRef = new THREE.Vector3(0.4, 0.6, -0.5).normalize();
  private sunColorRef = new THREE.Color(0xfff3d6);
  private skyTopRef = new THREE.Color(0x265c96);
  private skyHorizonRef = new THREE.Color(0x9ec9e2);
  private fogColorRef = new THREE.Color(0xa6cede);

  constructor(
    scene: THREE.Scene,
    worldGen: WorldGenerator,
    biomeManager: BiomeManager,
    textures: ProceduralTextureSet
  ) {
    this.worldGen = worldGen;
    this.biomeManager = biomeManager;
    this.textures = textures;
    scene.add(this.parentGroup);

    this.terrainMat = new THREE.MeshStandardMaterial({
      vertexColors: true,
      map: this.textures.terrainDetailMap,
      bumpMap: this.textures.terrainBumpMap,
      bumpScale: 0.62,
      roughness: 0.88,
      metalness: 0.02,
    });
    this.terrainMat.customProgramCacheKey = () => 'skybound_oem_terrain_v4';
    this.terrainMat.onBeforeCompile = (shader) => {
      shader.vertexShader =
        'varying vec3 vTerrainWorldPos;\nvarying vec3 vTerrainWorldNormal;\n' +
        shader.vertexShader
          .replace(
            '#include <beginnormal_vertex>',
            `#include <beginnormal_vertex>
            vTerrainWorldNormal = normalize(mat3(modelMatrix) * objectNormal);`
          )
          .replace(
            '#include <begin_vertex>',
            `#include <begin_vertex>
            vTerrainWorldPos = (modelMatrix * vec4(transformed, 1.0)).xyz;`
          );

      shader.fragmentShader =
        `varying vec3 vTerrainWorldPos;
        varying vec3 vTerrainWorldNormal;
        float terrainHash(vec2 p) {
          return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
        }
        float terrainNoise(vec2 p) {
          vec2 i = floor(p);
          vec2 f = fract(p);
          f = f * f * (3.0 - 2.0 * f);
          float a = terrainHash(i);
          float b = terrainHash(i + vec2(1.0, 0.0));
          float c = terrainHash(i + vec2(0.0, 1.0));
          float d = terrainHash(i + vec2(1.0, 1.0));
          return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
        }
        ` +
        shader.fragmentShader.replace(
          '#include <color_fragment>',
          `#include <color_fragment>
          float upDot = clamp(abs(vTerrainWorldNormal.y), 0.0, 1.0);
          float cliffMask = smoothstep(0.76, 0.36, upDot);
          float turfFine = terrainNoise(vTerrainWorldPos.xz * 1.45);
          float turfMacro = terrainNoise(vTerrainWorldPos.xz * 0.14);
          float turfMod = 0.84 + turfFine * 0.18 + turfMacro * 0.16;
          float strataWarp = terrainNoise(vTerrainWorldPos.xz * 0.11) * 4.2;
          float strata = sin((vTerrainWorldPos.y + strataWarp) * 1.75) * 0.5 + 0.5;
          float fissure = smoothstep(0.42, 0.58, terrainNoise(vec2(vTerrainWorldPos.x * 0.4 + vTerrainWorldPos.z * 0.4, vTerrainWorldPos.y * 0.9)));
          float rockGrain = terrainNoise(vec2(vTerrainWorldPos.x + vTerrainWorldPos.z, vTerrainWorldPos.y * 1.9) * 0.72);
          float cliffMod = 0.64 + strata * 0.30 + rockGrain * 0.22 - (1.0 - fissure) * 0.14;
          diffuseColor.rgb *= mix(turfMod, cliffMod, cliffMask);`
        );
    };

    this.rockObstacleMatBase = new THREE.MeshStandardMaterial({
      color: 0xffffff,
      map: this.textures.rockDetailMap,
      bumpMap: this.textures.rockBumpMap,
      bumpScale: 0.75,
      vertexColors: true,
      roughness: 0.88,
      metalness: 0.04,
    });

    // 1. Botanical Conifer (Flared Buttress Trunk + Layered Irregular Bough Whorls)
    const pineRoot = new THREE.CylinderGeometry(0.22, 0.6, 3.8, 8);
    pineRoot.translate(0, 1.9, 0);
    this.pineTrunkGeo = this.applyVerticalGradientAO(pineRoot, 0, 3.8, 0.62, 1.0);

    const boughParts: THREE.BufferGeometry[] = [];
    const tierHeights = [2.4, 3.6, 4.9, 6.1, 7.3, 8.4];
    const tierRadii = [2.45, 2.05, 1.68, 1.28, 0.9, 0.52];
    for (let t = 0; t < tierHeights.length; t++) {
      const y = tierHeights[t];
      const rad = tierRadii[t];
      const branches = t >= 4 ? 4 : 6;
      for (let b = 0; b < branches; b++) {
        const ang = (b / branches) * Math.PI * 2 + t * 0.48;
        const puff = this.displaceSpherical(new THREE.IcosahedronGeometry(rad * 0.56, 1), 0.18);
        puff.scale(1.15, 0.44, 0.88);
        puff.rotateZ(-0.18);
        puff.translate(rad * 0.42, 0, 0);
        puff.rotateY(ang);
        puff.translate(0, y, 0);
        boughParts.push(puff);
      }
      const core = this.displaceSpherical(new THREE.IcosahedronGeometry(rad * 0.48, 1), 0.14);
      core.scale(1, 0.75, 1);
      core.translate(0, y + 0.3, 0);
      boughParts.push(core);
    }
    this.pineCrownGeo = this.applyCrownAO(this.mergeClean(boughParts), 5.3, 3.8);

    // 2. Organic Forked Broadleaf / Autumn Tree Trunk & Multi-Lobe Canopy
    const mainTrunk = new THREE.CylinderGeometry(0.28, 0.62, 3.8, 8);
    mainTrunk.translate(0, 1.9, 0);
    const branchL = new THREE.CylinderGeometry(0.14, 0.24, 2.1, 6);
    branchL.rotateZ(0.58);
    branchL.translate(-0.62, 3.7, 0.22);
    const branchR = new THREE.CylinderGeometry(0.14, 0.24, 2.0, 6);
    branchR.rotateZ(-0.52);
    branchR.translate(0.58, 3.65, -0.2);
    this.broadleafTrunkGeo = this.applyVerticalGradientAO(
      this.mergeClean([mainTrunk, branchL, branchR]),
      0,
      4.8,
      0.6,
      1.0
    );

    const lobeA = this.displaceSpherical(new THREE.IcosahedronGeometry(1.82, 2), 0.17);
    lobeA.translate(0, 5.0, 0);
    const lobeB = this.displaceSpherical(new THREE.IcosahedronGeometry(1.42, 2), 0.17);
    lobeB.translate(-1.12, 4.35, 0.62);
    const lobeC = this.displaceSpherical(new THREE.IcosahedronGeometry(1.38, 2), 0.17);
    lobeC.translate(1.08, 4.45, -0.52);
    const lobeD = this.displaceSpherical(new THREE.IcosahedronGeometry(1.22, 2), 0.16);
    lobeD.translate(0.12, 6.0, 0.22);
    this.broadleafCrownGeo = this.applyCrownAO(
      this.mergeClean([lobeA, lobeB, lobeC, lobeD]),
      5.0,
      3.0
    );

    // 3. Curved Tropical Palm Trunk + Arched Frond Canopy
    const palmSeg1 = new THREE.CylinderGeometry(0.28, 0.44, 2.2, 8);
    palmSeg1.translate(0, 1.1, 0);
    const palmSeg2 = new THREE.CylinderGeometry(0.21, 0.28, 2.2, 8);
    palmSeg2.rotateZ(0.16);
    palmSeg2.translate(-0.18, 3.1, 0);
    const palmSeg3 = new THREE.CylinderGeometry(0.14, 0.21, 2.0, 8);
    palmSeg3.rotateZ(0.28);
    palmSeg3.translate(-0.56, 4.9, 0);
    this.palmTrunkGeo = this.applyVerticalGradientAO(
      this.mergeClean([palmSeg1, palmSeg2, palmSeg3]),
      0,
      6.0,
      0.64,
      1.0
    );

    const frondGeos: THREE.BufferGeometry[] = [];
    for (let f = 0; f < 7; f++) {
      const frond = new THREE.ConeGeometry(0.54, 3.0, 6);
      frond.scale(1, 1, 0.22);
      frond.rotateZ(Math.PI * 0.64);
      frond.translate(1.25, 0, 0);
      frond.rotateY((f / 7) * Math.PI * 2);
      frond.translate(-0.82, 5.88, 0);
      frondGeos.push(frond);
    }
    this.palmCrownGeo = this.applyCrownAO(this.mergeClean(frondGeos), 5.6, 2.8);

    // 4. Stratified Boulders, Crag Spires, Alpine Quartz Columns & Hollow Cave Tunnels
    this.boulderGeo = this.createDisplacedBoulderGeometry(1.65, 2);
    this.spireGeo = this.createDisplacedSpireGeometry(2.1, 8.8, 12, 18, 0.28);
    this.quartzGeo = this.createQuartzColumnGeometry();
    this.caveTunnelGeo = this.createNaturalCaveTunnelGeometry();
    this.stalactiteGeo = this.createDisplacedSpireGeometry(0.45, 2.8, 7, 8, 0.2);
    this.stalactiteGeo.rotateX(Math.PI);

    // 5. Grounded Ancient Stone Sanctuary Finish Plateau (Zero floating neon rings or spheres)
    this.sanctuaryPadGeo = new THREE.CylinderGeometry(23, 25.5, 2.2, 28);
    this.sanctuaryStepGeo = new THREE.CylinderGeometry(12, 14.5, 1.1, 20);
    this.sanctuaryPillarGeo = new THREE.CylinderGeometry(0.95, 1.45, 11.5, 9);
    this.sanctuaryPillarGeo.translate(0, 5.75, 0);
    this.sanctuaryBrazierGeo = new THREE.CylinderGeometry(1.18, 0.72, 0.85, 10);
    this.sanctuaryEmberGeo = new THREE.DodecahedronGeometry(0.62, 0);

    // Materials
    this.trunkMat = new THREE.MeshStandardMaterial({
      color: 0x5c4333,
      map: this.textures.barkMap,
      vertexColors: true,
      roughness: 0.92,
    });
    this.pineMat = new THREE.MeshStandardMaterial({
      color: 0xffffff,
      vertexColors: true,
      roughness: 0.84,
    });
    this.broadleafMat = new THREE.MeshStandardMaterial({
      color: 0xffffff,
      vertexColors: true,
      roughness: 0.82,
    });
    this.palmMat = new THREE.MeshStandardMaterial({
      color: 0xffffff,
      vertexColors: true,
      roughness: 0.8,
    });
    this.boulderMat = new THREE.MeshStandardMaterial({
      color: 0xffffff,
      map: this.textures.rockDetailMap,
      bumpMap: this.textures.rockBumpMap,
      bumpScale: 0.62,
      vertexColors: true,
      roughness: 0.9,
    });
    this.rockMat = new THREE.MeshStandardMaterial({
      color: 0xffffff,
      map: this.textures.rockDetailMap,
      bumpMap: this.textures.rockBumpMap,
      bumpScale: 0.68,
      vertexColors: true,
      roughness: 0.88,
      metalness: 0.05,
    });
    this.quartzMat = new THREE.MeshStandardMaterial({
      color: 0xdbe6ef,
      map: this.textures.rockDetailMap,
      roughness: 0.42,
      metalness: 0.08,
    });
    this.sanctuaryStoneMat = new THREE.MeshStandardMaterial({
      color: 0xb8b2a8,
      map: this.textures.rockDetailMap,
      bumpMap: this.textures.rockBumpMap,
      bumpScale: 0.55,
      roughness: 0.86,
      metalness: 0.04,
    });
    this.sanctuaryEmberMat = new THREE.MeshStandardMaterial({
      color: 0xc26d27,
      emissive: 0x7c3310,
      emissiveIntensity: 0.5,
      roughness: 0.72,
    });

    // Natural sculpted feather & mineral shard exclusively inside deep caves
    const fShape = new THREE.Shape();
    fShape.moveTo(0, 0);
    fShape.bezierCurveTo(0.28, 0.25, 0.24, 0.95, 0.04, 1.32);
    fShape.lineTo(0, 1.42);
    fShape.lineTo(-0.04, 1.32);
    fShape.bezierCurveTo(-0.24, 0.95, -0.28, 0.25, 0, 0);
    this.featherGeo = new THREE.ExtrudeGeometry(fShape, {
      depth: 0.025,
      bevelEnabled: true,
      bevelThickness: 0.01,
      bevelSize: 0.01,
    });
    this.featherGeo.translate(0, -0.65, 0);
    this.shardGeo = new THREE.DodecahedronGeometry(0.45, 0);
    this.shardGeo.scale(0.65, 1.55, 0.65);

    this.featherMat = new THREE.MeshStandardMaterial({
      color: 0xd6a64f,
      roughness: 0.55,
      metalness: 0.15,
    });
    this.shardMat = new THREE.MeshStandardMaterial({
      color: 0x8fb8cc,
      roughness: 0.32,
      metalness: 0.12,
    });

    this.sharedGeos = [
      this.pineTrunkGeo,
      this.broadleafTrunkGeo,
      this.pineCrownGeo,
      this.broadleafCrownGeo,
      this.palmTrunkGeo,
      this.palmCrownGeo,
      this.boulderGeo,
      this.spireGeo,
      this.quartzGeo,
      this.caveTunnelGeo,
      this.stalactiteGeo,
      this.sanctuaryPadGeo,
      this.sanctuaryStepGeo,
      this.sanctuaryPillarGeo,
      this.sanctuaryBrazierGeo,
      this.sanctuaryEmberGeo,
      this.featherGeo,
      this.shardGeo,
    ];

    this.sharedMats = [
      this.terrainMat,
      this.rockObstacleMatBase,
      this.trunkMat,
      this.pineMat,
      this.broadleafMat,
      this.palmMat,
      this.boulderMat,
      this.rockMat,
      this.quartzMat,
      this.sanctuaryStoneMat,
      this.sanctuaryEmberMat,
      this.featherMat,
      this.shardMat,
    ];
  }

  private mergeClean(geos: THREE.BufferGeometry[]): THREE.BufferGeometry {
    const normalized = geos.map((g) => {
      const nonIdx = g.index ? g.toNonIndexed() : g;
      if (!nonIdx.attributes.uv) {
        const count = nonIdx.attributes.position.count;
        nonIdx.setAttribute('uv', new THREE.BufferAttribute(new Float32Array(count * 2), 2));
      }
      return nonIdx;
    });
    const merged = mergeGeometries(normalized, false);
    geos.forEach((g) => g.dispose());
    normalized.forEach((g) => g.dispose());
    return merged ?? new THREE.BoxGeometry(1, 1, 1);
  }

  private applyVerticalGradientAO(
    geo: THREE.BufferGeometry,
    minY: number,
    maxY: number,
    bottomAo: number,
    topAo: number
  ): THREE.BufferGeometry {
    const pos = geo.attributes.position;
    const colors = new Float32Array(pos.count * 3);
    const span = Math.max(0.01, maxY - minY);
    for (let i = 0; i < pos.count; i++) {
      const t = Math.max(0, Math.min(1, (pos.getY(i) - minY) / span));
      const ao = bottomAo + (topAo - bottomAo) * t;
      colors[i * 3] = ao;
      colors[i * 3 + 1] = ao;
      colors[i * 3 + 2] = ao;
    }
    geo.setAttribute('color', new THREE.BufferAttribute(colors, 3));
    return geo;
  }

  private applyCrownAO(
    geo: THREE.BufferGeometry,
    centerY: number,
    radius: number
  ): THREE.BufferGeometry {
    const pos = geo.attributes.position;
    const colors = new Float32Array(pos.count * 3);
    for (let i = 0; i < pos.count; i++) {
      const x = pos.getX(i);
      const y = pos.getY(i) - centerY;
      const z = pos.getZ(i);
      const radial = Math.min(1, Math.hypot(x, y, z) / Math.max(0.1, radius));
      const topLight = Math.max(0, Math.min(1, (y / Math.max(0.1, radius) + 1) * 0.5));
      const shade = 0.62 + radial * 0.24 + topLight * 0.24;
      colors[i * 3] = shade;
      colors[i * 3 + 1] = shade;
      colors[i * 3 + 2] = shade;
    }
    geo.setAttribute('color', new THREE.BufferAttribute(colors, 3));
    return geo;
  }

  private displaceSpherical(geo: THREE.BufferGeometry, amount: number): THREE.BufferGeometry {
    const pos = geo.attributes.position;
    for (let i = 0; i < pos.count; i++) {
      const x = pos.getX(i);
      const y = pos.getY(i);
      const z = pos.getZ(i);
      const n =
        1 +
        (Math.sin(x * 3.6 + y * 4.1) * Math.cos(z * 3.9 - x * 2.4) +
          0.5 * Math.sin(y * 7.2 + z * 5.8)) *
          amount;
      pos.setXYZ(i, x * n, y * n, z * n);
    }
    geo.computeVertexNormals();
    return geo;
  }

  private createDisplacedBoulderGeometry(radius: number, detail: number): THREE.BufferGeometry {
    const geo = new THREE.DodecahedronGeometry(radius, detail);
    const pos = geo.attributes.position;
    const colors = new Float32Array(pos.count * 3);
    for (let i = 0; i < pos.count; i++) {
      const x = pos.getX(i);
      const y = pos.getY(i);
      const z = pos.getZ(i);
      const n =
        1 +
        0.24 * Math.sin(x * 2.7 + y * 3.1) +
        0.16 * Math.cos(z * 3.4 - x * 2.2) +
        0.08 * Math.sin(y * 6.5);
      const ny = Math.max(-0.4 * radius, y * n * 0.74 + 0.34 * radius);
      pos.setXYZ(i, x * n, ny, z * n);
      const ao = Math.max(0.62, Math.min(1.04, 0.7 + (ny / (radius * 1.4)) * 0.32));
      colors[i * 3] = ao;
      colors[i * 3 + 1] = ao;
      colors[i * 3 + 2] = ao;
    }
    geo.setAttribute('color', new THREE.BufferAttribute(colors, 3));
    geo.computeVertexNormals();
    return geo;
  }

  private createDisplacedSpireGeometry(
    baseRadius: number,
    height: number,
    radialSegs: number,
    heightSegs: number,
    jitter: number
  ): THREE.BufferGeometry {
    const geo = new THREE.CylinderGeometry(
      baseRadius * 0.24,
      baseRadius * 1.18,
      height,
      radialSegs,
      heightSegs
    );
    geo.translate(0, height * 0.5, 0);
    const pos = geo.attributes.position;
    const colors = new Float32Array(pos.count * 3);
    for (let i = 0; i < pos.count; i++) {
      const x = pos.getX(i);
      const y = pos.getY(i);
      const z = pos.getZ(i);
      const hNorm = Math.max(0, Math.min(1, y / Math.max(0.01, height)));
      const strata = Math.sin(hNorm * Math.PI * 7) * 0.14;
      const facet = Math.sin(Math.atan2(z, x) * 5 + hNorm * 4.5) * jitter;
      const scale = 1 + strata + facet * (1 - hNorm * 0.35);
      pos.setXYZ(i, x * scale, y, z * scale);
      const ao = 0.68 + hNorm * 0.34 + strata * 0.2;
      colors[i * 3] = ao;
      colors[i * 3 + 1] = ao;
      colors[i * 3 + 2] = ao;
    }
    geo.setAttribute('color', new THREE.BufferAttribute(colors, 3));
    geo.computeVertexNormals();
    return geo;
  }

  private createNaturalCaveTunnelGeometry(): THREE.BufferGeometry {
    const shape = new THREE.Shape();
    const outerR = 1.38;
    const innerR = 1.0;
    const segs = 22;

    for (let i = 0; i <= segs; i++) {
      const t = i / segs;
      const theta = -0.18 + t * (Math.PI + 0.36);
      const rockBump =
        1 +
        0.16 * Math.sin(theta * 5.2) +
        0.11 * Math.cos(theta * 9.0) +
        (t > 0.25 && t < 0.75 ? 0.14 : 0.28);
      const px = Math.cos(theta) * outerR * rockBump;
      const py = Math.sin(theta) * outerR * rockBump;
      if (i === 0) shape.moveTo(px, py);
      else shape.lineTo(px, py);
    }

    for (let i = segs; i >= 0; i--) {
      const t = i / segs;
      const theta = -0.18 + t * (Math.PI + 0.36);
      const innerJagged = 1 + 0.08 * Math.sin(theta * 7.0) + 0.05 * Math.cos(theta * 11.0);
      const px = Math.cos(theta) * innerR * innerJagged;
      const py = Math.sin(theta) * innerR * innerJagged;
      shape.lineTo(px, py);
    }
    shape.closePath();

    const geo = new THREE.ExtrudeGeometry(shape, {
      depth: 1.0,
      steps: 10,
      bevelEnabled: true,
      bevelThickness: 0.06,
      bevelSize: 0.06,
      bevelSegments: 2,
    });
    geo.translate(0, 0, -0.5);

    const pos = geo.attributes.position;
    const colors = new Float32Array(pos.count * 3);
    for (let i = 0; i < pos.count; i++) {
      const x = pos.getX(i);
      const y = pos.getY(i);
      const z = pos.getZ(i);
      const warp = 1 + 0.12 * Math.sin(z * 11 + y * 5.5) * Math.cos(x * 4.5);
      pos.setXYZ(i, x * warp, y * (1 + 0.07 * Math.sin(z * 9 + x * 4)), z);

      const r = Math.hypot(x, y);
      const ao = r < 1.12 ? 0.54 : 0.88 + Math.max(0, y) * 0.12;
      colors[i * 3] = ao;
      colors[i * 3 + 1] = ao;
      colors[i * 3 + 2] = ao;
    }
    geo.setAttribute('color', new THREE.BufferAttribute(colors, 3));
    geo.computeVertexNormals();
    return geo;
  }

  private createQuartzColumnGeometry(): THREE.BufferGeometry {
    const a = new THREE.CylinderGeometry(0.65, 1.15, 5.4, 6);
    a.translate(0, 2.7, 0);
    const b = new THREE.CylinderGeometry(0.45, 0.85, 4.1, 6);
    b.rotateZ(0.22);
    b.translate(-0.78, 2.0, 0.35);
    const c = new THREE.CylinderGeometry(0.42, 0.78, 3.7, 6);
    c.rotateZ(-0.18);
    c.rotateX(0.18);
    c.translate(0.72, 1.8, -0.3);
    return this.mergeClean([a, b, c]);
  }

  private createWaterShaderMaterial(data: ChunkData): THREE.ShaderMaterial {
    const isVolcanic = data.biomeId === 'volcanic_lands';
    _waterDeep.setHex(data.waterHex);
    _waterShallow
      .setHex(data.waterHex)
      .lerp(new THREE.Color(isVolcanic ? 0xff7b29 : 0x5ea8a6), 0.48);

    return new THREE.ShaderMaterial({
      transparent: !isVolcanic,
      depthWrite: isVolcanic,
      uniforms: {
        uTime: { value: 0 },
        uSunDir: { value: this.sunDirRef.clone() },
        uSunColor: { value: this.sunColorRef.clone() },
        uSkyTop: { value: this.skyTopRef.clone() },
        uSkyHorizon: { value: this.skyHorizonRef.clone() },
        uFogColor: { value: this.fogColorRef.clone() },
        uFogNear: { value: 175.0 },
        uFogFar: { value: 470.0 },
        uShallowColor: { value: _waterShallow.clone() },
        uDeepColor: { value: _waterDeep.clone() },
        uIsVolcanic: { value: isVolcanic ? 1.0 : 0.0 },
      },
      vertexShader: /* glsl */ `
        attribute float aBedDepth;
        varying vec3 vWorldPos;
        varying float vDepth;
        uniform float uTime;
        uniform float uIsVolcanic;

        void main() {
          vDepth = aBedDepth;
          vec3 pos = position;
          float waveAmp = smoothstep(0.0, 0.9, aBedDepth) * (uIsVolcanic > 0.5 ? 0.04 : 0.08);
          pos.y += (sin(pos.x * 0.48 + uTime * 1.65) + cos(pos.z * 0.42 - uTime * 1.35)) * 0.5 * waveAmp;
          vec4 wp = modelMatrix * vec4(pos, 1.0);
          vWorldPos = wp.xyz;
          gl_Position = projectionMatrix * viewMatrix * wp;
        }
      `,
      fragmentShader: /* glsl */ `
        varying vec3 vWorldPos;
        varying float vDepth;

        uniform float uTime;
        uniform vec3 uSunDir;
        uniform vec3 uSunColor;
        uniform vec3 uSkyTop;
        uniform vec3 uSkyHorizon;
        uniform vec3 uFogColor;
        uniform float uFogNear;
        uniform float uFogFar;
        uniform vec3 uShallowColor;
        uniform vec3 uDeepColor;
        uniform float uIsVolcanic;

        float wHash(vec2 p) {
          return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
        }

        float wNoise(vec2 p) {
          vec2 i = floor(p);
          vec2 f = fract(p);
          f = f * f * (3.0 - 2.0 * f);
          return mix(
            mix(wHash(i), wHash(i + vec2(1.0, 0.0)), f.x),
            mix(wHash(i + vec2(0.0, 1.0)), wHash(i + vec2(1.0, 1.0)), f.x),
            f.y
          );
        }

        float waveHeight(vec2 p) {
          vec2 p1 = p * 0.42 + vec2(uTime * 0.34, -uTime * 0.62);
          vec2 p2 = p * 0.88 + vec2(-uTime * 0.45, -uTime * 0.38);
          float n1 = wNoise(p1);
          float n2 = wNoise(p2) * 0.5;
          return n1 + n2;
        }

        void main() {
          if (vDepth <= -0.05) discard;

          vec2 uv = vWorldPos.xz;
          float e = 0.28;
          float hL = waveHeight(uv - vec2(e, 0.0));
          float hR = waveHeight(uv + vec2(e, 0.0));
          float hD = waveHeight(uv - vec2(0.0, e));
          float hU = waveHeight(uv + vec2(0.0, e));
          vec3 N = normalize(vec3((hL - hR) * 0.36, 1.0, (hD - hU) * 0.36));

          vec3 V = normalize(cameraPosition - vWorldPos);
          vec3 L = normalize(uSunDir);
          vec3 H = normalize(L + V);

          float dist = length(cameraPosition - vWorldPos);
          float fogFactor = smoothstep(uFogNear, uFogFar, dist);

          if (uIsVolcanic > 0.5) {
            float crust = smoothstep(0.42, 0.72, wNoise(uv * 0.28 + vec2(0.0, -uTime * 0.16)));
            vec3 magmaCol = mix(vec3(0.88, 0.28, 0.06), vec3(0.14, 0.11, 0.11), crust);
            magmaCol = mix(magmaCol, uFogColor, fogFactor);
            gl_FragColor = vec4(magmaCol, 1.0);
            return;
          }

          float depthT = clamp(vDepth / 3.1, 0.0, 1.0);
          vec3 waterBody = mix(uShallowColor, uDeepColor, smoothstep(0.0, 1.0, depthT));

          // Soft subdued sky reflection (calibrated Fresnel - zero blinding mirror glare)
          float NdotV = max(dot(N, V), 0.0);
          float fresnel = pow(1.0 - NdotV, 4.4);
          float reflectWeight = clamp(fresnel * 0.32, 0.02, 0.34);
          vec3 skyReflect = mix(uSkyHorizon, uSkyTop, 0.32);
          vec3 col = mix(waterBody, skyReflect, reflectWeight);

          // Restrained crisp solar water glint
          float spec = pow(max(dot(N, H), 0.0), 170.0) * 0.22;
          col += uSunColor * spec;

          // Subtle natural riverbank foam where depth is shallow
          float foamMask = smoothstep(0.55, 0.04, vDepth) * smoothstep(-0.02, 0.12, vDepth);
          float foamTex = smoothstep(0.48, 0.78, wNoise(uv * 1.45 + vec2(uTime * 0.25, -uTime * 0.45)));
          col = mix(col, vec3(0.86, 0.91, 0.93), foamMask * foamTex * 0.35);

          float alpha = smoothstep(-0.04, 0.36, vDepth) * mix(0.58, 0.92, depthT);
          col = mix(col, uFogColor, fogFactor);

          gl_FragColor = vec4(col, alpha);
        }
      `,
    });
  }

  private buildChunkWaterGeometry(data: ChunkData): THREE.BufferGeometry | null {
    const segs = 26;
    const stride = segs + 1;
    const step = CHUNK_SIZE / segs;

    const vertsX: number[] = [];
    const vertsZ: number[] = [];
    const depths: number[] = [];

    let hasAnyWater = false;
    for (let iz = 0; iz <= segs; iz++) {
      const wz = data.worldZ + iz * step;
      for (let ix = 0; ix <= segs; ix++) {
        const wx = data.worldX + ix * step;
        const th = this.worldGen.sampleTerrainHeight(wx, wz);
        const depth = data.waterLevel - th;
        if (depth > -0.6) hasAnyWater = true;
        vertsX.push(wx);
        vertsZ.push(wz);
        depths.push(depth);
      }
    }

    if (!hasAnyWater) return null;

    const indices: number[] = [];
    for (let iz = 0; iz < segs; iz++) {
      for (let ix = 0; ix < segs; ix++) {
        const a = iz * stride + ix;
        const b = a + 1;
        const c = a + stride;
        const d = c + 1;
        if (depths[a] > -0.6 || depths[b] > -0.6 || depths[c] > -0.6 || depths[d] > -0.6) {
          indices.push(a, c, d, a, d, b);
        }
      }
    }

    if (indices.length === 0) return null;

    const vertCount = stride * stride;
    const positions = new Float32Array(vertCount * 3);
    const bedDepthAttr = new Float32Array(vertCount);
    for (let i = 0; i < vertCount; i++) {
      positions[i * 3] = vertsX[i];
      positions[i * 3 + 1] = data.waterLevel;
      positions[i * 3 + 2] = vertsZ[i];
      bedDepthAttr[i] = depths[i];
    }

    const geo = new THREE.BufferGeometry();
    geo.setAttribute('position', new THREE.BufferAttribute(positions, 3));
    geo.setAttribute('aBedDepth', new THREE.BufferAttribute(bedDepthAttr, 1));
    geo.setIndex(indices);
    geo.computeBoundingSphere();
    return geo;
  }

  public onChunkCreate(managed: ManagedChunk): void {
    const { data, lod } = managed;
    if (this.renderedChunks.has(data.key)) return;

    const group = new THREE.Group();
    const terrainGeo = this.buildSmoothTerrainGeometry(data, lod);
    const terrainMesh = new THREE.Mesh(terrainGeo, this.terrainMat);
    terrainMesh.receiveShadow = true;
    group.add(terrainMesh);

    // Custom depth-faded organic river & lagoon surface
    let waterMesh: THREE.Mesh | null = null;
    let waterMat: THREE.ShaderMaterial | null = null;
    if (data.hasRiver) {
      const wGeo = this.buildChunkWaterGeometry(data);
      if (wGeo) {
        waterMat = this.createWaterShaderMaterial(data);
        waterMesh = new THREE.Mesh(wGeo, waterMat);
        waterMesh.renderOrder = 2;
        group.add(waterMesh);
      }
    }

    if (data.vegetation.length > 0 && lod !== 'far') {
      this.addInstancedVegetation(group, data);
    }

    // 1. Natural Hollow Mountain Caves & Gorge Tunnels
    for (const cave of data.caves) {
      const blend = this.biomeManager.sampleBiomeAtXZ(cave.x, cave.z);
      const caveMat = this.rockObstacleMatBase.clone();
      caveMat.color.setHex(blend.rockHex);

      const caveGroup = new THREE.Group();
      caveGroup.position.set(cave.x, cave.y + cave.radius * 0.35, cave.z);
      caveGroup.rotation.y = cave.rotationY;

      const shell = new THREE.Mesh(this.caveTunnelGeo, caveMat);
      shell.scale.set(cave.radius, cave.radius * 0.96, cave.length);
      shell.castShadow = true;
      shell.receiveShadow = true;
      caveGroup.add(shell);

      for (let s = -2; s <= 2; s++) {
        const stal = new THREE.Mesh(this.stalactiteGeo, caveMat);
        stal.position.set(
          (s % 2 === 0 ? 1 : -1) * cave.radius * 0.38,
          cave.radius * 0.95,
          s * (cave.length * 0.18)
        );
        stal.scale.setScalar(0.8 + Math.abs(s) * 0.15);
        caveGroup.add(stal);
      }

      group.add(caveGroup);
    }

    // 2. Grounded Ancient Stone Sanctuary Finish Plateau (Zero floating yellow rings or neon spheres)
    if (data.isFinishChunk) {
      const finishLoc = this.worldGen.getFinishLocation();
      const sanctGroup = new THREE.Group();
      sanctGroup.position.set(finishLoc.x, finishLoc.y, finishLoc.z);

      const pad = new THREE.Mesh(this.sanctuaryPadGeo, this.sanctuaryStoneMat);
      pad.position.set(0, -0.7, 0);
      pad.receiveShadow = true;
      sanctGroup.add(pad);

      const step = new THREE.Mesh(this.sanctuaryStepGeo, this.sanctuaryStoneMat);
      step.position.set(0, 0.55, 0);
      step.receiveShadow = true;
      sanctGroup.add(step);

      for (let i = 0; i < 6; i++) {
        const ang = (i / 6) * Math.PI * 2;
        const px = Math.cos(ang) * 19;
        const pz = Math.sin(ang) * 19;
        const pillar = new THREE.Mesh(this.sanctuaryPillarGeo, this.sanctuaryStoneMat);
        pillar.position.set(px, 0, pz);
        pillar.castShadow = true;
        pillar.receiveShadow = true;
        sanctGroup.add(pillar);

        const brazier = new THREE.Mesh(this.sanctuaryBrazierGeo, this.sanctuaryStoneMat);
        brazier.position.set(px, 11.9, pz);
        sanctGroup.add(brazier);

        const ember = new THREE.Mesh(this.sanctuaryEmberGeo, this.sanctuaryEmberMat);
        ember.position.set(px, 12.4, pz);
        sanctGroup.add(ember);
      }

      group.add(sanctGroup);
    }

    // 3. Cave-only Subtle Natural Relics (Zero floating objects on open flight path!)
    const collectibleMeshes = new Map<string, THREE.Object3D>();
    for (const col of data.collectibles) {
      if (col.collected) continue;
      const mesh =
        col.kind === 'rare_crystal'
          ? new THREE.Mesh(this.shardGeo, this.shardMat)
          : new THREE.Mesh(this.featherGeo, this.featherMat);
      mesh.position.set(col.x, col.y, col.z);
      group.add(mesh);
      collectibleMeshes.set(col.id, mesh);
    }

    this.parentGroup.add(group);
    this.renderedChunks.set(data.key, {
      key: data.key,
      group,
      terrainMesh,
      lod,
      collectibleMeshes,
      waterMesh,
      waterMat,
    });
  }

  public onChunkLodChange(managed: ManagedChunk): void {
    const existing = this.renderedChunks.get(managed.data.key);
    if (!existing || existing.lod === managed.lod) return;

    const newGeo = this.buildSmoothTerrainGeometry(managed.data, managed.lod);
    existing.terrainMesh.geometry.dispose();
    existing.terrainMesh.geometry = newGeo;
    existing.lod = managed.lod;
  }

  public onChunkUnload(key: string): void {
    const existing = this.renderedChunks.get(key);
    if (!existing) return;

    existing.terrainMesh.geometry.dispose();
    if (existing.waterMesh) {
      existing.waterMesh.geometry.dispose();
    }
    if (existing.waterMat) {
      existing.waterMat.dispose();
    }
    const geoSet = new Set(this.sharedGeos);
    const matSet = new Set(this.sharedMats);

    existing.group.traverse((obj) => {
      if (obj instanceof THREE.Mesh && obj !== existing.terrainMesh && obj !== existing.waterMesh) {
        if (!geoSet.has(obj.geometry)) {
          obj.geometry.dispose();
        }
        if (Array.isArray(obj.material)) {
          obj.material.forEach((m) => {
            if (!matSet.has(m)) m.dispose();
          });
        } else if (!matSet.has(obj.material)) {
          obj.material.dispose();
        }
      }
    });

    this.parentGroup.remove(existing.group);
    this.renderedChunks.delete(key);
  }

  public hideCollectible(chunkKey: string, collectibleId: string): void {
    const chunk = this.renderedChunks.get(chunkKey);
    const mesh = chunk?.collectibleMeshes.get(collectibleId);
    if (mesh) {
      mesh.visible = false;
    }
  }

  public syncEnvironmentColors(
    sunDir: THREE.Vector3,
    sunColor: THREE.Color,
    skyTop: THREE.Color,
    skyHorizon: THREE.Color,
    fogColor: THREE.Color
  ): void {
    this.sunDirRef.copy(sunDir);
    this.sunColorRef.copy(sunColor);
    this.skyTopRef.copy(skyTop);
    this.skyHorizonRef.copy(skyHorizon);
    this.fogColorRef.copy(fogColor);
  }

  public animateDynamicProps(elapsed: number): void {
    for (const chunk of this.renderedChunks.values()) {
      if (chunk.waterMat) {
        chunk.waterMat.uniforms.uTime.value = elapsed;
        chunk.waterMat.uniforms.uSunDir.value.copy(this.sunDirRef);
        chunk.waterMat.uniforms.uSunColor.value.copy(this.sunColorRef);
        chunk.waterMat.uniforms.uSkyTop.value.copy(this.skyTopRef);
        chunk.waterMat.uniforms.uSkyHorizon.value.copy(this.skyHorizonRef);
        chunk.waterMat.uniforms.uFogColor.value.copy(this.fogColorRef);
      }

      for (const mesh of chunk.collectibleMeshes.values()) {
        if (!mesh.visible) continue;
        mesh.rotation.y = elapsed * 1.4;
      }
    }
  }

  private buildSmoothTerrainGeometry(data: ChunkData, lod: ChunkLOD): THREE.BufferGeometry {
    const segs = lod === 'near' ? 64 : lod === 'mid' ? 28 : 12;
    const stride = segs + 1;
    const vertCount = stride * stride;

    const positions = new Float32Array(vertCount * 3);
    const normals = new Float32Array(vertCount * 3);
    const uvs = new Float32Array(vertCount * 2);
    const colors = new Float32Array(vertCount * 3);
    const indices: number[] = [];

    const step = CHUNK_SIZE / segs;
    const eps = 1.4;

    for (let iz = 0; iz <= segs; iz++) {
      const wz = data.worldZ + iz * step;
      const vCoord = iz / segs;
      for (let ix = 0; ix <= segs; ix++) {
        const wx = data.worldX + ix * step;
        const uCoord = ix / segs;
        const idx = iz * stride + ix;

        const h = this.worldGen.sampleTerrainHeight(wx, wz);
        const hl = this.worldGen.sampleTerrainHeight(wx - eps, wz);
        const hr = this.worldGen.sampleTerrainHeight(wx + eps, wz);
        const hd = this.worldGen.sampleTerrainHeight(wx, wz - eps);
        const hu = this.worldGen.sampleTerrainHeight(wx, wz + eps);

        positions[idx * 3] = wx;
        positions[idx * 3 + 1] = h;
        positions[idx * 3 + 2] = wz;

        uvs[idx * 2] = uCoord;
        uvs[idx * 2 + 1] = vCoord;

        const nx = hl - hr;
        const ny = 2 * eps;
        const nz = hd - hu;
        const invLen = 1 / Math.hypot(nx, ny, nz);
        normals[idx * 3] = nx * invLen;
        normals[idx * 3 + 1] = ny * invLen;
        normals[idx * 3 + 2] = nz * invLen;

        const slope = Math.hypot(hr - hl, hu - hd) / (2 * eps);
        const avgNeighbor = (hl + hr + hd + hu) * 0.25;
        const concavity = Math.max(0, avgNeighbor - h);
        const ao = Math.max(0.56, Math.min(1.0, 1.0 - concavity * 0.22));

        const blend = this.biomeManager.sampleBiomeAtXZ(wx, wz);
        _colorA.setHex(blend.groundPrimaryHex);
        _colorB.setHex(blend.groundSecondaryHex);
        _colorRock.setHex(blend.rockHex);
        _colorShore.setHex(blend.primary.id === 'volcanic_lands' ? 0x1e1819 : 0xbaa57d);
        _colorPeak.setHex(
          blend.primary.id === 'frozen_highlands' || blend.primary.id === 'emerald_forest'
            ? 0xe6eef6
            : blend.rockHex
        );

        const elevT = Math.min(1, Math.max(0, (h + 4) / 24));
        const mottle = (Math.sin(wx * 0.085) * Math.cos(wz * 0.085) + 1) * 0.5;
        _colorOut.copy(_colorA).lerp(_colorB, Math.min(1, elevT * 0.7 + mottle * 0.3));

        if (blend.hasWater && h < blend.waterLevel + 1.8) {
          const shoreMix = Math.min(1, Math.max(0, (blend.waterLevel + 1.8 - h) / 2.6));
          _colorOut.lerp(_colorShore, shoreMix * 0.85);
          // Wet bank darkening right near/below waterline
          if (h < blend.waterLevel + 0.45) {
            const wet = Math.min(1, (blend.waterLevel + 0.45 - h) / 1.4);
            _colorOut.multiplyScalar(1 - wet * 0.28);
          }
        }

        const slopeRock = Math.min(1, Math.max(0, (slope - 0.34) * 1.48));
        const heightRock = h > 16 ? Math.min(1, (h - 16) / 20) : 0;
        const rockMix = Math.max(slopeRock * 0.95, heightRock * 0.8);
        if (rockMix > 0.02) {
          _colorOut.lerp(_colorRock, rockMix);
        }

        if (h > 29) {
          const peakMix = Math.min(1, (h - 29) / 16) * Math.max(0.25, 1 - slope * 0.62);
          _colorOut.lerp(_colorPeak, peakMix * 0.82);
        }

        _colorOut.multiplyScalar(ao);

        colors[idx * 3] = _colorOut.r;
        colors[idx * 3 + 1] = _colorOut.g;
        colors[idx * 3 + 2] = _colorOut.b;
      }
    }

    for (let iz = 0; iz < segs; iz++) {
      for (let ix = 0; ix < segs; ix++) {
        const a = iz * stride + ix;
        const b = a + 1;
        const c = a + stride;
        const d = c + 1;
        if ((ix + iz) % 2 === 0) {
          indices.push(a, c, d, a, d, b);
        } else {
          indices.push(a, c, b, b, c, d);
        }
      }
    }

    const geo = new THREE.BufferGeometry();
    geo.setAttribute('position', new THREE.BufferAttribute(positions, 3));
    geo.setAttribute('normal', new THREE.BufferAttribute(normals, 3));
    geo.setAttribute('uv', new THREE.BufferAttribute(uvs, 2));
    geo.setAttribute('color', new THREE.BufferAttribute(colors, 3));
    geo.setIndex(indices);
    geo.computeBoundingSphere();
    return geo;
  }

  private addInstancedVegetation(group: THREE.Group, data: ChunkData): void {
    const pines = data.vegetation.filter((v) => v.variant === 'pine');
    const broadleafs = data.vegetation.filter(
      (v) => v.variant === 'broadleaf' || v.variant === 'autumn_tree'
    );
    const palms = data.vegetation.filter((v) => v.variant === 'palm');
    const boulders = data.vegetation.filter((v) => v.variant === 'boulder');
    const spires = data.vegetation.filter((v) => v.variant === 'rock_spire');
    const quartz = data.vegetation.filter((v) => v.variant === 'crystal');

    const blend = this.biomeManager.sampleBiomeAtXZ(
      data.worldX + CHUNK_SIZE * 0.5,
      data.worldZ + CHUNK_SIZE * 0.5
    );

    if (pines.length > 0) {
      this.spawnInstancedPairs(
        group,
        pines,
        this.pineTrunkGeo,
        this.trunkMat,
        this.pineCrownGeo,
        this.pineMat,
        blend.foliageHex
      );
    }
    if (broadleafs.length > 0) {
      this.spawnInstancedPairs(
        group,
        broadleafs,
        this.broadleafTrunkGeo,
        this.trunkMat,
        this.broadleafCrownGeo,
        this.broadleafMat,
        blend.foliageHex
      );
    }
    if (palms.length > 0) {
      this.spawnInstancedPairs(
        group,
        palms,
        this.palmTrunkGeo,
        this.trunkMat,
        this.palmCrownGeo,
        this.palmMat,
        blend.foliageHex
      );
    }
    if (boulders.length > 0) {
      this.spawnSingleInstanced(group, boulders, this.boulderGeo, this.boulderMat, blend.rockHex);
    }
    if (spires.length > 0) {
      this.spawnSingleInstanced(group, spires, this.spireGeo, this.rockMat, blend.rockHex);
    }
    if (quartz.length > 0) {
      this.spawnSingleInstanced(group, quartz, this.quartzGeo, this.quartzMat, 0xcad6e0);
    }
  }

  private spawnInstancedPairs(
    group: THREE.Group,
    items: ChunkData['vegetation'],
    trunkGeo: THREE.BufferGeometry,
    trunkMat: THREE.Material,
    crownGeo: THREE.BufferGeometry,
    crownMat: THREE.Material,
    baseHex: number
  ): void {
    const trunks = new THREE.InstancedMesh(trunkGeo, trunkMat, items.length);
    const crowns = new THREE.InstancedMesh(crownGeo, crownMat, items.length);
    trunks.castShadow = true;
    crowns.castShadow = true;
    crowns.receiveShadow = true;

    for (let i = 0; i < items.length; i++) {
      const v = items[i];
      _dummy.position.set(v.x, v.y, v.z);
      _dummy.rotation.set(0, v.rotationY, 0);
      _dummy.scale.setScalar(v.scale);
      _dummy.updateMatrix();
      trunks.setMatrixAt(i, _dummy.matrix);
      crowns.setMatrixAt(i, _dummy.matrix);

      _instColor
        .setHex(baseHex)
        .offsetHSL((v.tintFactor - 0.5) * 0.05, 0.02, (v.tintFactor - 0.5) * 0.12);
      crowns.setColorAt(i, _instColor);
    }

    trunks.instanceMatrix.needsUpdate = true;
    crowns.instanceMatrix.needsUpdate = true;
    if (crowns.instanceColor) crowns.instanceColor.needsUpdate = true;
    trunks.computeBoundingSphere();
    crowns.computeBoundingSphere();

    group.add(trunks, crowns);
  }

  private spawnSingleInstanced(
    group: THREE.Group,
    items: ChunkData['vegetation'],
    geo: THREE.BufferGeometry,
    mat: THREE.Material,
    baseHex: number
  ): void {
    const inst = new THREE.InstancedMesh(geo, mat, items.length);
    inst.castShadow = true;
    inst.receiveShadow = true;

    for (let i = 0; i < items.length; i++) {
      const v = items[i];
      _dummy.position.set(v.x, v.y, v.z);
      _dummy.rotation.set(0, v.rotationY, 0);
      _dummy.scale.set(v.scale, v.scale * (0.85 + v.tintFactor * 0.45), v.scale);
      _dummy.updateMatrix();
      inst.setMatrixAt(i, _dummy.matrix);
      _instColor.setHex(baseHex).offsetHSL(0, 0, (v.tintFactor - 0.5) * 0.12);
      inst.setColorAt(i, _instColor);
    }

    inst.instanceMatrix.needsUpdate = true;
    if (inst.instanceColor) inst.instanceColor.needsUpdate = true;
    inst.computeBoundingSphere();
    group.add(inst);
  }

  public dispose(): void {
    for (const key of Array.from(this.renderedChunks.keys())) {
      this.onChunkUnload(key);
    }
    this.sharedGeos.forEach((g) => g.dispose());
    this.sharedMats.forEach((m) => m.dispose());
  }
}

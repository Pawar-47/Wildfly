import * as THREE from 'three';
import { EffectComposer } from 'three/examples/jsm/postprocessing/EffectComposer.js';
import { RenderPass } from 'three/examples/jsm/postprocessing/RenderPass.js';
import { UnrealBloomPass } from 'three/examples/jsm/postprocessing/UnrealBloomPass.js';
import { ShaderPass } from 'three/examples/jsm/postprocessing/ShaderPass.js';
import { OutputPass } from 'three/examples/jsm/postprocessing/OutputPass.js';
import {
  BIRD_SPECIES,
  BiomeId,
  CHALLENGE_COURSES,
  ChallengeCourse,
  GameModeId,
  GameSettings,
  HUDTelemetry,
  MODE_FINISH_METERS,
  RunSummary,
  SaveData,
  TRAILS_CATALOG,
} from '../core/types';
import { BiomeManager } from '../core/BiomeManager';
import { CHUNK_SIZE, WorldGenerator } from '../core/WorldGenerator';
import { ChunkManager } from '../core/ChunkManager';
import { FlightController, FlightInputState } from '../core/FlightController';
import { HealthAndStaminaSystem } from '../core/HealthAndStaminaSystem';
import { EvasionController } from '../core/EvasionController';
import { PredatorAIManager } from '../core/PredatorAIManager';
import { CombatManager } from '../core/CombatManager';
import { EncounterDirector } from '../core/EncounterDirector';
import { CollisionSystem } from '../core/CollisionSystem';
import { createProceduralTextureSet, ProceduralTextureSet } from './TextureAtlas';
import { animateBirdRig, ArticulatedBirdRig, buildArticulatedBird } from './BirdMeshBuilder';
import { animatePredatorRig, buildPredatorRig, PredatorRig } from './PredatorMeshBuilder';
import { TerrainRenderer } from './TerrainRenderer';
import { SkyAndWeatherRenderer } from './SkyAndWeatherRenderer';
import { VFXPool } from './VFXPool';
import { AudioManager } from '../audio/AudioManager';
import { AndroidBridge } from '../platform/AndroidBridge';

export type EngineRunStatus = 'menu' | 'playing' | 'paused' | 'gameover';

export interface EngineCallbacks {
  onHudUpdate: (hud: HUDTelemetry) => void;
  onRunEnded: (
    summary: RunSummary,
    predatorStatsDelta: Record<string, { seen: number; defeated: number; dodged: number }>,
    eggsEarned: number
  ) => void;
  onContextLost: (lost: boolean) => void;
}

const _camTargetPos = new THREE.Vector3();
const _camLookAt = new THREE.Vector3();
const _tipL = new THREE.Vector3();
const _tipR = new THREE.Vector3();

const SpeedVignetteShader = {
  uniforms: {
    tDiffuse: { value: null },
    uMach: { value: 0 },
    uDamage: { value: 0 },
    uSkim: { value: 0 },
  },
  vertexShader: /* glsl */ `
    varying vec2 vUv;
    void main() {
      vUv = uv;
      gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
    }
  `,
  fragmentShader: /* glsl */ `
    uniform sampler2D tDiffuse;
    uniform float uMach;
    uniform float uDamage;
    uniform float uSkim;
    varying vec2 vUv;

    void main() {
      vec2 centered = vUv - 0.5;
      float dist = length(centered);

      float shift = (uMach * 0.0042 + uSkim * 0.0018) * smoothstep(0.24, 0.72, dist);
      vec2 dir = dist > 0.0001 ? centered / dist : vec2(0.0);
      float r = texture2D(tDiffuse, vUv + dir * shift).r;
      float g = texture2D(tDiffuse, vUv).g;
      float b = texture2D(tDiffuse, vUv - dir * shift).b;
      vec3 col = vec3(r, g, b);

      float vig = smoothstep(0.95, 0.34, dist);
      col *= mix(0.84, 1.0, vig);

      float edgeMask = smoothstep(0.32, 0.78, dist);
      col = mix(col, vec3(0.98, 0.76, 0.25), uMach * 0.14 * edgeMask);
      col = mix(col, vec3(0.92, 0.18, 0.22), uDamage * 0.42 * edgeMask);

      gl_FragColor = vec4(col, 1.0);
    }
  `,
};

export class SkyboundEngine {
  private container: HTMLElement;
  private renderer: THREE.WebGLRenderer;
  private composer: EffectComposer | null = null;
  private bloomPass: UnrealBloomPass | null = null;
  private vignettePass: ShaderPass | null = null;
  private scene: THREE.Scene;
  private camera: THREE.PerspectiveCamera;
  private isSoftwareGl: boolean;
  private textures: ProceduralTextureSet;

  // Core pure-TS simulation modules
  private biomeManager = new BiomeManager();
  private worldGen: WorldGenerator;
  private chunkManager: ChunkManager;
  private flightController: FlightController;
  private healthSys: HealthAndStaminaSystem;
  private evasionCtrl = new EvasionController();
  private predatorAI = new PredatorAIManager();
  private combatMgr = new CombatManager();
  private encounterDir = new EncounterDirector();
  private collisionSystem = new CollisionSystem();

  // 3D Renderers
  private terrainRenderer: TerrainRenderer;
  private skyRenderer: SkyAndWeatherRenderer;
  private vfxPool: VFXPool;
  private birdRig: ArticulatedBirdRig;
  private predatorRigs = new Map<string, PredatorRig>();
  private decoyMesh: THREE.Mesh;
  public audio: AudioManager;

  // Loop & State
  private status: EngineRunStatus = 'menu';
  private mode: GameModeId = 'endless';
  private cameraViewMode: 'chase' | 'side' = 'chase';
  private activeChallenge: ChallengeCourse | null = null;
  private finishDistanceMeters = 5000;
  private settings: GameSettings;
  private saveData: SaveData;
  private callbacks: EngineCallbacks;

  private clock = new THREE.Clock();
  private frameId = 0;
  private disposed = false;
  private elapsed = 0;
  private runDuration = 0;
  private hudEmitTimer = 0;
  private hitstopTimer = 0;
  private focusSlowMoTimer = 0;
  private damageFlash = 0;
  private shakeIntensity = 0;
  private skimFxTimer = 0;
  private skimFeatherAcc = 0;

  // Run telemetry counters
  private score = 0;
  private feathersCollected = 0;
  private crystalsCollected = 0;
  private artifactsCollected = 0;
  private eggsCollected = 0;
  private gauntletTimeRemaining: number | null = null;
  private gauntletCheckpoints = 0;
  private predatorsCleared = 0;
  private biomesVisited = new Set<BiomeId>(['emerald_forest']);
  private predatorStatsDelta: Record<string, { seen: number; defeated: number; dodged: number }> = {};
  private lastBanner: HUDTelemetry['statusBanner'] = null;
  private lastEvasionBanner: HUDTelemetry['evasionBanner'] = null;
  private challengeTimer = 0;
  private challengeProgress = 0;

  // Input State (separated held vs edge-triggered)
  private keys = new Set<string>();
  private lastKeyTapTimes = new Map<string, number>();
  private touchSteerX = 0;
  private touchPitch = 0;
  private touchHolding = false;
  private airbrakeTouchHeld = false;
  private edgeInput = {
    flap: false,
    dodgeLeft: false,
    dodgeRight: false,
    diveBurst: false,
    climbBurst: false,
    barrelRoll: false,
  };
  private activePointerId: number | null = null;
  private pointerAnchorX = 0;
  private pointerAnchorY = 0;
  private pointerPrevX = 0;
  private pointerPrevY = 0;
  private pointerPrevTime = 0;
  private pointerDownTime = 0;
  private pointerPeakDist = 0;
  private pointerSwipeTriggered = false;
  private lastTapTime = 0;

  constructor(
    container: HTMLElement,
    saveData: SaveData,
    audio: AudioManager,
    callbacks: EngineCallbacks
  ) {
    this.container = container;
    this.saveData = saveData;
    this.settings = saveData.settings;
    this.audio = audio;
    this.callbacks = callbacks;

    this.isSoftwareGl = SkyboundEngine.detectSoftwareWebGL();
    this.renderer = new THREE.WebGLRenderer({
      antialias: !this.isSoftwareGl && this.settings.graphics.antiAliasing,
      powerPreference: 'high-performance',
    });
    this.renderer.outputColorSpace = THREE.SRGBColorSpace;
    this.renderer.toneMapping = THREE.ACESFilmicToneMapping;
    this.renderer.toneMappingExposure = 0.94;
    this.renderer.shadowMap.enabled =
      !this.isSoftwareGl && this.settings.graphics.shadowQuality !== 'off';
    this.renderer.shadowMap.type = THREE.PCFSoftShadowMap;
    this.renderer.domElement.style.width = '100%';
    this.renderer.domElement.style.height = '100%';
    this.renderer.domElement.style.display = 'block';
    this.container.appendChild(this.renderer.domElement);

    this.scene = new THREE.Scene();
    this.scene.fog = new THREE.Fog(0x99daf5, 175, 460);

    const aspect = Math.max(1, this.container.clientWidth) / Math.max(1, this.container.clientHeight);
    this.camera = new THREE.PerspectiveCamera(68, aspect, 0.12, 650);

    this.buildSkyEnvironmentIBL();
    this.initPostProcessing();
    this.updateRendererSize();

    const maxAniso = this.renderer.capabilities.getMaxAnisotropy();
    this.textures = createProceduralTextureSet(maxAniso);

    this.worldGen = new WorldGenerator(20261211, this.biomeManager);
    this.chunkManager = new ChunkManager(this.worldGen);
    const startSpecies = this.getSelectedSpecies();
    this.flightController = new FlightController(startSpecies);
    this.healthSys = new HealthAndStaminaSystem(startSpecies);

    this.terrainRenderer = new TerrainRenderer(
      this.scene,
      this.worldGen,
      this.biomeManager,
      this.textures
    );
    this.skyRenderer = new SkyAndWeatherRenderer(this.scene, this.textures, this.isSoftwareGl);
    this.vfxPool = new VFXPool(this.scene, this.textures.radialParticleMap);

    this.birdRig = this.createBirdFromSave(saveData);
    this.scene.add(this.birdRig.root);

    const decoyGeo = new THREE.SphereGeometry(0.72, 14, 10);
    decoyGeo.scale(1.2, 0.45, 1.4);
    this.decoyMesh = new THREE.Mesh(
      decoyGeo,
      new THREE.MeshStandardMaterial({
        color: 0x94a3b8,
        roughness: 0.78,
        transparent: true,
        opacity: 0.44,
      })
    );
    this.decoyMesh.visible = false;
    this.scene.add(this.decoyMesh);

    this.applySettings(this.settings);
    this.primeInitialChunks();

    if (!this.isSoftwareGl) {
      this.renderer.compile(this.scene, this.camera);
    }

    this.bindEvents();
    this.startLoop();
  }

  private buildSkyEnvironmentIBL(): void {
    const pmrem = new THREE.PMREMGenerator(this.renderer);
    const envScene = new THREE.Scene();

    const envMat = new THREE.ShaderMaterial({
      side: THREE.BackSide,
      vertexShader: /* glsl */ `
        varying vec3 vDir;
        void main() {
          vDir = normalize(position);
          gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
        }
      `,
      fragmentShader: /* glsl */ `
        varying vec3 vDir;
        void main() {
          float h = vDir.y;
          vec3 zenith = vec3(0.14, 0.44, 0.86);
          vec3 horizon = vec3(0.86, 0.91, 0.96);
          vec3 ground = vec3(0.18, 0.28, 0.22);
          vec3 col = h >= 0.0
            ? mix(horizon, zenith, pow(clamp(h, 0.0, 1.0), 0.55))
            : mix(horizon * 0.72, ground, pow(clamp(-h, 0.0, 1.0), 0.6));
          vec3 sunDir = normalize(vec3(0.55, 0.55, -0.62));
          float sunDot = max(dot(vDir, sunDir), 0.0);
          col += vec3(1.0, 0.92, 0.72) * pow(sunDot, 22.0) * 1.4;
          gl_FragColor = vec4(col, 1.0);
        }
      `,
    });
    const envGeo = new THREE.SphereGeometry(20, 24, 16);
    const envDome = new THREE.Mesh(envGeo, envMat);
    envScene.add(envDome);

    this.scene.environment = pmrem.fromScene(envScene, 0.03).texture;
    this.scene.environmentIntensity = 0.24;

    envGeo.dispose();
    envMat.dispose();
    pmrem.dispose();
  }

  private initPostProcessing(): void {
    if (this.isSoftwareGl) return;
    const w = Math.max(1, this.container.clientWidth);
    const h = Math.max(1, this.container.clientHeight);
    this.composer = new EffectComposer(this.renderer);
    this.composer.addPass(new RenderPass(this.scene, this.camera));

    this.bloomPass = new UnrealBloomPass(new THREE.Vector2(w, h), 0.1, 0.4, 0.95);
    this.composer.addPass(this.bloomPass);

    this.vignettePass = new ShaderPass(SpeedVignetteShader);
    this.composer.addPass(this.vignettePass);

    this.composer.addPass(new OutputPass());
  }

  private static detectSoftwareWebGL(): boolean {
    try {
      const gl = document.createElement('canvas').getContext('webgl2');
      if (!gl) return true;
      const ext = gl.getExtension('WEBGL_debug_renderer_info');
      const param = ext ? ext.UNMASKED_RENDERER_WEBGL : gl.RENDERER;
      const gpu = String(gl.getParameter(param));
      gl.getExtension('WEBGL_lose_context')?.loseContext();
      return /SwiftShader|llvmpipe|softpipe|Software|Basic Render/i.test(gpu);
    } catch {
      return true;
    }
  }

  private getSelectedSpecies() {
    return BIRD_SPECIES.find((b) => b.id === this.saveData.selectedBird) ?? BIRD_SPECIES[0];
  }

  private createBirdFromSave(save: SaveData): ArticulatedBirdRig {
    const cust = save.birdCustomization[save.selectedBird];
    const trail = TRAILS_CATALOG.find((t) => t.id === cust.trailId);
    if (trail) {
      this.vfxPool?.setTrailColor(trail.colorHex);
    }
    return buildArticulatedBird(
      {
        speciesId: save.selectedBird,
        primaryColor: cust.primaryColor,
        secondaryColor: cust.secondaryColor,
        accentColor: cust.accentColor,
        accessoryId: cust.accessoryId,
      },
      this.textures
    );
  }

  public syncSaveData(save: SaveData): void {
    const birdChanged =
      save.selectedBird !== this.saveData.selectedBird ||
      JSON.stringify(save.birdCustomization[save.selectedBird]) !==
        JSON.stringify(this.saveData.birdCustomization[this.saveData.selectedBird]);

    this.saveData = save;
    this.applySettings(save.settings);

    this.combatMgr.configure(
      save.equippedDefensive,
      save.equippedOffensive,
      save.abilityLevels
    );

    if (birdChanged) {
      this.scene.remove(this.birdRig.root);
      this.birdRig.dispose();
      this.birdRig = this.createBirdFromSave(save);
      this.scene.add(this.birdRig.root);
    }
  }

  public applySettings(settings: GameSettings): void {
    this.settings = settings;
    this.audio.applySettings(settings.audio);
    this.chunkManager.configure(settings.graphics.viewDistance, settings.graphics.vegetationDensity);
    this.skyRenderer.setShadowConfig(settings.graphics.shadowQuality, this.isSoftwareGl);
    this.flightController.configure(
      this.getSelectedSpecies(),
      settings.gameplay.flightSensitivity,
      settings.gameplay.autoLevelAssist
    );
    if (this.bloomPass) {
      this.bloomPass.enabled = settings.graphics.effectsQuality !== 'low';
      this.bloomPass.strength = settings.graphics.effectsQuality === 'high' ? 0.12 : 0.08;
    }
    this.updateRendererSize();
  }

  private updateRendererSize(): void {
    const w = Math.max(1, this.container.clientWidth);
    const h = Math.max(1, this.container.clientHeight);
    const dpr = this.isSoftwareGl
      ? 1
      : Math.min(window.devicePixelRatio, 2) * this.settings.graphics.resolutionScale;
    const clampedDpr = Math.max(0.65, dpr);
    this.renderer.setPixelRatio(clampedDpr);
    this.renderer.setSize(w, h, false);
    if (this.composer) {
      this.composer.setPixelRatio(clampedDpr);
      this.composer.setSize(w, h);
      this.bloomPass?.setSize(w, h);
    }
    if (this.camera) {
      this.camera.aspect = w / h;
      this.camera.updateProjectionMatrix();
    }
  }

  private primeInitialChunks(): void {
    for (let i = 0; i < 16; i++) {
      this.chunkManager.update(
        this.flightController.state.x,
        this.flightController.state.z,
        {
          onChunkCreate: (c) => this.terrainRenderer.onChunkCreate(c),
          onChunkLodChange: (c) => this.terrainRenderer.onChunkLodChange(c),
          onChunkUnload: (k) => this.terrainRenderer.onChunkUnload(k),
        },
        4
      );
    }
  }

  public startRun(mode: GameModeId, challengeId?: string, startBiome?: BiomeId): void {
    this.audio.unlock();
    this.mode = mode;
    this.activeChallenge =
      mode === 'challenge'
        ? CHALLENGE_COURSES.find((c) => c.id === challengeId) ?? CHALLENGE_COURSES[0]
        : null;

    this.finishDistanceMeters = this.activeChallenge
      ? this.activeChallenge.target
      : MODE_FINISH_METERS[mode];

    const pinnedBiome =
      this.activeChallenge?.biomeId ?? (mode === 'adventure' ? startBiome ?? null : null);

    this.biomeManager.reset(pinnedBiome);
    this.worldGen.setSeed(mode === 'challenge' ? 77421 : Math.floor(Date.now() % 1000000));
    this.worldGen.setFinishLocation(0, -this.finishDistanceMeters);

    this.chunkManager.reset({
      onChunkCreate: (c) => this.terrainRenderer.onChunkCreate(c),
      onChunkLodChange: (c) => this.terrainRenderer.onChunkLodChange(c),
      onChunkUnload: (k) => this.terrainRenderer.onChunkUnload(k),
    });

    const species = this.getSelectedSpecies();
    const startX = 0;
    const startZ = 0;
    const startY = this.worldGen.sampleTerrainHeight(startX, startZ) + 12.5;
    this.flightController.reset(startX, startY, startZ, 0);
    this.flightController.configure(
      species,
      this.settings.gameplay.flightSensitivity,
      this.settings.gameplay.autoLevelAssist
    );

    this.healthSys.reset(species, this.settings.gameplay.difficulty);
    this.evasionCtrl.reset();
    this.predatorAI.reset(this.settings.gameplay.difficulty);
    this.combatMgr.reset();
    this.combatMgr.configure(
      this.saveData.equippedDefensive,
      this.saveData.equippedOffensive,
      this.saveData.abilityLevels
    );
    this.encounterDir.reset();
    this.collisionSystem.reset();

    for (const rig of this.predatorRigs.values()) {
      this.scene.remove(rig.root);
      rig.dispose();
    }
    this.predatorRigs.clear();

    this.score = 0;
    this.feathersCollected = 0;
    this.crystalsCollected = 0;
    this.artifactsCollected = 0;
    this.eggsCollected = 0;
    this.gauntletTimeRemaining = mode === 'gauntlet' ? 42 : null;
    this.gauntletCheckpoints = 0;
    this.predatorsCleared = 0;
    this.runDuration = 0;
    this.focusSlowMoTimer = 0;
    this.damageFlash = 0;
    this.skimFeatherAcc = 0;
    this.airbrakeTouchHeld = false;
    this.predatorStatsDelta = {};
    this.biomesVisited = new Set([pinnedBiome ?? 'emerald_forest']);
    this.challengeTimer = this.activeChallenge?.timeLimitSec ?? 0;
    this.challengeProgress = 0;

    const finishKm = (this.finishDistanceMeters / 1000).toFixed(1);
    let bannerText = `Free 360° Flight — Follow the Horizon Sanctuary beacon (${finishKm} km North)`;
    if (mode === 'zen') bannerText = `Zen Soar — Open wild exploration (${finishKm} km Sanctuary)`;
    else if (mode === 'gauntlet') bannerText = 'Sky Gauntlet — Thread caves & dodge hunters before the clock expires!';
    else if (mode === 'hunt') bannerText = 'Apex Hunt — Track & repel predators across the wild frontier!';
    else if (this.activeChallenge) bannerText = `${this.activeChallenge.title} — ${this.activeChallenge.objectiveLabel}`;

    this.lastBanner = {
      text: bannerText,
      tone: 'info',
      timestamp: Date.now(),
    };
    this.lastEvasionBanner = null;

    this.primeInitialChunks();
    this.birdRig.root.position.set(startX, startY, startZ);
    this.birdRig.root.rotation.set(0, 0, 0);
    this.vfxPool.resetTrails(startX, startY, startZ);

    if (mode === 'hunt') {
      this.predatorAI.spawnPredator('hawk', startX, startY, startZ, 0, -14);
    }

    const narrowPad = this.camera.aspect < 1.25 ? (1.25 - this.camera.aspect) * 1.4 : 0;
    this.camera.position.set(startX, startY + 0.44, startZ + 2.8 + narrowPad);
    this.camera.lookAt(startX, startY + 0.24, startZ - 42.0);
    this.status = 'playing';
    AndroidBridge.setKeepScreenOn(true);
    this.emitHud();
  }

  public setPaused(paused: boolean): void {
    if (this.status === 'playing' && paused) {
      this.status = 'paused';
      AndroidBridge.setKeepScreenOn(false);
    } else if (this.status === 'paused' && !paused) {
      this.status = 'playing';
      this.clock.getDelta();
      AndroidBridge.setKeepScreenOn(true);
    }
  }

  public returnToMenu(): void {
    this.status = 'menu';
    this.biomeManager.reset(null);
    AndroidBridge.setKeepScreenOn(false);
    for (const rig of this.predatorRigs.values()) {
      this.scene.remove(rig.root);
      rig.dispose();
    }
    this.predatorRigs.clear();
    this.predatorAI.reset(this.settings.gameplay.difficulty);

    const mz = -this.elapsed * 16;
    const mx = Math.sin(this.elapsed * 0.08) * 32;
    const my = this.worldGen.sampleTerrainHeight(mx, mz) + 12.5 + Math.sin(this.elapsed * 0.8) * 1.5;
    this.vfxPool.resetTrails(mx, my, mz);
    const narrowPad = this.camera.aspect < 1.25 ? (1.25 - this.camera.aspect) * 1.4 : 0;
    this.camera.position.set(mx, my + 0.44, mz + 2.8 + narrowPad);
    this.camera.lookAt(mx, my + 0.24, mz - 42.0);
  }

  public triggerDefensive(): void {
    if (this.status !== 'playing' || this.mode === 'zen') return;
    this.audio.unlock();
    const s = this.flightController.state;
    const evt = this.combatMgr.activateDefensive(s.x, s.y, s.z, this.healthSys, this.predatorAI);
    if (evt) {
      this.audio.playAbility(false);
      this.vfxPool.spawnShockwave(s.x, s.y, s.z, evt.colorHex, 16);
      this.vfxPool.spawnBurst(s.x, s.y, s.z, evt.colorHex, 14, 16);
      AndroidBridge.haptic(28, this.settings.controls.hapticIntensity);
    }
  }

  public triggerOffensive(): void {
    if (this.status !== 'playing' || this.mode === 'zen') return;
    this.audio.unlock();
    const s = this.flightController.state;
    const events = this.combatMgr.activateOffensive(
      s.x,
      s.y,
      s.z,
      s.heading,
      this.saveData.selectedBird,
      this.healthSys,
      this.predatorAI
    );
    if (events.length > 0) {
      this.audio.playAbility(true);
      this.vfxPool.spawnShockwave(s.x, s.y, s.z, events[0].colorHex, 24);
      this.handleCombatEvents(events);
      AndroidBridge.haptic(36, this.settings.controls.hapticIntensity);
    }
  }

  public triggerApexSurge(): void {
    if (this.status !== 'playing' || this.mode === 'zen') return;
    this.audio.unlock();
    if (!this.evasionCtrl.consumeApexSurge()) return;

    const s = this.flightController.state;
    this.audio.playApexSurge();
    this.healthSys.heal(20);
    this.healthSys.addStamina(45);
    this.flightController.applyWindRingBoost();
    this.flightController.state.machBoostTimer = Math.max(this.flightController.state.machBoostTimer, 3.2);
    this.vfxPool.spawnShockwave(s.x, s.y, s.z, 0xfbbf24, 38);
    this.vfxPool.spawnBurst(s.x, s.y, s.z, 0xfbbf24, 24, 22);
    this.hitstopTimer = this.settings.accessibility.reducedMotion ? 0 : 0.04;
    this.shakeIntensity = this.settings.accessibility.cameraShake ? 0.75 : 0;

    let hitCount = 0;
    for (const p of this.predatorAI.predators) {
      if (p.state === 'retreat') continue;
      const dist = Math.hypot(p.x - s.x, p.y - s.y, p.z - s.z);
      if (dist <= 90) {
        hitCount++;
        const defeated = this.predatorAI.damagePredator(p, 90, 3.0, (p.x >= s.x ? 1 : -1) * 16, 10);
        this.vfxPool.spawnBurst(p.x, p.y, p.z, 0xfbbf24, 16, 20);
        if (defeated) {
          this.combatMgr.repelledCount++;
          this.predatorsCleared++;
          this.score += Math.round(p.spec.scoreReward * this.evasionCtrl.comboMultiplier);
          this.recordPredatorStat(p.spec.id, 'defeated');
          this.encounterDir.notifyEvent(p.spec.isBoss ? 'boss_defeated' : 'predator_repelled');
          if (this.mode === 'hunt') this.feathersCollected += 5;
        }
      }
    }

    this.lastBanner = {
      text: hitCount > 0 ? `APEX SURGE — ${hitCount} Hostiles Cleared!` : 'APEX SURGE — Mach Overdrive Engaged!',
      tone: 'good',
      timestamp: Date.now(),
    };
    AndroidBridge.haptic(55, this.settings.controls.hapticIntensity);
  }

  public triggerDodge(dir: 'left' | 'right' | 'roll' | 'dive' | 'climb'): void {
    if (this.status !== 'playing') return;
    this.audio.unlock();
    if (dir === 'left') this.edgeInput.dodgeLeft = true;
    else if (dir === 'right') this.edgeInput.dodgeRight = true;
    else if (dir === 'roll') this.edgeInput.barrelRoll = true;
    else if (dir === 'dive') this.edgeInput.diveBurst = true;
    else if (dir === 'climb') this.edgeInput.climbBurst = true;
  }

  public triggerFlapHold(holding: boolean, tap = false): void {
    this.audio.unlock();
    this.touchHolding = holding;
    if (tap) this.edgeInput.flap = true;
  }

  public triggerAirbrake(held: boolean): void {
    this.audio.unlock();
    this.airbrakeTouchHeld = held;
  }

  public toggleCameraView(): 'chase' | 'side' {
    this.cameraViewMode = this.cameraViewMode === 'chase' ? 'side' : 'chase';
    return this.cameraViewMode;
  }

  public setVirtualSteer(x: number, pitch = 0): void {
    this.touchSteerX = Math.max(-1, Math.min(1, x));
    this.touchPitch = Math.max(-1, Math.min(1, pitch));
  }

  private handleCombatEvents(events: ReturnType<CombatManager['activateOffensive']>): void {
    for (const ev of events) {
      if (ev.type === 'predator_damaged' || ev.type === 'predator_repelled') {
        this.vfxPool.spawnBurst(ev.x, ev.y, ev.z, ev.colorHex, 14, 18);
        this.evasionCtrl.addSurgeCharge(ev.type === 'predator_repelled' ? 18 : 6);
        if (ev.type === 'predator_repelled' && ev.predator) {
          this.predatorsCleared++;
          if (this.mode === 'hunt') this.feathersCollected += 5;
          this.score += Math.round(ev.predator.spec.scoreReward * this.evasionCtrl.comboMultiplier);
          this.recordPredatorStat(ev.predator.spec.id, 'defeated');
          this.encounterDir.notifyEvent(ev.predator.spec.isBoss ? 'boss_defeated' : 'predator_repelled');
          this.lastBanner = {
            text: `${ev.predator.spec.name} Repelled! +${ev.predator.spec.scoreReward}`,
            tone: 'good',
            timestamp: Date.now(),
          };
        }
      }
    }
  }

  private recordPredatorStat(id: string, field: 'seen' | 'defeated' | 'dodged'): void {
    if (!this.predatorStatsDelta[id]) {
      this.predatorStatsDelta[id] = { seen: 0, defeated: 0, dodged: 0 };
    }
    this.predatorStatsDelta[id][field]++;
  }

  private bindEvents(): void {
    const onResize = () => this.updateRendererSize();
    window.addEventListener('resize', onResize);
    const resizeObs =
      typeof ResizeObserver !== 'undefined'
        ? new ResizeObserver(() => this.updateRendererSize())
        : null;
    resizeObs?.observe(this.container);

    const onKeyDown = (e: KeyboardEvent) => {
      if (e.repeat) return;
      this.keys.add(e.code);

      const now = performance.now();
      const prevTap = this.lastKeyTapTimes.get(e.code) ?? 0;
      const isDoubleTap = now - prevTap < 270;
      this.lastKeyTapTimes.set(e.code, now);

      if (e.code === 'Space') {
        this.edgeInput.flap = true;
      } else if (e.code === 'KeyW' || e.code === 'ArrowUp') {
        if (this.flightController.state.isLanded) {
          this.edgeInput.flap = true;
        } else if (isDoubleTap) {
          this.triggerDodge('climb');
        }
      } else if (e.code === 'KeyS' || e.code === 'ArrowDown') {
        if (isDoubleTap) this.triggerDodge('dive');
      } else if (e.code === 'KeyA' || e.code === 'ArrowLeft') {
        if (isDoubleTap) this.triggerDodge('left');
      } else if (e.code === 'KeyD' || e.code === 'ArrowRight') {
        if (isDoubleTap) this.triggerDodge('right');
      } else if (e.code === 'KeyQ') {
        this.edgeInput.dodgeLeft = true;
      } else if (e.code === 'KeyE') {
        this.triggerOffensive();
      } else if (e.code === 'KeyR' || e.code === 'KeyF') {
        this.triggerDefensive();
      } else if (e.code === 'KeyX') {
        this.triggerApexSurge();
      } else if (e.code === 'ShiftLeft' || e.code === 'ShiftRight' || e.code === 'KeyZ') {
        this.edgeInput.barrelRoll = true;
      } else if (e.code === 'KeyC') {
        this.toggleCameraView();
      } else if (e.code === 'Escape') {
        if (this.status === 'playing') this.setPaused(true);
        else if (this.status === 'paused') this.setPaused(false);
      }
    };

    const onKeyUp = (e: KeyboardEvent) => {
      this.keys.delete(e.code);
    };

    const onBlur = () => {
      this.keys.clear();
      this.activePointerId = null;
      this.touchHolding = false;
      this.airbrakeTouchHeld = false;
      this.touchSteerX = 0;
      this.touchPitch = 0;
      this.pointerSwipeTriggered = false;
    };

    const canvas = this.renderer.domElement;
    canvas.style.touchAction = 'none';

    const onPointerDown = (e: PointerEvent) => {
      if (this.status !== 'playing') return;
      if (e.pointerType === 'mouse' && e.button !== 0) return;
      if (this.activePointerId !== null) return;

      this.audio.unlock();
      this.activePointerId = e.pointerId;
      try {
        canvas.setPointerCapture(e.pointerId);
      } catch {
        // Ignore capture failure on detached nodes
      }

      const now = performance.now();
      this.pointerAnchorX = e.clientX;
      this.pointerAnchorY = e.clientY;
      this.pointerPrevX = e.clientX;
      this.pointerPrevY = e.clientY;
      this.pointerPrevTime = now;
      this.pointerDownTime = now;
      this.pointerPeakDist = 0;
      this.pointerSwipeTriggered = false;
    };

    const onPointerMove = (e: PointerEvent) => {
      if (e.pointerId !== this.activePointerId || this.status !== 'playing') return;

      const now = performance.now();
      const dx = e.clientX - this.pointerAnchorX;
      const dy = this.pointerAnchorY - e.clientY; // upward = positive climb pitch
      const moveDist = Math.hypot(dx, dy);
      this.pointerPeakDist = Math.max(this.pointerPeakDist, moveDist);

      const sens = this.settings.controls.swipeSensitivity;
      const spanX = Math.max(64, Math.min(145, window.innerWidth * 0.14));
      const spanY = Math.max(64, Math.min(135, window.innerHeight * 0.15));
      const deadzone = 6;

      const mapAxis = (delta: number, span: number) => {
        const absD = Math.abs(delta);
        if (absD <= deadzone) return 0;
        const norm = Math.min(1, ((absD - deadzone) / span) * sens);
        return Math.sign(delta) * Math.pow(norm, 0.85);
      };

      this.touchSteerX = mapAxis(dx, spanX);
      this.touchPitch = mapAxis(dy, spanY);

      const dtMs = Math.max(8, now - this.pointerPrevTime);
      const vx = ((e.clientX - this.pointerPrevX) / dtMs) * 1000;
      const vy = ((this.pointerPrevY - e.clientY) / dtMs) * 1000;
      const frameVel = Math.hypot(vx, vy);

      if (!this.pointerSwipeTriggered && frameVel > 1050 && moveDist > 28) {
        if (Math.abs(vx) > Math.abs(vy)) {
          this.triggerDodge(vx < 0 ? 'left' : 'right');
        } else {
          this.triggerDodge(vy > 0 ? 'climb' : 'dive');
        }
        this.pointerSwipeTriggered = true;
      }

      if (this.touchPitch > 0.28 || (now - this.pointerDownTime > 175 && this.pointerPeakDist < 14)) {
        this.touchHolding = true;
      } else if (this.touchPitch < -0.25) {
        this.touchHolding = false;
      }

      this.pointerPrevX = e.clientX;
      this.pointerPrevY = e.clientY;
      this.pointerPrevTime = now;
    };

    const endPointer = (e: PointerEvent, completed: boolean) => {
      if (e.pointerId !== this.activePointerId) return;
      try {
        canvas.releasePointerCapture(e.pointerId);
      } catch {
        // Ignore if already released
      }

      if (completed && this.status === 'playing') {
        const now = performance.now();
        const dtMs = now - this.pointerDownTime;
        const dx = e.clientX - this.pointerAnchorX;
        const dy = this.pointerAnchorY - e.clientY;
        const moveDist = Math.hypot(dx, dy);

        if (this.pointerPeakDist < 14 && dtMs < 240) {
          if (now - this.lastTapTime < 300) {
            this.triggerDodge('roll');
            this.lastTapTime = 0;
          } else {
            this.edgeInput.flap = true;
            this.lastTapTime = now;
          }
        } else if (!this.pointerSwipeTriggered && dtMs < 420 && moveDist > 34) {
          if (Math.abs(dx) > Math.abs(dy)) {
            this.triggerDodge(dx < 0 ? 'left' : 'right');
          } else {
            this.triggerDodge(dy > 0 ? 'climb' : 'dive');
          }
        }
      }

      this.activePointerId = null;
      this.touchHolding = false;
      this.touchSteerX = 0;
      this.touchPitch = 0;
      this.pointerSwipeTriggered = false;
    };

    const onPointerUp = (e: PointerEvent) => endPointer(e, true);
    const onPointerCancel = (e: PointerEvent) => endPointer(e, false);

    const onContextLost = (e: Event) => {
      e.preventDefault();
      this.callbacks.onContextLost(true);
    };
    const onContextRestored = () => {
      this.callbacks.onContextLost(false);
    };

    window.addEventListener('keydown', onKeyDown);
    window.addEventListener('keyup', onKeyUp);
    window.addEventListener('blur', onBlur);
    canvas.addEventListener('pointerdown', onPointerDown);
    canvas.addEventListener('pointermove', onPointerMove);
    canvas.addEventListener('pointerup', onPointerUp);
    canvas.addEventListener('pointercancel', onPointerCancel);
    canvas.addEventListener('webglcontextlost', onContextLost);
    canvas.addEventListener('webglcontextrestored', onContextRestored);

    window.skyboundOnNativePause = () => {
      if (this.status === 'playing') this.setPaused(true);
    };

    this.cleanupEvents = () => {
      window.removeEventListener('resize', onResize);
      resizeObs?.disconnect();
      window.removeEventListener('keydown', onKeyDown);
      window.removeEventListener('keyup', onKeyUp);
      window.removeEventListener('blur', onBlur);
      canvas.removeEventListener('pointerdown', onPointerDown);
      canvas.removeEventListener('pointermove', onPointerMove);
      canvas.removeEventListener('pointerup', onPointerUp);
      canvas.removeEventListener('pointercancel', onPointerCancel);
      canvas.removeEventListener('webglcontextlost', onContextLost);
      canvas.removeEventListener('webglcontextrestored', onContextRestored);
    };
  }

  private cleanupEvents: () => void = () => {};

  private startLoop(): void {
    const afterDraw = (cb: () => void) => {
      const gl = this.renderer.getContext() as WebGL2RenderingContext;
      const sync = gl.fenceSync(gl.SYNC_GPU_COMMANDS_COMPLETE, 0);
      gl.flush();
      const poll = () => {
        if (this.disposed) return;
        const st = sync ? gl.getSyncParameter(sync, gl.SYNC_STATUS) : gl.SIGNALED;
        if (st === gl.UNSIGNALED) {
          this.frameId = window.setTimeout(poll, 5);
        } else {
          if (sync) gl.deleteSync(sync);
          this.frameId = window.setTimeout(cb, 80);
        }
      };
      this.frameId = window.setTimeout(poll, 5);
    };

    const tick = () => {
      if (this.disposed) return;
      const rawDt = this.clock.getDelta();
      const dt = Math.min(rawDt, 0.05);

      if (this.hitstopTimer > 0) {
        this.hitstopTimer -= dt;
      } else {
        let simDt = dt;
        if (this.focusSlowMoTimer > 0) {
          this.focusSlowMoTimer = Math.max(0, this.focusSlowMoTimer - dt);
          if (!this.settings.accessibility.reducedMotion) {
            simDt = dt * 0.42;
          }
        }
        this.stepSimulation(simDt);
      }

      if (this.vignettePass) {
        const s = this.flightController.state;
        const machFactor =
          this.status === 'playing'
            ? Math.min(1, (s.machBoostTimer > 0 ? 0.7 : 0) + Math.max(0, (s.forwardSpeed - 46) / 38))
            : 0;
        this.damageFlash = Math.max(0, this.damageFlash - dt * 2.4);
        this.vignettePass.uniforms.uMach.value = machFactor;
        this.vignettePass.uniforms.uDamage.value = this.damageFlash;
        this.vignettePass.uniforms.uSkim.value = this.status === 'playing' && s.isSkimming ? 1 : 0;
      }

      if (this.composer && !this.isSoftwareGl) {
        this.composer.render();
      } else {
        this.renderer.render(this.scene, this.camera);
      }

      if (this.isSoftwareGl) {
        afterDraw(tick);
      } else {
        this.frameId = requestAnimationFrame(tick);
      }
    };

    if (this.isSoftwareGl) {
      afterDraw(tick);
    } else {
      this.frameId = requestAnimationFrame(tick);
    }
  }

  private stepSimulation(dt: number): void {
    this.elapsed += dt;

    if (this.status === 'menu') {
      const z = -this.elapsed * 16;
      const x = Math.sin(this.elapsed * 0.08) * 32;
      const vx = Math.cos(this.elapsed * 0.08) * 32 * 0.08;
      const vz = -16;
      const menuHeading = Math.atan2(-vx, -vz);
      const terrainH = this.worldGen.sampleTerrainHeight(x, z);
      const y = Math.max(terrainH + 10, 14) + Math.sin(this.elapsed * 0.8) * 1.4;

      this.chunkManager.update(x, z, {
        onChunkCreate: (c) => this.terrainRenderer.onChunkCreate(c),
        onChunkLodChange: (c) => this.terrainRenderer.onChunkLodChange(c),
        onChunkUnload: (k) => this.terrainRenderer.onChunkUnload(k),
      });

      const dist = Math.hypot(x, z);
      const { weather, dayNight } = this.biomeManager.update(dt * 0.4, dist);
      const blend = this.biomeManager.sampleBiomeAtXZ(x, z);
      this.skyRenderer.update(dt, x, y, z, blend, dayNight, weather, this.scene, 0.7);
      this.terrainRenderer.syncEnvironmentColors(
        this.skyRenderer.getSunDirection(),
        this.skyRenderer.getSunColor(),
        this.skyRenderer.getSkyTopColor(),
        this.skyRenderer.getSkyHorizonColor(),
        this.skyRenderer.getFogColor()
      );
      this.terrainRenderer.animateDynamicProps(this.elapsed);

      this.birdRig.root.position.set(x, y, z);
      this.birdRig.root.rotation.set(0, menuHeading, 0);
      animateBirdRig(
        this.birdRig,
        this.elapsed * 8.5,
        0.55,
        Math.sin(this.elapsed * 0.8) * 0.04,
        Math.sin(this.elapsed * 0.5) * 0.06,
        0,
        0,
        false,
        dt
      );
      this.birdRig.root.updateMatrixWorld(true);
      this.birdRig.leftTipAnchor.getWorldPosition(_tipL);
      this.birdRig.rightTipAnchor.getWorldPosition(_tipR);
      this.vfxPool.pushWingtipRibbons(_tipL.x, _tipL.y, _tipL.z, _tipR.x, _tipR.y, _tipR.z, false);

      const fwdX = -Math.sin(menuHeading);
      const fwdZ = -Math.cos(menuHeading);
      const narrowPad = this.camera.aspect < 1.25 ? (1.25 - this.camera.aspect) * 1.4 : 0;
      const camBack = 2.8 + narrowPad;
      this.camera.position.set(x - fwdX * camBack, y + 0.44, z - fwdZ * camBack);
      _camLookAt.set(x + fwdX * 42.0, y + 0.24, z + fwdZ * 42.0);
      this.camera.lookAt(_camLookAt);
      return;
    }

    if (this.status !== 'playing') return;

    this.runDuration += dt;
    const s = this.flightController.state;
    const distance = s.totalDistanceFlown;
    const blend = this.biomeManager.sampleBiomeAtXZ(s.x, s.z);
    const { weather, dayNight } = this.biomeManager.update(dt, distance);

    if (!this.biomesVisited.has(blend.primary.id)) {
      this.biomesVisited.add(blend.primary.id);
      this.lastBanner = {
        text: `Entered ${blend.primary.name}`,
        tone: 'info',
        timestamp: Date.now(),
      };
    }

    // Read continuous held inputs
    let steerX = this.touchSteerX;
    if (this.keys.has('KeyA') || this.keys.has('ArrowLeft')) steerX -= 1;
    if (this.keys.has('KeyD') || this.keys.has('ArrowRight')) steerX += 1;
    steerX = Math.max(-1, Math.min(1, steerX));

    let pitchInput = this.touchPitch;
    if (this.keys.has('KeyW') || this.keys.has('ArrowUp')) pitchInput += 0.8;
    if (this.keys.has('KeyS') || this.keys.has('ArrowDown')) pitchInput -= 0.9;
    pitchInput = Math.max(-1, Math.min(1, pitchInput));

    const holdingLift =
      this.touchHolding ||
      this.keys.has('Space') ||
      this.keys.has('KeyW') ||
      this.keys.has('ArrowUp');

    const airbrakeHeld =
      this.airbrakeTouchHeld || this.keys.has('KeyL') || this.keys.has('KeyB');

    const input: FlightInputState = {
      steerX,
      pitchInput,
      holdingLift,
      airbrakeHeld,
      flapJustPressed: this.edgeInput.flap,
      dodgeLeftJustPressed: this.edgeInput.dodgeLeft,
      dodgeRightJustPressed: this.edgeInput.dodgeRight,
      diveBurstJustPressed: this.edgeInput.diveBurst,
      climbBurstJustPressed: this.edgeInput.climbBurst,
      barrelRollJustPressed: this.edgeInput.barrelRoll,
    };
    this.edgeInput = {
      flap: false,
      dodgeLeft: false,
      dodgeRight: false,
      diveBurst: false,
      climbBurst: false,
      barrelRoll: false,
    };

    const terrainY = this.worldGen.sampleTerrainHeight(s.x, s.z);
    const terrainSlope = this.worldGen.sampleTerrainSlope(s.x, s.z);

    // Combat & ability timers
    const combatUpdate = this.combatMgr.update(dt, s.x, s.y, s.z, s.heading, this.predatorAI);
    this.flightController.setTurboMultiplier(combatUpdate.turboMultiplier);
    this.handleCombatEvents(combatUpdate.events);

    this.decoyMesh.visible = Boolean(this.combatMgr.decoyPos);
    if (this.combatMgr.decoyPos) {
      this.decoyMesh.position.set(
        this.combatMgr.decoyPos.x,
        this.combatMgr.decoyPos.y,
        this.combatMgr.decoyPos.z
      );
      this.decoyMesh.rotation.y += dt * 1.8;
    }

    const flightRes = this.flightController.update(
      dt,
      input,
      terrainY,
      terrainSlope,
      blend.waterLevel,
      blend.hasWater,
      (cost) => this.healthSys.spendStamina(cost)
    );

    if (flightRes.didFlap) this.audio.playWingFlap();
    if (flightRes.didEvade) {
      this.audio.playDodgeWhoosh(false);
      this.vfxPool.spawnBurst(s.x, s.y, s.z, 0xe2e8f0, 8, 10);
    }
    if (flightRes.didPulloutBoost) {
      this.audio.playDodgeWhoosh(true);
      this.vfxPool.spawnShockwave(s.x, s.y, s.z, 0xfbbf24, 10);
      this.evasionCtrl.addSurgeCharge(8);
    }
    if (flightRes.didLand) {
      this.vfxPool.spawnBurst(s.x, s.y - 0.3, s.z, 0xd6c7b2, 8, 8);
      this.lastBanner = {
        text: 'Landed Safely — Press Space or Flap to Take Off',
        tone: 'good',
        timestamp: Date.now(),
      };
    }
    if (flightRes.didTakeoff) {
      this.vfxPool.spawnBurst(s.x, s.y - 0.3, s.z, 0xe2e8f0, 8, 9);
    }

    // Rigorous 3D Collision Science (terrain, cliff faces, water plunge, trees, boulders, spires, caves, other birds)
    const colRes = this.collisionSystem.evaluate(
      this.elapsed,
      s.x,
      s.y,
      s.z,
      s.vx,
      s.vy,
      s.vz,
      1.05,
      s.isLanded,
      s.isEvading,
      s.canLand,
      this.worldGen,
      this.chunkManager.getActiveChunks(),
      this.predatorAI.predators,
      blend.hasWater,
      blend.waterLevel
    );

    if (colRes.clampedPos) {
      s.x = colRes.clampedPos.x;
      s.y = colRes.clampedPos.y;
      s.z = colRes.clampedPos.z;
    }

    for (const cavePass of colRes.threadedCaves) {
      const ev = this.evasionCtrl.evaluateArchPassage(cavePass.caveId);
      if (ev) {
        this.score += ev.bonusScore;
        this.healthSys.addStamina(ev.energyRestored);
        this.flightController.applyWindRingBoost();
        this.audio.playRingChain(this.evasionCtrl.chainCount);
        this.vfxPool.spawnShockwave(cavePass.x, cavePass.y, cavePass.z, 0x38bdf8, 14);
        this.encounterDir.notifyEvent('dodge');
        if (this.mode === 'gauntlet' && this.gauntletTimeRemaining !== null) {
          this.gauntletTimeRemaining = Math.min(99, this.gauntletTimeRemaining + 8);
          this.gauntletCheckpoints++;
        }
        this.lastEvasionBanner = {
          rank: ev.rank,
          bonusScore: ev.bonusScore,
          timestamp: Date.now(),
        };
      }
    }

    for (const hit of colRes.hits) {
      const appliedDmg =
        this.mode === 'zen' ? Math.max(4, Math.round(hit.damage * 0.35)) : hit.damage;
      const dmgRes = this.healthSys.applyDamage(appliedDmg);
      this.flightController.applyImpactImpulse(hit.pushX, hit.pushY, hit.pushZ);
      this.vfxPool.spawnBurst(hit.x, hit.y, hit.z, hit.colorHex, 14, 16);
      if (dmgRes.applied) {
        this.audio.playDamage();
        this.damageFlash = 0.88;
        this.hitstopTimer = this.settings.accessibility.reducedMotion ? 0 : 0.04;
        this.shakeIntensity = this.settings.accessibility.cameraShake ? 0.9 : 0;
        this.lastBanner = {
          text: `${hit.label} (-${appliedDmg} HP)`,
          tone: 'warn',
          timestamp: Date.now(),
        };
        AndroidBridge.haptic(60, this.settings.controls.hapticIntensity);
        if (dmgRes.fatal) {
          this.finishRun('defeated');
          return;
        }
      }
    }

    // Skimming reward: rapid stamina regen, combo preservation, spray VFX, feathers & score
    if (s.isSkimming) {
      this.healthSys.addStamina(16 * dt);
      this.score += Math.round(32 * dt * this.evasionCtrl.comboMultiplier);
      this.skimFeatherAcc += dt;
      if (this.skimFeatherAcc >= 2.5) {
        this.skimFeatherAcc -= 2.5;
        this.feathersCollected += 1;
      }
      this.skimFxTimer -= dt;
      if (this.skimFxTimer <= 0) {
        this.skimFxTimer = 0.14;
        const waterY = blend.hasWater ? blend.waterLevel : terrainY;
        const isOverWater = blend.hasWater && terrainY <= waterY + 0.6;
        this.vfxPool.spawnBurst(
          s.x,
          s.y - 1.1,
          s.z,
          isOverWater ? 0xdbeafe : 0xe7e5e4,
          4,
          9
        );
      }
    }

    this.healthSys.update(dt, s.isGliding, combatUpdate.guardianHealPerSec);
    this.evasionCtrl.update(dt, this.saveData.selectedBird, s.isSkimming);

    // Score ticks smoothly by distance + phoenix bonus
    const phoenixBonus = this.saveData.selectedBird === 'phoenix' ? 1.2 : 1.0;
    this.score += Math.round(
      s.forwardSpeed * dt * 0.48 * this.evasionCtrl.comboMultiplier * phoenixBonus
    );

    // Stream 360-degree procedural terrain chunks around player
    this.chunkManager.update(s.x, s.z, {
      onChunkCreate: (c) => this.terrainRenderer.onChunkCreate(c),
      onChunkLodChange: (c) => this.terrainRenderer.onChunkLodChange(c),
      onChunkUnload: (k) => this.terrainRenderer.onChunkUnload(k),
    });

    // Check world collectibles & thermal updrafts
    this.checkWorldInteractions(dt);

    // Horizon Sanctuary Expedition Finish Point Check
    const finishLoc = this.worldGen.getFinishLocation();
    const distToFinish = Math.hypot(finishLoc.x - s.x, finishLoc.z - s.z);
    if (this.mode !== 'challenge' && distToFinish <= 34) {
      this.feathersCollected += 40;
      this.crystalsCollected += 4;
      this.score += 2000;
      this.finishRun('completed');
      return;
    }

    // Gauntlet Mode Countdown
    if (this.mode === 'gauntlet' && this.gauntletTimeRemaining !== null) {
      this.gauntletTimeRemaining = Math.max(0, this.gauntletTimeRemaining - dt);
      if (this.gauntletTimeRemaining <= 0) {
        this.finishRun(this.gauntletCheckpoints >= 3 ? 'completed' : 'defeated');
        return;
      }
    }

    // Predator AI & Bosses (disabled in Zen Mode)
    const allowCombat = this.mode !== 'zen';
    if (allowCombat) {
      const allowSpawning =
        this.mode !== 'challenge' || this.activeChallenge?.objectiveType === 'dodges';
      const predRes = this.predatorAI.update(
        dt,
        s.x,
        s.y,
        s.z,
        s.heading,
        s.forwardSpeed,
        blend.primary.predators,
        this.saveData.selectedBird,
        allowSpawning,
        distance
      );

      if (predRes.telegraphStarted) {
        this.audio.playPredatorWarning();
        this.recordPredatorStat(predRes.telegraphStarted.spec.id, 'seen');
      }

      if (predRes.playerHit) {
        const dmgRes = this.healthSys.applyDamage(predRes.playerHit.damage);
        if (dmgRes.applied) {
          this.audio.playDamage();
          this.damageFlash = 1.0;
          this.hitstopTimer = this.settings.accessibility.reducedMotion ? 0 : 0.045;
          this.shakeIntensity = this.settings.accessibility.cameraShake ? 0.95 : 0;
          this.flightController.applyImpactImpulse((Math.random() - 0.5) * 14, 6);
          this.vfxPool.spawnBurst(s.x, s.y, s.z, dmgRes.absorbedByShield ? 0x38bdf8 : 0xef4444, 16, 18);
          AndroidBridge.haptic(65, this.settings.controls.hapticIntensity);
          if (dmgRes.fatal) {
            this.finishRun('defeated');
            return;
          }
        }
      }

      for (const evaded of predRes.evadedPredators) {
        const distToP = Math.hypot(evaded.x - s.x, evaded.y - s.y, evaded.z - s.z);
        const ev = this.evasionCtrl.evaluatePredatorDodge(
          evaded.uid,
          distToP,
          s.isEvading,
          this.saveData.selectedBird
        );
        if (ev) {
          this.score += ev.bonusScore;
          this.healthSys.addStamina(ev.energyRestored);
          this.audio.playDodgeWhoosh(ev.rank === 'Master Evasion');
          this.recordPredatorStat(evaded.spec.id, 'dodged');
          this.encounterDir.notifyEvent('dodge');
          if (ev.rank === 'Master Evasion' || ev.rank === 'Perfect Dodge') {
            this.focusSlowMoTimer = 0.36;
            if (ev.rank === 'Master Evasion') {
              const killed = this.predatorAI.damagePredator(evaded, 34, 1.1);
              this.vfxPool.spawnBurst(evaded.x, evaded.y, evaded.z, 0x38bdf8, 12, 16);
              if (killed) {
                this.predatorsCleared++;
                this.combatMgr.repelledCount++;
              }
            }
          }
          if (this.activeChallenge?.objectiveType === 'dodges') {
            this.challengeProgress++;
          }
          this.lastEvasionBanner = {
            rank: ev.rank,
            bonusScore: ev.bonusScore,
            timestamp: Date.now(),
          };
        }
        this.evasionCtrl.clearPredatorLock(evaded.uid);
      }

      if (predRes.bossDefeated) {
        this.encounterDir.notifyEvent('boss_defeated');
        this.feathersCollected += 35;
        this.crystalsCollected += 3;
      }

      const encRes = this.encounterDir.update(
        dt,
        this.mode,
        distance,
        blend.primary.id,
        s.x,
        s.y,
        s.z,
        s.heading,
        this.predatorAI
      );
      if (encRes.startedBanner) {
        this.lastBanner = {
          text: encRes.startedBanner,
          tone: encRes.isBossEvent ? 'boss' : 'warn',
          timestamp: Date.now(),
        };
      }
      if (encRes.completedEncounter) {
        this.feathersCollected += encRes.completedEncounter.rewardFeathers;
        this.score += encRes.completedEncounter.rewardScore;
        this.lastBanner = {
          text: `${encRes.completedEncounter.title} Complete! +${encRes.completedEncounter.rewardFeathers} Feathers`,
          tone: 'good',
          timestamp: Date.now(),
        };
        this.audio.playCollectible(5);
      }
    }

    // Challenge mode timer & victory check
    if (this.mode === 'challenge' && this.activeChallenge) {
      this.challengeTimer -= dt;
      if (this.activeChallenge.objectiveType === 'distance') {
        this.challengeProgress = Math.round(distance);
      }
      if (this.challengeProgress >= this.activeChallenge.target) {
        this.feathersCollected += this.activeChallenge.rewardFeathers;
        this.crystalsCollected += this.activeChallenge.rewardCrystals;
        this.score += 1500;
        this.finishRun('completed');
        return;
      }
      if (this.challengeTimer <= 0) {
        this.finishRun('defeated');
        return;
      }
    }

    // Update 3D visual entities
    this.syncPredatorRigs(dt);
    this.birdRig.root.position.set(s.x, s.y, s.z);
    this.birdRig.root.rotation.set(0, s.heading, 0);
    animateBirdRig(
      this.birdRig,
      s.wingPhase,
      s.flapIntensity,
      s.pitch,
      s.roll,
      s.yaw * 0.25,
      s.barrelRollAngle,
      this.healthSys.shield > 0,
      dt,
      s.isLanded,
      s.isAirbraking,
      s.wingSweep
    );
    this.birdRig.root.updateMatrixWorld(true);
    this.birdRig.leftTipAnchor.getWorldPosition(_tipL);
    this.birdRig.rightTipAnchor.getWorldPosition(_tipR);
    this.vfxPool.pushWingtipRibbons(
      _tipL.x,
      _tipL.y,
      _tipL.z,
      _tipR.x,
      _tipR.y,
      _tipR.z,
      !s.isLanded && (s.machBoostTimer > 0 || s.isSkimming || s.isEvading)
    );

    const effScale =
      this.settings.graphics.effectsQuality === 'low'
        ? 0.35
        : this.settings.graphics.effectsQuality === 'medium'
        ? 0.65
        : 1.0;

    this.skyRenderer.update(dt, s.x, s.y, s.z, blend, dayNight, weather, this.scene, effScale);
    this.terrainRenderer.syncEnvironmentColors(
      this.skyRenderer.getSunDirection(),
      this.skyRenderer.getSunColor(),
      this.skyRenderer.getSkyTopColor(),
      this.skyRenderer.getSkyHorizonColor(),
      this.skyRenderer.getFogColor()
    );
    this.terrainRenderer.animateDynamicProps(this.elapsed);
    this.vfxPool.syncProjectiles(this.combatMgr.projectiles);
    this.vfxPool.updateCompanion(this.combatMgr.companionActiveTimer > 0, s.x, s.y, s.z, this.elapsed);
    this.vfxPool.update(dt);

    this.audio.updateFlightDynamics(
      s.forwardSpeed,
      blend.primary.musicMood,
      this.predatorAI.predators.some((p) => p.spec.isBoss)
    );

    // Non-oblique Third-Person Rear Camera locked 2-3 feet behind the bird's tail in 360-degree flight
    this.shakeIntensity = Math.max(0, this.shakeIntensity - dt * 2.8);
    const sx = (Math.random() - 0.5) * this.shakeIntensity;
    const sy = (Math.random() - 0.5) * this.shakeIntensity;

    const machFov = s.machBoostTimer > 0 ? 5.5 : 0;
    const targetFov = Math.min(82, 68 + Math.max(0, (s.forwardSpeed - 36) * 0.25) + machFov);
    this.camera.fov += (targetFov - this.camera.fov) * Math.min(1, 5.5 * dt);
    this.camera.updateProjectionMatrix();

    const fwdX = -Math.sin(s.heading);
    const fwdZ = -Math.cos(s.heading);
    const rightX = Math.cos(s.heading);
    const rightZ = -Math.sin(s.heading);

    if (this.cameraViewMode === 'side') {
      _camTargetPos.set(
        s.x + rightX * 11.5 + fwdX * 4.2,
        s.y + 1.2 + sy,
        s.z + rightZ * 11.5 + fwdZ * 4.2
      );
      this.camera.position.lerp(_camTargetPos, Math.min(1, 14 * dt));
      _camLookAt.set(s.x + fwdX * 6.8, s.y + 0.2, s.z + fwdZ * 6.8);
      this.camera.lookAt(_camLookAt);
    } else {
      const narrowPad = this.camera.aspect < 1.25 ? (1.25 - this.camera.aspect) * 1.4 : 0;
      const camBack = 2.8 + narrowPad;
      this.camera.position.set(
        s.x - fwdX * camBack + rightX * sx,
        s.y + 0.44 + sy,
        s.z - fwdZ * camBack + rightZ * sx
      );
      _camLookAt.set(
        s.x + fwdX * 42.0,
        s.y + 0.24 + s.pitch * 2.5,
        s.z + fwdZ * 42.0
      );
      this.camera.lookAt(_camLookAt);
    }

    this.hudEmitTimer += dt;
    if (this.hudEmitTimer >= 0.05) {
      this.hudEmitTimer = 0;
      this.emitHud();
    }
  }

  private checkWorldInteractions(dt: number): void {
    const s = this.flightController.state;
    const magnetRadius = this.saveData.selectedBird === 'parrot' ? 6.8 : 4.5;

    for (const chunk of this.chunkManager.getActiveChunks()) {
      const cx = chunk.data.worldX + CHUNK_SIZE * 0.5;
      const cz = chunk.data.worldZ + CHUNK_SIZE * 0.5;
      if (Math.abs(cx - s.x) > CHUNK_SIZE * 0.9 || Math.abs(cz - s.z) > CHUNK_SIZE * 0.9) {
        continue;
      }

      // Collectibles
      for (const col of chunk.data.collectibles) {
        if (col.collected) continue;
        const d = Math.hypot(col.x - s.x, col.y - s.y, col.z - s.z);
        if (d <= magnetRadius) {
          col.collected = true;
          this.terrainRenderer.hideCollectible(chunk.data.key, col.id);
          this.audio.playCollectible(this.evasionCtrl.comboMultiplier);
          this.vfxPool.spawnBurst(col.x, col.y, col.z, 0xfbbf24, 10, 12);
          this.encounterDir.notifyEvent('collectible');
          this.evasionCtrl.addSurgeCharge(4);

          if (col.kind === 'golden_feather') {
            this.feathersCollected += col.value;
            this.score += Math.round(50 * this.evasionCtrl.comboMultiplier);
            if (this.activeChallenge?.objectiveType === 'feathers') {
              this.challengeProgress++;
            }
          } else if (col.kind === 'rare_crystal') {
            this.crystalsCollected += col.value;
            this.score += Math.round(140 * this.evasionCtrl.comboMultiplier);
            this.evasionCtrl.addSurgeCharge(10);
          } else if (col.kind === 'ancient_artifact') {
            this.artifactsCollected += col.value;
            this.score += 350;
            this.evasionCtrl.addSurgeCharge(15);
          } else if (col.kind === 'energy_orb') {
            this.healthSys.addStamina(col.value);
            this.score += 65;
          } else if (col.kind === 'healing_berry' || col.kind === 'nectar') {
            this.healthSys.heal(col.value);
            this.score += 60;
          } else if (col.kind === 'protective_feather') {
            this.healthSys.addShield(col.value);
            this.score += 80;
          } else if (col.kind === 'hidden_egg') {
            this.eggsCollected++;
            this.score += 500;
            this.lastBanner = {
              text: 'Hidden Relic Egg Discovered! +500',
              tone: 'good',
              timestamp: Date.now(),
            };
          }
        }
      }

      // Thermal Updrafts
      for (const upd of chunk.data.updrafts) {
        const horiz = Math.hypot(upd.x - s.x, upd.z - s.z);
        if (horiz <= upd.radius && s.y >= upd.y && s.y <= upd.y + upd.height) {
          this.flightController.applyUpdraft(26, dt);
          this.healthSys.addStamina(14 * dt);
        }
      }
    }
  }

  private syncPredatorRigs(dt: number): void {
    const activeIds = new Set<string>();
    for (const p of this.predatorAI.predators) {
      activeIds.add(p.uid);
      let rig = this.predatorRigs.get(p.uid);
      if (!rig) {
        rig = buildPredatorRig(p.spec, this.textures);
        this.scene.add(rig.root);
        this.predatorRigs.set(p.uid, rig);
      }

      rig.root.position.set(p.x, p.y, p.z);
      rig.root.rotation.set(p.pitch, p.yaw, p.roll);

      animatePredatorRig(rig, p.wingPhase, p.state, p.stunTimer > 0);
    }

    for (const [uid, rig] of this.predatorRigs.entries()) {
      if (!activeIds.has(uid)) {
        this.scene.remove(rig.root);
        rig.dispose();
        this.predatorRigs.delete(uid);
      }
    }
    void dt;
  }

  private finishRun(cause: RunSummary['causeOfEnd']): void {
    if (this.status === 'gameover') return;
    this.status = 'gameover';
    AndroidBridge.setKeepScreenOn(false);

    const dist = Math.round(this.flightController.state.totalDistanceFlown);
    const finalScore = Math.round(this.score);

    const summary: RunSummary = {
      mode: this.mode,
      birdId: this.saveData.selectedBird,
      score: finalScore,
      distance: dist,
      feathersEarned: this.feathersCollected,
      crystalsEarned: this.crystalsCollected,
      artifactsEarned: this.artifactsCollected,
      dodgesCount: this.evasionCtrl.totalDodges,
      perfectDodgesCount: this.evasionCtrl.perfectDodges,
      predatorsRepelled: this.combatMgr.repelledCount,
      bossesDefeated: this.encounterDir.bossesDefeated,
      biomesVisited: Array.from(this.biomesVisited),
      causeOfEnd: cause,
      newBestScore: finalScore > this.saveData.bestScore,
      newBestDistance: dist > this.saveData.bestDistance,
      durationSec: Math.round(this.runDuration),
    };

    this.callbacks.onRunEnded(summary, this.predatorStatsDelta, this.eggsCollected);
  }

  public retireRun(): void {
    if (this.status === 'playing' || this.status === 'paused') {
      this.finishRun('retired');
    }
  }

  private emitHud(): void {
    const s = this.flightController.state;
    const dist = s.totalDistanceFlown;
    const blend = this.biomeManager.sampleBiomeAtXZ(s.x, s.z);
    const dayNight = this.biomeManager.getDayNightState();
    const defSpec = this.combatMgr.getSpec(this.combatMgr.defensiveId);
    const offSpec = this.combatMgr.getSpec(this.combatMgr.offensiveId);
    const terrainY = this.worldGen.sampleTerrainHeight(s.x, s.z);

    const finishLoc = this.worldGen.getFinishLocation();
    const dxFinish = finishLoc.x - s.x;
    const dzFinish = finishLoc.z - s.z;
    const distToFinish = Math.round(Math.hypot(dxFinish, dzFinish));

    const headingDeg = (((-s.heading * 180) / Math.PI) % 360 + 360) % 360;
    const finishBearingDeg = (((Math.atan2(dxFinish, -dzFinish) * 180) / Math.PI) % 360 + 360) % 360;

    let warning: HUDTelemetry['predatorWarning'] = null;
    if (this.settings.gameplay.predatorWarnings) {
      const threatening = this.predatorAI.predators.find(
        (p) => p.state === 'telegraph' || p.state === 'attack' || p.state === 'approach'
      );
      if (threatening) {
        const dx = threatening.x - s.x;
        const dy = threatening.y - s.y;
        const dz = threatening.z - s.z;
        const distP = Math.hypot(dx, dy, dz);
        const rightX = Math.cos(s.heading);
        const rightZ = -Math.sin(s.heading);
        const relRight = dx * rightX + dz * rightZ;
        const prog =
          threatening.state === 'telegraph'
            ? Math.max(0, Math.min(1, 1 - threatening.stateTimer / threatening.telegraphDuration))
            : threatening.state === 'attack'
            ? 1
            : 0.25;
        warning = {
          active: true,
          directionX: Math.max(-1, Math.min(1, relRight / 25)),
          directionY: Math.max(-1, Math.min(1, dy / 15)),
          distance: Math.round(distP),
          predatorName: threatening.spec.name,
          telegraphProgress: prog,
          pattern: threatening.pattern,
          isBoss: threatening.spec.isBoss,
        };
      }
    }

    const activeBoss = this.predatorAI.predators.find(
      (p) => p.spec.isBoss && p.state !== 'retreat'
    );

    const now = Date.now();
    const hud: HUDTelemetry = {
      score: Math.round(this.score),
      distance: Math.round(dist),
      finishDistanceMeters: this.finishDistanceMeters,
      distanceToFinishMeters: distToFinish,
      finishBearingDeg: Math.round(finishBearingDeg),
      headingDeg: Math.round(headingDeg),
      altitude: Math.max(0, Math.round(s.y)),
      altitudeAgl: Math.max(0, Math.round(s.y - terrainY)),
      speedKmh: Math.round(s.forwardSpeed * 2.4),
      isLanded: s.isLanded,
      canLand: s.canLand,
      health: Math.round(this.healthSys.health),
      maxHealth: this.healthSys.maxHealth,
      stamina: Math.round(this.healthSys.stamina),
      maxStamina: this.healthSys.maxStamina,
      shield: Math.round(this.healthSys.shield),
      maxShield: this.healthSys.maxShield,
      comboMultiplier: this.evasionCtrl.comboMultiplier,
      comboTimer: this.evasionCtrl.comboTimer,
      chainCount: this.evasionCtrl.chainCount,
      surgeCharge: Math.round(this.evasionCtrl.surgeCharge),
      isSkimming: s.isSkimming,
      machBoostTimer: s.machBoostTimer,
      gauntletTimeRemaining:
        this.gauntletTimeRemaining !== null ? Math.ceil(this.gauntletTimeRemaining) : null,
      gauntletCheckpoints: this.gauntletCheckpoints,
      predatorsCleared: this.predatorsCleared,
      feathersCollected: this.feathersCollected,
      crystalsCollected: this.crystalsCollected,
      artifactsCollected: this.artifactsCollected,
      biomeId: blend.primary.id,
      biomeName: blend.primary.name,
      nextBiomeName: blend.secondary.name,
      biomeProgress: this.biomeManager.getProgressInCurrentBiome(dist),
      weather: this.biomeManager.getCurrentWeather(),
      timeOfDayLabel: dayNight.label,
      defensiveCooldown: this.combatMgr.defensiveCooldown,
      defensiveMaxCooldown: defSpec.cooldownSec,
      defensiveActiveRemaining: this.combatMgr.defensiveActiveTimer,
      offensiveCooldown: this.combatMgr.offensiveCooldown,
      offensiveMaxCooldown: offSpec.cooldownSec,
      predatorWarning: warning,
      bossHud: activeBoss
        ? {
            name: activeBoss.spec.name,
            hp: Math.round(activeBoss.hp),
            maxHp: activeBoss.maxHp,
            phase: activeBoss.bossPhase,
          }
        : null,
      activeEncounter: this.encounterDir.activeEncounter
        ? {
            kind: this.encounterDir.activeEncounter.kind,
            title: this.encounterDir.activeEncounter.title,
            subtitle: this.encounterDir.activeEncounter.subtitle,
            progress: this.encounterDir.activeEncounter.progress,
            target: this.encounterDir.activeEncounter.target,
            timeRemaining: Math.max(0, Math.ceil(this.encounterDir.activeEncounter.timeRemaining)),
          }
        : null,
      evasionBanner:
        this.lastEvasionBanner && now - this.lastEvasionBanner.timestamp < 2000
          ? this.lastEvasionBanner
          : null,
      statusBanner:
        this.lastBanner && now - this.lastBanner.timestamp < 3600 ? this.lastBanner : null,
      challengeProgress: this.activeChallenge
        ? {
            title: this.activeChallenge.title,
            objective: this.activeChallenge.objectiveLabel,
            progress: this.challengeProgress,
            target: this.activeChallenge.target,
            timeRemaining: Math.max(0, Math.ceil(this.challengeTimer)),
          }
        : null,
    };

    this.callbacks.onHudUpdate(hud);
  }

  public dispose(): void {
    this.disposed = true;
    cancelAnimationFrame(this.frameId);
    clearTimeout(this.frameId);
    this.cleanupEvents();

    this.birdRig.dispose();
    for (const rig of this.predatorRigs.values()) rig.dispose();
    this.terrainRenderer.dispose();
    this.skyRenderer.dispose();
    this.vfxPool.dispose();
    this.textures.dispose();
    this.decoyMesh.geometry.dispose();
    (this.decoyMesh.material as THREE.Material).dispose();
    this.composer?.dispose();
    this.renderer.dispose();
    if (this.renderer.domElement.parentNode === this.container) {
      this.container.removeChild(this.renderer.domElement);
    }
  }
}

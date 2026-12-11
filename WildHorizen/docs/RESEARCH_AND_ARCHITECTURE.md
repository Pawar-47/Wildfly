# SKYBOUND: WILD HORIZONS — Pre-Development Research & Technical Architecture Report

## 1. Reference Game Analysis (Systems, Controls, Menus, Progression & Trade-offs)

| Reference Title | Core Strengths Adopted | Identified Shortcomings & Mitigations in Skybound |
|---|---|---|
| **Minecraft Java Edition** | Deterministic seeded world generation; spatial chunk partitioning `(cx, cz)` with active render radius and background chunk recycling; multi-biome climate interpolation. | Cubic voxel aesthetic violates organic flight immersion; naive synchronous chunk meshing causes frame hitches. **Mitigation**: Smooth continuous Simplex/FBM heightfields, organic terrain meshes, smooth biome blending, and budgeted asynchronous chunk preparation. |
| **Alto's Odyssey** | Flowing momentum-based traversal; seamless day/night & weather lighting; minimalist high-contrast HUD; Zen Mode free of combat pressure; atmospheric horizon silhouettes. | Strictly 2D side-scrolling limits spatial dodge vectors. **Mitigation**: Full 3D flight corridor with vertical climbs, dives, lateral banking, and terrain-hugging canyon runs. |
| **Flappy Bird** | Instantaneous tap-to-lift tactile loop; zero tutorial friction; crystal-clear obstacle readability. | Punishing binary collision with no recovery or skill-expression tools. **Mitigation**: Tap-to-flap + hold-to-climb + release-to-glide physics, paired with health/shield recovery, stamina management, and precision dodge windows. |
| **The Falconeer** | Visceral aerial dogfighting; wing-tilt banking camera; sweeping oceanic/cliff vistas; dive-to-build-speed energy loops. | Complex twin-stick console bindings don't translate directly to one-handed mobile play. **Mitigation**: Gesture-first touch mapping (tap, hold, swipe steer/climb/dive, double-tap ability) plus keyboard/gamepad support. |
| **Eagle Flight** | Intuitive head/bank-aligned flight; diving through arches and narrow canyons; predator/rival aerial territory tension. | Fixed arena perimeter. **Mitigation**: Infinite forward-streaming procedural world with natural archways, caves, cliffs, and dynamic predator ambushes. |
| **Temple Run 2** | Escalating speed curve; crisp lane/bank responsiveness; relic & gem progression loop; clear obstacle telegraphing. | Discrete 3-lane rail feels rigid for avian flight. **Mitigation**: Continuous 3D steering within a wide natural flight valley with smooth auto-level assistance options. |
| **Jetpack Joyride** | Immediate hold-to-ascend / release-to-descend feel; mission-driven meta-progression; expressive gadgets & vehicle variety. | Random obstacle overlap occasionally creates unavoidable walls. **Mitigation**: Corridor clearance validation guarantees a navigable flight channel through every generated chunk. |
| **Subway Surfers** | Snappy swipe reactions; bright readable silhouettes; character/board collection; daily/weekly mission hooks. | Repetitive urban track geometry. **Mitigation**: Seven distinct organic biomes with gradual environmental transitions, day/night cycles, and dynamic weather. |

---

## 2. Procedural 3D World Generation & Mobile Performance Research

1. **Chunk-Based Continuous Terrain**:
   - World space is partitioned along the flight corridor into `ChunkSize = 96m × 96m` tiles indexed by `(cx, cz)`.
   - Active grid maintains `±2` chunks laterally (`5` chunks wide = `480m`) and `1` chunk behind to `4` chunks ahead (`576m` forward visibility).
   - **Zero Popping & Zero Excessive Fog**: Distant chunks remain clearly silhouetted with atmospheric perspective (`FogExp2` tuned to low density `0.0022`–`0.0038` matching horizon sky gradient) rather than opaque fog walls.
   - **3-Tier LOD**:
     - **Near (`dist <= 160m`)**: `32×32` vertex grid per chunk, full vegetation `InstancedMesh` clusters, animated water/waterfalls, dynamic shadows.
     - **Mid (`160m < dist <= 320m`)**: `16×16` vertex grid, reduced prop density, simplified silhouettes.
     - **Far (`dist > 320m`)**: `8×8` vertex grid, lightweight horizon mountain ridges, zero high-cost particle emitters.
   - **Guaranteed Navigable Flight Corridor**: Terrain height and obstacle placement pass through a corridor clearance function `enforceFlightClearance(x, z, terrainY)` ensuring an unobstructed central/serpentine flight channel so impossible obstacle walls never spawn.

2. **Engine & Android/Kotlin Integration Evaluation**:

| Architecture Option | Pros | Cons / Trade-offs | Verdict |
|---|---|---|---|
| **Option A: Godot 4 (GDScript/C#) + Android Export** | Built-in Vulkan/GLES3 renderer, native `.aar`/Gradle export template (`GodotApp` Activity). | Cannot execute inside the live browser runtime; GDScript is not Kotlin; tight coupling to Godot scene nodes makes cross-runtime testing harder. | Strong for desktop-only native builds, unsuitable for dual web+Android verification here. |
| **Option B: Pure Native Android (Kotlin + Google Filament / OpenGL ES 3.0)** | Direct JVM/NDK execution, minimal APK footprint. | Massive boilerplate for procedural PBR, instancing, shadows, and audio; no instant web preview. | High engineering overhead for rapid iteration. |
| **Option C: Portable TypeScript Simulation Core + Three.js WebGL2 Renderer + Android Kotlin/Gradle Shell** | **100% live playable 60fps WebGL2 game** in browser AND clean **Kotlin/Gradle Android project** (`MainActivity.kt`, `SkyboundBridge.kt`, `build.gradle.kts`) embedding the built Vite bundle via `WebViewAssetLoader` + native Kotlin `@JavascriptInterface` for haptics, immersive mode, lifecycle pause, and native storage. All simulation logic (`src/core/`) is pure TypeScript with zero DOM/WebGL coupling—portable to KMP/JS or native engine bindings without rewriting gameplay rules. | WebGL runs inside Android System WebView (requires hardware acceleration enabled in Manifest). | **Selected** — delivers real playable fidelity now, deterministic pure-TS core modules, and a genuine reproducible Kotlin/Gradle Android integration. |

---

## 3. Modular System Architecture

```
src/
├── core/                         # Pure TypeScript, zero DOM/Three.js dependencies (Android-portable)
│   ├── types.ts                  # Data models: BirdSpecies, BiomeConfig, PredatorState, Equipment, SaveData
│   ├── noise.ts                  # Deterministic seeded Simplex/FBM noise & spline math
│   ├── BiomeManager.ts           # 7 biomes + smooth weighted blending & weather/day-night state
│   ├── WorldGenerator.ts         # Deterministic heightfield, rivers, arches, clearance guarantees
│   ├── ChunkManager.ts           # Streaming chunk lifecycle, active radius, LOD tiering, recycling
│   ├── FlightController.ts       # Aerodynamic lift, glide, dive, bank, stamina, touch/key input fusion
│   ├── EvasionController.ts      # Lateral dodge, barrel roll, climb/dive burst, Perfect/Master Dodge windows
│   ├── PredatorAIManager.ts      # 6 predator species + 3 boss state machines (Patrol->Detect->Telegraph->Attack)
│   ├── CombatManager.ts          # 5 defensive + 6 offensive bird-themed abilities, projectiles, AoE, shields
│   ├── HealthAndStaminaSystem.ts # Health, shield absorption, stamina regen, healing items, damage feedback
│   ├── EncounterDirector.ts      # Special events (Hunt, Escape, Flock Protection, Nest Rescue, Cave, Boss)
│   ├── ProgressionManager.ts     # Unlocks, upgrades, missions, daily/weekly challenges, achievements, encyclopedia
│   ├── SettingsManager.ts        # Graphics, gameplay, controls, audio, accessibility profiles
│   └── SaveManager.ts            # Versioned persistence (localStorage + Kotlin native bridge hook)
├── audio/
│   └── AudioManager.ts           # 100% procedural Web Audio API synth (flaps, wind, calls, warnings, biome music)
├── engine/                       # Three.js WebGL2 rendering layer (decoupled from core simulation)
│   ├── TextureAtlas.ts           # Procedural CanvasTexture / DataTexture PBR maps (SRGBColorSpace + anisotropy)
│   ├── BirdMeshBuilder.ts        # 6 articulated multi-part 3D bird species (wings, feathers, tail, head, accessories)
│   ├── PredatorMeshBuilder.ts    # Distinct 3D models & telegraph visuals for 6 predators + 3 elite bosses
│   ├── TerrainRenderer.ts        # Smooth chunk BufferGeometry, vertex colors, water, InstancedMesh flora/rocks
│   ├── SkyAndWeatherRenderer.ts  # Dynamic sun, day/night cycle, clouds, rain, snow, sandstorm, particles
│   ├── VFXPool.ts                # Object-pooled particles for abilities, trails, dodges, and impacts
│   └── SkyboundEngine.ts         # Orchestrates renderer, RoomEnvironment IBL, camera damping, fixed-cap delta loop
├── platform/
│   └── AndroidBridge.ts          # Kotlin/WebView JavascriptInterface adapter (haptics, lifecycle, native saves)
└── ui/                           # Semantic DOM overlays & full game screens (no backdrop-blur over WebGL)
    ├── TitleOverlay.tsx          # Live 3D background title screen & mode launch
    ├── GameplayHUD.tsx           # Unobstructed HUD (<15% footprint), predator warnings, touch controls, abilities
    ├── SanctuaryMenus.tsx        # All 17 screens: Sanctuary, Customize, Workshop, Lab, Map, Gallery, Encyclopedia, etc.
    └── PauseAndResults.tsx       # Pause modal, Results breakdown, Settings drawer
```

---

## 4. Identified Performance Bottlenecks & Mitigations

1. **Chunk Mesh Allocation Spikes**: Reuse `Float32Array` vertex buffers and cap chunk builds to at most 1–2 chunks per frame so frame time stays under `16.67ms`.
2. **Draw Call Explosion from Foliage & Rocks**: Batch trees, cacti, crystals, rocks, and arches into per-chunk `InstancedMesh` groups with `computeBoundingSphere()` and per-instance color/scale variation.
3. **GC Pressure in 60fps Loop**: Pre-allocate module-scope scratch `THREE.Vector3`, `THREE.Quaternion`, `THREE.Matrix4`, and `THREE.Color` instances; pool all projectiles and VFX particles.
4. **Software WebGL / Low-End Mobile GPUs**: Probe `WEBGL_debug_renderer_info` once at boot; apply `isSoftwareGl` guard (pixelRatio `1`, shadows disabled on SwiftShader, `afterDraw` fence pacing) and expose Graphics Quality profiles (`Low`, `Medium`, `High`, `Ultra`) in Settings.

# Wildfly — Skybound: Wild Horizons (native Android)

A native Android port of **SKYBOUND: WILD HORIZONS**, the 3D bird-flight game in
`WildHorizen/`. The game no longer runs inside a WebView: the simulation is
Kotlin, rendering is OpenGL ES 3.0, the interface is drawn on a native Canvas
overlay and all audio is synthesised at runtime.

## What is native now

| Layer | Web original | Native port |
| --- | --- | --- |
| Simulation | `src/core/*.ts` | `app/src/main/java/.../core/` (Kotlin) |
| World streaming | `ChunkManager` + `WorldGenerator` | `core/World.kt`, meshes built in `gl/TerrainRenderer.kt` |
| Rendering | Three.js / WebGL2 | `gl/*` — scene shader, sky dome, terrain chunks, articulated bird and predator rigs, particle pool |
| Interface | React overlays | `ui/GameOverlay.kt` — Canvas HUD and every menu screen |
| Audio | Web Audio API | `audio/AudioEngine.kt` — AudioTrack synthesis |
| Persistence | localStorage + JS bridge | `core/Save.kt` — SharedPreferences, JSON, versioned |
| Haptics / lifecycle | JavascriptInterface | `core/Haptics.kt`, `MainActivity` |

Everything the simulation needs is ported: the 7-biome climate blend, continuous
360° heightfield with rivers, gorges and the Sky Kingdom islands, chunk streaming
with three LOD tiers, the aerodynamic flight model (flap, glide, dive, skim,
airbrake, landing), stamina/health/shield, 5 defensive and 6 offensive abilities,
6 predator species and 3 bosses with their state machines, dynamic encounters,
combo/evasion scoring, the Apex Surge meter, progression, missions, achievements,
leaderboard, all four game modes plus challenge courses, and the full settings set
(graphics, gameplay, controls, audio, accessibility, language).

## Build

The repository builds with Gradle on any machine with JDK 17 and the Android SDK
(platform 35):

```bash
gradle assembleDebug
# app/build/outputs/apk/debug/app-debug.apk
```

CI does the same on every push to `main` (`.github/workflows/android.yml`) and
uploads `wildfly-debug-apk` when the build succeeds.

## Controls

- **Drag horizontally** anywhere on the screen to steer (full 360° heading).
- **Tap** to flap, **hold** to keep lifting, **release** to glide.
- **Swipe left/right** for a dodge, **swipe down/up** for a dive or climb burst,
  **double-tap** for a barrel roll.
- **BRAKE** flares the wings, slowing to ~14 m/s so you can land on plateaus.
- The two round buttons fire your defensive and offensive abilities; **APEX**
  unleashes the surge once the meter is full.
- **|>|** pauses; pause and results screens keep the HUD readable underneath.

## Layout

```
app/src/main/java/com/skybound/wildhorizons/
├── MainActivity.kt        Activity, GL surface, touch gestures
├── core/                  portable simulation (catalog, world, flight, combat, saves)
├── gl/                    OpenGL ES 3 renderer (sky, terrain, actors, particles)
├── ui/GameOverlay.kt      Canvas HUD and menu screens
└── audio/AudioEngine.kt   procedural synthesis
WildHorizen/               original web project, kept for reference
```

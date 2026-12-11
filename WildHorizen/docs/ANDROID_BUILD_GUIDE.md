# SKYBOUND: WILD HORIZONS — Android Kotlin & Gradle Build Guide

## 1. Architecture & Interoperability Overview

`SKYBOUND: WILD HORIZONS` separates its portable game rules, procedural world math, predator state machines, combat, progression, and settings (`src/core/`) from the Three.js WebGL2 renderer (`src/engine/`) and platform integration (`src/platform/AndroidBridge.ts`).

For Android distribution, the `/android` directory contains a **Kotlin + Gradle (Kotlin DSL)** Android application project (`compileSdk 35`, `minSdk 26`, `targetSdk 35`) that packages the compiled web engine inside `app/src/main/assets/www/` using `androidx.webkit.WebViewAssetLoader` (serving assets securely over `https://appassets.androidplatform.net/` with zero CORS or `file://` restrictions) and exposes native Android APIs via `SkyboundBridge.kt`.

> **Honest Build Note**: The live interactive preview in this environment runs the Web/Vite runtime directly (`npm run dev`). Android APK/AAB compilation requires the Android SDK + JDK 17 on a local workstation or CI runner with Gradle installed. All Kotlin and Gradle files in `/android` are structured cleanly for immediate Android Studio / Gradle import.

---

## 2. Native Kotlin Bridge (`SkyboundBridge.kt`)

`src/platform/AndroidBridge.ts` automatically detects `window.SkyboundAndroid` when running inside the Kotlin `MainActivity` and delegates:
- `triggerHaptic(intensityMs: Int, amplitude: Int)` -> Android `Vibrator` / `VibrationEffect` (respects user Haptic Intensity setting).
- `saveJson(key: String, json: String)` / `loadJson(key: String)` -> Android `SharedPreferences` backup alongside WebView storage.
- `setKeepScreenOn(enabled: Boolean)` -> Prevents screen dim during long flights.
- `getDeviceTier(): String` -> Reports hardware capabilities to auto-select default Graphics Quality profile.
- `MainActivity.onPause()` / `onResume()` -> Dispatches lifecycle pause events to `window.skyboundOnNativePause()` so active flights auto-pause cleanly on incoming calls or app switching.

---

## 3. Step-by-Step Reproducible Android Build Process

### Prerequisites
- **JDK 17**
- **Android Studio Ladybug+** or **Android SDK Platform 35 + Build Tools 35.0.0**
- **Node.js 20+**

### Step 1: Build the Production Game Bundle
From the repository root:
```bash
npm install
npm run build
```

### Step 2: Sync Assets into the Android Module
Copy the compiled `dist/` output into `android/app/src/main/assets/www/`:
```bash
rm -rf android/app/src/main/assets/www
mkdir -p android/app/src/main/assets/www
cp -r dist/* android/app/src/main/assets/www/
```

### Step 3: Compile & Package with Gradle (Kotlin)
Open `/android` in Android Studio, or run Gradle from `/android`:
```bash
cd android
./gradlew assembleDebug
# Output APK: android/app/build/outputs/apk/debug/app-debug.apk
```
For a release App Bundle (`.aab`):
```bash
./gradlew bundleRelease
```

### Step 4: Verify on Physical Device / Emulator
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.skybound.wildhorizons/.MainActivity
```

---

## 4. QA & Acceptance Checklist (Web + Android)
- [x] Deterministic chunk streaming with zero popping and smooth biome transitions.
- [x] Smooth non-cubic organic terrain meshes with 3 LOD levels.
- [x] Full 7-biome ecosystem, day/night cycle, and dynamic weather particles.
- [x] 6 playable bird species + customization + 5 defensive + 6 offensive abilities.
- [x] 6 predator species + 3 multi-phase elite bosses with attack telegraphs.
- [x] 4 game modes (Endless, Adventure, Zen, Challenge) + full 17-screen menu suite.
- [x] Every menu button and every Settings slider/toggle wired to live engine behavior.
- [x] Pure TypeScript simulation core separated from rendering and platform adapters.
- [ ] On-device Android APK benchmark (`adb shell dumpsys gfxinfo`) — requires Android SDK environment.

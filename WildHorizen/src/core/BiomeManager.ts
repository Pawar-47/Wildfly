import { BIOME_CATALOG, BiomeConfig, BiomeId, WeatherType } from './types';
import { clamp, lerp, lerpHexColor, smoothstep } from './noise';

export interface BiomeBlend {
  primary: BiomeConfig;
  secondary: BiomeConfig;
  blendFactor: number; // 0 = 100% primary, 1 = 100% secondary
  skyTopHex: number;
  skyHorizonHex: number;
  fogHex: number;
  fogDensity: number;
  sunHex: number;
  groundPrimaryHex: number;
  groundSecondaryHex: number;
  rockHex: number;
  foliageHex: number;
  waterHex: number;
  terrainAmplitude: number;
  terrainFrequency: number;
  ridgeSharpness: number;
  waterLevel: number;
  hasWater: boolean;
}

export interface DayNightState {
  phase: number;
  label: string;
  sunElevationRad: number;
  sunAzimuthRad: number;
  ambientMultiplier: number;
  skyTintHex: number;
  isNight: boolean;
}

const BIOME_SPAN_METERS = 720;
const TRANSITION_METERS = 180;

export class BiomeManager {
  private pinnedBiomeId: BiomeId | null = null;
  private weatherTimer = 0;
  private currentWeather: WeatherType = 'clear';
  private dayTimeSeconds = 52;
  private readonly dayCycleDuration = 210;

  public setPinnedBiome(biomeId: BiomeId | null): void {
    this.pinnedBiomeId = biomeId;
  }

  public reset(pinnedBiomeId: BiomeId | null = null): void {
    this.pinnedBiomeId = pinnedBiomeId;
    this.weatherTimer = 18;
    this.currentWeather = 'clear';
    this.dayTimeSeconds = 52;
  }

  public update(dt: number, distanceMeters: number): { weather: WeatherType; dayNight: DayNightState } {
    this.dayTimeSeconds = (this.dayTimeSeconds + dt) % this.dayCycleDuration;
    this.weatherTimer -= dt;

    if (this.weatherTimer <= 0) {
      const blend = this.sampleBiomeAtDistance(distanceMeters);
      const pool = blend.primary.weatherPool;
      const idx = Math.floor(((distanceMeters * 0.13 + this.dayTimeSeconds) % 1) * pool.length);
      this.currentWeather = pool[Math.abs(idx) % pool.length] ?? 'clear';
      this.weatherTimer = 24 + ((distanceMeters * 7) % 16);
    }

    return {
      weather: this.currentWeather,
      dayNight: this.getDayNightState(),
    };
  }

  public getCurrentWeather(): WeatherType {
    return this.currentWeather;
  }

  public getDayNightState(): DayNightState {
    const phase = this.dayTimeSeconds / this.dayCycleDuration;
    const sunElevationRad = Math.sin(phase * Math.PI * 2) * 1.15;
    const sunAzimuthRad = phase * Math.PI * 2 * 0.5 + 0.6;
    const daylight = clamp((Math.sin(phase * Math.PI * 2) + 0.35) / 1.35, 0.2, 1.0);

    let label = 'High Noon';
    let skyTintHex = 0xffffff;
    if (phase < 0.12 || phase > 0.92) {
      label = 'Sunrise';
      skyTintHex = 0xffc89a;
    } else if (phase < 0.38) {
      label = 'Daylight';
      skyTintHex = 0xffffff;
    } else if (phase < 0.55) {
      label = 'Golden Sunset';
      skyTintHex = 0xff9f75;
    } else if (phase < 0.85) {
      label = 'Starlit Night';
      skyTintHex = 0x5c72a8;
    } else {
      label = 'First Light';
      skyTintHex = 0xd8a8c8;
    }

    return {
      phase,
      label,
      sunElevationRad,
      sunAzimuthRad,
      ambientMultiplier: daylight,
      skyTintHex,
      isNight: phase >= 0.58 && phase <= 0.88,
    };
  }

  public getBiomeById(id: BiomeId): BiomeConfig {
    return BIOME_CATALOG.find((b) => b.id === id) ?? BIOME_CATALOG[0];
  }

  public sampleBiomeAtZ(worldZ: number): BiomeBlend {
    return this.sampleBiomeAtXZ(0, worldZ);
  }

  // True 2D spatial climate biome sampling across an open 360-degree continent
  public sampleBiomeAtXZ(worldX: number, worldZ: number): BiomeBlend {
    if (this.pinnedBiomeId) {
      return this.makeSingleBlend(this.getBiomeById(this.pinnedBiomeId));
    }
    const radial = Math.hypot(worldX, worldZ);
    const climateWarp =
      Math.sin(worldX * 0.0022 + 0.4) * 165 + Math.cos(worldZ * 0.0019 - 0.7) * 135;
    const effectiveDist = Math.max(0, radial + Math.max(-radial * 0.35, climateWarp));
    return this.sampleBiomeAtDistance(effectiveDist);
  }

  public sampleBiomeAtDistance(distanceMeters: number): BiomeBlend {
    if (this.pinnedBiomeId) {
      return this.makeSingleBlend(this.getBiomeById(this.pinnedBiomeId));
    }

    const totalBiomes = BIOME_CATALOG.length;
    const rawSegment = Math.max(0, distanceMeters) / BIOME_SPAN_METERS;
    const indexA = Math.floor(rawSegment) % totalBiomes;
    const indexB = (indexA + 1) % totalBiomes;
    const withinSegment = distanceMeters % BIOME_SPAN_METERS;
    const transitionStart = BIOME_SPAN_METERS - TRANSITION_METERS;
    const t =
      withinSegment > transitionStart
        ? smoothstep(transitionStart, BIOME_SPAN_METERS, withinSegment)
        : 0;

    const a = BIOME_CATALOG[indexA];
    const b = BIOME_CATALOG[indexB];

    return {
      primary: a,
      secondary: b,
      blendFactor: t,
      skyTopHex: lerpHexColor(a.skyTopHex, b.skyTopHex, t),
      skyHorizonHex: lerpHexColor(a.skyHorizonHex, b.skyHorizonHex, t),
      fogHex: lerpHexColor(a.fogHex, b.fogHex, t),
      fogDensity: lerp(a.fogDensity, b.fogDensity, t),
      sunHex: lerpHexColor(a.sunHex, b.sunHex, t),
      groundPrimaryHex: lerpHexColor(a.groundPrimaryHex, b.groundPrimaryHex, t),
      groundSecondaryHex: lerpHexColor(a.groundSecondaryHex, b.groundSecondaryHex, t),
      rockHex: lerpHexColor(a.rockHex, b.rockHex, t),
      foliageHex: lerpHexColor(a.foliageHex, b.foliageHex, t),
      waterHex: lerpHexColor(a.waterHex, b.waterHex, t),
      terrainAmplitude: lerp(a.terrainAmplitude, b.terrainAmplitude, t),
      terrainFrequency: lerp(a.terrainFrequency, b.terrainFrequency, t),
      ridgeSharpness: lerp(a.ridgeSharpness, b.ridgeSharpness, t),
      waterLevel: lerp(a.waterLevel, b.waterLevel, t),
      hasWater: t < 0.5 ? a.hasWater : b.hasWater,
    };
  }

  public getProgressInCurrentBiome(distanceMeters: number): number {
    if (this.pinnedBiomeId) return 1;
    return (distanceMeters % BIOME_SPAN_METERS) / BIOME_SPAN_METERS;
  }

  private makeSingleBlend(b: BiomeConfig): BiomeBlend {
    return {
      primary: b,
      secondary: b,
      blendFactor: 0,
      skyTopHex: b.skyTopHex,
      skyHorizonHex: b.skyHorizonHex,
      fogHex: b.fogHex,
      fogDensity: b.fogDensity,
      sunHex: b.sunHex,
      groundPrimaryHex: b.groundPrimaryHex,
      groundSecondaryHex: b.groundSecondaryHex,
      rockHex: b.rockHex,
      foliageHex: b.foliageHex,
      waterHex: b.waterHex,
      terrainAmplitude: b.terrainAmplitude,
      terrainFrequency: b.terrainFrequency,
      ridgeSharpness: b.ridgeSharpness,
      waterLevel: b.waterLevel,
      hasWater: b.hasWater,
    };
  }
}

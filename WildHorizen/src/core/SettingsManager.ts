import { AppLanguage, GameSettings, GraphicsQuality } from './types';

export function createDefaultSettings(): GameSettings {
  return {
    graphics: {
      quality: 'high',
      resolutionScale: 1.0,
      viewDistance: 4,
      shadowQuality: 'soft',
      vegetationDensity: 0.9,
      effectsQuality: 'high',
      antiAliasing: true,
      ambientOcclusion: true,
      motionBlur: false,
      fpsLimit: 60,
    },
    gameplay: {
      difficulty: 'balanced',
      flightSensitivity: 1.0,
      cameraSensitivity: 1.0,
      autoLevelAssist: true,
      aimAssist: true,
      predatorWarnings: true,
      tutorialHints: true,
    },
    controls: {
      leftHanded: false,
      buttonSize: 1.0,
      buttonVerticalOffset: 0,
      swipeSensitivity: 1.0,
      hapticIntensity: 0.7,
    },
    audio: {
      master: 0.85,
      music: 0.65,
      environment: 0.75,
      bird: 0.85,
      predator: 0.9,
      ui: 0.7,
      muted: false,
    },
    accessibility: {
      colorblindIndicators: false,
      textScale: 1.0,
      reducedMotion: false,
      cameraShake: true,
      visualAudioWarnings: false,
      simplifiedControls: false,
    },
    language: 'en',
  };
}

export function applyGraphicsPreset(
  settings: GameSettings,
  quality: GraphicsQuality
): GameSettings {
  const next = { ...settings, graphics: { ...settings.graphics, quality } };
  if (quality === 'low') {
    next.graphics.resolutionScale = 0.75;
    next.graphics.viewDistance = 2;
    next.graphics.shadowQuality = 'off';
    next.graphics.vegetationDensity = 0.45;
    next.graphics.effectsQuality = 'low';
    next.graphics.antiAliasing = false;
    next.graphics.ambientOcclusion = false;
    next.graphics.motionBlur = false;
    next.graphics.fpsLimit = 30;
  } else if (quality === 'medium') {
    next.graphics.resolutionScale = 0.85;
    next.graphics.viewDistance = 3;
    next.graphics.shadowQuality = 'soft';
    next.graphics.vegetationDensity = 0.7;
    next.graphics.effectsQuality = 'medium';
    next.graphics.antiAliasing = true;
    next.graphics.ambientOcclusion = false;
    next.graphics.motionBlur = false;
    next.graphics.fpsLimit = 60;
  } else if (quality === 'high') {
    next.graphics.resolutionScale = 1.0;
    next.graphics.viewDistance = 4;
    next.graphics.shadowQuality = 'soft';
    next.graphics.vegetationDensity = 0.9;
    next.graphics.effectsQuality = 'high';
    next.graphics.antiAliasing = true;
    next.graphics.ambientOcclusion = true;
    next.graphics.motionBlur = false;
    next.graphics.fpsLimit = 60;
  } else {
    next.graphics.resolutionScale = 1.0;
    next.graphics.viewDistance = 5;
    next.graphics.shadowQuality = 'high';
    next.graphics.vegetationDensity = 1.0;
    next.graphics.effectsQuality = 'high';
    next.graphics.antiAliasing = true;
    next.graphics.ambientOcclusion = true;
    next.graphics.motionBlur = true;
    next.graphics.fpsLimit = 120;
  }
  return next;
}

const TRANSLATIONS: Record<
  AppLanguage,
  {
    takeFlight: string;
    sanctuary: string;
    worldMap: string;
    missions: string;
    settings: string;
    pause: string;
    resume: string;
    restart: string;
    mainMenu: string;
  }
> = {
  en: {
    takeFlight: 'Take Flight',
    sanctuary: 'Bird Sanctuary',
    worldMap: 'World Map',
    missions: 'Missions & Rewards',
    settings: 'Settings',
    pause: 'Flight Paused',
    resume: 'Resume Flight',
    restart: 'Fly Again',
    mainMenu: 'Return to Roost',
  },
  es: {
    takeFlight: 'Volar Ahora',
    sanctuary: 'Santuario de Aves',
    worldMap: 'Mapa del Mundo',
    missions: 'Misiones y Premios',
    settings: 'Ajustes',
    pause: 'Vuelo en Pausa',
    resume: 'Reanudar Vuelo',
    restart: 'Volar de Nuevo',
    mainMenu: 'Menú Principal',
  },
  fr: {
    takeFlight: 'Prendre son Envol',
    sanctuary: 'Sanctuaire',
    worldMap: 'Carte du Monde',
    missions: 'Missions',
    settings: 'Paramètres',
    pause: 'Vol en Pause',
    resume: 'Reprendre',
    restart: 'Rejouer',
    mainMenu: 'Menu Principal',
  },
  ja: {
    takeFlight: '大空へ飛び立つ',
    sanctuary: 'バードサンクチュアリ',
    worldMap: 'ワールドマップ',
    missions: 'ミッションと報酬',
    settings: '設定',
    pause: '一時停止',
    resume: '飛行を再開',
    restart: 'もう一度飛ぶ',
    mainMenu: 'タイトルへ戻る',
  },
};

export function getLabels(lang: AppLanguage) {
  return TRANSLATIONS[lang] ?? TRANSLATIONS.en;
}

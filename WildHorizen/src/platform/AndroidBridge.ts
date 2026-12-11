// Kotlin WebView JavascriptInterface Adapter with safe Web fallbacks

interface AndroidNativeBridge {
  triggerHaptic?: (durationMs: number, amplitude: number) => void;
  saveJson?: (key: string, json: string) => void;
  loadJson?: (key: string) => string | null;
  setKeepScreenOn?: (enabled: boolean) => void;
  getDeviceTier?: () => string;
}

declare global {
  interface Window {
    SkyboundAndroid?: AndroidNativeBridge;
    skyboundOnNativePause?: () => void;
  }
}

export const AndroidBridge = {
  isNativeAndroid(): boolean {
    return typeof window !== 'undefined' && Boolean(window.SkyboundAndroid);
  },

  haptic(durationMs: number, intensity = 0.7): void {
    if (intensity <= 0.02 || typeof window === 'undefined') return;
    try {
      if (window.SkyboundAndroid?.triggerHaptic) {
        const amp = Math.max(1, Math.min(255, Math.round(intensity * 255)));
        window.SkyboundAndroid.triggerHaptic(durationMs, amp);
        return;
      }
      if (typeof navigator !== 'undefined' && 'vibrate' in navigator) {
        navigator.vibrate(Math.max(8, Math.round(durationMs * intensity)));
      }
    } catch {
      // Ignore unsupported vibration context
    }
  },

  setKeepScreenOn(enabled: boolean): void {
    try {
      window.SkyboundAndroid?.setKeepScreenOn?.(enabled);
    } catch {
      // No-op on web
    }
  },

  savePersistent(key: string, payload: string): void {
    try {
      window.localStorage.setItem(key, payload);
    } catch {
      // Storage quota guard
    }
    try {
      window.SkyboundAndroid?.saveJson?.(key, payload);
    } catch {
      // Native bridge optional
    }
  },

  loadPersistent(key: string): string | null {
    try {
      const nativeData = window.SkyboundAndroid?.loadJson?.(key);
      if (nativeData && nativeData.length > 2) return nativeData;
    } catch {
      // Fallback to localStorage
    }
    try {
      return window.localStorage.getItem(key);
    } catch {
      return null;
    }
  },
};

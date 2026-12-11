import React, { useState } from 'react';
import { Download, RotateCcw, ShieldCheck } from 'lucide-react';
import { AppLanguage, GameSettings, GraphicsQuality, SaveData } from '../core/types';
import { applyGraphicsPreset } from '../core/SettingsManager';
import { SaveManager } from '../core/SaveManager';

interface SettingsPanelProps {
  save: SaveData;
  onUpdateSettings: (next: GameSettings) => void;
  onResetProgress: () => void;
}

type SettingsTab = 'graphics' | 'gameplay' | 'controls' | 'audio' | 'accessibility' | 'system';

export const SettingsPanel: React.FC<SettingsPanelProps> = ({
  save,
  onUpdateSettings,
  onResetProgress,
}) => {
  const [tab, setTab] = useState<SettingsTab>('graphics');
  const [confirmReset, setConfirmReset] = useState(false);
  const [exportSuccess, setExportSuccess] = useState(false);
  const s = save.settings;

  const setGraphics = (patch: Partial<GameSettings['graphics']>) =>
    onUpdateSettings({ ...s, graphics: { ...s.graphics, ...patch } });
  const setGameplay = (patch: Partial<GameSettings['gameplay']>) =>
    onUpdateSettings({ ...s, gameplay: { ...s.gameplay, ...patch } });
  const setControls = (patch: Partial<GameSettings['controls']>) =>
    onUpdateSettings({ ...s, controls: { ...s.controls, ...patch } });
  const setAudio = (patch: Partial<GameSettings['audio']>) =>
    onUpdateSettings({ ...s, audio: { ...s.audio, ...patch } });
  const setAccess = (patch: Partial<GameSettings['accessibility']>) =>
    onUpdateSettings({ ...s, accessibility: { ...s.accessibility, ...patch } });

  const handleExport = () => {
    const json = SaveManager.exportJson(save);
    const blob = new Blob([json], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'skybound_wild_horizons_save.json';
    a.click();
    URL.revokeObjectURL(url);
    setExportSuccess(true);
    setTimeout(() => setExportSuccess(false), 2500);
  };

  return (
    <div className="flex flex-col gap-5">
      <div className="flex flex-wrap gap-1.5 rounded-xl bg-slate-950/70 p-1.5 border border-white/10">
        {(
          [
            ['graphics', 'Graphics'],
            ['gameplay', 'Gameplay'],
            ['controls', 'Controls'],
            ['audio', 'Audio'],
            ['accessibility', 'Accessibility'],
            ['system', 'Save & Language'],
          ] as const
        ).map(([id, label]) => (
          <button
            key={id}
            onClick={() => setTab(id)}
            className={`rounded-lg px-3.5 py-2 text-xs font-semibold transition-colors whitespace-nowrap ${
              tab === id
                ? 'bg-amber-500 text-slate-950'
                : 'text-slate-300 hover:bg-white/10 hover:text-white'
            }`}
          >
            {label}
          </button>
        ))}
      </div>

      {tab === 'graphics' && (
        <div className="grid gap-4 md:grid-cols-2">
          <div className="rounded-xl border border-white/10 bg-slate-950/50 p-4">
            <label className="text-xs font-semibold text-slate-300">Quality Preset</label>
            <div className="mt-2 grid grid-cols-4 gap-1.5">
              {(['low', 'medium', 'high', 'ultra'] as GraphicsQuality[]).map((q) => (
                <button
                  key={q}
                  onClick={() => onUpdateSettings(applyGraphicsPreset(s, q))}
                  className={`rounded-lg py-2 text-xs font-bold capitalize ${
                    s.graphics.quality === q
                      ? 'bg-sky-500 text-slate-950'
                      : 'bg-slate-800 text-slate-300 hover:bg-slate-700'
                  }`}
                >
                  {q}
                </button>
              ))}
            </div>
          </div>

          <SliderRow
            label="Resolution Scale"
            valueText={`${Math.round(s.graphics.resolutionScale * 100)}%`}
            min={0.65}
            max={1}
            step={0.05}
            value={s.graphics.resolutionScale}
            onChange={(v) => setGraphics({ resolutionScale: v })}
          />

          <SliderRow
            label="Chunk View Distance"
            valueText={`${s.graphics.viewDistance} chunks`}
            min={2}
            max={5}
            step={1}
            value={s.graphics.viewDistance}
            onChange={(v) => setGraphics({ viewDistance: v })}
          />

          <SliderRow
            label="Vegetation Density"
            valueText={`${Math.round(s.graphics.vegetationDensity * 100)}%`}
            min={0.3}
            max={1}
            step={0.1}
            value={s.graphics.vegetationDensity}
            onChange={(v) => setGraphics({ vegetationDensity: v })}
          />

          <div className="rounded-xl border border-white/10 bg-slate-950/50 p-4">
            <label className="text-xs font-semibold text-slate-300">Shadow Quality</label>
            <div className="mt-2 grid grid-cols-3 gap-1.5">
              {(['off', 'soft', 'high'] as const).map((sq) => (
                <button
                  key={sq}
                  onClick={() => setGraphics({ shadowQuality: sq })}
                  className={`rounded-lg py-2 text-xs font-bold capitalize ${
                    s.graphics.shadowQuality === sq
                      ? 'bg-sky-500 text-slate-950'
                      : 'bg-slate-800 text-slate-300'
                  }`}
                >
                  {sq}
                </button>
              ))}
            </div>
          </div>

          <div className="rounded-xl border border-white/10 bg-slate-950/50 p-4">
            <label className="text-xs font-semibold text-slate-300">Effects & Frame Cap</label>
            <div className="mt-2 flex items-center gap-2">
              {(['low', 'medium', 'high'] as const).map((eq) => (
                <button
                  key={eq}
                  onClick={() => setGraphics({ effectsQuality: eq })}
                  className={`flex-1 rounded-lg py-1.5 text-xs font-bold capitalize ${
                    s.graphics.effectsQuality === eq ? 'bg-amber-500 text-slate-950' : 'bg-slate-800 text-slate-300'
                  }`}
                >
                  {eq}
                </button>
              ))}
              {([30, 60, 120] as const).map((fps) => (
                <button
                  key={fps}
                  onClick={() => setGraphics({ fpsLimit: fps })}
                  className={`rounded-lg px-2.5 py-1.5 font-mono-tabular text-xs font-bold ${
                    s.graphics.fpsLimit === fps ? 'bg-sky-500 text-slate-950' : 'bg-slate-800 text-slate-300'
                  }`}
                >
                  {fps}
                </button>
              ))}
            </div>
          </div>

          <ToggleRow
            label="Anti-Aliasing"
            checked={s.graphics.antiAliasing}
            onChange={(v) => setGraphics({ antiAliasing: v })}
          />
          <ToggleRow
            label="Ambient Occlusion & Motion Blur"
            checked={s.graphics.ambientOcclusion || s.graphics.motionBlur}
            onChange={(v) => setGraphics({ ambientOcclusion: v, motionBlur: v })}
          />
        </div>
      )}

      {tab === 'gameplay' && (
        <div className="grid gap-4 md:grid-cols-2">
          <div className="rounded-xl border border-white/10 bg-slate-950/50 p-4">
            <label className="text-xs font-semibold text-slate-300">Predator Difficulty</label>
            <div className="mt-2 grid grid-cols-3 gap-1.5">
              {(['casual', 'balanced', 'fierce'] as const).map((d) => (
                <button
                  key={d}
                  onClick={() => setGameplay({ difficulty: d })}
                  className={`rounded-lg py-2 text-xs font-bold capitalize ${
                    s.gameplay.difficulty === d ? 'bg-amber-500 text-slate-950' : 'bg-slate-800 text-slate-300'
                  }`}
                >
                  {d}
                </button>
              ))}
            </div>
          </div>

          <SliderRow
            label="Flight Sensitivity"
            valueText={`${s.gameplay.flightSensitivity.toFixed(2)}x`}
            min={0.5}
            max={2}
            step={0.1}
            value={s.gameplay.flightSensitivity}
            onChange={(v) => setGameplay({ flightSensitivity: v })}
          />

          <SliderRow
            label="Camera Sensitivity"
            valueText={`${s.gameplay.cameraSensitivity.toFixed(2)}x`}
            min={0.5}
            max={2}
            step={0.1}
            value={s.gameplay.cameraSensitivity}
            onChange={(v) => setGameplay({ cameraSensitivity: v })}
          />

          <ToggleRow
            label="Auto-Level Flight Assist"
            checked={s.gameplay.autoLevelAssist}
            onChange={(v) => setGameplay({ autoLevelAssist: v })}
          />
          <ToggleRow
            label="Ability Aim Assist"
            checked={s.gameplay.aimAssist}
            onChange={(v) => setGameplay({ aimAssist: v })}
          />
          <ToggleRow
            label="Predator Warning Indicators"
            checked={s.gameplay.predatorWarnings}
            onChange={(v) => setGameplay({ predatorWarnings: v })}
          />
          <ToggleRow
            label="Tutorial & Encounter Hints"
            checked={s.gameplay.tutorialHints}
            onChange={(v) => setGameplay({ tutorialHints: v })}
          />
        </div>
      )}

      {tab === 'controls' && (
        <div className="grid gap-4 md:grid-cols-2">
          <ToggleRow
            label="Left-Handed HUD Layout"
            checked={s.controls.leftHanded}
            onChange={(v) => setControls({ leftHanded: v })}
          />
          <SliderRow
            label="HUD Button Scale"
            valueText={`${Math.round(s.controls.buttonSize * 100)}%`}
            min={0.8}
            max={1.3}
            step={0.05}
            value={s.controls.buttonSize}
            onChange={(v) => setControls({ buttonSize: v })}
          />
          <SliderRow
            label="Button Vertical Position"
            valueText={`+${s.controls.buttonVerticalOffset}px`}
            min={0}
            max={48}
            step={4}
            value={s.controls.buttonVerticalOffset}
            onChange={(v) => setControls({ buttonVerticalOffset: v })}
          />
          <SliderRow
            label="Touch Swipe Sensitivity"
            valueText={`${s.controls.swipeSensitivity.toFixed(2)}x`}
            min={0.5}
            max={2}
            step={0.1}
            value={s.controls.swipeSensitivity}
            onChange={(v) => setControls({ swipeSensitivity: v })}
          />
          <SliderRow
            label="Haptic Feedback Intensity"
            valueText={`${Math.round(s.controls.hapticIntensity * 100)}%`}
            min={0}
            max={1}
            step={0.1}
            value={s.controls.hapticIntensity}
            onChange={(v) => setControls({ hapticIntensity: v })}
          />
        </div>
      )}

      {tab === 'audio' && (
        <div className="grid gap-4 md:grid-cols-2">
          <ToggleRow
            label="Mute All Audio"
            checked={s.audio.muted}
            onChange={(v) => setAudio({ muted: v })}
          />
          <SliderRow
            label="Master Volume"
            valueText={`${Math.round(s.audio.master * 100)}%`}
            min={0}
            max={1}
            step={0.05}
            value={s.audio.master}
            onChange={(v) => setAudio({ master: v })}
          />
          <SliderRow
            label="Biome Music"
            valueText={`${Math.round(s.audio.music * 100)}%`}
            min={0}
            max={1}
            step={0.05}
            value={s.audio.music}
            onChange={(v) => setAudio({ music: v })}
          />
          <SliderRow
            label="Wind & Environment"
            valueText={`${Math.round(s.audio.environment * 100)}%`}
            min={0}
            max={1}
            step={0.05}
            value={s.audio.environment}
            onChange={(v) => setAudio({ environment: v })}
          />
          <SliderRow
            label="Bird Flaps & Calls"
            valueText={`${Math.round(s.audio.bird * 100)}%`}
            min={0}
            max={1}
            step={0.05}
            value={s.audio.bird}
            onChange={(v) => setAudio({ bird: v })}
          />
          <SliderRow
            label="Predator & UI Effects"
            valueText={`${Math.round(s.audio.predator * 100)}%`}
            min={0}
            max={1}
            step={0.05}
            value={s.audio.predator}
            onChange={(v) => setAudio({ predator: v, ui: v })}
          />
        </div>
      )}

      {tab === 'accessibility' && (
        <div className="grid gap-4 md:grid-cols-2">
          <ToggleRow
            label="Colorblind-Friendly Warning Colors"
            checked={s.accessibility.colorblindIndicators}
            onChange={(v) => setAccess({ colorblindIndicators: v })}
          />
          <ToggleRow
            label="Visual Alternatives to Audio Cues"
            checked={s.accessibility.visualAudioWarnings}
            onChange={(v) => setAccess({ visualAudioWarnings: v })}
          />
          <ToggleRow
            label="Reduced Motion & Hitstop"
            checked={s.accessibility.reducedMotion}
            onChange={(v) => setAccess({ reducedMotion: v })}
          />
          <ToggleRow
            label="Camera Shake"
            checked={s.accessibility.cameraShake}
            onChange={(v) => setAccess({ cameraShake: v })}
          />
          <ToggleRow
            label="Simplified Flight Controls"
            checked={s.accessibility.simplifiedControls}
            onChange={(v) => setAccess({ simplifiedControls: v })}
          />
          <SliderRow
            label="HUD Text Size"
            valueText={`${Math.round(s.accessibility.textScale * 100)}%`}
            min={0.9}
            max={1.25}
            step={0.05}
            value={s.accessibility.textScale}
            onChange={(v) => setAccess({ textScale: v })}
          />
        </div>
      )}

      {tab === 'system' && (
        <div className="grid gap-4 md:grid-cols-2">
          <div className="rounded-xl border border-white/10 bg-slate-950/50 p-4">
            <label className="text-xs font-semibold text-slate-300">Display Language</label>
            <div className="mt-2 grid grid-cols-4 gap-1.5">
              {(
                [
                  ['en', 'English'],
                  ['es', 'Español'],
                  ['fr', 'Français'],
                  ['ja', '日本語'],
                ] as [AppLanguage, string][]
              ).map(([code, name]) => (
                <button
                  key={code}
                  onClick={() => onUpdateSettings({ ...s, language: code })}
                  className={`rounded-lg py-2 text-xs font-bold ${
                    s.language === code ? 'bg-amber-500 text-slate-950' : 'bg-slate-800 text-slate-300'
                  }`}
                >
                  {name}
                </button>
              ))}
            </div>
          </div>

          <div className="rounded-xl border border-white/10 bg-slate-950/50 p-4">
            <div className="flex items-center gap-2 text-xs font-semibold text-emerald-300">
              <ShieldCheck className="h-4 w-4" />
              <span>Privacy & Local Save Management</span>
            </div>
            <p className="mt-1.5 text-xs text-slate-400">
              All flight progress, unlocked species, and settings are stored locally on your device
              (and synchronized via Kotlin SharedPreferences on Android). Zero tracking or ads.
            </p>
            <div className="mt-3 flex flex-wrap gap-2">
              <button
                onClick={handleExport}
                className="flex items-center gap-1.5 rounded-lg bg-slate-800 px-3 py-2 text-xs font-semibold text-white hover:bg-slate-700"
              >
                <Download className="h-3.5 w-3.5" />
                <span>{exportSuccess ? 'Save Exported' : 'Export Save JSON'}</span>
              </button>

              {!confirmReset ? (
                <button
                  onClick={() => setConfirmReset(true)}
                  className="flex items-center gap-1.5 rounded-lg border border-rose-500/40 bg-rose-950/40 px-3 py-2 text-xs font-semibold text-rose-200 hover:bg-rose-950/70"
                >
                  <RotateCcw className="h-3.5 w-3.5" />
                  <span>Reset Progress</span>
                </button>
              ) : (
                <button
                  onClick={() => {
                    onResetProgress();
                    setConfirmReset(false);
                  }}
                  className="rounded-lg bg-rose-600 px-3 py-2 text-xs font-bold text-white hover:bg-rose-500"
                >
                  Confirm Full Reset
                </button>
              )}
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

const SliderRow: React.FC<{
  label: string;
  valueText: string;
  min: number;
  max: number;
  step: number;
  value: number;
  onChange: (val: number) => void;
}> = ({ label, valueText, min, max, step, value, onChange }) => (
  <div className="rounded-xl border border-white/10 bg-slate-950/50 p-4">
    <div className="flex items-center justify-between text-xs">
      <span className="font-semibold text-slate-300">{label}</span>
      <span className="font-mono-tabular font-bold text-amber-300">{valueText}</span>
    </div>
    <input
      type="range"
      min={min}
      max={max}
      step={step}
      value={value}
      onChange={(e) => onChange(parseFloat(e.target.value))}
      className="mt-2.5 w-full accent-amber-400"
    />
  </div>
);

const ToggleRow: React.FC<{
  label: string;
  checked: boolean;
  onChange: (val: boolean) => void;
}> = ({ label, checked, onChange }) => (
  <button
    onClick={() => onChange(!checked)}
    className="flex items-center justify-between rounded-xl border border-white/10 bg-slate-950/50 p-4 text-left transition-colors hover:bg-slate-900/80"
  >
    <span className="text-xs font-semibold text-slate-200">{label}</span>
    <span
      className={`rounded-md px-2.5 py-1 text-xs font-bold ${
        checked ? 'bg-emerald-500 text-slate-950' : 'bg-slate-800 text-slate-400'
      }`}
    >
      {checked ? 'ON' : 'OFF'}
    </span>
  </button>
);

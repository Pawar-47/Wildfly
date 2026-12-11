import React from 'react';
import {
  AlertTriangle,
  ArrowDownToLine,
  ArrowLeft,
  ArrowRight,
  Camera,
  ChevronLeft,
  ChevronRight,
  Feather,
  Flame,
  Navigation,
  Pause,
  RotateCw,
  Shield,
  Timer,
  Volume2,
  VolumeX,
  Wind,
  Zap,
} from 'lucide-react';
import { GameModeId, GameSettings, HUDTelemetry, SaveData } from '../core/types';

interface GameplayHUDProps {
  hud: HUDTelemetry;
  mode: GameModeId;
  save: SaveData;
  cameraViewMode: 'chase' | 'side';
  onPause: () => void;
  onToggleMute: () => void;
  onToggleCamera: () => void;
  onDefensive: () => void;
  onOffensive: () => void;
  onApexSurge: () => void;
  onDodge: (dir: 'left' | 'right' | 'roll' | 'dive' | 'climb') => void;
  onFlapHold: (holding: boolean, tap?: boolean) => void;
  onAirbrakeHold: (holding: boolean) => void;
}

const COMPASS_POINTS: { deg: number; label: string }[] = [
  { deg: 0, label: 'N' },
  { deg: 45, label: 'NE' },
  { deg: 90, label: 'E' },
  { deg: 135, label: 'SE' },
  { deg: 180, label: 'S' },
  { deg: 225, label: 'SW' },
  { deg: 270, label: 'W' },
  { deg: 315, label: 'NW' },
];

function wrapAngleDelta(targetDeg: number, headingDeg: number): number {
  return ((targetDeg - headingDeg + 540) % 360) - 180;
}

export const GameplayHUD: React.FC<GameplayHUDProps> = ({
  hud,
  mode,
  save,
  cameraViewMode,
  onPause,
  onToggleMute,
  onToggleCamera,
  onDefensive,
  onOffensive,
  onApexSurge,
  onDodge,
  onFlapHold,
  onAirbrakeHold,
}) => {
  const settings: GameSettings = save.settings;
  const hpPct = Math.max(0, Math.min(100, (hud.health / Math.max(1, hud.maxHealth)) * 100));
  const stamPct = Math.max(0, Math.min(100, (hud.stamina / Math.max(1, hud.maxStamina)) * 100));
  const shieldPct = Math.max(0, Math.min(100, (hud.shield / Math.max(1, hud.maxShield)) * 100));
  const surgePct = Math.max(0, Math.min(100, hud.surgeCharge));
  const surgeReady = surgePct >= 100 && mode !== 'zen';

  const flownKm = (hud.distance / 1000).toFixed(2);
  const finishKm = (hud.finishDistanceMeters / 1000).toFixed(1);
  const distToGoalKm = (hud.distanceToFinishMeters / 1000).toFixed(2);
  const finishDelta = wrapAngleDelta(hud.finishBearingDeg, hud.headingDeg);
  const finishMarkerPct = Math.max(4, Math.min(96, 50 + (finishDelta / 90) * 46));

  const leftHanded = settings.controls.leftHanded;
  const btnScale = settings.controls.buttonSize;
  const bottomOffset = 16 + settings.controls.buttonVerticalOffset;
  const textScale = settings.accessibility.textScale;

  const warningColor = settings.accessibility.colorblindIndicators
    ? 'border-amber-400 bg-[#1a1306]/90 text-amber-200'
    : 'border-rose-500 bg-[#1e0a10]/90 text-rose-100';

  return (
    <div
      className="pointer-events-none absolute inset-0 z-10 flex flex-col justify-between p-3 sm:p-5"
      style={{ fontSize: `${textScale}rem` }}
    >
      {/* Subtle Peripheral Flight Reticle Brackets (Zero Sky Obstruction) */}
      <div className="pointer-events-none fixed inset-0 flex items-center justify-center opacity-25">
        <div
          className={`h-24 w-44 transition-transform duration-200 ${
            hud.machBoostTimer > 0 ? 'scale-110' : 'scale-100'
          } flex items-center justify-between`}
        >
          <div className="h-10 w-2 rounded-l border-y border-l border-white/60" />
          <div className="h-10 w-2 rounded-r border-y border-r border-white/60" />
        </div>
      </div>

      {/* Top Aerial Cockpit Perimeter */}
      <div className="relative flex items-start justify-between gap-3">
        {/* Left: Vital Hull, Stamina, Shield, Apex Surge & Chain */}
        <div className="flex w-40 flex-col gap-1.5 sm:w-48">
          <div className="flex items-center justify-between text-[10px] font-bold text-slate-200" style={{ textShadow: '0 1px 4px rgba(0,0,0,0.9)' }}>
            <span>HULL</span>
            <span className="font-mono-tabular">{hud.health}/{hud.maxHealth}</span>
          </div>
          <div className="h-2 w-full overflow-hidden rounded bg-[#09101a]/80 ring-1 ring-white/15">
            <div
              className={`h-full transition-all duration-150 ${
                hpPct < 30 ? 'bg-rose-500' : 'bg-emerald-400'
              }`}
              style={{ width: `${hpPct}%` }}
            />
          </div>

          {hud.shield > 0 && (
            <div className="h-1.5 w-full overflow-hidden rounded bg-[#09101a]/80">
              <div className="h-full bg-sky-400 transition-all duration-150" style={{ width: `${shieldPct}%` }} />
            </div>
          )}

          <div className="h-1.5 w-5/6 overflow-hidden rounded bg-[#09101a]/80 ring-1 ring-white/10">
            <div className="h-full bg-amber-400 transition-all duration-100" style={{ width: `${stamPct}%` }} />
          </div>

          {mode !== 'zen' && (
            <div className="flex items-center gap-1.5">
              <div className="h-1.5 flex-1 overflow-hidden rounded bg-[#09101a]/80 ring-1 ring-amber-400/30">
                <div
                  className={`h-full transition-all duration-150 ${
                    surgeReady ? 'bg-amber-300' : 'bg-sky-400'
                  }`}
                  style={{ width: `${surgePct}%` }}
                />
              </div>
              <span className="font-mono-tabular text-[10px] font-bold text-amber-300">
                {surgeReady ? 'SURGE' : `${surgePct}%`}
              </span>
            </div>
          )}

          <div
            className="flex items-center gap-2 text-xs font-bold text-amber-300"
            style={{ textShadow: '0 2px 6px rgba(0,0,0,0.85)' }}
          >
            <Feather className="h-3.5 w-3.5" />
            <span className="font-mono-tabular">{hud.feathersCollected}</span>
            {hud.comboMultiplier > 1 && (
              <span className="font-mono-tabular text-sky-300">
                · x{hud.comboMultiplier.toFixed(1)}
                {hud.chainCount > 1 ? ` (${hud.chainCount})` : ''}
              </span>
            )}
          </div>
        </div>

        {/* Center: 360-Degree Sky Compass, Kilometer Expedition & Telemetry */}
        <div
          className="flex flex-col items-center text-center"
          style={{ textShadow: '0 2px 12px rgba(0,0,0,0.9)' }}
        >
          {/* Open-World Compass Tape with Horizon Sanctuary Finish Marker */}
          <div className="relative mb-1.5 h-6 w-56 overflow-hidden rounded-lg border border-white/15 bg-[#09101a]/82 sm:w-72">
            <div className="absolute top-0 left-1/2 h-1.5 w-0.5 -translate-x-1/2 bg-white/80" />
            {COMPASS_POINTS.map((pt) => {
              const delta = wrapAngleDelta(pt.deg, hud.headingDeg);
              if (Math.abs(delta) > 95) return null;
              const pct = 50 + (delta / 90) * 46;
              return (
                <span
                  key={pt.label}
                  className={`absolute top-1.5 -translate-x-1/2 font-mono-tabular text-[10px] font-bold ${
                    pt.label === 'N' ? 'text-sky-300' : 'text-slate-300'
                  }`}
                  style={{ left: `${pct}%` }}
                >
                  {pt.label}
                </span>
              );
            })}
            {/* Golden Horizon Sanctuary Finish Diamond */}
            <div
              className="absolute bottom-0.5 flex -translate-x-1/2 items-center gap-0.5 text-[9px] font-extrabold text-amber-300"
              style={{ left: `${finishMarkerPct}%` }}
            >
              <Navigation className="h-2.5 w-2.5 fill-amber-300" />
              <span>{distToGoalKm}km</span>
            </div>
          </div>

          <span className="font-display text-2xl font-extrabold tracking-tight text-white tabular-nums sm:text-3xl">
            {hud.score.toLocaleString()}
          </span>
          <div className="mt-0.5 flex items-center gap-2 text-xs font-semibold text-slate-100">
            <span className="font-mono-tabular text-sky-300">
              {flownKm} / {finishKm} km
            </span>
            <span className="text-slate-400">·</span>
            <span className="font-mono-tabular text-amber-200">{hud.speedKmh} km/h</span>
            <span className="hidden text-slate-400 sm:inline">·</span>
            <span className="hidden font-mono-tabular text-slate-200 sm:inline">{hud.altitudeAgl}m agl</span>
          </div>
          <div className="mt-0.5 text-[11px] font-medium text-slate-200/90">
            {hud.biomeName} · {hud.timeOfDayLabel} · {hud.headingDeg}°
          </div>

          {hud.gauntletTimeRemaining !== null && (
            <div className="mt-1.5 flex items-center gap-2 rounded-lg border border-sky-400/50 bg-[#09101a]/88 px-3 py-1 text-xs font-bold">
              <Timer className="h-3.5 w-3.5 text-sky-300" />
              <span
                className={`font-mono-tabular ${
                  hud.gauntletTimeRemaining <= 10 ? 'text-rose-400' : 'text-white'
                }`}
              >
                {hud.gauntletTimeRemaining}s
              </span>
              <span className="text-slate-400">|</span>
              <span className="text-amber-300">{hud.gauntletCheckpoints} Caves</span>
            </div>
          )}
        </div>

        {/* Right: Camera Toggle, Mute & Pause */}
        <div className="pointer-events-auto flex items-center gap-2">
          <button
            onClick={onToggleCamera}
            aria-label="Switch Camera View"
            title={cameraViewMode === 'chase' ? 'Switch to Side View (C)' : 'Switch to 3D Tail View (C)'}
            className="flex h-11 items-center gap-1.5 rounded-2xl border border-white/15 bg-[#0a111c]/82 px-3 text-xs font-semibold text-slate-100 ring-1 ring-inset ring-white/5 transition-colors hover:bg-slate-800/90 active:scale-95"
          >
            <Camera className="h-4 w-4 text-sky-300" />
            <span className="hidden sm:inline">{cameraViewMode === 'side' ? 'Side' : '3D'}</span>
          </button>
          <button
            onClick={onToggleMute}
            aria-label="Toggle Mute"
            className="flex h-11 w-11 items-center justify-center rounded-2xl border border-white/15 bg-[#0a111c]/82 text-slate-200 ring-1 ring-inset ring-white/5 transition-colors hover:bg-slate-800/90 active:scale-95"
          >
            {settings.audio.muted ? <VolumeX className="h-4 w-4" /> : <Volume2 className="h-4 w-4" />}
          </button>
          <button
            onClick={onPause}
            aria-label="Pause Flight"
            className="flex h-11 w-11 items-center justify-center rounded-2xl border border-white/15 bg-[#0a111c]/82 text-white ring-1 ring-inset ring-white/5 transition-colors hover:bg-slate-800/90 active:scale-95"
          >
            <Pause className="h-4 w-4" />
          </button>
        </div>
      </div>

      {/* Contextual Alerts & Live Flight Status Callouts */}
      <div className="relative mx-auto mt-2 flex w-full max-w-sm flex-col items-center gap-1.5">
        {hud.bossHud && (
          <div className="w-full rounded-xl border border-amber-400/35 bg-[#09101a]/90 px-3.5 py-2">
            <div className="flex items-center justify-between text-xs font-bold text-amber-300">
              <span>{hud.bossHud.name}</span>
              <span>Phase {hud.bossHud.phase}/3</span>
            </div>
            <div className="mt-1 h-1.5 w-full overflow-hidden rounded bg-slate-800">
              <div
                className="h-full bg-rose-500 transition-all duration-150"
                style={{ width: `${(hud.bossHud.hp / Math.max(1, hud.bossHud.maxHp)) * 100}%` }}
              />
            </div>
          </div>
        )}

        {hud.challengeProgress && (
          <div className="flex w-full items-center justify-between rounded-xl border border-sky-400/35 bg-[#09101a]/90 px-3.5 py-1.5 text-xs font-bold text-sky-200">
            <span>{hud.challengeProgress.objective}</span>
            <span className="font-mono-tabular text-amber-300">
              {hud.challengeProgress.progress}/{hud.challengeProgress.target} · {hud.challengeProgress.timeRemaining}s
            </span>
          </div>
        )}

        {hud.activeEncounter && !hud.bossHud && (
          <div className="flex w-full items-center justify-between rounded-xl border border-white/15 bg-[#09101a]/88 px-3.5 py-1.5 text-xs">
            <span className="font-bold text-white">{hud.activeEncounter.title}</span>
            <span className="font-mono-tabular font-semibold text-amber-300">
              {Math.floor(hud.activeEncounter.progress)}/{hud.activeEncounter.target} · {hud.activeEncounter.timeRemaining}s
            </span>
          </div>
        )}

        {hud.predatorWarning && hud.predatorWarning.active && (
          <div className={`w-64 rounded-2xl border px-3.5 py-2 text-xs font-semibold ${warningColor}`}>
            <div className="flex items-center justify-between gap-2">
              <div className="flex items-center gap-1.5">
                {hud.predatorWarning.directionX < -0.22 ? (
                  <ChevronLeft className="h-4 w-4 shrink-0" />
                ) : (
                  <AlertTriangle className="h-3.5 w-3.5 shrink-0" />
                )}
                <span>{hud.predatorWarning.predatorName}</span>
              </div>
              <div className="flex items-center gap-1 font-mono-tabular">
                <span>
                  {hud.predatorWarning.directionX < -0.22
                    ? 'Left'
                    : hud.predatorWarning.directionX > 0.22
                    ? 'Right'
                    : 'Ahead'}{' '}
                  · {hud.predatorWarning.distance}m
                </span>
                {hud.predatorWarning.directionX > 0.22 && (
                  <ChevronRight className="h-4 w-4 shrink-0" />
                )}
              </div>
            </div>
            <div className="mt-1.5 h-1 w-full overflow-hidden rounded-full bg-black/35">
              <div
                className="h-full bg-current transition-all duration-100"
                style={{ width: `${Math.round(hud.predatorWarning.telegraphProgress * 100)}%` }}
              />
            </div>
          </div>
        )}

        {hud.isLanded && (
          <div className="rounded-lg border border-emerald-400/45 bg-[#09101a]/90 px-3 py-1 text-xs font-extrabold tracking-wide text-emerald-300">
            PERCHED ON TERRAIN · SPACE OR FLAP TO TAKE OFF
          </div>
        )}

        {!hud.isLanded && hud.canLand && (
          <div className="rounded-lg border border-amber-400/45 bg-[#09101a]/90 px-3 py-1 text-xs font-extrabold tracking-wide text-amber-300">
            LANDING CLEARANCE · HOLD L OR LAND TO TOUCH DOWN
          </div>
        )}

        {(hud.isSkimming || hud.machBoostTimer > 0) && !hud.isLanded && (
          <div className="flex items-center gap-2 rounded-lg border border-sky-400/45 bg-[#09101a]/88 px-3 py-1 text-xs font-extrabold tracking-wide text-sky-300">
            <span>{hud.machBoostTimer > 0 ? 'MACH SLIPSTREAM' : 'SURFACE SKIMMING +ENERGY'}</span>
          </div>
        )}

        {hud.evasionBanner && (
          <div className="rounded-lg border border-amber-400/40 bg-[#09101a]/90 px-3 py-1 font-display text-xs font-extrabold text-amber-300">
            {hud.evasionBanner.rank} +{hud.evasionBanner.bonusScore}
          </div>
        )}

        {hud.statusBanner && !hud.evasionBanner && (
          <div
            className={`rounded-lg border px-3 py-1 text-xs font-semibold ${
              hud.statusBanner.tone === 'warn'
                ? 'border-rose-400/55 bg-[#200a10]/92 text-rose-100'
                : hud.statusBanner.tone === 'good'
                ? 'border-emerald-400/45 bg-[#09101a]/90 text-emerald-200'
                : 'border-white/15 bg-[#09101a]/88 text-slate-100'
            }`}
          >
            {hud.statusBanner.text}
          </div>
        )}
      </div>

      {/* Bottom Ergonomic Thumb Controls */}
      <div
        className={`relative mt-auto flex items-end justify-between ${
          leftHanded ? 'flex-row-reverse' : 'flex-row'
        }`}
        style={{ paddingBottom: `${bottomOffset - 16}px` }}
      >
        <div
          className="pointer-events-auto flex items-center gap-2"
          style={{ transform: `scale(${btnScale})`, transformOrigin: leftHanded ? 'bottom right' : 'bottom left' }}
        >
          <button
            onClick={() => onDodge('left')}
            aria-label="Evade Left"
            title="Slip Evade Left (Q or Double-Tap A)"
            className="flex h-11 w-11 items-center justify-center rounded-2xl border border-white/15 bg-[#0a111c]/82 text-white ring-1 ring-inset ring-white/5 active:scale-95"
          >
            <ArrowLeft className="h-4 w-4" />
          </button>
          <button
            onPointerDown={() => onFlapHold(true, true)}
            onPointerUp={() => onFlapHold(false)}
            onPointerLeave={() => onFlapHold(false)}
            onPointerCancel={() => onFlapHold(false)}
            aria-label="Flap or Take Off"
            title="Flap / Climb / Take Off (Space or Tap)"
            className="flex h-12 w-12 items-center justify-center rounded-2xl bg-amber-400 text-slate-950 shadow-lg active:scale-95"
          >
            <Wind className="h-5 w-5" />
          </button>
          <button
            onClick={() => onDodge('right')}
            aria-label="Evade Right"
            title="Slip Evade Right (Double-Tap D)"
            className="flex h-11 w-11 items-center justify-center rounded-2xl border border-white/15 bg-[#0a111c]/82 text-white ring-1 ring-inset ring-white/5 active:scale-95"
          >
            <ArrowRight className="h-4 w-4" />
          </button>
          <button
            onClick={() => onDodge('roll')}
            aria-label="Wing-Tuck Barrel Roll"
            title="Wing-Tuck Barrel Roll (Shift / Z / Double-Tap Sky)"
            className="flex h-11 w-11 items-center justify-center rounded-2xl border border-white/15 bg-[#0a111c]/82 text-sky-200 ring-1 ring-inset ring-white/5 active:scale-95"
          >
            <RotateCw className="h-4 w-4" />
          </button>
          <button
            onPointerDown={() => onAirbrakeHold(true)}
            onPointerUp={() => onAirbrakeHold(false)}
            onPointerLeave={() => onAirbrakeHold(false)}
            onPointerCancel={() => onAirbrakeHold(false)}
            aria-label="Airbrake and Land"
            title="Hold L or Land to Airbrake & Touch Down"
            className={`flex h-11 items-center gap-1 rounded-2xl border px-3 text-xs font-bold ring-1 ring-inset ring-white/5 active:scale-95 ${
              hud.canLand
                ? 'border-emerald-300/70 bg-emerald-500 text-slate-950'
                : 'border-white/15 bg-[#0a111c]/82 text-slate-200'
            }`}
          >
            <ArrowDownToLine className="h-4 w-4" />
            <span className="hidden sm:inline">Land</span>
          </button>
        </div>

        {mode !== 'zen' && (
          <div
            className="pointer-events-auto flex items-center gap-2"
            style={{ transform: `scale(${btnScale})`, transformOrigin: leftHanded ? 'bottom left' : 'bottom right' }}
          >
            {surgeReady && (
              <button
                onClick={onApexSurge}
                aria-label="Apex Surge Ultimate"
                title="Apex Surge (X)"
                className="flex h-11 items-center gap-1.5 rounded-2xl border border-amber-200 bg-amber-400 px-3.5 font-display text-xs font-extrabold text-slate-950 shadow-lg active:scale-95"
              >
                <Flame className="h-4 w-4" />
                <span>SURGE</span>
              </button>
            )}

            <button
              onClick={onDefensive}
              disabled={hud.defensiveCooldown > 0}
              aria-label="Defensive Ability"
              title="Shield / Defensive (R)"
              className={`flex h-11 w-11 items-center justify-center rounded-2xl border active:scale-95 ${
                hud.defensiveCooldown > 0
                  ? 'border-white/10 bg-[#0a111c]/75 text-slate-400'
                  : 'border-sky-300/60 bg-sky-400 text-slate-950 shadow-lg'
              }`}
            >
              {hud.defensiveCooldown > 0 ? (
                <span className="font-mono-tabular text-xs font-bold">{hud.defensiveCooldown.toFixed(0)}</span>
              ) : (
                <Shield className="h-4 w-4" />
              )}
            </button>

            <button
              onClick={onOffensive}
              disabled={hud.offensiveCooldown > 0}
              aria-label="Offensive Ability"
              title="Strike / Offensive (E)"
              className={`flex h-11 w-11 items-center justify-center rounded-2xl border active:scale-95 ${
                hud.offensiveCooldown > 0
                  ? 'border-white/10 bg-[#0a111c]/75 text-slate-400'
                  : 'border-amber-300/60 bg-amber-400 text-slate-950 shadow-lg'
              }`}
            >
              {hud.offensiveCooldown > 0 ? (
                <span className="font-mono-tabular text-xs font-bold">{hud.offensiveCooldown.toFixed(0)}</span>
              ) : (
                <Zap className="h-4 w-4" />
              )}
            </button>
          </div>
        )}
      </div>
    </div>
  );
};

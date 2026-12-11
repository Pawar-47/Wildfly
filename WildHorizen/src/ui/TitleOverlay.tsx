import React from 'react';
import {
  Compass,
  Feather,
  Flame,
  Gem,
  Play,
  Settings,
  Timer,
  Volume2,
  VolumeX,
  Wind,
} from 'lucide-react';
import { BIRD_SPECIES, GameModeId, SaveData } from '../core/types';
import { getLabels } from '../core/SettingsManager';

export type HubSectionId =
  | 'modes'
  | 'sanctuary'
  | 'customize'
  | 'workshop'
  | 'lab'
  | 'world_map'
  | 'biomes'
  | 'encyclopedia'
  | 'missions'
  | 'achievements'
  | 'rewards'
  | 'leaderboards'
  | 'settings';

interface TitleOverlayProps {
  save: SaveData;
  onStartQuickFlight: (mode: GameModeId) => void;
  onOpenHub: (section: HubSectionId) => void;
  onToggleMute: () => void;
}

const QUICK_MODES: {
  id: GameModeId;
  title: string;
  tag: string;
  icon: React.FC<{ className?: string }>;
  accentText: string;
  borderClass: string;
}[] = [
  {
    id: 'endless',
    title: 'Endless Horizons',
    tag: 'Survival & Biomes',
    icon: Wind,
    accentText: 'text-amber-300',
    borderClass: 'border-amber-400/50 hover:border-amber-300',
  },
  {
    id: 'gauntlet',
    title: 'Sky Gauntlet',
    tag: 'Canyon & Cave Trial',
    icon: Timer,
    accentText: 'text-sky-300',
    borderClass: 'border-sky-400/40 hover:border-sky-300',
  },
  {
    id: 'hunt',
    title: 'Apex Hunt',
    tag: 'Aerial Combat',
    icon: Flame,
    accentText: 'text-rose-300',
    borderClass: 'border-rose-400/40 hover:border-rose-300',
  },
  {
    id: 'zen',
    title: 'Zen Soar',
    tag: 'Free Scenic Flight',
    icon: Compass,
    accentText: 'text-emerald-300',
    borderClass: 'border-emerald-400/40 hover:border-emerald-300',
  },
];

export const TitleOverlay: React.FC<TitleOverlayProps> = ({
  save,
  onStartQuickFlight,
  onOpenHub,
  onToggleMute,
}) => {
  const labels = getLabels(save.settings.language);
  const activeBird = BIRD_SPECIES.find((b) => b.id === save.selectedBird) ?? BIRD_SPECIES[0];

  return (
    <div className="pointer-events-none absolute inset-0 z-10 flex flex-col justify-between p-4 sm:p-6 lg:px-10 lg:py-7">
      <header className="flex items-center justify-between gap-4">
        <div className="pointer-events-auto flex items-center gap-3">
          <svg
            width="36"
            height="24"
            viewBox="0 0 42 28"
            fill="none"
            xmlns="http://www.w3.org/2000/svg"
            aria-hidden="true"
          >
            <path d="M2 18C10 6 22 2 40 4C30 10 24 14 21 24C16 18 10 17 2 18Z" fill="#F59E0B" />
            <path
              d="M7 22C14 14 23 11 36 12C27 16 23 20 20 26C16 22 12 21 7 22Z"
              fill="#38BDF8"
              fillOpacity="0.92"
            />
          </svg>
          <div>
            <div className="font-display text-sm font-extrabold tracking-widest text-white">
              SKYBOUND
            </div>
            <div className="text-[11px] font-medium tracking-wider text-amber-300/90">
              WILD HORIZONS
            </div>
          </div>
        </div>

        <nav className="pointer-events-auto hidden items-center gap-1 rounded-2xl border border-white/15 bg-[#0a111c]/82 px-2 py-1.5 ring-1 ring-inset ring-white/5 md:flex">
          {(
            [
              ['modes', 'Modes'],
              ['sanctuary', 'Hangar'],
              ['workshop', 'Loadout'],
              ['world_map', 'Atlas'],
              ['leaderboards', 'Records'],
            ] as [HubSectionId, string][]
          ).map(([id, label]) => (
            <button
              key={id}
              onClick={() => onOpenHub(id)}
              className="rounded-xl px-3.5 py-2 text-xs font-semibold text-slate-200 transition-colors hover:bg-white/10 hover:text-white whitespace-nowrap"
            >
              {label}
            </button>
          ))}
        </nav>

        <div className="pointer-events-auto flex items-center gap-2">
          <div className="flex h-11 items-center gap-3 rounded-2xl border border-white/15 bg-[#0a111c]/82 px-3.5 text-xs font-bold ring-1 ring-inset ring-white/5">
            <span className="flex items-center gap-1.5 text-amber-300">
              <Feather className="h-3.5 w-3.5" />
              <span className="font-mono-tabular">{save.feathers}</span>
            </span>
            <span className="text-slate-600">|</span>
            <span className="flex items-center gap-1.5 text-sky-300">
              <Gem className="h-3.5 w-3.5" />
              <span className="font-mono-tabular">{save.crystals}</span>
            </span>
          </div>

          <button
            onClick={onToggleMute}
            aria-label={save.settings.audio.muted ? 'Unmute audio' : 'Mute audio'}
            className="flex h-11 w-11 items-center justify-center rounded-2xl border border-white/15 bg-[#0a111c]/82 text-slate-200 ring-1 ring-inset ring-white/5 transition-colors hover:bg-slate-800 hover:text-white active:scale-95"
          >
            {save.settings.audio.muted ? <VolumeX className="h-4 w-4" /> : <Volume2 className="h-4 w-4" />}
          </button>

          <button
            onClick={() => onOpenHub('settings')}
            aria-label="Open Settings"
            className="flex h-11 w-11 items-center justify-center rounded-2xl border border-white/15 bg-[#0a111c]/82 text-slate-200 ring-1 ring-inset ring-white/5 transition-colors hover:bg-slate-800 hover:text-white active:scale-95"
          >
            <Settings className="h-4 w-4" />
          </button>
        </div>
      </header>

      <div className="flex flex-col gap-5 lg:flex-row lg:items-end lg:justify-between">
        <div className="max-w-lg">
          <div
            className="text-xs font-bold tracking-[0.2em] text-sky-300 uppercase"
            style={{ textShadow: '0 2px 10px rgba(0,0,0,0.85)' }}
          >
            Active Wing · {activeBird.name} · Best {(save.bestDistance / 1000).toFixed(2)} km
          </div>
          <h1
            className="font-display mt-1.5 text-4xl font-extrabold tracking-tight text-white sm:text-5xl lg:text-6xl"
            style={{ textWrap: 'balance', textShadow: '0 6px 24px rgba(5,10,18,0.85)' }}
          >
            OWN THE SKYLINE
          </h1>
          <p
            className="mt-2 max-w-md text-sm font-medium text-slate-100/95"
            style={{ textShadow: '0 2px 10px rgba(5,10,18,0.9)' }}
          >
            Steer freely across 360° open horizons, weave through mountain passes and caves, touch down on ridges, and reach the distant Horizon Sanctuary.
          </p>

          <div className="pointer-events-auto mt-5 flex flex-wrap items-center gap-3">
            <button
              onClick={() => onStartQuickFlight('endless')}
              className="flex items-center gap-2.5 rounded-xl bg-amber-400 px-6 py-3.5 font-display text-sm font-extrabold tracking-wide text-slate-950 shadow-xl transition-transform hover:bg-amber-300 active:scale-95 whitespace-nowrap"
            >
              <Play className="h-4 w-4 fill-current" />
              <span>{labels.takeFlight}</span>
            </button>

            <button
              onClick={() => onOpenHub('modes')}
              className="flex items-center gap-2 rounded-xl border border-white/20 bg-[#09101a]/85 px-4 py-3.5 text-sm font-semibold text-white transition-colors hover:bg-slate-800 whitespace-nowrap"
            >
              <Compass className="h-4 w-4 text-sky-300" />
              <span>All Modes & Hangar</span>
            </button>
          </div>
        </div>

        <div className="pointer-events-auto grid grid-cols-2 gap-2.5 sm:grid-cols-4 lg:w-[540px]">
          {QUICK_MODES.map((m) => {
            const Icon = m.icon;
            return (
              <button
                key={m.id}
                onClick={() => onStartQuickFlight(m.id)}
                className={`group flex flex-col justify-between rounded-xl border bg-[#09101a]/86 p-3 text-left transition-all hover:-translate-y-0.5 hover:bg-[#0f1a2b] ${m.borderClass}`}
              >
                <div className="flex items-center justify-between">
                  <Icon className={`h-4 w-4 ${m.accentText}`} />
                  <Play className="h-3 w-3 text-slate-400 opacity-0 transition-opacity group-hover:opacity-100" />
                </div>
                <div className="mt-3">
                  <div className="font-display text-xs font-bold text-white leading-tight">
                    {m.title}
                  </div>
                  <div className="mt-0.5 text-[11px] text-slate-400">{m.tag}</div>
                </div>
              </button>
            );
          })}
        </div>
      </div>
    </div>
  );
};

import React from 'react';
import { Award, Feather, Gem, Home, Play, RotateCcw, Settings } from 'lucide-react';
import { BIOME_CATALOG, BIRD_SPECIES, RunSummary, SaveData } from '../core/types';
import { getLabels } from '../core/SettingsManager';

interface PauseModalProps {
  save: SaveData;
  onResume: () => void;
  onRestart: () => void;
  onOpenSettings: () => void;
  onRetireToMenu: () => void;
}

export const PauseModal: React.FC<PauseModalProps> = ({
  save,
  onResume,
  onRestart,
  onOpenSettings,
  onRetireToMenu,
}) => {
  const labels = getLabels(save.settings.language);
  return (
    <div className="absolute inset-0 z-30 flex items-center justify-center bg-[#09101a]/82 p-4">
      <div className="w-full max-w-sm rounded-2xl border border-white/15 bg-[#0e1726] p-6 shadow-2xl">
        <h2 className="font-display text-2xl font-extrabold tracking-wide text-white">{labels.pause}</h2>
        <p className="mt-1 text-xs text-slate-400">
          Catch your breath on the upper thermal currents before diving back in.
        </p>

        <div className="mt-5 flex flex-col gap-2.5">
          <button
            onClick={onResume}
            className="flex items-center justify-center gap-2 rounded-xl bg-amber-400 px-4 py-3 font-display text-sm font-extrabold text-slate-950 hover:bg-amber-300"
          >
            <Play className="h-4 w-4 fill-current" />
            <span>{labels.resume}</span>
          </button>

          <button
            onClick={onRestart}
            className="flex items-center justify-center gap-2 rounded-xl border border-white/15 bg-slate-800/90 px-4 py-3 text-sm font-semibold text-white hover:bg-slate-700"
          >
            <RotateCcw className="h-4 w-4" />
            <span>{labels.restart}</span>
          </button>

          <button
            onClick={onOpenSettings}
            className="flex items-center justify-center gap-2 rounded-xl border border-white/15 bg-slate-800/90 px-4 py-3 text-sm font-semibold text-white hover:bg-slate-700"
          >
            <Settings className="h-4 w-4" />
            <span>{labels.settings}</span>
          </button>

          <button
            onClick={onRetireToMenu}
            className="flex items-center justify-center gap-2 rounded-xl border border-rose-500/35 bg-rose-950/50 px-4 py-3 text-sm font-semibold text-rose-200 hover:bg-rose-950/80"
          >
            <Home className="h-4 w-4" />
            <span>{labels.mainMenu}</span>
          </button>
        </div>
      </div>
    </div>
  );
};

interface ResultsModalProps {
  summary: RunSummary;
  onFlyAgain: () => void;
  onReturnMenu: () => void;
}

export const ResultsModal: React.FC<ResultsModalProps> = ({
  summary,
  onFlyAgain,
  onReturnMenu,
}) => {
  const bird = BIRD_SPECIES.find((b) => b.id === summary.birdId);
  const titleText =
    summary.causeOfEnd === 'completed'
      ? 'Horizon Sanctuary Reached'
      : summary.causeOfEnd === 'retired'
      ? 'Flight Concluded'
      : 'Grounded by the Wild';

  return (
    <div className="absolute inset-0 z-30 flex items-center justify-center bg-[#09101a]/86 p-4">
      <div className="w-full max-w-lg rounded-2xl border border-white/15 bg-[#0e1726] p-6 shadow-2xl">
        <div className="flex items-center justify-between">
          <div>
            <span className="text-xs font-bold uppercase tracking-widest text-amber-400">
              {summary.mode} Flight · {bird?.name}
            </span>
            <h2 className="font-display mt-1 text-2xl font-extrabold text-white">{titleText}</h2>
          </div>
          {(summary.newBestScore || summary.newBestDistance) && (
            <div className="flex items-center gap-1.5 rounded-lg border border-amber-400/45 bg-amber-500/15 px-3 py-1.5 text-xs font-bold text-amber-300">
              <Award className="h-4 w-4" />
              <span>New Record</span>
            </div>
          )}
        </div>

        <div className="mt-5 grid grid-cols-2 gap-3 sm:grid-cols-4">
          <div className="rounded-xl border border-white/10 bg-[#09101a] p-3">
            <div className="text-[11px] text-slate-400">Final Score</div>
            <div className="font-mono-tabular mt-1 text-lg font-bold text-white">
              {summary.score.toLocaleString()}
            </div>
          </div>
          <div className="rounded-xl border border-white/10 bg-[#09101a] p-3">
            <div className="text-[11px] text-slate-400">Distance</div>
            <div className="font-mono-tabular mt-1 text-lg font-bold text-sky-300">
              {(summary.distance / 1000).toFixed(2)} km
            </div>
          </div>
          <div className="rounded-xl border border-white/10 bg-[#09101a] p-3">
            <div className="text-[11px] text-slate-400">Dodges (Perfect)</div>
            <div className="font-mono-tabular mt-1 text-lg font-bold text-emerald-300">
              {summary.dodgesCount} ({summary.perfectDodgesCount})
            </div>
          </div>
          <div className="rounded-xl border border-white/10 bg-[#09101a] p-3">
            <div className="text-[11px] text-slate-400">Repelled</div>
            <div className="font-mono-tabular mt-1 text-lg font-bold text-rose-300">
              {summary.predatorsRepelled}
            </div>
          </div>
        </div>

        <div className="mt-4 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-white/10 bg-[#09101a] px-4 py-3 text-sm">
          <div className="flex items-center gap-4">
            <span className="flex items-center gap-1.5 font-semibold text-amber-300">
              <Feather className="h-4 w-4" />+{summary.feathersEarned} Feathers
            </span>
            <span className="flex items-center gap-1.5 font-semibold text-sky-300">
              <Gem className="h-4 w-4" />+{summary.crystalsEarned} Crystals
            </span>
          </div>
          <span className="text-xs text-slate-400">
            Biomes: {summary.biomesVisited.map((id) => BIOME_CATALOG.find((b) => b.id === id)?.name).join(', ')}
          </span>
        </div>

        <div className="mt-6 flex items-center gap-3">
          <button
            onClick={onFlyAgain}
            className="flex flex-1 items-center justify-center gap-2 rounded-xl bg-amber-400 px-4 py-3 font-display text-sm font-extrabold text-slate-950 hover:bg-amber-300"
          >
            <RotateCcw className="h-4 w-4" />
            <span>Fly Again</span>
          </button>
          <button
            onClick={onReturnMenu}
            className="flex items-center justify-center gap-2 rounded-xl border border-white/15 bg-slate-800 px-5 py-3 text-sm font-semibold text-white hover:bg-slate-700"
          >
            <Home className="h-4 w-4" />
            <span>Roost</span>
          </button>
        </div>
      </div>
    </div>
  );
};

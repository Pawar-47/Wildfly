import React, { useState } from 'react';
import {
  Award,
  Check,
  Compass,
  Feather,
  Flame,
  Gem,
  Lock,
  MapPin,
  Play,
  Shield,
  Skull,
  Sparkles,
  Timer,
  Trophy,
  Wind,
  X,
  Zap,
} from 'lucide-react';
import {
  ABILITIES_CATALOG,
  ACCESSORIES_CATALOG,
  BIOME_CATALOG,
  BIRD_SPECIES,
  BiomeId,
  CHALLENGE_COURSES,
  GameModeId,
  GameSettings,
  PREDATOR_CATALOG,
  SaveData,
  TRAILS_CATALOG,
} from '../core/types';
import { ProgressionManager } from '../core/ProgressionManager';
import { SaveManager } from '../core/SaveManager';
import { HubSectionId } from './TitleOverlay';
import { SettingsPanel } from './SettingsPanel';

interface SanctuaryMenusProps {
  section: HubSectionId;
  save: SaveData;
  onChangeSection: (s: HubSectionId) => void;
  onClose: () => void;
  onUpdateSave: (next: SaveData) => void;
  onLaunchMode: (mode: GameModeId, challengeId?: string, startBiome?: BiomeId) => void;
  onUpdateSettings: (next: GameSettings) => void;
  onResetProgress: () => void;
}

const NAV_TABS: { id: HubSectionId; label: string }[] = [
  { id: 'modes', label: 'Modes' },
  { id: 'sanctuary', label: 'Hangar' },
  { id: 'customize', label: 'Plumage' },
  { id: 'workshop', label: 'Defense' },
  { id: 'lab', label: 'Offense' },
  { id: 'world_map', label: 'Atlas' },
  { id: 'biomes', label: 'Biomes' },
  { id: 'encyclopedia', label: 'Predators' },
  { id: 'missions', label: 'Missions' },
  { id: 'achievements', label: 'Achievements' },
  { id: 'rewards', label: 'Vault' },
  { id: 'leaderboards', label: 'Records' },
  { id: 'settings', label: 'Settings' },
];

const FEATURED_MODES: {
  id: GameModeId;
  title: string;
  subtitle: string;
  description: string;
  cta: string;
  gradient: string;
  ridgeFront: string;
  ridgeBack: string;
  sunGlow: string;
  ctaClass: string;
  icon: React.FC<{ className?: string }>;
}[] = [
  {
    id: 'endless',
    title: 'Endless Horizons',
    subtitle: 'Free 360° Biome Expedition',
    description:
      'Traverse seven connected biomes, thread mountain passes and caves, skim rivers, and reach the distant Horizon Sanctuary.',
    cta: 'Launch Endless',
    gradient: 'from-[#1a3e68] via-[#346994] to-[#d9b37c]',
    ridgeFront: '#1b3528',
    ridgeBack: '#2d5444',
    sunGlow: '#fde68a',
    ctaClass: 'bg-amber-400 text-slate-950 hover:bg-amber-300',
    icon: Wind,
  },
  {
    id: 'gauntlet',
    title: 'Sky Gauntlet',
    subtitle: 'Canyon & Cave Time Trial',
    description:
      'Race the clock across natural gorges and hollow rock caverns, extending your flight timer with every clean passage.',
    cta: 'Enter Gauntlet',
    gradient: 'from-[#16365e] via-[#2c668f] to-[#98c8db]',
    ridgeFront: '#1f2b38',
    ridgeBack: '#395266',
    sunGlow: '#bae6fd',
    ctaClass: 'bg-sky-400 text-slate-950 hover:bg-sky-300',
    icon: Timer,
  },
  {
    id: 'hunt',
    title: 'Apex Hunt',
    subtitle: 'Wild Predator Survival',
    description:
      'Territorial hawks, falcons, and eagles patrol every valley. Execute peregrine wing-tuck dodges and unleash Apex Surge.',
    cta: 'Begin Hunt',
    gradient: 'from-[#2e1c24] via-[#6e372b] to-[#c77d4e]',
    ridgeFront: '#211819',
    ridgeBack: '#472a24',
    sunGlow: '#fdba74',
    ctaClass: 'bg-rose-400 text-slate-950 hover:bg-rose-300',
    icon: Flame,
  },
  {
    id: 'zen',
    title: 'Zen Soar',
    subtitle: 'Tranquil Scenic Flight',
    description:
      'Zero predators and zero timers. Drift calmly over misty mountain rivers, alpine conifers, and sunlit ridgelines.',
    cta: 'Soar Freely',
    gradient: 'from-[#1d4252] via-[#3b7578] to-[#b5d6c7]',
    ridgeFront: '#1b3830',
    ridgeBack: '#32594e',
    sunGlow: '#fef3c7',
    ctaClass: 'bg-emerald-400 text-slate-950 hover:bg-emerald-300',
    icon: Compass,
  },
];

export const SanctuaryMenus: React.FC<SanctuaryMenusProps> = ({
  section,
  save,
  onChangeSection,
  onClose,
  onUpdateSave,
  onLaunchMode,
  onUpdateSettings,
  onResetProgress,
}) => {
  const [feedback, setFeedback] = useState<string | null>(null);
  const [selectedAdventureBiome, setSelectedAdventureBiome] = useState<BiomeId>('emerald_forest');

  const notify = (msg: string) => {
    setFeedback(msg);
    setTimeout(() => setFeedback(null), 2600);
  };

  const selectedBirdCust = save.birdCustomization[save.selectedBird];

  return (
    <div className="absolute inset-0 z-40 flex items-center justify-center bg-[#09101a]/88 p-3 md:p-6">
      <div className="flex h-full max-h-[92vh] w-full max-w-6xl flex-col overflow-hidden rounded-2xl border border-white/15 bg-[#0e1726] shadow-2xl">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-white/10 px-5 py-3.5">
          <div className="flex items-center gap-4">
            <h2 className="font-display text-lg font-extrabold tracking-wide text-white">
              {NAV_TABS.find((t) => t.id === section)?.label ?? 'Horizon Hub'}
            </h2>
            {feedback && (
              <span className="rounded-lg border border-amber-400/35 bg-amber-500/15 px-3 py-1 text-xs font-semibold text-amber-300">
                {feedback}
              </span>
            )}
          </div>

          <div className="flex items-center gap-4">
            <div className="flex items-center gap-3 text-xs font-bold">
              <span className="flex items-center gap-1 text-amber-300">
                <Feather className="h-3.5 w-3.5" />
                <span className="font-mono-tabular">{save.feathers}</span>
              </span>
              <span className="flex items-center gap-1 text-sky-300">
                <Gem className="h-3.5 w-3.5" />
                <span className="font-mono-tabular">{save.crystals}</span>
              </span>
            </div>
            <button
              onClick={onClose}
              aria-label="Close Menu"
              className="flex h-10 w-10 items-center justify-center rounded-xl border border-white/15 bg-slate-800 text-slate-200 hover:bg-slate-700"
            >
              <X className="h-4 w-4" />
            </button>
          </div>
        </div>

        <div className="sky-scroll flex items-center gap-1 overflow-x-auto border-b border-white/10 bg-[#09101a]/75 px-4 py-2">
          {NAV_TABS.map((t) => (
            <button
              key={t.id}
              onClick={() => onChangeSection(t.id)}
              className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition-colors whitespace-nowrap shrink-0 ${
                section === t.id
                  ? 'bg-amber-400 text-slate-950 font-bold'
                  : 'text-slate-300 hover:bg-white/10 hover:text-white'
              }`}
            >
              {t.label}
            </button>
          ))}
        </div>

        <div className="sky-scroll flex-1 overflow-y-auto p-5 md:p-6">
          {section === 'modes' && (
            <div className="space-y-6">
              <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
                {FEATURED_MODES.map((m) => {
                  const Icon = m.icon;
                  return (
                    <div
                      key={m.id}
                      className="flex flex-col justify-between overflow-hidden rounded-2xl border border-white/12 bg-[#09101a]"
                    >
                      <div>
                        <div className={`relative aspect-[16/10] w-full overflow-hidden bg-gradient-to-b ${m.gradient}`}>
                          <svg
                            viewBox="0 0 320 180"
                            className="h-full w-full"
                            preserveAspectRatio="none"
                            aria-hidden="true"
                          >
                            <circle cx="245" cy="54" r="24" fill={m.sunGlow} fillOpacity="0.28" />
                            <circle cx="245" cy="54" r="11" fill={m.sunGlow} fillOpacity="0.72" />
                            <path
                              d="M0 132 L48 92 L95 118 L152 72 L212 108 L268 78 L320 112 L320 180 L0 180 Z"
                              fill={m.ridgeBack}
                            />
                            <path
                              d="M0 148 L64 116 L124 140 L186 105 L248 136 L320 118 L320 180 L0 180 Z"
                              fill={m.ridgeFront}
                            />
                          </svg>
                          <div className="absolute inset-x-0 bottom-0 h-10 bg-gradient-to-t from-[#09101a] to-transparent" />
                        </div>
                        <div className="px-4 pt-2">
                          <div className="flex items-center gap-1.5 text-[11px] font-semibold text-sky-300">
                            <Icon className="h-3.5 w-3.5" />
                            <span>{m.subtitle}</span>
                          </div>
                          <h3 className="font-display mt-1 text-lg font-extrabold text-white">{m.title}</h3>
                          <p className="mt-1.5 text-xs leading-relaxed text-slate-300">{m.description}</p>
                        </div>
                      </div>
                      <div className="p-4">
                        <button
                          onClick={() => onLaunchMode(m.id)}
                          className={`flex w-full items-center justify-center gap-2 rounded-xl py-2.5 font-display text-xs font-extrabold ${m.ctaClass}`}
                        >
                          <Play className="h-3.5 w-3.5 fill-current" />
                          <span>{m.cta}</span>
                        </button>
                      </div>
                    </div>
                  );
                })}
              </div>

              <div className="rounded-xl border border-white/10 bg-[#09101a]/80 p-4">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div>
                    <div className="font-display text-sm font-bold text-white">
                      Biome Expedition ({save.discoveredBiomes.length}/7 Discovered)
                    </div>
                    <p className="text-xs text-slate-400">
                      Deploy directly into any unlocked horizon to seek hidden relic eggs and rare artifacts.
                    </p>
                  </div>
                  <button
                    onClick={() => onLaunchMode('adventure', undefined, selectedAdventureBiome)}
                    className="flex items-center gap-2 rounded-xl bg-sky-400 px-4 py-2 font-display text-xs font-extrabold text-slate-950 hover:bg-sky-300"
                  >
                    <Play className="h-3.5 w-3.5 fill-current" />
                    <span>Launch Expedition</span>
                  </button>
                </div>
                <div className="mt-3 flex flex-wrap gap-2">
                  {BIOME_CATALOG.map((b) => {
                    const discovered = save.discoveredBiomes.includes(b.id);
                    return (
                      <button
                        key={b.id}
                        disabled={!discovered}
                        onClick={() => setSelectedAdventureBiome(b.id)}
                        className={`rounded-lg border px-3 py-1.5 text-xs font-semibold transition-colors ${
                          selectedAdventureBiome === b.id
                            ? 'border-sky-400 bg-sky-500/20 text-sky-200'
                            : discovered
                            ? 'border-white/15 bg-slate-900 text-slate-200 hover:bg-slate-800'
                            : 'border-white/5 bg-slate-950 text-slate-500 cursor-not-allowed'
                        }`}
                      >
                        {discovered ? b.name : `${b.name} (Locked)`}
                      </button>
                    );
                  })}
                </div>
              </div>

              <div>
                <h3 className="font-display text-base font-bold text-white">Challenge Mode Trials</h3>
                <div className="mt-3 grid gap-4 md:grid-cols-3">
                  {CHALLENGE_COURSES.map((c) => (
                    <div
                      key={c.id}
                      className="flex flex-col justify-between rounded-xl border border-white/10 bg-[#09101a]/80 p-4"
                    >
                      <div>
                        <div className="flex items-center justify-between text-xs font-semibold text-amber-300">
                          <span>{BIOME_CATALOG.find((b) => b.id === c.biomeId)?.name}</span>
                          <span className="font-mono-tabular">{c.timeLimitSec}s Limit</span>
                        </div>
                        <h4 className="font-display mt-1 text-base font-bold text-white">{c.title}</h4>
                        <p className="mt-1.5 text-xs text-slate-300">{c.description}</p>
                        <div className="mt-2 text-xs font-semibold text-sky-300">
                          Goal: {c.objectiveLabel}
                        </div>
                      </div>
                      <button
                        onClick={() => onLaunchMode('challenge', c.id)}
                        className="mt-4 flex items-center justify-center gap-2 rounded-lg bg-slate-800 py-2.5 text-xs font-bold text-white hover:bg-amber-400 hover:text-slate-950"
                      >
                        <Play className="h-3.5 w-3.5 fill-current" />
                        <span>Start Trial (+{c.rewardFeathers} Feathers)</span>
                      </button>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          )}

          {section === 'sanctuary' && (
            <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
              {BIRD_SPECIES.map((bird) => {
                const unlocked = save.unlockedBirds.includes(bird.id);
                const selected = save.selectedBird === bird.id;
                return (
                  <div
                    key={bird.id}
                    className={`flex flex-col justify-between rounded-xl border p-4 ${
                      selected
                        ? 'border-amber-400 bg-amber-500/10'
                        : 'border-white/10 bg-[#09101a]/80'
                    }`}
                  >
                    <div>
                      <div className="flex items-center justify-between">
                        <span className="text-xs font-semibold text-slate-400">{bird.title}</span>
                        <span
                          className="h-4 w-4 rounded border border-white/30"
                          style={{ backgroundColor: bird.defaultPrimaryColor }}
                        />
                      </div>
                      <h3 className="font-display mt-1 text-lg font-bold text-white">{bird.name}</h3>
                      <p className="mt-1.5 text-xs text-slate-300">{bird.description}</p>

                      <div className="mt-3 space-y-1.5 text-xs">
                        <StatLine label="Speed" val={Math.round((bird.baseSpeed / 48) * 100)} />
                        <StatLine label="Agility" val={Math.round((bird.agility / 1.4) * 100)} />
                        <StatLine label="Vitality" val={Math.round((bird.maxHealth / 150) * 100)} />
                      </div>

                      <div className="mt-3 rounded-lg bg-slate-900/90 px-2.5 py-2 text-[11px] font-medium text-sky-300">
                        {bird.signatureBonus}
                      </div>
                    </div>

                    <button
                      onClick={() => {
                        const res = ProgressionManager.unlockOrSelectBird(save, bird.id);
                        onUpdateSave(res.save);
                        notify(res.message);
                      }}
                      className={`mt-4 flex items-center justify-center gap-2 rounded-lg py-2.5 text-xs font-bold ${
                        selected
                          ? 'bg-emerald-400 text-slate-950'
                          : unlocked
                          ? 'bg-slate-800 text-white hover:bg-slate-700'
                          : 'bg-amber-400 text-slate-950 hover:bg-amber-300'
                      }`}
                    >
                      {selected ? (
                        <>
                          <Check className="h-3.5 w-3.5" />
                          <span>Active Flyer</span>
                        </>
                      ) : unlocked ? (
                        <span>Select Bird</span>
                      ) : (
                        <>
                          <Lock className="h-3.5 w-3.5" />
                          <span>
                            Unlock ({bird.unlockCostFeathers}F
                            {bird.unlockCostCrystals > 0 ? ` · ${bird.unlockCostCrystals}C` : ''})
                          </span>
                        </>
                      )}
                    </button>
                  </div>
                );
              })}
            </div>
          )}

          {section === 'customize' && (
            <div className="grid gap-6 lg:grid-cols-2">
              <div className="space-y-4 rounded-xl border border-white/10 bg-[#09101a]/80 p-5">
                <h3 className="font-display text-base font-bold text-white">
                  Plumage Colors — {BIRD_SPECIES.find((b) => b.id === save.selectedBird)?.name}
                </h3>
                <div className="grid grid-cols-3 gap-3">
                  {(
                    [
                      ['primaryColor', 'Primary'],
                      ['secondaryColor', 'Underwing'],
                      ['accentColor', 'Crest & Tips'],
                    ] as const
                  ).map(([field, label]) => (
                    <label
                      key={field}
                      className="flex flex-col gap-2 rounded-lg border border-white/10 bg-slate-900 p-3 text-xs font-semibold text-slate-300"
                    >
                      <span>{label}</span>
                      <input
                        type="color"
                        value={selectedBirdCust[field]}
                        onChange={(e) => {
                          const next: SaveData = {
                            ...save,
                            birdCustomization: {
                              ...save.birdCustomization,
                              [save.selectedBird]: {
                                ...selectedBirdCust,
                                [field]: e.target.value,
                              },
                            },
                          };
                          SaveManager.save(next);
                          onUpdateSave(next);
                        }}
                        className="h-9 w-full cursor-pointer rounded border-0 bg-transparent"
                      />
                    </label>
                  ))}
                </div>

                <h4 className="pt-2 text-xs font-semibold text-slate-300">Wingtip Slipstream Ribbons</h4>
                <div className="space-y-2">
                  {TRAILS_CATALOG.map((trail) => {
                    const owned = save.unlockedTrails.includes(trail.id);
                    const equipped = selectedBirdCust.trailId === trail.id;
                    return (
                      <div
                        key={trail.id}
                        className="flex items-center justify-between rounded-lg border border-white/10 bg-slate-900/80 px-3.5 py-2.5"
                      >
                        <div>
                          <div className="flex items-center gap-2 text-xs font-bold text-white">
                            <span
                              className="h-3 w-3 rounded"
                              style={{ backgroundColor: trail.colorHex }}
                            />
                            <span>{trail.name}</span>
                          </div>
                          <p className="text-[11px] text-slate-400">{trail.description}</p>
                        </div>
                        <button
                          onClick={() => {
                            const res = ProgressionManager.unlockOrEquipTrail(
                              save,
                              save.selectedBird,
                              trail.id
                            );
                            onUpdateSave(res.save);
                            notify(res.message);
                          }}
                          className={`rounded-lg px-3 py-1.5 text-xs font-bold whitespace-nowrap ${
                            equipped
                              ? 'bg-emerald-400 text-slate-950'
                              : owned
                              ? 'bg-slate-800 text-white hover:bg-slate-700'
                              : 'bg-amber-400 text-slate-950'
                          }`}
                        >
                          {equipped ? 'Equipped' : owned ? 'Equip' : `${trail.costFeathers}F`}
                        </button>
                      </div>
                    );
                  })}
                </div>
              </div>

              <div className="space-y-3 rounded-xl border border-white/10 bg-[#09101a]/80 p-5">
                <h3 className="font-display text-base font-bold text-white">Avian Accessories</h3>
                {ACCESSORIES_CATALOG.map((acc) => {
                  const owned = save.unlockedAccessories.includes(acc.id);
                  const equipped = selectedBirdCust.accessoryId === acc.id;
                  return (
                    <div
                      key={acc.id}
                      className="flex items-center justify-between rounded-lg border border-white/10 bg-slate-900/80 px-3.5 py-3"
                    >
                      <div>
                        <div className="flex items-center gap-2 text-xs font-bold text-white">
                          <Sparkles className="h-3.5 w-3.5" style={{ color: acc.colorHex }} />
                          <span>{acc.name}</span>
                          <span className="text-[11px] font-normal text-slate-400">· {acc.slot}</span>
                        </div>
                        <p className="mt-0.5 text-[11px] text-slate-400">{acc.description}</p>
                      </div>
                      <button
                        onClick={() => {
                          const res = ProgressionManager.unlockOrEquipAccessory(
                            save,
                            save.selectedBird,
                            acc.id
                          );
                          onUpdateSave(res.save);
                          notify(res.message);
                        }}
                        className={`rounded-lg px-3 py-1.5 text-xs font-bold whitespace-nowrap ${
                          equipped
                            ? 'bg-emerald-400 text-slate-950'
                            : owned
                            ? 'bg-slate-800 text-white hover:bg-slate-700'
                            : 'bg-amber-400 text-slate-950'
                        }`}
                      >
                        {equipped ? 'Equipped' : owned ? 'Equip' : `${acc.costFeathers}F`}
                      </button>
                    </div>
                  );
                })}
              </div>
            </div>
          )}

          {(section === 'workshop' || section === 'lab') && (
            <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
              {ABILITIES_CATALOG.filter((a) =>
                section === 'workshop' ? a.category === 'defensive' : a.category === 'offensive'
              ).map((ab) => {
                const unlocked = save.unlockedAbilities.includes(ab.id);
                const level = save.abilityLevels[ab.id] ?? 1;
                const equipped =
                  ab.category === 'defensive'
                    ? save.equippedDefensive === ab.id
                    : save.equippedOffensive === ab.id;
                const upgCost = Math.round(ab.upgradeBaseCost * Math.pow(1.45, level - 1));

                return (
                  <div
                    key={ab.id}
                    className={`flex flex-col justify-between rounded-xl border p-4 ${
                      equipped
                        ? 'border-sky-400 bg-sky-500/10'
                        : 'border-white/10 bg-[#09101a]/80'
                    }`}
                  >
                    <div>
                      <div className="flex items-center justify-between text-xs">
                        <span className="flex items-center gap-1.5 font-bold" style={{ color: ab.colorHex }}>
                          {ab.category === 'defensive' ? (
                            <Shield className="h-4 w-4" />
                          ) : (
                            <Zap className="h-4 w-4" />
                          )}
                          <span>{ab.category === 'defensive' ? 'Defensive' : 'Offensive'}</span>
                        </span>
                        <span className="font-mono-tabular text-slate-400">
                          {unlocked ? `Lv.${level}/5` : `${ab.unlockCostFeathers}F`}
                        </span>
                      </div>
                      <h3 className="font-display mt-1.5 text-base font-bold text-white">{ab.name}</h3>
                      <p className="mt-1 text-xs text-slate-300">{ab.description}</p>
                      <div className="mt-3 flex items-center gap-3 text-[11px] text-slate-400">
                        <span>Cooldown {ab.cooldownSec}s</span>
                        <span>·</span>
                        <span>Stamina {ab.staminaCost}</span>
                      </div>
                    </div>

                    <div className="mt-4 flex gap-2">
                      {unlocked && (
                        <button
                          onClick={() => {
                            const next = ProgressionManager.equipAbility(save, ab.id);
                            onUpdateSave(next);
                            notify(`Equipped ${ab.name}`);
                          }}
                          className={`flex-1 rounded-lg py-2 text-xs font-bold ${
                            equipped
                              ? 'bg-emerald-400 text-slate-950'
                              : 'bg-slate-800 text-white hover:bg-slate-700'
                          }`}
                        >
                          {equipped ? 'Equipped' : 'Equip'}
                        </button>
                      )}
                      <button
                        onClick={() => {
                          const res = ProgressionManager.unlockOrUpgradeAbility(save, ab.id);
                          onUpdateSave(res.save);
                          notify(res.message);
                        }}
                        className="flex-1 rounded-lg bg-amber-400 py-2 text-xs font-bold text-slate-950 hover:bg-amber-300"
                      >
                        {!unlocked
                          ? `Unlock (${ab.unlockCostFeathers}F)`
                          : level >= 5
                          ? 'Max Level'
                          : `Upgrade (${upgCost}F)`}
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          )}

          {section === 'world_map' && (
            <div className="space-y-4">
              <p className="text-xs text-slate-300">
                Chart your aerial journey across seven connected horizons. Reach each biome in Endless
                Flight to unlock direct Adventure expeditions.
              </p>
              <div className="grid gap-3 md:grid-cols-2 lg:grid-cols-4">
                {BIOME_CATALOG.map((b, idx) => {
                  const discovered = save.discoveredBiomes.includes(b.id);
                  return (
                    <div
                      key={b.id}
                      className={`rounded-xl border p-4 ${
                        discovered
                          ? 'border-emerald-400/35 bg-[#09101a]/85'
                          : 'border-white/10 bg-[#09101a]/45 opacity-75'
                      }`}
                    >
                      <div className="flex items-center justify-between text-xs">
                        <span className="font-mono-tabular text-slate-400">Region 0{idx + 1}</span>
                        <MapPin
                          className={`h-4 w-4 ${discovered ? 'text-emerald-400' : 'text-slate-500'}`}
                        />
                      </div>
                      <h3 className="font-display mt-1 text-base font-bold text-white">{b.name}</h3>
                      <p className="mt-1 text-xs text-slate-400">{b.subtitle}</p>
                      <div className="mt-3 flex items-center justify-between text-[11px]">
                        <span className="text-slate-400">Threshold {b.unlockDistance}m</span>
                        {discovered ? (
                          <button
                            onClick={() => onLaunchMode('adventure', undefined, b.id)}
                            className="font-bold text-sky-300 hover:underline"
                          >
                            Fly Here →
                          </button>
                        ) : (
                          <span className="text-slate-500">Undiscovered</span>
                        )}
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>
          )}

          {section === 'biomes' && (
            <div className="grid gap-4 md:grid-cols-2">
              {BIOME_CATALOG.map((b) => {
                const discovered = save.discoveredBiomes.includes(b.id);
                return (
                  <div
                    key={b.id}
                    className="rounded-xl border border-white/10 bg-[#09101a]/80 p-4"
                  >
                    <div className="flex items-center justify-between">
                      <h3 className="font-display text-base font-bold text-white">{b.name}</h3>
                      <span
                        className={`text-xs font-semibold ${
                          discovered ? 'text-emerald-400' : 'text-slate-500'
                        }`}
                      >
                        {discovered ? 'Discovered' : 'Locked'}
                      </span>
                    </div>
                    <p className="mt-1.5 text-xs text-slate-300">{b.description}</p>
                    <div className="mt-3 flex flex-wrap gap-3 text-[11px] text-slate-400">
                      <span>Weather: {b.weatherPool.join(', ')}</span>
                      <span>·</span>
                      <span>Hazard: {b.hazardNote}</span>
                    </div>
                  </div>
                );
              })}
            </div>
          )}

          {section === 'encyclopedia' && (
            <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
              {PREDATOR_CATALOG.map((p) => {
                const stats = save.predatorEncounters[p.id] ?? { seen: 0, defeated: 0, dodged: 0 };
                return (
                  <div
                    key={p.id}
                    className={`rounded-xl border p-4 ${
                      p.isBoss
                        ? 'border-amber-400/40 bg-amber-950/20'
                        : 'border-white/10 bg-[#09101a]/80'
                    }`}
                  >
                    <div className="flex items-center justify-between text-xs">
                      <span className="flex items-center gap-1.5 font-bold text-rose-300">
                        <Skull className="h-3.5 w-3.5" />
                        <span>{p.isBoss ? 'Elite Boss' : 'Predator'}</span>
                      </span>
                      <span className="font-mono-tabular text-slate-400">
                        Dodged {stats.dodged} · Repelled {stats.defeated}
                      </span>
                    </div>
                    <h3 className="font-display mt-1 text-base font-bold text-white">{p.name}</h3>
                    <p className="mt-1 text-xs text-slate-300">{p.description}</p>
                    <div className="mt-3 space-y-1 text-[11px]">
                      <div className="text-amber-300">Strength: {p.strengths}</div>
                      <div className="text-emerald-300">Counter: {p.weaknesses}</div>
                    </div>
                  </div>
                );
              })}
            </div>
          )}

          {section === 'missions' && (
            <div className="grid gap-3 md:grid-cols-2">
              {save.missions.map((m) => {
                const complete = m.progress >= m.target;
                return (
                  <div
                    key={m.id}
                    className="flex flex-col justify-between rounded-xl border border-white/10 bg-[#09101a]/80 p-4"
                  >
                    <div>
                      <div className="flex items-center justify-between text-xs">
                        <span className="font-semibold uppercase text-sky-300">{m.period}</span>
                        <span className="font-mono-tabular text-slate-300">
                          {m.progress}/{m.target}
                        </span>
                      </div>
                      <h3 className="font-display mt-1 text-base font-bold text-white">{m.title}</h3>
                      <p className="mt-0.5 text-xs text-slate-300">{m.description}</p>
                      <div className="mt-2.5 h-2 w-full overflow-hidden rounded bg-slate-800">
                        <div
                          className="h-full bg-amber-400"
                          style={{ width: `${Math.min(100, (m.progress / m.target) * 100)}%` }}
                        />
                      </div>
                    </div>
                    <div className="mt-3 flex items-center justify-between">
                      <span className="text-xs font-semibold text-amber-300">
                        Reward: {m.rewardFeathers}F · {m.rewardCrystals}C
                      </span>
                      <button
                        disabled={!complete || m.claimed}
                        onClick={() => {
                          const next = ProgressionManager.claimMission(save, m.id);
                          onUpdateSave(next);
                          notify(`Claimed +${m.rewardFeathers} Feathers!`);
                        }}
                        className={`rounded-lg px-3.5 py-1.5 text-xs font-bold ${
                          m.claimed
                            ? 'bg-slate-800 text-slate-400'
                            : complete
                            ? 'bg-emerald-400 text-slate-950 hover:bg-emerald-300'
                            : 'bg-slate-800 text-slate-500'
                        }`}
                      >
                        {m.claimed ? 'Claimed' : complete ? 'Claim' : 'In Progress'}
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          )}

          {section === 'achievements' && (
            <div className="grid gap-3 md:grid-cols-2 lg:grid-cols-3">
              {save.achievements.map((a) => (
                <div
                  key={a.id}
                  className={`rounded-xl border p-4 ${
                    a.unlocked
                      ? 'border-amber-400/50 bg-amber-500/10'
                      : 'border-white/10 bg-[#09101a]/80 opacity-75'
                  }`}
                >
                  <div className="flex items-center justify-between text-xs">
                    <Award className={`h-4 w-4 ${a.unlocked ? 'text-amber-400' : 'text-slate-500'}`} />
                    <span className="font-mono-tabular text-amber-300">+{a.rewardFeathers}F</span>
                  </div>
                  <h3 className="font-display mt-1.5 text-base font-bold text-white">{a.title}</h3>
                  <p className="mt-1 text-xs text-slate-300">{a.description}</p>
                </div>
              ))}
            </div>
          )}

          {section === 'rewards' && (
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
              <CollectionCard title="Golden Feathers" count={save.feathers} note="Primary sanctuary currency" />
              <CollectionCard title="Rare Sky Crystals" count={save.crystals} note="Unlocks apex birds & upgrades" />
              <CollectionCard title="Ancient Artifacts" count={save.artifacts} note="Found in hidden gorge passes" />
              <CollectionCard title="Hidden Relic Eggs" count={save.hiddenEggs} note="Rare off-corridor discoveries" />
            </div>
          )}

          {section === 'leaderboards' && (
            <div className="overflow-hidden rounded-xl border border-white/10 bg-[#09101a]/80">
              <table className="w-full text-left text-xs">
                <thead className="border-b border-white/10 bg-[#09101a] text-slate-400">
                  <tr>
                    <th className="px-4 py-3">Rank</th>
                    <th className="px-4 py-3">Flyer</th>
                    <th className="px-4 py-3">Species</th>
                    <th className="px-4 py-3">Mode</th>
                    <th className="px-4 py-3">Distance</th>
                    <th className="px-4 py-3 text-right">Score</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-white/5 text-slate-200">
                  {save.leaderboard.map((entry, idx) => (
                    <tr key={entry.id}>
                      <td className="px-4 py-3 font-mono-tabular font-bold text-amber-300">#{idx + 1}</td>
                      <td className="px-4 py-3 font-semibold">{entry.pilotName}</td>
                      <td className="px-4 py-3">
                        {BIRD_SPECIES.find((b) => b.id === entry.birdId)?.name ?? entry.birdId}
                      </td>
                      <td className="px-4 py-3 capitalize">{entry.mode}</td>
                      <td className="px-4 py-3 font-mono-tabular">{entry.distance}m</td>
                      <td className="px-4 py-3 text-right font-mono-tabular font-bold text-white">
                        {entry.score.toLocaleString()}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}

          {section === 'settings' && (
            <SettingsPanel
              save={save}
              onUpdateSettings={onUpdateSettings}
              onResetProgress={onResetProgress}
            />
          )}
        </div>
      </div>
    </div>
  );
};

const StatLine: React.FC<{ label: string; val: number }> = ({ label, val }) => (
  <div className="flex items-center gap-2">
    <span className="w-14 text-slate-400">{label}</span>
    <div className="h-1.5 flex-1 overflow-hidden rounded bg-slate-800">
      <div className="h-full bg-amber-400" style={{ width: `${Math.min(100, val)}%` }} />
    </div>
  </div>
);

const CollectionCard: React.FC<{ title: string; count: number; note: string }> = ({
  title,
  count,
  note,
}) => (
  <div className="rounded-xl border border-white/10 bg-[#09101a]/80 p-5">
    <Trophy className="h-5 w-5 text-amber-400" />
    <div className="font-mono-tabular mt-3 text-3xl font-extrabold text-white">{count}</div>
    <div className="mt-1 text-sm font-bold text-slate-200">{title}</div>
    <div className="mt-0.5 text-xs text-slate-400">{note}</div>
  </div>
);

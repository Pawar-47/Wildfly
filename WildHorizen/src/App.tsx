import { useEffect, useRef, useState } from 'react';
import { BiomeId, GameModeId, GameSettings, HUDTelemetry, RunSummary, SaveData } from './core/types';
import { SaveManager } from './core/SaveManager';
import { ProgressionManager } from './core/ProgressionManager';
import { AudioManager } from './audio/AudioManager';
import { EngineRunStatus, SkyboundEngine } from './engine/SkyboundEngine';
import { HubSectionId, TitleOverlay } from './ui/TitleOverlay';
import { GameplayHUD } from './ui/GameplayHUD';
import { PauseModal, ResultsModal } from './ui/PauseAndResults';
import { SanctuaryMenus } from './ui/SanctuaryMenus';

export default function App() {
  const canvasMountRef = useRef<HTMLDivElement | null>(null);
  const engineRef = useRef<SkyboundEngine | null>(null);
  const audioRef = useRef<AudioManager | null>(null);

  const [save, setSave] = useState<SaveData>(() => SaveManager.load());
  const saveRef = useRef<SaveData>(save);
  saveRef.current = save;

  const [runStatus, setRunStatus] = useState<EngineRunStatus>('menu');
  const [activeMode, setActiveMode] = useState<GameModeId>('endless');
  const [cameraViewMode, setCameraViewMode] = useState<'chase' | 'side'>('chase');
  const [lastLaunchArgs, setLastLaunchArgs] = useState<{
    mode: GameModeId;
    challengeId?: string;
    startBiome?: BiomeId;
  }>({ mode: 'endless' });

  const [hubSection, setHubSection] = useState<HubSectionId | null>(null);
  const [hud, setHud] = useState<HUDTelemetry | null>(null);
  const [runSummary, setRunSummary] = useState<RunSummary | null>(null);
  const [contextLost, setContextLost] = useState(false);

  useEffect(() => {
    const mount = canvasMountRef.current;
    if (!mount) return;

    const audio = new AudioManager();
    audioRef.current = audio;

    const engine = new SkyboundEngine(mount, saveRef.current, audio, {
      onHudUpdate: (telemetry) => setHud(telemetry),
      onRunEnded: (summary, predatorDelta, eggsEarned) => {
        const updated = ProgressionManager.recordRunCompletion(
          saveRef.current,
          summary,
          predatorDelta,
          eggsEarned
        );
        setSave(updated);
        setRunSummary(summary);
        setRunStatus('gameover');
      },
      onContextLost: (lost) => setContextLost(lost),
    });

    engineRef.current = engine;

    return () => {
      engine.dispose();
      audio.dispose();
      engineRef.current = null;
      audioRef.current = null;
    };
  }, []);

  useEffect(() => {
    engineRef.current?.syncSaveData(save);
  }, [save]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (runStatus === 'menu' && !hubSection && (e.code === 'Enter' || e.code === 'Space')) {
        e.preventDefault();
        launchRun('endless');
      } else if (runStatus === 'playing' && e.code === 'KeyC') {
        const next = engineRef.current?.toggleCameraView();
        if (next) setCameraViewMode(next);
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [runStatus, hubSection]);

  const launchRun = (mode: GameModeId, challengeId?: string, startBiome?: BiomeId) => {
    audioRef.current?.playUiClick();
    setHubSection(null);
    setRunSummary(null);
    setActiveMode(mode);
    setLastLaunchArgs({ mode, challengeId, startBiome });
    setRunStatus('playing');
    engineRef.current?.startRun(mode, challengeId, startBiome);
  };

  const handlePause = () => {
    audioRef.current?.playUiClick();
    engineRef.current?.setPaused(true);
    setRunStatus('paused');
  };

  const handleResume = () => {
    audioRef.current?.playUiClick();
    engineRef.current?.setPaused(false);
    setRunStatus('playing');
  };

  const handleReturnMenu = () => {
    audioRef.current?.playUiClick();
    engineRef.current?.returnToMenu();
    setRunSummary(null);
    setRunStatus('menu');
  };

  const handleUpdateSettings = (nextSettings: GameSettings) => {
    const nextSave: SaveData = { ...save, settings: nextSettings };
    SaveManager.save(nextSave);
    setSave(nextSave);
  };

  const handleToggleMute = () => {
    audioRef.current?.unlock();
    handleUpdateSettings({
      ...save.settings,
      audio: { ...save.settings.audio, muted: !save.settings.audio.muted },
    });
  };

  const handleResetProgress = () => {
    const fresh = SaveManager.resetAll();
    setSave(fresh);
  };

  return (
    <div className="relative h-full w-full overflow-hidden bg-[#09101a] select-none">
      <div ref={canvasMountRef} className="absolute inset-0 h-full w-full" />

      {contextLost && (
        <div className="absolute inset-0 z-50 flex flex-col items-center justify-center bg-[#09101a]/95 p-6 text-center">
          <h2 className="font-display text-2xl font-bold text-white">Graphics Context Interrupted</h2>
          <p className="mt-2 max-w-md text-sm text-slate-300">
            The 3D sky renderer is restoring its GPU state. Your flight progress is safely stored.
          </p>
        </div>
      )}

      {runStatus === 'menu' && (
        <TitleOverlay
          save={save}
          onStartQuickFlight={(mode) => launchRun(mode)}
          onOpenHub={(sec) => {
            audioRef.current?.unlock();
            audioRef.current?.playUiClick();
            setHubSection(sec);
          }}
          onToggleMute={handleToggleMute}
        />
      )}

      {runStatus === 'playing' && hud && (
        <GameplayHUD
          hud={hud}
          mode={activeMode}
          save={save}
          cameraViewMode={cameraViewMode}
          onPause={handlePause}
          onToggleMute={handleToggleMute}
          onToggleCamera={() => {
            const next = engineRef.current?.toggleCameraView();
            if (next) setCameraViewMode(next);
          }}
          onDefensive={() => engineRef.current?.triggerDefensive()}
          onOffensive={() => engineRef.current?.triggerOffensive()}
          onApexSurge={() => engineRef.current?.triggerApexSurge()}
          onDodge={(dir) => engineRef.current?.triggerDodge(dir)}
          onFlapHold={(hold, tap) => engineRef.current?.triggerFlapHold(hold, tap)}
          onAirbrakeHold={(hold) => engineRef.current?.triggerAirbrake(hold)}
        />
      )}

      {runStatus === 'paused' && !hubSection && (
        <PauseModal
          save={save}
          onResume={handleResume}
          onRestart={() =>
            launchRun(lastLaunchArgs.mode, lastLaunchArgs.challengeId, lastLaunchArgs.startBiome)
          }
          onOpenSettings={() => setHubSection('settings')}
          onRetireToMenu={() => {
            engineRef.current?.retireRun();
            handleReturnMenu();
          }}
        />
      )}

      {runStatus === 'gameover' && runSummary && (
        <ResultsModal
          summary={runSummary}
          onFlyAgain={() =>
            launchRun(lastLaunchArgs.mode, lastLaunchArgs.challengeId, lastLaunchArgs.startBiome)
          }
          onReturnMenu={handleReturnMenu}
        />
      )}

      {hubSection && (
        <SanctuaryMenus
          section={hubSection}
          save={save}
          onChangeSection={(sec) => {
            audioRef.current?.playUiClick();
            setHubSection(sec);
          }}
          onClose={() => {
            audioRef.current?.playUiClick();
            setHubSection(null);
          }}
          onUpdateSave={(next) => setSave(next)}
          onLaunchMode={launchRun}
          onUpdateSettings={handleUpdateSettings}
          onResetProgress={handleResetProgress}
        />
      )}
    </div>
  );
}

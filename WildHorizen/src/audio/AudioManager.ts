import { GameSettings } from '../core/types';
import { BiomeConfig } from '../core/types';

export class AudioManager {
  private ctx: AudioContext | null = null;
  private masterGain: GainNode | null = null;
  private musicGain: GainNode | null = null;
  private envGain: GainNode | null = null;
  private windFilter: BiquadFilterNode | null = null;
  private windGainNode: GainNode | null = null;
  private windNode: AudioBufferSourceNode | null = null;
  private padOscA: OscillatorNode | null = null;
  private padOscB: OscillatorNode | null = null;
  private padOscC: OscillatorNode | null = null;
  private padFilter: BiquadFilterNode | null = null;

  private audioSettings: GameSettings['audio'] = {
    master: 0.85,
    music: 0.65,
    environment: 0.75,
    bird: 0.85,
    predator: 0.9,
    ui: 0.7,
    muted: false,
  };

  private started = false;
  private currentMusicMood: BiomeConfig['musicMood'] = 'serene';

  public applySettings(audio: GameSettings['audio']): void {
    this.audioSettings = { ...audio };
    if (!this.ctx || !this.masterGain || !this.musicGain || !this.envGain) return;
    const now = this.ctx.currentTime;
    const m = audio.muted ? 0 : audio.master;
    this.masterGain.gain.setTargetAtTime(m, now, 0.05);
    this.musicGain.gain.setTargetAtTime(audio.music * 0.22, now, 0.08);
    this.envGain.gain.setTargetAtTime(audio.environment * 0.2, now, 0.08);
  }

  public unlock(): void {
    if (this.started) {
      if (this.ctx?.state === 'suspended') {
        void this.ctx.resume();
      }
      return;
    }

    try {
      const AudioCtx =
        window.AudioContext ||
        (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
      if (!AudioCtx) return;
      this.ctx = new AudioCtx();
      this.masterGain = this.ctx.createGain();
      this.musicGain = this.ctx.createGain();
      this.envGain = this.ctx.createGain();

      this.musicGain.connect(this.masterGain);
      this.envGain.connect(this.masterGain);
      this.masterGain.connect(this.ctx.destination);

      this.setupWindAmbience();
      this.setupBiomePad();
      this.applySettings(this.audioSettings);
      this.started = true;
    } catch {
      // Web Audio blocked or unavailable
    }
  }

  private setupWindAmbience(): void {
    if (!this.ctx || !this.envGain) return;
    const bufferSize = this.ctx.sampleRate * 2;
    const buffer = this.ctx.createBuffer(1, bufferSize, this.ctx.sampleRate);
    const data = buffer.getChannelData(0);
    let lastOut = 0;
    for (let i = 0; i < bufferSize; i++) {
      const white = Math.random() * 2 - 1;
      data[i] = (lastOut + 0.024 * white) / 1.024;
      lastOut = data[i];
      data[i] *= 3.0;
    }

    this.windNode = this.ctx.createBufferSource();
    this.windNode.buffer = buffer;
    this.windNode.loop = true;

    this.windFilter = this.ctx.createBiquadFilter();
    this.windFilter.type = 'bandpass';
    this.windFilter.frequency.value = 340;
    this.windFilter.Q.value = 1.05;

    this.windGainNode = this.ctx.createGain();
    this.windGainNode.gain.value = 0.75;

    this.windNode.connect(this.windFilter);
    this.windFilter.connect(this.windGainNode);
    this.windGainNode.connect(this.envGain);
    this.windNode.start();
  }

  private setupBiomePad(): void {
    if (!this.ctx || !this.musicGain) return;
    this.padFilter = this.ctx.createBiquadFilter();
    this.padFilter.type = 'lowpass';
    this.padFilter.frequency.value = 520;
    this.padFilter.connect(this.musicGain);

    this.padOscA = this.ctx.createOscillator();
    this.padOscA.type = 'sine';
    this.padOscA.frequency.value = 130.81;
    this.padOscA.connect(this.padFilter);
    this.padOscA.start();

    this.padOscB = this.ctx.createOscillator();
    this.padOscB.type = 'triangle';
    this.padOscB.frequency.value = 196.0;
    this.padOscB.connect(this.padFilter);
    this.padOscB.start();

    this.padOscC = this.ctx.createOscillator();
    this.padOscC.type = 'sine';
    this.padOscC.frequency.value = 261.63;
    this.padOscC.connect(this.padFilter);
    this.padOscC.start();
  }

  public updateFlightDynamics(speed: number, mood: BiomeConfig['musicMood'], isBoss: boolean): void {
    if (!this.ctx || !this.started) return;
    const now = this.ctx.currentTime;

    if (this.windFilter && this.windGainNode) {
      const targetFreq = 220 + Math.min(1150, speed * 14);
      const targetWindGain = 0.48 + Math.min(0.85, Math.max(0, (speed - 30) * 0.016));
      this.windFilter.frequency.setTargetAtTime(targetFreq, now, 0.12);
      this.windGainNode.gain.setTargetAtTime(targetWindGain, now, 0.15);
    }

    if (mood !== this.currentMusicMood || isBoss) {
      this.currentMusicMood = mood;
      const chordMap: Record<BiomeConfig['musicMood'], [number, number, number]> = {
        serene: [130.81, 196.0, 246.94],
        icy: [146.83, 220.0, 277.18],
        canyon: [110.0, 164.81, 220.0],
        tropical: [164.81, 246.94, 329.63],
        warm: [138.59, 207.65, 277.18],
        intense: [98.0, 146.83, 196.0],
        ethereal: [174.61, 261.63, 349.23],
      };
      const [f1, f2, f3] = isBoss ? [92.5, 138.59, 185.0] : chordMap[mood];
      this.padOscA?.frequency.setTargetAtTime(f1, now, 0.65);
      this.padOscB?.frequency.setTargetAtTime(f2, now, 0.65);
      this.padOscC?.frequency.setTargetAtTime(f3, now, 0.65);
    }
  }

  public playWingFlap(): void {
    if (!this.ctx || !this.masterGain || this.audioSettings.muted) return;
    const vol = this.audioSettings.bird * 0.17;
    if (vol <= 0.01) return;

    const now = this.ctx.currentTime;
    const osc = this.ctx.createOscillator();
    const gain = this.ctx.createGain();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(165, now);
    osc.frequency.exponentialRampToValueAtTime(56, now + 0.12);

    gain.gain.setValueAtTime(vol, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + 0.14);

    osc.connect(gain);
    gain.connect(this.masterGain);
    osc.start(now);
    osc.stop(now + 0.15);
  }

  public playDodgeWhoosh(isMaster: boolean): void {
    if (!this.ctx || !this.masterGain || this.audioSettings.muted) return;
    const vol = this.audioSettings.bird * 0.24;
    const now = this.ctx.currentTime;

    const osc = this.ctx.createOscillator();
    const gain = this.ctx.createGain();
    osc.type = 'sine';
    osc.frequency.setValueAtTime(isMaster ? 440 : 280, now);
    osc.frequency.exponentialRampToValueAtTime(isMaster ? 940 : 540, now + 0.19);

    gain.gain.setValueAtTime(vol, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + 0.21);

    osc.connect(gain);
    gain.connect(this.masterGain);
    osc.start(now);
    osc.stop(now + 0.22);
  }

  public playRingChain(chainCount: number): void {
    if (!this.ctx || !this.masterGain || this.audioSettings.muted) return;
    const vol = this.audioSettings.ui * 0.22;
    const now = this.ctx.currentTime;

    const scaleStep = Math.min(12, Math.max(0, chainCount - 1));
    const rootFreq = 440 * Math.pow(1.05946, scaleStep);

    for (let i = 0; i < 2; i++) {
      const osc = this.ctx.createOscillator();
      const gain = this.ctx.createGain();
      osc.type = i === 0 ? 'sine' : 'triangle';
      const f = i === 0 ? rootFreq : rootFreq * 1.5;
      osc.frequency.setValueAtTime(f, now + i * 0.045);
      osc.frequency.exponentialRampToValueAtTime(f * 1.25, now + 0.22 + i * 0.045);

      gain.gain.setValueAtTime(vol * (i === 0 ? 1 : 0.6), now + i * 0.045);
      gain.gain.exponentialRampToValueAtTime(0.001, now + 0.28 + i * 0.045);

      osc.connect(gain);
      gain.connect(this.masterGain);
      osc.start(now + i * 0.045);
      osc.stop(now + 0.3 + i * 0.045);
    }
  }

  public playApexSurge(): void {
    if (!this.ctx || !this.masterGain || this.audioSettings.muted) return;
    const vol = this.audioSettings.bird * 0.28;
    const now = this.ctx.currentTime;

    const freqs = [220, 329.63, 440, 659.25];
    freqs.forEach((f, idx) => {
      if (!this.ctx || !this.masterGain) return;
      const osc = this.ctx.createOscillator();
      const gain = this.ctx.createGain();
      osc.type = idx % 2 === 0 ? 'sawtooth' : 'sine';
      osc.frequency.setValueAtTime(f, now);
      osc.frequency.exponentialRampToValueAtTime(f * 1.65, now + 0.42);

      gain.gain.setValueAtTime(vol * 0.42, now);
      gain.gain.exponentialRampToValueAtTime(0.001, now + 0.55);

      osc.connect(gain);
      gain.connect(this.masterGain);
      osc.start(now);
      osc.stop(now + 0.58);
    });
  }

  public playCollectible(combo = 1): void {
    if (!this.ctx || !this.masterGain || this.audioSettings.muted) return;
    const vol = this.audioSettings.ui * 0.18;
    const now = this.ctx.currentTime;

    const osc = this.ctx.createOscillator();
    const gain = this.ctx.createGain();
    osc.type = 'sine';
    const base = 580 + Math.min(7, combo) * 45;
    osc.frequency.setValueAtTime(base, now);
    osc.frequency.exponentialRampToValueAtTime(base * 1.45, now + 0.12);

    gain.gain.setValueAtTime(vol, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + 0.16);

    osc.connect(gain);
    gain.connect(this.masterGain);
    osc.start(now);
    osc.stop(now + 0.17);
  }

  public playPredatorWarning(): void {
    if (!this.ctx || !this.masterGain || this.audioSettings.muted) return;
    const vol = this.audioSettings.predator * 0.2;
    const now = this.ctx.currentTime;

    const osc = this.ctx.createOscillator();
    const gain = this.ctx.createGain();
    osc.type = 'sawtooth';
    osc.frequency.setValueAtTime(920, now);
    osc.frequency.exponentialRampToValueAtTime(540, now + 0.24);

    gain.gain.setValueAtTime(vol, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + 0.26);

    osc.connect(gain);
    gain.connect(this.masterGain);
    osc.start(now);
    osc.stop(now + 0.27);
  }

  public playAbility(isOffensive: boolean): void {
    if (!this.ctx || !this.masterGain || this.audioSettings.muted) return;
    const vol = this.audioSettings.bird * 0.22;
    const now = this.ctx.currentTime;

    const osc = this.ctx.createOscillator();
    const gain = this.ctx.createGain();
    osc.type = isOffensive ? 'sawtooth' : 'sine';
    osc.frequency.setValueAtTime(isOffensive ? 340 : 480, now);
    osc.frequency.exponentialRampToValueAtTime(isOffensive ? 120 : 760, now + 0.28);

    gain.gain.setValueAtTime(vol, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + 0.3);

    osc.connect(gain);
    gain.connect(this.masterGain);
    osc.start(now);
    osc.stop(now + 0.31);
  }

  public playDamage(): void {
    if (!this.ctx || !this.masterGain || this.audioSettings.muted) return;
    const vol = this.audioSettings.predator * 0.28;
    const now = this.ctx.currentTime;

    const osc = this.ctx.createOscillator();
    const gain = this.ctx.createGain();
    osc.type = 'square';
    osc.frequency.setValueAtTime(140, now);
    osc.frequency.exponentialRampToValueAtTime(42, now + 0.22);

    gain.gain.setValueAtTime(vol, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + 0.24);

    osc.connect(gain);
    gain.connect(this.masterGain);
    osc.start(now);
    osc.stop(now + 0.25);
  }

  public playUiClick(): void {
    if (!this.ctx || !this.masterGain || this.audioSettings.muted) return;
    const vol = this.audioSettings.ui * 0.14;
    const now = this.ctx.currentTime;

    const osc = this.ctx.createOscillator();
    const gain = this.ctx.createGain();
    osc.type = 'sine';
    osc.frequency.setValueAtTime(640, now);
    osc.frequency.exponentialRampToValueAtTime(840, now + 0.05);

    gain.gain.setValueAtTime(vol, now);
    gain.gain.exponentialRampToValueAtTime(0.001, now + 0.06);

    osc.connect(gain);
    gain.connect(this.masterGain);
    osc.start(now);
    osc.stop(now + 0.07);
  }

  public dispose(): void {
    try {
      this.windNode?.stop();
      this.padOscA?.stop();
      this.padOscB?.stop();
      this.padOscC?.stop();
      void this.ctx?.close();
    } catch {
      // Ignore audio teardown errors
    }
    this.started = false;
  }
}

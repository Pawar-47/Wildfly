import { BirdSpeciesId, EvasionRank } from './types';

export interface EvasionEvent {
  rank: EvasionRank;
  bonusScore: number;
  energyRestored: number;
  reason: string;
}

export class EvasionController {
  public comboMultiplier = 1;
  public comboTimer = 0;
  public chainCount = 0;
  public surgeCharge = 0; // 0..100 Apex Surge ultimate charge
  public totalDodges = 0;
  public perfectDodges = 0;
  public masterEvasions = 0;

  private awardedKeys = new Set<string>();

  public reset(): void {
    this.comboMultiplier = 1;
    this.comboTimer = 0;
    this.chainCount = 0;
    this.surgeCharge = 25;
    this.totalDodges = 0;
    this.perfectDodges = 0;
    this.masterEvasions = 0;
    this.awardedKeys.clear();
  }

  public update(dt: number, birdId: BirdSpeciesId, isSkimming: boolean): void {
    if (isSkimming) {
      this.surgeCharge = Math.min(100, this.surgeCharge + dt * 9.5);
      if (this.comboTimer > 0) {
        this.comboTimer = Math.min(7.5, this.comboTimer + dt * 0.45);
      }
    }

    if (this.comboTimer > 0) {
      const decayRate = birdId === 'parrot' ? 0.68 : 0.95;
      this.comboTimer = Math.max(0, this.comboTimer - dt * decayRate);
      if (this.comboTimer <= 0) {
        this.comboMultiplier = 1;
        this.chainCount = 0;
      }
    }
  }

  public addSurgeCharge(amount: number): void {
    this.surgeCharge = Math.min(100, Math.max(0, this.surgeCharge + amount));
  }

  public consumeApexSurge(): boolean {
    if (this.surgeCharge < 100) return false;
    this.surgeCharge = 0;
    return true;
  }

  public evaluatePredatorDodge(
    predatorId: string,
    distanceToPlayer: number,
    playerIsEvading: boolean,
    birdId: BirdSpeciesId
  ): EvasionEvent | null {
    const key = `pred_${predatorId}`;
    if (this.awardedKeys.has(key)) return null;

    const perfectRange = birdId === 'hummingbird' ? 12.0 : 9.0;
    const masterRange = birdId === 'hummingbird' ? 7.6 : 5.8;

    if (distanceToPlayer > 15.5) return null;

    this.awardedKeys.add(key);
    this.totalDodges++;
    this.chainCount++;

    let rank: EvasionRank = 'Standard Dodge';
    let bonusScore = 110;
    let energyRestored = 14;

    if (playerIsEvading && distanceToPlayer <= masterRange) {
      rank = 'Master Evasion';
      bonusScore = 380;
      energyRestored = 35;
      this.perfectDodges++;
      this.masterEvasions++;
      this.comboMultiplier = Math.min(8, this.comboMultiplier + 1.0);
      this.addSurgeCharge(24);
    } else if (playerIsEvading || distanceToPlayer <= perfectRange) {
      rank = 'Perfect Dodge';
      bonusScore = 220;
      energyRestored = 22;
      this.perfectDodges++;
      this.comboMultiplier = Math.min(8, this.comboMultiplier + 0.5);
      this.addSurgeCharge(16);
    } else {
      this.comboMultiplier = Math.min(8, this.comboMultiplier + 0.25);
      this.addSurgeCharge(8);
    }

    this.comboTimer = 7.0;
    return {
      rank,
      bonusScore: Math.round(bonusScore * this.comboMultiplier),
      energyRestored,
      reason: 'Predator Strike Evaded',
    };
  }

  public evaluateArchPassage(archId: string): EvasionEvent | null {
    const key = `arch_${archId}`;
    if (this.awardedKeys.has(key)) return null;
    this.awardedKeys.add(key);
    this.totalDodges++;
    this.chainCount++;
    this.comboMultiplier = Math.min(8, this.comboMultiplier + 0.6);
    this.comboTimer = 7.0;
    this.addSurgeCharge(18);
    return {
      rank: 'Perfect Dodge',
      bonusScore: Math.round(250 * this.comboMultiplier),
      energyRestored: 22,
      reason: 'Arch Thread Chain',
    };
  }

  public evaluateRingThread(ringId: string): EvasionEvent | null {
    const key = `ring_${ringId}`;
    if (this.awardedKeys.has(key)) return null;
    this.awardedKeys.add(key);
    this.chainCount++;
    this.comboMultiplier = Math.min(8, this.comboMultiplier + 0.5);
    this.comboTimer = 7.5;
    this.addSurgeCharge(15);
    return {
      rank: 'Perfect Dodge',
      bonusScore: Math.round(220 * this.comboMultiplier),
      energyRestored: 26,
      reason: 'Slipstream Ring Chain',
    };
  }

  public evaluateNearMiss(pillarId: string): EvasionEvent | null {
    const key = `near_${pillarId}`;
    if (this.awardedKeys.has(key)) return null;
    this.awardedKeys.add(key);
    this.chainCount++;
    this.comboMultiplier = Math.min(8, this.comboMultiplier + 0.4);
    this.comboTimer = 6.5;
    this.addSurgeCharge(12);
    return {
      rank: 'Perfect Dodge',
      bonusScore: Math.round(175 * this.comboMultiplier),
      energyRestored: 14,
      reason: 'Razor Near-Miss',
    };
  }

  public clearPredatorLock(predatorId: string): void {
    this.awardedKeys.delete(`pred_${predatorId}`);
  }
}

import { BirdSpeciesSpec, DifficultyLevel } from './types';
import { clamp } from './noise';

export class HealthAndStaminaSystem {
  public health = 100;
  public maxHealth = 100;
  public stamina = 100;
  public maxStamina = 100;
  public shield = 0;
  public maxShield = 80;
  public invulnerableTimer = 0;
  public damageFlashTimer = 0;

  private species: BirdSpeciesSpec;
  private difficulty: DifficultyLevel = 'balanced';

  constructor(species: BirdSpeciesSpec) {
    this.species = species;
    this.reset(species, 'balanced');
  }

  public reset(species: BirdSpeciesSpec, difficulty: DifficultyLevel): void {
    this.species = species;
    this.difficulty = difficulty;
    this.maxHealth = species.maxHealth;
    this.health = species.maxHealth;
    this.maxStamina = species.maxStamina;
    this.stamina = species.maxStamina;
    this.shield = 0;
    this.invulnerableTimer = 0;
    this.damageFlashTimer = 0;
  }

  public update(dt: number, isGliding: boolean, guardianHealPerSec: number): void {
    if (this.invulnerableTimer > 0) {
      this.invulnerableTimer = Math.max(0, this.invulnerableTimer - dt);
    }
    if (this.damageFlashTimer > 0) {
      this.damageFlashTimer = Math.max(0, this.damageFlashTimer - dt);
    }

    // Stamina recovery (Sparrow gets +15% during level glides)
    let regenRate = isGliding ? 15 : 8.5;
    if (this.species.id === 'sparrow' && isGliding) {
      regenRate *= 1.15;
    }
    this.stamina = clamp(this.stamina + regenRate * dt, 0, this.maxStamina);

    // Guardian Aura healing
    if (guardianHealPerSec > 0) {
      this.heal(guardianHealPerSec * dt);
    }

    // Solaris Phoenix passive ember shield trickle
    if (this.species.id === 'phoenix' && this.shield < 25) {
      this.shield = Math.min(25, this.shield + 2.2 * dt);
    }
  }

  public spendStamina(cost: number): boolean {
    if (this.stamina < cost) return false;
    this.stamina = Math.max(0, this.stamina - cost);
    return true;
  }

  public addStamina(amount: number): void {
    this.stamina = clamp(this.stamina + amount, 0, this.maxStamina);
  }

  public heal(amount: number): void {
    this.health = clamp(this.health + amount, 0, this.maxHealth);
  }

  public addShield(amount: number): void {
    this.shield = clamp(this.shield + amount, 0, this.maxShield);
  }

  public applyDamage(rawDamage: number): { applied: boolean; absorbedByShield: boolean; fatal: boolean } {
    if (this.invulnerableTimer > 0) {
      return { applied: false, absorbedByShield: false, fatal: false };
    }

    const diffScale =
      this.difficulty === 'casual' ? 0.72 : this.difficulty === 'fierce' ? 1.28 : 1.0;
    let dmg = rawDamage * diffScale;

    let absorbedByShield = false;
    if (this.shield > 0) {
      const absorbed = Math.min(this.shield, dmg);
      this.shield -= absorbed;
      dmg -= absorbed;
      absorbedByShield = absorbed > 0;
    }

    if (dmg > 0) {
      this.health = Math.max(0, this.health - dmg);
      this.damageFlashTimer = 0.42;
    }

    this.invulnerableTimer = 0.85;
    return {
      applied: true,
      absorbedByShield,
      fatal: this.health <= 0,
    };
  }
}

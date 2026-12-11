import { BirdSpeciesSpec } from './types';
import { clamp } from './noise';

export interface FlightInputState {
  steerX: number; // -1 turn left .. +1 turn right
  pitchInput: number; // -1 dive .. +1 climb
  holdingLift: boolean;
  airbrakeHeld: boolean; // Hold L/B to flare wings, slow down & land smoothly
  flapJustPressed: boolean;
  dodgeLeftJustPressed: boolean;
  dodgeRightJustPressed: boolean;
  diveBurstJustPressed: boolean;
  climbBurstJustPressed: boolean;
  barrelRollJustPressed: boolean;
}

export interface FlightTelemetry {
  x: number;
  y: number;
  z: number;
  vx: number;
  vy: number;
  vz: number;
  heading: number; // radians: 0 = -Z (North), +PI/2 = -X (West)
  forwardSpeed: number;
  pitch: number; // radians (+ nose up)
  roll: number; // radians (+ bank right)
  yaw: number; // visual slip yaw
  wingPhase: number;
  wingSweep: number; // 0 = spread wide, 1 = peregrine swept-back dive/evade tuck
  flapIntensity: number; // 0 = gliding, 1 = strong flap
  isGliding: boolean;
  isDiving: boolean;
  isSkimming: boolean;
  isLanded: boolean;
  canLand: boolean;
  isAirbraking: boolean;
  kineticEnergy: number; // 0..1 dive-to-soar potential
  machBoostTimer: number;
  isEvading: boolean;
  evadeType: 'none' | 'dodge_left' | 'dodge_right' | 'barrel_roll' | 'dive_burst' | 'climb_burst';
  evadeTimer: number;
  barrelRollAngle: number;
  totalDistanceFlown: number;
}

export class FlightController {
  public state: FlightTelemetry = {
    x: 0,
    y: 22,
    z: 0,
    vx: 0,
    vy: 0,
    vz: -38,
    heading: 0,
    forwardSpeed: 38,
    pitch: 0,
    roll: 0,
    yaw: 0,
    wingPhase: 0,
    wingSweep: 0,
    flapIntensity: 0.4,
    isGliding: false,
    isDiving: false,
    isSkimming: false,
    isLanded: false,
    canLand: false,
    isAirbraking: false,
    kineticEnergy: 0,
    machBoostTimer: 0,
    isEvading: false,
    evadeType: 'none',
    evadeTimer: 0,
    barrelRollAngle: 0,
    totalDistanceFlown: 0,
  };

  private species: BirdSpeciesSpec;
  private flapBurstTimer = 0;
  private turboMultiplier = 1.0;
  private sensitivity = 1.0;
  private autoLevelAssist = true;
  private knockbackVx = 0;
  private knockbackVy = 0;
  private knockbackVz = 0;
  private evadeLateralVel = 0;

  constructor(species: BirdSpeciesSpec) {
    this.species = species;
  }

  public configure(species: BirdSpeciesSpec, sensitivity: number, autoLevelAssist: boolean): void {
    this.species = species;
    this.sensitivity = sensitivity;
    this.autoLevelAssist = autoLevelAssist;
  }

  public reset(startX = 0, startY = 22, startZ = 0, startHeading = 0): void {
    const fwdX = -Math.sin(startHeading);
    const fwdZ = -Math.cos(startHeading);
    this.state = {
      x: startX,
      y: startY,
      z: startZ,
      vx: fwdX * this.species.baseSpeed,
      vy: 0,
      vz: fwdZ * this.species.baseSpeed,
      heading: startHeading,
      forwardSpeed: this.species.baseSpeed,
      pitch: 0,
      roll: 0,
      yaw: 0,
      wingPhase: 0,
      wingSweep: 0,
      flapIntensity: 0.35,
      isGliding: false,
      isDiving: false,
      isSkimming: false,
      isLanded: false,
      canLand: false,
      isAirbraking: false,
      kineticEnergy: 0,
      machBoostTimer: 0,
      isEvading: false,
      evadeType: 'none',
      evadeTimer: 0,
      barrelRollAngle: 0,
      totalDistanceFlown: 0,
    };
    this.flapBurstTimer = 0;
    this.turboMultiplier = 1.0;
    this.knockbackVx = 0;
    this.knockbackVy = 0;
    this.knockbackVz = 0;
    this.evadeLateralVel = 0;
  }

  public setTurboMultiplier(mult: number): void {
    this.turboMultiplier = mult;
  }

  public applyImpactImpulse(kx: number, ky: number, kz = 0): void {
    this.knockbackVx += kx;
    this.knockbackVy += ky;
    this.knockbackVz += kz;
    if (this.state.isLanded && ky > 2) {
      this.state.isLanded = false;
    }
  }

  public applyUpdraft(liftAccel: number, dt: number): void {
    if (this.state.isLanded) return;
    this.state.vy += liftAccel * dt;
    this.state.machBoostTimer = Math.max(this.state.machBoostTimer, 0.75);
  }

  public applyWindRingBoost(): void {
    this.state.machBoostTimer = Math.max(this.state.machBoostTimer, 2.4);
    this.state.forwardSpeed = Math.min(92, this.state.forwardSpeed + 16);
    this.state.kineticEnergy = Math.min(1, this.state.kineticEnergy + 0.45);
  }

  public update(
    dt: number,
    input: FlightInputState,
    terrainHeightAtBird: number,
    terrainSlopeAtBird: number,
    waterLevel: number,
    hasWater: boolean,
    canSpendStamina: (cost: number) => boolean
  ): {
    didFlap: boolean;
    didEvade: boolean;
    didPulloutBoost: boolean;
    didLand: boolean;
    didTakeoff: boolean;
  } {
    let didFlap = false;
    let didEvade = false;
    let didPulloutBoost = false;
    let didLand = false;
    let didTakeoff = false;

    const s = this.state;
    const agility = this.species.agility * this.sensitivity;

    // Grounded / Perched Landed State — calm idle until player takes off
    if (s.isLanded) {
      s.vx = 0;
      s.vz = 0;
      s.vy = 0;
      s.forwardSpeed = 0;
      s.pitch = 0.04;
      s.roll *= Math.exp(-10 * dt);
      s.yaw = 0;
      s.isGliding = true;
      s.isDiving = false;
      s.isSkimming = false;
      s.canLand = false;
      s.flapIntensity = 0.02;
      s.wingPhase += 1.2 * dt;

      // Turn comfortably while perched
      if (Math.abs(input.steerX) > 0.05) {
        s.heading -= input.steerX * 1.45 * dt;
      }

      const groundY = Math.max(terrainHeightAtBird, hasWater ? waterLevel : -999);
      s.y = groundY + 0.48;

      // Takeoff when player flaps or climbs!
      if (input.flapJustPressed || input.holdingLift || input.pitchInput > 0.35 || input.climbBurstJustPressed) {
        s.isLanded = false;
        s.vy = 14.5 * this.species.liftPower;
        s.forwardSpeed = Math.max(26, this.species.baseSpeed * 0.78);
        this.flapBurstTimer = 0.38;
        s.y += 0.65;
        didFlap = true;
        didTakeoff = true;
      }
      return { didFlap, didEvade, didPulloutBoost, didLand, didTakeoff };
    }

    // 360-Degree Free Heading Steering (like Minecraft Elytra / Open-World Flight)
    const turnRate = (s.isAirbraking ? 1.85 : 1.42) * agility;
    s.heading -= input.steerX * turnRate * dt;

    const fwdX = -Math.sin(s.heading);
    const fwdZ = -Math.cos(s.heading);
    const rightX = Math.cos(s.heading);
    const rightZ = -Math.sin(s.heading);

    s.isAirbraking = input.airbrakeHeld;

    // Progressive gentle speed ramp with distance
    const speedRamp = 1 + Math.min(0.4, s.totalDistanceFlown / 6000);
    const cruiseSpeed = this.species.baseSpeed * speedRamp * this.turboMultiplier;

    if (s.machBoostTimer > 0) {
      s.machBoostTimer = Math.max(0, s.machBoostTimer - dt);
    }

    // Tap Flap
    if (input.flapJustPressed) {
      this.flapBurstTimer = 0.28;
      const kineticLift = s.kineticEnergy > 0.35 ? 1 + s.kineticEnergy * 0.45 : 1;
      s.vy = Math.max(s.vy + 7.8 * this.species.liftPower * kineticLift, 10.5 * this.species.liftPower);
      if (s.kineticEnergy > 0.48) {
        s.machBoostTimer = Math.max(s.machBoostTimer, 1.45 * s.kineticEnergy);
        s.kineticEnergy *= 0.25;
        didPulloutBoost = true;
      }
      didFlap = true;
    }

    // Hold Lift vs Glide vs Dive
    if (input.holdingLift) {
      s.vy += 24 * this.species.liftPower * dt;
      s.flapIntensity = clamp(s.flapIntensity + dt * 5.5, 0, 1);
      s.isGliding = false;
    } else if (this.flapBurstTimer > 0) {
      this.flapBurstTimer -= dt;
      s.flapIntensity = clamp(s.flapIntensity + dt * 6, 0, 1);
      s.isGliding = false;
    } else {
      const gravity = input.pitchInput < -0.1 ? 18.0 : s.isAirbraking ? 5.2 : 7.8;
      s.vy -= gravity * dt;
      s.flapIntensity = clamp(s.flapIntensity - dt * 3.8, s.isAirbraking ? 0.55 : 0.08, 1);
      s.isGliding = true;
    }

    if (Math.abs(input.pitchInput) > 0.05) {
      s.vy += input.pitchInput * 24 * this.species.liftPower * dt;
    }

    // Evasive Maneuvers aligned to current 360-degree heading
    if (s.evadeTimer <= 0) {
      if (input.dodgeLeftJustPressed && canSpendStamina(10)) {
        s.evadeType = 'dodge_left';
        s.evadeTimer = 0.38;
        this.evadeLateralVel = -42 * agility;
        s.forwardSpeed = Math.min(92, s.forwardSpeed + 6);
        didEvade = true;
      } else if (input.dodgeRightJustPressed && canSpendStamina(10)) {
        s.evadeType = 'dodge_right';
        s.evadeTimer = 0.38;
        this.evadeLateralVel = 42 * agility;
        s.forwardSpeed = Math.min(92, s.forwardSpeed + 6);
        didEvade = true;
      } else if (input.barrelRollJustPressed && canSpendStamina(14)) {
        s.evadeType = 'barrel_roll';
        s.evadeTimer = 0.42;
        s.barrelRollAngle = 0;
        this.evadeLateralVel = (input.steerX !== 0 ? Math.sign(input.steerX) : 1) * 24 * agility;
        s.forwardSpeed = Math.min(92, s.forwardSpeed + 8);
        didEvade = true;
      } else if (input.diveBurstJustPressed && canSpendStamina(9)) {
        s.evadeType = 'dive_burst';
        s.evadeTimer = 0.36;
        s.vy = -29;
        s.forwardSpeed = Math.min(92, s.forwardSpeed + 9);
        s.kineticEnergy = clamp(s.kineticEnergy + 0.32, 0, 1);
        didEvade = true;
      } else if (input.climbBurstJustPressed && canSpendStamina(10)) {
        s.evadeType = 'climb_burst';
        s.evadeTimer = 0.38;
        s.vy = 27 * this.species.liftPower;
        s.forwardSpeed = Math.min(92, s.forwardSpeed + 4);
        didEvade = true;
      }
    }

    if (s.evadeTimer > 0) {
      s.evadeTimer = Math.max(0, s.evadeTimer - dt);
      s.isEvading = true;
      if (s.evadeType === 'barrel_roll') {
        s.barrelRollAngle += ((Math.PI * 2) / 0.42) * dt;
      }
      this.evadeLateralVel *= Math.exp(-4.2 * dt);
      if (s.evadeTimer <= 0) {
        s.isEvading = false;
        s.evadeType = 'none';
        s.barrelRollAngle = 0;
        this.evadeLateralVel = 0;
      }
    } else {
      s.isEvading = false;
    }

    // Dive-to-Soar Kinetic Energy
    if (s.vy < -5) {
      s.kineticEnergy = clamp(s.kineticEnergy + Math.abs(s.vy) * 0.018 * dt, 0, 1);
    } else if (s.vy > 4 && s.kineticEnergy > 0.55) {
      s.machBoostTimer = Math.max(s.machBoostTimer, 1.35 * s.kineticEnergy);
      s.kineticEnergy *= 0.25;
      didPulloutBoost = true;
    } else {
      s.kineticEnergy = clamp(s.kineticEnergy - 0.14 * dt, 0, 1);
    }

    const effectiveFloor = Math.max(terrainHeightAtBird, hasWater ? waterLevel : -999);
    const agl = s.y - effectiveFloor;
    s.isSkimming = agl <= 4.8 && agl >= 1.2 && s.forwardSpeed >= 30;

    // Airspeed calculation (Airbrake slows smoothly down to ~14 m/s for landing approaches!)
    const diveSpeedBonus = clamp(-s.vy * 0.55, -5, 22);
    const machBonus = s.machBoostTimer > 0 ? 15 : 0;
    const skimBonus = s.isSkimming ? 7 : 0;
    const brakeTarget = s.isAirbraking ? 14 : cruiseSpeed + diveSpeedBonus + machBonus + skimBonus;
    const targetForward = clamp(brakeTarget, s.isAirbraking ? 13 : 24, 92);
    s.forwardSpeed += (targetForward - s.forwardSpeed) * Math.min(1, (s.isAirbraking ? 5.5 : 3.8) * dt);

    // Auto-level subtle cruise
    if (this.autoLevelAssist && !input.holdingLift && Math.abs(input.pitchInput) < 0.05 && s.evadeTimer <= 0 && !s.isAirbraking) {
      s.vy += (-0.8 - s.vy) * Math.min(1, 1.3 * dt);
    }
    s.vy = clamp(s.vy, -34, 32);

    // World velocity from heading + lateral evade + knockback
    s.vx = fwdX * s.forwardSpeed + rightX * this.evadeLateralVel + this.knockbackVx;
    s.vz = fwdZ * s.forwardSpeed + rightZ * this.evadeLateralVel + this.knockbackVz;
    s.vy += this.knockbackVy * dt * 5;

    this.knockbackVx *= Math.exp(-5.5 * dt);
    this.knockbackVy *= Math.exp(-5.5 * dt);
    this.knockbackVz *= Math.exp(-5.5 * dt);

    const prevX = s.x;
    const prevZ = s.z;
    s.x += s.vx * dt;
    s.y += s.vy * dt;
    s.z += s.vz * dt;
    s.totalDistanceFlown += Math.hypot(s.x - prevX, s.z - prevZ);

    // Guided Landing Check: calm descent near solid ground/plateau flares & perches cleanly
    const isDryLand = !hasWater || terrainHeightAtBird >= waterLevel - 0.05;
    const landingZone = isDryLand && terrainSlopeAtBird < 0.72;
    const newAgl = s.y - terrainHeightAtBird;
    s.canLand = landingZone && newAgl < 6.5 && (s.isAirbraking || (s.forwardSpeed < 34 && s.vy > -8.5));

    if (
      landingZone &&
      newAgl <= 1.2 &&
      (s.isAirbraking || (s.vy > -7.8 && s.forwardSpeed < 32))
    ) {
      s.isLanded = true;
      s.y = terrainHeightAtBird + 0.48;
      s.vy = 0;
      s.vx = 0;
      s.vz = 0;
      s.forwardSpeed = 0;
      s.wingSweep = 0;
      didLand = true;
    }

    if (s.y > 92) {
      s.y = 92;
      if (s.vy > 0) s.vy = -2;
    }

    // Visual Orientation & Swept-Wing Peregrine Tuck
    const evadeRollSnap =
      s.evadeType === 'dodge_left'
        ? 0.52
        : s.evadeType === 'dodge_right'
        ? -0.52
        : 0;
    const targetPitch = clamp(s.vy / Math.max(16, s.forwardSpeed), -0.72, 0.65) + (s.isAirbraking ? 0.22 : 0);
    const targetRoll = clamp(-input.steerX * 0.74 - this.evadeLateralVel * 0.02 + evadeRollSnap, -1.18, 1.18);
    const targetYaw = clamp(-input.steerX * 0.16, -0.25, 0.25);

    const targetSweep = s.isAirbraking
      ? 0
      : s.evadeType === 'dive_burst'
      ? 0.96
      : s.evadeType === 'barrel_roll'
      ? 0.78
      : s.evadeType === 'dodge_left' || s.evadeType === 'dodge_right'
      ? 0.62
      : s.vy < -6
      ? clamp((-s.vy - 6) / 22, 0, 0.86)
      : s.machBoostTimer > 0
      ? 0.34
      : 0.06;

    s.pitch += (targetPitch - s.pitch) * Math.min(1, 10.5 * dt);
    s.roll += (targetRoll - s.roll) * Math.min(1, 12.0 * dt);
    s.yaw += (targetYaw - s.yaw) * Math.min(1, 8.5 * dt);
    s.wingSweep += (targetSweep - s.wingSweep) * Math.min(1, 12.5 * dt);
    s.isDiving = s.pitch < -0.22;

    const flapSpeed = s.isGliding && !s.isAirbraking ? 2.2 : 12.0 + s.flapIntensity * 7.2;
    s.wingPhase += flapSpeed * dt;

    return { didFlap, didEvade, didPulloutBoost, didLand, didTakeoff };
  }
}

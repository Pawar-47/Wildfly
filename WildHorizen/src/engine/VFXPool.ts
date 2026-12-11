import * as THREE from 'three';

interface PooledParticle {
  sprite: THREE.Sprite;
  vx: number;
  vy: number;
  vz: number;
  life: number;
  maxLife: number;
  baseScale: number;
  active: boolean;
}

class WingtipRibbon {
  public mesh: THREE.Mesh;
  private points: THREE.Vector3[] = [];
  private positions: Float32Array;
  private colors: Float32Array;
  private readonly maxPts = 22;
  private halfWidth = 0.045;
  private color = new THREE.Color(0xeef6ff);

  constructor(scene: THREE.Scene) {
    for (let i = 0; i < this.maxPts; i++) {
      this.points.push(new THREE.Vector3());
    }
    this.positions = new Float32Array(this.maxPts * 2 * 3);
    this.colors = new Float32Array(this.maxPts * 2 * 3);

    const indices: number[] = [];
    for (let i = 0; i < this.maxPts - 1; i++) {
      const a = i * 2;
      const b = a + 1;
      const c = a + 2;
      const d = a + 3;
      indices.push(a, c, b, b, c, d);
    }

    const geo = new THREE.BufferGeometry();
    geo.setAttribute('position', new THREE.BufferAttribute(this.positions, 3));
    geo.setAttribute('color', new THREE.BufferAttribute(this.colors, 3));
    geo.setIndex(indices);

    const mat = new THREE.MeshBasicMaterial({
      vertexColors: true,
      transparent: true,
      opacity: 0.2,
      side: THREE.DoubleSide,
      depthWrite: false,
      blending: THREE.NormalBlending,
    });

    this.mesh = new THREE.Mesh(geo, mat);
    this.mesh.frustumCulled = false;
    scene.add(this.mesh);
  }

  public setColor(color: THREE.Color): void {
    this.color.copy(color).lerp(new THREE.Color(0xf1f5f9), 0.55);
  }

  public reset(x: number, y: number, z: number): void {
    for (let i = 0; i < this.maxPts; i++) {
      this.points[i].set(x, y, z);
    }
    this.rebuildGeometry();
  }

  public pushPoint(x: number, y: number, z: number, active: boolean): void {
    for (let i = this.maxPts - 1; i > 0; i--) {
      this.points[i].copy(this.points[i - 1]);
    }
    this.points[0].set(x, y, z);
    this.halfWidth = active ? 0.055 : 0.018;
    this.rebuildGeometry(active ? 1.0 : 0.35);
  }

  private rebuildGeometry(intensity = 1.0): void {
    for (let i = 0; i < this.maxPts; i++) {
      const t = 1 - i / (this.maxPts - 1);
      const w = this.halfWidth * t;
      const p = this.points[i];
      const idxA = i * 6;
      const idxB = idxA + 3;

      this.positions[idxA] = p.x - w;
      this.positions[idxA + 1] = p.y;
      this.positions[idxA + 2] = p.z;

      this.positions[idxB] = p.x + w;
      this.positions[idxB + 1] = p.y;
      this.positions[idxB + 2] = p.z;

      const fade = t * t * intensity;
      this.colors[idxA] = this.color.r * fade;
      this.colors[idxA + 1] = this.color.g * fade;
      this.colors[idxA + 2] = this.color.b * fade;
      this.colors[idxB] = this.color.r * fade;
      this.colors[idxB + 1] = this.color.g * fade;
      this.colors[idxB + 2] = this.color.b * fade;
    }
    this.mesh.geometry.attributes.position.needsUpdate = true;
    this.mesh.geometry.attributes.color.needsUpdate = true;
  }

  public dispose(): void {
    this.mesh.geometry.dispose();
    (this.mesh.material as THREE.Material).dispose();
  }
}

export class VFXPool {
  private particles: PooledParticle[] = [];
  private leftRibbon: WingtipRibbon;
  private rightRibbon: WingtipRibbon;
  private trailColor = new THREE.Color(0xeef6ff);

  private softTex: THREE.CanvasTexture;
  private projectileGroup = new THREE.Group();
  private projectilePool: THREE.Mesh[] = [];
  private companionMesh: THREE.Group;

  constructor(scene: THREE.Scene, softParticleTex?: THREE.CanvasTexture) {
    this.softTex = softParticleTex ?? VFXPool.createSoftPuffTex();

    for (let i = 0; i < 84; i++) {
      const mat = new THREE.SpriteMaterial({
        map: this.softTex,
        color: 0xffffff,
        transparent: true,
        opacity: 0.75,
        depthWrite: false,
      });
      const sprite = new THREE.Sprite(mat);
      sprite.visible = false;
      scene.add(sprite);
      this.particles.push({
        sprite,
        vx: 0,
        vy: 0,
        vz: 0,
        life: 0,
        maxLife: 1,
        baseScale: 0.7,
        active: false,
      });
    }

    // Subtle aerodynamic wingtip condensation wisps (zero neon circles)
    this.leftRibbon = new WingtipRibbon(scene);
    this.rightRibbon = new WingtipRibbon(scene);

    // Projectile pool (sleek aerodynamic feather darts)
    scene.add(this.projectileGroup);
    const projGeo = new THREE.ConeGeometry(0.14, 1.35, 6);
    projGeo.rotateX(-Math.PI / 2);
    for (let i = 0; i < 18; i++) {
      const m = new THREE.Mesh(
        projGeo,
        new THREE.MeshStandardMaterial({ color: 0xe6d5b8, roughness: 0.55 })
      );
      m.visible = false;
      this.projectileGroup.add(m);
      this.projectilePool.push(m);
    }

    // Natural Peregrine Wingmate Companion Bird
    this.companionMesh = new THREE.Group();
    const cBody = new THREE.Mesh(
      new THREE.ConeGeometry(0.22, 1.05, 10),
      new THREE.MeshStandardMaterial({ color: 0x475569, roughness: 0.65 })
    );
    cBody.rotation.x = -Math.PI / 2;

    const wingShape = new THREE.Shape();
    wingShape.moveTo(0, 0.25);
    wingShape.lineTo(1.15, -0.05);
    wingShape.lineTo(0.8, -0.35);
    wingShape.lineTo(0, -0.2);
    wingShape.closePath();
    const cWingGeo = new THREE.ExtrudeGeometry(wingShape, { depth: 0.03, bevelEnabled: false });
    cWingGeo.rotateX(-Math.PI / 2);

    const cWingMat = new THREE.MeshStandardMaterial({ color: 0x64748b, roughness: 0.65 });
    const rightCWing = new THREE.Mesh(cWingGeo, cWingMat);
    const leftCWing = new THREE.Mesh(cWingGeo, cWingMat);
    leftCWing.scale.x = -1;
    this.companionMesh.add(cBody, rightCWing, leftCWing);
    this.companionMesh.visible = false;
    scene.add(this.companionMesh);
  }

  private static createSoftPuffTex(): THREE.CanvasTexture {
    const c = document.createElement('canvas');
    c.width = 64;
    c.height = 64;
    const ctx = c.getContext('2d')!;
    const g = ctx.createRadialGradient(32, 32, 2, 32, 32, 30);
    g.addColorStop(0, 'rgba(255,255,255,0.9)');
    g.addColorStop(0.45, 'rgba(255,255,255,0.45)');
    g.addColorStop(1, 'rgba(255,255,255,0)');
    ctx.fillStyle = g;
    ctx.fillRect(0, 0, 64, 64);
    const t = new THREE.CanvasTexture(c);
    t.colorSpace = THREE.SRGBColorSpace;
    return t;
  }

  public setTrailColor(hexStr: string): void {
    this.trailColor.set(hexStr);
    this.leftRibbon.setColor(this.trailColor);
    this.rightRibbon.setColor(this.trailColor);
  }

  public resetTrails(x: number, y: number, z: number): void {
    this.leftRibbon.reset(x, y, z);
    this.rightRibbon.reset(x, y, z);
  }

  public spawnBurst(x: number, y: number, z: number, colorHex: string | number, count = 10, speed = 12): void {
    let spawned = 0;
    for (const p of this.particles) {
      if (p.active) continue;
      p.active = true;
      p.life = 0.4 + Math.random() * 0.35;
      p.maxLife = p.life;
      p.vx = (Math.random() - 0.5) * speed;
      p.vy = (Math.random() - 0.3) * speed;
      p.vz = (Math.random() - 0.5) * speed;
      p.baseScale = 0.55 + Math.random() * 0.55;
      p.sprite.position.set(x, y, z);
      p.sprite.scale.setScalar(p.baseScale);
      const mat = p.sprite.material as THREE.SpriteMaterial;
      mat.color.set(colorHex);
      mat.opacity = 0.72;
      p.sprite.visible = true;
      spawned++;
      if (spawned >= count) break;
    }
  }

  public spawnShockwave(x: number, y: number, z: number, colorHex: string | number, _maxScale = 18): void {
    // Soft expanding atmospheric gust mist instead of circular geometry rings
    this.spawnBurst(x, y, z, colorHex, 14, 18);
  }

  public pushWingtipRibbons(
    lx: number,
    ly: number,
    lz: number,
    rx: number,
    ry: number,
    rz: number,
    boostActive: boolean
  ): void {
    this.leftRibbon.pushPoint(lx, ly, lz, boostActive);
    this.rightRibbon.pushPoint(rx, ry, rz, boostActive);
  }

  public syncProjectiles(
    projectiles: { x: number; y: number; z: number; colorHex: string }[]
  ): void {
    for (let i = 0; i < this.projectilePool.length; i++) {
      const m = this.projectilePool[i];
      if (i < projectiles.length) {
        const p = projectiles[i];
        m.visible = true;
        m.position.set(p.x, p.y, p.z);
        (m.material as THREE.MeshStandardMaterial).color.set(p.colorHex);
      } else {
        m.visible = false;
      }
    }
  }

  public updateCompanion(active: boolean, playerX: number, playerY: number, playerZ: number, elapsed: number): void {
    this.companionMesh.visible = active;
    if (active) {
      this.companionMesh.position.set(
        playerX + Math.cos(elapsed * 2.5) * 4.5,
        playerY + 1.8 + Math.sin(elapsed * 3.2) * 0.8,
        playerZ - 2.5
      );
      this.companionMesh.rotation.z = Math.sin(elapsed * 2.5) * 0.35;
    }
  }

  public update(dt: number): void {
    for (const p of this.particles) {
      if (!p.active) continue;
      p.life -= dt;
      if (p.life <= 0) {
        p.active = false;
        p.sprite.visible = false;
        continue;
      }
      p.sprite.position.x += p.vx * dt;
      p.sprite.position.y += p.vy * dt;
      p.sprite.position.z += p.vz * dt;
      p.vx *= Math.exp(-2.8 * dt);
      p.vy *= Math.exp(-2.8 * dt);
      p.vz *= Math.exp(-2.8 * dt);
      const t = p.life / p.maxLife;
      p.sprite.scale.setScalar(p.baseScale * (1.4 - t * 0.4));
      (p.sprite.material as THREE.SpriteMaterial).opacity = t * 0.65;
    }
  }

  public dispose(): void {
    this.particles.forEach((p) => (p.sprite.material as THREE.Material).dispose());
    this.leftRibbon.dispose();
    this.rightRibbon.dispose();
  }
}

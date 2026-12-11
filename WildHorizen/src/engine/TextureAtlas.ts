import * as THREE from 'three';

export interface ProceduralTextureSet {
  featherMap: THREE.CanvasTexture;
  featherBumpMap: THREE.CanvasTexture;
  terrainDetailMap: THREE.CanvasTexture;
  terrainBumpMap: THREE.CanvasTexture;
  rockDetailMap: THREE.CanvasTexture;
  rockBumpMap: THREE.CanvasTexture;
  waterNormalMap: THREE.CanvasTexture;
  radialParticleMap: THREE.CanvasTexture;
  barkMap: THREE.CanvasTexture;
  dispose: () => void;
}

export function createProceduralTextureSet(maxAnisotropy: number): ProceduralTextureSet {
  const featherMap = buildFeatherTexture(maxAnisotropy);
  const featherBumpMap = buildFeatherBumpTexture(maxAnisotropy);
  const terrainDetailMap = buildTerrainDetailTexture(maxAnisotropy);
  const terrainBumpMap = buildTerrainBumpTexture(maxAnisotropy);
  const rockDetailMap = buildRockDetailTexture(maxAnisotropy);
  const rockBumpMap = buildRockBumpTexture(maxAnisotropy);
  const waterNormalMap = buildWaterRippleNormalTexture(maxAnisotropy);
  const radialParticleMap = buildRadialParticleTexture();
  const barkMap = buildBarkTexture(maxAnisotropy);

  return {
    featherMap,
    featherBumpMap,
    terrainDetailMap,
    terrainBumpMap,
    rockDetailMap,
    rockBumpMap,
    waterNormalMap,
    radialParticleMap,
    barkMap,
    dispose: () => {
      featherMap.dispose();
      featherBumpMap.dispose();
      terrainDetailMap.dispose();
      terrainBumpMap.dispose();
      rockDetailMap.dispose();
      rockBumpMap.dispose();
      waterNormalMap.dispose();
      radialParticleMap.dispose();
      barkMap.dispose();
    },
  };
}

function tileHash(x: number, y: number, seed: number): number {
  const n = Math.sin(x * 127.1 + y * 311.7 + seed * 74.7) * 43758.5453123;
  return n - Math.floor(n);
}

function tileValueNoise(x: number, y: number, period: number, seed: number): number {
  const xi = Math.floor(x);
  const yi = Math.floor(y);
  const xf = x - xi;
  const yf = y - yi;
  const u = xf * xf * (3 - 2 * xf);
  const v = yf * yf * (3 - 2 * yf);
  const x0 = ((xi % period) + period) % period;
  const y0 = ((yi % period) + period) % period;
  const x1 = (x0 + 1) % period;
  const y1 = (y0 + 1) % period;

  const a = tileHash(x0, y0, seed);
  const b = tileHash(x1, y0, seed);
  const c = tileHash(x0, y1, seed);
  const d = tileHash(x1, y1, seed);

  return (a * (1 - u) + b * u) * (1 - v) + (c * (1 - u) + d * u) * v;
}

// High-definition 512x512 overlapping anatomical feather plumage map with barbules, rachis & melanin tips
function buildFeatherTexture(anisotropy: number): THREE.CanvasTexture {
  const size = 512;
  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const ctx = canvas.getContext('2d')!;

  ctx.fillStyle = '#cfcfcf';
  ctx.fillRect(0, 0, size, size);

  const rows = 14;
  const cols = 10;
  const rowH = size / rows;
  const colW = size / cols;

  for (let r = -1; r <= rows; r++) {
    const y = r * rowH;
    const offset = (r % 2) * (colW * 0.5);
    for (let c = -1; c <= cols; c++) {
      const cx = c * colW + offset;
      const tone = 204 + Math.round((tileHash(c + 9, r + 9, 17) - 0.5) * 48);

      const grad = ctx.createRadialGradient(cx, y - rowH * 0.12, 2, cx, y + rowH * 0.12, colW * 0.68);
      grad.addColorStop(0, `rgb(${Math.min(255, tone + 34)},${Math.min(255, tone + 34)},${Math.min(255, tone + 34)})`);
      grad.addColorStop(0.68, `rgb(${tone},${tone},${tone})`);
      grad.addColorStop(0.92, `rgb(${Math.max(110, tone - 52)},${Math.max(110, tone - 52)},${Math.max(110, tone - 52)})`);
      grad.addColorStop(1, `rgb(${Math.max(85, tone - 72)},${Math.max(85, tone - 72)},${Math.max(85, tone - 72)})`);

      ctx.fillStyle = grad;
      ctx.beginPath();
      ctx.ellipse(cx, y, colW * 0.56, rowH * 0.78, 0, 0, Math.PI * 2);
      ctx.fill();

      // Inter-feather shadow rim
      ctx.strokeStyle = 'rgba(20, 24, 34, 0.28)';
      ctx.lineWidth = 1.4;
      ctx.stroke();

      // Central keratin quill shaft (rachis)
      ctx.strokeStyle = 'rgba(255, 255, 255, 0.42)';
      ctx.lineWidth = 1.3;
      ctx.beginPath();
      ctx.moveTo(cx, y - rowH * 0.56);
      ctx.lineTo(cx, y + rowH * 0.54);
      ctx.stroke();

      // Fine angled feather barbs radiating from shaft
      ctx.strokeStyle = 'rgba(30, 36, 48, 0.16)';
      ctx.lineWidth = 0.9;
      for (let b = -5; b <= 5; b++) {
        if (b === 0) continue;
        const by = y + b * (rowH * 0.09);
        ctx.beginPath();
        ctx.moveTo(cx, by);
        ctx.lineTo(cx - colW * 0.36, by + rowH * 0.16);
        ctx.moveTo(cx, by);
        ctx.lineTo(cx + colW * 0.36, by + rowH * 0.16);
        ctx.stroke();
      }
    }
  }

  const tex = new THREE.CanvasTexture(canvas);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.wrapS = THREE.RepeatWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.repeat.set(2, 2);
  tex.anisotropy = anisotropy;
  return tex;
}

function buildFeatherBumpTexture(anisotropy: number): THREE.CanvasTexture {
  const size = 512;
  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const ctx = canvas.getContext('2d')!;

  ctx.fillStyle = '#5c5c5c';
  ctx.fillRect(0, 0, size, size);

  const rows = 14;
  const cols = 10;
  const rowH = size / rows;
  const colW = size / cols;

  for (let r = -1; r <= rows; r++) {
    const y = r * rowH;
    const offset = (r % 2) * (colW * 0.5);
    for (let c = -1; c <= cols; c++) {
      const cx = c * colW + offset;
      const grad = ctx.createRadialGradient(cx, y - rowH * 0.1, 2, cx, y, colW * 0.66);
      grad.addColorStop(0, 'rgb(235,235,235)');
      grad.addColorStop(0.75, 'rgb(155,155,155)');
      grad.addColorStop(1, 'rgb(48,48,48)');
      ctx.fillStyle = grad;
      ctx.beginPath();
      ctx.ellipse(cx, y, colW * 0.56, rowH * 0.78, 0, 0, Math.PI * 2);
      ctx.fill();

      // Raised quill ridge
      ctx.strokeStyle = 'rgb(250,250,250)';
      ctx.lineWidth = 1.6;
      ctx.beginPath();
      ctx.moveTo(cx, y - rowH * 0.52);
      ctx.lineTo(cx, y + rowH * 0.52);
      ctx.stroke();
    }
  }

  const tex = new THREE.CanvasTexture(canvas);
  tex.colorSpace = THREE.NoColorSpace;
  tex.wrapS = THREE.RepeatWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.repeat.set(2, 2);
  tex.anisotropy = anisotropy;
  return tex;
}

function buildTerrainDetailTexture(anisotropy: number): THREE.CanvasTexture {
  const size = 512;
  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const ctx = canvas.getContext('2d')!;
  const img = ctx.createImageData(size, size);
  const d = img.data;

  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      const n1 = tileValueNoise(x / 32, y / 32, 16, 11);
      const n2 = tileValueNoise(x / 8, y / 8, 64, 29);
      const blade = tileValueNoise(x / 2, y / 3, 256, 47);
      const grain = tileHash(x, y, 53);
      const val = Math.round(212 + (n1 * 0.36 + n2 * 0.3 + blade * 0.22 + grain * 0.12 - 0.5) * 74);
      const idx = (y * size + x) * 4;
      d[idx] = Math.min(255, val);
      d[idx + 1] = Math.min(255, val + 5);
      d[idx + 2] = Math.max(0, val - 5);
      d[idx + 3] = 255;
    }
  }
  ctx.putImageData(img, 0, 0);

  const tex = new THREE.CanvasTexture(canvas);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.wrapS = THREE.RepeatWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.repeat.set(14, 14);
  tex.anisotropy = anisotropy;
  return tex;
}

function buildTerrainBumpTexture(anisotropy: number): THREE.CanvasTexture {
  const size = 512;
  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const ctx = canvas.getContext('2d')!;
  const img = ctx.createImageData(size, size);
  const d = img.data;

  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      const n1 = tileValueNoise(x / 24, y / 24, 21, 71);
      const n2 = tileValueNoise(x / 6, y / 6, 85, 89);
      const n3 = tileHash(x, y, 107);
      const val = Math.round((n1 * 0.4 + n2 * 0.38 + n3 * 0.22) * 255);
      const idx = (y * size + x) * 4;
      d[idx] = val;
      d[idx + 1] = val;
      d[idx + 2] = val;
      d[idx + 3] = 255;
    }
  }
  ctx.putImageData(img, 0, 0);

  const tex = new THREE.CanvasTexture(canvas);
  tex.colorSpace = THREE.NoColorSpace;
  tex.wrapS = THREE.RepeatWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.repeat.set(14, 14);
  tex.anisotropy = anisotropy;
  return tex;
}

function buildRockDetailTexture(anisotropy: number): THREE.CanvasTexture {
  const size = 512;
  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const ctx = canvas.getContext('2d')!;
  const img = ctx.createImageData(size, size);
  const d = img.data;

  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      const warp = tileValueNoise(x / 40, y / 40, 12, 131) * 22;
      const strata = Math.sin((y + warp) * 0.16) * 0.5 + 0.5;
      const grit = tileValueNoise(x / 10, y / 10, 51, 157);
      const cracks = Math.abs(tileValueNoise(x / 18, y / 18, 28, 211) - 0.5) * 2;
      const fine = tileHash(x, y, 193);
      const shade = Math.round(
        178 + (strata * 0.38 + grit * 0.28 + cracks * 0.2 + fine * 0.14 - 0.5) * 108
      );
      const idx = (y * size + x) * 4;
      d[idx] = Math.min(255, shade + 4);
      d[idx + 1] = shade;
      d[idx + 2] = Math.max(0, shade - 5);
      d[idx + 3] = 255;
    }
  }
  ctx.putImageData(img, 0, 0);

  const tex = new THREE.CanvasTexture(canvas);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.wrapS = THREE.RepeatWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.repeat.set(3, 4);
  tex.anisotropy = anisotropy;
  return tex;
}

function buildRockBumpTexture(anisotropy: number): THREE.CanvasTexture {
  const size = 512;
  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const ctx = canvas.getContext('2d')!;
  const img = ctx.createImageData(size, size);
  const d = img.data;

  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      const warp = tileValueNoise(x / 40, y / 40, 12, 131) * 22;
      const strata = Math.sin((y + warp) * 0.16) * 0.5 + 0.5;
      const cracks = Math.abs(tileValueNoise(x / 16, y / 16, 32, 211) - 0.5) * 2;
      const val = Math.round((strata * 0.52 + cracks * 0.48) * 255);
      const idx = (y * size + x) * 4;
      d[idx] = val;
      d[idx + 1] = val;
      d[idx + 2] = val;
      d[idx + 3] = 255;
    }
  }
  ctx.putImageData(img, 0, 0);

  const tex = new THREE.CanvasTexture(canvas);
  tex.colorSpace = THREE.NoColorSpace;
  tex.wrapS = THREE.RepeatWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.repeat.set(3, 4);
  tex.anisotropy = anisotropy;
  return tex;
}

function buildWaterRippleNormalTexture(anisotropy: number): THREE.CanvasTexture {
  const size = 256;
  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const ctx = canvas.getContext('2d')!;
  const img = ctx.createImageData(size, size);
  const d = img.data;

  const heightAt = (x: number, y: number) => {
    const w1 = Math.sin((x / size) * Math.PI * 8 + (y / size) * Math.PI * 4) * 0.35;
    const w2 = Math.cos((x / size) * Math.PI * 6 - (y / size) * Math.PI * 10) * 0.3;
    const w3 = tileValueNoise(x / 14, y / 14, 18, 307) * 0.55;
    return w1 + w2 + w3;
  };

  const strength = 2.9;
  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      const hl = heightAt(x - 1, y);
      const hr = heightAt(x + 1, y);
      const hd = heightAt(x, y - 1);
      const hu = heightAt(x, y + 1);
      const dx = (hl - hr) * strength;
      const dy = (hd - hu) * strength;
      const dz = 1.0;
      const invLen = 1 / Math.hypot(dx, dy, dz);
      const idx = (y * size + x) * 4;
      d[idx] = Math.round((dx * invLen * 0.5 + 0.5) * 255);
      d[idx + 1] = Math.round((dy * invLen * 0.5 + 0.5) * 255);
      d[idx + 2] = Math.round((dz * invLen * 0.5 + 0.5) * 255);
      d[idx + 3] = 255;
    }
  }
  ctx.putImageData(img, 0, 0);

  const tex = new THREE.CanvasTexture(canvas);
  tex.colorSpace = THREE.NoColorSpace;
  tex.wrapS = THREE.RepeatWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.repeat.set(6, 6);
  tex.anisotropy = anisotropy;
  return tex;
}

function buildRadialParticleTexture(): THREE.CanvasTexture {
  const canvas = document.createElement('canvas');
  canvas.width = 64;
  canvas.height = 64;
  const ctx = canvas.getContext('2d')!;

  const grad = ctx.createRadialGradient(32, 32, 2, 32, 32, 30);
  grad.addColorStop(0, 'rgba(255,255,255,1)');
  grad.addColorStop(0.45, 'rgba(255,255,255,0.65)');
  grad.addColorStop(1, 'rgba(255,255,255,0)');
  ctx.fillStyle = grad;
  ctx.fillRect(0, 0, 64, 64);

  const tex = new THREE.CanvasTexture(canvas);
  tex.colorSpace = THREE.SRGBColorSpace;
  return tex;
}

function buildBarkTexture(anisotropy: number): THREE.CanvasTexture {
  const size = 256;
  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const ctx = canvas.getContext('2d')!;

  ctx.fillStyle = '#c4b8ac';
  ctx.fillRect(0, 0, size, size);

  for (let x = 0; x < size; x += 4) {
    const furrow = Math.sin(x * 0.25) * 0.5 + 0.5;
    ctx.fillStyle =
      x % 8 === 0
        ? `rgba(34,22,14,${0.22 + furrow * 0.16})`
        : 'rgba(255,250,242,0.11)';
    ctx.fillRect(x, 0, 2, size);
  }
  for (let i = 0; i < 160; i++) {
    ctx.fillStyle = i % 5 === 0 ? 'rgba(65,92,48,0.16)' : 'rgba(28,18,10,0.22)';
    ctx.fillRect((i * 41) % size, (i * 73) % size, 3, 18);
  }

  const tex = new THREE.CanvasTexture(canvas);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.wrapS = THREE.RepeatWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.anisotropy = anisotropy;
  return tex;
}

import * as THREE from 'three';
import { BiomeBlend, DayNightState } from '../core/BiomeManager';
import { WeatherType } from '../core/types';
import { ProceduralTextureSet } from './TextureAtlas';

const _skyTop = new THREE.Color();
const _skyHoriz = new THREE.Color();
const _tint = new THREE.Color();
const _fogColor = new THREE.Color();
const _sunColor = new THREE.Color();
const _sunDir = new THREE.Vector3();

export class SkyAndWeatherRenderer {
  private sunLight: THREE.DirectionalLight;
  private hemiLight: THREE.HemisphereLight;
  private rimLight: THREE.DirectionalLight;
  private skyMat: THREE.ShaderMaterial;
  private skyDome: THREE.Mesh;
  private cloudGroup = new THREE.Group();
  private clouds: { group: THREE.Group; speed: number }[] = [];
  private cloudGeo: THREE.BufferGeometry;
  private cloudMat: THREE.ShaderMaterial;
  private weatherPoints: THREE.Points;
  private weatherPositions: Float32Array;
  private weatherMat: THREE.PointsMaterial;
  private weatherCount = 300;

  private totalTime = 0;

  constructor(scene: THREE.Scene, textures: ProceduralTextureSet, isSoftwareGl: boolean) {
    // 1. Calibrated Natural Sunlight Key
    this.sunLight = new THREE.DirectionalLight(0xfff3d6, 2.35);
    this.sunLight.position.set(45, 78, 25);
    this.sunLight.castShadow = !isSoftwareGl;
    this.sunLight.shadow.mapSize.set(isSoftwareGl ? 512 : 1024, isSoftwareGl ? 512 : 1024);
    const d = 62;
    this.sunLight.shadow.camera.left = -d;
    this.sunLight.shadow.camera.right = d;
    this.sunLight.shadow.camera.top = d;
    this.sunLight.shadow.camera.bottom = -d;
    this.sunLight.shadow.camera.near = 5;
    this.sunLight.shadow.camera.far = 230;
    this.sunLight.shadow.bias = -0.0004;
    this.sunLight.shadow.normalBias = 0.025;
    scene.add(this.sunLight);
    scene.add(this.sunLight.target);

    // 2. Sky-to-Ground Atmospheric Hemisphere Fill
    this.hemiLight = new THREE.HemisphereLight(0x9ec9e2, 0x2f4832, 0.72);
    scene.add(this.hemiLight);

    // 3. Soft Atmospheric Rim Backlight for Feather Definition
    this.rimLight = new THREE.DirectionalLight(0xc8e4f5, 0.78);
    this.rimLight.position.set(-28, 24, -65);
    scene.add(this.rimLight);

    // 4. Physical Rayleigh + Mie Atmospheric Sky Dome
    this.skyMat = new THREE.ShaderMaterial({
      side: THREE.BackSide,
      depthWrite: false,
      uniforms: {
        topColor: { value: new THREE.Color(0x265c96) },
        horizonColor: { value: new THREE.Color(0x9ec9e2) },
        sunColor: { value: new THREE.Color(0xfff3d6) },
        sunDir: { value: new THREE.Vector3(0.4, 0.45, -0.75).normalize() },
        nightAmount: { value: 0.0 },
        auroraAmount: { value: 0.0 },
        uTime: { value: 0.0 },
      },
      vertexShader: /* glsl */ `
        varying vec3 vLocalDir;
        void main() {
          vLocalDir = normalize(position);
          gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
        }
      `,
      fragmentShader: /* glsl */ `
        uniform vec3 topColor;
        uniform vec3 horizonColor;
        uniform vec3 sunColor;
        uniform vec3 sunDir;
        uniform float nightAmount;
        uniform float auroraAmount;
        uniform float uTime;
        varying vec3 vLocalDir;

        float hash31(vec3 p) {
          p = fract(p * 0.1031);
          p += dot(p, p.yzx + 33.33);
          return fract((p.x + p.y) * p.z);
        }

        float hash21(vec2 p) {
          return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
        }

        float noise2(vec2 p) {
          vec2 i = floor(p);
          vec2 f = fract(p);
          f = f * f * (3.0 - 2.0 * f);
          return mix(
            mix(hash21(i), hash21(i + vec2(1.0, 0.0)), f.x),
            mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), f.x),
            f.y
          );
        }

        float fbm2(vec2 p) {
          float v = 0.0;
          float a = 0.5;
          for (int i = 0; i < 4; i++) {
            v += a * noise2(p);
            p *= 2.04;
            a *= 0.5;
          }
          return v;
        }

        void main() {
          vec3 dir = normalize(vLocalDir);
          vec3 sDir = normalize(sunDir);

          float h = clamp(dir.y * 1.4, 0.0, 1.0);
          vec3 col = mix(horizonColor, topColor, pow(h, 0.58));

          float sunDot = max(dot(dir, sDir), 0.0);
          float wideScatter = pow(sunDot, 4.0) * 0.18 * (1.0 - nightAmount * 0.8);
          float mieHalo = pow(sunDot, 22.0) * 0.38 * (1.0 - nightAmount * 0.78);
          float corona = pow(sunDot, 170.0) * 0.65 * (1.0 - nightAmount * 0.82);
          float disc = smoothstep(0.9982, 0.9995, sunDot) * 1.45 * (1.0 - nightAmount * 0.85);
          col += sunColor * (wideScatter + mieHalo + corona + disc);

          float horizonBand = exp(-abs(dir.y) * 8.0) * 0.16;
          col += mix(horizonColor, sunColor, 0.5) * horizonBand * (1.0 - nightAmount * 0.55);

          if (dir.y > 0.03) {
            vec2 skyUv = dir.xz / (dir.y + 0.18) * 1.15 + vec2(uTime * 0.008, uTime * 0.004);
            float cirrus = smoothstep(0.52, 0.82, fbm2(skyUv * 2.1));
            float cirrusFade = smoothstep(0.03, 0.22, dir.y) * (1.0 - nightAmount * 0.75);
            vec3 cirrusCol = mix(vec3(0.94, 0.96, 0.98), sunColor, 0.28 + pow(sunDot, 6.0) * 0.35);
            col = mix(col, cirrusCol, cirrus * cirrusFade * 0.38);
          }

          if (auroraAmount > 0.02 && dir.y > 0.06) {
            vec2 aUv = dir.xz / (dir.y + 0.25) * 1.6 + vec2(uTime * 0.025, -uTime * 0.015);
            float ribbon = sin(aUv.x * 3.0 + fbm2(aUv) * 5.0) * 0.5 + 0.5;
            float curtain = pow(ribbon, 3.5) * smoothstep(0.06, 0.38, dir.y) * smoothstep(0.88, 0.25, dir.y);
            vec3 auroraCol = mix(vec3(0.22, 0.82, 0.65), vec3(0.42, 0.62, 0.95), noise2(aUv * 2.0));
            col += auroraCol * curtain * auroraAmount * 0.55;
          }

          if (nightAmount > 0.12 && dir.y > 0.04) {
            vec3 starCell = floor(dir * 290.0);
            float starVal = hash31(starCell);
            if (starVal > 0.9942) {
              float twinkle = 0.65 + 0.35 * sin(uTime * 3.0 + starVal * 90.0);
              col += vec3(0.88, 0.94, 1.0) * smoothstep(0.9942, 1.0, starVal) * twinkle * nightAmount * 1.25;
            }
          }

          if (dir.y < 0.0) {
            col = mix(col, horizonColor * 0.78, clamp(-dir.y * 4.0, 0.0, 1.0));
          }

          gl_FragColor = vec4(col, 1.0);
        }
      `,
    });
    this.skyDome = new THREE.Mesh(new THREE.SphereGeometry(560, 32, 20), this.skyMat);
    scene.add(this.skyDome);

    // 5. Soft Volumetric-Shaded Atmospheric Cloud Banks (Zero faceted marshmallow blobs)
    this.cloudGeo = this.createOrganicCloudPuffGeo();
    this.cloudMat = new THREE.ShaderMaterial({
      transparent: true,
      depthWrite: false,
      uniforms: {
        uSunDir: { value: new THREE.Vector3(0.4, 0.6, -0.5).normalize() },
        uLitColor: { value: new THREE.Color(0xf7f5f0) },
        uShadeColor: { value: new THREE.Color(0x6d849e) },
        uFogColor: { value: new THREE.Color(0xa6cede) },
      },
      vertexShader: /* glsl */ `
        varying vec3 vWorldNormal;
        varying vec3 vViewNormal;
        varying vec3 vWorldPos;
        void main() {
          vec4 wp = modelMatrix * vec4(position, 1.0);
          vWorldPos = wp.xyz;
          vWorldNormal = normalize(mat3(modelMatrix) * normal);
          vViewNormal = normalize(normalMatrix * normal);
          gl_Position = projectionMatrix * viewMatrix * wp;
        }
      `,
      fragmentShader: /* glsl */ `
        varying vec3 vWorldNormal;
        varying vec3 vViewNormal;
        varying vec3 vWorldPos;
        uniform vec3 uSunDir;
        uniform vec3 uLitColor;
        uniform vec3 uShadeColor;
        uniform vec3 uFogColor;

        void main() {
          float sunWrap = dot(vWorldNormal, normalize(uSunDir)) * 0.5 + 0.5;
          float topMix = clamp(vWorldNormal.y * 0.45 + 0.55, 0.0, 1.0);
          vec3 col = mix(uShadeColor, uLitColor, smoothstep(0.18, 0.86, sunWrap * 0.65 + topMix * 0.35));

          float edgeSoft = pow(abs(vViewNormal.z), 1.45);
          float dist = length(cameraPosition - vWorldPos);
          float distFade = 1.0 - smoothstep(180.0, 460.0, dist);
          col = mix(col, uFogColor, smoothstep(160.0, 440.0, dist) * 0.75);

          float alpha = edgeSoft * distFade * 0.76;
          if (alpha < 0.015) discard;
          gl_FragColor = vec4(col, alpha);
        }
      `,
    });

    for (let i = 0; i < 24; i++) {
      const cGroup = new THREE.Group();
      const puffs = 5 + (i % 3);
      for (let p = 0; p < puffs; p++) {
        const puff = new THREE.Mesh(this.cloudGeo, this.cloudMat);
        const angle = (p / puffs) * Math.PI * 2;
        const spread = p === 0 ? 0 : 4.8 + (p % 2) * 2.6;
        puff.position.set(
          Math.cos(angle) * spread * 1.45,
          Math.sin(p * 1.7) * 1.2 + (p === 0 ? 1.4 : 0),
          Math.sin(angle) * spread * 0.95
        );
        const s = p === 0 ? 9.2 : 5.8 + (p % 3) * 1.3;
        puff.scale.set(s * 1.35, s * 0.42, s * 1.05);
        cGroup.add(puff);
      }
      cGroup.position.set(
        ((i % 7) - 3) * 68 + (i % 2) * 22,
        62 + (i % 4) * 14,
        -i * 25
      );
      this.cloudGroup.add(cGroup);
      this.clouds.push({ group: cGroup, speed: 0.9 + (i % 3) * 0.5 });
    }
    scene.add(this.cloudGroup);

    // 6. Weather Particle Field (Active only during Rain/Snow/Sandstorm/Embers)
    this.weatherPositions = new Float32Array(this.weatherCount * 3);
    for (let i = 0; i < this.weatherCount; i++) {
      this.weatherPositions[i * 3] = (Math.random() - 0.5) * 90;
      this.weatherPositions[i * 3 + 1] = Math.random() * 52;
      this.weatherPositions[i * 3 + 2] = (Math.random() - 0.5) * 90;
    }
    const wGeo = new THREE.BufferGeometry();
    wGeo.setAttribute('position', new THREE.BufferAttribute(this.weatherPositions, 3));
    this.weatherMat = new THREE.PointsMaterial({
      size: 0.55,
      map: textures.radialParticleMap,
      transparent: true,
      opacity: 0.65,
      depthWrite: false,
      color: 0xffffff,
    });
    this.weatherPoints = new THREE.Points(wGeo, this.weatherMat);
    this.weatherPoints.frustumCulled = false;
    scene.add(this.weatherPoints);
  }

  private createOrganicCloudPuffGeo(): THREE.BufferGeometry {
    const geo = new THREE.SphereGeometry(1, 14, 10);
    const pos = geo.attributes.position;
    for (let i = 0; i < pos.count; i++) {
      const x = pos.getX(i);
      const y = pos.getY(i);
      const z = pos.getZ(i);
      const billow =
        1 +
        0.14 * Math.sin(x * 3.1 + z * 2.7) * Math.cos(y * 3.5) +
        0.08 * Math.cos(z * 4.2 - x * 2.9);
      const flatBottom = y < 0 ? y * 0.55 : y;
      pos.setXYZ(i, x * billow, flatBottom * billow, z * billow);
    }
    geo.computeVertexNormals();
    return geo;
  }

  public setShadowConfig(shadowQuality: 'off' | 'soft' | 'high', isSoftwareGl: boolean): void {
    this.sunLight.castShadow = !isSoftwareGl && shadowQuality !== 'off';
    const targetRes = shadowQuality === 'high' ? 2048 : 1024;
    if (!isSoftwareGl && this.sunLight.shadow.mapSize.width !== targetRes) {
      this.sunLight.shadow.mapSize.set(targetRes, targetRes);
      this.sunLight.shadow.map?.dispose();
      this.sunLight.shadow.map = null;
    }
  }

  public getSunDirection(): THREE.Vector3 {
    return _sunDir;
  }

  public getSunColor(): THREE.Color {
    return _sunColor;
  }

  public getSkyTopColor(): THREE.Color {
    return _skyTop;
  }

  public getSkyHorizonColor(): THREE.Color {
    return _skyHoriz;
  }

  public getFogColor(): THREE.Color {
    return _fogColor;
  }

  public update(
    dt: number,
    playerX: number,
    playerY: number,
    playerZ: number,
    blend: BiomeBlend,
    dayNight: DayNightState,
    weather: WeatherType,
    scene: THREE.Scene,
    effectsScale: number
  ): void {
    this.totalTime += dt;
    this.skyDome.position.set(playerX, 0, playerZ);

    const sunDist = 115;
    const sunX = Math.cos(dayNight.sunAzimuthRad) * sunDist * 0.65;
    const sunY = Math.max(16, Math.sin(dayNight.sunElevationRad) * sunDist + 34);
    const sunZ = -58;

    this.sunLight.position.set(playerX + sunX, sunY, playerZ + sunZ * 0.5);
    this.sunLight.target.position.set(playerX, playerY - 4, playerZ);
    this.sunLight.target.updateMatrixWorld();

    _sunDir.set(sunX, Math.sin(dayNight.sunElevationRad) * 90 + 20, sunZ).normalize();
    this.skyMat.uniforms.sunDir.value.copy(_sunDir);
    const nightAmt = dayNight.isNight ? 0.88 : Math.max(0, 1 - dayNight.ambientMultiplier);
    this.skyMat.uniforms.nightAmount.value = nightAmt;
    this.skyMat.uniforms.uTime.value = this.totalTime;

    const isAuroraBiome =
      blend.primary.id === 'frozen_highlands' || blend.primary.id === 'sky_kingdom';
    const targetAurora = isAuroraBiome ? Math.max(0.24, nightAmt * 0.85) : nightAmt * 0.22;
    this.skyMat.uniforms.auroraAmount.value +=
      (targetAurora - this.skyMat.uniforms.auroraAmount.value) * Math.min(1, dt * 1.5);

    _skyTop.setHex(blend.skyTopHex);
    _skyHoriz.setHex(blend.skyHorizonHex);
    _tint.setHex(dayNight.skyTintHex);
    _skyTop.multiply(_tint);
    _skyHoriz.multiply(_tint);

    this.skyMat.uniforms.topColor.value.copy(_skyTop);
    this.skyMat.uniforms.horizonColor.value.copy(_skyHoriz);

    _sunColor.setHex(blend.sunHex);
    this.skyMat.uniforms.sunColor.value.copy(_sunColor);
    this.sunLight.color.copy(_sunColor);
    this.sunLight.intensity = 2.35 * dayNight.ambientMultiplier;

    this.hemiLight.color.copy(_skyHoriz);
    this.hemiLight.groundColor.setHex(blend.groundPrimaryHex);
    this.hemiLight.intensity = 0.72 * Math.max(0.45, dayNight.ambientMultiplier);

    this.rimLight.color.copy(_skyHoriz).lerp(_sunColor, 0.35);
    this.rimLight.intensity = 0.78 * Math.max(0.5, dayNight.ambientMultiplier);

    _fogColor.setHex(blend.fogHex).multiply(_tint);
    if (scene.fog instanceof THREE.Fog) {
      scene.fog.color.copy(_fogColor);
      scene.fog.near = 175;
      scene.fog.far = 470;
    } else {
      scene.fog = new THREE.Fog(_fogColor.getHex(), 175, 470);
    }

    this.cloudMat.uniforms.uSunDir.value.copy(_sunDir);
    this.cloudMat.uniforms.uLitColor.value
      .setHex(0xffffff)
      .lerp(_sunColor, 0.28)
      .multiplyScalar(Math.max(0.42, dayNight.ambientMultiplier));
    this.cloudMat.uniforms.uShadeColor.value
      .copy(_skyTop)
      .lerp(_fogColor, 0.45)
      .multiplyScalar(Math.max(0.38, dayNight.ambientMultiplier));
    this.cloudMat.uniforms.uFogColor.value.copy(_fogColor);

    const cloudSpan = 300;
    for (const c of this.clouds) {
      c.group.position.x += dt * c.speed;
      if (c.group.position.x - playerX > cloudSpan) c.group.position.x -= cloudSpan * 2;
      if (c.group.position.x - playerX < -cloudSpan) c.group.position.x += cloudSpan * 2;
      if (c.group.position.z - playerZ > cloudSpan) c.group.position.z -= cloudSpan * 2;
      if (c.group.position.z - playerZ < -cloudSpan) c.group.position.z += cloudSpan * 2;
    }

    const showWeather = weather !== 'clear' && effectsScale > 0.2;
    this.weatherPoints.visible = showWeather;
    if (showWeather) {
      this.weatherPoints.position.set(playerX, playerY, playerZ);
      let fallSpeed = 18;
      let driftX = 4;
      if (weather === 'rain') {
        this.weatherMat.color.setHex(0xcbeafe);
        this.weatherMat.size = 0.4;
        fallSpeed = 34;
        driftX = -3;
      } else if (weather === 'snow') {
        this.weatherMat.color.setHex(0xf4f7fc);
        this.weatherMat.size = 0.65;
        fallSpeed = 7.5;
        driftX = 5;
      } else if (weather === 'sandstorm') {
        this.weatherMat.color.setHex(0xdcb98a);
        this.weatherMat.size = 0.85;
        fallSpeed = 3;
        driftX = 28;
      } else if (weather === 'embers') {
        this.weatherMat.color.setHex(0xe86425);
        this.weatherMat.size = 0.62;
        fallSpeed = -9;
        driftX = 4;
      } else {
        this.weatherMat.color.setHex(0xd8e8f5);
        this.weatherMat.size = 0.42;
        fallSpeed = 2;
        driftX = 24;
      }

      const activeCount = Math.floor(this.weatherCount * effectsScale);
      for (let i = 0; i < activeCount; i++) {
        let px = this.weatherPositions[i * 3] + driftX * dt;
        let py = this.weatherPositions[i * 3 + 1] - fallSpeed * dt;
        if (py < -25) py += 50;
        if (py > 25) py -= 50;
        if (px > 45) px -= 90;
        if (px < -45) px += 90;
        this.weatherPositions[i * 3] = px;
        this.weatherPositions[i * 3 + 1] = py;
      }
      this.weatherPoints.geometry.attributes.position.needsUpdate = true;
    }
  }

  public dispose(): void {
    this.skyDome.geometry.dispose();
    this.skyMat.dispose();
    this.cloudGeo.dispose();
    this.cloudMat.dispose();
    this.weatherPoints.geometry.dispose();
    this.weatherMat.dispose();
  }
}

import * as THREE from 'three';
import { PredatorAIState, PredatorSpec } from '../core/types';
import { ProceduralTextureSet } from './TextureAtlas';

export interface PredatorRig {
  root: THREE.Group;
  bodyGroup: THREE.Group;
  headGroup: THREE.Group;
  leftInnerWing: THREE.Group;
  leftOuterWing: THREE.Group;
  rightInnerWing: THREE.Group;
  rightOuterWing: THREE.Group;
  tailGroup: THREE.Group;
  bodyMat: THREE.MeshPhysicalMaterial;
  dispose: () => void;
}

function applyRaptorVertexGradient(
  geo: THREE.BufferGeometry,
  axis: 'z' | 'y',
  minVal: number,
  maxVal: number,
  strength = 0.36
): THREE.BufferGeometry {
  const pos = geo.attributes.position;
  const colors = new Float32Array(pos.count * 3);
  const span = Math.max(0.001, maxVal - minVal);
  for (let i = 0; i < pos.count; i++) {
    const v = axis === 'z' ? pos.getZ(i) : pos.getY(i);
    const t = Math.max(0, Math.min(1, (v - minVal) / span));
    const shade = 1.0 - Math.pow(t, 1.75) * strength + Math.sin(t * Math.PI) * 0.08;
    colors[i * 3] = shade;
    colors[i * 3 + 1] = shade;
    colors[i * 3 + 2] = shade;
  }
  geo.setAttribute('color', new THREE.BufferAttribute(colors, 3));
  return geo;
}

function createRaptorFeatherGeo(width: number, length: number): THREE.ExtrudeGeometry {
  const shape = new THREE.Shape();
  shape.moveTo(0, 0);
  shape.bezierCurveTo(
    width * 0.56,
    length * 0.16,
    width * 0.58,
    length * 0.68,
    width * 0.16,
    length * 0.94
  );
  shape.quadraticCurveTo(0, length * 1.04, -width * 0.16, length * 0.94);
  shape.bezierCurveTo(-width * 0.58, length * 0.68, -width * 0.56, length * 0.16, 0, 0);
  const geo = new THREE.ExtrudeGeometry(shape, {
    depth: 0.022,
    bevelEnabled: true,
    bevelThickness: 0.007,
    bevelSize: 0.009,
    bevelSegments: 2,
    curveSegments: 10,
  });
  geo.rotateX(-Math.PI / 2); // Extend toward -Z (tailward when +Z is forward)
  applyRaptorVertexGradient(geo, 'z', -length, 0, 0.34);
  return geo;
}

function createRaptorAirfoilGeo(span: number, rootChord: number, tipChord: number): THREE.ExtrudeGeometry {
  const shape = new THREE.Shape();
  shape.moveTo(0, -rootChord * 0.52);
  shape.quadraticCurveTo(span * 0.5, -rootChord * 0.44, span, -tipChord * 0.35);
  shape.lineTo(span, tipChord * 0.38);
  shape.quadraticCurveTo(span * 0.5, rootChord * 0.5, 0, rootChord * 0.48);
  shape.closePath();

  const geo = new THREE.ExtrudeGeometry(shape, {
    depth: 0.036,
    bevelEnabled: true,
    bevelThickness: 0.011,
    bevelSize: 0.012,
    bevelSegments: 2,
    curveSegments: 10,
  });
  geo.rotateX(-Math.PI / 2);
  applyRaptorVertexGradient(geo, 'z', -rootChord * 0.5, rootChord * 0.5, 0.25);
  return geo;
}

export function buildPredatorRig(
  spec: PredatorSpec,
  textures?: ProceduralTextureSet
): PredatorRig {
  const root = new THREE.Group();
  const bodyGroup = new THREE.Group();
  root.add(bodyGroup);

  const geometries: THREE.BufferGeometry[] = [];
  const materials: THREE.Material[] = [];

  const isBat = spec.id === 'giant_bat';
  const isOwl = spec.id === 'owl_predator' || spec.id === 'night_stalker';

  const bodyMat = new THREE.MeshPhysicalMaterial({
    color: spec.primaryHex,
    map: isBat ? null : textures?.featherMap ?? null,
    bumpMap: isBat ? null : textures?.featherBumpMap ?? null,
    bumpScale: 0.075,
    vertexColors: true,
    roughness: isBat ? 0.68 : 0.78,
    metalness: 0.03,
    sheen: isBat ? 0.2 : 0.88,
    sheenRoughness: 0.72,
    sheenColor: new THREE.Color(spec.accentHex),
  });
  const breastMat = new THREE.MeshPhysicalMaterial({
    color: spec.accentHex,
    map: isBat ? null : textures?.featherMap ?? null,
    bumpMap: isBat ? null : textures?.featherBumpMap ?? null,
    bumpScale: 0.055,
    vertexColors: true,
    roughness: 0.84,
    sheen: 0.76,
    sheenColor: new THREE.Color(spec.accentHex),
  });
  const beakMat = new THREE.MeshStandardMaterial({
    color: 0x26211d,
    roughness: 0.36,
    metalness: 0.14,
  });
  const cereMat = new THREE.MeshStandardMaterial({
    color: 0x9e7d34,
    roughness: 0.55,
  });
  const irisMat = new THREE.MeshStandardMaterial({
    color: isOwl ? 0xc28828 : 0x6b451f,
    roughness: 0.25,
  });
  const pupilMat = new THREE.MeshStandardMaterial({
    color: 0x080b10,
    roughness: 0.08,
    metalness: 0.25,
  });
  const glintMat = new THREE.MeshBasicMaterial({ color: 0xfef9e7 });
  materials.push(bodyMat, breastMat, beakMat, cereMat, irisMat, pupilMat, glintMat);

  // 1. Sculpted Muscular Raptor Torso (+Z forward)
  const torsoPts = [
    new THREE.Vector2(0.01, -1.14),
    new THREE.Vector2(0.19, -0.82),
    new THREE.Vector2(0.42, -0.22),
    new THREE.Vector2(0.45, 0.28),
    new THREE.Vector2(0.3, 0.72),
    new THREE.Vector2(0.14, 0.96),
    new THREE.Vector2(0.01, 1.06),
  ];
  const bodyGeo = new THREE.LatheGeometry(torsoPts, 20);
  bodyGeo.rotateX(Math.PI / 2);
  bodyGeo.scale(0.9, 0.85, 1.05);
  applyRaptorVertexGradient(bodyGeo, 'y', -0.45, 0.45, 0.2);
  geometries.push(bodyGeo);
  const bodyMesh = new THREE.Mesh(bodyGeo, bodyMat);
  bodyMesh.castShadow = true;
  bodyGroup.add(bodyMesh);

  // Sculpted breast keel plumage
  const breastGeo = new THREE.SphereGeometry(0.35, 16, 12);
  breastGeo.scale(0.84, 0.64, 1.42);
  applyRaptorVertexGradient(breastGeo, 'y', -0.35, 0.35, 0.12);
  geometries.push(breastGeo);
  const breastMesh = new THREE.Mesh(breastGeo, breastMat);
  breastMesh.position.set(0, -0.14, 0.06);
  bodyGroup.add(breastMesh);

  // Dorsal scapular mantle feathers
  if (!isBat) {
    const mantleGeo = createRaptorFeatherGeo(0.24, 0.62);
    geometries.push(mantleGeo);
    for (let m = -2; m <= 2; m++) {
      const mf = new THREE.Mesh(mantleGeo, m % 2 === 0 ? bodyMat : breastMat);
      mf.position.set(m * 0.11, 0.3 - Math.abs(m) * 0.04, 0.14);
      mf.rotation.x = 0.1;
      mf.rotation.y = -m * 0.12;
      bodyGroup.add(mf);
    }
  }

  // Feathered Raptor Legs & Curved Talons
  const thighGeo = new THREE.ConeGeometry(0.11, 0.36, 8);
  thighGeo.rotateX(-Math.PI * 0.72);
  const talonGeo = new THREE.ConeGeometry(0.032, 0.2, 6);
  talonGeo.rotateX(-Math.PI * 0.55);
  geometries.push(thighGeo, talonGeo);
  for (const side of [-1, 1]) {
    const thigh = new THREE.Mesh(thighGeo, breastMat);
    thigh.position.set(side * 0.18, -0.3, -0.36);
    bodyGroup.add(thigh);
    for (let c = -1; c <= 1; c++) {
      const talon = new THREE.Mesh(talonGeo, beakMat);
      talon.position.set(side * 0.18 + c * 0.04, -0.38, -0.54);
      talon.rotation.y = c * 0.22;
      bodyGroup.add(talon);
    }
  }

  // 2. Sculpted Raptor Head, Facial Disc / Brow, Hooked Upper + Lower Mandibles & Realistic Eyes
  const headGroup = new THREE.Group();
  headGroup.position.set(0, 0.22, 0.96);
  bodyGroup.add(headGroup);

  const headGeo = new THREE.SphereGeometry(0.3, 18, 14);
  headGeo.scale(isOwl ? 1.04 : 0.9, isOwl ? 0.96 : 0.88, 1.12);
  applyRaptorVertexGradient(headGeo, 'y', -0.3, 0.3, 0.16);
  geometries.push(headGeo);
  const head = new THREE.Mesh(headGeo, bodyMat);
  head.castShadow = true;
  headGroup.add(head);

  const neckCollarGeo = new THREE.CylinderGeometry(0.24, 0.35, 0.28, 14);
  neckCollarGeo.rotateX(-Math.PI * 0.4);
  applyRaptorVertexGradient(neckCollarGeo, 'y', -0.15, 0.15, 0.12);
  geometries.push(neckCollarGeo);
  const neck = new THREE.Mesh(neckCollarGeo, breastMat);
  neck.position.set(0, -0.08, -0.2);
  headGroup.add(neck);

  // Hooked Raptor Beak (with cere ridge & curved upper tip)
  if (!isBat) {
    const cereGeo = new THREE.CylinderGeometry(0.085, 0.105, 0.14, 10);
    cereGeo.rotateX(Math.PI / 2);
    const upperBeakGeo = new THREE.ConeGeometry(0.086, 0.34, 10);
    upperBeakGeo.scale(0.86, 1.0, 1.0);
    upperBeakGeo.rotateX(Math.PI * 0.58);
    const lowerBeakGeo = new THREE.ConeGeometry(0.062, 0.25, 8);
    lowerBeakGeo.rotateX(Math.PI / 2);
    geometries.push(cereGeo, upperBeakGeo, lowerBeakGeo);

    const cere = new THREE.Mesh(cereGeo, cereMat);
    cere.position.set(0, 0.01, 0.28);
    headGroup.add(cere);

    const upperBeak = new THREE.Mesh(upperBeakGeo, beakMat);
    upperBeak.position.set(0, -0.02, 0.42);
    headGroup.add(upperBeak);

    const lowerBeak = new THREE.Mesh(lowerBeakGeo, beakMat);
    lowerBeak.position.set(0, -0.075, 0.34);
    headGroup.add(lowerBeak);
  } else {
    // Sculpted nocturnal bat snout & leaf ears
    const snoutGeo = new THREE.ConeGeometry(0.14, 0.28, 10);
    snoutGeo.rotateX(Math.PI / 2);
    const earGeo = new THREE.ConeGeometry(0.09, 0.36, 6);
    geometries.push(snoutGeo, earGeo);
    const snout = new THREE.Mesh(snoutGeo, bodyMat);
    snout.position.set(0, -0.02, 0.32);
    headGroup.add(snout);
    for (const side of [-1, 1]) {
      const ear = new THREE.Mesh(earGeo, bodyMat);
      ear.position.set(side * 0.16, 0.28, -0.02);
      ear.rotation.z = -side * 0.25;
      headGroup.add(ear);
    }
  }

  // Natural Corneal Eyes + Intense Brow Ridge (No flat glowing balls!)
  const irisGeo = new THREE.SphereGeometry(0.062, 10, 10);
  const pupilGeo = new THREE.SphereGeometry(0.048, 10, 10);
  const glintGeo = new THREE.SphereGeometry(0.016, 6, 6);
  const browGeo = new THREE.BoxGeometry(0.07, 0.028, 0.2);
  geometries.push(irisGeo, pupilGeo, glintGeo, browGeo);
  for (const side of [-1, 1]) {
    const iris = new THREE.Mesh(irisGeo, irisMat);
    iris.position.set(side * 0.19, 0.06, 0.16);
    headGroup.add(iris);

    const pupil = new THREE.Mesh(pupilGeo, pupilMat);
    pupil.position.set(side * 0.208, 0.062, 0.175);
    headGroup.add(pupil);

    const glint = new THREE.Mesh(glintGeo, glintMat);
    glint.position.set(side * 0.228, 0.08, 0.195);
    headGroup.add(glint);

    const brow = new THREE.Mesh(browGeo, bodyMat);
    brow.position.set(side * 0.185, 0.125, 0.15);
    brow.rotation.z = side * 0.24;
    headGroup.add(brow);
  }

  // Crown Plume Crest for Bosses / Crested Raptors
  if (spec.isBoss || isOwl) {
    const crestGeo = createRaptorFeatherGeo(0.12, spec.isBoss ? 0.5 : 0.32);
    geometries.push(crestGeo);
    for (const side of [-1, 1]) {
      const crest = new THREE.Mesh(crestGeo, breastMat);
      crest.position.set(side * 0.14, 0.22, -0.02);
      crest.rotation.x = -0.35;
      crest.rotation.y = side * 0.22;
      headGroup.add(crest);
    }
  }

  // 3. Articulated 2-Segment Anatomical Inner & Outer Raptor Wings
  const innerSpan = 1.28;
  const outerSpan = 1.18;
  const innerWebGeo = createRaptorAirfoilGeo(innerSpan, 0.64, 0.48);
  const outerWebGeo = createRaptorAirfoilGeo(outerSpan * 0.82, 0.46, 0.2);
  const innerLeadGeo = new THREE.CylinderGeometry(0.052, 0.092, innerSpan, 8);
  innerLeadGeo.rotateZ(Math.PI / 2);
  innerLeadGeo.translate(innerSpan * 0.5, 0, 0.22);
  const outerLeadGeo = new THREE.CylinderGeometry(0.022, 0.052, outerSpan, 8);
  outerLeadGeo.rotateZ(Math.PI / 2);
  outerLeadGeo.translate(outerSpan * 0.5, 0, 0.18);

  const secFeatherGeo = createRaptorFeatherGeo(0.24, 0.86);
  const covFeatherGeo = createRaptorFeatherGeo(0.2, 0.48);
  const primFeatherGeo = createRaptorFeatherGeo(0.19, 0.98);
  const alulaGeo = createRaptorFeatherGeo(0.12, 0.4);
  geometries.push(
    innerWebGeo,
    outerWebGeo,
    innerLeadGeo,
    outerLeadGeo,
    secFeatherGeo,
    covFeatherGeo,
    primFeatherGeo,
    alulaGeo
  );

  const buildWingSide = (side: 1 | -1) => {
    const inner = new THREE.Group();
    inner.position.set(side * 0.26, 0.12, 0.12);
    bodyGroup.add(inner);

    const webIn = new THREE.Mesh(innerWebGeo, bodyMat);
    webIn.scale.x = side;
    webIn.position.set(0, 0.015, -0.06);
    webIn.castShadow = true;
    inner.add(webIn);

    const leadIn = new THREE.Mesh(innerLeadGeo, bodyMat);
    leadIn.scale.x = side;
    inner.add(leadIn);

    if (!isBat) {
      for (let i = 0; i < 6; i++) {
        const t = i / 5;
        const xPos = side * (0.14 + t * 1.04);
        const sec = new THREE.Mesh(secFeatherGeo, i % 2 === 0 ? bodyMat : breastMat);
        sec.position.set(xPos, -0.01 + t * 0.01, 0.22);
        sec.rotation.y = side * (0.08 + t * 0.14);
        sec.scale.set(1, 1, 1.06 - t * 0.12);
        sec.castShadow = true;
        inner.add(sec);

        const cov = new THREE.Mesh(covFeatherGeo, i % 2 === 0 ? breastMat : bodyMat);
        cov.position.set(xPos, 0.036, 0.24);
        cov.rotation.y = side * (0.06 + t * 0.12);
        inner.add(cov);
      }
    }

    const outer = new THREE.Group();
    outer.position.set(side * innerSpan * 0.96, 0, 0);
    inner.add(outer);

    const webOut = new THREE.Mesh(outerWebGeo, bodyMat);
    webOut.scale.x = side;
    webOut.position.set(0, 0.01, -0.04);
    webOut.castShadow = true;
    outer.add(webOut);

    const leadOut = new THREE.Mesh(outerLeadGeo, bodyMat);
    leadOut.scale.x = side;
    outer.add(leadOut);

    if (!isBat) {
      const alula = new THREE.Mesh(alulaGeo, breastMat);
      alula.position.set(side * 0.1, 0.045, 0.24);
      alula.rotation.y = side * -0.26;
      outer.add(alula);

      for (let i = 0; i < 6; i++) {
        const t = i / 5;
        const prim = new THREE.Mesh(primFeatherGeo, i >= 3 ? breastMat : bodyMat);
        prim.position.set(side * (0.08 + t * 0.96), 0, 0.2 - t * 0.08);
        prim.rotation.y = side * (-0.12 - t * 0.68);
        prim.scale.set(0.95 - t * 0.24, 1, 1.04 - t * 0.22);
        prim.castShadow = true;
        outer.add(prim);
      }
    }

    return { inner, outer };
  };

  const rightWing = buildWingSide(1);
  const leftWing = buildWingSide(-1);

  // 4. Sculpted Fanned Tail Plumage
  const tailGroup = new THREE.Group();
  tailGroup.position.set(0, 0.04, -0.92);
  bodyGroup.add(tailGroup);

  if (!isBat) {
    const tailFeatherGeo = createRaptorFeatherGeo(0.2, 0.94);
    geometries.push(tailFeatherGeo);
    for (let t = -3; t <= 3; t++) {
      const absT = Math.abs(t);
      const tf = new THREE.Mesh(tailFeatherGeo, t === 0 ? breastMat : bodyMat);
      tf.position.set(t * 0.072, -absT * 0.008, -0.02);
      tf.rotation.y = -t * 0.16;
      tf.scale.set(1, 1, 1.05 - absT * 0.08);
      tf.castShadow = true;
      tailGroup.add(tf);
    }
  }

  root.scale.setScalar(spec.scale);

  return {
    root,
    bodyGroup,
    headGroup,
    leftInnerWing: leftWing.inner,
    leftOuterWing: leftWing.outer,
    rightInnerWing: rightWing.inner,
    rightOuterWing: rightWing.outer,
    tailGroup,
    bodyMat,
    dispose: () => {
      geometries.forEach((g) => g.dispose());
      materials.forEach((m) => m.dispose());
    },
  };
}

export function animatePredatorRig(
  rig: PredatorRig,
  wingPhase: number,
  state: PredatorAIState,
  stunned: boolean
): void {
  const isStooping = state === 'attack' || state === 'telegraph';
  const sweep = state === 'attack' ? 0.56 : state === 'telegraph' ? 0.34 : 0.08;
  const amp = isStooping ? 0.18 : 0.52;
  const wave = Math.sin(wingPhase);
  const outerLag = Math.sin(wingPhase - 0.65);

  rig.rightInnerWing.rotation.set(0, sweep, wave * amp);
  rig.leftInnerWing.rotation.set(0, -sweep, -wave * amp);

  rig.rightOuterWing.rotation.set(0, sweep * 0.72, outerLag * amp * 0.58 - 0.08);
  rig.leftOuterWing.rotation.set(0, -sweep * 0.72, -outerLag * amp * 0.58 + 0.08);

  rig.tailGroup.rotation.x = isStooping ? 0.16 : -0.08 + Math.sin(wingPhase * 0.5) * 0.04;
  rig.headGroup.rotation.x = isStooping ? 0.18 : 0.04;
  rig.bodyMat.emissive.setHex(stunned ? 0x264b5c : 0x000000);
  rig.bodyMat.emissiveIntensity = stunned ? 0.35 : 0;
}

import * as THREE from 'three';
import { BIRD_SPECIES, BirdSpeciesId } from '../core/types';
import { ProceduralTextureSet } from './TextureAtlas';

export interface ArticulatedBirdRig {
  root: THREE.Group;
  bodyGroup: THREE.Group;
  headGroup: THREE.Group;
  leftInnerWing: THREE.Group;
  leftOuterWing: THREE.Group;
  rightInnerWing: THREE.Group;
  rightOuterWing: THREE.Group;
  tailGroup: THREE.Group;
  leftLegGroup: THREE.Group;
  rightLegGroup: THREE.Group;
  accessoryGroup: THREE.Group;
  shieldShell: THREE.Mesh;
  leftTipAnchor: THREE.Object3D;
  rightTipAnchor: THREE.Object3D;
  auraLight: THREE.PointLight | null;
  dispose: () => void;
}

export interface BirdVisualOptions {
  speciesId: BirdSpeciesId;
  primaryColor: string;
  secondaryColor: string;
  accentColor: string;
  accessoryId: string;
}

function applyPlumageTipGradient(
  geo: THREE.BufferGeometry,
  axis: 'z' | 'y',
  minVal: number,
  maxVal: number,
  darkTipStrength = 0.36
): THREE.BufferGeometry {
  const pos = geo.attributes.position;
  const colors = new Float32Array(pos.count * 3);
  const span = Math.max(0.001, maxVal - minVal);
  for (let i = 0; i < pos.count; i++) {
    const v = axis === 'z' ? pos.getZ(i) : pos.getY(i);
    const t = Math.max(0, Math.min(1, (v - minVal) / span));
    // Rich biological shading: warm base, crisp highlight mid-vane, melanistic dark tip
    const shade = 1.0 - Math.pow(t, 1.8) * darkTipStrength + Math.sin(t * Math.PI) * 0.08;
    colors[i * 3] = shade;
    colors[i * 3 + 1] = shade;
    colors[i * 3 + 2] = shade;
  }
  geo.setAttribute('color', new THREE.BufferAttribute(colors, 3));
  return geo;
}

function createFeatherBladeGeometry(width: number, length: number): THREE.ExtrudeGeometry {
  const shape = new THREE.Shape();
  shape.moveTo(0, 0);
  shape.bezierCurveTo(
    width * 0.58,
    length * 0.16,
    width * 0.62,
    length * 0.66,
    width * 0.18,
    length * 0.94
  );
  shape.quadraticCurveTo(0, length * 1.05, -width * 0.18, length * 0.94);
  shape.bezierCurveTo(-width * 0.62, length * 0.66, -width * 0.58, length * 0.16, 0, 0);

  const geo = new THREE.ExtrudeGeometry(shape, {
    depth: 0.02,
    bevelEnabled: true,
    bevelThickness: 0.008,
    bevelSize: 0.01,
    bevelSegments: 2,
    curveSegments: 10,
  });
  geo.rotateX(Math.PI / 2);
  applyPlumageTipGradient(geo, 'z', 0, length, 0.34);
  return geo;
}

function createAirfoilWebGeometry(span: number, rootChord: number, tipChord: number): THREE.ExtrudeGeometry {
  const shape = new THREE.Shape();
  shape.moveTo(0, -rootChord * 0.56);
  shape.quadraticCurveTo(span * 0.5, -rootChord * 0.45, span, -tipChord * 0.35);
  shape.lineTo(span, tipChord * 0.35);
  shape.quadraticCurveTo(span * 0.5, rootChord * 0.48, 0, rootChord * 0.45);
  shape.closePath();

  const geo = new THREE.ExtrudeGeometry(shape, {
    depth: 0.038,
    bevelEnabled: true,
    bevelThickness: 0.012,
    bevelSize: 0.014,
    bevelSegments: 2,
    curveSegments: 10,
  });
  geo.rotateX(Math.PI / 2);
  applyPlumageTipGradient(geo, 'z', -rootChord * 0.4, rootChord * 0.5, 0.25);
  return geo;
}

export function buildArticulatedBird(
  options: BirdVisualOptions,
  textures: ProceduralTextureSet
): ArticulatedBirdRig {
  const spec = BIRD_SPECIES.find((b) => b.id === options.speciesId) ?? BIRD_SPECIES[0];
  const root = new THREE.Group();
  const bodyGroup = new THREE.Group();
  root.add(bodyGroup);

  const geometries: THREE.BufferGeometry[] = [];
  const materials: THREE.Material[] = [];

  const isIridescent =
    options.speciesId === 'hummingbird' ||
    options.speciesId === 'parrot' ||
    options.speciesId === 'phoenix';

  // OEM Physical Feather Plumage (velvet sheen + keratin feather barb bump + subtle iridescence + vertex shading)
  const primaryMat = new THREE.MeshPhysicalMaterial({
    color: new THREE.Color(options.primaryColor),
    map: textures.featherMap,
    bumpMap: textures.featherBumpMap,
    bumpScale: 0.078,
    vertexColors: true,
    roughness: 0.76,
    metalness: 0.03,
    sheen: 0.92,
    sheenRoughness: 0.68,
    sheenColor: new THREE.Color(options.secondaryColor),
    iridescence: isIridescent ? 0.48 : 0.16,
    iridescenceIOR: 1.34,
    emissive: options.speciesId === 'phoenix' ? new THREE.Color(0x7c2d12) : new THREE.Color(0x000000),
    emissiveIntensity: options.speciesId === 'phoenix' ? 0.6 : 0,
  });
  const secondaryMat = new THREE.MeshPhysicalMaterial({
    color: new THREE.Color(options.secondaryColor),
    map: textures.featherMap,
    bumpMap: textures.featherBumpMap,
    bumpScale: 0.06,
    vertexColors: true,
    roughness: 0.84,
    metalness: 0.0,
    sheen: 0.8,
    sheenRoughness: 0.78,
    sheenColor: new THREE.Color(options.secondaryColor),
  });
  const accentMat = new THREE.MeshPhysicalMaterial({
    color: new THREE.Color(options.accentColor),
    map: textures.featherMap,
    bumpMap: textures.featherBumpMap,
    bumpScale: 0.055,
    vertexColors: true,
    roughness: 0.74,
    metalness: 0.06,
    sheen: 0.78,
    sheenRoughness: 0.72,
    iridescence: isIridescent ? 0.38 : 0.12,
  });
  const beakMat = new THREE.MeshStandardMaterial({
    color: options.speciesId === 'parrot' ? 0xe09020 : 0xd99b26,
    roughness: 0.42,
    metalness: 0.1,
  });
  const talonMat = new THREE.MeshStandardMaterial({
    color: 0x3b2f26,
    roughness: 0.62,
    metalness: 0.08,
  });
  const irisMat = new THREE.MeshStandardMaterial({
    color: options.speciesId === 'owl' ? 0xf59e0b : 0x5c3a1e,
    roughness: 0.28,
  });
  const eyeMat = new THREE.MeshStandardMaterial({
    color: 0x090d14,
    roughness: 0.1,
    metalness: 0.28,
  });
  const eyeHighlightMat = new THREE.MeshBasicMaterial({ color: 0xfffbeb });

  materials.push(primaryMat, secondaryMat, accentMat, beakMat, talonMat, irisMat, eyeMat, eyeHighlightMat);

  // 1. Streamlined Anatomical Torso & Overlapping Mantle Plumage
  const torsoPts = [
    new THREE.Vector2(0.01, -1.08),
    new THREE.Vector2(0.18, -0.78),
    new THREE.Vector2(0.41, -0.22),
    new THREE.Vector2(0.44, 0.24),
    new THREE.Vector2(0.32, 0.66),
    new THREE.Vector2(0.15, 0.92),
    new THREE.Vector2(0.01, 1.02),
  ];
  const torsoGeo = new THREE.LatheGeometry(torsoPts, 22);
  torsoGeo.rotateX(Math.PI / 2);
  torsoGeo.scale(0.86, 0.82, spec.bodyLengthScale);
  applyPlumageTipGradient(torsoGeo, 'y', -0.4, 0.45, 0.18);
  geometries.push(torsoGeo);

  const torsoMesh = new THREE.Mesh(torsoGeo, primaryMat);
  torsoMesh.castShadow = true;
  torsoMesh.receiveShadow = true;
  bodyGroup.add(torsoMesh);

  // Downy breast contour
  const chestGeo = new THREE.SphereGeometry(0.35, 18, 12);
  chestGeo.scale(0.84, 0.62, 1.45 * spec.bodyLengthScale);
  applyPlumageTipGradient(chestGeo, 'y', -0.35, 0.35, 0.12);
  geometries.push(chestGeo);
  const chestMesh = new THREE.Mesh(chestGeo, secondaryMat);
  chestMesh.position.set(0, -0.14, -0.08);
  bodyGroup.add(chestMesh);

  // Layered dorsal scapular & rump feathers (critical detail visible in 3rd-person chase camera!)
  const mantleFeatherGeo = createFeatherBladeGeometry(0.24, 0.56);
  const rumpFeatherGeo = createFeatherBladeGeometry(0.19, 0.44);
  geometries.push(mantleFeatherGeo, rumpFeatherGeo);
  for (let m = -2; m <= 2; m++) {
    const mf = new THREE.Mesh(mantleFeatherGeo, m % 2 === 0 ? primaryMat : accentMat);
    mf.position.set(m * 0.11, 0.29 - Math.abs(m) * 0.04, 0.12 + Math.abs(m) * 0.04);
    mf.rotation.x = -0.14;
    mf.rotation.y = m * 0.11;
    mf.castShadow = true;
    bodyGroup.add(mf);
  }
  for (let r = -1; r <= 1; r++) {
    const rf = new THREE.Mesh(rumpFeatherGeo, r === 0 ? accentMat : secondaryMat);
    rf.position.set(r * 0.1, 0.24, 0.44);
    rf.rotation.x = -0.08;
    rf.rotation.y = r * 0.12;
    bodyGroup.add(rf);
  }

  // Articulated Legs & Three-Toed Talons (tucked during cruise, lowered during landing/perching!)
  const thighGeo = new THREE.ConeGeometry(0.095, 0.3, 8);
  thighGeo.rotateX(Math.PI * 0.72);
  const clawGeo = new THREE.ConeGeometry(0.025, 0.15, 6);
  clawGeo.rotateX(Math.PI * 0.55);
  geometries.push(thighGeo, clawGeo);

  const buildLeg = (side: 1 | -1) => {
    const legGroup = new THREE.Group();
    legGroup.position.set(side * 0.16, -0.24, 0.35);
    const thigh = new THREE.Mesh(thighGeo, secondaryMat);
    thigh.position.set(0, -0.03, 0.13);
    legGroup.add(thigh);
    for (let c = -1; c <= 1; c++) {
      const claw = new THREE.Mesh(clawGeo, talonMat);
      claw.position.set(c * 0.035, -0.08, 0.3);
      claw.rotation.y = c * 0.24;
      legGroup.add(claw);
    }
    bodyGroup.add(legGroup);
    return legGroup;
  };
  const leftLegGroup = buildLeg(-1);
  const rightLegGroup = buildLeg(1);

  // 2. Sculpted Head, Upper+Lower Keratin Mandibles, Brow & Eyes
  const headGroup = new THREE.Group();
  headGroup.position.set(0, 0.25, -0.78 * spec.bodyLengthScale);
  bodyGroup.add(headGroup);

  const headGeo = new THREE.SphereGeometry(0.275, 18, 14);
  headGeo.scale(0.92, 0.9, 1.12);
  applyPlumageTipGradient(headGeo, 'y', -0.25, 0.28, 0.16);
  geometries.push(headGeo);
  const headMesh = new THREE.Mesh(headGeo, primaryMat);
  headMesh.castShadow = true;
  headGroup.add(headMesh);

  const neckCollarGeo = new THREE.CylinderGeometry(0.23, 0.32, 0.24, 14);
  neckCollarGeo.rotateX(Math.PI * 0.42);
  applyPlumageTipGradient(neckCollarGeo, 'y', -0.15, 0.15, 0.12);
  geometries.push(neckCollarGeo);
  const neckCollar = new THREE.Mesh(neckCollarGeo, secondaryMat);
  neckCollar.position.set(0, -0.06, 0.18);
  headGroup.add(neckCollar);

  // Upper & lower articulated mandibles
  const beakLen = options.speciesId === 'hummingbird' ? 0.56 : options.speciesId === 'parrot' ? 0.35 : 0.44;
  const upperBeakGeo = new THREE.ConeGeometry(options.speciesId === 'parrot' ? 0.14 : 0.098, beakLen, 10);
  upperBeakGeo.scale(1.0, 1.0, 0.72);
  upperBeakGeo.rotateX(-Math.PI / 2);
  const lowerBeakGeo = new THREE.ConeGeometry(options.speciesId === 'parrot' ? 0.1 : 0.072, beakLen * 0.8, 8);
  lowerBeakGeo.scale(0.92, 1.0, 0.55);
  lowerBeakGeo.rotateX(-Math.PI / 2);
  geometries.push(upperBeakGeo, lowerBeakGeo);

  const upperBeak = new THREE.Mesh(upperBeakGeo, beakMat);
  upperBeak.position.set(0, 0.0, -0.31 - beakLen * 0.3);
  headGroup.add(upperBeak);

  const lowerBeak = new THREE.Mesh(lowerBeakGeo, talonMat);
  lowerBeak.position.set(0, -0.048, -0.29 - beakLen * 0.22);
  headGroup.add(lowerBeak);

  const irisGeo = new THREE.SphereGeometry(0.064, 10, 10);
  const eyeGeo = new THREE.SphereGeometry(0.05, 10, 10);
  const glintGeo = new THREE.SphereGeometry(0.017, 6, 6);
  const browGeo = new THREE.BoxGeometry(0.06, 0.025, 0.16);
  geometries.push(irisGeo, eyeGeo, glintGeo, browGeo);
  for (const side of [-1, 1]) {
    const iris = new THREE.Mesh(irisGeo, irisMat);
    iris.position.set(side * 0.185, 0.068, -0.12);
    headGroup.add(iris);

    const eye = new THREE.Mesh(eyeGeo, eyeMat);
    eye.position.set(side * 0.205, 0.07, -0.135);
    headGroup.add(eye);

    const glint = new THREE.Mesh(glintGeo, eyeHighlightMat);
    glint.position.set(side * 0.225, 0.088, -0.16);
    headGroup.add(glint);

    const brow = new THREE.Mesh(browGeo, primaryMat);
    brow.position.set(side * 0.18, 0.135, -0.11);
    brow.rotation.z = side * -0.22;
    headGroup.add(brow);
  }

  // Species Head Plume
  if (options.speciesId === 'sparrow' || options.speciesId === 'phoenix' || options.speciesId === 'parrot') {
    const crestFeatherGeo = createFeatherBladeGeometry(0.11, 0.38);
    geometries.push(crestFeatherGeo);
    for (let c = 0; c < 3; c++) {
      const cf = new THREE.Mesh(crestFeatherGeo, c === 1 ? accentMat : primaryMat);
      cf.position.set(0, 0.2 + c * 0.02, 0.04 + c * 0.05);
      cf.rotation.x = 0.55 + c * 0.12;
      headGroup.add(cf);
    }
  } else if (options.speciesId === 'owl') {
    const tuftGeo = createFeatherBladeGeometry(0.1, 0.28);
    geometries.push(tuftGeo);
    for (const side of [-1, 1]) {
      const tuft = new THREE.Mesh(tuftGeo, accentMat);
      tuft.position.set(side * 0.16, 0.22, 0.04);
      tuft.rotation.x = 0.45;
      tuft.rotation.z = -side * 0.38;
      headGroup.add(tuft);
    }
  }

  // 3. Airfoil Patagium Web + Alula + Layered Overlapping Primary, Secondary & Covert Feathers
  const innerSpan = 1.24 * spec.wingspanScale;
  const outerSpan = 1.14 * spec.wingspanScale;

  const innerWebGeo = createAirfoilWebGeometry(innerSpan, 0.62, 0.48);
  const outerWebGeo = createAirfoilWebGeometry(outerSpan * 0.82, 0.46, 0.22);
  const innerLeadingGeo = new THREE.CylinderGeometry(0.056, 0.098, innerSpan, 8);
  innerLeadingGeo.rotateZ(Math.PI / 2);
  innerLeadingGeo.translate(innerSpan * 0.5, 0, -0.22);
  applyPlumageTipGradient(innerLeadingGeo, 'y', -0.1, 0.1, 0.1);

  const outerLeadingGeo = new THREE.CylinderGeometry(0.024, 0.056, outerSpan, 8);
  outerLeadingGeo.rotateZ(Math.PI / 2);
  outerLeadingGeo.translate(outerSpan * 0.5, 0, -0.18);
  applyPlumageTipGradient(outerLeadingGeo, 'y', -0.1, 0.1, 0.1);

  const secondaryFeatherGeo = createFeatherBladeGeometry(0.25 * spec.wingspanScale, 0.85);
  const covertFeatherGeo = createFeatherBladeGeometry(0.21 * spec.wingspanScale, 0.5);
  const primaryFeatherGeo = createFeatherBladeGeometry(0.2 * spec.wingspanScale, 0.96);
  const alulaFeatherGeo = createFeatherBladeGeometry(0.13 * spec.wingspanScale, 0.42);
  geometries.push(
    innerWebGeo,
    outerWebGeo,
    innerLeadingGeo,
    outerLeadingGeo,
    secondaryFeatherGeo,
    covertFeatherGeo,
    primaryFeatherGeo,
    alulaFeatherGeo
  );

  const buildWingSide = (side: 1 | -1) => {
    const inner = new THREE.Group();
    inner.position.set(side * 0.24, 0.12, -0.1);
    bodyGroup.add(inner);

    const webIn = new THREE.Mesh(innerWebGeo, primaryMat);
    webIn.scale.x = side;
    webIn.position.set(0, 0.015, 0.06);
    webIn.castShadow = true;
    inner.add(webIn);

    const leadIn = new THREE.Mesh(innerLeadingGeo, primaryMat);
    leadIn.scale.x = side;
    leadIn.castShadow = true;
    inner.add(leadIn);

    for (let i = 0; i < 6; i++) {
      const t = i / 5;
      const xPos = side * (0.14 + t * 1.02) * spec.wingspanScale;

      const sec = new THREE.Mesh(secondaryFeatherGeo, i % 2 === 0 ? primaryMat : secondaryMat);
      sec.position.set(xPos, -0.01 + t * 0.01, -0.22);
      sec.rotation.y = side * (-0.08 - t * 0.14);
      sec.scale.set(1, 1, 1.08 - t * 0.12);
      sec.castShadow = true;
      inner.add(sec);

      const cov = new THREE.Mesh(covertFeatherGeo, i % 2 === 0 ? accentMat : primaryMat);
      cov.position.set(xPos, 0.036, -0.24);
      cov.rotation.y = side * (-0.06 - t * 0.12);
      inner.add(cov);
    }

    const outer = new THREE.Group();
    outer.position.set(side * 1.2 * spec.wingspanScale, 0, 0);
    inner.add(outer);

    const webOut = new THREE.Mesh(outerWebGeo, primaryMat);
    webOut.scale.x = side;
    webOut.position.set(0, 0.01, 0.04);
    webOut.castShadow = true;
    outer.add(webOut);

    const leadOut = new THREE.Mesh(outerLeadingGeo, primaryMat);
    leadOut.scale.x = side;
    leadOut.castShadow = true;
    outer.add(leadOut);

    // Alula thumb-feathers at the wrist joint for realistic soaring aerodynamics
    const alula = new THREE.Mesh(alulaFeatherGeo, accentMat);
    alula.position.set(side * 0.1, 0.045, -0.25);
    alula.rotation.y = side * 0.28;
    outer.add(alula);

    for (let i = 0; i < 6; i++) {
      const t = i / 5;
      const prim = new THREE.Mesh(primaryFeatherGeo, i >= 3 ? accentMat : primaryMat);
      prim.position.set(side * (0.08 + t * 0.92) * spec.wingspanScale, 0, -0.2 + t * 0.08);
      prim.rotation.y = side * (0.12 + t * 0.68);
      prim.scale.set(0.95 - t * 0.24, 1, 1.04 - t * 0.22);
      prim.castShadow = true;
      outer.add(prim);
    }

    const tipAnchor = new THREE.Object3D();
    tipAnchor.position.set(side * outerSpan * 1.05, 0, 0.22);
    outer.add(tipAnchor);

    return { inner, outer, tipAnchor };
  };

  const rightWing = buildWingSide(1);
  const leftWing = buildWingSide(-1);

  // 4. Sculpted Fanned Tail Plumage (7 overlapping tapered feathers + upper coverts)
  const tailGroup = new THREE.Group();
  tailGroup.position.set(0, 0.05, 0.78 * spec.bodyLengthScale);
  bodyGroup.add(tailGroup);

  const tailFeatherGeo = createFeatherBladeGeometry(0.185, 0.85 * spec.bodyLengthScale);
  const tailCovertGeo = createFeatherBladeGeometry(0.16, 0.44 * spec.bodyLengthScale);
  geometries.push(tailFeatherGeo, tailCovertGeo);

  for (let t = -3; t <= 3; t++) {
    const absT = Math.abs(t);
    const tf = new THREE.Mesh(
      tailFeatherGeo,
      t === 0 ? accentMat : absT % 2 === 1 ? primaryMat : secondaryMat
    );
    tf.position.set(t * 0.075, -absT * 0.008, 0.02);
    tf.rotation.y = t * 0.14;
    tf.scale.set(1, 1, 1.06 - absT * 0.07);
    tf.castShadow = true;
    tailGroup.add(tf);
  }
  for (let c = -1; c <= 1; c++) {
    const tc = new THREE.Mesh(tailCovertGeo, secondaryMat);
    tc.position.set(c * 0.09, 0.036, 0.0);
    tc.rotation.y = c * 0.1;
    tailGroup.add(tc);
  }

  // 5. Customization Accessories
  const accessoryGroup = new THREE.Group();
  bodyGroup.add(accessoryGroup);

  if (options.accessoryId === 'sun_crest') {
    const crownGeo = new THREE.TorusGeometry(0.17, 0.032, 8, 18);
    crownGeo.rotateX(Math.PI / 2);
    geometries.push(crownGeo);
    const crownMat = new THREE.MeshStandardMaterial({
      color: 0xfbbf24,
      roughness: 0.25,
      metalness: 0.85,
    });
    materials.push(crownMat);
    const crown = new THREE.Mesh(crownGeo, crownMat);
    crown.position.set(0, 0.27, -0.02);
    headGroup.add(crown);
  } else if (options.accessoryId === 'sky_scarf' || options.accessoryId === 'jade_amulet') {
    const scarfColor = options.accessoryId === 'jade_amulet' ? 0x10b981 : 0x38bdf8;
    const scarfGeo = new THREE.TorusGeometry(0.27, 0.05, 8, 20);
    scarfGeo.rotateX(Math.PI / 2);
    geometries.push(scarfGeo);
    const scarfMat = new THREE.MeshStandardMaterial({
      color: scarfColor,
      roughness: 0.58,
      metalness: 0.1,
    });
    materials.push(scarfMat);
    const scarf = new THREE.Mesh(scarfGeo, scarfMat);
    scarf.position.set(0, 0.14, -0.54 * spec.bodyLengthScale);
    accessoryGroup.add(scarf);
  } else if (options.accessoryId === 'ribbon_tail') {
    const ribGeo = createFeatherBladeGeometry(0.1, 1.38);
    geometries.push(ribGeo);
    const ribMat = new THREE.MeshStandardMaterial({
      color: 0xe879f9,
      emissive: 0x701a75,
      emissiveIntensity: 0.45,
      roughness: 0.45,
    });
    materials.push(ribMat);
    for (const side of [-1, 1]) {
      const rib = new THREE.Mesh(ribGeo, ribMat);
      rib.position.set(side * 0.2, 0.03, 0.15);
      rib.rotation.y = side * 0.14;
      tailGroup.add(rib);
    }
  }

  // 6. Feather Wind Shield Visual Sheen (smooth atmospheric aura, zero polygon wireframe)
  const shieldGeo = new THREE.SphereGeometry(1.75, 20, 14);
  geometries.push(shieldGeo);
  const shieldMat = new THREE.MeshStandardMaterial({
    color: 0xbae6fd,
    emissive: 0x0ea5e9,
    emissiveIntensity: 0.35,
    transparent: true,
    opacity: 0.14,
    roughness: 0.25,
    depthWrite: false,
  });
  materials.push(shieldMat);
  const shieldShell = new THREE.Mesh(shieldGeo, shieldMat);
  shieldShell.visible = false;
  root.add(shieldShell);

  let auraLight: THREE.PointLight | null = null;
  if (options.speciesId === 'phoenix') {
    auraLight = new THREE.PointLight(0xf97316, 1.2, 16);
    root.add(auraLight);
  }

  root.scale.setScalar(1.12);

  return {
    root,
    bodyGroup,
    headGroup,
    leftInnerWing: leftWing.inner,
    leftOuterWing: leftWing.outer,
    rightInnerWing: rightWing.inner,
    rightOuterWing: rightWing.outer,
    tailGroup,
    leftLegGroup,
    rightLegGroup,
    accessoryGroup,
    shieldShell,
    leftTipAnchor: leftWing.tipAnchor,
    rightTipAnchor: rightWing.tipAnchor,
    auraLight,
    dispose: () => {
      geometries.forEach((g) => g.dispose());
      materials.forEach((m) => m.dispose());
    },
  };
}

export function animateBirdRig(
  rig: ArticulatedBirdRig,
  wingPhase: number,
  flapIntensity: number,
  pitch: number,
  roll: number,
  yaw: number,
  barrelRollAngle: number,
  shieldVisible: boolean,
  dt: number,
  isLanded = false,
  isAirbraking = false,
  wingSweep = 0
): void {
  if (isLanded) {
    // Perched / folded-wing rest pose with gentle alert breathing & head scan
    rig.rightInnerWing.rotation.set(0.18, -0.42, -0.52);
    rig.leftInnerWing.rotation.set(0.18, 0.42, 0.52);
    rig.rightOuterWing.rotation.set(0.1, -0.55, -0.45);
    rig.leftOuterWing.rotation.set(0.1, 0.55, 0.45);

    rig.tailGroup.rotation.x = -0.18 + Math.sin(wingPhase) * 0.03;
    rig.headGroup.rotation.x = 0.04;
    rig.headGroup.rotation.y = Math.sin(wingPhase * 0.9) * 0.28;
    rig.leftLegGroup.rotation.x = -0.95;
    rig.rightLegGroup.rotation.x = -0.95;
    rig.bodyGroup.rotation.set(0.12, yaw * 0.3, roll * 0.15, 'YXZ');
  } else {
    const flapScale = 1 - wingSweep * 0.72;
    const flapAmp = (0.14 + flapIntensity * 0.64) * flapScale;
    const wave = Math.sin(wingPhase);
    const outerLag = Math.sin(wingPhase - 0.68);
    const flarePitch = isAirbraking ? 0.36 : 0;

    // Peregrine wing-sweep: negative Y on right wing sweeps toward +Z (tail), positive Y on left wing sweeps toward +Z
    const innerSweep = isAirbraking ? -0.15 : wingSweep * 0.42;
    const outerSweep = isAirbraking ? 0 : wingSweep * 0.52;

    rig.rightInnerWing.rotation.set(flarePitch, -innerSweep, wave * flapAmp - wingSweep * 0.14);
    rig.leftInnerWing.rotation.set(flarePitch, innerSweep, -wave * flapAmp + wingSweep * 0.14);

    rig.rightOuterWing.rotation.set(
      flarePitch * 0.6,
      -outerSweep,
      outerLag * flapAmp * 0.56 - 0.08 - wingSweep * 0.16
    );
    rig.leftOuterWing.rotation.set(
      flarePitch * 0.6,
      outerSweep,
      -outerLag * flapAmp * 0.56 + 0.08 + wingSweep * 0.16
    );

    rig.tailGroup.rotation.x =
      (isAirbraking ? -0.45 : -pitch * 0.35 + wingSweep * 0.18) + Math.sin(wingPhase * 0.5) * 0.04;
    rig.headGroup.rotation.x = -pitch * 0.25;
    rig.headGroup.rotation.y = yaw * 0.55;

    const targetLegX = isAirbraking ? -0.82 : 0;
    rig.leftLegGroup.rotation.x += (targetLegX - rig.leftLegGroup.rotation.x) * Math.min(1, dt * 8);
    rig.rightLegGroup.rotation.x += (targetLegX - rig.rightLegGroup.rotation.x) * Math.min(1, dt * 8);

    rig.bodyGroup.rotation.set(pitch, yaw, roll + barrelRollAngle, 'YXZ');
  }

  rig.shieldShell.visible = shieldVisible;
  if (shieldVisible) {
    rig.shieldShell.rotation.y += dt * 1.4;
  }
}

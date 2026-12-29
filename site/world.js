// Draws the example town in town.js. Every block is an instance of a small set
// of box parts; a slide only says which groups show, and the difference builds
// itself. All textures are painted here, so no game asset ships with the page.

import * as THREE from './vendor/three.module.min.js';
import { OrbitControls } from './vendor/OrbitControls.js';
import { BLOCKS, CITY, SIZE, visible, lightMap } from './town.js';

// ---- textures ---------------------------------------------------------------

let seed = 7;
const rnd = () => { seed = (seed * 16807) % 2147483647; return seed / 2147483647; };
const pick = (list) => list[Math.floor(rnd() * list.length)];

function canvas(w, h, paint) {
  const c = document.createElement('canvas');
  c.width = w; c.height = h;
  paint(c.getContext('2d'), w, h);
  return c;
}
const dots = (colors) => (g, w = 16, h = 16) => {
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { g.fillStyle = pick(colors); g.fillRect(x, y, 1, 1); }
};
const rect = (g, color, x, y, w, h) => { g.fillStyle = color; g.fillRect(x, y, w, h); };
const planks = (colors, line) => (g) => {
  for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x += 2) rect(g, pick(colors), x, y, 2, 1);
  for (let r = 0; r < 4; r++) { rect(g, line, 0, r * 4 + 3, 16, 1); rect(g, line, (r * 7 + 3) % 16, r * 4, 1, 4); }
};
const tiles = (colors, line) => (g) => {
  dots(colors)(g);
  for (let r = 0; r < 4; r++) {
    rect(g, line, 0, r * 4 + 3, 16, 1);
    for (let x = r % 2 ? 2 : 6; x < 16; x += 8) rect(g, line, x, r * 4, 1, 4);
  }
};
const PAINT = {
  grassTop: dots(['#6fa84a', '#79b352', '#659d43', '#82ba5a', '#5f963f']),
  grassSide: (g) => {
    dots(['#86603f', '#7a5638', '#926a48', '#6f4e32'])(g);
    for (let x = 0; x < 16; x++) for (let y = 0; y < 3 + Math.floor(rnd() * 3); y++) rect(g, pick(['#6fa84a', '#79b352', '#5f963f']), x, y, 1, 1);
  },
  dirt: dots(['#86603f', '#7a5638', '#926a48', '#6f4e32']),
  stone: dots(['#7f8385', '#777b7d', '#888c8e', '#6f7375']),
  sand: dots(['#d9c893', '#d0be87', '#e2d29f']),
  gravel: dots(['#8d8580', '#7b7470', '#a09893', '#6b6562', '#968c84']),
  cobble: (g) => {
    dots(['#7d8184', '#8b8f91', '#73777a'])(g);
    for (const [x, y, w, h] of [[0, 0, 6, 5], [7, 0, 8, 4], [0, 6, 4, 5], [5, 5, 6, 6], [12, 5, 4, 6], [0, 12, 7, 4], [8, 12, 8, 4]]) {
      g.strokeStyle = '#585c5f'; g.strokeRect(x + 0.5, y + 0.5, w, h);
    }
  },
  stonebrick: tiles(['#8c9092', '#858a8c', '#93979a'], '#62676a'),
  planks: planks(['#b98f56', '#c1975d', '#b0874f'], '#8c6a3c'),
  floor: planks(['#8a5f38', '#92663d', '#815833'], '#5f4125'),
  redplanks: planks(['#a4503a', '#ab5740', '#994934'], '#743524'),
  whiteplanks: planks(['#e6dfcd', '#ece6d6', '#ddd5c1'], '#bdb39b'),
  roof: tiles(['#8f4a39', '#9a5240', '#834232'], '#612f23'),
  darkroof: tiles(['#4b4a55', '#53525e', '#43424c'], '#302f38'),
  tealroof: tiles(['#3f7f7d', '#478a87', '#387270'], '#275351'),
  logSide: (g) => { for (let x = 0; x < 16; x++) { const c = pick(['#5d452a', '#6a5031', '#523c24']); for (let y = 0; y < 16; y++) rect(g, rnd() > 0.85 ? '#46331e' : c, x, y, 1, 1); } },
  logTop: (g) => { rect(g, '#5d452a', 0, 0, 16, 16); ['#c39d62', '#a98650', '#c39d62', '#a98650', '#c39d62'].forEach((c, i) => rect(g, c, 1 + i, 1 + i, 14 - i * 2, 14 - i * 2)); },
  leaves: (g) => { for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) if (rnd() > 0.16) rect(g, pick(['#3f7a35', '#4b8a3f', '#356a2d', '#57984a']), x, y, 1, 1); },
  farmland: (g) => { dots(['#5a3b22', '#523520', '#623f26'])(g); for (let y = 1; y < 16; y += 4) rect(g, '#3f2817', 0, y, 16, 2); },
  wheat: (g) => {
    for (let x = 1; x < 16; x += 2) {
      const top = 2 + Math.floor(rnd() * 4);
      rect(g, '#a7a04a', x, top + 5, 1, 16);
      rect(g, '#e0bf55', x, top, 1, 6); rect(g, '#f0d679', x - (x % 4 === 1 ? 1 : 0), top + 1, 2, 3);
    }
  },
  tallgrass: (g) => { for (let x = 1; x < 16; x += 2) rect(g, pick(['#5f963f', '#79b352', '#6fa84a']), x, 7 + Math.floor(rnd() * 6), 1, 12); },
  coarse: dots(['#77553a', '#6b4b32', '#836046', '#5d402a', '#8d7258']),
  bar: dots(['#a2a8ad', '#8f959a', '#b2b7bb']),
  cane: (g) => { for (const x of [1, 5, 9, 13]) for (let y = 0; y < 16; y++) { rect(g, pick(['#93b85f', '#86ad54', '#a2c46e']), x, y, 2, 1); if (y % 6 === 5) rect(g, '#6d9143', x - 1, y, 4, 1); } },
  flower: (g) => { rect(g, '#5f963f', 7, 9, 2, 7); rect(g, '#e8564a', 5, 4, 6, 6); rect(g, '#ffd75e', 7, 6, 2, 2); },
  water: dots(['#3f7fcf', '#4687d6', '#3a78c6', '#4f90dc']),
  glass: (g) => { rect(g, '#dff3f5', 0, 0, 16, 16); g.clearRect(1, 1, 14, 14); g.fillStyle = 'rgba(190,230,240,.35)'; g.fillRect(1, 1, 14, 14); for (let i = 0; i < 5; i++) rect(g, '#ffffff', 3 + i, 8 - i, 1, 1); },
  wood: planks(['#9a7444', '#a27b4a', '#926d3e'], '#7a5930'),
  door: (g) => { planks(['#7d5730', '#865e35', '#75512c'], '#553a1e')(g); },
  doorTall: (g) => {
    for (let y = 0; y < 32; y++) for (let x = 0; x < 16; x++) rect(g, pick(['#7d5730', '#865e35', '#75512c']), x, y, 1, 1);
    for (const y of [1, 9, 18, 25]) { g.strokeStyle = '#4c331a'; g.strokeRect(2.5, y + 0.5, 11, 6); }
    rect(g, '#e2c25a', 12, 16, 2, 2);
  },
  chestSide: (g) => { dots(['#a5722c', '#ad7a33', '#9b6a27'])(g); g.strokeStyle = '#4b3212'; g.strokeRect(0.5, 0.5, 15, 15); rect(g, '#4b3212', 0, 5, 16, 1); rect(g, '#d8d8d8', 7, 4, 2, 4); },
  barrelSide: (g) => { planks(['#8d6536', '#96703f', '#845d30'], '#5e4120')(g); rect(g, '#4c4c4c', 0, 2, 16, 1); rect(g, '#4c4c4c', 0, 13, 16, 1); },
  barrelTop: (g) => { rect(g, '#5e4120', 0, 0, 16, 16); rect(g, '#96703f', 2, 2, 12, 12); rect(g, '#3d2a14', 6, 6, 4, 4); },
  hay: (g) => { dots(['#d8b43c', '#c9a531', '#e4c24f', '#bb9728'])(g); rect(g, '#a3432b', 0, 3, 16, 1); rect(g, '#a3432b', 0, 12, 16, 1); },
  craftTop: (g) => { rect(g, '#6d4a28', 0, 0, 16, 16); for (let i = 0; i < 3; i++) for (let j = 0; j < 3; j++) rect(g, '#b98f56', 2 + i * 4, 2 + j * 4, 3, 3); },
  craftSide: (g) => { planks(['#a97d48', '#b1854f', '#9f7440'], '#6d4a28')(g); rect(g, '#6d4a28', 0, 0, 16, 3); rect(g, '#8c9092', 3, 6, 4, 2); rect(g, '#6d4a28', 4, 8, 2, 5); },
  shelf: (g) => { rect(g, '#9a7444', 0, 0, 16, 16); for (const y of [2, 9]) for (let x = 1; x < 15; x += 2) rect(g, pick(['#a63a33', '#3a62a6', '#3f7a35', '#c9a531', '#6a3f86']), x, y, 2, 5); },
  composter: (g) => { planks(['#8a6236', '#936b3d', '#815a30'], '#5b3f1e')(g); rect(g, '#5b3f1e', 0, 0, 16, 1); rect(g, '#5b3f1e', 0, 0, 2, 16); rect(g, '#5b3f1e', 14, 0, 2, 16); },
  compost: dots(['#5f4a24', '#6d5a2c', '#4d6b2c', '#7a6a35']),
  arrowTop: (g) => { rect(g, '#d8c69a', 0, 0, 16, 16); rect(g, '#5e4120', 0, 0, 16, 2); rect(g, '#5e4120', 0, 14, 16, 2); for (let i = 0; i < 8; i++) rect(g, '#7a3a2a', 4 + i, 4 + i, 2, 1); },
  iron: dots(['#4a4d52', '#54575c', '#404348']),
  cloth: dots(['#c43d33', '#bb372e', '#cd453a']),
  linen: dots(['#efece2', '#e6e2d5', '#f6f3ea']),
  carpet: dots(['#2f6b8a', '#357493', '#2a627f']),
  flag: (g) => { dots(['#f0c23b', '#eabb33', '#f6ca48'])(g); rect(g, '#2c5a45', 0, 6, 16, 4); rect(g, '#2c5a45', 6, 0, 4, 16); },
  book: (g) => { rect(g, '#7a2f63', 0, 0, 16, 16); rect(g, '#f3ead0', 13, 1, 3, 14); rect(g, '#e2c25a', 4, 4, 5, 5); },
  glow: dots(['#ffd98a', '#ffcf73', '#ffe3a3']),
  beacon: dots(['#9beef0', '#b8f7f5', '#83e2e6']),
  redroof: tiles(['#b5562f', '#c06038', '#a94d29'], '#7a3519'),
  bricks: tiles(['#9c5a48', '#a5614e', '#925242'], '#c9b7a6'),
  deepslate: dots(['#4d4f54', '#56585d', '#45474b', '#5c5e63']),
  oreiron: (g) => { dots(['#7f8385', '#777b7d', '#888c8e', '#6f7375'])(g); for (const [x, y] of [[3, 3], [10, 2], [6, 7], [12, 9], [3, 12], [9, 12]]) { rect(g, '#d9a67e', x, y, 3, 2); rect(g, '#efc6a4', x + 1, y, 1, 1); } },
  furnaceFront: (g) => { dots(['#6f7376', '#787c7f', '#676b6e'])(g); rect(g, '#3a3c3e', 3, 8, 10, 6); rect(g, '#ff9a3c', 5, 10, 6, 3); rect(g, '#ffd36b', 6, 11, 4, 2); rect(g, '#3a3c3e', 3, 3, 10, 2); },
  smithTop: (g) => { rect(g, '#3c3f47', 0, 0, 16, 16); rect(g, '#54575f', 1, 1, 14, 14); rect(g, '#3c3f47', 4, 4, 8, 8); },
  smithSide: (g) => { planks(['#5f3b2c', '#684232', '#563527'], '#3a2219')(g); rect(g, '#3c3f47', 0, 0, 16, 5); },
  chiseled: (g) => { dots(['#8c9092', '#858a8c'])(g); g.strokeStyle = '#5a5f62'; g.strokeRect(1.5, 1.5, 12, 12); g.strokeRect(4.5, 4.5, 6, 6); },
};
const GLOWING = new Set(['glow', 'beacon']);
const CUTOUT = new Set(['leaves', 'wheat', 'tallgrass', 'flower', 'cane']);
const SEE_THROUGH = new Set(['water', 'glass']);

// ---- models: what boxes a block is made of ------------------------------------

const box = (w, h, d, t, x = 0, y = 0, z = 0) => ({ s: [w, h, d], o: [x, y, z], t });
const cube = (t) => [box(1, 1, 1, t)];
const sides = (side, top, bottom = top) => [side, side, top, bottom, side, side];
const cross = (t, h = 1) => [{ cross: true, s: [0.95, h, 0.95], o: [0, h / 2 - 0.5, 0], t }];

const MODELS = {
  grass: () => cube(sides('grassSide', 'grassTop', 'dirt')),
  log: () => cube(sides('logSide', 'logTop')),
  farmland: () => [box(1, 0.94, 1, sides('dirt', 'farmland', 'dirt'), 0, -0.03, 0)],
  waterTop: () => [box(1, 0.86, 1, 'water', 0, -0.07, 0)],
  wheat: () => cross('wheat', 0.9),
  tallgrass: () => cross('tallgrass', 0.8),
  flower: () => cross('flower', 0.8),
  cane: () => cross('cane'),
  whitecarpet: () => [box(1, 0.07, 1, 'linen', 0, -0.465, 0)],
  slab: (b) => [box(1, 0.5, 1, b.tex, 0, -0.25, 0)],
  bars: (b) => [box(0.1, 1, 0.1, 'bar'), ...b.arms.flatMap((side) => {
    const [x, z] = { north: [0, -1], south: [0, 1], west: [-1, 0], east: [1, 0] }[side];
    return [box(x ? 0.5 : 0.05, 0.05, z ? 0.5 : 0.05, 'bar', x * 0.25, 0.45, z * 0.25), ...[0.25, 0.5].map((far) => box(0.06, 1, 0.06, 'bar', x * far, 0, z * far))];
  })],
  barrel: () => cube(sides('barrelSide', 'barrelTop')),
  hay: () => cube(sides('hay', 'hay')),
  crafting: () => cube(sides('craftSide', 'craftTop', 'planks')),
  bookshelf: () => cube(sides('shelf', 'planks')),
  fletching: () => cube(sides('craftSide', 'arrowTop', 'planks')),
  chest: () => [box(0.88, 0.86, 0.88, 'chestSide', 0, -0.07, 0)],
  carpet: () => [box(1, 0.07, 1, 'carpet', 0, -0.465, 0)],
  stair: (b) => [box(1, 0.5, 1, b.tex, 0, -0.25, 0), box(1, 0.5, 0.5, b.tex, 0, 0.25, -0.25)],
  cobblewall: () => [box(0.5, 1, 0.5, 'cobble')],
  composter: () => [
    box(1, 1, 0.14, 'composter', 0, 0, 0.43), box(1, 1, 0.14, 'composter', 0, 0, -0.43),
    box(0.14, 1, 0.72, 'composter', 0.43, 0, 0), box(0.14, 1, 0.72, 'composter', -0.43, 0, 0),
    box(0.72, 0.7, 0.72, 'compost', 0, -0.1, 0)],
  fence: () => [box(0.26, 1, 0.26, 'wood')],
  gate: () => [
    box(0.14, 0.75, 0.14, 'wood', -0.42, 0, 0), box(0.14, 0.75, 0.14, 'wood', 0.42, 0, 0),
    box(0.84, 0.16, 0.1, 'wood', 0, 0.22, 0), box(0.84, 0.16, 0.1, 'wood', 0, -0.12, 0), box(0.14, 0.34, 0.1, 'wood', 0, 0.05, 0)],
  door: () => [box(0.98, 1.98, 0.19, 'doorTall', 0, 0.5, -0.38)],
  bed: () => [
    box(0.96, 0.22, 1.96, 'wood', 0, -0.3, 0.5), box(0.98, 0.24, 1.4, 'cloth', 0, -0.07, 0.78),
    box(0.98, 0.24, 0.56, 'linen', 0, -0.07, -0.2)],
  walltorch: () => [box(0.12, 0.55, 0.12, 'wood', 0, -0.05, 0.36), box(0.16, 0.16, 0.16, 'glow', 0, 0.28, 0.36)],
  lantern: () => [box(0.36, 0.44, 0.36, 'glow', 0, -0.25, 0), box(0.42, 0.08, 0.42, 'iron', 0, -0.46, 0), box(0.42, 0.08, 0.42, 'iron', 0, 0, 0), box(0.08, 0.14, 0.08, 'iron', 0, 0.1, 0)],
  sign: (b) => b.wall ? [box(0.98, 0.52, 0.1, 'planks', 0, 0.24, -0.44)] : [box(0.1, 0.56, 0.1, 'wood', 0, -0.22, 0), box(0.98, 0.52, 0.1, 'planks', 0, 0.24, 0)],
  banner: () => [box(0.1, 1.9, 0.1, 'wood', 0, 0.45, 0), box(0.86, 0.08, 0.12, 'wood', 0, 1.36, 0), box(0.8, 1.35, 0.06, 'flag', 0, 0.68, 0.08)],
  lectern: () => [box(0.9, 0.14, 0.9, 'wood', 0, -0.43, 0), box(0.42, 0.7, 0.42, 'shelf', 0, -0.05, 0), box(0.98, 0.16, 0.8, 'planks', 0, 0.36, 0), box(0.6, 0.08, 0.5, 'linen', 0, 0.48, 0)],
  beacon: () => [box(0.7, 0.7, 0.7, 'beacon', 0, -0.1, 0)],
  book: () => [box(0.7, 0.2, 0.9, 'book')],
  gap: () => [],
  smithing: () => cube(sides('smithSide', 'smithTop', 'smithSide')),
  blastfurnace: () => cube(sides('furnaceFront', 'stone')),
  anvil: () => [box(0.75, 0.25, 0.75, 'iron', 0, -0.375, 0), box(0.35, 0.35, 0.5, 'iron', 0, -0.08, 0), box(0.62, 0.36, 1, 'iron', 0, 0.28, 0)],
  brewing: () => [box(0.8, 0.12, 0.8, 'stone', 0, -0.44, 0), box(0.12, 0.8, 0.12, 'glow', 0, 0, 0), box(0.2, 0.3, 0.2, 'glass', 0.28, -0.2, 0.1), box(0.2, 0.3, 0.2, 'glass', -0.28, -0.2, 0.1)],
  ladder: () => [box(0.1, 1, 0.08, 'wood', -0.36, 0, -0.42), box(0.1, 1, 0.08, 'wood', 0.36, 0, -0.42), ...[-0.35, -0.1, 0.15, 0.4].map((y) => box(0.74, 0.08, 0.08, 'wood', 0, y, -0.42))],
  rail: () => [box(1, 0.05, 0.1, 'iron', 0, -0.4, -0.3), box(1, 0.05, 0.1, 'iron', 0, -0.4, 0.3), box(0.16, 0.05, 0.9, 'wood', -0.25, -0.46, 0), box(0.16, 0.05, 0.9, 'wood', 0.25, -0.46, 0)],
};
const modelOf = (b) => (MODELS[b.type] ? MODELS[b.type](b) : cube(b.type));
const JOINS = new Set(['fence', 'gate', 'cobblewall', 'log', 'planks', 'redplanks', 'cobble', 'stonebrick']);
const RAIL = [box(0.12, 0.17, 0.5, 'wood', 0, 0.28, -0.25), box(0.12, 0.17, 0.5, 'wood', 0, -0.12, -0.25)];
const TURN = [[0, -1], [-1, 0], [0, 1], [1, 0]]; // where -z points after n quarter turns

// ---- the world ------------------------------------------------------------------

const TIMES = {
  day: { sun: '#fff1d2', power: 2.7, at: [-34, 52, 40], sky: 1.55, night: 0 },
  dawn: { sun: '#ffb27c', power: 2.8, at: [70, 26, 34], sky: 1.05, night: 0.25 },
  night: { sun: '#8fa8ff', power: 0.4, at: [-30, 50, 20], sky: 0.32, night: 1 },
};

export function createWorld(host, { still = false } = {}) {
  const renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true, powerPreference: 'high-performance' });
  renderer.shadowMap.enabled = true;
  renderer.shadowMap.type = THREE.PCFSoftShadowMap;
  renderer.shadowMap.autoUpdate = false;
  host.appendChild(renderer.domElement);
  const scene = new THREE.Scene();
  const camera = new THREE.PerspectiveCamera(34, 1, 0.5, 400);
  const controls = new OrbitControls(camera, renderer.domElement);
  Object.assign(controls, { enableDamping: true, dampingFactor: 0.08, enablePan: false, minDistance: 6, maxDistance: 120, maxPolarAngle: 1.45, enableZoom: true });
  const sun = new THREE.DirectionalLight('#fff', 2.5);
  sun.castShadow = true;
  sun.shadow.mapSize.set(2048, 2048);
  Object.assign(sun.shadow.camera, { left: -46, right: 46, top: 46, bottom: -46, near: 1, far: 190 });
  sun.shadow.bias = -0.0008;
  sun.shadow.normalBias = 0.04;
  const sky = new THREE.HemisphereLight('#dcecff', '#8d7a58', 1.5);
  scene.add(sun, sun.target, sky);

  const night = { value: 0 };
  const textures = {};
  const texture = (name) => {
    if (!textures[name]) {
      const c = canvas(16, name === 'doorTall' ? 32 : 16, PAINT[name]);
      const t = new THREE.CanvasTexture(c);
      t.magFilter = THREE.NearestFilter;
      t.minFilter = THREE.NearestMipmapLinearFilter;
      t.wrapS = t.wrapT = THREE.RepeatWrapping;
      t.colorSpace = THREE.SRGBColorSpace;
      t.anisotropy = 4;
      textures[name] = t;
    }
    return textures[name];
  };
  const materials = {};
  const material = (name) => {
    if (materials[name]) return materials[name];
    const base = { map: texture(name) };
    if (CUTOUT.has(name)) Object.assign(base, { alphaTest: 0.5, side: THREE.DoubleSide });
    if (SEE_THROUGH.has(name)) Object.assign(base, { transparent: true, opacity: name === 'water' ? 0.82 : 1, depthWrite: false });
    if (GLOWING.has(name)) return (materials[name] = new THREE.MeshBasicMaterial(base));
    const m = new THREE.MeshLambertMaterial(base);
    m.onBeforeCompile = (shader) => { // lamps light the blocks around them, by the game's own count
      shader.uniforms.uNight = night;
      shader.vertexShader = shader.vertexShader
        .replace('#include <common>', '#include <common>\nattribute float aLight;\nvarying float vLit;')
        .replace('#include <begin_vertex>', '#include <begin_vertex>\nvLit = aLight;');
      shader.fragmentShader = shader.fragmentShader
        .replace('#include <common>', '#include <common>\nuniform float uNight;\nvarying float vLit;')
        .replace('#include <opaque_fragment>', 'outgoingLight += diffuseColor.rgb * vec3(1.0, 0.74, 0.44) * pow(vLit / 15.0, 1.7) * uNight * 1.15;\n#include <opaque_fragment>');
    };
    return (materials[name] = m);
  };

  function geometry(part) {
    const [w, h, d] = part.s;
    let g;
    if (part.cross) {
      const a = new THREE.PlaneGeometry(w * 1.2, h).rotateY(Math.PI / 4);
      const b = new THREE.PlaneGeometry(w * 1.2, h).rotateY(-Math.PI / 4);
      g = new THREE.BufferGeometry();
      for (const [name, size] of [['position', 3], ['normal', 3], ['uv', 2]]) {
        g.setAttribute(name, new THREE.Float32BufferAttribute([...a.attributes[name].array, ...b.attributes[name].array], size));
      }
      g.setIndex([...a.index.array, ...[...b.index.array].map((i) => i + 4)]);
    } else {
      g = new THREE.BoxGeometry(w, h, d);
      const span = [[d, h], [d, h], [w, d], [w, d], [w, h], [w, h]];
      const uv = g.attributes.uv;
      const whole = ['doorTall', 'flag', 'book', 'chestSide'].includes(part.t);
      if (!whole) for (let i = 0; i < 24; i++) uv.setXY(i, uv.getX(i) * span[i >> 2][0], uv.getY(i) * span[i >> 2][1]);
      if (!Array.isArray(part.t)) g.clearGroups();
    }
    return g.translate(...part.o);
  }
  const materialFor = (part) => (Array.isArray(part.t) ? part.t.map(material) : material(part.t));

  // Every instance the page can ever show, gathered per part.
  const all = visible([...CITY]);
  const kinds = new Map();
  const items = [];
  const add = (block, part, turn, need) => {
    const id = JSON.stringify(part);
    if (!kinds.has(id)) kinds.set(id, { part, items: [] });
    const item = { block, turn, need, on: false, at: 0, from: 0, k: 0 };
    kinds.get(id).items.push(item);
    items.push(item);
  };
  for (const b of BLOCKS) {
    for (const part of modelOf(b)) add(b, part, b.dir);
    if (b.type === 'fence' && !b.lone) {
      TURN.forEach(([dx, dz], turn) => {
        const n = all.get(`${b.x + dx},${b.y},${b.z + dz}`);
        if (n && JOINS.has(n.type) && !n.lone) for (const part of RAIL) add(b, part, turn, `${n.x},${n.y},${n.z}`);
      });
    }
  }
  const matrix = new THREE.Matrix4();
  const turns = [0, 1, 2, 3].map((t) => new THREE.Quaternion().setFromAxisAngle(new THREE.Vector3(0, 1, 0), t * Math.PI / 2));
  const place = new THREE.Vector3();
  const size = new THREE.Vector3();
  for (const kind of kinds.values()) {
    const g = geometry(kind.part);
    const n = kind.items.length;
    const light = new THREE.InstancedBufferAttribute(new Float32Array(n), 1);
    g.setAttribute('aLight', light);
    const mesh = new THREE.InstancedMesh(g, materialFor(kind.part), n);
    mesh.frustumCulled = false;
    const name = Array.isArray(kind.part.t) ? kind.part.t[0] : kind.part.t;
    mesh.castShadow = !SEE_THROUGH.has(name) && !GLOWING.has(name);
    mesh.receiveShadow = !GLOWING.has(name);
    kind.items.forEach((item, i) => { Object.assign(item, { mesh, i, light }); draw(item, 0); });
    scene.add(mesh);
  }
  function draw(item, k) {
    item.k = k;
    const { x, y, z } = item.block;
    const rise = item.on ? (1 - k) * 3 : 0;
    const s = k <= 0 ? 0 : item.on ? Math.min(1.06, k * 1.25) - Math.max(0, k - 0.85) * 0.4 : k;
    matrix.compose(place.set(x, y + rise, z), turns[item.turn], size.setScalar(k >= 1 ? 1 : Math.max(0, s)));
    item.mesh.setMatrixAt(item.i, matrix);
    item.mesh.instanceMatrix.needsUpdate = true;
  }

  // Sign faces, which are the only readable text in the world.
  const faces = BLOCKS.filter((b) => b.type === 'sign').map((b) => {
    const c = canvas(192, 100, (g) => {
      g.font = '700 30px "IBM Plex Mono", monospace';
      g.textAlign = 'center';
      g.fillStyle = '#2a1c0c';
      b.text.forEach((line, i) => g.fillText(line, 96, (b.text.length === 1 ? 60 : 42) + i * 36, 180));
    });
    const t = new THREE.CanvasTexture(c);
    t.colorSpace = THREE.SRGBColorSpace;
    const m = new THREE.Mesh(new THREE.PlaneGeometry(0.96, 0.5), new THREE.MeshBasicMaterial({ map: t, transparent: true }));
    const out = b.dir === 2 ? -1 : 1;
    m.position.set(b.x, b.y + 0.24, b.z + (b.wall ? -0.38 : 0.06) * out);
    m.rotation.y = out < 0 ? Math.PI : 0;
    m.visible = false;
    scene.add(m);
    return { m, b };
  });

  // Clouds drift around and below the island, never between it and the reader.
  const clouds = new THREE.Group();
  const puff = new THREE.MeshBasicMaterial({ color: '#fff', transparent: true, opacity: 0.8 });
  for (let i = 0; i < 16; i++) {
    const a = (i / 16) * Math.PI * 2;
    const c = new THREE.Group();
    for (let j = 0; j < 3; j++) {
      const m = new THREE.Mesh(new THREE.BoxGeometry(8 + rnd() * 9, 1.6, 5 + rnd() * 6), puff);
      m.position.set(j * 5 - 5, j % 2, rnd() * 5);
      c.add(m);
    }
    c.position.set(SIZE.x / 2 + Math.cos(a) * (62 + rnd() * 30), -20 - rnd() * 10, SIZE.z / 2 + Math.sin(a) * (66 + rnd() * 30));
    clouds.add(c);
  }
  scene.add(clouds);

  // ---- things a slide adds: people, marks, floating items ------------------------

  const flat = (color) => new THREE.MeshLambertMaterial({ color });
  function person(coat) {
    const g = new THREE.Group();
    const skin = flat('#c99a76');
    const cloth = flat(coat);
    const limb = (w, h, d, m, x, y, z) => { const p = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), m); p.position.set(x, y, z); p.castShadow = true; g.add(p); return p; };
    const legs = [limb(0.2, 0.55, 0.22, flat('#4a3a2c'), -0.13, 0.27, 0), limb(0.2, 0.55, 0.22, flat('#4a3a2c'), 0.13, 0.27, 0)];
    limb(0.56, 0.75, 0.36, cloth, 0, 0.88, 0);
    limb(0.74, 0.2, 0.26, cloth, 0, 0.98, 0.2);
    limb(0.44, 0.5, 0.42, skin, 0, 1.5, 0);
    limb(0.12, 0.2, 0.12, skin, 0, 1.42, 0.26);
    limb(0.46, 0.09, 0.03, flat('#46311f'), 0, 1.58, 0.21);
    limb(0.5, 0.16, 0.48, cloth, 0, 1.8, 0);
    g.userData.legs = legs;
    return g;
  }
  const line = (color, opacity = 1) => new THREE.MeshBasicMaterial({ color, transparent: true, opacity, depthWrite: opacity === 1 });
  function outline([x, y, z], [w, h, d], color, fill = 0.22) {
    const g = new THREE.Group();
    const shape = new THREE.BoxGeometry(w + 0.08, h + 0.08, d + 0.08);
    const body = new THREE.Mesh(shape, line(color, fill));
    const edge = new THREE.LineSegments(new THREE.EdgesGeometry(shape), new THREE.LineBasicMaterial({ color, depthTest: false }));
    edge.renderOrder = 5;
    g.add(body, edge);
    g.position.set(x + (w - 1) / 2, y + (h - 1) / 2, z + (d - 1) / 2);
    return g;
  }
  function digits(value) {
    return new THREE.CanvasTexture(canvas(64, 64, (g) => {
      g.fillStyle = value >= 8 ? 'rgba(30,110,62,.86)' : 'rgba(190,38,28,.92)';
      g.fillRect(3, 3, 58, 58);
      g.fillStyle = '#fff'; g.font = '700 34px "IBM Plex Mono", monospace'; g.textAlign = 'center';
      g.fillText(value, 32, 44);
    }));
  }
  function mark(m) {
    if (m.box) return outline(m.box, m.size || [1, 1, 1], m.color, m.fill);
    const g = new THREE.Group();
    if (m.path) {
      const mat = line(m.color);
      for (let i = 1; i < m.path.length; i++) {
        const a = new THREE.Vector3(...m.path[i - 1]);
        const b = new THREE.Vector3(...m.path[i]);
        const n = Math.max(1, Math.round(a.distanceTo(b) / 0.8));
        for (let j = 0; j < n; j++) {
          const step = new THREE.Mesh(new THREE.BoxGeometry(0.3, 0.12, 0.3), mat);
          step.position.lerpVectors(a, b, j / n);
          step.position.y -= 0.36;
          g.add(step);
        }
      }
      g.userData.trail = true;
    }
    if (m.light) {
      const [x0, x1, z0, z1, y] = m.light;
      for (let x = x0; x <= x1; x++) for (let z = z0; z <= z1; z++) {
        const there = cells.get(`${x},${y},${z}`);
        if (there && !['carpet', 'walltorch'].includes(there.type)) continue;
        const p = new THREE.Mesh(new THREE.PlaneGeometry(0.86, 0.86), new THREE.MeshBasicMaterial({ map: digits(light.get(`${x},${y},${z}`) || 0), transparent: true }));
        p.rotation.x = -Math.PI / 2;
        p.position.set(x, y - 0.47, z);
        g.add(p);
      }
    }
    return g;
  }
  function floating(list) {
    const g = new THREE.Group();
    list.forEach(({ type, at }) => {
      const prop = new THREE.Group();
      for (const part of modelOf({ type, dir: 0 })) {
        const geo = geometry(part);
        geo.setAttribute('aLight', new THREE.Float32BufferAttribute(new Float32Array(geo.attributes.position.count).fill(8), 1));
        prop.add(new THREE.Mesh(geo, materialFor(part)));
      }
      prop.position.set(...at);
      prop.userData.y = at[1];
      g.add(prop);
    });
    return g;
  }

  let cells = new Map();
  let light = new Map();
  let extras = new THREE.Group();
  let walkers = [];
  let props = null;
  const focus = new THREE.Group();
  scene.add(extras, focus);
  let time = { ...TIMES.day, sunAt: new THREE.Vector3(...TIMES.day.at), color: new THREE.Color(TIMES.day.sun) };
  let timeTo = TIMES.day;
  let flight = null;
  let free = { left: 0, right: 0, top: 0, bottom: 0 };
  let pins = [];
  let last = null;

  const dispose = (group) => group.traverse((o) => { if (o.geometry && !o.isInstancedMesh) o.geometry.dispose(); });

  function eyeFor({ look, from, far }) {
    const w = host.clientWidth - free.left - free.right;
    const h = host.clientHeight - free.top - free.bottom;
    const fit = Math.max(1, 1.12 / Math.max(0.3, w / h)) * Math.max(1, host.clientHeight / Math.max(1, h) * 0.92);
    const [turn, tilt] = from.map((a) => a * Math.PI / 180);
    const d = far * fit;
    const target = new THREE.Vector3(...look);
    return { target, eye: new THREE.Vector3(Math.sin(turn) * Math.cos(tilt), Math.sin(tilt), Math.cos(turn) * Math.cos(tilt)).multiplyScalar(d).add(target) };
  }

  /** Show a slide: the groups that are on, where to stand, the hour, and extras. */
  function show(s, { jump = false } = {}) {
    const now = performance.now();
    const quick = still || jump;
    cells = visible(s.groups);
    light = lightMap(cells);
    let first = Infinity;
    const changed = [];
    for (const item of items) {
      const b = item.block;
      const on = cells.get(`${b.x},${b.y},${b.z}`) === b && (!item.need || cells.has(item.need));
      let l = 0;
      for (const [a, c, d] of [[0, 0, 0], [1, 0, 0], [-1, 0, 0], [0, 1, 0], [0, -1, 0], [0, 0, 1], [0, 0, -1]]) l = Math.max(l, light.get(`${b.x + a},${b.y + c},${b.z + d}`) || 0);
      if (item.light.array[item.i] !== l) { item.light.array[item.i] = l; item.light.needsUpdate = true; }
      if (on !== item.on) {
        item.on = on;
        item.order = b.group === 'terrain' ? -1 : b.y * 3 + (b.x + b.z) * 0.35;
        if (on && item.order >= 0) first = Math.min(first, item.order);
        changed.push(item);
      }
    }
    const spread = Math.max(1, ...changed.filter((i) => i.on && i.order >= 0).map((i) => i.order - first));
    for (const item of changed) {
      if (quick || item.order < 0) { draw(item, item.on ? 1 : 0); item.at = 0; continue; }
      item.at = now + (item.on ? 250 + ((item.order - first) / spread) * 1300 : 0);
    }
    moving = changed.filter((i) => i.at);
    for (const f of faces) f.m.visible = false;
    faceAt = now + (quick ? 0 : 1500);

    scene.remove(extras); dispose(extras);
    extras = new THREE.Group();
    (s.marks || []).forEach((m) => extras.add(mark(m)));
    walkers = (s.people || []).map((p) => {
      const g = person(p.coat);
      const pts = p.walk.map((q) => new THREE.Vector3(q[0], q[1] - 0.5, q[2]));
      const lengths = pts.map((q, i) => (i ? q.distanceTo(pts[i - 1]) : 0));
      extras.add(g);
      return { g, pts, lengths, total: lengths.reduce((a, b) => a + b, 0), speed: p.speed || 1.5, off: p.off || 0, once: p.once };
    });
    props = s.floating ? floating(s.floating) : null;
    if (props) extras.add(props);
    scene.add(extras);
    began = now;

    timeTo = TIMES[s.time || 'day'];
    const goal = eyeFor(s.camera);
    if (quick) { camera.position.copy(goal.eye); controls.target.copy(goal.target); flight = null; settle(1); } else {
      flight = { t: now, eye: camera.position.clone(), target: controls.target.clone(), goal, long: 1700 };
    }
    last = s;
    renderer.shadowMap.needsUpdate = true;
  }
  let moving = [];
  let faceAt = 0;
  let began = 0;

  function settle(k) {
    time.power += (timeTo.power - time.power) * k;
    time.sky += (timeTo.sky - time.sky) * k;
    time.night += (timeTo.night - time.night) * k;
    time.color.lerp(new THREE.Color(timeTo.sun), k);
    time.sunAt.lerp(new THREE.Vector3(...timeTo.at), k);
    sun.intensity = time.power;
    sun.color.copy(time.color);
    sun.target.position.set(26, 0, 32);
    sun.position.copy(time.sunAt).add(sun.target.position);
    sky.intensity = time.sky;
    night.value = time.night;
    puff.opacity = 0.8 - time.night * 0.62;
  }

  /** Point at one requirement, or at nothing. */
  function point(boxAt) {
    dispose(focus);
    focus.clear();
    if (boxAt) focus.add(outline(boxAt.slice(0, 3), boxAt.length > 3 ? boxAt.slice(3) : [1, 1, 1], '#ffcf3f', 0.3));
  }

  /** Numbered DOM labels: [{ el, at: [x, y, z] }]. */
  function setPins(list) { pins = list; }

  function resize() {
    const w = host.clientWidth;
    const h = host.clientHeight;
    if (!w || !h) return;
    renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.75));
    renderer.setSize(w, h);
    camera.aspect = w / h;
    camera.setViewOffset(w, h, (free.right - free.left) / 2, (free.bottom - free.top) / 2, w, h);
    camera.updateProjectionMatrix();
  }
  /** How much of each edge the page's own panels cover. */
  function setFree(edges) {
    free = edges;
    resize();
    if (last && !flight) { const g = eyeFor(last.camera); camera.position.copy(g.eye); controls.target.copy(g.target); }
  }

  const v = new THREE.Vector3();
  let before = performance.now();
  function frame(now) {
    requestAnimationFrame(frame);
    if (document.hidden) { before = now; return; }
    const dt = Math.min(0.05, (now - before) / 1000);
    before = now;
    if (moving.length) {
      moving = moving.filter((item) => {
        const t = (now - item.at) / (item.on ? 380 : 220);
        if (t < 0) return true;
        const k = Math.min(1, t);
        const eased = 1 - (1 - k) ** 3;
        draw(item, item.on ? eased : 1 - eased);
        return k < 1;
      });
      renderer.shadowMap.needsUpdate = true;
    }
    if (faceAt && now >= faceAt) {
      for (const f of faces) f.m.visible = cells.get(`${f.b.x},${f.b.y},${f.b.z}`) === f.b;
      faceAt = 0;
    }
    if (Math.abs(time.power - timeTo.power) > 0.01 || Math.abs(time.night - timeTo.night) > 0.004) {
      settle(Math.min(1, dt * 3));
      renderer.shadowMap.needsUpdate = true;
    }
    if (flight) {
      const k = Math.min(1, (now - flight.t) / flight.long);
      const e = k < 0.5 ? 4 * k ** 3 : 1 - (-2 * k + 2) ** 3 / 2;
      camera.position.lerpVectors(flight.eye, flight.goal.eye, e);
      camera.position.y += Math.sin(Math.PI * e) * Math.min(9, flight.eye.distanceTo(flight.goal.eye) * 0.14);
      controls.target.lerpVectors(flight.target, flight.goal.target, e);
      if (k >= 1) flight = null;
    }
    const age = still ? 6 : (now - began) / 1000;
    for (const w of walkers) {
      let d = age * w.speed + w.off;
      const end = d >= w.total;
      if (w.once) d = Math.min(d, w.total); else { d %= w.total * 2; if (d > w.total) d = w.total * 2 - d; }
      let i = 1;
      while (i < w.pts.length - 1 && d > w.lengths[i]) { d -= w.lengths[i]; i++; }
      const a = w.pts[i - 1]; const b = w.pts[i];
      v.lerpVectors(a, b, Math.min(1, d / (w.lengths[i] || 1)));
      const dx = v.x - w.g.position.x; const dz = v.z - w.g.position.z;
      if (Math.hypot(dx, dz) > 0.0005 && w.placed) w.g.rotation.y = Math.atan2(dx, dz);
      w.g.position.copy(v);
      w.placed = true;
      const swing = w.once && end ? 0 : Math.sin(age * 8 * Math.min(1.4, w.speed / 1.5)) * 0.5;
      w.g.userData.legs[0].rotation.x = swing;
      w.g.userData.legs[1].rotation.x = -swing;
    }
    if (walkers.length && !still) renderer.shadowMap.needsUpdate = true;
    if (props) props.children.forEach((p, i) => { p.rotation.y = still ? 0.6 : age * 0.8 + i; p.position.y = p.userData.y + (still ? 0 : Math.sin(age * 1.6 + i) * 0.12); });
    const beat = still ? 1 : 0.62 + Math.sin(now / 260) * 0.38;
    focus.children.forEach((g) => { g.children[0].material.opacity = 0.12 + beat * 0.3; });
    extras.children.forEach((g) => { if (g.userData.trail && !still) g.children.forEach((c, i) => { c.scale.setScalar(0.7 + 0.5 * Math.max(0, Math.sin(now / 160 - i * 0.7))); }); });
    controls.update();
    camera.updateMatrixWorld();
    const w = host.clientWidth; const h = host.clientHeight;
    for (const p of pins) {
      v.set(...p.at).project(camera);
      const x = (v.x + 1) / 2 * w; const y = (1 - v.y) / 2 * h;
      const shown = v.z < 1 && x > free.left + 8 && x < w - free.right - 8 && y > 8 && y < h - free.bottom - 8 && now > began + (still ? 0 : 1500);
      p.el.style.transform = `translate(${x}px, ${y}px)`;
      p.el.classList.toggle('shown', shown);
    }
    renderer.render(scene, camera);
  }
  controls.addEventListener('start', () => { flight = null; });
  new ResizeObserver(resize).observe(host);
  resize();
  settle(1);
  requestAnimationFrame(frame);
  return { show, point, setPins, setFree };
}

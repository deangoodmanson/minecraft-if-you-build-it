// The guide's example town, as plain data: no three.js and no DOM in here, so
// the same blocks the page draws can be checked against the mod's own rules.
//
// x runs east, z runs south, y = 0 is the ground a player walks on inside the
// town. Every block belongs to a group; a slide switches groups on. Where two
// visible blocks share a cell, the one defined later wins, which is how a road
// replaces grass and a window replaces a wall.

import { BALLFIELD } from './ballfield.js';

export const SIZE = { x: 56, z: 80 };
export const HALL = [26, 1, 18];

const blocks = [];
let group = 'terrain';

function put(type, x, y, z, opts) {
  blocks.push({ type, x, y, z, group, dir: 0, ...opts });
}
function within(name, fn) {
  const before = group;
  group = name;
  fn();
  group = before;
}
function each(x0, x1, z0, z1, fn) {
  for (let z = z0; z <= z1; z++) for (let x = x0; x <= x1; x++) fn(x, z);
}
function rand(x, z) {
  const s = Math.sin(x * 127.1 + z * 311.7) * 43758.5453;
  return s - Math.floor(s);
}

// ---- the land: a cliff to the north, a river two deep to the west ----------

export function height(x, z) {
  if (z <= 6) return z <= 2 && x > 8 && x < 47 ? 5 : z <= 4 ? 4 : 3;
  if (x >= 3 && x <= 5) return -2;
  return z >= 52 ? 1 : 0;
}

each(0, SIZE.x - 1, 0, SIZE.z - 1, (x, z) => {
  const h = height(x, z);
  const river = h === -2;
  put(river ? 'sand' : 'grass', x, h, z);
  if (river) {
    put('water', x, -1, z);
    put('waterTop', x, 0, z);
  }
  const edge = x === 0 || z === 0 || x === SIZE.x - 1 || z === SIZE.z - 1;
  const around = [[1, 0], [-1, 0], [0, 1], [0, -1]].map(([a, b]) => height(x + a, z + b));
  const low = edge ? -4 : Math.min(...around);
  for (let y = h - 1; y >= low; y--) {
    put(y < h - 2 - Math.floor(rand(x, z) * 2) ? 'stone' : 'dirt', x, y, z);
  }
});

function tree(x, z, tall) {
  const g = height(x, z);
  for (let y = 1; y <= tall; y++) put('log', x, g + y, z);
  for (let dy = -1; dy <= 2; dy++) {
    const r = dy < 1 ? 2 : 1;
    each(-r, r, -r, r, (a, b) => {
      if (a === 0 && b === 0 && dy < 1) return;
      if (Math.abs(a) === r && Math.abs(b) === r && (dy > 0 || rand(x + a, z + b + dy) > 0.4)) return;
      put('leaves', x + a, g + tall + dy, z + b);
    });
  }
}

[[49, 50], [50, 73], [8, 73], [49, 56], [12, 3], [31, 2]].forEach(([x, z], i) => tree(x, z, 4 + (i % 2)));
// The trees the town clears when it grows south.
within('woods', () => [[10, 45], [18, 49], [37, 49], [12, 58], [20, 66], [36, 57], [44, 63], [34, 70]]
  .forEach(([x, z], i) => tree(x, z, 4 + (i % 2))));
// The Lumberjack's trees.
const TIMBER = [[40, 33], [44, 32], [50, 21], [50, 28], [51, 35]];
TIMBER.forEach(([x, z]) => tree(x, z, 5));

each(1, SIZE.x - 2, 7, SIZE.z - 2, (x, z) => {
  const r = rand(x * 3.3, z * 1.7);
  const wild = z > 38 || x > 47;
  if (wild && r > 0.93 && height(x, z) >= 0 && !(x > 21 && x < 32)) {
    within(x > 5 && x < 47 ? 'woods' : 'terrain', () => put(r > 0.975 ? 'flower' : 'tallgrass', x, height(x, z) + 1, z));
  }
});

// ---- the Border: fence where the land does not already stop a walker ------

const GATE_Z = 36;
within('fence', () => {
  for (let x = 6; x <= 46; x++) if (x < 25 || x > 27) put('fence', x, 1, GATE_Z);
  for (let z = 7; z < GATE_Z; z++) if (z !== 27) put('fence', 46, 1, z);
});
within('fencePost', () => put('fence', 46, 1, 27)); // the post a mistake takes away
within('gate', () => { for (let x = 25; x <= 27; x++) put('gate', x, 1, GATE_Z); });
within('flag', () => put('banner', 24, 2, GATE_Z));

// ---- the centre -----------------------------------------------------------

within('plaza', () => each(23, 29, 15, 20, (x, z) => put('stonebrick', x, 0, z)));
within('hall', () => put('lectern', ...HALL));
within('stores', () => {
  put('chest', 23, 1, 16);
  put('sign', 23, 1, 17, { text: ['[Treasury]'] });
  put('barrel', 29, 1, 16);
  put('sign', 29, 1, 17, { text: ['[Granary]'] });
  put('sign', 28, 1, 19, { text: ['[Notice]'] });
});

// ---- roads ----------------------------------------------------------------

const road = (x, z, y = 0) => put(rand(x, z) > 0.75 ? 'cobble' : 'gravel', x, y, z);
within('street', () => {
  each(8, 43, 21, 22, (x, z) => road(x, z));
  each(25, 27, 23, 35, (x, z) => road(x, z));
});
within('lamps', () => {
  const lamp = (x, z) => { put('fence', x, height(x, z) + 1, z, { lone: true }); put('lantern', x, height(x, z) + 2, z); };
  [[11, 20], [19, 20], [31, 20], [40, 20], [7, 22], [44, 22], [13, 23], [23, 23], [29, 23], [38, 23],
    [24, 28], [28, 28], [24, 34], [28, 34], [22, 17], [30, 17]].forEach(([x, z]) => lamp(x, z));
});
within('link', () => {
  each(25, 27, 36, 51, (x, z) => road(x, z));
  for (let x = 25; x <= 27; x++) put('stair', x, 1, 51, { dir: 2, tex: 'stonebrick' });
  each(25, 27, 52, 71, (x, z) => road(x, z, 1));
  each(21, 31, 72, 78, (x, z) => put('stonebrick', x, 1, z));
  const lamp = (x, z) => { put('fence', x, height(x, z) + 1, z, { lone: true }); put('lantern', x, height(x, z) + 2, z); };
  for (const z of [39, 45, 50, 56, 62, 68]) { lamp(24, z); lamp(28, z); }
  [[21, 72], [31, 72], [21, 78], [31, 78]].forEach(([x, z]) => { put('cobblewall', x, 2, z); put('lantern', x, 3, z); });
  put('chiseled', 26, 2, 75);
  put('beacon', 26, 3, 75);
});
within('linkStepBad', () => { // the same rise as a full block: a jump, not a road
  for (let x = 25; x <= 27; x++) put('grass', x, 1, 51);
});

// ---- buildings ------------------------------------------------------------

/**
 * A gabled building with its ridge east to west and a roof that overhangs the
 * front and the back by one. `door` is the x of the entry door, `side` the wall
 * it is in, `y0` the ground it stands on, `tall` how high its walls are.
 */
function building(g, ox, oz, w, d, { door, side, wall = 'planks', roof = 'roof', base = 'cobble', y0 = 0, tall = 3, eave = 1 }) {
  const x1 = ox + w - 1;
  const z1 = oz + d - 1;
  const doorZ = side === 's' ? z1 : oz;
  const roofY = (j) => tall + 1 + Math.min(j, d - 1 - j);
  within(g + 'Floor', () => each(ox, x1, oz, z1, (x, z) => put('floor', x, y0, z)));
  within(g + 'Walls', () => {
    each(ox, x1, oz, z1, (x, z) => {
      const onX = x === ox || x === x1;
      const onZ = z === oz || z === z1;
      if (!onX && !onZ) return;
      for (let y = 1; y <= tall; y++) {
        if (x === door && z === doorZ && y < 3) continue;
        put(onX && onZ ? 'log' : y === 1 ? base : wall, x, y0 + y, z);
      }
      if (onX) for (let y = tall + 1; y < roofY(z - oz); y++) put(wall, x, y0 + y, z);
    });
  });
  within(g + 'Door', () => put('door', door, y0 + 1, doorZ, { dir: side === 's' ? 2 : 0 }));
  within(g + 'Roof', () => {
    // Flush at the gable ends: a window under an overhang earns nothing.
    for (let x = ox; x <= x1; x++) {
      for (let j = -eave; j < d + eave; j++) {
        const y = y0 + roofY(j);
        const ridge = j === d - 1 - j;
        put(ridge ? roof : 'stair', x, y, oz + j, { dir: j < d / 2 ? 2 : 0, tex: roof });
      }
    }
  });
}

// The House: seven by seven outside, five by five inside, door to the street.
building('house', 12, 12, 7, 7, { door: 15, side: 's' });
within('houseBed', () => {
  put('bed', 13, 1, 13, { dir: 0 });
  put('bed', 17, 1, 13, { dir: 0 });
});
within('houseTorch', () => put('walltorch', 13, 2, 16, { dir: 3 }));
within('houseTorch2', () => put('walltorch', 17, 2, 16, { dir: 1 }));
within('houseSign', () => put('sign', 15, 1, 19, { text: ['[House]', '1 Mill Lane'] }));
within('housePath', () => each(15, 15, 19, 20, (x, z) => road(x, z)));
within('houseExtras', () => {
  [[12, 2, 14], [12, 2, 15], [18, 2, 14], [18, 2, 15], [13, 2, 18], [17, 2, 18], [15, 2, 12]]
    .forEach(([x, y, z]) => put('glass', x, y, z));
  put('crafting', 13, 1, 17);
  put('chest', 17, 1, 17);
  put('bookshelf', 15, 1, 13);
  each(14, 16, 15, 16, (x, z) => put('carpet', x, 1, z));
});
within('houseHole', () => put('gap', 16, 6, 14)); // a missing roof block

// The Farmer's barn. Its back wall is the yard's south fence.
building('barn', 31, 14, 9, 5, { door: 35, side: 's', wall: 'redplanks', roof: 'darkroof', base: 'cobble' });
within('barnBack', () => {
  put('door', 33, 1, 14, { dir: 0 });
  put('gap', 33, 2, 14);
});
within('barnComposter', () => put('composter', 32, 1, 17));
within('barnComposterOut', () => put('composter', 41, 1, 16));
within('barnInside', () => {
  put('hay', 38, 1, 15);
  put('hay', 38, 1, 16);
  put('hay', 38, 2, 15);
  put('barrel', 38, 1, 17);
  put('chest', 36, 1, 15);
  put('walltorch', 32, 2, 16, { dir: 3 });
  put('walltorch', 37, 2, 17, { dir: 0 });
  put('walltorch', 35, 2, 15, { dir: 2 });
});
within('barnSign', () => put('sign', 35, 1, 19, { text: ['[Work]', 'farmer'] }));
within('barnPath', () => each(35, 35, 19, 20, (x, z) => road(x, z)));
within('yardFence', () => {
  for (let z = 7; z <= 13; z++) {
    put('fence', 31, 1, z);
    if (z !== 10) put('fence', 39, 1, z);
  }
  put('lantern', 31, 2, 12);
  put('lantern', 39, 2, 12);
});
within('yardPost', () => put('fence', 39, 1, 10));
within('field', () => {
  each(32, 38, 7, 13, (x, z) => {
    if (x === 35 && z === 10) { put('waterTop', x, 0, z); return; }
    put('farmland', x, 0, z);
    put('wheat', x, 1, z, { dir: (x + z) % 4 });
  });
});

// Two more homes and two more Workplaces: what the Village asks for.
function home(g, ox, door, wall, roof, oz = 24, y0 = 0) {
  building(g, ox, oz, 7, 7, { door, side: 'n', wall, roof, y0 });
  within(g + 'Walls', () => {
    put('bed', ox + 1, y0 + 1, oz + 4, { dir: 0 });
    put('bed', ox + 5, y0 + 1, oz + 4, { dir: 0 });
    put('walltorch', ox + 1, y0 + 2, oz + 2, { dir: 3 });
    put('walltorch', ox + 5, y0 + 2, oz + 2, { dir: 1 });
    put('sign', door, y0 + 1, oz - 1, { dir: 2, text: ['[House]'] });
    [[0, 3], [6, 3], [1, 0], [5, 0], [2, 6], [4, 6]]
      .forEach(([x, z]) => put('glass', ox + x, y0 + 2, oz + z));
    road(door, oz - 1, y0);
  });
}
home('homeB', 15, 18, 'whiteplanks', 'darkroof');
home('homeC', 30, 33, 'planks', 'tealroof');

function hut(g, ox, door, wall, roof, anchor, job) {
  building(g, ox, 24, 6, 6, { door, side: 'n', wall, roof });
  within(g + 'Walls', () => {
    put(anchor, ox + 1, 1, 28);
    put('chest', ox + 4, 1, 28);
    put('walltorch', ox + 1, 2, 26, { dir: 3 });
    put('walltorch', ox + 4, 2, 26, { dir: 1 });
    put('glass', ox, 2, 27);
    put('glass', ox + 5, 2, 27);
    put('sign', door, 1, 23, { dir: 2, text: ['[Work]', job] });
    road(door, 23);
  });
}
hut('fish', 7, 9, 'whiteplanks', 'tealroof', 'barrel', 'fisher');
hut('lumber', 39, 41, 'planks', 'roof', 'fletching', 'lumberjack');
within('lumberWalls', () => TIMBER.forEach(([x, z]) => put('lantern', x - 1, 1, z)));

// ---- a Village: new ground to the south, a School and an Ore Mine ----------

const FENCE_Z = 69;
const up = (x, z) => height(x, z) + 1;
within('border2', () => {
  for (let z = 37; z <= FENCE_Z; z++) put('fence', 46, up(46, z), z);
  for (let x = 6; x < 46; x++) if (x < 25 || x > 27) put('fence', x, 2, FENCE_Z);
  for (let x = 25; x <= 27; x++) put('gate', x, 2, FENCE_Z);
  put('banner', 24, 3, FENCE_Z);
});
within('street2', () => {
  each(8, 43, 48, 49, (x, z) => road(x, z));
  for (const [x, z] of [[11, 47], [16, 47], [21, 47], [30, 47], [38, 47], [44, 48]]) { put('fence', x, 1, z, { lone: true }); put('lantern', x, 2, z); }
});

building('school', 14, 40, 9, 7, { door: 18, side: 's', wall: 'whiteplanks', roof: 'redroof', base: 'bricks' });
within('schoolInside', () => {
  put('sign', 18, 1, 47, { text: ['[School]'] });
  road(18, 47);
  put('lectern', 18, 1, 42);
  for (const x of [15, 16, 17, 19, 20, 21]) put('bookshelf', x, 1, 41);
  put('chest', 21, 1, 45);
  put('walltorch', 15, 2, 43, { dir: 3 });
  put('walltorch', 21, 2, 43, { dir: 1 });
  each(17, 19, 43, 44, (x, z) => put('carpet', x, 1, z));
  [[14, 42], [14, 44], [22, 42], [22, 44], [16, 46], [20, 46]].forEach(([x, z]) => put('glass', x, 2, z));
});

building('mine', 30, 40, 9, 7, { door: 34, side: 's', wall: 'planks', roof: 'darkroof', base: 'cobble' });
within('mineInside', () => {
  put('smithing', 34, 1, 42);
  put('walltorch', 31, 2, 43, { dir: 3 });
  put('walltorch', 37, 2, 43, { dir: 1 });
  put('barrel', 31, 1, 45);
  put('glass', 30, 2, 43);
  put('glass', 38, 2, 43);
  road(34, 47);
});
within('mineSign', () => put('sign', 34, 1, 47, { text: ['[Mine]', 'iron'] }));
within('mineChests', () => {
  put('chest', 32, 1, 47);
  put('sign', 32, 2, 47, { text: ['[Output]'] });
  put('chest', 36, 1, 47);
  put('sign', 36, 2, 47, { text: ['[Supplies]'] });
});

// The shaft: two wide, ten stairs down west from the end of the street, then a
// level tunnel. `mineFace` is the south wall, left off to look inside.
const DEEP = -10;
const shaftFloor = (x) => Math.max(DEEP, x - 42);
within('shaft', () => {
  for (let x = 8; x <= 42; x++) {
    const y = shaftFloor(x);
    for (const z of [50, 51]) {
      for (let h = 1; h <= 3; h++) if (y + h <= 0) put('gap', x, y + h, z);
      if (y > DEEP) put('stair', x, y, z, { dir: 3, tex: 'stonebrick' });
      else put(rand(x, z) > 0.6 ? 'cobble' : 'gravel', x, y, z);
    }
    if (y === DEEP) put('rail', x, y + 1, 51);
  }
});
within('shaftLamps', () => {
  for (const x of [40, 35, 29, 22, 15, 9]) put('lantern', x, shaftFloor(x) + 2, 49);
});
within('mineRock', () => {
  const ore = (x, y) => (rand(x * 5.1, y * 9.7) > 0.93 ? 'oreiron' : y < -8 ? 'deepslate' : 'stone');
  const lamps = new Set([40, 35, 29, 22, 15, 9].map((x) => x + ',' + (shaftFloor(x) + 2)));
  for (const at of lamps) put('stone', ...at.split(',').map(Number), 48); // the back of each niche
  for (let x = 6; x <= 44; x++) {
    for (let y = DEEP - 2; y < 0; y++) {
      if (!lamps.has(x + ',' + y)) put(ore(x, y), x, y, 49);
      const floor = x > 42 ? 0 : x < 8 ? 0 : shaftFloor(x);
      const inside = x >= 8 && x <= 42 && y >= floor && y <= floor + 3;
      if (!inside) { put(ore(x, y + 40), x, y, 50); put(ore(x, y + 80), x, y, 51); }
    }
  }
});
within('mineFace', () => {
  for (let x = 6; x <= 44; x++) for (let y = DEEP - 2; y <= 0; y++) put(y === 0 ? 'dirt' : 'stone', x, y, 52);
});
// A slice of ground to stand the mine on when the land itself is hidden.
within('mineSlab', () => each(6, 44, 38, 51, (x, z) => {
  if (z > 49 && x > 38 && x < 43) return;
  put('grass', x, 0, z);
  if (z < 50) for (let y = -1; y > -3; y--) if (z < 49) put('dirt', x, y, z);
}));

// ---- a Town: a two-storey house and a Smithy --------------------------------

building('tall', 6, 40, 7, 7, { door: 9, side: 's', wall: 'planks', roof: 'tealroof', base: 'stonebrick', tall: 7, eave: 0 });
within('tallInside', () => {
  each(7, 11, 41, 45, (x, z) => { if (x !== 11 || z !== 45) put('floor', x, 4, z); });
  for (let y = 1; y <= 4; y++) put('ladder', 11, y, 45, { dir: 2 });
  // Bands of brick and log: four kinds of block, none over 60% of the walls.
  for (const [y, band] of [[3, 'bricks'], [4, 'bricks'], [7, 'log']]) {
    for (const x of [6, 12]) each(x, x, 41, 45, (a, z) => put(band, a, y, z));
    for (const z of [40, 46]) each(7, 11, z, z, (x) => put(band, x, y, z));
  }
  put('bed', 7, 5, 41, { dir: 0 });
  put('bed', 9, 5, 41, { dir: 0 });
  put('bed', 11, 5, 41, { dir: 0 });
  put('crafting', 7, 1, 41);
  put('chest', 8, 1, 41);
  put('bookshelf', 11, 1, 41);
  put('walltorch', 7, 2, 43, { dir: 3 });
  put('walltorch', 11, 2, 43, { dir: 1 });
  put('walltorch', 7, 6, 44, { dir: 3 });
  put('walltorch', 11, 6, 44, { dir: 1 });
  for (const y of [2, 6]) [[6, 43], [12, 43], [7, 46], [11, 46], [8, 40], [10, 40]].forEach(([x, z]) => put('glass', x, y, z));
  put('sign', 9, 1, 47, { text: ['[House]', 'Hill View'] });
  road(9, 47);
});
building('smith', 40, 40, 6, 7, { door: 42, side: 's', wall: 'stonebrick', roof: 'darkroof', base: 'cobble' });
within('smithInside', () => {
  put('blastfurnace', 41, 1, 41);
  put('anvil', 43, 1, 41);
  put('smithing', 44, 1, 41);
  put('anvil', 44, 1, 43);
  put('chest', 44, 1, 45);
  put('walltorch', 41, 2, 43, { dir: 3 });
  put('walltorch', 44, 2, 44, { dir: 1 });
  put('glass', 40, 2, 43);
  put('sign', 42, 1, 47, { text: ['[Work]', 'smith'] });
  road(42, 47);
});

// ---- a City: a library, more homes, and streets two wide with lamps --------

within('street3', () => {
  each(8, 43, 52, 53, (x, z) => road(x, z, 1));
  for (const x of [12, 23, 29, 37]) { put('fence', x, 2, 54, { lone: true }); put('lantern', x, 3, 54); }
});
building('library', 14, 55, 9, 7, { door: 18, side: 'n', wall: 'stonebrick', roof: 'tealroof', base: 'bricks', y0: 1 });
within('libraryInside', () => {
  put('sign', 18, 2, 54, { dir: 2, text: ['[Work]', 'scholar'] });
  road(18, 54, 1);
  put('brewing', 18, 2, 59);
  for (let x = 15; x <= 21; x++) { put('bookshelf', x, 2, 60); put('bookshelf', x, 3, 60); }
  put('lectern', 20, 2, 57);
  put('walltorch', 15, 3, 57, { dir: 3 });
  put('walltorch', 21, 3, 57, { dir: 1 });
  [[14, 57], [14, 59], [22, 57], [22, 59], [16, 55], [20, 55]].forEach(([x, z]) => put('glass', x, 3, z));
});
home('homeD', 30, 33, 'whiteplanks', 'roof', 55, 1);
home('homeE', 38, 41, 'redplanks', 'darkroof', 55, 1);
home('homeF', 6, 9, 'planks', 'roof', 55, 1);

// ---- a ballfield, on ground of its own: no slide shows it beside the town ----

const FIELD_TYPES = {
  grass_block: 'grass', coarse_dirt: 'coarse', white_carpet: 'whitecarpet', water: 'waterTop',
  sugar_cane: 'cane', oak_planks: 'planks', oak_log: 'log', iron_bars: 'bars', oak_stairs: 'stair',
  spruce_stairs: 'stair', spruce_slab: 'slab', mangrove_slab: 'slab', birch_slab: 'slab',
  oak_wall_sign: 'sign', oak_door: 'door', crafting_table: 'crafting',
};
const FIELD_TEX = { oak_stairs: 'planks', spruce_stairs: 'floor', spruce_slab: 'floor', mangrove_slab: 'redplanks', birch_slab: 'whiteplanks' };
const FACING = { north: 0, west: 1, south: 2, east: 3 };
{
  const [w, h, d] = BALLFIELD.size;
  for (let y = 0; y < h; y++) each(0, w - 1, 0, d - 1, (x, z) => {
    const state = BALLFIELD.palette[BALLFIELD.layers[y][z][x]];
    if (!state) return;
    const name = state.split('{')[0];
    if (name === 'oak_door' && state.includes('half:upper')) return; // the lower half draws both
    const stand = x < 9 && z > 43;
    const part = name === 'grass_block' || name === 'coarse_dirt' ? 'Ground' : name === 'white_carpet' ? (x === 24 && z === 26 ? 'Second' : 'Bases')
      : name === 'sugar_cane' || name === 'water' ? 'Crops' : name === 'iron_bars' ? 'Backstop'
      : stand ? (y > 3 && name !== 'lantern' ? 'Roof' : 'Stand') : z > 43 && x > 13 && x < 25 ? 'Bleachers' : 'Poles';
    const facing = /facing:(\w+)/.exec(state)?.[1];
    within('ball' + part, () => put(FIELD_TYPES[name] || name, x, y, z, {
      dir: name === 'oak_door' ? 3 : FACING[facing] ?? 0, tex: FIELD_TEX[name],
      ...(name === 'oak_wall_sign' && { text: ['Snacks'], wall: true }),
      ...(name === 'iron_bars' && { arms: Object.keys(FACING).filter((s) => state.includes(s + ':true')) }),
    }));
    if (y === 0 && (x === 0 || z === 0 || x === w - 1 || z === d - 1)) {
      within('ballGround', () => { for (let deep = -1; deep > -4; deep--) put(deep < -2 ? 'stone' : 'dirt', x, deep, z); });
    }
  });
  within('ballSign', () => put('sign', ...BALLFIELD.sign, { text: ['[Attraction]', 'baseball'] }));
}

export const BLOCKS = blocks;

const shell = (g) => [g + 'Floor', g + 'Walls', g + 'Door', g + 'Roof'];

export const PARTS = {
  town: ['fence', 'fencePost', 'gate', 'flag', 'plaza', 'hall', 'stores'],
  house: ['houseFloor', 'houseWalls', 'houseDoor', 'houseRoof'],
  barn: ['barnFloor', 'barnWalls', 'barnDoor', 'barnRoof', 'barnBack'],
  yard: ['yardFence', 'yardPost', 'field'],
  more: ['homeB', 'homeC', 'fish', 'lumber'].flatMap(shell),
  school: [...shell('school'), 'schoolInside'],
  mine: [...shell('mine'), 'mineInside', 'mineSign', 'mineChests'],
  shaft: ['shaft', 'shaftLamps', 'mineRock'],
  tall: [...shell('tall'), 'tallInside'],
  smith: [...shell('smith'), 'smithInside'],
  library: [...shell('library'), 'libraryInside'],
  ball: ['Ground', 'Bases', 'Second', 'Crops', 'Backstop', 'Bleachers', 'Stand', 'Roof', 'Poles', 'Sign'].map((g) => 'ball' + g),
  suburbs: ['homeD', 'homeE', 'homeF'].flatMap(shell),
};

/** The Hamlet, whole: what the promotion to Village looks at. */
export const EVERYTHING = [
  'terrain', 'woods', ...PARTS.town, 'street', 'lamps', 'link',
  ...PARTS.house, 'houseBed', 'houseTorch', 'houseTorch2', 'houseSign', 'housePath', 'houseExtras',
  ...PARTS.barn, 'barnComposter', 'barnInside', 'barnSign', 'barnPath', ...PARTS.yard, ...PARTS.more,
];
/** Each later stage, whole. The old flag comes down when the Border moves out. */
export const VILLAGE = [...EVERYTHING.filter((g) => g !== 'woods' && g !== 'flag'),
  'border2', 'street2', ...PARTS.school, ...PARTS.mine, ...PARTS.shaft, 'mineFace'];
export const TOWN = [...VILLAGE, ...PARTS.tall, ...PARTS.smith];
export const CITY = [...TOWN, 'street3', ...PARTS.library, ...PARTS.suburbs];

const key = (x, y, z) => x + ',' + y + ',' + z;

/** The blocks that show for a set of groups: one per cell, the last defined. */
export function visible(groups) {
  const on = new Set(groups);
  const cells = new Map();
  for (const b of blocks) if (on.has(b.group)) cells.set(key(b.x, b.y, b.z), b);
  return cells;
}

const CLEAR = new Set(['water', 'waterTop', 'leaves', 'fence', 'gate', 'banner', 'lectern', 'chest', 'sign',
  'lantern', 'door', 'bed', 'walltorch', 'glass', 'carpet', 'gap', 'composter', 'wheat', 'flower',
  'tallgrass', 'cane', 'bars', 'whitecarpet', 'slab', 'cobblewall', 'beacon', 'rail', 'ladder', 'brewing', 'anvil']);
const GLOW = { lantern: 15, walltorch: 14, beacon: 15 };

/** Block light at night, spreading one less per step, as the game does it. */
export function lightMap(cells) {
  const light = new Map();
  let front = [];
  for (const [k, b] of cells) {
    if (GLOW[b.type]) { light.set(k, GLOW[b.type]); front.push([b.x, b.y, b.z, GLOW[b.type]]); }
  }
  while (front.length) {
    const next = [];
    for (const [x, y, z, l] of front) {
      if (l <= 1) continue;
      for (const [a, b, c] of [[1, 0, 0], [-1, 0, 0], [0, 1, 0], [0, -1, 0], [0, 0, 1], [0, 0, -1]]) {
        const k = key(x + a, y + b, z + c);
        const there = cells.get(k);
        if (there && !CLEAR.has(there.type)) continue;
        if ((light.get(k) || 0) >= l - 1) continue;
        light.set(k, l - 1);
        next.push([x + a, y + b, z + c, l - 1]);
      }
    }
    front = next;
  }
  return light;
}

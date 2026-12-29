// The slideshow: which part of the town each step shows, from where, and the
// mistakes it can demonstrate. The words live in index.html, one section a step.

import { PARTS, VILLAGE, TOWN, CITY } from './town.js';

const { town, house, barn, yard, more } = PARTS;
const GOLD = '#ffcf3f';
const RED = '#ff3b2a';
const ORANGE = '#ff9a2e';
const WHITE = '#ffffff';

const minus = (list, ...gone) => list.filter((g) => !gone.includes(g));

// What stands by the time a slide shows. Each stage adds to the one before.
const land = ['terrain', 'woods'];
const closed = [...land, 'fence', 'fencePost', 'gate'];
const flagged = [...closed, 'flag'];
const founded = [...land, ...town];
const shell = [...founded, ...house];
const fitted = [...shell, 'houseBed', 'houseTorch', 'houseTorch2'];
const signed = [...fitted, 'houseSign'];
const roaded = [...signed, 'housePath', 'street', 'lamps'];
const graded = [...roaded, 'houseExtras'];
const barned = [...graded, ...barn, 'barnComposter', 'barnInside', 'barnSign', 'barnPath'];
const farmed = [...barned, ...yard];
const working = [...farmed, ...more];
const whole = [...working, 'link'];

const beyond = minus(whole, 'woods', 'flag').concat('border2', 'street2');
const schooled = beyond.concat(PARTS.school);
const cutaway = ['mineSlab', 'street2', ...PARTS.mine, ...PARTS.shaft];

const ball = PARTS.ball;

const roofOff = (list) => minus(list, 'houseRoof');

const COATS = { farmer: '#8a6a3a', fisher: '#3f7f7d', smith: '#5a4a6a', plain: '#7a4b3a', inspector: '#24493c', agent: '#7a2f63', outsider: '#a92a1d' };
const gapWalk = [[54, 1, 27], [47, 1, 27], [45, 1, 27], [38, 1, 22], [28, 1, 21]];
const gateWalk = [[26, 1, 48], [26, 1, 37], [26, 1, 34], [26, 1, 24]];
const toWork = [[15, 1, 20], [15, 1, 21], [35, 1, 21], [35, 1, 20]];
const stroll = [
  { coat: COATS.farmer, walk: toWork, speed: 1.4 },
  { coat: COATS.fisher, walk: [[18, 1, 23], [18, 1, 22], [9, 1, 22], [9, 1, 23]], speed: 1.1, off: 4 },
  { coat: COATS.smith, walk: [[33, 1, 23], [33, 1, 22], [26, 1, 22], [26, 1, 32]], speed: 1.2, off: 9 },
];

// camera: { look, from: [turn, tilt] in degrees, 0 = from the south, far }
const SCENES = {
  start: { groups: whole, time: 'dawn', camera: { look: [26, 0, 22], from: [-28, 30], far: 64 }, people: stroll },
  pack: { groups: land, camera: { look: [26, 2.2, 20], from: [18, 20], far: 19 },
    floating: [['lectern', 22.6, 3.4], ['book', 24.6, 3.5], ['banner', 26.8, 2.9], ['fence', 29, 3.4],
      ['bed', 22.8, 1.3], ['composter', 24.8, 1.4], ['lantern', 26.8, 1.6], ['barrel', 28.8, 1.4]]
      .map(([type, x, y]) => ({ type, at: [x, y, 20] })) },
  border: { groups: closed, camera: { look: [26, 0, 21], from: [24, 48], far: 74 },
    oops: [{ label: 'Take out one fence post', fault: 'Open at 46, 27', say: 'One missing post opens the whole town. The message gives you the x and z of the gap.',
      groups: minus(closed, 'fencePost'), camera: { look: [44.5, 0, 26], from: [-68, 36], far: 27 },
      marks: [{ box: [46, 1, 27], color: RED, fill: 0.45 }, { path: gapWalk, color: ORANGE }], people: [{ coat: COATS.outsider, walk: gapWalk, speed: 3, once: true }] }] },
  flag: { groups: flagged, camera: { look: [26, 1.4, 36], from: [26, 22], far: 19 },
    marks: [{ box: [25, 1, 36], size: [3, 1, 1], color: WHITE, fill: 0.4 }],
    people: [{ coat: COATS.outsider, walk: [[26, 1, 46], [26, 1, 37.4]], speed: 1.8, once: true }],
    oops: [{ label: 'Take the flag away', fault: 'Open at 47, 36', say: 'The gate is shut, but the outsider still walks in. The spot it names can be a few blocks from the gate, at a pinch point on the way in.',
      groups: closed, camera: { look: [26, 1, 33], from: [30, 28], far: 27 },
      marks: [{ box: [25, 1, 36], size: [3, 1, 1], color: RED, fill: 0.35 }, { path: gateWalk, color: ORANGE }], people: [{ coat: COATS.outsider, walk: gateWalk, speed: 3, once: true }] }] },
  charter: { groups: minus(founded, 'stores'), camera: { look: [26, 2, 18], from: [-22, 20], far: 17 },
    floating: [{ type: 'lectern', at: [23.8, 3.6, 17] }, { type: 'book', at: [26, 4.1, 17] }, { type: 'banner', at: [28.2, 3.1, 17] }] },
  stores: { groups: founded, camera: { look: [26, 1.2, 17], from: [8, 26], far: 17 } },
  house: { groups: shell, camera: { look: [15, 2.8, 15], from: [34, 22], far: 25 },
    oops: [{ label: 'Leave a hole in the roof', fault: 'Not enclosed: opening at 16, 1, 14', say: 'One missing roof block fails the house. The spot is on the floor, right below the hole. Stand there and look up.',
      groups: [...shell, 'houseHole'], camera: { look: [15, 4.5, 14], from: [150, 42], far: 20 }, marks: [{ box: [16, 6, 14], color: RED, fill: 0.45 }] }] },
  inside: { groups: roofOff(fitted), time: 'night', camera: { look: [15, 1, 15.2], from: [8, 74], far: 19 }, marks: [{ light: [13, 17, 13, 17, 1] }],
    oops: [{ label: 'Use only one torch', fault: 'Dark at 16, 1, 13', say: 'The far corners fall to 7, and one 7 is enough to fail. Add a second torch.',
      groups: roofOff(minus(fitted, 'houseTorch2')), marks: [{ light: [13, 17, 13, 17, 1] }] }] },
  sign: { groups: signed, camera: { look: [15, 1.9, 18.6], from: [24, 13], far: 11 },
    marks: [{ box: [15, 1, 19], color: GOLD, fill: 0.12 }] },
  road: { groups: roaded, camera: { look: [20, 0.5, 19], from: [16, 38], far: 30 }, people: [{ coat: COATS.plain, walk: [[15, 1, 20], [15, 1, 21], [26, 1, 21], [26, 1, 20]], speed: 1.5 }] },
  inspect: { groups: roaded, time: 'dawn', camera: { look: [16, 1.6, 19], from: [38, 16], far: 19 },
    people: [{ coat: COATS.inspector, walk: [[26, 1, 20], [26, 1, 21], [15.9, 1, 21], [15.9, 1, 20.2]], speed: 1.9, once: true }] },
  grade: { groups: roofOff(graded), camera: { look: [15, 1.4, 15], from: [-40, 54], far: 21 } },
  rent: { groups: graded, camera: { look: [15.5, 2.6, 16], from: [-36, 17], far: 25 },
    people: [{ coat: COATS.agent, walk: [[24, 1, 21], [16.6, 1, 21.2]], speed: 1.5, once: true }] },
  barn: { groups: minus(barned, 'barnRoof'), camera: { look: [35, 1.4, 16], from: [-26, 40], far: 23 },
    oops: [{ label: 'Put the composter outside', fault: 'No composter', say: 'It only counts inside the closed building.',
      groups: [...minus(barned, 'barnRoof', 'barnComposter'), 'barnComposterOut'], camera: { look: [37, 1.2, 16], from: [24, 34], far: 21 }, marks: [{ box: [41, 1, 16], color: RED, fill: 0.3 }] }] },
  field: { groups: farmed, camera: { look: [35, 1, 11.5], from: [52, 42], far: 27 },
    oops: [{ label: 'Leave a gap in the fence', fault: 'Road through the yard at 23, 15', say: 'Confusing, but this is what you see inside a town: the check walks out of the gap and finds the street. If the spot it names is outside your field, look for a gap.',
      groups: minus(farmed, 'yardPost'), camera: { look: [34, 0.5, 14], from: [40, 48], far: 36 },
      marks: [{ box: [39, 1, 10], color: RED, fill: 0.45 }, { path: [[37, 1, 10], [41, 1, 10], [42, 1, 19], [30, 1, 19], [24, 1, 15]], color: ORANGE }] }] },
  jobs: { groups: working, camera: { look: [26, 0, 25], from: [6, 44], far: 56 }, people: stroll },
  people: { groups: working, time: 'dawn', camera: { look: [22, 1, 21], from: [30, 22], far: 32 }, people: stroll },
  needs: { groups: working, time: 'night', camera: { look: [26, 0, 22], from: [-20, 42], far: 56 } },
  link: { groups: whole, camera: { look: [26, 0, 50], from: [-14, 46], far: 56 },
    people: [{ coat: COATS.plain, walk: [[25.6, 2, 72], [25.6, 2, 52], [25.6, 1.6, 51], [25.6, 1, 50], [25.6, 1, 24]], speed: 2.6 }, { coat: COATS.smith, walk: [[26.6, 2, 66], [26.6, 2, 52], [26.6, 1.6, 51], [26.6, 1, 50], [26.6, 1, 38]], speed: 2.2, off: 6 }],
    oops: [{ label: 'Use a full block for the step', fault: 'Road link: none; the road ends at 26, 0, 50', say: 'Say spawn is much further down this road. A player could jump up, but a road has to be walkable without jumping. Swap the block for a slab or a stair.',
      groups: [...whole, 'linkStepBad'], camera: { look: [26, 1, 50.5], from: [-158, 34], far: 16 }, marks: [{ box: [25, 1, 51], size: [3, 1, 1], color: RED, fill: 0.35 }] }] },
  village: { groups: whole, camera: { look: [26, 0, 26], from: [-34, 34], far: 72 }, people: stroll },
  bigger: { groups: beyond, camera: { look: [26, 0, 46], from: [-30, 44], far: 74 },
    oops: [{ label: 'Leave the old flag up', fault: 'The town stays at 1,260 blocks', say: 'The new fence is perfect, but the old flag still closes the old gate, so the town stops there. Take it down and this one grows to 2,646.',
      groups: [...beyond, 'flag'], camera: { look: [26, 0, 38], from: [-24, 34], far: 34 }, marks: [{ box: [24, 1, 36], size: [4, 2, 1], color: RED, fill: 0.35 }] }] },
  school: { groups: minus(schooled, 'schoolRoof'), camera: { look: [18, 1.4, 43.5], from: [-24, 44], far: 25 } },
  mine: { groups: minus(VILLAGE, 'mineRoof'), camera: { look: [34, 1.4, 44.5], from: [22, 40], far: 25 },
    oops: [{ label: 'Forget the two chests', fault: 'No [Output] chest within 4 blocks', say: 'You also get the same message for [Supplies]. A sign beside the chest gives this too: it has to be on the chest.',
      groups: minus(VILLAGE, 'mineRoof', 'mineChests'), marks: [{ box: [32, 1, 47], color: RED, fill: 0.3 }, { box: [36, 1, 47], color: RED, fill: 0.3 }] }] },
  shaft: { groups: cutaway, camera: { look: [27, -3.5, 48], from: [10, 13], far: 46 },
    people: [{ coat: COATS.smith, walk: [[34, 1, 48.4], [42, 1, 48.4], [43, 1, 50.4], [42, 0.6, 50.4], [32, -9, 50.4], [10, -9, 50.4]], speed: 2.6 }],
    oops: [{ label: 'Leave the shaft unlit', fault: 'Dark at 8, -9, 50', say: 'It names only the first dark block, but the whole shaft and tunnel need light.',
      groups: minus(cutaway, 'shaftLamps'), marks: [{ box: [8, -9, 50], color: RED, fill: 0.45 }] }] },
  wages: { groups: cutaway, time: 'dawn', camera: { look: [30, -3, 48], from: [-22, 16], far: 42 },
    people: [{ coat: COATS.smith, walk: [[30, -9, 50.4], [11, -9, 50.4]], speed: 1.6 }, { coat: COATS.farmer, walk: [[14, -9, 50.4], [28, -9, 50.4]], speed: 1.3, off: 5 }] },
  score: { groups: TOWN, time: 'dawn', camera: { look: [24, 0, 36], from: [26, 30], far: 70 }, people: stroll },
  town: { groups: VILLAGE, camera: { look: [26, 0, 34], from: [-38, 36], far: 76 }, people: stroll },
  grade5: { groups: minus(TOWN, 'tallRoof'), camera: { look: [9, 3.6, 43], from: [-32, 44], far: 25 } },
  smith: { groups: minus(TOWN, 'smithRoof'), camera: { look: [41, 1.4, 44], from: [-16, 46], far: 25 } },
  city: { groups: TOWN, time: 'night', camera: { look: [26, 0, 40], from: [22, 38], far: 66 }, people: stroll },
  scholar: { groups: minus(CITY, 'libraryRoof'), camera: { look: [18, 2.4, 57.5], from: [152, 46], far: 26 } },
  ballfield: { groups: ball, camera: { look: [22, 0, 29], from: [-24, 40], far: 66 },
    people: [
      { coat: COATS.fisher, walk: [[37, 1, 13], [16, 1, 34]] }, { coat: COATS.fisher, walk: [[39, 1, 16], [9, 1, 41]] },
      { coat: COATS.fisher, walk: [[43, 1, 21], [22, 1, 37]] }, { coat: COATS.fisher, walk: [[27, 1, 6], [16, 1, 24]] },
      { coat: COATS.fisher, walk: [[34, 1, 11], [29, 1, 21]] }, { coat: COATS.outsider, walk: [[41, 1, 18], [9, 1, 39]] },
      { coat: COATS.farmer, walk: [[11, 1, 50], [12, 1, 43], [16, 1, 43], [16, 3, 45]] }, { coat: COATS.agent, walk: [[12, 1, 50], [13, 1, 43], [21, 1, 43], [21, 3, 45]] },
      { coat: COATS.plain, walk: [[10, 1, 50], [10, 1, 44], [4, 1, 43]] },
    ].map((p) => ({ ...p, speed: 3.4, once: true })),
    oops: [{ label: 'Take second base away', fault: 'Ballfield: closed. Second base is missing at 24 1 26.', say: 'The town screen names the base and the spot. Everyone leaves at once, and comes back when the carpet does.',
      groups: minus(ball, 'ballSecond'), camera: { look: [20, 0, 30], from: [-24, 44], far: 42 }, marks: [{ box: [24, 1, 26], color: RED, fill: 0.45 }] }] },
  failed: { groups: whole, time: 'night', camera: { look: [26, 0, 22], from: [44, 34], far: 58 } },
  commands: { groups: CITY, time: 'dawn', camera: { look: [26, 0, 38], from: [-26, 32], far: 78 }, people: stroll },
};

const $ = (s, from = document) => from.querySelector(s);
const root = document.documentElement;
const slides = [...document.querySelectorAll('#slides > section')];
const memory = {
  read() { try { return JSON.parse(localStorage.getItem('ifybi-guide')) || {}; } catch { return {}; } },
  write(v) { try { localStorage.setItem('ifybi-guide', JSON.stringify(v)); } catch { /* private window: ticks last until reload */ } },
};
const ticks = memory.read();
const calm = matchMedia('(prefers-reduced-motion: reduce)').matches;
let world = null;
let index = -1;
let stuck = null; // the requirement a tap keeps lit

// ---- the menu ---------------------------------------------------------------

const toc = $('#toc');
let part = '';
for (const s of slides) {
  if (s.dataset.part !== part) {
    part = s.dataset.part;
    toc.append(Object.assign(document.createElement('h3'), { textContent: part }));
  }
  const a = Object.assign(document.createElement('a'), { href: '#' + s.id });
  a.append(Object.assign(document.createElement('span'), { textContent: s.dataset.title }), Object.assign(document.createElement('span'), { className: 'tick' }));
  toc.append(a);
}
const side = $('#side');
const menu = $('#menu');
const openMenu = (open) => { side.classList.toggle('open', open); menu.setAttribute('aria-expanded', open); };
menu.onclick = () => openMenu(!side.classList.contains('open'));
toc.onclick = () => openMenu(false);

// ---- ticking things off -----------------------------------------------------

function count(s) {
  const boxes = [...s.querySelectorAll('.done')];
  const done = boxes.filter((b) => b.checked).length;
  $(`#toc a[href="#${s.id}"] .tick`).textContent = done ? `${done}/${boxes.length}` : '';
}
const LOOKUP = ['jobs', 'failed', 'commands'];
for (const s of slides) {
  if (LOOKUP.includes(s.id)) continue;
  s.querySelectorAll('.reqs li').forEach((li, i) => {
    const id = `${s.id}.${i}`;
    const input = Object.assign(document.createElement('input'), { type: 'checkbox', className: 'done', checked: !!ticks[id] });
    input.setAttribute('aria-label', 'Done: ' + $('b', li).textContent);
    input.onclick = (e) => e.stopPropagation();
    input.onchange = () => {
      if (input.checked) ticks[id] = 1; else delete ticks[id];
      memory.write(ticks);
      input.nextSibling.textContent = input.checked ? '✓' : '';
      count(s);
    };
    li.classList.add('can');
    li.append(input, Object.assign(document.createElement('span'), { className: 'box', textContent: input.checked ? '✓' : '' }));
  });
  count(s);
}

// ---- pointing from the words to the world and back ----------------------------

const numbers = (text) => text.split(',').map(Number);
function light(li) {
  document.querySelectorAll('.hot').forEach((e) => e.classList.remove('hot'));
  if (li) { li.classList.add('hot'); li.pin?.classList.add('hot'); }
  world?.point(li?.dataset.see ? numbers(li.dataset.see) : null);
}
for (const li of document.querySelectorAll('.reqs li[data-see]')) {
  li.onpointerenter = (e) => { if (e.pointerType === 'mouse') light(li); };
  li.onpointerleave = (e) => { if (e.pointerType === 'mouse') light(stuck); };
  li.onclick = () => { stuck = stuck === li ? null : li; light(stuck); };
}
function pinUp(s) {
  const layer = $('#pins');
  layer.replaceChildren();
  const pins = [];
  s.querySelectorAll('.reqs li').forEach((li, i) => {
    li.pin = null;
    if (!li.dataset.at) return;
    const el = Object.assign(document.createElement('button'), { type: 'button', className: 'pin', tabIndex: -1 });
    el.append(Object.assign(document.createElement('i'), { textContent: i + 1 }));
    el.onclick = () => { stuck = li; light(li); li.scrollIntoView({ block: 'nearest', behavior: calm ? 'auto' : 'smooth' }); };
    li.pin = el;
    layer.append(el);
    pins.push({ el, at: numbers(li.dataset.at) });
  });
  world?.setPins(pins);
}

// ---- mistakes -----------------------------------------------------------------

for (const s of slides) {
  const list = SCENES[s.id].oops;
  const host = $('.oops', s);
  if (!list || !host) continue;
  const out = document.createElement('output');
  host.append(Object.assign(document.createElement('p'), { textContent: 'See what goes wrong:' }));
  for (const o of list) {
    const b = Object.assign(document.createElement('button'), { type: 'button', textContent: o.label });
    b.setAttribute('aria-pressed', false);
    b.onclick = () => {
      const on = b.getAttribute('aria-pressed') !== 'true';
      host.reset();
      stuck = null; light(null);
      if (on) {
        b.setAttribute('aria-pressed', true);
        b.textContent = 'Put it right';
        out.append(Object.assign(document.createElement('code'), { textContent: o.fault }), o.say);
        out.scrollIntoView({ block: 'nearest', behavior: calm ? 'auto' : 'smooth' });
      }
      $('#pins').hidden = on;
      const base = SCENES[s.id];
      world?.show(on ? { ...base, marks: [], people: [], ...o, time: base.time } : base);
    };
    b.dataset.label = o.label;
    host.append(b);
  }
  host.append(out);
  host.reset = () => {
    host.querySelectorAll('button').forEach((b) => { b.setAttribute('aria-pressed', false); b.textContent = b.dataset.label; });
    out.replaceChildren();
  };
}

// ---- moving between slides ------------------------------------------------------

function go(to, jump = false) {
  const i = Math.max(0, Math.min(slides.length - 1, to));
  if (i === index) return;
  index = i;
  const s = slides[i];
  slides.forEach((x) => x.classList.toggle('now', x === s));
  $('#slides').scrollTop = 0;
  toc.querySelectorAll('a').forEach((a) => {
    if (a.hash === '#' + s.id) { a.setAttribute('aria-current', 'step'); a.scrollIntoView({ block: 'nearest' }); } else a.removeAttribute('aria-current');
  });
  $('#back').disabled = i === 0;
  $('#next').disabled = i === slides.length - 1;
  $('#next').textContent = i === 0 ? 'Start' : 'Next';
  $('#count').textContent = `${i + 1} of ${slides.length}`;
  document.title = `${s.dataset.title} · If You Build It`;
  document.body.dataset.time = SCENES[s.id].time || 'day';
  $('.oops', s)?.reset?.();
  $('#pins').hidden = false;
  stuck = null;
  pinUp(s);
  light(null);
  world?.show(SCENES[s.id], { jump });
}
const fromHash = () => Math.max(0, slides.findIndex((s) => '#' + s.id === location.hash));
const step = (by) => { const s = slides[index + by]; if (s) location.hash = s.id; };
$('#next').onclick = () => step(1);
$('#back').onclick = () => step(-1);
addEventListener('hashchange', () => go(fromHash()));
addEventListener('keydown', (e) => {
  if (e.target.matches('input') || e.altKey || e.ctrlKey || e.metaKey) return;
  if (e.key === 'ArrowRight') step(1);
  if (e.key === 'ArrowLeft') step(-1);
  if (e.key === 'Escape') openMenu(false);
});

$('#find').oninput = (e) => {
  const words = e.target.value.toLowerCase().split(/[^a-z]+/).filter(Boolean);
  let any = false;
  for (const row of document.querySelectorAll('#faults > div')) {
    const text = row.textContent.toLowerCase();
    row.hidden = !words.every((w) => text.includes(w));
    any ||= !row.hidden;
  }
  $('#nofault').hidden = any;
};

// The browser's own jump to #step would scroll the long page; the deck replaces it.
root.classList.add('on');
scrollTo(0, 0);
go(fromHash(), true);

function edges() {
  const phone = matchMedia('(max-width: 760px)').matches;
  world?.setFree(phone ? { left: 0, right: 0, top: 0, bottom: 0 }
    : { left: innerWidth > 1080 ? side.offsetWidth : 0, right: $('#panel').offsetWidth, top: 0, bottom: 0 });
}
try {
  const { createWorld } = await import('./world.js');
  await document.fonts?.ready;
  world = createWorld($('#world'), { still: calm });
  edges();
  addEventListener('resize', edges);
  const now = index;
  index = -1;
  go(now, true);
} catch (e) { // no WebGL: the words carry the guide on their own
  console.warn('The 3D town could not start:', e);
  world = null;
  root.classList.add('flat');
}

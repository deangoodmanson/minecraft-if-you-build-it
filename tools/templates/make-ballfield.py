#!/usr/bin/env python3
"""Writes the `ballfield` template (docs/specs/ballfield-tourism.md, Phase 1a).

    python3 tools/templates/make-ballfield.py

An original layout, computed from the dimensions below; no existing model of any
field was used. The output is deterministic, so rerunning it must leave the
committed .snbt unchanged. Edit this file, never the .snbt.

x runs east, z runs south, y 0 is the playing surface. The batter faces
north-east: first base is due east of home plate and third base is due north.
"""
from collections import Counter, deque
from pathlib import Path

DATA_VERSION = 4440  # Minecraft 1.21.8, as every other template
SIZE = 51
HEIGHT = 7
HOME = (10, 40)
BASES = 14      # between bases, half scale
MOUND = 6       # blocks east and north of home plate to the mound's centre
OUTFIELD = 36   # from home plate to the crops
POLES = [(4, 8), (4, 22), (28, 46), (42, 46), (24, 3), (47, 26)]
POLE_HEIGHT = 5

# The sign that makes it a town's. Not in the template: a player writes it.
TOWN_SIGN = (9, 1, 37)

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "mod/src/main/resources/data/ifybi/structure/ballfield.snbt"
GUIDE = ROOT / "site/ballfield.js"

GRASS = "minecraft:grass_block{snowy:false}"
DIRT = "minecraft:coarse_dirt"
CARPET = "minecraft:white_carpet"
WATER = "minecraft:water{level:0}"
CANE = "minecraft:sugar_cane{age:0}"
PLANKS = "minecraft:oak_planks"
LOG = "minecraft:oak_log{axis:y}"
LANTERN = "minecraft:lantern{hanging:false,waterlogged:false}"
HANGING_LANTERN = "minecraft:lantern{hanging:true,waterlogged:false}"
# A stair faces its high side: these rise southward, away from the field.
SEAT = "minecraft:oak_stairs{facing:south,half:bottom,shape:straight,waterlogged:false}"
RIDGE = "minecraft:spruce_slab{type:bottom,waterlogged:false}"
# Red and cream by turns, as a striped awning; both are wood.
AWNING = ["minecraft:%s_slab{type:bottom,waterlogged:false}" % w for w in ("mangrove", "birch")]
SIGN = "minecraft:oak_wall_sign{facing:north,waterlogged:false}"

blocks = {}
nbt = {}


def put(x, y, z, state, data=None):
    assert 0 <= x < SIZE and 0 <= z < SIZE and 0 <= y < HEIGHT, (x, y, z)
    blocks[(x, y, z)] = state
    nbt.pop((x, y, z), None)
    if data:
        nbt[(x, y, z)] = data


def around(x, z):
    for nx, nz in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)):
        if 0 <= nx < SIZE and 0 <= nz < SIZE:
            yield nx, nz


def ground():
    for x in range(SIZE):
        for z in range(SIZE):
            put(x, 0, z, GRASS)


def diamond():
    hx, hz = HOME
    for i in range(BASES + 1):
        for x, z in ((hx + i, hz), (hx, hz - i),
                     (hx + BASES, hz - i), (hx + i, hz - BASES)):
            put(x, 0, z, DIRT)
    for cx, cz in (HOME, (hx + MOUND, hz - MOUND)):
        for x in range(cx - 1, cx + 2):
            for z in range(cz - 1, cz + 2):
                put(x, 0, z, DIRT)
        put(cx, 1, cz, CARPET)
    for x, z in ((hx + BASES, hz), (hx + BASES, hz - BASES), (hx, hz - BASES)):
        put(x, 1, z, CARPET)


def crops():
    """Everything past the outfield: cane in rows that follow its curve.

    Rows are counted by steps from the outfield, repeating cane, water, cane, so
    every plant has water beside it. Water never touches the template's edge,
    where it would run out, and a cell no water reaches stays grass.
    """
    hx, hz = HOME
    field = {(x, z) for x in range(SIZE) for z in range(SIZE)
             if (x - hx) ** 2 + (z - hz) ** 2 > OUTFIELD ** 2} - set(POLES)
    row = {}
    queue = deque()
    for x, z in sorted(field):
        if any(n not in field and n not in POLES for n in around(x, z)):
            row[(x, z)] = 0
            queue.append((x, z))
    while queue:
        cell = queue.popleft()
        for n in around(*cell):
            if n in field and n not in row:
                row[n] = row[cell] + 1
                queue.append(n)
    edge = {0, SIZE - 1}
    water = {c for c, r in row.items() if r % 3 == 1 and not edge & set(c)}
    for x, z in water:
        put(x, 0, z, WATER)
    for x, z in sorted(field - water):
        if any(n in water for n in around(x, z)):
            # Full height is 3; one plant in three is shorter, so it looks grown.
            for y in range(1, 3 if (x * 7 + z * 5) % 3 == 0 else 4):
                put(x, y, z, CANE)


def bars(x, y, z, **sides):
    state = ",".join(f"{s}:{str(sides.get(s, False)).lower()}"
                     for s in ("east", "north", "south", "waterlogged", "west"))
    put(x, y, z, "minecraft:iron_bars{" + state + "}")


def backstop():
    """An L three blocks behind home plate, open at both ends."""
    hx, hz = HOME
    cx, cz = hx - 3, hz + 3
    for y in range(1, 5):
        bars(cx, y, cz, north=True, east=True)
        for i in range(1, 6):
            bars(cx, y, cz - i, south=True, north=i < 5)
            bars(cx + i, y, cz, west=True, east=i < 5)


def bleachers():
    for x in range(14, 25):
        for step in range(3):
            for y in range(1, step + 1):
                put(x, y, 44 + step, PLANKS)
            put(x, step + 1, 44 + step, SEAT)


def roof_stair(high):
    return ("minecraft:spruce_stairs{facing:" + high
            + ",half:bottom,shape:straight,waterlogged:false}")


def snack_stand():
    """Walls x 1..7, z 45..49; the counter faces the field, the door the bleachers.

    No barrel, smoker, or cauldron: each is a villager workstation, and the
    town's own villagers would claim it.
    """
    for x in range(1, 8):
        for z in range(45, 50):
            corner = x in (1, 7) and z in (45, 49)
            wall = x in (1, 7) or z in (45, 49)
            if wall:
                for y in range(1, 4):
                    put(x, y, z, LOG if corner else PLANKS)
            put(x, 0, z, PLANKS)
    # A pitched roof along x, one block over the wall at each end: two rows of
    # stairs up each side to a ridge of slabs, and planks to close the ends.
    for x in range(9):
        for step in range(2):
            put(x, 4 + step, 45 + step, roof_stair("south"))
            put(x, 4 + step, 49 - step, roof_stair("north"))
        put(x, 6, 47, RIDGE)
    for x in (1, 7):
        for z in range(46, 49):
            put(x, 4, z, PLANKS)
        put(x, 5, 47, PLANKS)
    for x in range(2, 7):
        put(x, 4, 44, AWNING[x % 2])
    for x in range(3, 6):
        del blocks[(x, 2, 45)]  # the serving window; the wall below is the counter
    for y, half in ((1, "lower"), (2, "upper")):
        put(7, y, 47, "minecraft:oak_door{facing:west,half:" + half
            + ",hinge:left,open:false,powered:false}")
    put(2, 1, 48, "minecraft:crafting_table")
    put(3, 1, 48, "minecraft:chest{facing:north,type:single,waterlogged:false}",
        '{id:"minecraft:chest",Items:[]}')
    put(4, 5, 47, HANGING_LANTERN)
    # Plain strings: since 1.21.5 a quoted JSON string here shows its quotes.
    blank = '""'
    text = lambda line: ("{has_glowing_text:0b,color:\"black\",messages:["
                         + ",".join((blank, line, blank, blank)) + "]}")
    put(4, 3, 44, SIGN, '{id:"minecraft:sign",is_waxed:1b,front_text:'
        + text('"Snacks"') + ",back_text:" + text(blank) + "}")


def poles():
    for x, z in POLES:
        for y in range(1, POLE_HEIGHT + 1):
            put(x, y, z, LOG)
        put(x, POLE_HEIGHT + 1, z, LANTERN)


def write():
    # Bottom up, so that everything is placed onto what holds it.
    order = sorted(blocks, key=lambda p: (p[1], p[0], p[2]))
    palette = list(dict.fromkeys(blocks[p] for p in order))
    lines = ["{", f"    DataVersion: {DATA_VERSION},",
             f"    size: [{SIZE}, {HEIGHT}, {SIZE}],", "    palette: ["]
    lines.append(",\n".join(f'        "{s}"' for s in palette))
    lines += ["    ],", "    data: ["]
    lines.append(",\n".join(
        f'      {{pos: [{x}, {y}, {z}], state: "{blocks[(x, y, z)]}"'
        + (f", nbt: {nbt[(x, y, z)]}" if (x, y, z) in nbt else "") + "}"
        for x, y, z in order))
    lines += ["    ],", "    entities: []", "}"]
    OUT.write_text("\n".join(lines) + "\n")
    print(f"{OUT.relative_to(ROOT)}: {len(order)} blocks, {len(palette)} states")


def write_guide():
    """The same field for the player guide's 3D scene, one letter a block."""
    names = list(dict.fromkeys(blocks[p] for p in sorted(blocks)))
    assert len(names) <= 26
    letter = {s: chr(97 + i) for i, s in enumerate(names)}
    lines = ["// Written by tools/templates/make-ballfield.py; edit that, not this.",
             "// One string a row of z, one letter a block of x, '.' for air.",
             "export const BALLFIELD = {",
             f"  size: [{SIZE}, {HEIGHT}, {SIZE}],",
             f"  sign: {list(TOWN_SIGN)},", "  palette: {"]
    lines += [f"    {letter[s]}: '{s.removeprefix('minecraft:')}'," for s in names]
    lines += ["  },", "  layers: ["]
    for y in range(HEIGHT):
        lines.append("    [")
        for z in range(SIZE):
            row = "".join(letter.get(blocks.get((x, y, z)), ".") for x in range(SIZE))
            lines.append(f"      '{row.rstrip('.')}',")
        lines.append("    ],")
    lines += ["  ],", "};"]
    GUIDE.write_text("\n".join(lines) + "\n")
    print(f"{GUIDE.relative_to(ROOT)}")
    # What a player has to gather, for the guide's list.
    counts = Counter(s.split("{")[0].removeprefix("minecraft:") for s in blocks.values())
    for name, n in counts.most_common():
        print(f"{n:6} {name}")


if __name__ == "__main__":
    ground()
    diamond()
    crops()
    backstop()
    bleachers()
    snack_stand()
    poles()
    write()
    write_guide()

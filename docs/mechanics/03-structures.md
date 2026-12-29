# 03 Structures

**Status:** Draft · **Owner:** Rob · **Last updated:** 2026-09-07

The deterministic checklists. These are what the Inspector runs, and they run
entirely on the server. A player who reads this document knows exactly why a
building passed or failed. Grades feed the rent range ([04](04-inspector.md))
and the Reviewer's housing, work, and roads dimensions
([08](08-reviewer-and-scoring.md)).

## House

A House is one dwelling: a street house, a row house, or one unit of an
apartment building. Every House has its own `[House]` sign and its own
Lease. What makes apartments work is being precise about which doors are
walls.

**Doors.** A door or trapdoor is an **entry door** if a `[House]` sign is
adjacent to it. A door is an **outdoor door** if there is a sky-visible
column straight out of either side of it, within 3 blocks and with nothing in
the way, so a door under an eave or a porch up to 2 blocks deep is still an
outdoor door. Entry doors and outdoor doors are boundary for every
fill. Every other door is interior and the fill passes through it. A House
may have several entry doors; each needs its own sign, and signs on the same
enclosure belong to the same Plot.

**Detection** fills each side of the sign's entry door **separately**, two
bounded fills, treating doors as above; filling both at once runs out of the
door into the world every time. The side that contains a bed is the House. If both sides have a bed,
the fault is "Bed on both sides of the door at x,y,z". If neither, "No bed".
The fill must be bounded: if it runs past 4,096 blocks or out of the
snapshot, the house is **open** and fails, and the fault names the first
sky-visible cell the fill reached, which is where the hole is. A bounded fill
whose floor still sees the sky, a roof of leaves, fails the Roof row instead.
If the fill reaches another Plot's entry door from the inside, the player
has left an unsigned door open onto shared space, and the fault names that
door. Another Plot's entry door is one whose far side is a separate bounded
enclosure with a bed: a street door's far side is the outdoors, so a house
with two signed doors is one Plot; a hallway's far side is bounded and
bedless, so a unit off a hallway is fine; only a neighbouring unit trips it.
Positions in faults are written "x, y, z".

**Reachability.** From the outer side of an entry door, a walkable path of at
most 32 blocks must reach a road block: through air with two blocks of
headroom, climbing only by slab, stair, or ladder, stepping down at most one
block, and through doors, gates, and trapdoors, open or closed. A full-block
step up is a jump and a drop of two is a fall, and a path that needs either
is not a path, because a Resident walks it twice a day. Hallways,
stairs, and lobbies are this path. Every block on it must be lit to 8 or
more.

**Pass requirements** (all must hold):

| Check | Rule | Fault text |
|---|---|---|
| Enclosed | Fill from the entry door is bounded and under 4,096 blocks | "Not enclosed: opening at x,y,z" |
| Shared space | The fill touches no other Plot's entry door | "Opens onto shared space at x,y,z; sign every door of the unit" |
| Door | At least one entry door | "No signed door" |
| Reachable | A lit walkable path of 32 blocks or fewer from an entry door to a road | "No road within 32 blocks of the door", "Dark hallway at x,y,z" |
| Bed | At least one bed inside; beds set **capacity**, below | "No bed" |
| Floor | At least 12 walkable floor blocks: air a walker stands in, with floor under it that is not furniture | "Too small: 12 floor blocks required" |
| Headroom | Every floor block has 2 air above it | "Headroom under 2 at x,y,z" |
| Light | Every floor block has block light 8 or more at night | "Dark at x,y,z" |
| Roof | No floor block sees the sky | "Sky visible at x,y,z" |
| Spawn-safe | No spawnable surface inside | Covered by Light |

A house that is not enclosed is reported for the hole first: past it the fill
runs down the street, so shared space and the road are not judged until it is
closed, and a bed that is there is not called missing. The opening is found
from the indoor side of the door, which is the side away from the sky or, where
an eave shades both, away from the sign.

**Capacity** is the number of Residents the House sleeps: the number of beds,
capped at one bed per **6 floor blocks**, so a 12-block room holds two and a
30-block house holds five. Floor blocks are counted after furniture, not
before: a cell a bed or another furnishing stands in is not floor, so a room's
footprint is not its capacity. A Household needs a bed for every member
([06](06-residents-and-jobs.md)); a four-bed house is what a family of four
looks for. The report states the capacity beside the Grade.

**Grade** is the number of these that hold, 1 to 5, with at least Grade 1 for
any passing house:

- Floor of 30 or more blocks.
- At least one window: a transparent boundary block at eye height whose far
  side is outdoors. An interior apartment unit cannot earn this, as a real
  one could not.
- At least three distinct furnishing kinds: crafting table, furnace, chest,
  barrel, bookshelf, flower pot, lantern, carpet, banner, armour stand, and
  similar. Paintings and item frames of every kind are one kind between them.
- At least two rooms: the interior partitions into two regions connected by an
  interior door or a throat of at most 2 blocks, a run of floor with a wall on
  each side. A three-wide opening is one room. Two storeys are two rooms.
- Exterior walls use at least four distinct block types, of which at most
  60% is any one type. This is the anti-cobblestone-box rule. Only wall and
  door blocks with outdoors on the far side count; the roof does not, and
  shared walls between units are not judged; a unit with fewer than 8
  exterior wall blocks cannot earn this.

**Grade 5 also requires a second floor**: walkable floor blocks on two levels
at least 3 blocks apart, each level with 12 or more, with a ladder or a
half-step inside the enclosure to get between them. A house that meets all five criteria
on one level is Grade 4, and the report says "Grade 5 needs a second floor".
This applies to Houses only; a Workplace building is graded on the five
criteria alone.

### Buildings

Two Plots are in the same **building** if the outer sides of their entry
doors connect by a covered walkable path, one that never crosses a
sky-visible column. Every unit off one hallway is one building. Two row
houses with street doors are two buildings. Buildings are derived, never
marked, and they are what the per-Tier cap in [09](09-charter-tiers.md)
counts. A Workplace inside an apartment block joins its building the same
way.

## Workplace

A Workplace is a **building** and a **work area**, and the Inspector grades
both. A composter in a field is a workstation; a barn with a fenced field is
a farm. A `[Work]` sign names the Job and stands beside the building's entry
door, exactly like a `[House]` sign.

### The building

The building passes the House checklist with the bed replaced by the Job's
**anchor**, a vanilla workstation, inside it: enclosed, roofed, lit, twelve
floor blocks, headroom, and an entry door with a lit walkable path to a road.
Faults use the House wording with the anchor's name in the bed's place: "No
composter", "Composter on both sides of the door at x, y, z". Only a bounded
side of the door can hold the anchor, so a lectern standing in the open, such
as the Charter, never claims a school; nor does a bed in a front garden claim
a house. Every anchor is a vanilla workstation, so the Resident's Puppet takes
the matching profession and works the block with vanilla behaviour
([06](06-residents-and-jobs.md)). Every Plot's entry door, `[Work]`,
`[School]`, and `[Mine]` as well as `[House]`, is boundary for every fill, so a
House's fill never runs into the workshop next door; a `[Work]` sign's far side
counts as another Plot when it is a bounded enclosure, bed or no bed.

The building is graded on the five House criteria alone, with no second-floor
rule and no Tier cap on its Grade, with the furnishing list specialized per
Job:

| Job | Anchor, vanilla profession | Furnishings that count |
|---|---|---|
| Farmer | Composter, Farmer | Hay bale, barrel, chest, flower pot, lantern, carpet |
| Butcher | Smoker, Butcher | Smoker, cauldron, hay bale, barrel, chest, lantern |
| Shepherd | Loom, Shepherd | Loom, wool, hay bale, barrel, chest, lantern |
| Lumberjack | Fletching table, Fletcher | Stripped log, barrel, chest, lantern, campfire |
| Fisher | Barrel, Fisherman | Barrel, chest, lantern, campfire, item frame |
| Quarrier | Stonecutter, Mason | Stonecutter, grindstone, chest, lantern, torch wall |
| Smith | Blast furnace, Armorer | Anvil, grindstone, furnace, smithing table, chest, lantern |
| Teacher | Lectern, Librarian | Bookshelf, lectern, chest, lantern, carpet, item frame, flower pot |
| Scholar | Brewing stand, Cleric | Bookshelf, lectern, brewing stand, cauldron, enchanting table, candle, carpet |
| Mine worker | Smithing table, Toolsmith | See [13](13-mines.md) |

### The work area

For Farmer, Butcher, and Shepherd the work area is a **yard**: a sealed area
outside one of the building's outdoor doors, found with the Border's barrier
rule ([02](02-towns-and-plots.md)) at small scale, that contains no road, is
under 2,048 columns, and **shares at least one wall with the building**. The
yard fill walks rather than seeps, so the barn's walls bound it and the barn
is part of the fence, not part of the yard. Sharing a wall means the yard
holds a column of the building beyond the doorway it was entered by and the
eight columns around that doorstep; a field at the end of a fenced corridor
out of the back door shares none and fails. "Contains no road" is read on the
yard's own ground, skipping the building's columns, any column whose surface
is a barrier block, and anything more than a block off the doorstep's level,
so a stone-brick barn or a cobblestone wall is not mistaken for a street. The
outdoor doors are tried in position order; a door with road under its step is
the street door and skipped; the first sound yard wins, and if none is sound
the first candidate's faults are reported. A building with no outdoor door at
all fails with "No yard outside the building". The cap is read strictly and
counts the whole sealed area, fence and barn included: "Yard too large: 2,240
columns, under 2,048 allowed".

For Lumberjack, Fisher, and Quarrier the work area is everything within a
**radius** of the building's entry door, as far up and down as sideways,
because a forest, a lake, and a pit cannot be fenced sensibly. A woodcutter's
hut at the tree line, a boathouse on the shore, a quarry office at the rim.
Exposed stone counts blocks, not faces; a water surface is water with air
above it; a log counts with leaves above it.

| Job | Work area | Counted | Grade 1 / 3 / 5 count |
|---|---|---|---|
| Farmer | Yard | Hydrated farmland with a crop | 32 / 96 / 192 |
| Butcher | Yard | Cows, pigs, chickens, or rabbits inside it | 6 / 16 / 32 |
| Shepherd | Yard | Sheep inside it | 6 / 16 / 32 |
| Lumberjack | Radius 24 | Log blocks with leaves above | 24 / 72 / 144 |
| Fisher | Radius 12 | Water surface blocks | 40 / 120 / 240 |
| Quarrier | Radius 12 | Exposed stone or deepslate faces | 200 / 600 / 1200 |
| Smith | The building | Anvils, furnaces, grindstones, smithing tables inside | 3 / 6 / 10 |
| Teacher | The building | Bookshelves and lecterns inside | 2 / 6 / 12 |
| Scholar | The building | Bookshelves, lecterns and brewing stands inside | 4 / 10 / 16 |

Grades 2 and 4 are the midpoints between the tabulated counts, rounded up.
Below the Grade 1 count the Workplace fails: "Work area too small: 32
hydrated farmland with a crop required". Every counted block **under cover**
must be lit to 8 or more, at the block or at an open block beside it; a
counted block open to the sky is lit by the sun. A tree's own leaves are not
cover: a log is lit when any open block around its tree is. Pens and tunnels that are
dark fail with "Dark at x, y, z", naming the first dark block only. A yard
that is open fails with "Yard not sealed: opening at x, z"; a yard that does
not touch the building fails with "Yard does not touch the building". Smith
unlocks at Town and Scholar at City; see [09](09-charter-tiers.md).

### Grade and capacity

The Workplace Grade is the **lower** of the building grade and the work area
grade. A Grade 5 field behind a shack is a Grade 2 farm. Capacity, the number
of Residents it employs, by Grade: 1, 1, 2, 3, 4.

A **School** is the Teacher's Workplace, marked `[School]`, which is `[Work]`
with the Job filled in. Its capacity is Teachers; its **places** for children
are Teachers on staff times the class size, 5 by default. A Grade 3 School
with two Teachers schools ten children. Children must reach it by a lit road
from their House like a worker reaching a Job.

**Ore Mines** are Workplaces with their own building, checklist, and Grade,
specified in [13](13-mines.md). They follow every rule in this section.

## Road

Roads are not marked. A **road block** is any block in the road palette: dirt
path, gravel, any stone brick, cobblestone and its variants, any concrete,
any polished stone, packed mud, bricks, and any slab or stair of those. Plain
stone is not in it, on purpose: it is what the ground is made of. The
palette is closed and configurable per server (`roads.palette`).

Natural ground wears the palette too: gravel generates in patches and
beaches, and a fresh Claim can hold more stray "road" than built road. So a
road block is read at the ground, walking down past a sign or anything else
standing on it. If a snapshot holds no road at all, as when most of a Claim is
unloaded, the door paths decide connection rather than every Job being cut. A
road block **counts only if its segment reaches the Town Hall's road graph
or a certified Structure's door path**; a gravel beach is not a road until
someone walks a road to it, and every road measure below is taken over
counted blocks only.

A **road segment** is a connected set of road blocks inside the Claim that
can be **walked without jumping**: neighbors are joined only where the
surface changes by at most half a block, which means a slab or a stair. A
full-block step, up or down, ends the segment, because a road is walked both
ways. Bridges and tunnels are road if their surface is. The **road graph**
joins segments through their adjacent blocks. A Structure is
**connected** if a path of road blocks runs from the road block its entry
door or anchor reaches to within `roads.hallRadius` blocks of the Town Hall,
default 8. Counting and connection are different tests: a segment counts when
it touches the Town Hall's own column or a certified door path, and a
Structure is connected when its counted segment comes within the radius. The
road block a door path reaches is one the road graph holds at that column and
surface; a mine's own shaft is road palette twenty levels down, and a door path
that walked into it would find no graph there, so a door takes the nearest
road block the graph does hold.

Road quality, used by the Reviewer:

| Measure | Rule |
|---|---|
| Connectivity | Share of certified Structures that are connected |
| Lit | Share of road blocks with block light 8 or more |
| Width | Share of road blocks with a road block on at least one side |
| Continuity | One over the number of counted segments; fewer is better for the same coverage |

Roads have no Grade and no Certification. They are measured, not stamped.
A solid block set on the road itself, a lantern or a sign's post, is read
as the road's surface a block up and breaks the segment; light a road from
posts beside it, and hang signs on walls.

### Road link

A town is **connected** when a road, by the same walking rule, runs from any
road block inside its Claim to within `roads.hubRadius` blocks of a **hub**,
default 48, or to a road block inside another connected town's Claim. Hubs
are configured, `roads.hubs`, and default to the world spawn; an admin adds
the gates of a protected spawn or a plaza that people actually leave from.
A connected town for this purpose is one of Village or higher whose link
held at its last check, so two isolated Hamlets cannot connect each other.
Roads through other towns' Claims count. The Nether does not: a link is
Overworld road from end to end.

The search runs off-thread against chunk data, is capped at
`roads.linkMaxLength`, default 8,000 blocks of route, and first re-verifies
the last known route before searching afresh. It records the route's
**length** to the nearest hub, adding a connected town's own length when the
route goes through one, its **lit share**, the share of route blocks with
block light 8 or more, and where the road **ends** if no link exists.

The link is a promotion requirement ([09](09-charter-tiers.md)) and, with
its length and lighting, sets how many Households arrive
([06](06-residents-and-jobs.md)). It is re-checked weekly; a link that breaks
posts a notice naming where the road now ends and nothing else. Tiers are
never lost.

## Detection cost

A House flood-fill is bounded at 4,096 blocks. A Workplace scan is bounded by
its radius. The road graph is rebuilt only for chunks whose change hash moved
since the last build. A Claim's chunks that nobody has loaded are read from
disk on the worker, so a town is judged whole whether or not anyone is
standing in it, and a spot check never fails because the owner is away. All of it runs off the server thread on copied chunk sections, never on live world access; see [ADR-0002](../adr/0002-fabric-server-side-mod.md).
The per-Tier Building caps in [09](09-charter-tiers.md) exist to bound this
work; a building's units share one volume, so many units cost little more
than one.

## Open questions

- ~~Does a "window" need to face outside?~~ Yes, decided: the far side must
  be outdoors.
- ~~Should Grade 5 houses require a second floor?~~ Yes, decided above.

## Changelog

- 2026-09-04: Initial draft.
- 2026-09-04: Miner row replaced by Ore Mines in doc 13.
- 2026-09-04: Entry, outdoor, and interior doors; reachability through hallways; buildings; apartment units as Houses.
- 2026-09-04: Anchors are vanilla workstations with their professions.
- 2026-09-04: Workplaces require a building and a work area; yards for Farmer, Butcher, Shepherd; Rancher split; Grade is the lower of the two.
- 2026-09-04: Windows must face outdoors; Grade 5 Houses need a second floor.
- 2026-09-07: House capacity from beds; Teacher and the School.
- 2026-09-07: Roads walkable without jumping: slab or stair only; Road link to a hub or connected town.
- 2026-09-07: Scholar: brewing stand as the anchor, Cleric as the profession, its
  furnishings, and its work area counted in the building at 4 / 10 / 16.
- 2026-09-07: House detection is two fills; stray road-palette ground does not count until connected. From the M0 chunk-reads spike.
- 2026-09-07: Detection, faults, floor, rooms, exterior walls, second floor, reachability, and road counting restated from the M1a geometry notes.
- 2026-09-07: Paintings and item frames are entities; counted from M1b.
- 2026-09-07: Plain stone is not road.
- 2026-09-08: Workplace rules restated from M1b: anchor wording, bounded sides, Plot doors as boundary, the yard's walk and wall and road tests, radius reach, Grade 2 and 4, under-cover lighting, paintings as one kind, roads read at the ground.
- 2026-09-09: Unloaded chunks read from disk; a solid block on the road breaks it.
- 2026-09-10: Floor counted after furniture; the road a door reaches is one the road graph holds. (docs/m3/ui-notes.md 3, docs/m3/integration-notes.md)
- 2026-12-28: A door under an eave or a porch up to 2 blocks deep is an outdoor door.
- 2026-12-28: A tree's own leaves are not cover. An open house names its hole, even under an eave, and only what is still true beside it.

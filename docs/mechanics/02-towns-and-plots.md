# 02 Towns and Plots

**Status:** Draft · **Owner:** Rob · **Last updated:** 2026-09-07

## Founding

A town begins with a **Border**, not a Charter. The player seals an area
with walls, fences, hedges, water, or terrain, and only then places the
**Charter**. Right-clicking the Charter item in hand runs a **survey**: it
reports whether the area around the player is sealed and, if not, where the
first leak is, in the same words the Inspector uses: "Open at 120, -35", or
"Open at 120, -35: the gate stands open" when the gap is a gate or door
someone left open. A closed gate or door seals against the outside and opens
to the town's own walker, so a gate is how a player gets in and out of a
sealed town; a ladder over the wall does too, since a walking creature never
climbs.
Placing the Charter on a block turns that block into the **Town Hall** and
makes the sealed area the Hamlet **Claim**. Placing it inside an unsealed
area, inside another Town's Claim, or inside another mod's claim is refused
with the reason ([ADR-0006](../adr/0006-protect-what-we-create.md)).

Claims may touch. Two towns can share a wall and a gate; what they cannot do
is overlap, and the earlier town wins any column both would enclose. Servers
that want towns packed together get that for free; servers that want them
spread out can set `claims.minGap`, which defaults to zero.

Charter recipe (tuning value): a lectern, a written book with the town's name
as its title, and a banner, crafted shapeless. The Charter **is** that
lectern, carrying the name and the banner in its item data, so a vanilla
client sees and places an ordinary lectern and no client mod is needed
([ADR-0002](../adr/0002-fabric-server-side-mod.md)); the banner becomes
the town's emblem. A right-click on air runs the survey; a right-click on a
block is a placement, which surveys first and refuses with the same words if
the area is not sealed. The survey runs off-thread, so the answer, and the
block, arrive a tick later.

Only the Founder can break the Town Hall. Breaking it dissolves the town
after a seven-day grace period during which it can be re-placed within the
old claim. Residents leave on dissolution. A Charter cannot be placed inside
another mod's claim ([ADR-0006](../adr/0006-protect-what-we-create.md)).

## Claim

The Claim is every surface column the Border seals off from the outside
world, extended to full world height. It is found, not declared.

**Barrier columns.** The Border walks like a player, in three dimensions.
Every column is read for the **levels** a player could stand at — a solid
block with two clear blocks above it — however many the column holds: the
ground, a cave floor under it, the deck of a bridge over it, the floor of a
tunnel through a wall. From each level the walker may step to any of the
eight neighbouring columns at a level at most one block higher (a jump) or
one block lower (a step). A two-block climb cannot be jumped; a two-block
drop is a fall, not a walk — both end the area. A level is impassable when
the blocks a walker's body would fill hold a fence, wall, trapdoor, glass
pane, or iron bars, or lava, or water two or more blocks deep;
a stream one block deep is waded, the walker standing on its bed a block
lower with its head above the water. A diagonal step is a squeeze between the
two columns it cuts across: two full blocks meeting at a corner leave no room,
so that diagonal is blocked, while two fence posts do leave room, so a missing
corner post is a gap. Gates and doors are passages for everyone, open or
closed — a flag beside one closes it; see "Flags" below. Trees are not walls,
because a trunk is one column wide. Terrain counts: a two-deep pit, a plateau
rim, or a tall stone wall you would have to fall off of seals without a
fence; ordinary hills with one-block steps are open ground. A walkway over
the Border is a way in, because a player walks across it, and so is a tunnel
under it or a cave that comes up inside the town; a walkway too high to step
onto from either side is not.

**Sealing.** The mod flood-fills from the edge of the Tier's **search box**,
a square around the Town Hall ([09](09-charter-tiers.md)), across every
column a walker could cross. The town is sealed when that fill never reaches
the Town Hall. The edge of the box is the outside world: the walker starts
there, at every level, and wherever the snapshot knows nothing, since a
chunk never generated is the outside too. The box is the reader's working
area, not a limit on the town: a Hamlet's is 80 wide to start, and a town
that reads open is surveyed again over a box twice the side, up to
`claims.searchBoxGrowth` times the Tier's and never past `claims.searchBoxMax`,
so a town may spread any way it likes up to its area cap rather than sitting
centred on its Charter. An
enclosure the small box cuts through reads sealed on the big one; a real gap
reads open on both. Each town remembers the box it needs, and its dawns read
over that. `/town scan` shows the edge in blue glass when a town reads open,
and the survey says where the walker came in over it.

**Flags.** A gate or a door, open or closed, is a passage for anyone; what
closes one is a **flag**, a banner carrying the town's own emblem — the one
on its Charter, or a copy from `/town banner`. A **flag line** runs through
the flag from one thing a walker cannot cross to another — a wall, a fence,
a cliff, water two deep — east to west or north to south, each end within
9 columns of the flag, and every column between the two ends is Border,
exactly as if a fence ran there. A line needs both its ends: a flag on a
gatepost runs along the wall through the gate to the next post, and not
down the road into town, because the road has no end within reach; a flag
standing in a road gap runs across the gap. Plant the flag on the gatepost
or the wall top (its line runs at the ground beside it, up to four blocks
below) or in the gap itself, not on a wall's face beside it. Both walkers,
the town's own and the search box's, stop at a flag line, the same as at any
other Border. `/town scan` paints a flag line white.

**The Claim** is then what a walker reaches *from the Town Hall*, through
gates and doors, which are passages, up to its flags: the ground a player can walk to,
caves and cellars included where a player can walk down into them, roofs
and slopes included where a player can climb them a block at a time,
plus the fences, walls, water and trees that stop them, plus the town's
buildings — from a wall the walker touched, the Claim follows the wall along
its top, at that height or one block higher and never lower, so the far wall
of a house on the fence line is in; a hillside beyond a two-block ledge gives
a strip a block or two wide and then climbs out of reach — plus whatever
those enclose: the far side of a pond, the room behind a door under a
lintel. It is **not** everything the outside cannot reach: a cliff-bound
shelf or a hill beyond the town's edge is nobody's however unreachable, and
a compound across a stream is not the town's until something walkable
crosses the stream. A fence beside the town's ground or its buildings is the
town's Border whichever side it was touched from. Two towns sharing a
wall both enclose it, and the earlier town keeps those columns. The leak the
survey names is found from the way a walker got in: along the route from the
edge to the Town Hall, the column pinched by the most Border columns, nearest
the box edge on a tie. A route that touches no Border at all has no gap to
name; the survey then names the side instead: "Open from the north-east:
nothing stops a walker between 80, -70 and the Town Hall". `/town scan`
shows the same answer in the world for thirty seconds, to the caller only:
the walked ground and the fences in gold, on the very surface the rule
walked, or the walker's whole route in orange with the gap in red. Courtyards and ponds are inside because
they are sealed too. The Claim's
area may not exceed the Tier's cap; a border that encloses more is reported
as "Too large: 24,000 columns, Hamlet allows 6,400" and the Charter is
refused.

**Growth.** Extend the Border and the Claim follows at the next dawn, up to
the Tier's cap. Nothing is requested; the Town screen shows the current area
and the cap.

**Breach.** When a dawn finds the Border open, the Claim keeps its last
sealed footprint, a **breach notice** names the leak, Safety takes a penalty
while it stays open ([07](07-basic-needs.md)), and arrivals stop. After
three days still open, the Claim shrinks to the sealed area that still
contains the Town Hall, or to the Town Hall's own column if nothing does; Plots outside it lose their Certification. A
griefer with a pickaxe or a creeper cannot shrink a town in a night, but a
town that stops maintaining its wall stops being a town.

Inside the Claim:

- The Claim is a region first and a protection second. What the mod
  creates is always protected: Plot signs, the four marked chests, Puppets,
  and the Charter are members-only. Land protection, non-members unable to
  place or break, is a minimal built-in that is on by default, turns off
  with one config line, and steps aside when a claim mod is installed. See
  [ADR-0006](../adr/0006-protect-what-we-create.md).
- Explosions, fire, and fluids follow vanilla inside the Claim. A creeper
  hole is a Safety problem, not a protected block.
- Hostile mobs still spawn where the rules of vanilla allow. Safety is the
  player's job, not the claim's.
- Every block change is recorded against the town's **change hash**, which is
  what tells the Inspector and Reviewer that something is worth another look.

## Plots and signs

Players mark intent with signs. The mod never guesses that a building is a
house; the player says so, and the Inspector checks.

| Sign text | Placed | Marks |
|---|---|---|
| `[House]` | Adjacent to a dwelling's door, which becomes its entry door | A House Plot: a street house, a row house, or one apartment unit. Detection fills from the entry door. A dwelling with several doors gets a sign at each. |
| `[Work]` and a job name | Beside the entry door of the workplace's building | A Workplace Plot: a building with the job's workstation inside and a yard or work area outside. See [03](03-structures.md). |
| `[School]` | Beside the entry door of the school | A Workplace Plot for Teachers; the same as `[Work] teacher`. See [03](03-structures.md). |
| `[Treasury]` | On or beside a chest, barrel, or shulker box; a chest cannot carry a sign in vanilla, so beside it | The Treasury. Exactly one per town. |
| `[Granary]` | On or beside a chest or barrel | The Granary. Exactly one per town. |
| `[Notice]` | On any block | The Notice Board. Optional; the same information is in `/town status`. |
| `[Mine]` and a product name | At a shaft mouth | An Ore Mine Plot, with `[Output]` and `[Supplies]` chests nearby. See [13](13-mines.md). |
| `[Attraction]`, and optionally `baseball` | Within 8 blocks of home plate | A ballfield. Not a Plot: no inspection, and it does not count toward the building cap. One per town. See [the spec](../specs/ballfield-tourism.md). |

A sign marks the block it is attached to: a standing sign the block under
it, a wall sign the block behind it, opposite the way it faces, whatever else
it happens to be mounted near. Templates use standing signs for that reason.

Sign text is validated on placement. A refused sign is **cleared** and the
reason is sent in chat, so a sign never reads `[Treasury]` without being one;
a sign for a Plot kind a later milestone brings is refused with "Not yet",
and a `[Work]` sign for a Job the Tier has not unlocked is refused with the
Tier that does: "Hamlet has not unlocked the Teacher; it needs Village"
([09](09-charter-tiers.md)). A second `[House]` sign on another door
of the same enclosure joins that Plot; a sign inside another Plot's enclosure
is otherwise rejected. Removing a Plot's last sign removes the Plot; if it was
certified and leased, the Lease ends at the next dawn and the Household
leaves.

Plots that connect under cover, such as units off one hallway, form one
**building** for the per-Tier cap ([03](03-structures.md)).

Roads are not marked. They are detected from road blocks. See
[03](03-structures.md).

## Requesting an inspection

Right-click a `[House]`, `[Work]`, `[School]`, or `[Mine]` sign, or run
`/town inspect`, to queue the Plot for inspection. Queued Plots show a pending marker on the sign. The
Inspector arrives at the next dawn. See [04](04-inspector.md).

## Shared containers

- **Treasury.** Rent is delivered here from the town's ledger as whole
  currency items, diamonds by default ([12](12-economy.md)). If it is full the
  ledger holds up to two weeks of income, then further rent is *lost* and a
  notice is posted. Emptying it is the player's job. A single chest is plenty
  in currency mode; goods mode wants a double chest by Village.
- **Granary.** Residents eat from here each dawn. Any food item counts at its
  vanilla hunger value. An empty Granary starts the hunger clock. See
  [07](07-basic-needs.md). Farmer Residents deliver their rent here rather than
  to the Treasury, so a farm can make a town self-feeding.

Both must be inside the Claim. Both can be moved by moving the sign; the town
remembers the last valid one.

## Members

Three roles, each including the ones below it.

| Role | Count | Can do |
|---|---|---|
| **Founder** | Exactly one | Dissolve the town, add and remove Owners, transfer the Founder role |
| **Owner** | Any number | Set prices and wages, apply for promotion, sponsor Ore Mines, evict, invite and remove Members |
| **Member** | Any number | Build, mark Plots, request inspections |

The player who places the Charter is the Founder. Founders and Owners are
both "owners" wherever the mechanics say the owner does something.

**Succession.** If the Founder has not been online for 30 real days, the
longest-standing Owner becomes Founder and every member is notified. A town
never freezes because one person left the server.

**Caps.** A player may hold a role in at most three towns, and be Founder of
at most one. Co-owning a friend's town does not spend the founding slot.
Ore Mines are capped per sponsor and per town ([13](13-mines.md)).

Removing an Owner or Member ends nothing they built; Plots and Leases belong
to the town.

## Notice Board and `/town status`

`/town status` shows the whole picture: current Safety and Provisions with
their thresholds, resident count against the Tier cap, the live Score, the
road link, open and held Leases, active notices, and the summary line of the
latest Review. The `[Notice]` sign itself has three lines, so it carries the
newest notice only; the maps in item frames around it come with the Reviewer
([11](11-interface.md)). The Notice Board is
the in-world version for players who do not want to type commands.

## Open questions

- ~~Square or chunk-aligned claims?~~ Neither: the Claim is whatever the
  player's Border seals, decided above.
- ~~Should two towns be able to share a border?~~ Yes, decided above. A
  road link may run through a neighbor's Claim ([03](03-structures.md));
  a joint Roads bonus for doing so is deferred ([10](10-competition.md)).

## Changelog

- 2026-09-04: Initial draft.
- 2026-09-04: Treasury fed from the ledger.
- 2026-09-04: Mine signs added.
- 2026-09-04: Founder, Owner, Member roles with succession and caps.
- 2026-09-04: Protection split into mod-owned objects and optional land protection.
- 2026-09-04: Claim redefined as the area sealed by a player-built Border; founding requires a sealed area; adjacency allowed; breach rules.
- 2026-09-04: Bridges and elevated walkways ruled not leaks.
- 2026-09-04: House signs mark entry doors; buildings group Plots for the cap.
- 2026-09-04: Work signs mark the building's entry door.
- 2026-09-07: School sign.
- 2026-09-07: Consistency pass: product on Mine signs; Households; inspection from School and Mine signs; Notice Board shows the Score and link; shared-road note.
- 2026-09-07: Barrier rule made directional from the M0 chunk-reads spike: rises block, drops never do; the Claim is the sealed region holding the Town Hall.
- 2026-09-07: The Claim includes its Border; how the leak is named; the empty-Claim case. From the M1a geometry notes.
- 2026-09-07: The Charter as a lectern item, survey and placement clicks, refused signs cleared, and what the Notice Board sign itself shows. From the M1a world notes.
- 2026-09-07: Container signs may stand beside the container, since a chest cannot carry one.
- 2026-09-08: A Work sign can be refused by Tier.
- 2026-09-10: What block a standing or wall sign marks. (docs/m3/integration-notes.md, "Doc corrections" 3)
- 2026-09-14: The Border walks like a player: one block up or down, eight
  ways, two blocks of headroom, no squeezing between two full blocks; the
  survey names the side when there is no Border to name a gap in; `/town
  scan`. From Rob's live towns (docs/m4/border-notes.md).
- 2026-09-14: The Claim is what a walker reaches from the Town Hall through
  its own doors, plus its walls, its buildings and what they enclose — not
  everything the outside cannot reach. From Rob's live towns,
  where the old reading claimed a cliff-bound shelf five times the town
  (docs/m4/border-notes.md).
- 2026-09-14: Water one block deep is waded; only deeper water is a Border.
- 2026-09-14: The Border walks in three dimensions: a column holds every
  level a player could stand at, so caves, tunnels and bridge decks are seen.
  A walkway over the Border is a way in, reversing the M0 rule. From Rob's
  Minas Caladren, whose cave mouth ten blocks from the Charter the surface
  model could not see (docs/m4/border-notes.md).
- 2026-09-14: The search box grows when a town reads open, up to
  `claims.searchBoxGrowth` times the Tier's side, and the unknown seeds the
  outside. Rob's annex ran three blocks past a Hamlet's box and read open with
  every wall standing. Growth raised to 4 the same day, capped by
  `claims.searchBoxMax`: his yard's staircase ran sixteen blocks past 160.
- 2026-09-15: Minas Caladren read 16,134 columns: its walker left by the
  town's own north door, climbed a pitched roof from outside the walls and
  took the cliff-bound mountain behind it. A roof rule was tried and reverted;
  the walk is what a player can walk, and the cap is the brake
  (docs/m4/border-notes.md, sixth pass).
- 2026-09-15: Gates and doors no longer seal on their own; they are a passage
  for anyone. Flags — a banner carrying the town's emblem — close a gateway or
  a road gap instead: `/town banner` gives a copy of the town's own, and
  `/town scan` paints a flag line white. From the same walker that climbed a
  roof: the outside flood and the town's own walker differed in nothing but
  their start, and a door was the last place they still disagreed
  (docs/m4/border-notes.md, seventh pass).
- 2026-12-29: Attraction sign, from the ballfield spec.

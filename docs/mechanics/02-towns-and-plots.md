# 02 Towns and Plots

**Status:** Draft · **Owner:** Rob · **Last updated:** 2026-09-07

## Founding

A town begins with a **Border**, not a Charter. The player seals an area
with walls, fences, hedges, water, or terrain, and only then places the
**Charter**. Right-clicking the Charter item in hand runs a **survey**: it
reports whether the area around the player is sealed and, if not, where the
first leak is, in the same words the Inspector uses: "Open at 120, -35".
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

**Barrier columns.** A column is a barrier if a walking creature coming
from outside cannot cross it at the surface: a fence, wall, gate, door,
trapdoor, glass pane, or iron bars; a **rise** of two or more blocks, which
a walker cannot climb; or water or lava. A **drop** is never a barrier,
because anything can walk down a cliff, so the fill flows downhill freely and
stops only where the ground climbs. Gates and doors count when closed. The
surface is the heightmap that ignores leaves, so trees are not walls.
Terrain counts: a town on a plateau, a river bend, or against a cliff gets
those edges for free, while a town in a valley must wall the slopes above it.
Ordinary hills with one-block steps are open ground. A bridge or an
elevated walkway that crosses the Border is not a leak: the surface under it
is what is checked, so a wall can carry a walkway over the moat and a town can
reach across a river without opening itself.

**Sealing.** The mod flood-fills from the edge of the Tier's **search box**,
a square around the Town Hall ([09](09-charter-tiers.md)), across every
column that is not a barrier. Whatever the fill cannot reach is inside, and
the Claim is the inside region that contains the Town Hall **plus the
barrier columns that ring it**, so the wall itself is in the Claim and
protected; other sealed pockets in the box are nobody's. Two towns sharing a
wall both enclose it, and the earlier town keeps those columns. The leak the
survey names is found from the way a walker got in: along the route from the
edge to the Town Hall, the column pinched by the most Border columns, nearest
the Hall on a tie. A route that touches no Border at all names the Hall's own
column, because the town has no Border. Courtyards and ponds are inside because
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

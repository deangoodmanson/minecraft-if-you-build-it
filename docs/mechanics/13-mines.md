# 13 Ore Mines

**Status:** Draft · **Owner:** Rob · **Last updated:** 2026-09-07

Houses make money. Mines spend it to make materials. An Ore Mine is a
Workplace for **one product**, an ore or a stone, where the owner pays a daily
**wage** in the currency item and receives what the workers find. It is the
only place a town spends, and it exists so that a thriving server can turn
diamonds into the materials nobody wants to grind for. What a mine finds is
what is actually in the ground: the mine sweeps real blocks, and iron is slow
because iron is rare.

## Rules in one place

| Rule | Value |
|---|---|
| Unlocks at | Village |
| Cap | 2 mines per **sponsor**, the player who placed the sign (`mines.perSponsor`), and per town by Tier: 1 at Village, 2 at Town, 3 at City (`mines.perTown.<tier>`) |
| Products | Ores: coal, copper, iron, gold, redstone, lapis. Stones: stone, deepslate, andesite, diorite, granite, tuff. Configurable list |
| Never | The currency item's ore, and ancient debris |
| Workers | Residents of the same town, road-connected ([03](03-structures.md)) |
| Wage | Set by the owner inside the Inspector's wage range, per worker per day |
| Dig rate | Blocks of **rock** swept per worker per day: `mines.digRate.<tier>` — 800 Village, 1,000 Town, 1,200 City — times `0.8 + 0.1 x Grade`, because a better-laid-out mine digs faster. Air, water, lava and cave space cost nothing to pass |
| Output | The product blocks found in the day's sweep, into the Output chest |
| Payroll | Charged to the Treasury each dawn after rent is credited |

A diamond mine on a diamond server would be either a money printer or
pointless, so the currency item's ore is excluded by rule, not by tuning.

## Marking a mine

| Sign | Placed | Marks |
|---|---|---|
| `[Mine]` with the product name on line two | At the shaft mouth | The mine's anchor. One product for the life of the mine |
| Smithing table | Within 4 blocks of the sign | The workers' workstation; their Puppets take the Toolsmith profession and work it ([06](06-residents-and-jobs.md)) |
| `[Output]` | On a chest, not a barrel, within 4 blocks of the anchor | Where the product arrives. Nothing else ever does |
| `[Supplies]` | On a chest, not a barrel, within 4 blocks of the anchor | Torches and planks the tunnels consume as they grow, phase 2 |

A mine counts against the Building cap like any Workplace. The Owner who
places the `[Mine]` sign is its **sponsor**; the per-sponsor cap follows the
player across towns, and the per-town cap keeps a town from stacking mines by
recruiting co-owners.

## The shaft is a road

The **shaft** is the route from the entrance building's door down to the
mine's lowest point, and it is a **road** by the rules in
[03](03-structures.md): road-palette surface, two blocks of headroom, lit to
8 or more, and walkable without jumping, so every change of level is a slab
or a stair. A ladder is not a shaft. Neither is a drop, a water column, or a
bubble elevator. A mine is reached the way a cart would reach it, and the
result is a mine that looks like one. The route fails with "Shaft not
walkable at x,y,z" or "Dark at x,y,z". The **depth line** is the y of the
shaft's lowest road block.

## The field

A mine works a **field**: every column of the Claim, at the levels from
**8 below to 8 above the depth line**, that no mine in the town has swept
before. Where a town has several mines, each column belongs to the nearest
shaft. The field is worked outward from the shaft mouth, nearest columns
first, measured from the mine's own anchor column, at the dig rate times the
workers on staff. The column, not the block, is the unit of work: a column the
day's budget runs out in the middle of counts as swept, and its remaining rock
is never picked up on a later dawn. Sweeping reads the real
blocks from chunk data and does not touch the world, except that swept
**product** ore is replaced by plain stone the next time its chunk loads, so
nobody mines the same iron twice. The swap checks that the block is still an
ore: one a player has since dug out is air, and air gets no stone. Everything else in the swept rock stays
where it is: other ores, gravel, water, the lot. Nothing but the product
ever leaves the ground, and nothing but the product ever reaches the chest.

**Only rock counts.** The dig rate is blocks of **rock** swept per worker per
day. Air, water, lava and cave space cost a worker nothing to pass, so a band
that runs through sky or sea does not slow a mine down — it simply runs out
sooner. What a mine finds in a day therefore depends only on the product's share
of the *rock* it cuts; how long the mine lasts depends on how much rock the band
holds ([15](15-mine-yields.md#terrain)).

Each dawn the mine delivers the **items** the swept blocks drop to a plain
pickaxe. That is not one for one: copper ore drops about 3.5 raw copper,
redstone ore 4.5 dust, lapis ore 6.5 lapis; everything else drops one.

How much of what is swept comes up at all is `mines.recovery.<product>`.
**Stone and deepslate recover one block in ten**: they are 63% and 85% of the
ground at their depth lines, and a mine that delivered all of it would bury the
Output chest by breakfast. **Every ore, and andesite, diorite, granite and tuff,
is kept whole**: the decorative stones are only six or seven percent of the rock
they sit in, which is scarce enough to be worth carrying out. On top of that
each product carries a derived **output boost**, below, and
`mines.outputMultiplier`, default 1.0, is the admin knob over everything.

If the Output chest is full, the day's product is lost and a notice is
posted. When the field's rock is swept out the mine **halts as exhausted** and the
workers idle on wages until the owner acts. Exhausted means every column the
mine could sweep at this depth line has been started; columns whose chunks
have never been generated are skipped, not counted as remaining. The owner
acts by one of three moves: extend the shaft to a new depth
line, which opens a fresh band; raise the Tier, which grows the Claim; or
close the mine and open another. Every mine has a life, and a town that
outlives its first mine is the game working.

## The survey

Certification includes a **survey**, and it reports two numbers: **the product's
share of the rock here**, and **how much rock the field holds**, stated as
worker-days at the current staffing. "Coal: about 1 in 75 blocks of rock here;
the field holds about 41,000 blocks of rock, 51 worker-days." The first says how
good the mine is, the second how long it lasts, and they are independent: a band
through a mountainside is rich rock and little of it. Where the sample holds
none of the product, the survey says so: "no iron found in the sample here".
Spot checks re-survey.
What the ground actually holds, what a mine may pay for it, and how long a field
lasts are in [15](15-mine-yields.md).

## Inspection and Grade

The Inspector certifies a mine with the workplace rules in
[03](03-structures.md) plus the mine's own checklist.

**Pass**: the shaft mouth sits inside a **building** that passes the
Workplace building checklist in [03](03-structures.md), with the smithing
table as its anchor; Output and Supplies chests inside it or within 4 blocks
of the sign; a shaft that is a road, above; at least 60 tunnel blocks that
are 2 high and lit to 8 or more; no dark tunnel block reachable from the
shaft, which fails with "Dark at x,y,z". The mine has a building, always.

**Grade** from lit tunnel blocks, then modifiers, capped at 5:

| Lit tunnel blocks | 60 | 120 | 200 | 320 | 500 |
|---|---|---|---|---|---|
| Base Grade | 1 | 2 | 3 | 4 | 5 |

- **+1** if rails run along at least half of the main corridor, which is
  the shaft's walked route; a tie rounds in the rails' favor.

The mine's Grade is then the **lower** of the building grade and the tunnel
grade, as for every Workplace.

**Capacity** by Grade: 1, 2, 3, 4, 5 workers. Spot checks apply as in
[04](04-inspector.md); a mine that goes dark loses its Certification after the
grace period and its workers become unemployed.

## How workers choose

An unemployed Resident weighs every Workplace with free capacity in its town
by **attraction**. For world-paid jobs, attraction is the income. For a mine:

```
attraction = wage × (1 + 0.1 × Grade)
```

A Grade 5 mine pulls like a wage 50% higher, so a nicer mine is cheaper to
staff. Workers re-evaluate weekly: a mine paying 25% better attraction takes
them, with a two-week cooldown. A wage is not a Term; a worker can walk to a
better mine without waiting for a lease to end ([05](05-leases-and-market.md)).
An exhausted mine still pays and still counts as a job; it is the owner's
money to waste.

## Payroll

Each dawn, after rent is credited to the ledger ([12](12-economy.md)), the
town's wages, Mine workers and Teachers alike, are charged from the ledger's
marks and the Treasury chest together. The chest is the source of truth: its
live count is read at dawn, so currency an owner drops in funds payroll and
currency taken out does not ([12](12-economy.md)).

- If the town can pay everyone, it does.
- If it cannot, workers are paid most senior first, each one whole or not at
  all; a worker the town cannot pay in full is passed over without spending a
  mark, so a senior Teacher on a wage the town cannot reach never blocks a
  junior miner. Each unpaid worker's `unpaidDays` counts up, and a dawn that
  pays resets it. At **3 unpaid dawns running** the worker quits: it becomes
  unemployed and looks for another job like anyone else. A notice is posted
  on the first unpaid day.
- The Town screen shows "Payroll: N diamonds a week" beside "Rent: M
  diamonds a week", so the owner can see whether the town runs a surplus.
  *Implementation note: not shown as of M3; it is due with the next screens
  pass (docs/m3/integration-notes.md, "Doc corrections" 2).*

Payroll is the Treasury's second job and the third thing an owner watches,
next to Safety and Provisions. Nothing pays wages for you.

## Growth

The field is the mine's real work. The tunnels growing are theatre, and
theatre that edits the world, so it ships second.

**Phase 1, the field.** Everything above. The owner digs the shaft and the
tunnels; the field is swept on paper; the world changes only where swept
product ore turns to stone.

**Phase 2, tunnels.** Each dawn every worker extends the tunnels by **8
blocks** following a fixed plan from the bottom of the shaft: a 2×1 main
corridor, a branch of up to 16 blocks every third corridor block alternating
sides, and a slab staircase down every 32 corridor blocks until the depth
line reaches the product's best level. Digging consumes from Supplies: **one
torch per 6 blocks**, placed as it goes, and **one plank per 8 blocks** as a
support post. The blocks removed simply vanish; the tunnel is not a second
source of anything. Digging halts, with a notice, when:

- Supplies lacks torches or planks. The tunnels stay lit because the owner
  kept them lit.
- The next block is a fluid ("flooded at x,y,z"), bedrock, a player-placed
  block, the claim boundary, or within 3 blocks of a certified House's
  enclosure. That branch is abandoned and the plan continues elsewhere.

A staircase the plan digs is a road: it lowers the depth line and opens a
new band for the field. Breaking into a cave is allowed. A mine that opens
onto zombies is a Safety problem ([07](07-basic-needs.md)), which is the game
working as intended.

## What a mine is not

- Not a source of the currency item, ever.
- Not a producer without a payroll. An unstaffed mine produces nothing.
- Not a producer of anything but its product. No spoil, no byproduct, no
  surprise ore in the chest.
- Not exempt from Safety, spot checks, the Building cap, or the per-town cap.
- Not validated at placement for its chests: `[Output]` and `[Supplies]` are
  found by geometry at every inspection, and a `[Mine]` without both chests
  is still a Plot whose certification names the missing chest as a fault.

## Open questions

- Should mines employ workers from a neighboring town over a shared road?
  That is the best version of the labor market and it waits on shared claims
  ([02](02-towns-and-plots.md)).
- Should Grade 5 require a minecart line to the surface rather than rails on
  the corridor? More work, more visible.
- ~~Is a 17-level band the right slice?~~ **Yes**: 472 dawns for one worker in a
  Grade 1 mine, 65 for five in a Grade 5 one. The arithmetic is in
  [15](15-mine-yields.md#field-life). *Simulated.*

## Changelog

- 2026-09-04: Initial draft.
- 2026-09-04: Cap restated as per sponsor plus per town by Tier.
- 2026-09-04: Smithing table as the workers' workstation.
- 2026-09-04: Entrance building required; Grade is the lower of building and tunnels.
- 2026-09-04: Worker re-evaluation stated on its own now that Leases use Terms.
- 2026-09-07: Wage range and payroll shared with Teachers.
- 2026-09-07: Output from a swept field of real blocks replaces the output table and band factors; stones as products; the shaft must be a road; the survey; exhaustion; veins retired.
- 2026-09-07: **Only rock counts**: the dig rate is blocks of rock swept and air,
  water and cave space are free to pass, so a density is the share of the rock and
  a field's life is the rock it holds. The survey reports both numbers.
  *Simulated.* (docs/sim/findings.md F14)
- 2026-09-07: Per-product `mines.recovery.<product>` replaces
  `mines.stoneRecovery`; multi-drops counted as items; the dig rate scales with
  Grade. The survey, the yield table, the output boost and the wage range move to
  [15](15-mine-yields.md), where they are generated. The 17-level band question is
  closed. *Simulated.*
- 2026-09-10: M3 reconciled: the column as the unit of work, exhaustion and
  unknown columns, the swap's still-an-ore check, the survey's empty-sample
  wording, the rail tie, payroll as three unpaid dawns running paid whole in
  seniority order from the ledger's own tally, chests not barrels, and the
  chest signs read by geometry. (docs/m3/{rules,world,integration}-notes.md)
- 2026-09-10: The Treasury chest is the source of truth for payroll.

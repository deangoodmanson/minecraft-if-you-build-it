# 06 Residents and Jobs

**Status:** Draft · **Owner:** Rob · **Last updated:** 2026-09-07

A Resident is a record. The villager you see is a Puppet that stands for it.
Rent, hunger, and jobs are computed from records; the world only shows them.
Residents come in **Households**: a single, a couple, or a family with
children. The Household leases the House; its one worker earns the rent.

## The Resident record

| Field | Meaning |
|---|---|
| id, name | Generated name, shown on the Puppet |
| household, role | Its Household and its place in it: worker, partner, or child |
| town, lease | Where it lives |
| job, workplace | Workers only: what it does and where; empty when unemployed |
| arrivedOn | Day it moved in |
| unemployedDays | Consecutive days with no Workplace; leaves at 7 |
| hungryDays | Consecutive days it did not eat; see [07](07-basic-needs.md) |
| moveCooldownUntil | Mine workers: day it may next change mines ([13](13-mines.md)). Housing moves happen only when a Term ends ([05](05-leases-and-market.md)) |

## Households

A Household is one to four Residents who arrive, live, and leave together.
Exactly one member is the **worker**; a **partner** does not work; **children**
go to School. When a household arrives, its shape is drawn from the mix,
`households.mix`:

| Shape | Members | Share of arrivals |
|---|---|---|
| Single | 1 worker | 50% |
| Couple | worker, partner | 20% |
| Family, one child | worker, partner, child | 15% |
| Family, two children | worker, partner, 2 children | 15% |

A Household needs three things to move in, and keeps needing them:

- A House with **capacity** for every member, one bed each
  ([03](03-structures.md)).
- A **Job** for the worker, by the rules below.
- A free **School place** for each child, in the same town, road-connected to
  the House ([03](03-structures.md)). A town with no free place draws only
  singles and couples, so a Hamlet never rolls a family it cannot house.

A **School is a growth cost, not an income source.** It raises a town's gross
rent by about a third, by letting families in at all, and its payroll eats two
thirds to all of that gain; what it returns is Residents and children in the
streets, not marks. Build one because you want a town with people in it.
*Simulated.*

Every member counts toward the Tier's Resident cap and requirements
([09](09-charter-tiers.md)) and eats from the Granary, children at half
([07](07-basic-needs.md)). A family pays the same rent as a single for the
same House. Singles are rent per mouth; families are growth and streets with
people in them. Which to build for is the owner's call.

If a child loses its School place, because a Teacher quit or the School's
Certification was revoked, `unschooledDays` counts up on the Household and at
**7** the Household leaves, exactly as an unemployed worker would. Any reason a
Resident leaves takes its whole Household with it.

## Puppets

Each Resident has one Puppet: a vanilla villager with a persistent tag and
the Resident's name. Everything a player sees the Puppet do is vanilla
behaviour; the mod only decides who the Puppet is and where it belongs.

- **Profession.** Each Job maps to a vanilla profession, and each Workplace
  anchor is that profession's workstation ([03](03-structures.md)). The
  Puppet takes the profession, wears its outfit, and works its workstation
  with vanilla animations. A Puppet is never a nitwit.
- **Movement.** The mod sets the Puppet's bed and workstation memories to
  one of its Lease's beds and its Workplace's anchor, and **takes the
  point-of-interest ticket** on both. The ticket is what holds the binding:
  vanilla's own villagers look for free points and lose to a held one, so
  they never take a Puppet's bed or workstation. Vanilla pathing does the
  walking: home at night, work by day. Farmers really harvest and replant.
  Pathing is cosmetic and best-effort; a Puppet that gets lost is respawned,
  never a mechanic.
- **The dawn re-check.** Each dawn the mod re-checks every Puppet's memory
  and ticket, clears a bed left flagged occupied with nobody in it, which
  is the one thing vanilla does that a ticket cannot stop, and re-pins the
  children's ages. On a healthy server this is no work; after an unclean
  shutdown it is the difference between a Resident and a stray villager.
- **The profession is the mod's, not the workstation's.** A Puppet keeps its
  coat and its Job because the mod refuses any change of profession to none,
  not because the workstation is in sight. A destroyed anchor makes the
  Resident unemployed by the rules below, on the mod's schedule.
- **Partners** are villagers with no profession; they sleep, wander, and
  gossip. **Children** are baby villagers with their age pinned two days
  ahead at each dawn, so they never grow up; one day ahead lands on the dawn
  tick itself. Vanilla babies sleep in the House's beds, run, and play
  together, which is most of what a town's streets should look like.
- **Breeding** is off for Puppets. Population comes from arrivals, not beds.
- **Trades** are off by default (`puppets.vanillaTrades`). Puppets are free,
  safe, self-respawning villagers, which would make every town the best
  trading hall on the server and an emerald faucet no admin knob controls.
  Servers that want it can turn it on. Off means the player's interaction
  with the Puppet is refused, since vanilla regenerates emptied offers; that
  also makes a Puppet un-name-taggable and un-leashable.
- **Iron golems** spawn as vanilla decides. Five Puppets who have slept and
  worked and are frightened together will summon one, and a town that earns
  a golem keeps it. It is a Safety feature the town built, not a bug. A mod-defined stall where residents
  sell their job's goods to visitors for the currency item is a deferred idea
  in [10](10-competition.md).

- **Killed by a hostile mob or a player:** the Resident's whole Household
  **leaves** and Safety takes a hit ([07](07-basic-needs.md)). A Puppet
  turned into a zombie villager is a kill: vanilla copies the tag onto the
  zombie and never releases the bed or workstation, so the mod releases both
  and strips the tag itself. A cured villager is an ordinary villager, not
  the Resident coming back. Owners who want a tenant gone use
  `/town evict`, which ends the Lease and its Term at dawn without penalty.
- **Lost any other way** (despawn, unloaded chunk, void, unknown): the Puppet
  respawns at its bed at the next dawn. The record is untouched.
- Puppets cannot be pushed into boats by players or picked up, and take no
  damage from players who are not members
  ([ADR-0006](../adr/0006-protect-what-we-create.md)).

## Desirability

Derived each dawn, in the range 0.5 to 2.0:

```
provisionsScore = min(100, provisionsDays / needs.provisions.greenDays × 100)
needs           = min(safety, provisionsScore) / 100     0..1, from 07
score           = live Score / 100                        0..1, from 08
desirability    = 0.5 + 1.5 × (0.6 × needs + 0.4 × score)
```

Safety is already 0 to 100. **Provisions is days of reserve**, green at 7, so it
is normalised against `needs.provisions.greenDays` before the two are compared:
a full larder scores 100, not 7.

If any basic need is below its red threshold, arrivals are **zero** regardless
of Desirability. Needs are a gate first and a weight second.

## Arrivals

Each dawn, the town's expected arrivals are `desirability × travel / 7`
**Households**, because the expectation is stated **per week**: the integer part
arrives, and the fractional part arrives with that probability. A well-placed
town at Desirability 1.8 and Travel 0.95 therefore draws about one Household
every four dawns, which is the pace a market has. *Simulated.* Each is drawn from the mix above, restricted to
shapes the town can house today. **Travel** is how easy the town is to reach
on foot, from its road link ([03](03-structures.md)):

```
distance = route length to the nearest hub, via connected towns;
           an unconnected town counts twice its straight-line distance
far      = clamp(1 − (distance − 500) / 6000, 0.25, 1)    1.0 within 500 blocks, 0.25 at 5,000
lit      = 0.5 + 0.5 × lit share of the route              0.5 for an unconnected town
travel   = far × lit                                        0.125 to 1.0
```

A fully lit road to a town 2,000 blocks out lets three quarters of the
would-be arrivals through; an unlit track to a town 5,000 blocks from
anything lets one in eight. A Hamlet a few hundred blocks from spawn with no
road yet runs at about half, which is enough to reach five Residents and the
road link it needs to promote. Distance is the cost of solitude; lanterns are
the cure for the rest.

**A Household arrives only if its worker can find a Job.** Rent is a share of an
income, so a Household with nowhere to work can afford nothing and does not
arrive rather than arriving and starving. **Workplace capacity, not beds, is what
bounds a town's population**: a town short of Jobs watches its open Leases go
untaken however many beds it builds, and the fix is a Workplace, not a house.
The Town screen shows "Jobs free" beside "School places free"
([11](11-interface.md)) and the Reviewer names it when open Leases outnumber
free Jobs ([08](08-reviewer-and-scoring.md)). *Simulated.*

Arrivals are capped by open affordable Leases with enough beds, which excludes any House the Agent has not yet visited
([14](14-agent.md)), and by the Tier's resident cap counted in members
([09](09-charter-tiers.md)). Arriving Households choose a Lease by value
across the whole server ([05](05-leases-and-market.md)); "the town's
arrivals" are the ones who chose this town. Affordability is priced on the
best **free** Job in the town, so once the Farm is taken a town whose only
open Job is a mine on a low wage draws nobody who can afford its Houses;
raising the wage is what opens the door.

Below the yellow threshold on any basic need, arrivals are halved.

## Jobs

On arrival, and each dawn while unemployed, a Household's worker takes a Job
at a certified Workplace that has free capacity and is **road-connected** to
its Lease, meaning both the House and the Workplace are connected to the Town
Hall's road graph ([03](03-structures.md)), preferring the highest
attraction. If
none exists, `unemployedDays` counts up and the Household leaves at 7. A
Workplace whose Certification is revoked makes its workers unemployed the
same dawn. Partners and children never take Jobs.

Income is **derived**: `economy.baseIncome × economy.gradeCurve[Grade] ×
jobs.multiplier[Job]`, marks per day ([12](12-economy.md#anchors)). Nothing
interpolates any more; the Grade curve is the interpolation.

<!-- generated: job-incomes -->
| Job | Unlocks at | Multiplier | G1 | G2 | G3 | G4 | G5 |
|---|---|---|---|---|---|---|---|
| Farmer | Hamlet | 0.75 | 6 | 9 | 12 | 15.6 | 19.5 |
| Butcher | Hamlet | 1 | 8 | 12 | 16 | 20.8 | 26 |
| Shepherd | Hamlet | 1 | 8 | 12 | 16 | 20.8 | 26 |
| Lumberjack | Hamlet | 1 | 8 | 12 | 16 | 20.8 | 26 |
| Fisher | Hamlet | 0.75 | 6 | 9 | 12 | 15.6 | 19.5 |
| Quarrier | Hamlet | 1 | 8 | 12 | 16 | 20.8 | 26 |
| Smith | Town | 1.75 | 14 | 21 | 28 | 36.4 | 45.5 |
| Scholar | City | 1.5 | 12 | 18 | 24 | 31.2 | 39 |
| Mine worker | Village | — | owner-paid | | | | |
| Teacher | Village | — | owner-paid | | | | |

Mine workers and Teachers are owner-paid: their income is the Wage the
owner sets inside the range in [15](15-mine-yields.md).

**Smith** is **gated**: a town needs something else built before anyone can work
one, so no rent maximum is derived from it ([04](04-inspector.md#rent-range)).

*Derived from the anchors in [12 Economy](12-economy.md#anchors) and regenerated by `./gradlew :rules:genTables`; do not edit by hand.*

<!-- /generated -->

| Job | Goods, in goods or split mode |
|---|---|
| Farmer | Bread, carrots, potatoes, beetroot, delivered to the **Granary** |
| Butcher | Leather, raw beef, raw porkchop, raw chicken |
| Shepherd | Wool, raw mutton |
| Lumberjack | Logs of the species counted at the Workplace |
| Fisher | Raw cod, raw salmon, rarely a treasure item |
| Quarrier | Cobblestone, stone, deepslate, andesite, diorite, granite |
| Mine worker | The mine's product, ore or stone, to its Output chest, in every mode |
| Teacher | Nothing. A staffed Teacher provides `school.classSize` School places, default 5. Wage range in [15](15-mine-yields.md) |
| Smith | Iron, copper, and gold ingots. **Gated**: requires a certified iron Ore Mine in the town |
| Scholar | Paper, books, glass bottles, ink sacs, rarely a bottle of enchanting |

Income is what the Resident produces; rent is the share the owner takes, bounded
by the range and by the affordability share. The range is derived from the best
**ungated** Job a Tier unlocks ([04](04-inspector.md)), so the Smith — gated on
an iron Ore Mine — sets no rent column of its own; what a Smith buys its town is
a worker who can pay well above the column, which Appeal is there to price. The
**Scholar** is the City's own Job, ungated, and is what lifts the City column
above the Town one.

Every Job except Mine worker and Teacher is **world-paid**: the income
appears with the work and the owner's share is rent. A Mine worker or a
Teacher is **owner-paid**: a new Workplace's wage starts at the floor of its
range until the owner raises it, and the wage comes out of the Treasury on the payroll
([13](13-mines.md)) and what comes back is ore, or School places. Residents
weigh both kinds by the attraction rule in [13](13-mines.md) and take the
best on offer. A School with no Teacher on staff has no places, and its
children's Households start the seven-day clock.

## The mark table

Rent is settled in goods drawn from the Job's list until their mark value
meets the rent. The list is weighted toward common goods; rare goods appear
at their rarity, not on demand.

| Good | Marks | Good | Marks | Good | Marks |
|---|---|---|---|---|---|
| Cobblestone | 0.1 | Log | 1 | Raw iron | 3 |
| Stone, deepslate | 0.2 | Leather | 2 | Raw gold | 8 |
| Bread | 1 | Wool | 1 | Iron ingot | 4 |
| Carrot, potato | 0.5 | Raw cod | 1 | Gold ingot | 10 |
| Coal | 1 | Raw salmon | 1.2 | Diamond | 40 |
| Raw copper | 1 | Redstone, lapis | 1, 2 | Copper ingot | 1.5 |
| Andesite, diorite, granite, tuff | 0.2 | Raw beef, porkchop, chicken, mutton | 1 | Beetroot | 0.5 |
| Paper | 0.5 | Book | 3 | Glass bottle, ink sac | 0.3, 1 |

In the default currency mode every Job pays in the currency item and the
goods column is flavor only; a Mine still out-earns a fish dock because the
income differs. Farmers deliver food to the Granary in every mode. See
[12](12-economy.md).

Design target: a Grade 3 Quarrier paying half its income delivers about 8
marks of stone a day, roughly what a player quarries in a few minutes. Towns
multiply play; they do not replace it. Ore comes only from Ore Mines, where
it costs wages.

## Open questions

- Should the Smith consume raw ore from the Treasury and return ingots, making
  it a processor instead of a producer? More interesting, more complex.
  Deferred; v1 Smith is a producer gated on an iron Ore Mine.
- Names: generated from a list, or let owners rename? Leaning: generated, with
  rename as a City perk.
- Should children grow up after some number of days into single adults who
  seek their own Lease? A natural growth loop and a reason to keep building
  houses. A second mechanic; deferred.
- Should a partner be able to take a second Job when one is free? Deferred;
  one worker per Household keeps rent affordability simple.

## Changelog

- 2026-09-04: Initial draft.
- 2026-09-04: Goods column scoped to goods and split modes.
- 2026-09-04: Miner replaced by owner-paid Mine worker; Smith gated on an iron mine.
- 2026-09-04: Puppets protected from non-member players.
- 2026-09-04: Puppets reuse vanilla professions, workstations, pathing, and farming; breeding off; trades off by default.
- 2026-09-04: Rancher split into Butcher and Shepherd.
- 2026-09-04: Move cooldown replaced by the Lease Term; unappraised Houses excluded from arrivals.
- 2026-09-07: Desirability reads the live Score.
- 2026-09-07: Households: shapes, needs, School places, children and partners as Puppets; Teacher job.
- 2026-09-07: Arrivals scaled by Travel from the road link's length and lighting.
- 2026-09-07: Mine worker delivers the mine's product.
- 2026-09-07: Consistency pass: arrivals paragraph reordered; one bed per Puppet.
- 2026-09-07: Income derived from the anchors in 12 and generated, not tabulated;
  arrivals read per week; the Provisions normalisation stated; a School named a
  growth cost; the decorative stones priced in the mark table. *Simulated.*
- 2026-09-07: **Scholar** added: a City Job at 1.5, ungated, so the last Tier buys
  a rent column and not only room. The Smith is marked gated. Arrivals state that
  Jobs, not beds, cap a town. *Simulated.* (docs/sim/findings.md F13, F15)
- 2026-09-07: Puppets section restated from the M0 spike: the ticket holds the binding, the dawn re-check, the profession rule, zombification, children pinned two days, trades as interactions, and iron golems allowed.
- 2026-09-08: Road-connected defined; a new wage starts at the floor; the mark table prices every Job's goods.
- 2026-09-10: Affordability is priced on the best free Job, so a low mine wage gates arrivals. (docs/m3/integration-notes.md 4)

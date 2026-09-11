# Mechanics

**Status:** Draft · **Owner:** Rob · **Last updated:** 2026-09-07

The game design, one mechanic per document. Read [01 Core Loop](01-core-loop.md)
first; it explains how the others fit. Every other doc assumes its vocabulary.

| # | Document | What it defines |
|---|----------|-----------------|
| 01 | [Core Loop](01-core-loop.md) | The loop, the design principles, and the three officials. |
| 02 | [Towns and Plots](02-towns-and-plots.md) | Founding, claims, plots, signs, and the town's shared containers. |
| 03 | [Structures](03-structures.md) | What counts as a house, a workplace, a road. The deterministic checklists. |
| 04 | [Inspector](04-inspector.md) | Requested certifications, random spot checks, and rent ranges. |
| 05 | [Leases and Market](05-leases-and-market.md) | Pricing within the range, how households choose, terms and renewal, settlement. |
| 06 | [Residents and Jobs](06-residents-and-jobs.md) | Resident records, households, puppets, arrivals and Travel, jobs and output. |
| 07 | [Basic Needs](07-basic-needs.md) | Safety, provisions, and shelter as living scores the player keeps up. |
| 08 | [Reviewer and Scoring](08-reviewer-and-scoring.md) | The live Score, the five dimensions, the monthly Visit, and how beauty is described and judged. |
| 09 | [Charter Tiers](09-charter-tiers.md) | The progression curve: requirements and unlocks per tier. |
| 10 | [Competition](10-competition.md) | Standing, seasons, and awards layered on top of tiers. |
| 11 | [Interface](11-interface.md) | The screens and surfaces, all reaching Java and Bedrock players through Geyser. |
| 12 | [Economy](12-economy.md) | Marks, the currency item, settlement modes, the ledger, admin knobs, sinks, and exploits. |
| 13 | [Ore Mines](13-mines.md) | One-product workplaces the owner pays wages to run: the shaft, the field, the survey, wages, payroll, exhaustion, and tunnels that grow. |
| 14 | [Agent and Appraisals](14-agent.md) | The third official: per-House Appeal from the rating service, the week before a House can be let, monthly re-appraisal. |
| 15 | [Ore Mine Yields and Wages](15-mine-yields.md) | What a mine finds, what it may pay for it, how long a field lasts. Generated from the anchors and the measured densities. |

## Glossary

Closed vocabulary. Use these words exactly, in docs, code, and player-facing
text. The [Domain Model](../02-domain-model.md) gives each of these its fields
and states and is authoritative for shapes; this list is the plain-language
meaning, and the two must agree.

| Term | Meaning |
|---|---|
| **Town** | A claim, its structures, its residents, and its records. Held by one **Founder**, any number of **Owners**, and any number of **Members**. |
| **Founder** | The one player who can dissolve a Town or change its Owners. Succeeded automatically after 30 days offline. |
| **Owner** | A player who can set prices and wages, promote, sponsor Ore Mines, evict, and manage Members. The Founder is also an Owner. |
| **Member** | A player who can build, mark Plots, and request inspections in a Town. |
| **Sponsor** | The Owner who placed an Ore Mine's sign. The per-player mine cap counts sponsors. |
| **Charter** | The item that founds a town. Placed, it becomes the **Town Hall** block and anchors the **Claim**. |
| **Claim** | Every surface column the **Border** seals off from the outside, at full height. Found by flood fill; capped in area by **Tier**. |
| **Border** | The player's wall, fence, moat, or terrain edge that seals the Claim. Not marked; detected. |
| **Barrier column** | A surface column a walking creature from outside cannot cross: fence, wall, closed gate or door, pane, bars, a two-block rise, water, or lava. A drop is never a barrier. |
| **Breach** | A dawn on which the Border is open. The Claim holds its last footprint for three days, then shrinks. |
| **Search box** | The square around the Town Hall within which the Border must close. Its side is set by Tier. |
| **Plot** | A player-marked region inside the Claim intended as a house or a workplace. Marked with a **Sign**. |
| **Structure** | A Plot that passed detection as a **House**, **Workplace**, or **Road** segment. |
| **Entry door** | A House's door with a `[House]` sign beside it. Boundary for detection; the start of the path to a road. |
| **Building** | Plots whose entry doors connect under cover. Derived, never marked. The per-Tier cap counts buildings. |
| **Yard** | A Workplace's sealed work area outside one of its doors, sharing a wall with the building. Farms, butchers, and shepherds have yards. |
| **Certification** | The Inspector's stamp on a Structure. Required before a House can be leased or a Workplace can employ. Has a **Grade** of 1 to 5. |
| **Inspector** | The official who certifies Structures, spot-checks them, and sets rent ranges. Deterministic; never judges beauty. |
| **Reviewer** | The official who judges the whole Town on a **Visit**: beauty, tier eligibility, and standing. |
| **Score** | The Town's 0 to 100 rating across five dimensions. Live: four dimensions each dawn, beauty from the last Visit. |
| **Visit** | The Reviewer's monthly call, or one requested for promotion. Produces a **Review**. |
| **Agent** | The official who appraises Houses. Comes about a week after certification and no more than monthly after that. Until the first visit a House cannot be let. |
| **Appraisal** | The Agent's report on a House: its **Appeal** and one sentence of advice. |
| **Appeal** | A House's subjective attractiveness, 0 to 100, neutral at 50. Scales the top of the Rent range and the House's pull on Residents by 0.75 to 1.25. |
| **Review** | The report from one Visit: dimensions, feedback, the Notebook, and any verdict. |
| **Section** | A 64 by 64 column cell of the Claim, the unit the rating service describes and caches. |
| **Notebook** | The Review's one line per Section, pinned to the overhead map. |
| **Lease** | A certified House with a player-set price. Awaiting the Agent, open (nobody there), or held (a Household living there under a **Term**). |
| **Term** | The fixed period a Household's rent is locked for, 60 days by default. Households shop only at renewal. |
| **Rent range** | The min and max price allowed for a Lease: the Inspector's base range, derived from Grade and Tier ([12](12-economy.md#anchors)), its maximum scaled by Appeal. |
| **Mark** | The internal unit of value. Rent and job output are computed in marks. Players never see marks; every price is shown in the **Currency item** at the **Peg**. |
| **Currency item** | The item rent is paid in. Diamond by default. Configurable. |
| **Peg** | Marks per Currency item. 40 by default. |
| **Settlement** | How marks become items: `currency`, `goods`, or `split`. Server configuration. |
| **Ledger** | A Town's running balance in marks, from which whole Currency items are delivered to the Treasury. |
| **Resident** | A record of one villager: a worker, a partner, or a child in a **Household**. The source of truth. |
| **Household** | One to four Residents who lease a House together: a single, a couple, or a family with one or two children. One member works. |
| **Puppet** | The villager entity that represents a Resident in the world. Cosmetic; respawns if lost. Children are baby villagers. |
| **Job** | What a worker does: Farmer, Quarrier, Smith, Scholar, Mine worker, Teacher, and so on. World-paid Jobs yield rent; a Mine worker or Teacher is paid a Wage by the owner. A **gated** Job needs something else built in the town first — the Smith wants an iron Ore Mine — and no rent range is derived from one. **Jobs, not beds, cap a town**: a Household arrives only if its worker can find work. |
| **School** | The Teacher's Workplace. Each staffed Teacher provides School places; a family needs one per child. |
| **Treasury** | The Town's container for currency. A chest marked with a Sign, fed from the Ledger by rent and drawn on for wages. |
| **Ore Mine** | A Workplace for one **Product**, an ore or a stone, where the owner pays a Wage and receives what the field yields. |
| **Product** | What a mine is for: coal, copper, iron, gold, redstone, lapis, or one of the stones. Never the Currency item's ore. |
| **Field** | The unswept columns of the Claim within eight levels of a mine's Depth line. Only the **rock** in it counts: air, water, lava and cave space are free to pass, so the dig rate is rock swept and the field's life is the rock it holds. Delivers the items the product blocks it contains would drop, at `mines.recovery.<product>`. |
| **Survey** | The Inspector's sample of a mine's Field. Two numbers: the product's share of the rock here, and how much rock the Field holds, in worker-days at the current staffing. |
| **Wage** | What an Ore Mine or a School pays each worker per day, set by the owner inside the Inspector's wage range: a living-wage floor shared by every mine at a Tier, and a ceiling the mine's own Product can pay ([15](15-mine-yields.md)). |
| **Payroll** | The sum of a Town's wages each dawn, charged to the Treasury. |
| **Output chest, Supplies chest** | An Ore Mine's containers: the product, and nothing else, arrives in Output; growing tunnels consume torches and planks from Supplies. |
| **Depth line** | The lowest road block of an Ore Mine's shaft. The Field is the band around it. |
| **Granary** | The Town's container for food. Residents eat from it. |
| **Notice Board** | The Town's status display: needs, the live Score, notices, and the latest Review. |
| **Desirability** | A derived number: how attractive the Town is to new Residents. |
| **Road link** | A road walkable without jumping from the Claim to a **Hub** or to a connected Town. Required for every promotion. |
| **Hub** | A configured point roads are measured from. World spawn by default. |
| **Travel** | A derived number from the Road link's length and lighting that scales arrivals. |
| **Tier** | Hamlet, Village, Town, City. The Charter's level. Gates claim size, population, jobs, and rent caps. |
| **Standing** | The Town's competitive rating within its Tier. |
| **Season** | A fixed period after which Standing resets and awards are given. |

## Time

Mechanics are stated in in-game time. **Day** means a Minecraft day of 20
minutes of server uptime. **Week** means seven days. Settlement, arrivals, and
checks happen at **dawn**. If the server is offline, no time passes.

## Changelog

- 2026-09-04: Initial draft.
- 2026-09-04: Currency item, Peg, Settlement, and Ledger added to the glossary; doc 12 indexed.
- 2026-09-04: Ore Mine, Wage, Payroll, Output and Supplies chests, Depth line added; doc 13 indexed.
- 2026-09-04: Founder, Owner, Member, Sponsor added.
- 2026-09-04: Claim redefined; Border, Barrier column, Breach, Search box added.
- 2026-09-04: Entry door and Building added.
- 2026-09-04: Yard added.
- 2026-09-04: Agent, Appraisal, Appeal, Term added; Lease and Rent range restated; doc 14 indexed.
- 2026-09-07: Score, Visit, Section, Notebook added; Reviewer and Review restated.
- 2026-09-07: Household and School added; Resident, Puppet, Job, Lease restated.
- 2026-09-07: Road link, Hub, Travel added.
- 2026-09-07: Product, Field, Survey added; Ore Mine, chests, Depth line restated.
- 2026-09-07: Consistency pass: index rows for 01, 05, 06, 13; Term and Wage restated.
- 2026-09-07: Doc 15 indexed; Field, Survey, Wage and Rent range restated for the
  derived economy and the measured densities.
- 2026-09-07: Job restated for gated Jobs, the Scholar, and Jobs capping a town;
  Field and Survey restated for rock-only sweeping. (docs/sim/findings.md F13-F15)
- 2026-09-07: Barrier column restated: drops are not barriers.

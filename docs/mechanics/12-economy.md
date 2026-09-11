# 12 Economy

**Status:** Draft · **Owner:** Rob · **Last updated:** 2026-09-07

How marks become something a player can hold, and how a server keeps that
from wrecking the economy it already has. The mechanics compute everything in
marks; this document is where marks are turned into items. The platform
decision behind it is
[ADR-0004](../adr/0004-item-currency-with-settlement-interface.md).

## Anchors

Almost no number in this game is written down. Fifteen are, and the rest are
arithmetic on them: incomes ([06](06-residents-and-jobs.md)), rent ranges
([04](04-inspector.md)), wage ranges and mine yields ([13](13-mines.md)), Tier
ceilings and charter fees ([09](09-charter-tiers.md)). They live in
`config/ifybi.toml`, `ifybi.rules.economy.Economy` derives from them, and
`./gradlew :rules:genTables` writes the results into the docs. Change one and
every table moves together.

| Anchor | Default | What it drives |
|---|---|---|
| `economy.baseIncome` | 8 | A Grade 1 Hamlet worker's day. Everything else is a multiple of it |
| `economy.gradeCurve.{1..5}` | 1, 1.5, 2, 2.6, 3.25 | What a Grade is worth. Replaces "Grades 2 and 4 interpolate" |
| `jobs.multiplier.<job>` | 0.75 Farmer, Fisher · 1.0 Butcher, Shepherd, Lumberjack, Quarrier · 1.5 Scholar · 1.75 Smith | The spread between Jobs. Mine worker and Teacher are owner-paid and have none |
| `jobs.gated.<job>` | true for Smith | A gated Job needs something else built first, so no rent maximum is derived from it ([04](04-inspector.md)) |
| `leases.affordabilityShare` | 0.5 | The rent **maximum**, and through it the wage floor |
| `leases.rentFloorShare` | 0.4 | The rent **minimum**, as a share of the maximum |
| `wages.floorShare` | 1.0 | The wage floor, as a multiple of what rents the cheapest Grade 1 House |
| `wages.ceilingFactor` | 1.25 | A **School's** wage ceiling, against the best world-paid income the Tier unlocks |
| `wages.minSpread` | 1.25 | The narrowest a wage range may be, so the slider always has room |
| `mines.returnTarget` | 2.0 | A mine's wage **ceiling**, and the per-product output boost |
| `mines.referenceDigRate` | 1000 | Blocks of **rock** a day the yield table is quoted at. The boost is sized at the weakest mine instead ([15](15-mine-yields.md)) |
| `mines.digRateGrade.base`, `.perGrade` | 0.8, 0.1 | How much faster a better-laid-out mine digs |
| `tiers.typicalRentShare` | 0.6 | A Tier's **ceiling**: every Resident housed at a typical rent |
| `tiers.feeDays` | 12 | The **charter fee**, in days of the current Tier's ceiling |
| `currency.marksPerUnit` | 40 | The peg: marks per currency item |

Five relations are asserted by `:rules:test` and cannot drift: every rent maximum
is affordable at `leases.affordabilityShare` by some **ungated** world-paid Job
its Tier unlocks at that Grade; every wage floor rents the cheapest Grade 1
House; every mine returns `mines.returnTarget` on its floor wage at **every**
Grade and Tier, and at least three quarters of it at every ceiling; every charter
fee is ten to fourteen days of its Tier's ceiling; Tier ceilings rise.
`:rules:checkTables` fails the build if a doc's generated table has drifted.

## Marks and the peg

A **mark** is the internal unit. Players never see it. Every price is shown in
the server's **currency item**, diamonds by default, at a **peg** of 40 marks
per diamond. The peg is configuration; the mark table in
[06](06-residents-and-jobs.md) already prices a diamond at 40, so the default
is consistent with goods settlement. Changing the peg rescales every displayed
price and every payout at once, which is the point of having it.

```
currency.item          = minecraft:diamond      any stackable item
currency.marksPerUnit  = 40                     the peg
currency.smallChange   = none                   optional: item and units per currency item
```

Prices are displayed **per week**, to two decimals, so a Grade 1 Hamlet house
reads as "0.35 to 0.70 diamonds a week" rather than a fraction of a diamond a
day. Rent ranges in both units are in [04](04-inspector.md).

## Settlement modes

Each dawn every held Lease produces its rent in marks
([05](05-leases-and-market.md)). What arrives in the Treasury depends on the
server's mode. After rent is credited, payroll for Mine workers and
Teachers is charged ([13](13-mines.md)); in currency mode that is the only
thing a town spends on besides charter fees.

| Mode | Treasury receives | Default |
|---|---|---|
| `currency` | The currency item, via the ledger below | **Yes** |
| `goods` | Items from the Resident's Job list at mark-table prices | |
| `split` | `currency.splitCurrencyShare` as currency, the rest as goods | |

In every mode **Farmers deliver food to the Granary**, because Provisions
consumes items and nothing else ([07](07-basic-needs.md)).

Goods mode is the original design and remains for servers that want towns to
be a materials engine. Split mode exists for servers that want both.

`currency.splitCurrencyShare` defaults to **0.6**. Wages are paid out of the
currency Treasury and goods cannot pay a Teacher, so the share has to cover a
town's payroll before it is free to be a preference. In the simulator a Village
with a two-Teacher School left 43% of its wage bill unpaid at a share of 0.25,
17% at 0.5, and 2% at 0.6, and 0.75 bought nothing further. Six tenths is the
smallest share at which a town that hires can actually pay. *Simulated.*

## The ledger

Currency settlement runs through a per-town **ledger** in marks, because a
day's rent is usually less than one diamond.

1. Each dawn the town's rent, after multipliers and levy, is added to the
   ledger.
2. Whole currency items are moved from the ledger to the Treasury chest
   whenever the ledger holds at least one unit's worth and the chest has room.
   Room is measured from the live chest each dawn, so a chest the owner
   emptied is simply room again; the ledger's own count of delivered units is
   for display, and is re-read from the live chest at every dawn. Payroll
   spends the chest's live count together with the ledger's marks
   ([13](13-mines.md)), so currency dropped in by hand pays wages.
3. If the chest is full the ledger keeps accruing for up to **14 days** of
   income. Past that, further rent is lost and a notice is posted. Emptying the
   chest is still the owner's job; the ledger just makes it a weekly one.

The Town screen shows the ledger as "toward next diamond". Charter fees are
paid from the chest and the ledger together ([09](09-charter-tiers.md)).

## Admin knobs

Every one of these ships in every mode. They are the same shape as the payout
controls admins already know from jobs plugins.

| Setting | Default | Effect |
|---|---|---|
| `payout.multiplier` | 1.0 | Scales every Resident's income |
| `payout.job.<name>` | 1.0 | Scales one Job |
| `payout.dailyCapFactor` | 1.25 | Multiplies the derived Tier ceiling to give `payout.dailyCap.<tier>`, the marks per town per day before diminishing returns |
| `payout.aboveCap` | 0.5 | Share of income kept above the cap |
| `payout.levy` | 0.0 | Share of rent that vanishes before it reaches the ledger |
| `ledger.holdDays` | 14 | Days of income the ledger holds when the chest is full |

Tier ceilings are derived; the table is in [09](09-charter-tiers.md).

## Sinks

A faucet needs a drain. The mod's own drains are:

- **Charter fees**, paid in the currency item plus build materials
  ([09](09-charter-tiers.md)). Each is `tiers.feeDays` of the current Tier's
  ceiling income, ten to fourteen days after rounding to whole diamonds.
- **Provisions.** Every Resident eats every day, forever.
- **Wages** for Mine workers and Teachers ([13](13-mines.md),
  [06](06-residents-and-jobs.md)). Wages leave the player economy; only the
  rent share of a worker who lives in town comes back. On a diamond server
  this is the largest drain the mod adds, and what it buys is ore or stone,
  exactly as much as the ground held, and School places.
- **The levy**, for admins who need one.

The mod does not add a shop or a bank. Wages are the one place a town spends
currency, and they return materials and School places, not more currency. Everything else is
the server's economy, not ours.

## Scale

At the default peg the derived ceilings are 0.73, 2.40, 7.80 and 28.50 diamonds
a day ([09](09-charter-tiers.md)): a minute of mining, a few minutes, a quarter
of an hour, and something under an hour of Fortune mining. A maxed City pays
roughly one player-hour a day, and that is the benchmark to hold when tuning. If
a City out-earns an active player, lower `economy.baseIncome` — every ceiling
moves with it.

## Exploits

Paying out the server's currency raises the stakes on every gate. The
deterministic majority of the Score, the beauty cap, and the spot checks in
[04](04-inspector.md) and [08](08-reviewer-and-scoring.md) already exist for
this. Two more rules are specific to money:

- **Time passes only while a member is online.** Settlement, arrivals,
  inspections, and Reviews happen at dawns that a member witnessed. An
  alternate account's town earns only while that account is running. This
  closes the open question in [01](01-core-loop.md): the answer is no.
- **A player may hold a role in at most three towns**, and be Founder of
  one ([02](02-towns-and-plots.md)). Rent belongs to the town, not the
  player, so a per-player income cap would not bite; a membership cap limits
  how many treasuries one player can empty.

Alongside the fact that time passes only while a member is online and that
income requires real building and real upkeep, an alt farm costs more than
it returns.

## Other economies

Servers that run an economy mod rather than an item currency can get currency
settlement through an adapter: Impactor first, then Common Economy API, then
Octo Economy API, each a soft dependency detected at startup. In that case the
Treasury becomes an account and the ledger is unnecessary. Adapters are
post-v1 work; the interface they implement is specified in ADR-0004.

## Open questions

- Should the Treasury compact currency items into their block form when a
  stack is full? Convenient on diamond servers, wrong for any item with no
  block. Leaning: off by default, on for diamonds via config.
- Is 14 days the right ledger hold, or should a full chest simply never lose
  rent? Loss is the only reason to ever visit the chest; keep it for now.

## Changelog

- 2026-09-04: Initial draft.
- 2026-09-04: Payroll added to settlement and sinks.
- 2026-09-04: Membership cap restated for roles.
- 2026-09-07: Mines return what the ground held.
- 2026-09-07: Consistency pass: payroll covers Teachers; the retired spacing rule removed.
- 2026-09-07: `jobs.gated.<job>` added as an anchor and `jobs.multiplier.scholar`
  with it; the mine invariant restated at every Grade and Tier; the reference dig
  rate is blocks of rock. *Simulated.* (docs/sim/findings.md F13, F14)
- 2026-09-07: **Anchors** section added: the economy is derived from fourteen
  numbers and the tables are generated. `payout.dailyCap.<tier>` becomes
  `payout.dailyCapFactor` times the derived ceiling;
  `currency.splitCurrencyShare` defaults to 0.6. *Simulated.*
- 2026-09-07: Treasury room measured from the live chest. From the M1a world notes.
- 2026-09-10: The Treasury chest is the source of truth: its live count is
  read at every dawn and payroll spends it. Decided with Rob, closing the
  question the M3 close raised.

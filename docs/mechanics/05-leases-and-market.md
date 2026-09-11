# 05 Leases and Market

**Status:** Draft · **Owner:** Rob · **Last updated:** 2026-09-07

The Inspector sets the range, the Agent scales its top, the player sets the
price, and Households shop across every town on the server. This is where towns
compete, whether or not anyone looks at a leaderboard.

## Opening a Lease

A certified House becomes a Lease when the owner sets a price with
`/town rent <plot> <price>`, in the currency item per week, or by editing the
`[House]` sign. The price must be inside the rent range: the Inspector's
minimum to the Inspector's maximum scaled by Appeal ([04](04-inspector.md),
[14](14-agent.md)).

A Lease has three states:

- **Awaiting the Agent.** Certified, priced or not, but the Agent has not yet
  appraised the House. Not listed; no Household can move in. This lasts about
  a week from certification ([14](14-agent.md)).
- **Open.** Appraised and priced, nobody there. Listed on the market. The
  Agent's dawn is also an arrival dawn, so a well-priced House may be listed
  and let within the same dawn and never seen open on the Market. That is a
  Lease priced well, not a bug.
- **Held.** A Household lives there under a **Term**.

## How Households choose

Each dawn, every arriving Household ([06](06-residents-and-jobs.md)) picks
from the pool of **all open Leases on the server** that it can afford, that
have a bed for every member, and, if it has children, that are in a town with
a free School place. Choice is weighted by **value**:

```
value   = (quality / price) × desirability
quality = (4 + 2 × Grade) × m         (a Grade 3 house at Appeal 50 is worth 10)
m       = 0.75 + appeal / 200         ([14](14-agent.md))
price   = the owner's rent in marks per day
desirability = the town's Desirability, 0.5 to 2.0
```

A cheap Grade 1 house in a desirable town and a fairly priced Grade 4 house in
a middling town can have the same pull. The weighting is proportional, not
winner-take-all, so a slightly worse deal still fills, just more slowly.

**Affordability.** A Household's rent may not exceed `leases.affordabilityShare`
of its worker's Job income, **50%**; partners and children earn nothing. This is
not a check bolted onto the rent range: it is the anchor the rent range is
*derived* from ([04](04-inspector.md), [12](12-economy.md#anchors)), so the top
of a range is always payable by the best Job its Tier unlocks. What is still
possible, and still the owner's problem, is a Town full of Grade 5 houses and
Grade 1 workplaces: the range is set by the Tier, the income by what was
actually built. Housing and work have to grow together.

## Terms

A Household moving in signs a **Term** of `leases.termDays`, default **60**,
at the listed price. For the length of the Term the price cannot change and
the Household does not shop. When the Term ends, the same dawn:

1. The Lease's price becomes whatever the owner has queued (below).
2. The Household checks affordability at that price and looks at every open
   Lease on the server with a bed for every member. If some open Lease offers
   at least `leases.relocationImprovement` better value, **15%**, the Household
   moves. Otherwise it signs a new Term. A Household that moves town keeps its
   id, shape, and arrival day, and its Residents are new records with new
   Puppets in the new beds; a villager does not walk two thousand blocks.

There is no separate Desirability test. `value` already multiplies by
Desirability, so a cheaper Lease in a drearier town has already paid for that in
the comparison; testing it twice rejected almost every move that cleared the
bar and drove the relocation rate to zero. *Simulated.*

Terms are signed on different days in different towns, so on any given dawn
some share of the server's Households are renewing. That is the pressure that
keeps prices honest: an owner who raises rent to the maximum sees tenants
drift, at renewal, to the neighbor who did not. Owners can poach by offering
better value at the moment a tenant renews, which is fine; it is the game.

A Term ends early only when the Household leaves for reasons outside the
market: revoked Certification ([04](04-inspector.md)), seven days unemployed
([06](06-residents-and-jobs.md)), distress ([07](07-basic-needs.md)), death,
or `/town evict`.

## Changing the price

The owner can change a price at any time. On an open Lease it takes effect at
the next dawn. On a held Lease it is **queued** and takes effect at renewal;
the House screen shows both numbers. A price is always clamped to the current
range, so a fall in Appeal or Grade can lower a queued price and the owner is
told.

## Settlement

Each dawn, every held Lease settles:

1. The Household's worker's Job produced its income in marks
   ([06](06-residents-and-jobs.md)).
2. The rent, after the server's multipliers and levy, goes to the town's
   ledger and from there to the Treasury as whole currency items, diamonds by
   default. In goods mode it arrives as items from the Job's list instead.
   Farmers deliver food to the Granary in every mode. See [12](12-economy.md).
3. The remainder is the Household's own and disappears. It is not tracked and
   never becomes anything. There is no villager savings account.

Prices are entered and displayed in the currency item per week. The value
formula above is unit-free, so the market behaves the same under any peg.

## Market information

`/town market` lists the server's open Leases: town, Grade, Appeal, price, and
value relative to the median. Owners see what they are competing with.
Residents see nothing; they are records.

## What this produces

- A town with better houses can charge more and still fill; an appealing house
  earns a premium over a plain one of the same Grade.
- A town with better workplaces can support higher rents.
- A town that overprices empties out at renewal; a town that underprices
  leaves income on the table. The min keeps "free housing" from being a
  strategy.
- Nobody moves in the week a house is finished, and nobody moves out the week
  after. The market has the pace of a market, not a chat channel.
- Two owners near each other compete on value without any explicit mechanic.

## Open questions

- Should Desirability weight value multiplicatively, as above, or should
  Households first pick a town then a house? Leaning: multiplicative; simpler
  and it makes a great house in a small town viable.
- Should there be a listing fee or an eviction cost? Eviction mid-Term now
  breaks a contract; a small Desirability hit is the natural cost. Deferred
  until the market is observed in play.

## Changelog

- 2026-09-04: Initial draft.
- 2026-09-04: Settlement routed through the ledger and currency item.
- 2026-09-04: Awaiting-the-Agent state, Appeal in the value formula, Terms replace weekly relocation, queued prices.
- 2026-09-07: Households choose, sign, and hold Leases; beds and School places filter the pool.
- 2026-09-07: Consistency pass: Households throughout.
- 2026-09-07: Affordability restated as the anchor the rent range is derived from;
  the renewal rule drops the Desirability condition and the bar falls from 25% to
  15%. *Simulated.*
- 2026-09-08: The Agent's dawn is an arrival dawn.
- 2026-09-08: A Household that moves town.

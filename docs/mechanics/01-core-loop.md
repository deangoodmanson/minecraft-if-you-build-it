# 01 Core Loop

**Status:** Draft · **Owner:** Rob · **Last updated:** 2026-09-07

## The loop

```
  found a Town ─► build ─► mark Plots ─► request Inspection
       ▲                                        │
       │                              certified, with a rent range
       │                                        ▼
  Tier promotion ◄── Review ◄── Residents ◄── set a price, open the Lease
       │                ▲       work & pay rent        │
       │                │            │                 ▼
  bigger claim,     Reviewer     Treasury fills    keep Safety and
  new jobs,         visits       with currency     Provisions up
  higher rent caps
```

1. **Found.** Seal an area with a wall, fence, water, or terrain, then place
   a Charter inside it. It becomes the Town Hall and the sealed area becomes
   the Hamlet claim. See [02](02-towns-and-plots.md).
2. **Build.** Houses, workplaces, roads, lights, walls, farms. Ordinary play.
3. **Mark and request.** Put a Sign on a house or a workplace and request an
   inspection. See [03](03-structures.md) for what passes.
4. **Certify.** The Inspector visits, passes or fails the Structure with a
   written list of faults, grades it, and sets a rent range. See
   [04](04-inspector.md).
5. **Price and wait for the Agent.** The player sets the rent anywhere in
   the range. About a week after certification the Agent appraises the House,
   scales the top of the range by its Appeal, and the Lease opens. See
   [14](14-agent.md) and [05](05-leases-and-market.md).
6. **Households arrive.** Singles, couples, and families, depending on
   Desirability, on how each Lease compares with every other open Lease on
   the server, and on beds and School places. Each Household's worker takes
   a Job at a certified Workplace reachable by road. See
   [06](06-residents-and-jobs.md).
7. **Rent flows.** Each dawn, Residents pay rent into the Treasury, in the
   server's currency item by default and diamonds unless configured otherwise,
   and eat from the Granary. See [12](12-economy.md).
8. **Keep the basics.** Safety and Provisions are living scores. The player
   watches the Notice Board and fixes things. Nothing is automatic. See
   [07](07-basic-needs.md).
   **Spend on mines.** From Village on, the owner can open Ore Mines and pay
   Residents a wage in the currency item to dig for one product, an ore or a
   stone. Houses make money; mines spend it to make materials. See [13](13-mines.md).
9. **Review.** The Score is live: four dimensions every dawn. About once a
   month, and on request, the Reviewer visits, has the rating service
   describe and judge the town for beauty, and writes the Review with a note
   on every Section. See [08](08-reviewer-and-scoring.md).
10. **Promote.** Meet a Tier's requirements, including a road you can walk
    to spawn or a connected town, pass a Review, pay the charter fee. The
    claim may grow, new Jobs unlock, rent caps rise. See [09](09-charter-tiers.md).
    Standing against other towns is a layer on top. See [10](10-competition.md).

## Three officials

The player deals with three NPCs, and their responsibilities never overlap.

| | Inspector | Agent | Reviewer |
|---|---|---|---|
| Judges | One Structure at a time, objectively | One House, subjectively | The whole Town |
| When | On request, and random spot checks | A week after certification; monthly at most after | Monthly if the Town changed, and on a promotion request |
| How | Deterministic checklists, run locally | Renders via the rating service | Dimension scores locally every dawn; beauty described and judged via the rating service |
| Output | Certification, Grade, base rent range, faults | Appraisal: Appeal, rent maximum, one sentence | Review: scores, feedback, a Notebook of Sections, tier verdict, Standing |
| Affects | Whether a Lease or Workplace can operate | When a House can be let, and for how much | Desirability, Tier, Standing |

The Inspector is the gate on individual buildings. The Agent is the pace of
the housing market. The Reviewer is the gate on growth and the source of
competition. Fast and objective first; slow and subjective a week later.

## Principles

1. **Basics are deterministic, local, and the player's responsibility.** A
   house is a house because it passes a checklist, not because a model thinks
   so. Food and safety are met by the player or not met at all. The mod
   reports; it never repairs, feeds, or lights anything.
2. **Beauty is subjective, remote, and capped.** Only the beauty dimension
   leaves the server. It can never be more than a quarter of the Score, so a
   gamed model cannot carry a town, and a stable town does not swing on a noisy
   judgment.
3. **The player sets prices; the officials set limits.** The Inspector bounds
   the rent and the Agent stretches the top for a house people would want.
   The player picks the number. Residents shop, at the pace of a lease, not a
   chat message. That is the market.
4. **Growth is a curve of Tiers; competition is a differentiator.** A player
   who never looks at the leaderboard still has a full game. A player who does
   has bragging rights and a modest edge, never a runaway one.
5. **Residents are records; the world is the view.** A creeper cannot delete
   your economy. It can make your town unsafe, which is the consequence we want.
6. **Every judgment comes with a reason.** Failed inspections list faults.
   Reviews say what to fix. No black-box numbers.

## Out of scope for the mechanics docs

Rating service architecture, persistence, and the mod's threading model.
Those are ADRs and the Rating Service doc. The mechanics say *what* is judged
and *what* it affects, not how the request is made.

## Open questions

- ~~Should a Town have exactly one owner, or members with roles?~~ Decided in
  [02](02-towns-and-plots.md): one Founder, any number of Owners, any number
  of Members, with succession when the Founder goes quiet.
- ~~Does time advance while no member is online?~~ Decided in
  [12](12-economy.md): no. It protects towns from unattended decay and makes
  alternate-account farms cost their owner's time.

## Changelog

- 2026-09-04: Initial draft.
- 2026-09-04: Rent settles in the currency item; offline-time question closed.
- 2026-09-04: Ore Mines added to the loop.
- 2026-09-04: Ownership question closed.
- 2026-09-04: Founding starts with a Border.
- 2026-09-04: The Agent added as the third official; Lease opens after its first visit.
- 2026-09-07: Live Score; monthly Visits.
- 2026-09-07: Households arrive.
- 2026-09-07: Road link in the loop.
- 2026-09-07: Consistency pass: currency in the diagram; mines dig for a product.
- 2026-09-09: Promotion lets the claim grow; the Border grows it.

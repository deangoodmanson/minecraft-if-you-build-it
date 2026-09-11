# 10 Competition

**Status:** Draft · **Owner:** Rob · **Last updated:** 2026-09-07

Competition is a differentiator, not the driver. Tiers ([09](09-charter-tiers.md))
are the game; Standing is what separates two Cities. The everyday competition
is the lease market ([05](05-leases-and-market.md)), which needs no leaderboard
to work.

## Standing

Every town has a Standing within its Tier, an Elo-style rating starting at
1000. It moves on two inputs:

- **Pairwise beauty comparisons.** At each Visit the rating service compares
  the town's descriptions against **three** other towns of the same Tier
  nearest in Standing, asking only "which is more beautiful?"
  ([08](08-reviewer-and-scoring.md)). Each answer is an Elo game with K = 24.
  A town is compared only when it is visited, so an idle town's Standing
  drifts only as others overtake it.
- **Score.** Each Visit also plays one Elo game with the town's live Score
  against the Tier's median: win if above, lose if below. This keeps Standing
  from being beauty alone.

Visits are monthly, so a town plays about four games a Visit and a dozen a
Season. K = 24 is sized for that.

Promotion carries Standing to the new Tier's starting value of 1000, so a fresh
Town is not ranked against Cities and a promoted Village starts even.

Leaderboards are per Tier and show Standing, Score, and Residents.
`/town rank` shows them; the Town Hall banner shows the town's rank in its
Tier as a number of stripes.

## Seasons

A Season is **three calendar months** of real time, so every town gets
about three Visits in it. At the end:

1. Awards are given per Tier.
2. Standing regresses halfway toward 1000: `standing = 1000 + (standing − 1000) / 2`.
   Nobody starts from zero, and nobody coasts.
3. The Season's final leaderboard is archived and visible in `/town rank
   history`.

## Awards

Per Tier, per Season. Rewards are cosmetic first and economic a little.

| Award | Won by | Reward |
|---|---|---|
| Reviewer's Choice | Highest Standing | A unique banner pattern for the Charter; the town's name on the server map; +0.25 Desirability for the first week of the next Season |
| Best Kept | Highest mean Safety over the Season, minimum 60 days sampled | A bell variant that rings a distinct tone; +0.1 Desirability for a week |
| Well Travelled | Highest Roads dimension | Lantern recipe discount at the Town Hall for the Season |
| Boomtown | Most Residents gained | A prize chest from the server's award pool |

The Desirability bumps are the only economic effect, they are bounded, they
expire, and they never stack. A winning town gets a slightly faster start to
the next Season and nothing more.

## What competition must not do

- **Make the rich richer.** No reward scales with the winner's income.
- **Punish absence.** Standing regresses toward the middle, never below it,
  and an idle town keeps its Tier.
- **Replace Tiers.** Every award is available to every Tier's towns.
- **Reward gaming the model.** Pairwise comparison within Tier, the beauty
  cap, and half-weight Visits ([08](08-reviewer-and-scoring.md)) all apply.

## Deferred ideas

- **Tourism.** Residents of other towns visit the Reviewer's Choice on
  weekends and drop small gifts at its Town Hall. Charming, and a good way to
  make winning visible in the world. Needs cross-town pathing; after v1.
- **Market stalls.** A resident sells its job's goods to visiting players
  for the currency item, at the mark table's prices, with the proceeds going
  to the Treasury. The tunable, ledger-aware replacement for vanilla trades,
  which are off for Puppets ([06](06-residents-and-jobs.md)), and a reason
  to visit other towns.
- **Shared roads.** Two towns whose road links run through each other's
  Claims ([03](03-structures.md)) get a small joint Roads bonus for the
  Season. The link already exists; this would only reward it.
- **Rivalries.** Two owners can declare a rivalry, which pairs their towns in
  every pairwise comparison for the Season.

## Open questions

- Real-time or in-game seasons? Real time is legible to players and
  independent of uptime. In-game time is consistent with the rest of the
  mechanics. Leaning: real time, as above.
- Should a single-town server skip Standing entirely? Yes; with no peers the
  leaderboard is hidden and the Review omits pairwise results.

## Changelog

- 2026-09-04: Initial draft.
- 2026-09-04: Market stalls added to deferred ideas.
- 2026-09-07: Games played per Visit; Seasons lengthened to a quarter; Best Kept minimum in days.
- 2026-09-07: Shared roads restated on top of the road link.

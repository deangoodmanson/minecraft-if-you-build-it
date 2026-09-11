# 08 Reviewer and Scoring

**Status:** Draft · **Owner:** Rob · **Last updated:** 2026-09-07

The Reviewer judges the town as a whole. The town's **Score**, 0 to 100 across
five dimensions, is **live**: four dimensions are computed every dawn from
this document's rules, and the fifth, beauty, is whatever the Reviewer found
on the last **Visit**. A Visit is rare, thorough, and the only part that
leaves the server. It produces a **Review**: the written report, the beauty
judgment, a Tier verdict when one was requested, and Standing.

## The live Score

| Dimension | Weight | Computed from | Where defined |
|---|---|---|---|
| Safety | 20 | Mean Safety score over the last 7 days | [07](07-basic-needs.md) |
| Roads | 20 | Connectivity 40%, lit 30%, width 15%, continuity 15% | [03](03-structures.md) |
| Housing | 15 | Mean House Grade against Tier max 60%, **Houses let** 40% | [03](03-structures.md), [05](05-leases-and-market.md) |
| Work | 20 | Mean Workplace Grade 40%, workers employed 40%, job diversity 20% | [06](06-residents-and-jobs.md) |
| Beauty | 25 | The last Visit; 50 until the first | Below |

Each dimension is 0 to 100 and the Score is the weighted sum, recomputed at
dawn and shown on the Notice Board and the Town screen. The 25 weight on
beauty is *fixed*: it is the ceiling on how much a subjective, remote, and
potentially gamed judgment can move a town. Provisions is not a dimension.
Food is a gate, not a merit.

Because the Score is live, Desirability ([06](06-residents-and-jobs.md)) and
Tier eligibility ([09](09-charter-tiers.md)) never wait for the Reviewer. A
player who fixes the roads sees the number move the next dawn.

## When the Reviewer visits

- **Every `review.intervalDays`**, default **30** and never below 14, on a
  random day in that window, if the town's change hash moved since the last
  Visit. An untouched town is never re-visited and never costs a rating call.
  The change hash is taken over the Claim's own columns, not the wider box
  the dawn reads, so wilderness beyond the Border never counts as a change.
  A freshly built town does change on its own for a few dozen dawns, as the
  grass under its new walls dies, so its first two Visits can come close
  together through no fault of the player's.
- **On request**, within a day, when the owner applies for promotion
  ([09](09-charter-tiers.md)). A promotion Visit is a full Visit and resets
  the interval.
- Without the rating service the Reviewer visits on the same schedule, holds
  beauty where it is, marks the Review *partial*, and the game is complete.

A month is deliberate. A real town is not reviewed weekly, the rarity is what
pays for the thoroughness below, and a random day in a month is nothing a
player can stage for.

The Reviewer appears at the Town Hall, walks the roads for a minute, and posts
the Review. As with the Inspector, the walk is theater; the judgment was made
on a dawn snapshot, and the service had the days before the Visit to do it.

## How a Visit sees the town

Beauty is judged in two steps, **describe** then **judge**, so that the whole
of a City can be seen and every judgment can point at a place.

1. **Sections.** The Claim is cut into a grid of **Sections**, 64 by 64
   columns aligned to the Town Hall: the Section the Town Hall stands in has
   its corner at the Town Hall's column, and every other Section is counted
   from there. Empty Sections, with no Structure and no road, are skipped. A
   Hamlet is two or three Sections; a City is about two dozen. Each Section
   carries a hash of its own blocks that moves only when a block inside it
   changes.
2. **Describe.** Each Section is rendered from one fixed angle and described
   by a small model in a **fixed, factual form**: materials, roof forms,
   heights, lighting, road condition, open ground, and notable features. No
   adjectives of merit; the describer reports, it does not rate. Descriptions
   are cached by the Section's own block hash, so a town that changed one
   district re-describes one Section. The town sends its whole grid every
   time and the service skips what it already holds.
3. **Whole-town pass.** An overhead and an eye-level shot down the longest
   road are described the same way, for what Sections cannot show: skyline,
   layout, whether you can tell where the center is. The longest road is,
   for now, the road block farthest from the Town Hall as the crow flies.
4. **Judge.** A larger model reads all the descriptions, text only, in
   compass order around the Town Hall from the north, against a
   **fixed rubric**, each criterion 0 to 20: palette coherence, roofline and
   silhouette variety, detailing and depth, landscaping and lighting, and
   layout legibility. It writes one paragraph of feedback naming the weakest
   criterion and one concrete suggestion, and a one-line note per Section.
5. **Standing.** The judge also runs pairwise comparisons against a few towns
   of the same Tier from the whole-town descriptions and notes
   ([10](10-competition.md)).

The beauty dimension takes each Visit at **half weight** against the standing
value, so one odd judgment moves a town at most halfway and a real improvement
lands in two Visits. The first Visit is taken whole; a partial Visit, one the
service did not answer in time, does not count as the first.

The town submits its Sections `rating.leadDays` before the Visit, default 5,
and asks once each dawn whether the answer is back. A judgment that comes
back is accepted even if the town changed while it was away: the Review
records the change hash it judged, and the next Visit sees the rest.

## The written Review

Delivered as a book to the owner and summarized on the Notice Board:

- The five-row dimension table as of the Visit, with the change since the last
  Visit.
- The three lowest-scoring measurable items, in words: "Roads: 3 of 11
  structures not connected to the center", "Work: 4 workers unemployed". Where a
  town's open Leases outnumber its free Jobs the Work line says so instead —
  **"Work: 6 Houses open, 0 Jobs free"** — because that town is short of
  Workplaces and not of Houses, and a Household with nowhere to work does not
  arrive at all ([06](06-residents-and-jobs.md)). *Simulated.*
- The beauty paragraph from the judge, verbatim.
- The **Notebook**: one line per Section, placed on the overhead map by
  compass direction from the Town Hall. "North-east: a row of six identical
  cobblestone boxes with flat roofs, unlit path." The judge writes the
  Notebook afresh at every Visit over every description, so an unchanged
  Section's line may be reworded between Visits, and the judge's cost is paid
  in full each Visit however few Sections changed; only the descriptions are
  cached. This is where a player
  learns what to fix and where.
- Tier verdict, if requested: pass, or the unmet requirements.

## What the Score affects

- **Desirability**, at 40% weight, from the live Score ([06](06-residents-and-jobs.md)).
- **Tier eligibility**, as a minimum live Score per Tier, confirmed by a
  promotion Visit ([09](09-charter-tiers.md)).
- **Standing**, at each Visit, alongside pairwise results ([10](10-competition.md)).

## Anti-gaming, in one place

- Beauty is capped at a quarter of the Score and each Visit counts half.
- Visits land on a random day in a month, so staging for the camera is a
  month-long job.
- Four of five dimensions are deterministic and read this document.
- The describer sees only renders the service made from block data; no sign
  text, name, or book ever reaches a model. The judge sees only the
  describer's text.
- The describer's form has no room for praise, so the judge grades the town,
  not the prose.
- Pairwise comparison is within Tier only, order-swapped, and worth little by
  design.
- Rubric and describer form are server-side and can be revised without a mod
  update.

## Open questions

- Should Reviews cost anything to request? A free request is bounded by the
  promotion requirements and the fee, so leaning no.
- Should the rubric include "fit with terrain"? The describer's form can
  report cut-and-fill and exposed stone cheaply, which makes this easier than
  it was with images alone.
- Should the Housing dimension use mean Appeal ([14](14-agent.md))? Deferred
  until both exist.

## Changelog

- 2026-09-04: Initial draft.
- 2026-09-04: Town beauty distinguished from the Agent's per-House Appeal.
- 2026-09-07: Score made live; Visits monthly; describe-then-judge pipeline with Sections and the Notebook; half-weight smoothing replaces the EMA.
- 2026-09-07: Housing counts beds filled; Work counts workers.
- 2026-09-07: Housing counts **Houses let**, not beds filled. A Household takes a
  whole House whatever its size, so beds filled capped the dimension near 73 in a
  fully let town and rewarded building one-bed sheds. *Simulated.*
- 2026-09-07: Consistency pass: workers in the example.
- 2026-09-07: The Work line names Houses open against Jobs free when Jobs are the
  binding constraint. *Simulated.* (docs/sim/findings.md F15)
- 2026-09-10: Sections counted from the Town Hall's own Section, each with a hash
  of its blocks; the whole grid sent and the service skipping what it holds;
  compass order for the judge; the longest road as the farthest road block;
  a partial Visit is not the first; the lead days and the accepted stale
  judgment. From the M4 rules, mod and service notes.
- 2026-09-10: The change hash is over the Claim; a fresh town churns for a while;
  the Notebook is judge output each Visit. (docs/m4/integration-notes.md,
  corrections 1 and 3)

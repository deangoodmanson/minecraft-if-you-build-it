# 07 Basic Needs

**Status:** Draft · **Owner:** Rob · **Last updated:** 2026-09-07

Three needs must be met for a town to function: **Safety**, **Provisions**, and
**Shelter**. Each is a living score from 0 to 100 with a yellow and a red
threshold. The mod measures and reports. The player keeps them up. Nothing
here is automated on the player's behalf, by design ([01](01-core-loop.md)).

| Need | Green | Yellow | Red | Yellow effect | Red effect |
|---|---|---|---|---|---|
| Safety | 70+ | 40–69 | under 40 | Arrivals halved | No arrivals; 10% of Residents leave each dawn |
| Provisions | 7+ days | 2–6 days | 0 days | Arrivals halved | No arrivals; hunger clock runs |
| Shelter | 100 | 90–99 | under 90 | Arrivals halved | No arrivals |

## Safety

Recomputed every in-game hour from a copy of the Claim's chunk sections.

```
safety = 100
       − 30 × (share of surface blocks within 16 of a Structure that are spawnable at night)
       − 20 × (share of road blocks with light under 8)
       − 10 × (hostile mobs currently inside the Claim, capped at 1.0 per 10 mobs)
       − 15 while the Border is breached ([02](02-towns-and-plots.md))
       − incidents
```

**Incidents** are events, not states, and they decay:

| Event | Penalty | Decays over |
|---|---|---|
| Hostile mob within 8 blocks of a Puppet, noted at most once an hour | 3 | 1 day |
| Puppet killed by a hostile mob | 15 | 3 days |
| Explosion inside the Claim that damaged something | 10 | 3 days |

A Puppet killed by a hostile mob also removes its Household
([06](06-residents-and-jobs.md)). Walls, doors, and light are the player's
tools; the mod does not care which is used, only whether mobs can reach
people.

Residents who leave under red Safety go from the least-lit House first, the
one whose entry door is darkest, so the Notice Board can name the problem.

## Provisions

The Granary ([02](02-towns-and-plots.md)) holds food. Each adult Resident
eats **4 hunger points** per day at dawn and each child **2**, drawn from the
Granary, lowest-value items first. The Provisions score is **days of reserve**: hunger points in
stock divided by daily consumption.

**Any edible item counts at its vanilla nutrition value.** Raw or cooked,
farmed or foraged, from any mod: if the item has a food component, the
Granary accepts it, and the number is the one the item's tooltip implies. A
raw potato is 1, bread is 5, a steak is 8, a golden carrot is 6. Items whose
effects are harmful in vanilla, such as rotten flesh or pufferfish, still
count at their nutrition value; effects are never applied, because nobody
actually eats. Cake counts only as the item, not once placed. Saturation is
ignored.

When the Granary cannot feed a Resident, that Resident's `hungryDays` counts
up. At 3 the Resident's Household leaves. Households are fed in order of
arrival, so an underfed town loses its newest people first.

Farmers deliver rent as food to the Granary. Design target: one Grade 3 Farmer
paying half its income feeds about seven Residents. A town that wants to be
self-sufficient needs roughly one Farmer per seven Residents, or the owner
stocks the Granary by hand.

## Shelter

The share of Residents whose Lease is certified and **not under notice**
([04](04-inspector.md)). Shelter is mostly enforced by the Inspector; it
appears here so the Notice Board shows one place where all three needs live.
A town with several houses under notice sees Shelter drop before anything is
revoked, which is the warning.

## Distress

If any need is red for **7 consecutive days** the town is **in distress**: rent
maximums fall to the Hamlet column and Tier benefits are suspended until every
need is back to at least yellow ([09](09-charter-tiers.md)). Tiers are never
lost, but neglect is not free.

## Monitoring

The whole point of this document is that the player is watching.

- **`/town status`** shows all three scores with their thresholds and the
  single largest penalty on each, in words and naming the block: "Safety 62:
  spawnable ground near 210, 64, -90". Landmarks, "north of the mill", arrive
  with the Reviewer's Sections. The `[Notice]` sign carries the summary its
  four lines allow.
- **Notices** from spot checks and settlement failures appear in the same place
  and in chat to online members.
- **Payroll** is not a need, but it is watched in the same place: the Town
  screen shows wages against rent, and an unpaid dawn posts a notice
  ([13](13-mines.md)).
- **Bell.** If a bell is within 8 blocks of the Town Hall, it rings at dawn
  whenever a need crosses into red. Optional and satisfying.
- **No repair, no feeding, no lighting** by the mod, ever. A town that is
  not maintained empties out. That is the mechanic working.

## Open questions

- Is a 10% per-dawn exodus under red Safety too gentle for a town that has
  been overrun? A mob-killed Puppet already removes a Resident, so it may be
  enough. Playtest.

## Changelog

- 2026-09-04: Initial draft.
- 2026-09-04: Payroll noted under monitoring.
- 2026-09-04: Border breach penalty added to Safety.
- 2026-09-07: Granary accepts any edible item at vanilla nutrition; question closed.
- 2026-09-07: Children eat half; hunger takes the Household.
- 2026-09-07: Consistency pass: a killed Puppet removes its Household.
- 2026-09-08: Incidents as detected; the least-lit House; the penalty names a block; the sign carries a summary.

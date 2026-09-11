# 14 Agent and Appraisals

**Status:** Draft · **Owner:** Rob · **Last updated:** 2026-09-07

The Agent appraises Houses. The Inspector says whether a House is a House and
sets the base rent range; the Agent says how much people would *want* to live
in it and scales the top of that range. The Agent is slow, subjective, and
remote, and the market waits for it: no House takes a Household until the
Agent has been.

## Appeal

Every certified House has an **Appeal** from 0 to 100, neutral at 50 until
the first Appraisal. Appeal sets a multiplier:

```
m = 0.75 + appeal / 200          (0.75 at 0, 1.00 at 50, 1.25 at 100)
```

- The **maximum** of the rent range is `m ×` the Inspector's maximum
  ([04](04-inspector.md)). The minimum is untouched; it exists to stop
  free-housing hoarding and has nothing to do with taste.
- The **quality** term in the value formula is `m ×` the Grade-based quality
  ([05](05-leases-and-market.md)), so Residents actually prefer an appealing
  House at the same price, and an owner who charges the full premium fills at
  the same rate as before.

Appeal is set by the rating service ([06](../06-rating-service.md)) from two
exterior renders of the House against a fixed rubric: facade composition,
materials and palette, roof and silhouette, detailing, grounds and lighting.
The renders are three-quarter views from the entry door's side and from the
opposite corner, of the House's building box grown six blocks on every side
and four below; the box is taken from the House's own rooms, doors and beds,
one block down and four up, so a roof peaking more than four blocks above
the ceiling is clipped. The advice sentence is a judgment and is meant to
be; the no-merit rule binds the describer, not the Agent.
The first Appraisal is taken whole; every later one is averaged half-and-half
with the standing Appeal, so one odd judgment moves a House at most halfway.
Without the service the Agent still visits on schedule and posts Appeal 50 with
no feedback, and the game is complete. With a service that has not answered by
the booked dawn, the Agent waits rather than spending the booking, for at most
`rating.leadDays` more dawns, and then posts the neutral Appeal as if there
were no service. An answer that judged blocks the House no longer has is
treated the same way.

## The first visit

1. The Inspector certifies a House ([04](04-inspector.md)).
2. The Agent is **booked** for `agent.arrivalDays` later, default **7**. The
   House is *awaiting the Agent*: the owner may set a price, but the House is
   not listed and no Household can move in. Puppets do not take the beds.
3. On the booked dawn the Agent walks from the Town Hall to the entry door,
   looks at the House for a moment, and posts the **Appraisal**: the Appeal,
   the new rent maximum, and one sentence of advice ("The bay window sells it;
   the cobblestone side wall drags it down."). The walk is theater; the
   judgment came back from the service before dawn. The House is submitted
   `rating.leadDays` before the booked dawn, and the judgment is used only
   if the House's blocks have not changed since it was sent: the Agent
   prices the House as it stands, so an owner who rebuilds after the
   submission gets a neutral Appeal on the booked dawn and a fresh booking
   on request.
4. If the owner set a price, the House lists that dawn, clamped to the new
   range. Otherwise it lists when they do.

A House re-certified after a revocation is booked again like a new one. A
Grade change from a spot check does **not** book the Agent; Appeal is about
taste, not the checklist.

## Later visits

Appeal is frozen between visits, whatever the player builds. A House may be
re-appraised no sooner than `agent.reappraisalDays` after its last Appraisal,
default **30** and never configurable below 30. That is deliberate: a house
does not go on the market and change value the same week, and the wait is
what keeps the service bill small.

A visit is booked, again `agent.arrivalDays` out, when either:

- the owner **requests** one from the House sign, once the interval has
  passed; or
- a vacant House is **relisted** and both the interval has passed and the
  House's blocks changed since the last Appraisal. A relisted House whose
  Appeal is still current lists immediately.

A held House stays held through a visit; the current Lease keeps its price and
the new maximum applies at renewal ([05](05-leases-and-market.md)).

## Cost

An Appraisal is two renders and a short structured answer on the small
model, about the cost of describing one Section of a town
([06](../06-rating-service.md)). Because a House is appraised at most once a month, and only
when changed, the bill follows lease turnover rather than building activity: a
City with 100 Houses on 60-day terms books at most a couple of visits a day
and usually far fewer. Renders and results are cached by the House's block
hash, so a House that reverts a change is not re-rated.

## Anti-gaming

- The multiplier is bounded at 0.75 to 1.25, and later visits move Appeal at
  most halfway, so a model's fondness for lanterns is worth a few percent.
- No sign text or names reach the model; the render is produced from block
  data by the service, never from a player screenshot.
- The rubric is server-side and can be revised without a mod release.
- Only Houses are appraised. Workplace and Ore Mine attraction stay
  deterministic. Extending Appeal to them is a later idea, not a plan.

## Presentation

A villager puppet in a distinct outfit, holding a map, named "Agent". The
House screen shows the booked day ("Agent due in 4 days"), the Appeal, the
advice sentence, and a **Request appraisal** button that is disabled with the
days remaining until it can be used ([11](11-interface.md)).

## Open questions

- Should the Reviewer's Housing dimension use mean Appeal as an input? It
  ties the two together, but beauty already counts once; deferred until both
  exist.
- Should an interior render be added once the renderer can place a camera
  inside? It would let the rubric reward furnishing beyond the checklist.

## Changelog

- 2026-09-04: Initial draft.
- 2026-09-07: Consistency pass: Households.
- 2026-09-10: The two renders and the export box, the advice as a judgment, the
  lead days, and a judgment used only on an unchanged House. From the M4
  mod and service notes.
- 2026-09-10: A late Appraisal waits up to the lead days before going neutral.
  (docs/m4/integration-notes.md, seam 6)

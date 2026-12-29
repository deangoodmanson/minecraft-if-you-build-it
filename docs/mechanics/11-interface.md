# 11 Interface

**Status:** Draft · **Owner:** Rob · **Last updated:** 2026-12-29

How players see and touch the mechanics. Every surface here reaches vanilla
Java clients and Bedrock clients through Geyser, per
[ADR-0003](../adr/0003-server-driven-ui-for-java-and-bedrock.md). Nothing in
this document requires a client mod or a resource pack.

## Surfaces

| Surface | Used for | Reaches Bedrock |
|---|---|---|
| Dialog | Every interactive screen | Yes, translated to a native form |
| Inventory menu | Item-shaped browsing; fallback for a dialog that will not translate | Yes |
| Scoreboard sidebar | Live Safety, Provisions, Shelter, residents against cap | Yes |
| Boss bar | Countdown to an Inspector, Agent, or Reviewer arrival | Yes |
| Action bar, title | One-line notices: "Rent delivered: 2 diamonds", and a Need's level word with its largest penalty once on the crossing into yellow or red, silent on the way back up; the town name on entering a Claim | Yes |
| Map in an item frame | Reviewer renders, rubric chart, and the Notebook on the overhead, on the Notice Board | Yes |
| Written book | Durable copy of every report: the Inspector hands one to the requester at dawn ([04](04-inspector.md)), and anyone with access can take another from the Report screen. Titles are at most 32 characters, vanilla's limit | Yes, read-only |
| Sign | Marking Plots, Treasury, Granary, Notice Board | Yes |
| Chat | Plain-text notices to online members | Yes, no click or hover |

## Screens

Every screen is reachable two ways: a command, and an in-world interaction.
Bedrock players on touch controls should rarely need to type.

| Screen | Opens from | Contents |
|---|---|---|
| **Town** | `/town`, or use the Town Hall | Border status, sealed with area against the cap or open at a position; Needs with thresholds and the largest penalty on each; the road link and Travel; households and residents; School places free and **Jobs free**; open and held Leases; the ballfield, if the town has marked one: how many Visitors are there, or why it is closed; active notices; the live Score with its five dimensions and next Visit; latest Review summary; buttons to every other screen |
| **Plot** | Use a `[House]`, `[Work]`, or `[School]` sign | Certification status and Grade, last report, faults with positions; **Request inspection** button; for a Workplace, the Job, the building grade and the work-area grade with the Grade as the lower, capacity and workers, the work area in words, and the income or the Wage with a **Set the wage** button that opens the wage slider; for a House, the Agent's status ("Agent due in 4 days", or the Appeal and advice line), a body line with the days until an appraisal can be requested and a **Request appraisal** button that appears only once it can, since a dialog has no disabled button, the **rent slider** clamped to the range, and the current Household with its Term end and any queued price |
| **Market** | `/town market`, or from Town | All **open** Leases on the server: town, Grade, Appeal, price, and value against the median value, where value is [05](05-leases-and-market.md)'s quality over price times Desirability; sorted by value, eight rows a page with Next and Previous. A server whose every House is let shows an empty Market, which is itself information. Read-only; it is for pricing decisions |
| **Report** | Delivered on inspection or review; reopen from Plot or Town | The Inspector's or Reviewer's report as in [04](04-inspector.md) and [08](08-reviewer-and-scoring.md), with **Re-request** or **Apply for promotion** where applicable |
| **Promotion** | `/town promote`, or from Town | The next Tier's requirements, each marked met or unmet in words, including the road link ("Reaches spawn, 1,240 blocks, 62% lit" or "No road link; road ends at 812, 64, -240"), and the fee; **Apply** only when the deterministic ones pass |
| **Rank** | `/town rank`, or use the Charter banner | The Tier leaderboard: Standing, Score, residents; this Season's awards so far; **History** |
| **Mine** | Use a `[Mine]` sign | Product, depth line against its best level, the survey's two numbers — the product's share of the **rock** here and how many blocks of rock the field holds, in worker-days at the current staffing — the rock remaining as a share, Grade, workers and capacity, Output and Supplies levels; the **wage slider** clamped to this product's wage range; halted and why, if it is |
| **School** | Use a `[School]` sign | Grade, Teachers on staff and capacity, places filled by children; the **wage slider** clamped to the wage range |
| **Members** | From Town, Owners and Founder | Every member with their role; invite; remove; promote to Owner or demote, Founder only; transfer Founder, Founder only |

Confirmations use a two-button dialog. Destructive actions, such as evicting a
Household or dissolving the town, name the consequence in the body text.

**Three rules for every dialog**, from the M0 spike
([docs/m0/dialogs.md](../m0/dialogs.md)), because Geyser translates
everything except three things: button tooltips, item bodies, and a slider's
inline label are dropped on Bedrock, and a dialog with an input *and* several
buttons is folded into a form with a dropdown of the buttons.

1. A dialog with an input gets **one action plus cancel**, never a row of
   buttons.
2. Nothing load-bearing lives in a tooltip or an item body. The Market row's
   Grade and value against the median are in the row's label.
3. A slider's units and current reading are in the **body text**, not its
   label.

With those, no screen needs the inventory-menu fallback; it stays as the
escape hatch [ADR-0003](../adr/0003-server-driven-ui-for-java-and-bedrock.md)
describes.

## The rent slider

The single most important control. It is a dialog number range whose minimum
is the Inspector's and whose maximum is the Inspector's scaled by Appeal
([14](14-agent.md)), with the current price preselected and the Lease's
Household and its worker's income shown beside it, so an owner can see the
50% affordability line before pushing past it. On a held Lease the slider sets
the queued price and the body says when it applies. On Bedrock this is a
native slider with the same bounds and step, confirmed by the spike.
Setting a price outside the range is impossible by construction. The slider
reads in the currency item per week, diamonds by default, never in marks
([12](12-economy.md)). The slider's own number counts **hundredths of a
currency item per week**, whole steps of one, because a vanilla slider
renders and submits a fractional value as a raw float and whole marks are the
one thing never shown; the body text spells the same price out in words,
since the slider's label does not reach Bedrock. The dialog has one **Set**
action and a cancel. The Mine and School screens' wage slider, and any future
"available in N days" control, follow the same shapes.

The **wage slider** on the Mine and School screens is the same control with
the Inspector's wage range for *this product* ([15](15-mine-yields.md)) and the
Workplace's own attraction shown beside it. It also shows **the best
competing attraction in the town** — the highest a Resident could get from any
other Workplace with a free place — the way the rent slider shows the
affordability line, because the bottom of a legal wage range hires nobody while
a better Job is open. An owner who sets a wage under that line is told, in the
body text, that no Resident will take the job. *Simulated.*

## Live status

The sidebar is sent per player, not as a server scoreboard, so two members in
two towns see two sidebars. It is on by default for members inside their
Claim and shows four lines: Safety, Provisions, Shelter, Residents. Colors
follow the thresholds in [07](07-basic-needs.md), and the level word, green,
yellow, or red, is in the line text as well, because Bedrock renders a
sidebar in one colour. Members can hide it with
`/town hud off`. Outside the Claim it is not shown.

## Entering a Claim

Crossing into a Claim shows a **title** with the town's name and a subtitle
with its Tier, "Rivermouth" over "Village", in the base colour of the
town's banner. Geyser maps that colour to the nearest legacy colour code, so
two towns with similar banners share a title colour on Bedrock; the name is
the identifier, the colour a hint. Leaving shows "Leaving Rivermouth" on the action bar, which
is quieter. Both are vanilla title packets, which Geyser translates to
Bedrock titles as they are. The check runs only when a player's block
column changes, against the Claim's bounding box and then its column
bitset, so it costs nothing measurable. A title is not repeated for the
same town within 10 seconds, so walking along a border does not flicker,
and stepping straight from one Claim into a neighbor's shows the new name.
Players can turn it off with `/town titles off`; servers with
`titles.enabled` off show nothing.

## Images

The rating service's renders come back as images; the mod writes them into
filled maps. The Notice Board is any block with a `[Notice]` sign; item frames
within 3 blocks of it are populated with the latest overhead render with
the Notebook's lines pinned by compass direction, the eye-level render, and a
rubric bar chart, in that order, nearest frame first; fewer frames hold
fewer maps. Owners also receive the overhead as a map item with the Review
book. *Implementation note: the bar chart is not drawn as of M4; the two
renders are.*

## What is deliberately not here

- Clickable chat. Bedrock cannot click it.
- Floating text signage. Display entities do not translate reliably.
- Any screen that exists only on one platform. If a dialog fails on Bedrock it
  becomes an inventory menu for everyone.

## Open questions

- Should the Market allow opening a lease's town on the map, or is it strictly
  a pricing table? Leaning: table only in v1.
- Does the sidebar crowd out other mods' scoreboards? Many servers have one.
  Consider an action-bar mode as the alternative.

## Changelog

- 2026-09-04: Initial draft.
- 2026-09-04: Prices display in the currency item per week.
- 2026-09-04: Mine screen and wage slider added.
- 2026-09-04: Members screen shows roles.
- 2026-09-04: Border status on the Town screen.
- 2026-09-04: Agent status, request appraisal, Term and queued price on the House screen; slider maximum scaled by Appeal.
- 2026-09-07: Live Score on the Town screen; Notebook on the overhead map.
- 2026-09-07: The wage slider shows the best competing attraction in the town, and
  the Mine screen shows both densities. *Simulated.*
- 2026-09-07: School screen; households on the Town and House screens.
- 2026-09-07: Road link on the Promotion and Town screens.
- 2026-09-07: Mine screen shows the survey and the field.
- 2026-09-07: Consistency pass: Agent on the boss bar; Households; wage slider on Schools.
- 2026-09-07: Town name title on entering a Claim.
- 2026-09-07: "Jobs free" on the Town screen beside School places, because Jobs and
  not beds cap a town; the Mine screen shows the rock the field holds in
  worker-days instead of two densities. *Simulated.* (docs/sim/findings.md F14, F15)
- 2026-09-07: Dialog composition rules and the rent slider's Bedrock shape from the M0 spike.
- 2026-09-07: Rent slider in hundredths, appraisal availability as a body line, who gets the report book, the per-player sidebar, and Geyser's colour mapping, from the M1a screens work.
- 2026-09-07: Market shows open Leases only; book titles capped at 32.
- 2026-09-08: Workplace Plot screen, the Market's sort and paging, and Need crossings on the action bar, from M1b.
- 2026-09-10: Maps fill the nearest frames first; the bar chart is not drawn yet.
  The Review book and screen carry the Notebook and the House screen the
  advice line, from the M4 mod half.
- 2026-09-10: The House screen's neutral line says no advice came back and
  leaves the reason out, since a late or stale answer reads the same as no
  service. (docs/m4/integration-notes.md, correction 5)
- 2026-12-29: The ballfield's line on the Town screen.

# Ballfield and Tourism

**Status:** Phase 1 built, first playtest in a Java client under way; the rest proposed · **Requested by:** Dean · **Last updated:** 2026-12-29

Working document. It is not in the mechanics index because
`docs/mechanics/` describes the game's actual rules, and this is not one yet.

## Request

Add a "tourism" factor to the game through a simple baseball diamond with
wooden bleachers and a wooden snack stand.

Requirements from Dean:

- **R1.** No fence around the field. The backstop (R8) is the one exception.
- **R2.** Grass infield and grass outfield.
- **R3.** Wooden bleachers.
- **R4.** A wooden snack stand.
- **R5.** Farm fields along the edge of the field.
- **R6.** It evokes the field as seen in the movie *Field of Dreams*, not the
  present-day tourist site.
- **R7.** It is an original design. No existing Minecraft model of the field is
  copied, imported, or used as a building reference.
- **R8.** A metal backstop behind home plate.
- **R9.** Villagers are visible on the field.
- **R10.** The farm crop is sugar cane.
- **R11.** Half scale to start.

Everything below is a proposal unless it cites one of these.

## Goal

I built it, and they came.

The rewards, in order of importance, as agreed with Dean:

1. **The crowd.** Villagers visibly come to the field, and a better field draws
   more of them.
2. **Appeal.** The town becomes slightly more attractive to new residents.
3. **Income.** The snack stand earns a little money.

Each reward is its own phase, in that order. If a later one is dropped, the
earlier ones still stand on their own.

## What exists today

Checked on 2026-12-29 at commit `272755b`:

- Before this work, the repository had no baseball field, bleachers, snack
  stand, or attraction of any kind.
- Tourism exists only as a deferred idea in
  [10 Competition](../mechanics/10-competition.md): residents of other towns
  visit an award winner and leave gifts. It waits on villagers walking between
  towns. This proposal does not need that.
- Market stalls, also deferred there, overlap with the snack stand.

## Phase 1: the field and its villagers

Two steps, and Phase 1 is not done until both are:

- **1a, the field. Built.** A template named `ballfield`, placed with the existing
  operator command `/ifybi debug stamp ballfield`. No game rules change.
- **1b, the villagers. Built.** An `[Attraction]` sign marks the field as part of a
  town, and Visitors appear on it (R9). This is new mod behaviour.

To see it, stand on flat, open ground and run the command as an operator. The
field appears to the south and east, level with the ground you stood on: its own
grass replaces that ground. `tools/templates/make-ballfield.py` writes the template; change
that script and rerun it, never the `.snbt`. It also writes `site/ballfield.js`,
the same field for the player guide, so the two cannot differ.

![The field in Minecraft, from behind home plate, with players in position and two people on the bleachers](images/ballfield-game.jpg)

Taken in Minecraft in the first playtest, before its fixes. The catcher has drifted
up to home plate, which no longer happens.

![The snack stand with its pitched roof and awning, the backstop, home plate, and the end of the bleachers](images/ballfield-stand.jpg)

The picture of the stand, and the plan below, come from the player guide's 3D model,
which is built from the same data as the template. They are not taken in Minecraft, where
the textures, light, and villagers look different.

### Size

About half scale: 51 × 51 blocks, 2,601 columns. A Hamlet Claim allows 6,400.

| Measure | Real field | Here |
|---|---|---|
| Between bases | 90 ft, about 27 m | 14 blocks |
| Home plate to mound | 60.5 ft, about 18 m | 8 to 9 blocks |
| Home plate to outfield edge | Varies by park | 36 blocks |

### Layout

`x` runs east and `z` runs south from the template's north-west corner. The
batter faces north-east.

```
 z=0   +---------------------------------------------+
       | crops  crops  crops  crops  crops  crops    |
       |  .  .  .  .   .  .   crops  crops  crops    |
       |                   .  .   crops  crops       |
       |     outfield grass      .    crops          |
       |                           .    crops        |
 z=26  |      3B ------- 2B          .   crops       |
       |      |          |            .  crops       |
       |      |   mound  |             . crops       |
       |      |          |             . crops       |
 z=40  |      HP ------- 1B            . crops       |
       |     L backstop                              |
       | [stand]   [ bleachers ]                     |
 z=50  +---------------------------------------------+
       x=0   x=10       x=24           x=46      x=50
```

![The field from straight above](images/ballfield-plan.jpg)

| Part | Position | Material |
|---|---|---|
| Home plate | 10, 40 | White carpet on a 3 × 3 patch of coarse dirt |
| First base | 24, 40 | White carpet |
| Second base | 24, 26 | White carpet |
| Third base | 10, 26 | White carpet |
| Mound | Centred on 16, 34 | Coarse dirt, 3 × 3, with a white carpet for the rubber |
| Base paths | Between the bases, 1 wide | Coarse dirt |
| Infield, outfield | Everywhere else in play | Grass blocks |
| Backstop | An L behind home plate: x 7 for z 38 to 43, and z 43 for x 7 to 12; 4 high | Iron bars |
| Bleachers | x 14 to 24, z 44 to 46 | Oak stairs, three rising rows |
| Snack stand | x 1 to 7, z 45 to 49; counter to the north, door to the east | Oak planks and logs, a pitched spruce roof 3 blocks high, a red and cream striped wooden awning over the counter, a "Snacks" sign |
| Light poles | (4, 8), (4, 22), (28, 46), (42, 46), (24, 3), (47, 26); 5 high | Oak log with a lantern on top |
| Crops | Fair ground beyond 36 blocks from home plate | Sugar cane, see below |

### Rules the design has to respect

| Constraint | Source | Consequence |
|---|---|---|
| `dirt_path` and gravel are road blocks | `roads.palette` | Base paths use coarse dirt, so the diamond is never read as road. Grass also spreads onto plain dirt, but not coarse dirt. |
| A town must be sealed by a Border | [02](../mechanics/02-towns-and-plots.md) | The field stays unfenced (R1). The town's Border goes beyond the crops: water two deep, a two-block rise, or a fence or wall out of the field's way. |
| Crops do not seal a Border | [02](../mechanics/02-towns-and-plots.md) | The crop edge is scenery, not a boundary. |
| A Farmer's yard must be sealed and touch its barn | [03](../mechanics/03-structures.md) | Phase 1 crops are decorative and employ nobody. A working Farm can sit nearby with its own yard. |
| Barrels, smokers, and cauldrons are villager workstations | [03](../mechanics/03-structures.md) | None are used in the snack stand, or the town's villagers would claim them. It has a chest and a crafting table. |
| Iron bars count as a Border barrier | [02](../mechanics/02-towns-and-plots.md) | The backstop is open at both ends, so it seals nothing. A test confirms the field stays inside the Claim. |
| Dark ground within 16 blocks of a Structure lowers Safety | [07](../mechanics/07-basic-needs.md) | See Lighting. |

### Lighting

Safety counts ground as dark when its block light is under 8. A lantern gives
15 and loses one per block, so a lantern on a pole lights only a few blocks
around its foot. Six poles suit the look but cannot light a 51 × 51 field.

Lighting all of it would take a grid of lamps across the outfield. Instead:

- The field sits more than 16 blocks from Houses and Workplaces where there is
  room, so its dark grass is not counted.
- An Attraction is not itself a Structure for this measure.
- Visitors leave before dark, because monsters can still spawn there at night.

### Crops

Sugar cane (R10), because Minecraft has no corn and cane is tall and dense.
Each plant needs water beside its base, so rows repeat as cane, water, cane.
The water is one block deep, which a walker can wade, so it is not a Border.
In a snowy biome the water would freeze and the cane would break, so the field
belongs somewhere warmer.

### Visitors on the field

**Visitors** are villagers who come for the day. They are not Residents: they
pay no rent, eat nothing from the Granary, take no job, and do not count toward
the Resident cap.

- **When:** they come in the morning and are gone before dark.
- **How many:** 9 at first. A fixed number in
  Phase 1; from Phase 2 it depends on the field and the road to it.
- **Where:** each has a spot. Six are players: pitcher, catcher, batter, first
  base, shortstop, and centre field. Two watch from the bleachers, and one stands
  at the snack stand.
- **Seats:** vanilla villagers cannot sit, so spectators stand on the bleachers.

Villagers saved inside the template would not work. They would wander off,
claim beds and workstations meant for Residents, and breed. The mod has to
manage them:

- A tag of their own, separate from the Puppet tag.
- No bed, workstation, profession, breeding, or trading.
- Sent back to their spot when they stray. Vanilla villagers have no simple
  "stay here" setting, so this was the riskiest part and was prototyped first.
- Gone by night, when the sign is removed, and when the town dissolves. Any
  left behind by a crash are cleared at the next dawn.
- Harm to a Visitor has no effect on Residents or Safety in Phase 1. One that is
  killed leaves its place empty until the next morning.

#### What the prototype found

It works, in `ifybi.mod.visitor.Visitors`. A villager's search for a bed, a job,
or a partner is a set of behaviours in its brain. Taking them all out and putting
back only swimming, walking, and looking leaves a villager that goes where the
mod sends it. No mixin was needed.

- The eight Visitors of the prototype stayed at their spots for a simulated two minutes, checked on
  every tick, with a free bed and a free composter a few steps away. With the
  vanilla behaviours left in, one claimed a bed or a job within a second.
- One moved 14 blocks away walked back within ten seconds. One that cannot find
  a way back is put back after about 15.
- One stuck in a boat, on a pillar, or in a locked cell is put back the same way.
  If its spot has been built over, it leaves and returns once the spot is clear.
- Visitors follow the Puppets' protection rule: a player who is not a member of
  the town they stand in cannot hurt them, and outside any town no player can.
  Members and monsters still can.
- An explosion that hurts a Visitor is not a Safety incident for the town.
- One struck by lightning is replaced, and the witch it would become is removed.
- They come at 1,000 on the day clock and start for home at 11,500. Anyone still
  walking at 12,500 is removed, before monsters spawn near 13,000.

Dean is playtesting them in a Java client. Screenshots show the
walks in and out working. Base running and frame rate have not been reported on yet.

#### Coming and going

- **Players come out of the sugar cane,** one a second, and walk to their
  positions. At the end of the day they walk back into it and are gone.
- Each one's way in is the first cane on a straight line from their position
  toward the outfield. The line stops at a wall, at water, and at the edge of the
  Claim, so nobody starts somewhere they cannot get in from.
- **With no cane,** as on a small field built by hand, they walk in from as far
  out as that line runs.
- **People who come to watch** arrive between the snack stand and the bleachers,
  from up to 14 blocks behind. They come from the Town Hall's direction when that
  is behind the field, and from straight back when it is not.
- The same happens whenever a field opens during the day: a sign just written, or
  a base put back.
- They vanish at once, wherever they are, when the field closes for any reason but
  the end of the day: a missing base, no sign, no town, a server stop, or a clock
  set to night.

![Morning: four players just out of the cane](images/ballfield-morning.jpg)

![End of the day: players walking back toward the cane](images/ballfield-evening.jpg)

#### The look of a game

Nobody throws, catches, or scores. Playing baseball is still not included.

- The batter holds a stick, and everyone watches them. The batter watches the
  pitcher.
- About every ten seconds the batter turns through a swing, with the knock of wood
  on wood. First base, shortstop, and centre field then shift to a new
  place near their own. The pitcher stays on the mound's plate and the catcher
  behind home plate.
- The batter stands beside home plate, on the third base side. Every third swing is
  a hit, and the batter runs all four bases and steps back beside the plate.
- **Limit:** a vanilla villager's arms are folded and cannot swing. A turn of the
  body and the sound are all a server can show without a client mod.

#### On the Town screen

One line, under the leases, for a town with a marked field:

| State | The line says |
|---|---|
| Open | How many Visitors are there now |
| End of the day | They are going home |
| Night | Closed until morning |
| No player near the field | Open, and Visitors come when a player is near |
| A base is missing | Which base, its position, and to put a white carpet there |
| A base is outside the Claim | Which base, and its position |

The last two are shown as warnings, because the field stays empty until a player
mends it.

### The sign

A member of the town stands a sign near home plate and writes `[Attraction]`,
with `baseball` or nothing on the second line. The field is then the town's.

- **Bases:** four white carpets in a level square, 9 to 27 blocks apart, all
  inside the Claim. The template uses 14.
- **Home plate** is the base nearest the sign, which must be within 8 blocks of
  it. A sign by second base makes second base home plate, so stand it behind the
  batter.
- **Facing:** any of the four ways. First base is always on the batter's right.
- **Visitors' places** scale with the distance between bases. Where there are no
  bleachers at the template's position, spectators stand on the ground there.
- **One field per town** for now, like the Treasury.
- **Saved with the town**, beside the Treasury and Notice Board, so it survives a
  restart. It is not a Plot, which changes the first plan: most code that reads
  Plots treats one that is not a House as a Workplace, so the Inspector would
  have graded it and it would have used up the building cap.
- **A missing base** empties the field until it is put back.
- **It ends** when the sign goes, however it goes, or the town dissolves.
- A refused sign is cleared and the player told why, as with every other sign.

The bases are read when the sign is written. After moving the field, write the
sign again. A field placed with the stamp command still opens at once for
testing, without a town, and is forgotten at a restart unless a sign marks it.

### Phase 1 is done when

The template, layout, road, and Claim checks are done, in `BallfieldGameTest`.
The Visitor checks are done too, with the walks in and out, the batter's run, and
the Town screen's line. The restart check
saves the town to disk and loads it back inside one running server; a full stop
and start has not been tried. The walk-through in a Java client has started
and is not finished.

- `/ifybi debug stamp ballfield` places the whole field on flat ground.
- A game test confirms the bases, backstop, bleachers, stand, and cane are where
  this document says, that nothing but the backstop encloses the field, and that
  the cane survives block updates.
- A game test confirms the base paths are not read as road.
- Game tests confirm that Visitors appear by day, stay on the field, take no
  Resident's bed or job, do not breed, and are gone at night and after a restart.
- Someone has walked the field in a Java client and through Geyser on Bedrock.
  The Bedrock half needs a client between 1.21.70 and 1.21.101, the range the
  pinned Geyser accepts ([ADR-0008](../adr/0008-pin-geyser-to-the-minecraft-version.md)).
  An up-to-date phone cannot join.
- `./gradlew build` and `./gradlew :mod:runGametest` pass.

## Phase 2: the crowd grows, and the town gains appeal

### The crowd

```
visitors = attraction.maxVisitors × quality × travel, rounded, at least 1
```

- **quality**, 0 to 1, is the share of the checklist below that passes. The
  Inspector runs it, so a player always knows what to fix.
- **travel**, 0.125 to 1, is the existing road link number from
  [06](../mechanics/06-residents-and-jobs.md): a shorter, better lit road
  brings more Visitors.
- **maxVisitors** starts at 16. Every Visitor is a real villager on the field,
  so what the player sees is the number. The limit protects server performance.
- **Nobody comes** while any basic need is red or the Border is breached, the
  same rule arrivals follow.

A town with a perfect field and a perfect road sees 16 Visitors. The same field
in a town at travel 0.5 sees 8.

### Appeal

The town's Desirability ([06](../mechanics/06-residents-and-jobs.md)) gains a
small bonus:

```
bonus        = attraction.desirabilityBonus × visitors / attraction.maxVisitors
desirability = min(2.0, today's desirability + bonus)
```

`attraction.desirabilityBonus` starts at **0.1**. Desirability runs from 0.5 to
2.0, so a town at 1.5 with a full crowd rises to 1.6, about 7% more arrivals.

What keeps it in check:

- It never replaces the basics. A red need or a breached Border still stops
  arrivals completely, and it also empties the field.
- One bonus per town. Only the best Attraction counts, so extra fields add
  nothing.
- The existing maximum of 2.0 does not move.
- New residents still need a free home and a free job.

Desirability also decides how a town's houses compare with other towns' in the
market, so the bonus is a small competitive edge too. For scale, the planned
season awards give 0.1 to 0.25 for one week; this lasts as long as the field is
kept up, which is a reason not to go above 0.1 without simulating it.

### Proposed checklist

| Check | Requirement |
|---|---|
| Diamond | Four bases in a square, coarse dirt paths between them |
| Grass | At least 80% of the field is grass |
| Seating | At least 20 stair blocks facing the field |
| Snack stand | A roofed wooden stand with a counter |
| Backstop | Iron bars behind home plate |
| Lighting | At least six lit poles |
| Access | A road reaches it from the Town Hall |

### Phase 2 is done when

- Unit tests cover the crowd size, the bonus, the one-bonus rule, and the 2.0
  maximum.
- A simulator scenario compares towns with and without a field, and the bonus
  never makes up for a neglected need.
- Game tests confirm that breaking part of the field shrinks the crowd after the
  next inspection, and that a red need empties it.
- The Town screen shows what would bring more Visitors.

## Phase 3: snack stand income

```
income = min(visitors × attraction.spend, attraction.capShare × Tier ceiling)
```

Income is credited to the town's ledger in marks each dawn, and shown to players
in the currency item. It is meant to be a pleasant extra, never the reason to
build a field.

### Keeping the economy safe

With `attraction.capShare` at 10%, the most a town could earn is:

| Tier | Ceiling, diamonds a day | Tourism cap, diamonds a day |
|---|---|---|
| Hamlet | 0.73 | 0.07 |
| Village | 2.40 | 0.24 |
| Town | 7.80 | 0.78 |
| City | 28.50 | 2.85 |

Ceilings are from [12 Economy](../mechanics/12-economy.md). The cap applies to
the whole town, so a second field adds nothing beyond it. All the numbers
here are starting points and have not been simulated.

### Snack stand worker

Phase 3 starts with an unstaffed stand. A Vendor job could follow, but the
stand would then have to pass the Workplace checklist: enclosed, roofed, lit,
with a door, a workstation, and 12 clear floor blocks. An open counter fails
"enclosed", so it would need a closed trapdoor hatch or a new rule. The
stand's 7 × 5 footprint leaves room for this.

### Code likely to change

| Area | Change |
|---|---|
| `rules/.../` new package | Phases 2 and 3: checklist, Visitors, bonus, and income as pure functions with unit tests |
| `rules/.../residents/ArrivalRules.java` | Phase 2: add the bonus in `desirability`, the one place both arrivals and the market read it |
| `rules/.../sim/` | Phases 2 and 3: scenarios for the bonus and the income cap |
| `mod/.../visitor/Visitors.java` | Phase 2: the crowd size sets how many come |
| `mod/.../dawn/TownDawn.java` | Phase 2: compute Visitors; Phase 3: credit income |
| `mod/.../ui/Screens.java` and `en_us.json` | Phase 2: Attraction screen. The Town screen's line is done |
| `config/ifybi.toml` | An `[attraction]` section, from Phase 2 |
| `docs/mechanics/` | A new mechanics document, glossary terms, and updates to 06 and 10 |

Phase 1a only needs the template file, its name in `Templates.NAMES`, and tests.

## Later ideas

From Dean, 2026-12-29. Neither is designed in detail or scheduled.

### Fields for other sports

Players could build a field for a different game. What differs is the layout and
the checklist; the sign, the Visitors, and the rewards stay the same.

| Sport | Layout | Effort |
|---|---|---|
| Softball | The same diamond, smaller: bases 60 ft apart, about 9 blocks at half scale | Small: new dimensions in the generator |
| Kickball | Usually played on a softball-sized diamond | Small: could share the softball field |
| Cricket | No diamond: an oval of grass with a 22-yard pitch in the middle, about 10 blocks at half scale, and a wicket at each end | Its own layout and checklist |

This suggests one Attraction sign with the sport on its second line, as `[Work]`
does with a job: `[Attraction]` then `baseball`. The sign already
reads that line, though baseball is the only choice.

### Upkeep

The town already needs upkeep: food runs out, dark ground lowers Safety, and the
Inspector's spot checks find damaged buildings, with three days to repair them.
But nothing gets untidy by itself, and in Minecraft a lawn never needs mowing.
Mess would be new.

| Mess | How it could look | How a player clears it |
|---|---|---|
| Unmowed lawn | Tufts of short grass on the field | Break them, or use shears |
| Dirty bases | Leaf litter on and around the bases | Break it |
| Trash after a crowd | A few pieces of litter near the bleachers and stand | Break it |

- **Effect:** mess lowers the field's quality, so fewer Visitors come. Cleaning
  brings them back. It never causes damage or costs residents.
- **Pace:** slow, and capped, so that a week away means a scruffy field and not a
  ruined one. No time passes while every member is offline, as today.
- **Safe for builds:** mess only appears in empty space on the field. It never
  replaces a block the player placed.
- **Groundskeeper:** a paid job that keeps the field tidy, for owners who would
  rather hire than mow. The core loop says the mod reports and never repairs
  ([01](../mechanics/01-core-loop.md)), so this has to be a wage the owner pays,
  as a Teacher is.

Recommendation: try it on the ballfield only, after Phase 2, because quality has
to matter before losing it can. If it is fun there, it could extend to streets
and yards.

## Not included

- Playing baseball.
- Villagers walking in from other towns. Visitors appear in the cane, or a few
  blocks behind the stand.
- Named players, ghosts, dialogue, music, or branding from the movie. The
  movie's title should not appear in player-facing text.

## Decisions for Dean

Settled on 2026-12-29:

- Sugar cane for the crop.
- Half scale to start.
- A metal backstop behind home plate.
- Villagers must be visible on the field.
- The order of rewards: the crowd first, then appeal, then income.
- Players build the field by hand, from a page in the player guide
  (`site/index.html#ballfield`): what to build, a plan, a materials list, and a 3D
  model to turn around. The template stays an operator tool for testing.
  **Why:** building is the game, and only the bases and the sign are checked, so a
  player is free to make the rest their own.

No decision is open for Phase 1. What is left is to check it:

- Finish the playtest in a Java client, and replace the picture of the
  stand with a screenshot.
- Join through Geyser on Bedrock.
- Stop the server fully with a marked field, start it again, and see that the
  field is still the town's.
- Rob's agreement to the `[Attraction]` sign, which is already in
  [02](../mechanics/02-towns-and-plots.md).

Phases 2 and 3 are proposals. Their numbers have not been simulated.

## Contribution note

This repository is a snapshot of a private one, and Rob Shaw merges changes by
hand. Everything after Phase 1a changes how the game behaves, so it needs his
agreement before he merges it. Phase 1b is built on a branch and he has not
reviewed it. No issue has been filed.

## Changelog

- 2026-12-29: Initial draft.
- 2026-12-29: Sugar cane, half scale, metal backstop, and visible villagers
  settled by Dean. Visitors moved into Phase 1. Lighting corrected: poles cannot
  light the whole field, so the checklist no longer asks for it.
- 2026-12-29: Goal and order of rewards settled by Dean: crowd, appeal, income.
  Appeal added as Phase 2 with a capped bonus; income moved to Phase 3.
- 2026-12-29: Phase 1a built and tested. The stand moved one block south to leave
  room at the counter. Other sports and upkeep added as later ideas.
- 2026-12-29: Visitors prototyped on a stamped field, with findings.
- 2026-12-29: Prototype reviewed against the Fabric, Geyser, and Minecraft
  documentation. Fixed: Visitors stuck in boats or on pillars, Visitors put back
  inside a wall, players hurting them, and explosions near them counting against
  Safety.
- 2026-12-29: Phase 1b built: the `[Attraction]` sign, fields saved with their
  town, and hand-built fields of any size from 9 to 27 facing any way.
- 2026-12-29: Visitors walk in and out, players from the cane. A batter added, with
  swings and base running for show. The snack stand has a pitched roof and an
  awning. The Town screen has a line for the field. The player guide has a page on
  building one, which settles that players build it by hand.
- 2026-12-29: Pictures added from the guide's 3D model, and a list of what is left to
  check in Phase 1.
- 2026-12-29: First playtest in a Java client. Fixed: a stamped field stood one block
  above the ground, the pitcher and catcher strayed from their places, and
  the batter stayed on home plate after a run, and the snack sign showed quote marks.

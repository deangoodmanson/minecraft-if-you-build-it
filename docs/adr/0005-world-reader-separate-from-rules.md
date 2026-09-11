# ADR-0005: The world reader is separate from the rules

**Status:** Accepted · **Date:** 2026-09-04

## Context

Every mechanic reads the world: the House flood-fill, the road graph, Safety,
mine depth, chest contents. Every mechanic also has rules that do not care
where the blocks came from: grades, ranges, the value formula, arrivals,
payroll, tiers. If those two are written together, the only way to test a
rule is to boot a Minecraft server and build something, which is the
testing cost the project cannot afford, and the only way to run a rule
off-thread is to reach into live world state from a worker, which is the
concurrency bug the project cannot afford either.

## Decision

The mod is split into two parts with one boundary between them.

1. **The reader** runs on the server thread. It copies chunk sections, block
   entity contents, entity positions, and light into a plain **Snapshot**:
   immutable, serializable, with no reference to any Minecraft world object.
   It also applies the rules' decisions back to the world: spawning Puppets,
   filling chests, placing torches for mine growth, posting notices.
2. **The rules** are pure functions and plain records: `Snapshot` and Town
   records in, results and a list of **Effects** out. They never import a
   world, a server, or an entity class. They run on a worker thread, in a
   JUnit test, or in the economy simulator, identically.

Concretely:

- `Snapshot` is built once per dawn and once per hourly Safety tick, scoped
  to the Claim, and handed to the worker. Rules never ask for more blocks.
- Rules return `Effect`s (`SpawnPuppet`, `DeliverItems`, `PostNotice`,
  `SetBlock`, `SendDialog`, ...) that the reader applies on the next server
  tick. Rules never touch the world.
- Time is a parameter. Rules receive the Town's day counter; nothing in the
  rules reads the world clock. A test advances a day by calling
  `dawn(town, snapshot)` again.
- Randomness is injected. Spot-check rolls, arrival fractions, review days,
  and pairwise draws use a seeded source the test controls.

## Consequences

- Most of the mechanics docs become JUnit tests with no Minecraft running.
  The economy simulator in [07 Testing](../07-testing.md) is the same rules
  code driven by synthetic snapshots for thousands of dawns.
- Off-thread analysis is safe by construction: the worker only ever holds a
  Snapshot.
- Snapshot construction is the one performance-sensitive piece of code, and
  the one that must be measured (PRD N1).
- Effects are applied a tick after the rules ran. A block a player changed in
  that tick can invalidate an effect; the reader validates each effect
  against the live world before applying it and drops the ones that no
  longer hold, with a log line.
- Every mechanic is written twice in a sense: the rule and the reader
  support for it. This is the cost, and it is paid once per snapshot field,
  not once per rule.

## Alternatives

- **Rules read the world directly through an interface.** Testable with a
  fake world, but the interface grows to mirror the world API and the
  off-thread story is still unsafe. Rejected.
- **Run rules on the server thread and accept the tick cost.** Simple,
  fails PRD N1 by an order of magnitude on a City claim. Rejected.
- **GameTests as the primary test layer.** Real, but each test boots a
  world; a suite of a thousand scenarios would take hours. Kept as the
  second layer, for the reader.

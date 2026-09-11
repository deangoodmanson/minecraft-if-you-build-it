# ADR-0006: We protect what we create; the server protects the land

**Status:** Accepted · **Date:** 2026-09-04

## Context

The mechanics give griefing real consequences: a broken wall fails a spot
check and a Resident leaves, an opened chest empties the Treasury, a killed
Puppet lowers Safety. Some protection is necessary. But nearly every server
already runs a claim mod (Open Parties and Claims, Flan, FTB Chunks on
Fabric), each with its own trust lists, flags, and UI. Two claim systems on
one server contradict each other and confuse admins. Real land protection
is also a large product in itself. And the mechanics need explosions to
damage blocks inside a Claim, because a creeper hole is meant to be a Safety
problem the player fixes.

The Claim must exist as a region regardless, because it scopes detection,
snapshots, and Tier size. Whether anyone is stopped from breaking blocks in
it is a separate policy.

## Decision

1. **Mod-owned objects are always protected**, whatever else is installed:
   - Plot signs can be edited or removed only by members.
   - Treasury, Granary, Output, and Supplies chests open only for members.
   - Puppets take no damage from players who are not members.
   - The Charter block can be broken only by the Founder.
   - Town Halls keep their spacing from each other.
2. **Land protection is a minimal built-in, on by default, one line to turn
   off** (`protection.land`): non-members cannot place or break blocks
   inside a Claim; they can walk and open doors. No flags, no trust levels,
   no UI beyond the Members screen. Explosions, fire, fluids, and mob
   griefing follow vanilla, on purpose.
3. **The built-in disables itself** when a known claim mod is present at
   startup, and logs that it did. The list of known mods is configuration.
4. **The mod respects other mods' claims** through the Common Protection API
   whenever it acts on the world: placing a Charter, stamping a debug
   template, and mine growth all check it. A town cannot be founded inside
   someone else's claim and a tunnel never crosses one.

Creating a matching claim in the server's claim mod for the Founder is not
part of this decision. It is a per-mod adapter and later work.

## Consequences

- A plain server is safe with zero configuration.
- A server with a claim mod gets no conflict and keeps its own trust model;
  the Founder makes the land claim there, and the mod's own objects stay
  protected either way.
- A raiding server flips one switch and towns become raidable, except for
  the objects the mechanics depend on.
- Puppets can still be killed by hostile mobs, which is a mechanic, and by
  members, which is what `/town evict` is for.
- Explosion damage inside Claims will surprise players who assume
  "protected" means "invulnerable". The Town screen says so in one line.
- Common Protection API is a soft dependency. When absent, checks pass.

## Alternatives

- **Full built-in protection.** Flags, subclaims, expiry, bypass. Rejected:
  it is a second product, and it fights the mod every server already runs.
- **No built-in protection at all.** Cleanest boundary, but a plain server
  would install the mod and lose a town to the first passer-by. Rejected in
  favor of the minimal default.
- **Create claims in the server's claim mod automatically.** The best
  experience and the most maintenance, one adapter per mod. Deferred, not
  rejected.

# ADR-0002: Fabric, server-side only

**Status:** Accepted · **Date:** 2026-09-04

## Context

The mechanics need block-change hooks inside claims, off-thread analysis of
regions, custom villager behavior, commands, and persistent town state. Those
can be built on Paper (a plugin), on Fabric (a mod), or on NeoForge (a mod).
The choice fixes the language toolchain, the modding API, who can join the
server, and how detection and persistence are written.

## Decision

If You Build It is a **Fabric mod**, built against the Fabric API, and it is
**server-side only**: vanilla clients join without installing anything.

Everything the player sees (Puppets, signs, the Inspector's walk, books,
banners, bells) is expressed with vanilla entities, items, and blocks so that
no client mod is ever required. A feature that would need a client mod is out
of scope until this ADR is superseded.

Consequences for the mechanics docs:

- "Plugin" is not used. The software is a mod.
- Analysis runs on the server thread's copies of chunk sections handed to a
  worker, never on live world access from another thread. Fabric has no
  chunk-snapshot API; the mod makes its own copies at dawn and at the hourly
  Safety tick.
- Commands use Brigadier through the Fabric command API.
- Town state persists as world-attached saved data, one record set per town,
  not in a plugin config folder.

## Consequences

- Vanilla clients can join. The audience is every player, not every modded
  player.
- Mixins are available when the Fabric API is not enough, at the cost of
  fragility across Minecraft versions. Prefer the API; use mixins sparingly
  and list each one in a code comment with its reason.
- Version pinning matters more than on Paper. Each release targets one
  Minecraft version and says so.
- Paper-only ecosystems (Vault, PlaceholderAPI, Towny hooks) are unavailable.
  The competitive analysis should compare against Fabric-native mods where
  they exist.

## Alternatives

- **Paper plugin.** Larger plugin ecosystem, a chunk-snapshot API, and easy
  async scheduling. Rejected because the author wants Fabric.
- **NeoForge mod.** Comparable capability; smaller server-side-only culture.
  Rejected in favor of Fabric's lighter API and faster version tracking.
- **Fabric with a companion client mod.** Would allow real UI for the market
  and Notice Board. Rejected for now because requiring a client mod shrinks
  the audience; the mechanics are designed to work with signs, books, and
  chat.

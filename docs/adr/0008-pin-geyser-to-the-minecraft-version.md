# ADR-0008: Pin Geyser to the last build for the target Minecraft version

**Status:** Accepted · **Date:** 2026-09-07

## Context

ADR-0002 targets one Minecraft version per release, currently 1.21.8, and
ADR-0003 makes Geyser the way every screen reaches Bedrock players. The M0
dialogs spike ([docs/m0/dialogs.md](../m0/dialogs.md)) found that Geyser only
ever supports the newest Java release: its current build declares a newer
Minecraft and will not load on 1.21.8, and the last build that does is
Geyser-Fabric 2.8.3 build 941, which accepts Bedrock clients 1.21.70 to
1.21.101. Bedrock clients auto-update, so a pinned Geyser eventually stops
accepting new phones.

The Minecraft version and the Geyser build are therefore one decision, not
two, and the mod cannot move one without the other.

## Decision

1. Stay on Minecraft 1.21.8 for now, and pin the dev server and the release
   notes to **Geyser-Fabric 2.8.3 build 941**, recorded in `gradle.properties`
   as `geyser_version` and fetched from the official Geyser download API by
   version and build, never `latest`.
2. Treat a Minecraft version bump as a paired change: the new Minecraft, the
   Geyser build for it, the Bedrock client range it accepts, and a re-run of
   the dialogs spike's per-element table, in one commit.
3. Record the accepted Bedrock client range in the release notes so server
   owners know which phones can join.

## Consequences

- Servers on 1.21.8 get a known-good Geyser and a known Bedrock range. New
  Bedrock releases past 1.21.101 will not join until the mod moves Minecraft
  versions, which is the cost of not chasing Mojang's release train.
- Every Minecraft bump is a small project: update the pins, re-run the
  dialogs spike, and update ADR-0003's per-element notes. That is the same
  work a Fabric mod does anyway, made explicit.
- `latest` never appears in a download URL for Geyser, so a fresh checkout
  builds the same dev server next year.

## Alternatives

- **Track Geyser's latest and move Minecraft versions as Geyser does.**
  Keeps every Bedrock phone joining, at the cost of a Minecraft bump every
  few months, each with Loom, Parchment, and Fabric API pins to move and
  mixins to re-check. Rejected for now; revisit once the mod has players.
- **Support a Minecraft range.** ADR-0002 already rejected this; Geyser
  makes it harder still.

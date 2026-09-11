# ADR-0003: Server-driven UI that reaches Java and Bedrock players

**Status:** Accepted · **Date:** 2026-09-04

## Context

The servers this mod targets run Geyser, so Bedrock players join through a
protocol translator and can never install anything. ADR-0002 already rules
out client mods. The mechanics need real interaction: setting a rent inside a
range, browsing open Leases, reading reports, requesting inspections, and
applying for promotion. Signs, books, and chat can carry all of it, but a
number slider and a list with buttons are much better than typing commands.

Whatever UI the mod uses must therefore be sent by the server, rendered by a
vanilla Java client, and translated by Geyser into something a Bedrock client
renders natively.

## Decision

The mod uses **four server-driven surfaces**, in this order of preference, and
nothing else:

1. **Vanilla dialogs** (Java 1.21.6 and later) for every interactive screen.
   Geyser translates dialogs into native Bedrock forms, so one implementation
   serves both audiences. Rent slider, market list, promotion checklist,
   Inspector and Reviewer reports with action buttons, and confirmations.
2. **Inventory menus** (container screens with items as buttons) for
   item-shaped browsing where a dialog would be worse, and as the fallback if a
   specific dialog proves untranslatable.
3. **Passive displays**: scoreboard sidebar for live needs, boss bar for
   scheduled events, action bar and titles for one-line notices.
4. **Maps and item frames** for images: renders from the rating service and
   the beauty rubric on the Notice Board.

Books and signs remain as they are in the mechanics: signs for marking, books
as the durable copy of a report.

The minimum supported Minecraft version is therefore **1.21.6**.

Every screen has a Bedrock acceptance test performed on a real Bedrock client
through Geyser before release. Dialog translation is new and has known edge
cases; a screen that fails on Bedrock is rebuilt as an inventory menu, not
shipped Java-only.

## Consequences

- One UI code path for both platforms, with an inventory-menu escape hatch.
- The mod never uses clickable or hoverable chat components, text or block
  display entities for signage, or resource-pack font tricks, because none of
  them reach Bedrock players intact.
- The mod does not depend on the Geyser or Floodgate API. It works whether
  Geyser runs as a Fabric mod on the server or as a standalone proxy. If a
  screen ever needs native Bedrock forms beyond what dialogs translate, that is
  an optional integration behind a soft dependency, and a new ADR.
- Pinning at 1.21.6 excludes older servers. Acceptable: the target servers are
  current, and dialogs are the whole reason the UI is good.
- Manual Bedrock testing is part of the release checklist. It cannot be
  automated in a Java test harness.

## Alternatives

- **Chat-driven UI with click events.** Zero cost on Java. Rejected: Bedrock
  has no clickable chat, so half the players would be typing commands from
  memory.
- **Inventory menus only.** Universal and proven. Rejected as the primary
  surface because number and text entry through an anvil or item counts is
  clumsy; kept as the fallback.
- **Geyser or Floodgate forms API plus a separate Java path.** Native on
  Bedrock, but every screen written twice and a hard dependency on Geyser
  running in-process. Rejected while dialogs cover the need.
- **Companion client mod.** Already rejected in ADR-0002.

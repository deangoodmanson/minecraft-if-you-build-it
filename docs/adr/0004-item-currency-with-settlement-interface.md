# ADR-0004: Item currency by default, behind a settlement interface

**Status:** Accepted · **Date:** 2026-09-04

## Context

Rent has to be paid in something. The original design paid it in the
materials of each Resident's job. That is self-contained but it is a raw
materials faucet, and on any server with an established economy it undercuts
the admin shop, the jobs mod, and player shops all at once.

The Fabric ecosystem has no Vault. Impactor, Common Economy API, Octo Economy
API, and Lightman's Currency each expose their own API, and the one bridge
between them, Common Bridge, stopped at Minecraft 1.20.2. Numismatic Overhaul
requires a client mod and is excluded by ADR-0002.

The servers this mod is built for use diamonds as currency. That is an item
currency: vanilla, cross-platform under Geyser, and needing no mod at all.

## Decision

1. The mechanics compute all value in **marks**, an internal unit that players
   never see.
2. Marks are converted to something a player holds by a **settlement
   interface** with three built-in implementations: currency item, goods, and
   split. The **currency item mode is the default**, with diamond as the
   default item and a peg of 40 marks per item, both configurable.
3. Currency item settlement runs through a per-town ledger so that
   sub-unit daily rents accumulate and whole items are delivered to the
   Treasury chest.
4. The mod ships **no dependency on any economy mod**. Adapters for Impactor,
   Common Economy API, and Octo Economy API are soft dependencies, detected at
   startup, and are post-v1 work. They implement the same settlement interface
   and replace the chest with an account.
5. Every mode ships the same admin controls: global and per-job multipliers,
   per-town daily cap with diminishing returns, levy, and ledger hold.

The settlement interface is deliberately small:

```
interface Settlement {
    void settle(Town town, long marks, SettlementReason reason);   // deliver income
    boolean charge(Town town, long marks, ChargeReason reason);    // fees; false if unpaid
    long available(Town town);                                     // marks the town can pay
    Component display(long marks);                                 // "1.75 diamonds"
}
```

Goods delivery for Farmers into the Granary bypasses this interface in every
mode, because Provisions consumes items.

## Consequences

- On a diamond server the mod installs with zero configuration and zero
  dependencies and pays out in diamonds.
- On a materials server one config line restores the original design.
- On an Impactor or Common Economy server, an adapter jar added later makes
  the Treasury an account without touching the mechanics.
- The peg is one number. Rebalancing for a server whose diamonds are cheap
  or dear is a config edit, not a rules change.
- We maintain adapters against mods that each track Minecraft versions on
  their own schedule. Accepted, and deferred until someone needs one.
- Marks are invisible, so every screen must display through
  `Settlement.display`. A raw mark number reaching a player is a bug.

## Alternatives

- **Materials only.** Simplest, zero dependencies, and the original idea.
  Rejected as the default because it breaks the economies most likely to
  install the mod; kept as goods mode.
- **Hard dependency on Impactor.** The most alive Fabric economy, but a hard
  dependency excludes every server that does not run it, including the
  target servers. Rejected; soft adapter instead.
- **Depend on Common Bridge.** Would have covered five economies at once.
  Rejected: unmaintained past 1.20.2.
- **A built-in balance and bank.** The mod would become an economy mod, which
  is not the product and would compete with what servers already run.
  Rejected; the ledger is the minimum needed to deliver whole items.

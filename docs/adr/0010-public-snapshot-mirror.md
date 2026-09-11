# ADR-0010: Public snapshot mirror, no history, no service

**Status:** Accepted · **Date:** 2026-09-11

## Context

This repository holds the mod, the rules, the rating service, every design
document, milestone note, and internal tool — and it is private. A player who
wants the mod, a server owner who wants to build it from source, and a curious
reader of the player guide have no way to reach any of that without reading
the developer-facing [README](../../README.md), the roadmap, and the ADRs
meant for this project's own contributors.

Making the whole repository public is not an option: `docs/m0` through `docs/m4`
narrate milestone-by-milestone development, `docs/sim` holds simulator output,
`service/` is the rating service (ADR-0009), and `tools/` holds density
measurement, bots, templates, and the rating pipeline's own working files —
none of it is written for an outside reader, and some of it (the service, and
anything that could carry a stray key) must not ship at all.

A separate hand-maintained public repository drifts the moment someone forgets
to port a change. What is wanted is something between the two: a public
repository that always reflects the current mod, rules, config, mechanics
docs, ADRs, and player-facing site, kept in sync by a script rather than by
memory, with no manual step that can be skipped.

## Decision

**A public snapshot mirror**, synced by `tools/mirror/sync.sh` into a
separate GitHub repository, on request, never automatically and never pushed
by the script itself.

- **Allowlist, not denylist** (`tools/mirror/allowlist.txt`): `mod/`,
  `rules/`, `config/`, `docs/mechanics/`, `docs/adr/`, `site/`,
  `settings.gradle`, `build.gradle`, `gradle.properties`, `gradlew`,
  `gradlew.bat`, `gradle/`, `LICENSE`, `.gitignore`. Anything not named is
  private by default, so a new private document or tool added later does not
  leak until someone deliberately adds it to the list. `.gitignore`'s own
  excludes (`build/`, `run/`, `.gradle/`, `mod/logs/`, `bin/`, `out/`,
  `*.iml`) apply on top, so build output and the dev server's world are never
  copied even if a checkout has them on disk.
- **No history.** The mirror is a working tree synced into an existing git
  checkout and committed there as one commit per sync, `Sync from private at
  <short sha>`. The private repository's commit history — which names every
  wrong turn, every milestone note, and the rating service's own history —
  never leaves this repository.
- **`settings.gradle` includes `service` conditionally**
  (`if (file('service').exists())`), so the same root build file works in
  both repositories: present in the private checkout, absent in the mirror,
  with no behaviour change to the private build either way.
- **The script never pushes.** `sync.sh` refuses to run against anything that
  is not already a git checkout, replaces every tracked file except `.git`,
  writes a `MIRROR.md` stating it is a snapshot and when and from what commit
  it was synced, runs a leak check (no OpenRouter-shaped key, no `service/`,
  `tools/`, `docs/m*`, `docs/sim`, `.env`, or `.claude/` path) before it
  commits, and stops. Pushing, and the first-time repository setup, stay a
  human running the commands this ADR's paired README section names.
- **Its own README and CI.** `tools/mirror/README.public.md` replaces the
  developer-facing README with one written for players and server owners;
  `tools/mirror/workflows/` carries the mirror's own `build.yml` (the existing
  CI, service-reference-free), `pages.yml` (deploys `site/` to GitHub Pages on
  push to `main`), and `release.yml` (attaches the built mod jar to a GitHub
  release on a `v*` tag).

## Consequences

- **Public:** the mod's source, the rules and their tests, the shipped
  config, the mechanics docs and ADRs, the player guide (`site/`), and the
  build. A server owner can read every rule the mod enforces and build the
  jar themselves.
- **Stays private:** the rating service and its Dockerfile, every milestone
  note (`docs/m0`–`docs/m4`), the simulator's own output (`docs/sim`), every
  tool under `tools/` (density measurement, bots, templates, and the rating
  pipeline's working files), and the private repository's entire commit
  history. None of it is reachable from the mirror at any point in time.
- **The service ships separately.** The mirror's config carries the two
  `[rating]` lines (`url`, `key`) exactly as the private repository does, but
  documents that a service is not included: a self-hosted `docker compose`
  deployment (`service/README.md`) is a private-repository artifact, and
  without it the mod runs with beauty and Appeal held constant, which is the
  shipped default either way.
- **Sync is a manual, reviewable action.** Nothing in this repository's CI
  triggers a sync or a push; an out-of-date mirror is a stale mirror, never a
  leaked one, and the leak check running before every commit catches an
  allowlist mistake before it reaches the mirror's own git history, let alone
  its remote.
- **The mirror's own history is real, just short.** Each sync is one commit
  in the *mirror's* checkout; that repository's history is exactly the sequence
  of syncs, which is honest about what it is — a snapshot series, not the
  development history.
- A path added to the private repository is private by default. Shipping it
  publicly is a deliberate edit to `allowlist.txt`, not an oversight to catch
  later.

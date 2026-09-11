# ADR-0007: Build toolchain — Java 21, Gradle, Loom, Mojang mappings with Parchment

**Status:** Accepted · **Date:** 2026-09-07

## Context

ADR-0002 fixes the platform: a Fabric mod, server-side only, for one
Minecraft version at a time. ADR-0005 splits that mod into a reader that
touches the world and rules that never do, and requires that the rules run in
a JUnit test and in the economy simulator with no Minecraft on the classpath
at all. The M0 toolchain spike in the [Roadmap](../05-roadmap.md) asks for
exactly that proof: one GameTest that loads a template, and one JUnit test of
a rule with no Minecraft anywhere near it.

None of that is possible in a single flat source tree. A Loom project puts a
remapped Minecraft on the compile and test classpath of everything it builds;
the moment the rules live inside it, "no Minecraft on the classpath" is a
convention nobody can enforce and the first accidental import goes unnoticed
until the simulator will not start.

The Minecraft version is 1.21.8. That fixes Java 21 and it fixes the loader,
API, and mapping versions that work with it. ADR-0002 already warns that
version pinning matters more here than on Paper, so the versions belong in
the repository, not in whatever each developer happens to have installed.

Two things also need deciding now because they are awkward to change later:
which mappings the mod is written against, and what format the tuning values
in [07 Testing](../07-testing.md) ship in, since the docs, the config, and
the tests are supposed to change together.

## Decision

**Java 21**, the version Minecraft 1.21.8 requires, declared as a Gradle
toolchain in both subprojects rather than taken from whatever JDK runs
Gradle. Settings apply the Foojay toolchain resolver so a machine without a
JDK 21 fetches one instead of failing.

**Gradle 9.7.1**, with the wrapper checked in, including
`gradle-wrapper.jar` and a `distributionSha256Sum`. The wrapper is the
build: nobody is asked to install Gradle, and CI uses the same version
developers do.

**Two subprojects**, and the boundary of ADR-0005 is the boundary between
them:

- `rules` — a plain `java-library`. JUnit 5, no Loom, no Minecraft, nothing
  in its dependency block that could drag one in. The economy simulator lives
  here too. A Minecraft import in this subproject fails to compile, which is
  the enforcement the ADR needs.
- `mod` — the Fabric Loom project, depending on `rules`. `rules` never
  depends on `mod`, so the dependency graph itself states the direction.

The rules jar is bundled into the mod jar with Loom's `include`, so the
shipped artifact is one file.

**Fabric Loom 1.17.20**, applied as `net.fabricmc.fabric-loom-remap`. Loom
1.17 splits its plugin ids; the plain `net.fabricmc.fabric-loom` id is the
no-remap variant that publishes Mojang-mapped jars, which is not what a
distributed Fabric mod wants.

**Mojang's official mappings, with Parchment 2025.09.14 layered on top** for
parameter names and javadoc, via `loom.layered`. Not Yarn.

**Fabric API 0.136.1+1.21.8 and Fabric Loader 0.19.5**, and no other mod
dependency. Fabric API is a hard dependency; everything else stays a soft
dependency added when a server asks for it (ADR-0004's economy adapters, the
claim mods in ADR-0006).

**Server-only, twice over.** `fabric.mod.json` declares
`"environment": "server"` and a `server` entrypoint rather than `main`, so
the loader never loads the mod on a client; and Loom's
`serverOnlyMinecraftJar()` keeps client-only Minecraft classes off the
compile classpath, so a client import is a compile error rather than a
crash in someone's log. The mod is not required on clients and cannot
quietly become required.

**Tuning values ship as TOML**, in `config/ifybi.toml`, one section per
dotted prefix so `[agent] arrivalDays` is the `agent.arrivalDays` the
mechanics docs name. Every value carries a comment citing the doc it came
from. `ifybi.rules.Config` parses the subset the file uses — table headers,
`key = value`, comments, strings, booleans, numbers, single-line arrays —
in about two hundred lines with no dependencies, so the rules module and its
tests read the shipped config directly, as
[07 Testing](../07-testing.md) requires, and the mod reads the same file
through the same class.

An empty `ifybi.mixins.json` ships from the start, with the reason comment
ADR-0002 asks for, so the first mixin has a place to go and an obligation to
explain itself.

CI is a single GitHub Actions workflow running `./gradlew build` on push and
pull request, on JDK 21.

## Consequences

- The ADR-0005 split is enforced by the compiler, not by review. A rule that
  reaches for a `ServerLevel` does not build.
- Every version is pinned in `gradle.properties` and moves in one commit,
  which is what "each release targets one Minecraft version and says so"
  (ADR-0002) means in practice.
- Parchment lags a Minecraft release by days to weeks. When 1.21.9 lands, the
  mod may sit on the previous Parchment export or drop the layer for a
  release. Mojang mappings alone always work; only the parameter names are
  at risk.
- Mojang mappings carry Mojang's license terms. They may be used to develop
  and to distribute a mod; the mappings themselves are not redistributed, and
  the remapped jar Loom publishes is intermediary-mapped, as every Fabric mod
  is.
- Anyone reading Yarn-based tutorials, which is most Fabric tutorials, has to
  translate names. This is a real cost paid on every lookup.
- `Config` is a subset parser, not TOML. A config file using inline tables,
  multi-line arrays, or dates fails loudly rather than silently. If the
  config ever needs them, `Config` is replaced with a real parser rather than
  grown.
- The rules module cannot use anything from the Minecraft or Fabric API, so
  every shared type — positions, block ids, item stacks — is defined twice,
  once as a plain record in `rules` and once as a conversion in `mod`. This
  is the same cost ADR-0005 already accepted, made concrete.
- GameTest, the client gametest API, and the Geyser `docker compose` stack
  from [07 Testing](../07-testing.md) are not set up yet. They are M0 work and
  will add source sets to `mod`, not new subprojects.

## Alternatives

- **Yarn mappings.** The Fabric default, the mappings every tutorial and
  most example code uses, and licensed for redistribution. Rejected because
  Mojang's names are the ones in Mojang's own code, in crash reports, in
  NeoForge sources, and in every decompiler output a person will ever look
  at, and because Yarn renames things between versions on its own schedule,
  adding a second source of churn to a project that already pins tightly to
  one Minecraft version. Parchment closes the one gap Mojang mappings have,
  parameter names, which is the gap that actually hurts while reading.
- **One Gradle project with a `rules` source set.** Less structure, and the
  rules would compile against Loom's Minecraft. The whole point of ADR-0005
  is that they must not. Rejected.
- **Three or more subprojects** (`rules`, `reader`, `commands`, ...).
  Premature. The one boundary that exists is the one ADR-0005 draws; more
  can be split out when something forces it.
- **Maven, or Gradle with the Kotlin DSL.** Loom is a Gradle plugin, so Maven
  is out. The Kotlin DSL is better typed, but every Loom example, every
  Fabric template, and every answer to a Loom question is Groovy, and Loom's
  own generated configuration is Groovy-shaped. Groovy costs less here.
- **JSON or YAML for the config.** JSON cannot carry the comment that cites
  the doc, which is the property that keeps the config honest against
  `docs/mechanics`. YAML can, but it needs a dependency to parse, and adding
  SnakeYAML to `rules` to read twenty numbers is a worse trade than a
  two-hundred-line parser for a format the file already fits.
- **HOCON or the mod's own config via a config library** (Cloth, Owo,
  Fabric's own). All of them live on the Minecraft side of the ADR-0005
  boundary, and the rules module must read this file without them. Rejected.

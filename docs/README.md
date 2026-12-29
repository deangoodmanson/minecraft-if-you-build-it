# If You Build It — Documentation

This mirror carries the two document sets that stand alone without the rest
of the design and development history: the game's mechanics, and the
architecture decisions behind the build. The [player guide](../site/index.html)
(served from GitHub Pages) is the place to start if you just want to play.

## Mechanics

The game design, one mechanic per document. See [mechanics/README.md](mechanics/README.md)
for the full index and glossary; start with
[01 Core Loop](mechanics/01-core-loop.md), which explains how the rest fit
together.

## Architecture Decision Records

One file per irreversible technical decision about the mod's build and
platform, in [adr/](adr/). Each is immutable once `Accepted`; a changed
decision is a new ADR that supersedes the old one.

## Tools

- [Local rating service](local-rating.md): scores Houses and towns with an
  Ollama server you run yourself.

## Conventions

- **Mechanics docs** are living documents and the source of truth for game
  rules.
- **ADRs** are immutable once `Accepted`.
- A table between `<!-- generated: ... -->` markers in a mechanics doc is
  derived from the anchors in `config/ifybi.toml` by `./gradlew :rules:genTables`;
  `:rules:checkTables` fails the build on drift. Do not edit those tables by
  hand.

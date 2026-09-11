# ADR-0001: Record architecture decisions

**Status:** Accepted · **Date:** 2026-09-04

## Context

If You Build It makes several decisions that are expensive to reverse: how
residents are represented, how the mod talks to the rating service, how
structures are detected, and how town state is persisted. We want the reasoning
captured at the time the decision is made, including the alternatives rejected.

## Decision

We record architecture decisions as Architecture Decision Records in
`docs/adr/`, one file per decision, numbered sequentially, using the Nygard
format: Context, Decision, Consequences, plus an Alternatives section.

An ADR is immutable once `Accepted`. To change a decision, write a new ADR that
states `Supersedes ADR-NNNN` and update the old one's status to `Superseded by
ADR-MMMM`.

Game rules are not architecture decisions. They live in `docs/mechanics/` and
change freely.

## Consequences

- Decisions have a paper trail that survives the people who made them.
- Small overhead per decision. Only decisions that are hard to reverse get an
  ADR; routine choices go in code comments or the PRD.

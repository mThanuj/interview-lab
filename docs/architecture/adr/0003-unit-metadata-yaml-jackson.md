# ADR-0003: Unit metadata in YAML, parsed with Jackson

- **Status:** Accepted, 2026-12-28

## Context

Every learning unit needs declarative metadata the CLI and validators can read. Authors edit it by hand, so the format must support comments, and typos must not pass silently.

## Decision

- One `unit.yaml` per unit, with `schemaVersion`.
- Parse with Jackson YAML in strict mode, so unknown keys fail.
- Validators are hand-written in `lab-curriculum`. No JSON Schema library.

## Alternatives rejected

- **TOML:** fewer tools for nested lists.
- **JSON:** no comments.
- **JSON Schema library:** adds a dependency for checks that are short to write by hand.

## Consequences

- Adding a unit requires no CLI change.
- Schema changes bump `schemaVersion` and need a migration.

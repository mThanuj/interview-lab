# ADR-0004: Progress store as versioned JSON

- **Status:** Accepted, 2026-12-28

## Context

Progress must be local, inspectable without AI, version-controllable if the learner chooses, and never silently lost.

## Decision

- A JSON file at `.lab/progress.json`, with `schemaVersion`.
- `.lab/` is git-ignored by default.
- Writes go to a temp file, then rename over the original. A backup is kept before any migration.
- An unreadable file is moved aside as `progress.json.corrupt-<timestamp>`. The CLI refuses to write until the owner resolves it.
- Each schema version has a golden fixture and a migration function, and tests cover both.

## Consequences

- No database server, and no account.
- Learners who sync progress commit `.lab/` to their own fork, which makes it public if the fork is public. The docs state this.

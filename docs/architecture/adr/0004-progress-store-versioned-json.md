# ADR-0004: Progress store as versioned JSON

- **Status:** Accepted, 2026-12-28

## Context

Progress must be local, inspectable without AI, version-controllable if the learner chooses, and never silently lost.

## Decision

- A JSON file at `.lab/progress.json`, with `schemaVersion`.
- `.lab/` is git-ignored by default.
- Writes go to a temp file in the same directory (fsynced), then an atomic rename over the original. A lock file (`progress.json.lock`) and an in-process lock serialise read-modify-write.
- An older schema is migrated in memory on load. The first write after that keeps the original bytes as `progress.json.bak-v<n>`, and never replaces an existing backup.
- A file that cannot be parsed or fails validation is **left in place**. A copy is kept as `progress.json.corrupt-<epoch-millis>` (one per distinct content). Every read and write then fails with a clear message until the owner fixes or removes the file. This replaces the earlier wording "moved aside": moving the file would let the next write silently start from empty.
- A file with a newer schema version is refused and never modified.
- The schema is strict (Independent Review 002, F-009): every field is required, there are no defaults for missing or null collections, duplicate JSON keys and fractional counts are rejected, unit identifiers must be valid, and an attempt whose outcome contradicts its counts is rejected. The only default ever supplied is by a documented migration (version 1 to 2 adds `skipped: 0`). Only a path with nothing at all is "absent"; a directory or dangling link is an I/O error, never empty progress.
- Every byte is written to the temporary file, and the file is forced to disk, before the atomic rename (F-010).
- Schema version 2 adds `skipped` to every attempt. See ADR-0009.
- The file stores facts only (start time, attempts, highest hint level, solution viewed). Status and revision dates are derived (see `docs/curriculum/MASTERY_RULES.md`).
- Each schema version has a golden fixture and a migration function, and tests cover both.

## Consequences

- No database server, and no account.
- Learners who sync progress commit `.lab/` to their own fork, which makes it public if the fork is public. The docs state this.

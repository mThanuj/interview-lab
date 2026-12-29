# ADR-0009: Method-level verification scope and progress integrity

- **Status:** Accepted, 2026-12-28 (Independent Review 002, F-007 to F-012). Extends ADR-0004 and ADR-0008.

## Context

Review 001 made a verdict depend on the run that produced it, but a verdict still only required each test *class* to produce one case. A Maven method filter (`-Dtest=Class#method`) produces consistent, passing, small reports, so one passing test per class was reported COMPLETE. On the progress side, an attempt could record an outcome its counts contradicted, a document with a missing or null collection was read as empty data, and a store write assumed one `write()` call stores every byte.

## Decision

### Verification scope (F-007, F-011)

- The scope of a run is a **plan of test methods** (`ExpectedTest`: class, method, kind), derived from the test sources with the JDK parser, never from the reports being judged. Selection mirrors each Maven profile's tag expressions per method, including `@Nested` classes and method-level `@Tag` (`VerificationMode`). A test compares the mode definitions with the module POM.
- The classifier requires every planned test in the reports: exactly one case for a plain `@Test`, exactly `1..n` for `@RepeatedTest(n)` with a literal `n`, and at least one gap-free, duplicate-free invocation `1..k` for tests whose count is only known at run time (parameterized, factory, template, non-literal repeat). Otherwise the verdict is `UNVERIFIED`. Surefire's declared test count is only used to detect a damaged report, because a filtered run declares exactly what it ran.
- **Limitation, by design:** for run-time-generated invocations a run that stopped after the first k invocations cannot be distinguished from a complete one. The report carries a caveat; exercise authors should prefer plain `@Test` or `@RepeatedTest(literal)` for completion-critical checks. Method names must be unique in a class and test classes must not inherit tests, because the parser cannot resolve either; the planner rejects both loudly.
- Disabled methods stay in the plan, so they appear as skipped and prevent completion.
- Only classes that declare tests are required. A helper, generator, fixture, or oracle class (of any type: class, record, enum, interface) is compiled but never required. Scripts obtain the plan from `TestPlanTool` and pass it to `ReportCheck` as a plan file; no script derives test classes from file names.

### Attempt integrity (F-008)

- `Attempt` rejects counts that contradict the outcome: COMPLETE needs `passed >= 1` and no incomplete, incorrect, or skipped; INCORRECT needs `incorrect >= 1`; INCOMPLETE needs `incorrect == 0` and `incomplete + skipped >= 1`.
- **Skipped is stored explicitly** (schema version 2). Folding skipped into `incomplete` would hide why an attempt was incomplete, and omitting it would make "COMPLETE with a skipped required test" unrepresentable only by convention. Migration 1 to 2 gives old attempts `skipped = 0`, the one documented default.
- `VerdictMapping` is the single mapping from verdict to attempt. COMPLETE, INCOMPLETE and INCORRECT map to the same-named outcome with the counts unchanged. **UNVERIFIED maps to nothing**: it is never recorded and `ProgressFile.withVerification` returns the same object, so it cannot start a unit, complete it, or disturb the revision schedule.
- A new attempt's `assisted` flag must equal the unit's hint and solution history; `withVerification` takes it from there. A unit rejects an assisted attempt when no hint or solution was ever viewed.

### Strict deserialization (F-009)

- Every field is required. There are no silent defaults for missing or null collections. Duplicate JSON keys are rejected. Unit identifiers must match the curriculum pattern (`UnitIds`, checked against every real `unit.yaml`). Fractional numbers where integers belong are rejected. A malformed document is `CORRUPT`: it is left in place, a copy is kept, and no update runs.
- Only a path with nothing at all (not even a dangling link) is "absent" and reads as empty progress. A directory, an unreadable file, or a dangling link is an I/O error.

### Complete writes (F-010)

- The temporary file is written with `writeFully`, which loops until the buffer is empty and fails a channel that stops accepting bytes. It is forced to disk only after every byte is written, then closed, then atomically moved. A `ChannelOpener` seam lets a test reproduce partial writes deterministically.

### Ordering (F-012)

- Attempts with equal instants (even written differently) keep their **recording order**; the later recorded attempt wins. This is the documented tie-breaker, and a test pins it, including after a write and reload.

## Consequences

- A learner who runs one test method with `-Dtest` gets `UNVERIFIED`, not progress. The CLI will use the same plan for the Maven run and for `VerificationRequest`.
- Progress files written before this change (schema 1) are migrated on first write, keeping a backup; a schema 1 attempt that already contradicts its outcome is refused as corrupt, not repaired.
- `lab-progress` now depends on `lab-verify`, and `lab-curriculum` on `lab-verify`. `lab-verify` still depends on nothing.

## Update (2026-12-29)

Independent Review 003 extended this design: invocation-index validation is bounded, a verdict carries its scope, and progress is recorded only against an expected scope (ADR-0010). `ProgressFile.withVerification(id, report, profile, at)` described above no longer exists; its replacement is `withVerification(report, expectedScope, expectedRunId, at)`.


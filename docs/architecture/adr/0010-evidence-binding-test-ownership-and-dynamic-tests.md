# ADR-0010: Evidence binding, test ownership, and dynamic-test policy

- **Status:** Accepted, 2026-12-29
- **Context:** Independent Review 003 (F-013 to F-016). Builds on ADR-0008 (run identity) and ADR-0009 (method-level scope).

## Context

ADR-0008 and ADR-0009 made a *verdict* trustworthy: it is computed from fresh reports for exactly the tests a plan lists. The progress API still accepted a verdict plus a separately supplied unit id and profile, so nothing stopped a caller recording a quick, stress, reference, or another unit's result as full mastery. The plan itself came from the unit's `tests.selectors`, so a published test class that no unit selected was never run for any learner and nothing said so. And tests whose invocations are generated at run time were allowed to count towards completion although their coverage cannot be established.

## Decision

### 1. A verdict carries the scope it was computed for (F-013)

`VerificationRequest` has a `subject` (a unit id for learner runs). `VerificationScope(subject, mode, planDigest, testCount, exact)` is derived from it, and `VerdictReport` carries `runId` and `scope`. `planDigest` is the SHA-256 of the sorted canonical plan lines (`class`, `method`, kind, invocations), so two different plans never share a scope.

`ProgressFile.withVerification(report, expectedScope, expectedRunId, at)` is the only public way to record a result. The unit is `expectedScope.subject()` and the tier is derived from `expectedScope.mode()`; neither is a separate argument, so they cannot contradict the evidence. It throws `EvidenceMismatchException` (an `IllegalArgumentException`) when:

- the report's scope is not equal to the expected scope (another unit, another tier, or another plan);
- the report's run id is not the one that was started;
- the expected mode is not a learner tier (`reference-verify` and the default build can never become progress);
- the subject is not a valid unit id;
- the tier is `FULL` and the plan is not exact (decision 4).

Binding is checked before the UNVERIFIED shortcut, so a mismatched report is an error whatever its verdict. An UNVERIFIED report that does match returns the same `ProgressFile`: it changes nothing. `ProgressFile.withAttempt` is now package-private. The CLI derives the expected scope from the curriculum and the requested tier, never from the report it is recording.

### 2. Invocation indices are bounded (F-014)

`SurefireVerdicts` validates invocation numbers with work proportional to the number of cases in the report, never to an index's size: an index of more than nine digits is invalid; `[0]` is reported; missing invocations are counted arithmetically and only the first ten are listed. `Attempt` checks `incomplete == 0 && skipped == 0` rather than summing counts, so counts near `Integer.MAX_VALUE` cannot overflow.

### 3. Every published exercise test class has one owner (F-015)

`TestOwnershipChecker`, run by `CurriculumValidator`, reports:

| Code | Meaning |
|---|---|
| `UNSELECTED_TEST_CLASS` | a test class under `src/test/java` that no unit selects and that is not declared shared |
| `TEST_SELECTED_BY_MULTIPLE_UNITS` | more than one unit selects it |
| `TEST_OUTSIDE_UNIT_PACKAGE` | a unit selects a class outside its `starter.package` |
| `INVALID_TEST_OWNERSHIP` | a bad `shared-tests.yaml`, a shared class that does not exist or is also selected, or a test source that cannot be read |
| `SELECTED_TEST_NOT_EXERCISE` | a test that learner verification runs but reference verification (tests tagged `exercise`) does not, so the reference never proves it passable |

A class that is deliberately module-level is declared in `modules/<module>/shared-tests.yaml` (`schemaVersion: 1`, `shared: [{class, reason}]`). Shared tests run in reference verification and never count towards any unit's mastery. Helper classes (no test methods) need no owner. Learner-written tests under `src/test/learner/java` are not published tests.

### 4. Dynamic tests cannot be completion evidence (F-016)

The planner counts a `@ParameterizedTest` exactly when its arguments are written out in the source: one argument-source annotation, and it is a `@ValueSource` or `@CsvSource` holding a literal array (a literal count, a non-blank literal row each). Such a test is planned as `REPEATED` with that count and held to the same exact-invocation rule as `@RepeatedTest`. Anything else (`@MethodSource`, `@EnumSource`, null or empty sources, several sources, a text block, a constant, an empty array, `@TestFactory`, `@TestTemplate`, a non-literal `@RepeatedTest`) stays `DYNAMIC`, and its coverage cannot be established.

- `VerificationScope.exact` is false when a plan holds a `DYNAMIC` test; progress rejects such evidence for the `FULL` tier. The quick and stress tiers never decide completion, so they may carry it.
- The validator reports `UNVERIFIABLE_COMPLETION_TEST` for any `DYNAMIC` test in a unit's full plan, so it fails at authoring time, before a learner meets it.
- The classifier caveat remains for the quick and stress tiers and for module-level shared tests.
- jqwik properties stay unadopted (OD-005). Before one may sit in a completion plan, a fixture of real jqwik report output must show a countable, gap-detectable shape, or its trial count must be fixed and asserted.

## Alternatives rejected

- **Keep `(id, report, profile)` and add checks.** Any signature that takes the profile and the evidence separately lets a caller disagree with itself. Deriving both from one expected scope removes the possibility.
- **Hash only the report.** It would prove integrity, not that the report was for this unit and tier.
- **Count dynamic invocations from the run.** That is the very number the plan must provide independently.
- **Reject all parameterized tests.** Literal sources are exactly countable, and rejecting them would push authors to copy-pasted `@Test` methods.

## Consequences

- A CLI bug, a script, or a future caller cannot turn a quick, stress, reference, or foreign result into mastery: it is an exception with a message, and nothing is written.
- Adding a test class means selecting it in a unit or declaring it shared; otherwise `lab doctor` and the default build fail.
- Authors of a unit must keep parameterized completion tests literal, or tag them `stress`, or split them.
- `lab-verify` gains no dependencies; `lab-progress` and `lab-curriculum` use `VerificationScope`.
- Still not verified: a learner who forges reports or edits the progress file (ADR-0008, ADR-0009), Windows, jqwik, PIT, assessment execution, `UNCOVERED_FAILURE`.

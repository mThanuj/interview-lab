# Independent Review 003: findings and resolution

Baseline reviewed: commit `7e58f81`. This report is a historical record of what the review found and what was done. Current repository status is in `docs/planning/PROGRESS.md`.

All results come from runs on 2026-12-29 on macOS with Temurin 25 and Maven wrapper 3.9.16, run offline (`-o`). They have not been run on Windows. The resulting commit `eb8eb58` passed both GitHub workflows on 2026-12-29 (`CI` run 52425367690; `Verification` run 52425367686, all four jobs including the new `cli` job). Review 002's own commit `7e58f81` did pass both GitHub workflows (`CI` run 52419079027 and `Verification` run 52419079021). Confirmed defects were fixed test-first where the old code could be run; where a test was written against a behavior that did not yet exist, the test failed to compile or failed on assertion before the fix (stated per finding).

## Confirmed versus rejected

| Finding | Verdict | Summary |
|---|---|---|
| F-013 evidence not bound to its context | **Confirmed by inspection and by a new test shape** | `ProgressFile.withVerification(id, report, profile, at)` took the unit and the profile as separate arguments and never looked at where the report came from. A `learner-quick` report recorded with `Profile.FULL`, a `reference-verify` report, or another unit's report was accepted and could complete a unit. A `VerdictReport` did not even carry which unit, mode, or run it was for. |
| F-014 invocation-index validation | **Partly confirmed** | The index parse was `Integer.parseInt` on any digit string: a 10-digit index threw `NumberFormatException` out of the classifier, and the missing-index loop was proportional to the highest index (a `[999999999]` case walked a billion numbers and built a list of the missing ones). `[0]` was not reported. The `incomplete + skipped < 1` check in `Attempt` overflows for counts near `Integer.MAX_VALUE` and rejected a valid INCOMPLETE attempt (reproduced: the new overflow test failed with "an INCOMPLETE attempt needs incomplete or skipped tests" before the fix). A report with enormous counts is implausible in practice; the guard is cheap and the behavior was wrong. |
| F-015 `UNSELECTED_TEST_CLASS` | **Confirmed** | Stated as a suggested follow-up in `KNOWN_LIMITATIONS.md` since Review 002; nothing enforced it. The real repository has no such class today (6 test classes, all selected, all in their unit's package), so this closes a gap rather than fixing a present failure. |
| F-016 dynamic-test coverage | **Confirmed** | The classifier already carried a caveat for dynamic tests, but nothing stopped a unit's completion plan from containing one, and a literal `@ParameterizedTest` that could be counted exactly was treated as unbounded. The limitation was documented, not enforced. |

## Root causes

- **F-013:** the API took two facts (profile and unit) that belong together, from the caller, and the verdict object did not say what it was a verdict *of*.
- **F-014:** the sequence check assumed small, sensible indices. Counts were summed as `int`.
- **F-015:** the plan derives from `tests.selectors`, which is the learner-facing list; nothing compared it with what the module actually publishes.
- **F-016:** the dynamic-test limitation was a note in the verdict, not a rule in the plan or in progress.

## Resolution

- **F-013** (ADR-0010 §1): `VerificationRequest` has a `subject`; `VerificationScope(subject, mode, planDigest, testCount, exact)` is derived from it; `VerdictReport` carries `runId` and `scope`. `ProgressFile.withVerification(report, expectedScope, expectedRunId, at)` derives the unit and the tier from the expected scope, rejects a report whose scope or run id differs, rejects a mode that is not a learner tier, and checks all of that before the UNVERIFIED shortcut. `withAttempt` is package-private. The CLI computes the expected scope from the curriculum, not from the report.
- **F-014** (§2): sequence validation is proportional to the number of cases in the report. `Attempt` uses `incomplete == 0 && skipped == 0`.
- **F-015** (§3): `TestOwnershipChecker`, `shared-tests.yaml`, five violation codes, run by `CurriculumValidator`.
- **F-016** (§4): literal `@ValueSource`/`@CsvSource` parameterized tests are planned exactly; every other dynamic test is `DYNAMIC`, makes the scope inexact, is refused as full-tier evidence by progress, and is a validator violation (`UNVERIFIABLE_COMPLETION_TEST`) in a unit's full plan.
- **Phase 4 tasks 3 to 6** were built in the same change (the review asked for the F-013 integration tests during CLI integration): `cli/lab-cli` with `list`, `status`, `due`, `doctor`, `start`, `hint`, `solution`, `test`, `verify`; `./lab`, `lab.cmd`; `tooling/scripts/cli-check.sh`. See ADR-0005 (update).

## Regression tests introduced

| Area | Test class | What it pins |
|---|---|---|
| F-014 | `lab-verify` `InvocationIndexTest` | contiguous, single, empty; index zero; above the counted bound; missing indices counted (`[1, 2]`) and listed (`[2, 3]`); duplicates; mixed numbered and unnumbered; `[999999999]` answers in under two seconds with a short message; a counted bound of `Integer.MAX_VALUE`; ten-digit and overflowing indices; 20,000 invocations in under five seconds |
| F-014 | `AttemptConsistencyTest` (+1, and the oracle changed to avoid summing) | counts at `Integer.MAX_VALUE` in every outcome |
| F-013 | `lab-progress` `EvidenceBindingTest` | the five scenarios at API level (quick recorded as quick and never completes; a quick or reference report presented as the full run; another unit's report; UNVERIFIED leaves progress untouched, and a mismatched UNVERIFIED is still an error), a foreign run id, a subject that is not a unit id, dynamic plans, digest stability and sensitivity |
| F-013 | `VerdictMappingTest` (rewritten to the new API) | verdict-to-attempt mapping with bound evidence |
| F-013 | `cli/lab-cli` `LabCliTest` (23 tests, fake Maven over the real curriculum and test sources) | the five integration scenarios end to end (full verification records completion; a quick result is never full; a wrong-tier or reference-stamped run is UNVERIFIED and records nothing; one unit's reports cannot complete another; an UNVERIFIED run leaves completed mastery as it was), exit codes 0/1/2/3/4, fresh run ids, progressive hints and assistance, solution confirmation, `status`, `due`, `doctor`, corrupt progress left alone |
| F-016 | `ModuleTestPlanTest` (+3) | literal value and csv sources counted; nine kinds of parameterized test that stay `DYNAMIC` |
| F-015, F-016 | `TestOwnershipCheckTest` (20) | valid associations, helpers, learner-only tests, shared tests, orphan test class, an orphan in a module with no unit, nested classes, double selection, wrong package, bad `shared-tests.yaml` (missing class, no reason, shared and selected, malformed, wrong schema, unknown key), untagged selected test, unparsable test, dynamic and literal parameterized tests in the full plan and in the stress tier |
| All | `RepositoryCurriculumTest` | the real repository still validates with zero violations under the new checks |
| F-013 | `tooling/scripts/cli-check.sh` | the CLI, with real Maven, on a throwaway copy |

## Evidence

All rows are **verified here** (Temurin 25, Maven wrapper 3.9.16, offline `-o`, macOS) unless marked otherwise.

| Command | Result |
|---|---|
| `./mvnw -o -B verify` (default, all modules) | BUILD SUCCESS. lab-support 1, lab-verify 94, lab-curriculum 143, lab-progress 160, lab-cli 23 tests, 0 failures. The real repository validates with zero violations under the new ownership and dynamic-test checks |
| `tooling/scripts/reference-verify.sh 020-data-structures` | `COMPLETE passed=63`, exit 0 |
| `tooling/scripts/verdict-trust-check.sh 020-data-structures` | a run of 6 of 63 required tests is `UNVERIFIED` (exit 4) |
| `tooling/scripts/learner-tests-check.sh 020-data-structures` | passes (all four stages) |
| `tooling/scripts/cli-check.sh` | real Maven through `./lab`: starter code `INCOMPLETE` exit 2; reference solution quick `COMPLETE` (26 tests, unit stays in progress), full `COMPLETE` (31 tests, unit complete), stress `COMPLETE` (3 tests, status unchanged) |
| `tooling/scripts/negative-controls.sh 020-data-structures` (`reference-verify`) | 31 controls, 0 not killed |
| `tooling/scripts/negative-controls.sh 020-data-structures learner-verify` | 31 controls, 0 not killed |
| Fault injection on the new logic (31 mutants, `/tmp/mutants3.py`, not committed) | 29 killed, 2 not: **C11** (a `textBlock` check) was dead code, since a text-block annotation has no `value` array to count, so the branch was deleted; **L4** (the CLI taking the expected scope from the report) is not distinguishable through the CLI, because `classify` builds the report's scope from the same inputs, and is covered at the API level instead (mutants P16 and P17, killed by `EvidenceBindingTest`). Four mutants first survived (V13, P22, C11, L4); V13 and P22 led to the new `VerificationScopeTest` and a direct mapping test, then were killed |
| Red before green | the `Attempt` overflow test failed on the old `incomplete + skipped < 1` and passed after the fix (observed). The binding, ownership, and CLI tests were written against APIs that did not exist, so their red state was a compile failure, not an assertion failure |
| GitHub Actions for Review 002's `7e58f81` | `CI` and `Verification` both succeeded (recorded) |

**Not verified:** this change on GitHub Actions (until pushed), Windows, `lab.cmd`, online Maven, jqwik, PIT, assessment execution, `UNCOVERED_FAILURE`, and a learner who forges reports or the progress file.

## Still tracked, not built

jqwik (a fixture of real jqwik report output is required before property tests can be completion evidence, ADR-0010), PIT mutation testing, assessment execution, the `UNCOVERED_FAILURE` check (OD-005), Windows verification (`lab.cmd` has never been run), online Maven, and the forged-evidence limit (ADR-0008).

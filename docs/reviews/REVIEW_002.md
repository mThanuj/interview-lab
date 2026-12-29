# Independent Review 002: findings and resolution

Baseline reviewed: commit `c6d6fc3`. This report is a historical record of what the review found and what was done. Current repository status is in `docs/planning/PROGRESS.md`.

All results come from runs on 2026-12-28 and 2026-12-29 on macOS with Temurin 25 and Maven wrapper 3.9.16, run offline (`-o`) because the Maven cache already held the plugins. They have not been run on Windows. The resulting commit `7e58f81` passed both GitHub Actions workflows (`CI` run 52419079027 and `Verification` run 52419079021, all jobs), recorded on 2026-12-29. The work followed the test-first workflow: regression tests were written for each finding and, where the old code could be run, shown to fail against it first.

## Confirmed versus rejected

| Finding | Verdict | Summary |
|---|---|---|
| F-007 complete execution within test classes | **Confirmed, reproduced** | The classifier only required each test class to have one case. A real Maven run filtered to one method per class (6 of 63 tests) was reported `COMPLETE passed=6` by the baseline classifier. The new classifier reports `UNVERIFIED` and names the missing tests. |
| F-008 attempt outcome consistency | **Confirmed** | `Attempt` accepted any counts for any outcome. The fixtures themselves built contradictory attempts (for example `INCOMPLETE` with `passed=1, incomplete=0`). Skipped tests had no representation. Assistance was supplied by the caller. |
| F-009 silent loss in deserialization | **Confirmed, reproduced** | Against the baseline, 12 of 28 new validation tests failed: a missing `units` or `attempts`, an explicit null collection, duplicate keys, invalid unit identifiers, and missing nested fields were all accepted, and an update would then have overwritten the file. The new tests also found one case the review did not list: fractional counts (`5.5`) were coerced to integers. |
| F-010 incomplete progress file writes | **Confirmed by inspection** | `out.write(buffer)` was called once and its return value ignored. `FileChannel.write` may write less than offered. No test could reproduce it before a seam existed, so this is not "reproduced against the old code"; the deterministic tests and a mutant that restores single-write behavior (killed) are the evidence. |
| F-011 executable test discovery | **Confirmed, reproduced** | Both scripts treated every `.java` file under the test tree as a required test class. With a plain helper in the tree, the baseline script returned `UNVERIFIED` with `passed=63` and the problem "required test class ...support.Matrices did not run". |
| F-012 ordering and documentation | **Partly confirmed, partly rejected** | *Ties:* behavior was already deterministic (a stable sort keeps recording order), but `MASTERY_RULES.md` said results do not depend on recording order, which is false for equal timestamps. Confirmed as a documentation defect. *Quick tier:* **rejected as a limitation.** My Review 001 statement that `NC-DS-ARRAY-002-09` "is not killed by the completion check" was wrong, because `learner-verify` includes the quick tier. Execution evidence is below. |

## Root causes

- **F-007:** completeness was defined as "the class appeared in a report", and the only count available (Surefire's declared total) describes what a run did, not what it should have done. The plan of required tests did not exist as data.
- **F-008:** the model validated each field on its own and never the relation between outcome and counts. Test helpers wrote whatever counts compiled.
- **F-009:** the record constructors defaulted null collections, and the mapper was lenient about missing creator properties, duplicate keys, and float-to-int coercion, so "malformed" and "empty" were indistinguishable.
- **F-010:** the write assumed one `write()` call stores everything.
- **F-011:** test classes were derived from file names, not from what the files declare.
- **F-012:** the doc was written for the distinct-time case; and the quick-tier note was an inference ("the full tier does not check validation order") that forgot `learner-verify` also runs the quick tier. It was never checked by running `learner-verify`.

## Regression tests introduced

| Area | Test class (tests) | What it pins |
|---|---|---|
| F-007 | `lab-verify` `MethodLevelVerdictsTest` (31) | one test of several, filtered run across every class, missing methods, duplicate cases masking a missing one (also across report files), repeated tests (gap, early stop, duplicate, extra, un-numbered), dynamic tests (gap, missing first, duplicate, the documented cut-short limitation and its caveat), an empty plan, and real Surefire 3.7.0 output for plain, repeated, parameterized, factory, nested, disabled, `TestInfo`, and `@DisplayName` tests |
| F-007 | `TestPlanFileTest` (5), `ReportCheckTest` (+4) | plan file format, duplicates rejected, missing or malformed plan file is a usage error |
| F-007, F-011 | `lab-curriculum` `ModuleTestPlanTest` (19) | helper classes of every type are never required; test kinds; disabled methods stay in the plan; nested classes; method-level tags; overloaded names, inheritance, `@Tags`, and unparsable sources rejected; the real module's plan has 63 / 58 / 46 / 5 tests for reference-verify / learner-verify / learner-quick / learner-stress, equal to what Maven ran |
| F-007 | `VerificationModeTest` (3), `TestPlanToolTest` (1) | the mode definitions equal the module POM's profiles; the plan format round-trips |
| F-007 | `verdict-trust-check.sh` | with a real Maven run, a method filter keeping one test per class is `UNVERIFIED` (exit 4) |
| F-008 | `AttemptConsistencyTest` (15) | every outcome and count combination 0..2 is accepted exactly when it matches the rules (243 cases), assistance consistency |
| F-008 | `VerdictMappingTest` (11) | the verdict-to-attempt mapping, UNVERIFIED leaves progress as it was and cannot complete, start, or relapse a unit, assistance is taken from hint and solution history |
| F-008 | `MigrationTest` (8), golden `progress-v2.json` | schema 1 to 2, a contradictory v1 attempt is refused, not repaired |
| F-009 | `ProgressValidationTest` (28) | missing or null collections, null elements, missing fields, duplicate keys, invalid unit ids, contradictory attempts, bad types, absent versus malformed (directory, dangling link); every malformed file is refused, no update runs, and the original bytes are preserved |
| F-009 | `UnitIdsTest` (3) | the pattern, checked against every real `unit.yaml` |
| F-010 | `ProgressWriteTest` (7) | a channel accepting 3 bytes or 1 byte per call still yields the whole document; `force` happens once, after every byte and before the replace; a stalled channel and a mid-write failure leave the original and no temp file |
| F-012 | `MasteryRulesTest` (+6) | equal-instant ties follow recording order (status, stress result, differently written equal instants, after a write and reload); earlier time always wins |

## Implementation changes

- `lab-verify`: `ExpectedTest`, `TestPlanFile`; `VerificationRequest` takes the required tests; `SurefireVerdicts` checks every method and its invocations and returns caveats; `ReportCheck` reads a plan file.
- `lab-curriculum`: the inspector reads nested classes, method kinds, method tags, and disabled methods; `VerificationMode`, `ModuleTestPlan`, `TestPlanTool`; `UnitTestPlan` is method-level.
- `lab-progress`: `Attempt` gains `skipped` and the consistency rules; `VerdictMapping`; `UnitIds`; strict `ProgressFile` and `UnitProgress`; `ProgressStore` with strict parsing, `writeFully`, and a channel seam; schema version 2 with a 1 to 2 migration; `Profile.mode()`; `withVerification`.
- Scripts and CI: `reference-verify.sh` and `negative-controls.sh` take their required tests from `TestPlanTool`; `negative-controls.sh` also accepts mode `learner-verify`; `verdict-trust-check.sh`; the `reference` CI job runs it.
- Test tree: `support/Matrices.java`, a real helper used by `ArrayTraversalFullTest`.
- Docs: ADR-0009, ADR-0004, MASTERY_RULES, TEST_STRATEGY, KNOWN_LIMITATIONS, the authoring standard, the decision log, PROGRESS, the plan, AGENTS.md.

Decisions: skipped counts are stored explicitly rather than folded into `incomplete` (D-039); recording order is the tie-breaker (D-042). Not changed: published starter contracts and learner code.

## Actual verification results

| Check | Result |
|---|---|
| `./mvnw -o -B verify` (default) | BUILD SUCCESS. lab-support 1, lab-verify 73, lab-curriculum 122, lab-progress 142 tests, 0 failures; exercise tests excluded |
| `reference-verify.sh 020-data-structures` | `COMPLETE passed=63`, exit 0, with the `Matrices` helper in the test tree |
| `verdict-trust-check.sh` | "a run of 6 of 63 required tests is UNVERIFIED (exit 4)" |
| `learner-tests-check.sh` | all 4 stages pass |
| `negative-controls.sh 020-data-structures` | pre-flight `COMPLETE` (63); 31 controls, 0 survived |
| `negative-controls.sh 020-data-structures learner-verify` | pre-flight `COMPLETE` (58); 31 controls, 0 survived; `NC-DS-ARRAY-002-09` killed by `ArrayTraversalTest` |
| Baseline comparison | baseline classifier on the 6-of-63 filtered run: `COMPLETE passed=6`; new classifier: `UNVERIFIED`. Baseline script with the helper present: `UNVERIFIED` for "required test class ...Matrices" |
| Fault injection | 30 mutants over the verifier (8), progress (15), and planner (7); all 30 killed. The first run left one alive (an empty plan with a passing learner test returned `COMPLETE`); a regression test was added and the mutant is now killed |

## Remaining limitations

- Run-time-generated invocations (parameterized, factory, template, non-literal repeat) cannot be counted beforehand; a run cut short after the first k invocations looks complete, and the verdict carries a caveat. No published exercise uses them.
- The planner reads sources: overloaded test names, inherited tests, and `@Tags` are rejected, not resolved.
- No check yet requires every exercise test class to be selected by some unit (suggested: `UNSELECTED_TEST_CLASS`).
- No directory fsync after the atomic rename.
- The progress file is a local record; the strict schema stops damage, not a learner editing their own file into a consistent lie.
- Not built, still open commitments (OD-005): jqwik and its report compatibility, PIT mutation testing, assessment execution, `UNCOVERED_FAILURE`. Windows is unverified.
- Phase 4 tasks 3 to 6 (CLI) have not started; they must use `UnitTestPlan` and `VerdictMapping`.

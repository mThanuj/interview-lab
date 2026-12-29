# Independent Review 001: findings and resolution

Baseline reviewed: commit `3408b9d`. This report is a historical record of what the review found and what was done. Current repository status is in `docs/planning/PROGRESS.md`.

All results below come from runs on 2026-12-28 on macOS with Temurin 25 and Maven wrapper 3.9.16, run offline (`-o`) because the Maven cache already held the plugins. They have not been run on Windows or in GitHub Actions yet (see "Not verified").

## Confirmed versus rejected

| Finding | Verdict | Summary |
|---|---|---|
| F-001 false COMPLETE verdicts | **Confirmed** | The classifier counted whatever reports existed. A missing test class, a partial run, a quick run, a stale report, a reference-code report, or a compile failure after earlier passing reports could all give COMPLETE. |
| F-002 oracles and input mutation | **Partly confirmed** | Row aliasing was unchecked (two new controls survived). Oracles were computed after the call under test in several checks. `indexOfFirstNegative` had no unchanged-input check in the exhaustive or sampled tests, so a `verification.yaml` claim overstated what was checked. Eight of ten new input-mutation controls were already killed by existing tests: that part of the finding is **rejected** as a coverage gap. |
| F-003 learner tests not executed | **Confirmed** | `learner-verify` set `groups=exercise`, so untagged learner-authored tests were compiled but never run. Reproduced: a deliberately failing learner test left learner verification at the same 57 tests. |
| F-004 weak metadata validation | **Confirmed** | Test references were matched by substring, so comments, string literals, helper methods, disabled and private methods all counted. Tested, sampled, and stress claims needed no tests, seeds, or trial counts. Controls and mutation metadata were barely checked. |
| F-005 CI and control isolation | **Partly confirmed** | CI ran only `./mvnw verify`: no reference verification, no controls. Controls shared the module's `target` directory with learner builds. The controls script's old kill test read a fresh log per run, so it was not fooled by stale reports, but it could not tell a failing test in the module from a failing unrelated module, and it did not check which tests failed. |
| F-006 documentation out of sync | **Confirmed** | README said Phase 1 with no curriculum; the limitations file said nothing was pushed; test counts and profile descriptions were stale. |

## Root causes

- **F-001:** the classifier treated the reports directory as the evidence and the selectors only as a filter. It had no notion of which run produced a report, in which mode, or from which sources, and no list of tests that *must* have run.
- **F-002:** checks were written call-then-compare, with the oracle reading the same array the method under test could have changed. Aliasing was checked in one 2x2 example only.
- **F-003:** a Surefire `groups` include filter was added to `learner-verify` to separate quick and full tiers. An include filter drops everything untagged, including learner tests.
- **F-004:** the checker was written to catch typos in references, not to establish that a reference is an executable test.
- **F-005:** verification beyond the integrity build had been run by hand and never wired into CI; builds shared one directory.

## Implementation changes

- `SurefireVerdicts` now takes a `VerificationRequest`: the expected mode, a unique run id, the expected main source directory, the **required** test classes, optional learner classes, and Maven's exit code. A report counts only if its `lab.run.id` matches. Counted reports must also carry the expected `lab.verification.mode` and `lab.main.source.directory` (compared after path normalisation), and their declared test count must match their contents. Every required class must have run. Maven's exit code must agree with the test results. Any failed check gives the new verdict **`UNVERIFIED`**, which never counts as progress. Skipped tests give INCOMPLETE. See ADR-0008.
- The domain module POM stamps `lab.run.id`, `lab.verification.mode`, and `lab.main.source.directory` into every Surefire report, and every profile builds in its own directory (`target/<profile>`).
- `learner-verify` now has no include filter: it runs everything except `stress`, so untagged learner tests run.
- `UnitTestPlan` (lab-curriculum) gives, from a unit's selectors and the class tags, the classes each profile must run. The CLI will take its required list from it.
- `ReportCheck` (lab-verify) is a command-line entry point to the classifier for scripts.
- `VerificationChecker` parses test sources with the JDK parser (`TestSourceInspector`) and applies the F-004 rules below.
- Full-tier exercise tests: snapshot first, expected result from the snapshot, then the call; unchanged-input checks everywhere including `indexOfFirstNegative`, sampled tests and the jagged-matrix failure path; row-aliasing and overwrite-independence checks across every rectangular shape and the sampled matrices. One quick test added for the 1x1 and symmetric cases.
- Ten new negative controls (`NC-DS-ARRAY-001-13` to `-16`, `NC-DS-ARRAY-002-10` to `-15`) that modify the input before returning, or return the input or one of its rows.
- `negative-controls.sh` runs every control (and the pre-flight) in its own build directory with a unique run id and accepts a kill only through `ReportCheck`. It prints which test classes killed each control. `reference-verify.sh` does the same for the real overlay. `learner-tests-check.sh` is the F-003 build-level check.
- `.github/workflows/verification.yml`: reference verification and the learner check on every push and pull request; negative controls on pushes to main, weekly, and on demand. `ci.yml` is unchanged.
- Published exercise contracts (the Javadoc of the starters) are **not** changed.

### F-004 rules, now enforced

A test reference must name an enabled, non-private, non-static JUnit test method in a class under `src/test/java` that is tagged `exercise`, not disabled, and listed in the unit's `tests.selectors` (learner-authored tests cannot support a published claim). Selectors must be exact class names that exist, parse, and contain an executable test; wildcards are rejected. `tested`, `sampled`, and `exhaustive` claims must cite tests; `exhaustive` also needs bounds; `sampled` needs a seed that appears in a cited class and a positive trial count; `exhaustive` and `sampled` need at least one cited test in a class tagged `full`; a `stress` claim needs one in a class tagged `stress`. Items need ids and statements and may not be duplicated. Input-domain entries need all four fields and may not repeat a method. Negative controls need ids with the unit's prefix, no duplicates, a defect description, a directory with Java sources whose first line is `// NEGATIVE CONTROL <id>:`, and each source must replace a class that exists in the overlay. Mutation metadata must be `not-run` with no results, or `run` with a tool, date, total, killed, and a score consistent with killed over total.

## Regression tests added

| Area | Tests |
|---|---|
| Classifier (`SurefireVerdictsTest`) | 28, covering missing classes, no reports, partial and truncated reports, quick-mode reports, stale reports, reports without a run id, reference-code reports, wrong sources, skipped tests, Maven compile and infrastructure failures, exit-code disagreement, learner tests, unrelated classes, DOCTYPE rejection |
| `ReportCheck` | 5 |
| `VerificationChecker` (`VerificationCheckTest`) | 59 fixtures; each one is a configuration the old checker accepted or a rule it lacked |
| `UnitTestPlan` | 4, including the real DS-ARRAY-001 plan against the Maven profiles |
| Exercise tests | one new quick test; the full-tier tests were restructured (counted below) |
| Build-level | `learner-tests-check.sh` (4 stages) |

Tests were written first for the classifier and the checker: the 58 initial checker fixtures failed 55 against the old checker before the rewrite.

## Actual results

| Check | Result |
|---|---|
| `./mvnw verify` (default build), offline | BUILD SUCCESS, 6 modules. lab-support 1, lab-curriculum 99, lab-progress 63, lab-verify 33 tests, 0 failures. Data-structures exercise tests excluded |
| `reference-verify.sh 020-data-structures` | `COMPLETE passed=63`, exit 0 |
| `learner-quick`, `learner-verify`, `learner-stress` | fail as intended: 46, 58, and 5 tests, every failure `NotImplementedYet` |
| Real `learner-verify` reports through `ReportCheck`, with the unit's required classes | `INCOMPLETE incomplete=58`, exit 2 |
| The same reports as quick-mode evidence, or under another run id, or the quick reports offered as completion evidence | `UNVERIFIED`, exit 4 |
| `negative-controls.sh 020-data-structures` | pre-flight `COMPLETE passed=63`; 31 controls, 0 survived, each killed by a failing test (class names printed) |
| `learner-tests-check.sh` | passes all 4 stages; with the old `groups=exercise` filter restored it fails at stage 1 |
| Fault injection (not part of the build) | classifier 8 of 8, checker 12 of 12 injected defects each fail at least one test; the store and mastery rules (Phase 4) 12 of 12 |

Two defects were found only because the strict tooling refused to count a result: a doubled slash in the controls script's source path (the first run reported all 31 controls BROKEN, correctly), and bare `java` in the scripts resolving to JDK 21 when `JAVA_HOME` was not exported.

## Observations that remain limitations

- `NC-DS-ARRAY-002-09` (shape checked before nulls) is killed only by the quick-tier class `ArrayTraversalTest`; the full tier does not check validation order. *Correction (Review 002, F-012):* this was reported as a limitation of the completion check, which is wrong. `learner-verify` runs the quick and full tiers, and a real `learner-verify` run kills the control (see `docs/reviews/REVIEW_002.md`).
- The controls are hand-written defects. Mutation testing is not done.
- The `UNCOVERED_FAILURE` check, jqwik, PIT, and the `assessment` profile are not built. They stay open (OD-005).
- Verdicts depend on the run id and mode the module POM stamps. A domain module that does not stamp them cannot produce a COMPLETE verdict. Any new module must copy the properties and Surefire configuration from `modules/020-data-structures/pom.xml`.

## Not verified

- GitHub Actions: `verification.yml` was not run when this report was written. After the push (`6407695`) its first run (id 52336762494) passed all three jobs. The three scripts it calls were also run locally, offline.
- Windows: the scripts are bash. `lab.cmd` and a Windows run of any script are unverified.
- Online Maven: runs here used `-o`. The online `learner-verify` run from the owner's terminal (earlier in Phase 3) predates these changes.

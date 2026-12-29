# Independent Review 004: findings and resolution

Baseline reviewed: commit `0569e36`. This report is a historical record of what the review found and what was done. Current repository status is in `docs/planning/PROGRESS.md`.

All results come from runs on 2026-12-29 on macOS with Temurin 25 and Maven wrapper 3.9.16, run offline (`-o`). They have not been run on Windows. The resulting commit `4252f4c` passed both GitHub workflows on 2026-12-29 (`CI` run 52455208489; `Verification` run 52455208448). The guarantees from Reviews 001 to 003 (run identity, method-level scope, evidence binding, test ownership, the dynamic-test policy) are unchanged and their regression tests still pass.

## Confirmed versus rejected

| Finding | Verdict | Summary |
|---|---|---|
| F-017 exercise-level isolation (High, phase blocker) | **Confirmed with real Maven** | Reproduced on the baseline code in a throwaway copy: with only DS-ARRAY-001 implemented (its package copied from the reference) and DS-ARRAY-002 left as a starter, `./lab verify DS-ARRAY-001` printed `UNVERIFIED passed=31 ...` and `problem: Maven exited with 1 but no counted test failed`, exit 4. All 31 of A's required tests passed. Maven still failed because it ran B's unfinished tests too. The classifier was right to refuse; the runner selected the wrong tests. |
| F-018 curriculum ordering (Medium) | **Confirmed** | `Catalog` sorted units by id. A new CLI test with ids that contradict the directory order (`DS-ZZZ-001` before `DS-AAA-001`) failed against the old code, listing `DS-AAA-001` first. Nothing rejected two sibling directories with the same prefix or levels out of sequence. |
| F-019 actionable diagnostics (Medium) | **Confirmed** | A non-COMPLETE verdict printed only counts. The failed tests, their messages, and the log location were not shown; the learner had to read Surefire XML. |

## Root causes

- **F-017:** the plan was unit-scoped, but `ProcessMavenRunner` built a module-wide Maven command. Two parts of the system disagreed about what "this verification" covered. Learner tests had no owner at all: every learner test in the module ran.
- **F-018:** two ordering systems existed (the validator's directory conventions and the CLI's id sort), and only the first was intended.
- **F-019:** the classifier reduced each test case to a count and discarded the failure text.

## Resolution (ADR-0011)

- **F-017:**
  - `VerificationService` derives the test classes from the tier's required plan, plus the learner tests the unit owns (full tier only). `ProcessMavenRunner.command` passes them as `-Dtest=C,C$*,...` with `-Dsurefire.failIfNoSpecifiedTests=false` (so upstream `-am` modules with none of those tests do not fail).
  - An empty class list throws rather than reaching Maven, because an empty filter would run the whole module.
  - `LearnerTestOwnership` assigns learner tests by the unit's starter package directory. A file there that declares another package stops the run before Maven starts. Learner tests in no unit's package are ignored and reported by `lab doctor`.
  - `OVERLAPPING_UNIT_PACKAGE` rejects equal or nested starter packages within a module.
  - The real-Maven check found a second defect, fixed test-first: a failing `@Nested` class of a learner's own test (`MineTest$Inner`) was not counted, so the run was UNVERIFIED instead of INCORRECT. `SurefireVerdicts` now counts nested classes of owned learner classes, matching the exact owner plus `$`.
  - The plan, `VerificationScope`, run id, freshness, and completeness checks are unchanged.
- **F-018:** `CurriculumOrder` is the single order: numeric directory prefixes (domain, level, topic, subtopic, unit), then the relative path written with `/`, then the id. `UnitLoader` returns units in that order and `Catalog` no longer sorts. A unit outside the five-level layout sorts last. New validator codes: `AMBIGUOUS_ORDER` and `LEVEL_ORDER_MISMATCH`. `DIR_ORDER_MISMATCH` (prefix equals `order`) and `DUP_ORDER` are kept.
- **F-019:**
  - `TestFinding` records each failed, stubbed, or skipped counted test: class, method with invocation index, exception type, a bounded message, expected and actual values parsed from `expected: X but was: Y`, the test's line, and the first non-framework frame. `VerdictReport` keeps at most 50 findings plus an omitted count.
  - `Diagnostics` prints `incorrect`, `not implemented yet`, and `skipped` sections (at most ten tests), the Maven log and Surefire report locations for every non-COMPLETE verdict, and for UNVERIFIED the first `[ERROR]` lines of the build, with compile errors named. Nothing from reference solutions is printed, and hints are offered, not shown.
- **`tooling/scripts/cli-check.sh`** was rewritten. It implements one exercise at a time, from the reference or from a negative control, while the other stays a starter, and checks the eleven scenarios the review lists. The whole-reference-tree run is kept as an extra scenario, not the only one.

## Regression tests introduced

| Area | Test | What it pins |
|---|---|---|
| F-017 | `cli/lab-cli` `ProcessMavenRunnerTest` (6) | the exact command: `-pl modules/<m> -am`, profile and run id, the `-Dtest` list with `$*` nested patterns, `failIfNoSpecifiedTests=false`, extra arguments after ours and before the goal, an empty list refused, an argument list rather than a shell string |
| F-017 | `LabCliTest` (31, +8 for F-017/F-018) | per-tier test classes (quick: the quick class only; full: quick + full + owned learner tests; stress: the stress class only); owned learner test failures count as INCORRECT; unowned learner tests ignored and reported by `doctor`; a package mismatch stops before Maven with exit 4; verifying one unit never changes another's progress; an empty tier is refused |
| F-017 | `lab-curriculum` `LearnerTestOwnershipTest` (12) | ownership by package directory, sub-packages, helpers, stress-tagged tests, lookalike and foreign packages (problem, not owned), unreadable files, unowned files, equal and nested starter packages (`OVERLAPPING_UNIT_PACKAGE`) |
| F-017 | `lab-verify` `FindingsTest` (4 of 24) | nested classes of an owned learner class are counted (failing gives INCORRECT, passing is counted), a nested class of an unowned class and a lookalike prefix stay ignored |
| F-018 | `CurriculumOrderTest` (12) | non-sequential ids; several domains, levels, topics, subtopics; 50 shuffled discovery orders; numeric not textual prefixes; ambiguity at every level; level progression and gaps; `DIR_ORDER_MISMATCH` still reported; bad layouts last; equal keys ordered by path not id |
| F-018 | `LabCliTest.listFollowsTheCurriculumOrderNotTheUnitIds` | `lab list` order (red against the old `Catalog`) |
| F-019 | `FindingsTest` (20 of 24) | stub, wrapped stub, incorrect with expected and actual, multi-line AssertJ messages, locations, skipped, parameterized `many(int)[2]`, several failures in a stable order, counts agree with findings, missing reports, uncounted classes, huge messages, many short lines, long traces, a 1000-failure cap |
| F-019 | `DiagnosticsCliTest` (12), `DiagnosticsTest` (8) | every verdict category, UNVERIFIED with compile errors, empty and binary logs, the log named for every non-COMPLETE verdict, bounded output (25 findings list 10 plus "15 more"), hostile log text, no solution revealed, hint offered not shown |
| All | `tooling/scripts/cli-check.sh` | the eleven isolation scenarios with real Maven (below) |

## Evidence

All rows are **verified here** (Temurin 25, Maven wrapper 3.9.16, offline `-o`, macOS) unless marked otherwise.

| Command | Result |
|---|---|
| F-017 reproduction on the baseline code (throwaway copy, A implemented, B a starter, `./lab verify DS-ARRAY-001`) | `UNVERIFIED passed=31`, "Maven exited with 1 but no counted test failed", exit 4 |
| `./mvnw -o -B verify` (default, all modules) | BUILD SUCCESS. lab-support 1, lab-verify 118, lab-curriculum 167, lab-progress 160, lab-cli 57 tests; 0 failures, 0 errors, 0 skipped. The real repository validates with zero violations under the new checks |
| `tooling/scripts/reference-verify.sh 020-data-structures` | `COMPLETE passed=63`, exit 0 |
| `tooling/scripts/verdict-trust-check.sh 020-data-structures` | a run of 6 of 63 required tests is `UNVERIFIED` (exit 4) |
| `tooling/scripts/learner-tests-check.sh 020-data-structures` | passes (all four stages) |
| `tooling/scripts/negative-controls.sh 020-data-structures` (`reference-verify`) | 31 controls, 0 not killed |
| `tooling/scripts/negative-controls.sh 020-data-structures learner-verify` | 31 controls, 0 not killed |
| `tooling/scripts/cli-check.sh` (`LAB_MAVEN_ARGS=-o`) | passes: all eleven scenarios below plus the starter and whole-reference-tree scenarios, real Maven through `./lab` |
| Fault injection on the Review 004 logic (33 mutants, not committed) | 31 killed, 2 equivalent. First pass: 25 killed, 6 survived, and 1 (D7, the log location removed) was labelled a compile error by the runner only because a test fixture contains the text "COMPILATION ERROR"; re-run by hand, 6 `DiagnosticsCliTest` tests fail, so it is killed. Four survivors were real gaps and now have tests that kill them: R6 (path tie-break), R10 (equal starter packages), O11 (a lookalike package inside a unit's directory), D2 (the line bound; the old test put newlines in an XML attribute, which the parser turns into spaces). Equivalent: R1 (a redundant extra comparator) and R7 (`\` to `/` normalisation, not observable on macOS) |
| The fix removed: no `-Dtest` filter (mutant F1) | killed by `ProcessMavenRunnerTest`. The baseline run above shows the end-to-end effect: UNVERIFIED instead of COMPLETE |
| Red before green | the F-018 CLI test failed against the old `Catalog`; the nested learner tests failed (INCORRECT expected, UNVERIFIED and uncounted observed) before `nestedInOwned`; the four mutation-gap tests killed their mutants. `CurriculumOrderTest`, `LearnerTestOwnershipTest`, `ProcessMavenRunnerTest`, `FindingsTest`, and the diagnostics tests were written against APIs that did not exist, so their red state was a compile failure |

### `cli-check.sh` scenarios (real Maven, DS-ARRAY-001 = A, DS-ARRAY-002 = B)

| # | Scenario | Observed |
|---|---|---|
| 1 | A implemented, B untouched | A `COMPLETE` (31 tests), exit 0; B has no progress |
| 2 | B implemented, A untouched | B `COMPLETE`, exit 0; A has no progress |
| 3 | A unfinished, B implemented | A `INCOMPLETE`, exit 2, "not implemented yet" listed |
| 4 | A from negative control NC-DS-ARRAY-001-01, B implemented | A `INCORRECT`, exit 3, failures and Maven log shown |
| 5 | both implemented | A and B each `COMPLETE` |
| 6 | a failing learner test in B's package, A implemented | A `COMPLETE`, exit 0 |
| 7 | a failing learner test in A's package, top-level and then `@Nested` | `INCORRECT`, exit 3, the test named, both times |
| 8 | one required full-tier test `@Disabled` | not COMPLETE (exit 2), status stays in progress |
| 9 | a compile error in A | `UNVERIFIED`, exit 4, "does not compile", nothing recorded |
| 10 | quick, full, stress with B a starter | 26 / 31 / 3 tests; quick does not complete; stress recorded without changing status |
| 11 | verify B, then A | B's progress record identical before and after A's verification |

## Remaining limitations

- Compilation is module-wide, so a compile error in any starter or learner test makes every unit of the module UNVERIFIED. It is reported as a build failure, not as a verdict on the code.
- Shared module-level tests run only in reference verification and never block a unit; none exist today.
- Learner tests outside every unit's package are ignored, with a `lab doctor` warning. A learner who wants a test counted must put it in the unit's package.
- The filter properties were verified with Surefire 3.7.0 only. Windows and `lab.cmd` have not been run.
- Progress remains local and self-reported (earlier ADRs).
- See `docs/planning/KNOWN_LIMITATIONS.md`.

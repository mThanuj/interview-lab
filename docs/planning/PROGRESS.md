# Progress

## Current state (2026-12-28)

- **Phase 0:** approved and committed locally (`64b2132`, `198d585`).
- **Phase 1:** verified on the owner's terminal (`./mvnw verify`, JDK 25). Approved by the owner. Committed locally as `a0c9d0d`.
- **Phase 2:** verified on the owner's terminal: `./mvnw verify` BUILD SUCCESS, 33 `lab-curriculum` tests, 0 failures, 0 errors. Approved by the owner. Committed locally as `e8ed051` (approval recorded in `5e04f2e`).
- **Phase 3:** verified under Maven (all profiles and the negative controls). Approved by the owner. Committed locally as `06b62b1`. Pushed to `origin` from 2026-12-28 (D-031).
- **Phase 4:** plan approved 2026-12-28. Tasks 1 (progress store) and 2 (mastery rules) done: 63 `lab-progress` tests pass under Maven; 12 injected faults (4 store, 8 rules) are each caught by a failing test. Paused for Independent Review 001 before any verdict-driven work.
- **CI:** first GitHub Actions run (`./mvnw -B verify`) on `3408b9d` passed.

## Verification evidence

| Check | Result | Evidence |
|---|---|---|
| Repo-local git identity set to `mthanuj` / personal email | Verified | `git config --get` returned the personal values |
| Commit and tag signing disabled for this repo | Verified | `git config --get commit.gpgsign` and `tag.gpgsign` both `false` |
| `.idea/` and `InterviewLab.iml` unstaged | Verified | `git diff --cached --name-only` is empty; the files show as untracked |
| No Apple references in `docs/` | Verified | grep returned no matches |
| Scanner compiles | Verified | `javac --release 25 -Xlint:all` on `NonPublicHostScanner.java` had no warnings or errors |
| Scanner against the repo | Verified (harness) | `NonPublicHostScanner.defaults().scan(repo)` returned 0 findings |
| Scanner catches a seeded violation | Verified (harness) | A temp file with the denylisted host gave 1 finding at the right file and line |
| `./mvnw verify` | **Verified (owner's terminal, JDK 25)** | Reactor: Interview Lab, Lab Support, Lab Curriculum, Lab Progress all SUCCESS, `BUILD SUCCESS` |
| JUnit: `NonPublicHostScannerTest` | **Verified (owner's run)** | Surefire report: 8 tests, 0 failures, 0 errors |
| JUnit: `RepositoryIntegrityTest` | **Verified (owner's run)** | Surefire report: 1 test, 0 failures; the repo has no non-public host references |
| Maven wrapper pinned | Verified | `.mvn/wrapper/maven-wrapper.properties`: `distributionUrl` for apache-maven 3.9.16 |
| CI workflow | **Not run** | Needs a push, which is pending. Not part of Phase 1 acceptance. |

**Why Maven and JUnit did not run here:** the Java process in this session cannot open network sockets. Maven and a plain JVM request both fail with `Operation not permitted`, while curl reaches Maven Central. Per the owner's verification rule, retrying with the sandbox disabled was tried and did not help, so the exact commands are handed to the owner instead of guessed. No configuration was changed to get around this.

The harness runs were done with `javac` and a throwaway `/tmp` program. They don't replace the JUnit suite.

## Completed work

- Phase 0 design and planning documents (committed).
- Phase 1 files, uncommitted:
  - Root `pom.xml` (parent, dependency management, Enforcer for JDK 25 and Maven 3.9+).
  - Module POMs for `tooling/lab-support`, `tooling/lab-curriculum`, `tooling/lab-progress`.
  - `.gitignore`.
  - `tooling/lab-curriculum`: `NonPublicHostScanner` and its tests, `RepositoryIntegrityTest`.
  - Skeletons: `package-info.java` in `lab-support` and `lab-progress`.
  - `.github/workflows/ci.yml` (public actions only).
  - `README.md`, `CONTRIBUTING.md`.

## Remaining for Phase 1

1. LICENSE (OD-001), pending the owner's choice.
2. The CI workflow runs on the first push, which needs OD-003 (repo creation).

## Next step

See the end of this file (Phase 3).

## Phase 2 status

- Approved by the owner. Tasks 1–7 written: Jackson dependency, metadata model, strict loader, validators (22 codes), template and curriculum docs, ADR-0007.
- Verified here, without JUnit (`javac` plus a `/tmp` harness, not the test suite):
  - All main sources compile with `--release 25 -Xlint:all`, against Jackson 2.23.1.
  - The repo's curriculum validates to 0 violations.
  - 22 fixture scenarios, one per validator, each produce the expected code. A valid unit produces none.
  - The unit template, filled in, validates to 0 violations.
- Owner's terminal run (`./mvnw verify`, JDK 25): BUILD SUCCESS, all four modules. Surefire reports for `lab-curriculum`: 33 tests, 0 failures, 0 errors (`NonPublicHostScannerTest` 8, `RepositoryIntegrityTest` 1, `CurriculumValidatorTest` 22, `RepositoryCurriculumTest` 1, `UnitTemplateTest` 1).

## Phase 3 status (vertical slice): approved

Approved 2026-12-28, then amended the same day after the owner's verification policy (D-023, D-025 to D-030). Nothing from Phase 3 is committed or pushed.

### What exists

- `NotImplementedYet` (`lab-support`), with a test.
- `tooling/lab-verify`: `SurefireVerdicts` maps Surefire XML to COMPLETE, INCOMPLETE, or INCORRECT, for a whole module or for one unit's test selectors. 10 tests.
- Curriculum validator: `OVERLAY_MISMATCH` (3 tests), plus `MISSING_VERIFICATION`, `INVALID_VERIFICATION`, `MISSING_TEST_REF`, `MISSING_NEGATIVE_CONTROL` (11 tests).
- Module `modules/020-data-structures`: starters `ArrayBasics` and `ArrayTraversal`; 62 exercise tests in three tiers (quick, full with exhaustive and seeded sampled cases, stress). Profiles `learner-quick`, `learner-verify`, `learner-stress`, `reference-verify`.
- Reference overlay in `reference-solutions/020-data-structures`, and 21 negative controls (12 for DS-ARRAY-001, 9 for DS-ARRAY-002) with `tooling/scripts/negative-controls.sh`.
- Curriculum units DS-ARRAY-001 and DS-ARRAY-002, each with README, assessment, 5 hints, `unit.yaml`, and `verification.yaml`. The domain folder is now `020-data-structures` (naming mismatch fixed, D-029).
- `docs/testing/VERIFICATION_POLICY.md`, `docs/testing/TEST_STRATEGY.md`, `docs/curriculum/EXERCISE_AUTHORING_STANDARD.md`, `AGENTS.md`, `CLAUDE.md`.
- `sumRange` contract settled: exact final sum only (D-025).

### First Maven run found two defects (2026-12-28)

The owner's first run failed on the module POM: `sourceDirectory` is not allowed inside a profile's `<build>`, so `reference-verify` was malformed. The JUnit-launcher checks could not see this because they bypass the POMs. Fixed by moving the source root to a property (`main.source.directory`, default `src/main/java`, overridden by `reference-verify`).

The same run exposed a flaw in `negative-controls.sh`: it printed "21 killed" while Maven failed to read the POM, because it treated any Maven failure as a kill. That result was a false positive and is withdrawn. The script now (a) runs the unmodified reference first and aborts if it fails, and (b) counts a control as killed only when Surefire reports a failing or erroring test; any other Maven failure is reported as BROKEN.

### Verified here, with Maven (offline, JDK 25 Temurin, wrapper 3.9.16)

The plugins used here were already in the owner's local Maven cache, so `-o` worked in this sandbox. Logs are in `/tmp` and not committed.

| Command | Result |
|---|---|
| `verify` (default) | BUILD SUCCESS, all 6 modules. lab-support 1, lab-curriculum 47, lab-verify 10 tests, 0 failures. Data-structures exercise tests excluded (0 run) |
| `-P reference-verify -pl modules/020-data-structures -am verify` | exit 0, 62 tests, 0 failures (quick, full, and stress tiers) |
| `-P learner-quick ...` | exit 1 as expected: 45 tests, 15 failures and 30 errors, all caused by `NotImplementedYet` |
| `-P learner-stress ...` | exit 1 as expected: 5 tests, 5 errors, all `NotImplementedYet` |
| `tooling/scripts/negative-controls.sh 020-data-structures` (with `MAVEN_ARGS=-o`) | pre-flight ok; 21 controls, 0 not killed, each by a failing test |

### Verified on the owner's terminal (online)

| Command | Result |
|---|---|
| `-P learner-verify -pl modules/020-data-structures -am verify` | BUILD FAILURE as expected: 57 tests, 15 failures and 42 errors, every one caused by `NotImplementedYet` (the starters). The build-helper plugin downloaded and the learner test root was added to the test sources |

The earlier `-P reference-verify` and default-build results were reproduced here; the owner's first-run POM failure is described above.

### Verified here, with the JUnit launcher (not Maven)

Curriculum 47/47, support+verify 11/11, reference 62/62, starters 62/62 failing with `NotImplementedYet`, controls 21/21, validator 0 violations, host scan 0 findings.

### Not verified

- CI workflow (needs a push, which is on hold).
- Not built: jqwik, PIT and mutation scores, the `assessment` profile, `UNCOVERED_FAILURE`, a jqwik classifier fixture. jqwik and PIT compatibility with JUnit 6 is unconfirmed.

### Verification audit (2026-12-28)

The first draft of the Phase 3 tests, run against nine known-wrong implementations, caught 3 and missed 6. On review, one of the six (`transpose` compares each row with the previous row instead of row 0) is behaviourally equivalent to the correct code, so five were real misses: `indexOfFirstNegative` skipping the last element, skipping the first element, or hardcoded to one input; `reversedCopy` returning its input for length <= 1; `transpose` checking only some rows. An earlier note here and in a message to the owner said six; that overcounted by one. All five are now controls and are killed.

Other audit findings, all fixed: the first `ArrayTraversalTest` did not compile (it used an AssertJ method that does not exist; found only when the real JUnit launcher was used); the `sumRange` contract was ambiguous; the classifier gave one verdict per module; the curriculum folder name did not match the module. One control (`NC-DS-ARRAY-002-06`) was an equivalent mutant and was replaced.

### Next step

Phase 4 plan, for the owner's approval. Pushes happen at verified task boundaries (D-031).

# Test Strategy

How the [verification policy](VERIFICATION_POLICY.md) is carried out in this repository. Items marked **(proposed)** are designed but not built. Everything else exists in the repository; "built" does not mean "verified by Maven", see `docs/planning/PROGRESS.md` for what has actually been run.

## Test categories and where they live

| Category | Location | Tags | Runs in |
|---|---|---|---|
| Tooling tests | `tooling/*/src/test/java` | none | default build |
| Exercise tests, quick | `modules/<domain>/src/test/java` (`*Test`) | `exercise` | `learner-quick`, `learner-verify`, `reference-verify` |
| Exercise tests, full (exhaustive, sampled, metamorphic) | same (`*FullTest`) | `exercise`, `full` | `learner-verify`, `reference-verify` |
| Exercise tests, stress | same (`*StressTest`) | `exercise`, `stress` | `learner-stress`, `reference-verify` |
| Learner-authored tests | `modules/<domain>/src/test/learner/java` | none | `learner-verify` |
| Negative controls | `reference-solutions/<domain>/negative-controls/<NC-ID>/` | n/a | `tooling/scripts/negative-controls.sh`, and the `controls` CI job |
| Assessment tests | `modules/<domain>/src/test/assessment/java` (a separate source root, added only by the `assessment` profile) | `assessment` | `assessment` profile, and `lab assess` (built) |
| Mutation testing | PIT over the reference overlay | n/a | `mutation` profile and the `mutation` CI job (built; PIT has not run yet, see below) |

The default build (`./mvnw verify`) excludes the `exercise` tag, so unfinished learner work never breaks it.

## Maven profiles (all in the domain module's POM)

Use `-pl modules/<domain> -am` so the `lab-support` dependency is built from the reactor.

Each verification profile builds in its own directory, `target/<profile>` (property `lab.build.directory`), so reports from one mode can never be mistaken for another's. Surefire stamps every report with `lab.run.id`, `lab.verification.mode`, and `lab.main.source.directory`.

| Profile | Code under test | Tests | Status |
|---|---|---|---|
| default | starters (compile only) | tooling | built |
| `learner-quick` | starters | `exercise` minus `full` and `stress`. Fast feedback; **not** the completion check | built |
| `learner-verify` | starters | every `exercise` test except `stress`, with **no include filter**, plus learner-authored tests (which carry no tag). **The completion check** | built |
| `learner-stress` | starters | `exercise` and `stress` | built |
| `reference-verify` | reference overlay, or `-Dreference.sourceDirectory=<dir>` | every `exercise` test | built |
| negative controls | each control over the reference, via `-Dreference.sourceDirectory`, each run in an isolated build directory with a unique run id | every `exercise` test; each control must fail, and the pre-flight run of the unmodified reference must be `COMPLETE` | built as `tooling/scripts/negative-controls.sh` |
| `mutation` | reference overlay, compiled into `target/mutation` | PIT, over the full tier: every `exercise` test except `stress` | built, run in CI on the two existing units (see "The `mutation` profile") |
| `assessment` | starters | only the `assessment`-tagged tests of the unit, from `src/test/assessment/java`; no `exercise` or learner test is compiled | built (see "The `assessment` profile") |

## Tools

| Need | Tool | Status |
|---|---|---|
| Example and boundary tests | JUnit 6 + AssertJ | in use |
| Exhaustive and seeded random generation | plain JUnit with a fixed `java.util.Random` seed, written into the tests | built. No generator library, so no automatic shrinking of counterexamples |
| Property-based testing with shrinking | jqwik 1.10.2 | built (ADR-0014). Runs on the JUnit 6.1.3 platform under Surefire 3.7.0; five properties in `modules/020-data-structures`. A property counts as exactly one required test, with its fixed number of tries in the plan; see "Property tests" below |
| Mutation testing | PIT 1.31.1 + pitest-junit5-plugin 1.2.3 | built (profile, per-unit thresholds, gate). Confirmed to run on the JUnit 6 platform in CI (see ADR-0015) |
| Reference verdict, learner-test execution check, partial-run check | `tooling/scripts/reference-verify.sh`, `tooling/scripts/learner-tests-check.sh`, `tooling/scripts/verdict-trust-check.sh` | built |
| Grading a learner's own tests | `tooling/scripts/graded-tests.sh`, with `GradedTests` (lab-verify) and `GradedCheck` (lab-curriculum) | built (ADR-0014); see "Graded learner tests" below |
| Negative-control runner | `tooling/scripts/negative-controls.sh`, which swaps each control over the reference and runs `reference-verify` | built |
| Differential oracles | written in the test sources, deliberately simpler than the reference (for example, `long` or `BigInteger` arithmetic, brute force) | proposed per exercise |

## Reproducibility

- jqwik runs with a fixed seed and a fixed number of tries, written as literals on each `@Property` and checked by the planner, so the same inputs are generated on every run. Every failure prints its seed and the minimised counterexample (in the test output, and in the `seed` and `counterexample` of the verdict's finding).
- jqwik's failure database (`.jqwik-database`) is git-ignored and never decides what is generated (`jqwik.failures.after.default = RANDOM_SEED`). A minimised counterexample that reveals a real defect is turned into a permanent example test.
- No wall-clock assertions. Complexity, where it is part of a contract, is checked by operation counting or large-input correctness tests with generous limits, and benchmarks run separately.

## Verification metadata: `verification.yaml` (built)

Each unit with starter code has a `verification.yaml` next to its `unit.yaml`:

```yaml
schemaVersion: 1
unit: DS-ARRAY-001
inputDomain:
  - method: ArrayBasics.sumRange
    valid: "values non-null; 0 <= from <= to <= values.length"
    invalid: "values null; from < 0; to > length; from > to"
    limits: "element values: full int range; exact sum must fit in int"
contracts:
  - id: C-SUM-01
    statement: "sumRange returns the exact sum of values[from..to)"
    status: exhaustive            # exhaustive | tested | sampled | reasoned | unverified
    bounds: "all arrays of length 0..5 over {MIN, -1, 0, 1, MAX}, all valid ranges"
    tests: [ArrayBasicsFullTest#sumRangeMatchesTheExactSumForEveryArrayAndEveryRange]
partitions: [...]                # id, description, tests
boundaries: [...]                # id, value, tests
properties: [...]                # id, statement, tests
oracles: [...]                   # id, description, tests
randomized: { library: jqwik, seed: fixed, tries: 1000 }
stress: [...]                    # id, parameters, tests
failureScenarios: [...]          # id, input, exception, message, stateAfter, tests
negativeControls:
  - id: NC-DS-ARRAY-001-01
    defect: "loop skips the last element"
mutation:
  tool: pit
  status: not-run               # not-run | run (run also needs total, killed, score, runAt)
  threshold: 80.0               # percent; above 0, at most 100; what the CI mutation job enforces
  justification: "why this number is the right one (at least 20 characters)"
limitations: [...]
```

Validator checks:

| Code | Check |
|---|---|
| `MISSING_VERIFICATION` | a unit with `starter` has no `verification.yaml` |
| `INVALID_VERIFICATION` | unknown keys, unknown status, or an `exhaustive` claim with no `bounds` |
| `MISSING_TEST_REF` | a listed `Class#method` does not exist in the module's test sources. Test sources are parsed (JDK `javac` parser), not text-searched; the method must be an executable test, not disabled, in a class tagged `exercise`, and the class must appear by exact name (no wildcards) in `tests.selectors` |
| `MISSING_NEGATIVE_CONTROL` | a listed control has no overlay directory, or a control directory is not listed. Also checked: id prefix `NC-<unit>-`, no duplicates, non-empty defect text, Java sources present with the `// NEGATIVE CONTROL <id>:` header, each source replaces an overlay class |
| `UNCOVERED_FAILURE` | an exception message written in a starter's Javadoc is not named in any `failureScenarios` entry. Built (`UncoveredFailureChecker`, ADR-0014). A *documented message* is a string in `{@code "..."}` that follows the word "message" (any case) within 80 characters and no braces, in the Javadoc of a source in the unit's starter package; line breaks and the leading `*` of Javadoc lines count as single spaces. It is *named* when it appears verbatim, white space normalised the same way, in the text of a `failureScenarios` entry (a message in another section does not count). The violation names the unit, the file and the message |

### The `mutation` threshold (G2)

`mutation.threshold` is the lowest PIT score, in percent, the unit's tests must reach, and `mutation.justification` says why. The loader is strict (an unknown key is an error), and the validator (`MutationThresholds`, reported as `INVALID_VERIFICATION`) refuses: a missing threshold (it would be silently unenforced), one that is not above 0 and at most 100 (`NaN` and infinities included), a missing justification, a justification under 20 characters once trimmed ("ok" is not a reason; the verification policy forbids arbitrary score targets), and a recorded run (`status: run`) whose `score` is below its own threshold. The thresholds of the two existing units are provisional and labelled `tested`: they rest on the negative controls, not on a PIT result, because PIT has not run.

## The `assessment` profile and `lab assess` (G3)

Assessment tests are the unit's unaided check. They live in a separate source root, `modules/<domain>/src/test/assessment/java/<the unit's starter package>`, which only the `assessment` profile adds (build-helper `add-test-source`). The profile builds in `target/assessment`, runs only tests tagged `assessment`, and the learning profiles never compile them, so an assessment test cannot be seen, run, or mixed with learner or reference classes. A unit owns its assessment tests by package, as with learner tests (`AssessmentTests`); `lab doctor` warns about an assessment test class outside every unit's package (it would never be run).

`./lab assess <unit>` runs them through the same classifier as `lab verify` (mode `assessment`, the full-tier timeouts, evidence binding on scope and run id), and records the result **separately from learning**: in a per-unit `assessments` list, never in `attempts`. An assessment never starts, completes, or schedules a unit. Strict mode opens before Maven runs and stays open until `lab assess <unit> --end`: while it is open `lab hint` and `lab solution` refuse (exit 1, no hint or solution text is printed), and a failing assessment prints no "try `lab hint`" advice. The refusal is enforced twice: `ProgressFile.withHint` and `withSolutionViewed` throw `StrictModeException` (so no code path can bypass it), and the CLI checks first, so the learner is not asked to confirm a solution that would be refused. `UNVERIFIED` never records an attempt and does not close strict mode. Progress schema version 3 added `assessments` and `strictSince`; a version 2 file is migrated (`Migrations.twoToThree`) with a `.bak-v2` backup.

An attempt is **assisted** when a hint or the solution has been used since the unit started, **unassisted** otherwise; the flag is stored with the attempt and an unassisted attempt cannot follow an assisted one. The unaided result is the latest unassisted attempt, and unaided mastery means that result is `COMPLETE`; an assisted attempt is reported but never counts as unaided mastery (`AssessmentRules`). `lab status` shows both counts. Exit codes of `lab assess`: 0 complete, 1 usage (including no assessment tests for the unit), 2 incomplete, 3 incorrect, 4 environment or untrusted, 5 internal.

Checks: `tooling/scripts/assessment-check.sh <module> [--with-fixture]` (reference `COMPLETE`, starters not `COMPLETE`, no learning profile compiles an assessment test, and with the fixture in `tooling/scripts/fixtures/assessment`, four negative controls `INCORRECT`), and scenarios 15 to 18 of `cli-check.sh`. The module has no real assessment tests yet; the fixture is a test-only copy, not curriculum content. See ADR-0015.

## The `mutation` profile (G2)

`./mvnw -B -P mutation -pl modules/<domain> -am verify`, then `tooling/scripts/mutation-check.sh <domain>`. The profile compiles the **reference overlay** into `target/mutation` and PIT mutates only those classes (`targetClasses` is the module's base package; the test classes are never mutated). The tests are the full tier (every `exercise` test except `stress`; the quick tier is a subset, so running it would only lower the score). Surefire runs them first, so a reference that fails is reported plainly before PIT starts. Reproducibility and bounds: the default mutators (`DEFAULTS`), two threads, a per-mutant timeout of 4000 ms plus 1.5 times the covering tests, no history file, untimestamped report in `target/mutation/pit-reports` (XML, CSV, HTML), and the CI job's `timeout-minutes`. PIT's own threshold is 0: the per-unit thresholds are enforced by the gate.

The gate (`MutationCheck`, run by `mutation-check.sh`) reads `mutations.xml` or `mutations.csv`, attributes each mutant to a unit by the reference-overlay classes under the unit's starter package (nested and anonymous classes by their `Name$` prefix), and scores `100 * detected / counted`. Detected is `KILLED`, `TIMED_OUT`, `MEMORY_ERROR`; `SURVIVED` and `NO_COVERAGE` are not; `NON_VIABLE` is left out of both sides. The comparison with the threshold is exact decimal arithmetic. It never passes silently: a missing, empty, partial, or malformed report, a unit with no mutants in the report, a mutant PIT did not finish, a unit with no threshold, and a module with nothing to check are all failures. Exit codes: 0 every unit meets its threshold, 1 usage, 2 a unit is below its threshold, 3 the gate could not decide. `mutation-check.sh --self-test` runs the gate against hand-written reports (`tooling/scripts/fixtures/mutation`, including a below-threshold one) with no PIT.

**What has and has not been run.** The gate, the thresholds, and the self-test have run. PIT has not: it needs a loopback socket and cannot start where one is refused. An offline `-P mutation` run resolved `pitest-maven` and the JUnit 5 plugin, ran the 58 exercise tests, and stopped at PIT's start with `Operation not permitted`. Compatibility of `pitest-junit5-plugin` 1.2.3 (built against JUnit Platform 1.9) with this repository's Platform 6.1 is a **prediction**: the plugin calls only long-stable launcher and engine methods, and each of them exists in the cached 6.1.3 jars. It is unproven until the CI `mutation` job runs. If it fails, no newer plugin version is cached here, so none is assumed. The first CI run is the first measurement: record it in each unit's `verification.yaml` (`status: run`, `total`, `killed`, `score`, `runAt`), list equivalent mutants under `limitations`, and replace the provisional threshold.

## Required scope: a plan of test methods

A verdict is only as strong as the list of tests it demands. That list, the **plan**, is derived from the test sources (`ModuleTestPlan`, `UnitTestPlan` in `lab-curriculum`), never from the reports being judged, and it names test *methods*, not classes (Independent Review 002, F-007).

- Selection mirrors each Maven profile's tag expressions per method, including `@Nested` classes and method-level `@Tag`. `VerificationMode` holds the rules; `VerificationModeTest` compares them with the module POM.
- A class counts only through the tests it declares. Helpers, generators, fixtures, and oracles of any type (class, record, enum, interface) are compiled but never required (F-011). The data-structures module carries a real one, `support/Matrices.java`, as the regression fixture.
- Kinds and how a run must show them (observed with Surefire 3.7.0 and JUnit 6.1.3, fixtures `lab-verify/src/test/resources/surefire`):

| Test kind | Surefire case names | Requirement |
|---|---|---|
| `@Test` | `method` or `method(Types)` | exactly one case |
| `@RepeatedTest(n)`, literal `n` | `method()[1]` .. `method()[n]` | exactly those, each once |
| `@ParameterizedTest` with one literal `@ValueSource` or `@CsvSource` array (Review 003, F-016) | `method(Types)[1]` .. `[n]` | exactly those, each once (planned as `REPEATED` with the literal count) |
| any other `@ParameterizedTest`, `@TestFactory`, `@TestTemplate`, `@RepeatedTest` with a non-literal count | `method(Types)[i]` | at least one, numbered 1..k, no gap, no duplicate (`DYNAMIC`) |
| `@Disabled` method or class | `<skipped/>` case | still required; skipped prevents completion |

- **Limitation:** for a `DYNAMIC` test the count is only known at run time, so a run cut short after the first k invocations cannot be told from a complete run. The verdict carries a caveat saying so, and since Review 003 (F-016, ADR-0010) such a test **cannot count towards mastery**: the validator reports `UNVERIFIABLE_COMPLETION_TEST` for one in a unit's full plan, and progress rejects a full-tier result whose plan is not exact. Completion-critical checks must be plain `@Test`, `@RepeatedTest` with a literal count, or a parameterized test with literal arguments.
- **Invocation indices are validated without work proportional to their size** (F-014): more than nine digits is invalid, `[0]` is reported, missing numbers are counted, and only the first ten are listed. Surefire's declared test count is never used for completeness, because a filtered run declares exactly what it ran.
- Display names do not change Surefire case names, so `@DisplayName` is safe. Overloaded test method names, inherited tests (`extends`/`implements` on a test class), and `@Tags` are rejected by the planner because the parser cannot resolve them.

`tooling/scripts/verdict-trust-check.sh` proves it with a real Maven run: a method filter that keeps one test per class is reported `UNVERIFIED`.

## Verdicts

`tooling/lab-verify` classifies Surefire results through `SurefireVerdicts.classify(VerificationRequest)`. A verdict is one of:

| Verdict | Meaning | Counts as progress |
|---|---|---|
| `COMPLETE` | every required test class ran, with the declared number of tests, and all passed | yes |
| `INCOMPLETE` | a failure mentions `NotImplementedYet` anywhere in its type, message, or body (AssertJ wraps unexpected exceptions, so the type alone is not enough), and no other failure exists | no |
| `INCORRECT` | at least one failure that is not `NotImplementedYet` | no |
| `UNVERIFIED` | the evidence cannot be trusted (see below) | no, and it is never recorded as an attempt (`VerdictMapping`) |

The request names the reports directory, the mode, a run id, the main source root, the required test methods (the plan above), and the Maven exit code. Only reports whose stamped `lab.run.id` matches are used. The verdict is `UNVERIFIED` when: no matching report exists; a required class did not run; the stamped mode or normalised source root differs from the request; a report declares more tests than it contains (partial report); or Maven's exit code contradicts the reports (for example, exit 0 although tests failed, or a non-zero exit with no failing test); or a required test method did not run, appears more than once, or has missing or extra invocations. Reports under another run id are listed as ignored, not merged. See ADR-0008.

`ReportCheck` is the command-line entry point the scripts use; it takes a plan file produced by `TestPlanTool`. Exit codes: 0 `COMPLETE`, 2 `INCOMPLETE`, 3 `INCORRECT`, 4 `UNVERIFIED`, 1 usage.

## From verdict to progress

`VerdictMapping` (`lab-progress`) is the only place a verdict becomes an attempt: COMPLETE, INCOMPLETE, and INCORRECT map to the same-named outcome with their counts (skipped included); UNVERIFIED maps to nothing, so it cannot complete a unit or change mastery. `Attempt` rejects counts that contradict an outcome. See `docs/curriculum/MASTERY_RULES.md` and ADR-0009.

The recording call is `ProgressFile.withVerification(report, expectedScope, expectedRunId, at)` (ADR-0010, F-013). The report carries the `VerificationScope` it was classified against (unit, mode, plan digest, exactness), and progress accepts it only when that equals the scope the caller derived from the curriculum and the tier it asked for, from the run it started. A quick, stress, reference, or foreign-unit result is rejected with `EvidenceMismatchException` and nothing is written; `reference-verify` is not a learner tier at all.

## Test ownership

Every test class under a module's `src/test/java` that declares test methods must be selected by exactly one unit (in its starter package) or declared in `modules/<module>/shared-tests.yaml` with a reason (F-015). `TestOwnershipChecker` (run by `CurriculumValidator`, so by the default build and `lab doctor`) reports `UNSELECTED_TEST_CLASS`, `TEST_SELECTED_BY_MULTIPLE_UNITS`, `TEST_OUTSIDE_UNIT_PACKAGE`, `INVALID_TEST_OWNERSHIP`, and `SELECTED_TEST_NOT_EXERCISE` (a selected test the reference verification would not run, so learner and reference verification cannot silently diverge). Shared tests are verified by the reference run only and never count for any unit.

## Exercise-level isolation (Review 004, F-017)

`lab verify <unit>` passes Maven `-Dtest=<Class>,<Class>$*,...` for the classes of that unit's tier plan (and, in the full tier, the learner tests in the unit's package, `LearnerTestOwnership`), with `-Dsurefire.failIfNoSpecifiedTests=false` so upstream reactor modules do not fail. The plan, the scope binding, and the run id are unchanged, so completeness and freshness are checked exactly as before; only the set of executed classes is narrower. `-Dtest` given by hand to `mvn` is still `UNVERIFIED`, because the classifier requires every planned method. Compilation is module-wide: a compile error in any starter or learner test makes every unit of the module `UNVERIFIED`. See ADR-0011.

## Bounded execution (Review 005, F-020)

`Timeouts` gives each tier a per-test limit (JUnit, in a separate thread, so a loop that ignores interrupts is abandoned), a test-JVM limit (Surefire), and a whole-build limit (`ProcessSupervisor`, which stops the Maven process tree). The defaults are generous and `LAB_TIMEOUT_SCALE`, `LAB_TEST_TIMEOUT_SECONDS`, and `LAB_RUN_TIMEOUT_SECONDS` change them (ADR-0012). A timed-out test and a stopped or cancelled build are `UNVERIFIED`, never `INCORRECT`, and never recorded. The tests: `TimeoutVerdictTest` (classification), `TimeoutsTest` (limits and their validation), `ProcessSupervisorTest` (real processes: a child that ignores SIGTERM, grandchildren, an orphan, a thread interrupt, the CLI itself being terminated, including while the build is still starting, and a process that cleans up on SIGTERM getting its grace), `TimeoutCliTest` (what the learner sees and that nothing is recorded), and scenarios 12 to 14 of `cli-check.sh` (real Maven with a deliberately non-terminating learner implementation). Tests of timing use limits of one or two seconds but assert only that the outcome is a timeout and that the call returned within a very large margin, never a tight bound.

## Learner CLI check

`tooling/scripts/cli-check.sh` drives `./lab` with real Maven on a throwaway copy and implements one exercise at a time while the other stays a starter: A implemented and B untouched (A is COMPLETE), the reverse, an unfinished selected exercise (INCOMPLETE), a wrong one from a negative control (INCORRECT), both implemented, an unrelated failing learner test (no effect), a failing learner test owned by the exercise including a nested class (INCORRECT), a skipped required test (never COMPLETE), a compile error (UNVERIFIED), quick/full/stress counts of 26/34/3, and that verifying one exercise never changes another's progress. Copying the whole reference tree is kept as one scenario, not the only one. The same script, earlier: the starter code is INCOMPLETE (exit 2), the reference solution passes quick (does not complete the unit), full (completes it), and stress. The `LabCliTest` suite covers the same commands with a fake Maven, including the F-013 integration scenarios (a quick run never completes a unit, a reference run or another unit's reports never record progress, an UNVERIFIED run never changes mastery).

## Property tests (ADR-0014, OD-005)

Property tests are first-class required tests. The fixtures in `tooling/lab-verify/src/test/resources/surefire/jqwik-*.xml` are real Surefire reports of jqwik runs (passing, falsified, disabled, fewer tries, discarded tries), and the rules below are tested against them.

- **Plan.** A jqwik `@Property` is one required test of kind `PROPERTY`, with its `tries` as the planned count, when its source states `tries` (at least 1), a non-blank `seed` and `generation = GenerationMode.RANDOMIZED` as literals and takes a `@ForAll` parameter. Otherwise it is `DYNAMIC` and a unit's completion plan rejects it (`UNVERIFIABLE_COMPLETION_TEST`). `@Example` is a plain test. Only jqwik's own `@Tag` and `@Disabled` are honoured by jqwik, so a source that uses jqwik may import no other; a class may not mix JUnit tests and properties, and `@Group` is refused.
- **Verdict.** A property that did not run is `UNVERIFIED`; a skipped one is `INCOMPLETE`. A passing property must show exactly one jqwik summary with `tries` equal to the plan, `checks` equal to `tries` (no discarded tries) and a seed, or the run is `UNVERIFIED`. A falsified property is `INCORRECT` and its `TestFinding` carries the seed and the minimised counterexample; a property that fails with `NotImplementedYet` is a stub, so `INCOMPLETE`, with no counterexample.
- **Configuration.** `src/test/resources/junit-platform.properties` of a module that uses jqwik sets the defaults (1000 tries, randomized generation, the database ignored, every report printed, shrinking bounded to 10 seconds). A new domain module that uses jqwik copies it.
- **Generators are classified.** A property labels the partition of each generated case and fails below a coverage floor, so it cannot pass while only generating the easy cases. Choose between arbitraries once per structure, not per element (per-element `oneOf` made shrinking run for minutes).
- **Seeded-defect acceptance.** `tooling/scripts/property-check.sh` runs a seeded defect and requires `INCORRECT` with the seed and a small counterexample, the same on a second independent run, and the reference still `COMPLETE`.
- **Limit.** jqwik has no per-property time limit (JUnit's default timeout does not apply to it). A property that never returns is bounded by the Surefire fork limit and the whole-build limit, and is `UNVERIFIED`.

## Graded learner tests (ADR-0014)

`tooling/scripts/graded-tests.sh <module> <unit>` grades a learner's own tests (`src/test/learner/java`, in the unit's package). The suite runs in `learner-verify` over the correct implementation, which it must pass, and over each hidden defective variant under `reference-solutions/<module>/graded-defects/<unit>/`, each of which it must fail. The defects of a unit are listed with an id and a description in words in `defects.yaml`; the variants are never published.

| Result | Meaning | Exit |
|---|---|---|
| `GRADED PASSED` | passes the correct implementation, fails every defect | 0 |
| `GRADED MISSED` | passes the correct implementation but at least one defect passes every learner test (or there are no learner tests yet) | 2 |
| `GRADED WRONG` | fails the correct implementation: wrong, not strong, and never graded against the defects | 3 |
| `GRADED UNVERIFIED` | a run did not execute every learner test, or its reports cannot be trusted | 4 |

A missed defect is reported by id and in words ("indexOfFirstNegative reports a zero as if it were a negative number"), never as code, and nothing a variant's run printed is shown. `tooling/scripts/graded-tests-check.sh [unit-id]` (each unit with graded defects has its own block of suites in the script: DS-ARRAY-001 with three defects, DS-ARRAY-002 with four; CI runs both) runs real Maven on a throwaway copy with scenarios for no tests, a suite that catches all defects, one that misses one, one that fails the correct code, an unreadable suite and a suite with a compile error, and checks that no line of a variant's source reaches any output. The first defect set, for `DS-ARRAY-001`, has three defects (a wrong total instead of an overflow failure, a zero counted as negative, a "copy" that is the input for lengths 0 and 1).

## Code samples in the documents (ADR-0014)

`CodeSampleChecker` (package `integrity` in `tooling/lab-curriculum`, run by `CodeSampleCheckerTest` in the default build) compiles every `java` fence of `README.md`, `CONTRIBUTING.md`, the Markdown under `curriculum/` (not `hints` or `_templates`) and under `docs/`, with `javax.tools`, offline, with the JDK only (an empty class path) and `--release 25`. The fence convention is in `docs/curriculum/EXERCISE_AUTHORING_STANDARD.md`: a plain `java` fence is a complete compilation unit, `java snippet` is wrapped in a method and `java members` in a class body (with a fixed set of `java.*` imports), and `java no-compile="reason"` is deliberately not compilable, with a required reason. The tag is itself checked: a `no-compile` block that compiles is `STALE_SAMPLE_TAG`; a bad tag is `INVALID_SAMPLE_TAG`. A compile error is `BROKEN_CODE_SAMPLE` (with the line in the Markdown file), an unterminated fence is `UNCLOSED_FENCE`, a sample over 400 lines or a file over 2 MB is `SAMPLE_TOO_LARGE`, and a compilation that takes over 30 seconds is `SAMPLE_CHECK_TIMEOUT`. Samples are compiled, not run, and a sample that needs a library or one of this repository's classes cannot be checked (tag it `no-compile` with that reason). `java -cp <tooling classes> com.interviewlab.lab.curriculum.integrity.CodeSampleChecker <repoRoot>` runs the same check from a shell.

## Continuous integration

`.github/workflows/ci.yml` runs `./mvnw -B verify`. `.github/workflows/verification.yml` adds `reference` (reference verdict must be `COMPLETE`), `cli` (`cli-check.sh`: the learner CLI with real Maven; new in Review 003; passed on GitHub for `eb8eb58`), and `learner` (`learner-tests-check.sh`: learner-authored tests execute in `learner-verify` and are excluded from the default build and `reference-verify`) on every push and pull request, and `controls` (all negative controls must be killed) on pushes to `main`, weekly, and on demand (it is skipped on pull requests). Its first GitHub run (commit `6407695`) passed all three jobs; see `PROGRESS.md`. The `mutation` job (PIT over the reference overlay, then `mutation-check.sh` against each unit's threshold, with the PIT report archived as the `pit-reports` artifact) runs on the same schedule as `controls`; it has not run on GitHub yet, so PIT itself is unverified.

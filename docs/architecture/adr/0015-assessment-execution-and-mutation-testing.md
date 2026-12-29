# ADR-0015: Assessment execution and mutation testing

- **Status:** Accepted, 2026-12-29. The assessment half is built and exercised with real Maven. The PIT half is built and its gate is tested, but PIT itself has not run anywhere yet (see "What is not verified").
- **Context:** The accelerated v1.0 plan, gates G3 (assessment profile and execution) and G2 (mutation testing with PIT, decision log OD-005). Builds on ADR-0004 (versioned progress), ADR-0008 (verdict trust), ADR-0009 and ADR-0010 (evidence binding), ADR-0011 (exercise-scoped verification).

## Context

Learning verification (`lab verify`) is assisted by design: the learner may read hints and the solution, run it as often as they like, and a result counts towards mastery. Two things were missing.

1. A way to check the same learner **unaided**, whose result is stored apart from the learning attempts and cannot be inflated by help they took.
2. Evidence that the exercise tests are **strong**, not only that they pass on the reference solution: the 31 negative controls are hand-written defects, which proves the tests catch those defects and says nothing about the ones nobody thought of.

## Decision: assessment

### 1. Assessment tests live in their own source root and profile

`modules/<domain>/src/test/assessment/java/<the unit's starter package>`, tagged `assessment`, added to the build only by the module's `assessment` profile (build-helper `add-test-source`), which builds in `target/assessment` and runs only that tag. No other profile compiles the root, so an assessment test can never run in, or be confused with, a learner, reference, or stress run, and the existing "selected tests must be `exercise`" ownership rule is untouched. A unit owns its assessment tests by package, like learner tests (`AssessmentTests`).

Rejected: assessment tests beside the exercise tests, separated by a tag only. Every profile would then compile them, so a compile error or a stray `-Dtest` would cross the boundary, and the tag would be the only thing keeping the two kinds apart.

### 2. `lab assess` is a separate command with its own mode

`VerificationMode.ASSESSMENT` selects `assessment`-tagged tests. `AssessmentService` is a sibling of `VerificationService`: same classifier (`SurefireVerdicts`), same run id and scope binding, full-tier timeouts, and the same exit codes (0 complete, 1 usage, 2 incomplete, 3 incorrect, 4 environment or untrusted, 5 internal). A unit with no assessment tests is a usage error (exit 1), not a pass. The assessment never starts, completes, or schedules a unit for learning, and `lab verify` neither reads nor writes assessment data.

### 3. Strict mode: hints and solutions are refused, in two places

Strict mode **opens before Maven runs** and stays open until `lab assess <unit> --end`. Opening it first removes the window between "Maven started" and "attempt recorded" in which a second terminal could take a hint. It stays open when the run is `UNVERIFIED` (nothing is recorded, but the learner is still sitting the assessment) and after an incorrect result (a failed attempt is not a reason to unlock help; ending is a deliberate act, and any attempt after help is recorded as assisted).

While it is open, `lab hint` and `lab solution` exit 1, print no hint or solution text, and say how to end the assessment. Two layers enforce it:

- **The model**: `ProgressFile.withHint` and `withSolutionViewed` throw `StrictModeException`. No caller can record help during an assessment, whatever it is.
- **The CLI**: a pre-check refuses before asking "show the solution?" (a confirmation followed by a refusal is bad), and the actual write is atomic (`store.update`), so a strict mode opened by another process between the check and the write is still refused (tested with a deterministic race).

A failing assessment prints the failure but no "stuck? try `lab hint`" advice.

Rejected: making the refusal CLI-only (another caller could bypass it), model-only (the learner would be asked to confirm something that then fails), and closing strict mode when an attempt is recorded (it would let a learner fail, take a hint, and try again as if nothing had happened; the second attempt would at least be recorded as assisted, but the session itself should not end silently).

### 4. Progress schema version 3: assessments are recorded separately

Each unit gains `assessments` (a list of `AssessmentAttempt`: time, outcome, counts, `assisted`) and `strictSince` (an instant or null). `attempts` is unchanged and holds learning only. `Migrations.twoToThree` adds both fields; it refuses a version 2 unit that already has either (a file claiming to be version 2 that contains version 3 data is corrupt, not old), and the store writes the usual `.bak-v2` backup. A corrupt file is left in place, as before. The loader stays strict (unknown or missing properties are errors), and the Review 002 and 003 guarantees hold for assessments: `VerdictMapping.assessmentAttempt` requires mode `assessment`, the scope and run id the caller derived (evidence binding, checked before the `UNVERIFIED` shortcut), and an exact plan; `UNVERIFIED` is never recorded.

### 5. Assisted and unassisted attempts are distinct, and only unassisted counts

An attempt is **assisted** when the unit's `hintLevel > 0` or `solutionViewed` at the time it is recorded, i.e. when any help was used since the unit started. The flag is stored with the attempt (so it cannot be recomputed differently later), `UnitProgress` rejects an assisted attempt without any recorded help and an unassisted attempt after an assisted one, and:

- the **unaided result** is the latest unassisted attempt;
- **unaided mastery** means that result is `COMPLETE`;
- an assisted attempt is reported (`lab status` shows both counts and the latest assisted result, labelled as never counting) but never counts as unaided mastery.

The rule is deliberately conservative: help taken for the learning attempts also makes later assessments assisted, because the aim is "could you do this without help", and a hint read yesterday is still help.

## Decision: mutation testing

### 6. PIT over the reference overlay, with the full tier

The `mutation` profile compiles the reference overlay into `target/mutation` (`main.source.directory=${reference.sourceDirectory}`) and PIT mutates only the module's main classes; test classes are never mutated. PIT runs the full tier (every `exercise` test except `stress`), not the quick tier: the quick tier is a subset, so it would only produce survivors that the full tier kills. Surefire runs the same tests first, so a failing reference is reported before PIT starts. Reproducible and bounded: the `DEFAULTS` mutator group (named explicitly; the PIT version is pinned, so the group is fixed), two threads, a per-mutant timeout, no history file, an untimestamped report directory, and the job's `timeout-minutes`. PIT's own `mutationThreshold` is 0; the thresholds are per unit and enforced by the gate (7).

The root `pom.xml` holds the plugin version and the JUnit adapter in one delimited `pluginManagement` block, so every module uses the same PIT; each module's profile holds its own configuration.

### 7. Per-unit thresholds, with a stated reason, and a gate that cannot pass silently

`verification.yaml` gains `mutation.threshold` (percent, above 0 and at most 100) and `mutation.justification` (at least 20 characters). The loader is strict and `MutationThresholds` refuses a missing threshold, an out-of-range or non-finite one, a missing or trivial justification, and a recorded run that scores below its own threshold. A single number for every unit was rejected: the verification policy forbids arbitrary targets, and a unit's equivalent mutants differ.

`MutationCheck` (run by `tooling/scripts/mutation-check.sh`) reads PIT's `mutations.xml` or `mutations.csv`:

- A mutant belongs to a unit when its class is one the unit's reference overlay defines under the unit's starter package (nested, inner, and anonymous classes by the `Name$` prefix; a class that merely shares a name prefix does not belong).
- Detected: `KILLED`, `TIMED_OUT` (a mutant that never ends is caught, as PIT counts it), `MEMORY_ERROR`. Not detected: `SURVIVED`, `NO_COVERAGE`. `NON_VIABLE` is left out of both sides, since the code cannot be loaded and so cannot be tested.
- Score `100 * detected / counted`, compared with the threshold in exact decimal arithmetic: a score a hair under the threshold fails; nothing is rounded before the comparison.
- Exit codes: 0 every unit meets its threshold; 1 usage; 2 a unit is below its threshold; 3 the gate could not decide. Exit 3 covers a missing, empty, or malformed report (a report PIT did not finish writing has no closing tag and does not parse), a unit with no mutants in the report, a mutant PIT did not finish (`RUN_ERROR`, `NOT_STARTED`, `STARTED`), a unit with no threshold, a unit with no overlay classes, and a module with nothing to check. Both 2 and 3 fail the job.
- The XML reader refuses a DOCTYPE, so a report cannot ask the checker to load an external entity.

The two existing units carry a provisional threshold of 80, labelled `tested`: it rests on the negative controls, not on a PIT result, and the justification says so and says to replace it after the first CI run.

### 8. A CI job, off the pull-request path

The `mutation` job of `verification.yml` prints its effective configuration, runs the checker's self-test (hand-written reports, including a below-threshold one), runs PIT per module, runs the gate, and archives the PIT report. It runs on pushes to `main`, weekly, and on demand, like `controls`, so ordinary pull requests stay quick. It uses `actions/upload-artifact@v4`, the one action in the file that was not used before (it is from the same publisher as the two already used); without it the report is lost with the runner.

## What is not verified

PIT has not run: it binds a loopback socket, which the development environment refuses (`Operation not permitted`). An offline `-P mutation` run resolved the plugin and its JUnit adapter, ran the 58 exercise tests, and stopped at PIT's own start with that error. Therefore:

- **JUnit 6 compatibility is a prediction.** `pitest-junit5-plugin` 1.2.3 was built against JUnit Platform 1.9 (`provided`, so it does not bring the launcher, which the profile adds). Reading its seven classes, it calls only `LauncherFactory.create`, `LauncherDiscoveryRequestBuilder`, `TagFilter.includeTags` and `excludeTags`, `DiscoverySelectors.selectClass` and `selectUniqueId`, `Launcher.execute` and `registerTestExecutionListeners`, and getters of `TestIdentifier`, `TestExecutionResult`, and `MethodSource`. Each of these signatures (checked by exact descriptor, with `javap`) exists in the cached Platform 6.1.3 jars. That makes a failure unlikely but does not prove the plugin works with a 6.x engine at run time. No newer plugin version is cached, so none is assumed; if the job fails, this ADR is wrong and OD-005 stays open.
- The thresholds are guesses until the first run. Equivalent mutants are not yet listed.

## Consequences

- Assessment data is separate, so an assessment can be reset, reported, or removed without touching learning history, and a progress file written by this version is not readable by an older one (the version number says so).
- An abandoned assessment leaves strict mode open: the learner must run `lab assess <unit> --end` before asking for a hint. `lab status` shows the state and the command, and the refusal names it.
- `lab assess` runs the full-tier timeouts, so an assessment that hangs is `UNVERIFIED` and recorded as nothing, exactly like a learning run.
- A mutation job that has never run could fail for reasons unrelated to test quality (the adapter, the sandbox). That is accepted: it is off the pull-request path, and its failure is informative.
- No assessment test exists for a real unit yet. The module's assessment tests, when written, are curriculum content and go through the same validator and review as the exercise tests; `tooling/scripts/fixtures/assessment` is a test-only fixture used to exercise the machinery.

## Correction after the first real PIT run (2026-12-29, CI run 52539907463)

PIT could not run where this was written, so the gate was designed from its documentation, and one rule was wrong. The checker treated the XML attribute `partial="true"` as "the report does not cover every mutant". PIT 1.31.1 writes `partial="true"` on a complete run: the first CI run produced 36 mutants, PIT's own summary said 36 generated and 35 killed, and the report held 36 mutants and was marked partial. PIT's report writer sets the attribute from a field named `partialCoverage` (read from the bytecode of `XMLReportListener`): it describes the line-coverage data, which PIT collects for the mutated classes only ("Line Coverage (for mutated classes only)"). The gate no longer reads the attribute. A report cut short is detected where it should be: it has no closing `</mutations>` and fails to parse, which `malformed.xml` and `malformedXmlIsAnErrorNotAnEmptyReport` pin. The test fixtures all used `partial="false"`, which real PIT never wrote for these runs, so they could not have caught this; they now carry the header PIT writes.

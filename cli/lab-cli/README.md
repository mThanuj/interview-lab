# lab-cli

The learner command line (`./lab` at the repository root wraps it). It drives Maven, classifies the reports, and records progress in the local file `.lab/progress.json`. The wrapper builds it on first use.

## Commands

| Command | What it does |
|---|---|
| `lab list` | units, in curriculum order, with your status in each |
| `lab start <id>` | where to read and what to implement |
| `lab hint <id> [level]` | the next hint (1 to 5); refused while the unit's assessment is open |
| `lab test <id>` | quick check; passing it does not complete the unit |
| `lab verify <id>` | the full check that decides completion (`--stress` for large inputs) |
| `lab solution <id>` | where the reference solution is; asks first; refused while the unit's assessment is open |
| `lab assess <id>` | sit the unit's assessment, unaided, in strict mode |
| `lab assess <id> --end` | leave strict mode; runs nothing |
| `lab status <id>` | learning attempts, and the assessment record (see below) |
| `lab due` | completed units due for revision |
| `lab doctor` | JDK, Maven Wrapper, curriculum, progress file; warns about learner or assessment tests in no unit's package |

Exit codes, for every command: 0 success, 1 usage, 2 incomplete, 3 incorrect, 4 environment or an untrusted run (nothing is recorded), 5 internal.

## Assessments and strict mode

`lab assess <id>` runs the unit's assessment tests: independent tests kept in their own source root, `modules/<domain>/src/test/assessment/java`, and compiled only by the module's `assessment` Maven profile (never by `lab test` or `lab verify`). A unit with no assessment tests is a usage error (exit 1), not a pass.

- **The result is recorded apart from learning.** An assessment never starts, completes, or schedules a unit, and `lab verify` neither reads nor writes it. The progress file keeps `attempts` (learning) and `assessments` (assessment) as separate lists.
- **Strict mode.** It opens before Maven runs and stays open until `lab assess <id> --end`, whatever the result. While it is open, `lab hint` and `lab solution` exit 1, show nothing and record nothing (the progress model refuses too, so no command can record help during an assessment), and a failing assessment prints no hint advice. A run that cannot be trusted (exit 4) records nothing, and strict mode stays open.
- **Assisted or unassisted.** An attempt is assisted when a hint or the solution has been viewed for the unit at any time before it, and unassisted otherwise. An unassisted attempt cannot follow an assisted one. `lab status` reports both counts. The *unaided result* is the latest unassisted attempt, and *unaided mastery* means that result is complete; an assisted attempt is shown but never counts as unaided mastery.
- Progress file schema version 3 added this; a version 2 file is upgraded on first use and the old one is kept as `progress.json.bak-v2`.

## Time limits and Maven arguments

Every run is time-limited (see the root README and ADR-0012). `LAB_TIMEOUT_SCALE`, `LAB_TEST_TIMEOUT_SECONDS`, and `LAB_RUN_TIMEOUT_SECONDS` change the limits; `LAB_MAVEN_ARGS` adds Maven arguments (for example `-o` to work offline).

## Tests and checks

- Unit and integration tests with a fake Maven: `./mvnw -pl cli/lab-cli -am test` (`AssessmentCliTest` covers assessments).
- Against real Maven: `tooling/scripts/cli-check.sh` (scenarios 15 to 18 cover assessments) and `tooling/scripts/assessment-check.sh <module> --with-fixture`. See `docs/testing/TEST_STRATEGY.md` and ADR-0015.

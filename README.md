# Interview Lab

A repository-first Java learning environment for software engineering and interview preparation. Everything you need is in this repository: lessons, starter code, provided tests, hints, and reference solutions.

**Status (2026-12-30):** early and under active development. Phases 0 to 4 are approved: build foundation, curriculum infrastructure, one verified vertical slice, and the learning CLI with its local progress store. Phase 5 (the documentation portal) is in progress under milestone M1, which also covers the verification gate (property tests, mutation testing, graded learner tests, strict-mode assessments) and the curriculum blueprint. The owner's interim M1 review confirmed progress but is not M1 acceptance, so no further curriculum units are being merged until M1 is approved.

**What exists today:** only two curriculum units, both on arrays (`DS-ARRAY-001`, `DS-ARRAY-002`). They have the full verification standard applied, with reference solutions, negative controls, and mutation testing in CI. Everything else in the blueprint is planned, not built. The Windows wrapper (`lab.cmd`) has not been verified on Windows. See `docs/planning/PROGRESS.md` for the current evidence and `docs/planning/KNOWN_LIMITATIONS.md` for what is not yet verified.

## Requirements

- **JDK 25** (any distribution, such as Temurin). Set `JAVA_HOME` to it.
- Nothing else. The Maven Wrapper (`./mvnw`) downloads the right Maven version.

Docker and AI tools are not needed for the foundational exercises.

## Build

macOS and Linux:

```bash
/absolute/path/to/InterviewLab/mvnw -B verify
```

Windows:

```bat
C:\absolute\path\to\InterviewLab\mvnw.cmd -B verify
```

`verify` compiles everything (starters included), runs the tooling tests, and runs the repository integrity and curriculum checks. It deliberately does not run exercise tests, so unfinished learner work never breaks it.

To check an exercise, use a verification profile. `learner-verify` is the completion check:

```bash
/absolute/path/to/InterviewLab/mvnw -B -P learner-verify -pl modules/020-data-structures -am verify
```

On the unmodified starters it fails by design, and every failure is `NotImplementedYet`. See `docs/testing/TEST_STRATEGY.md` for all profiles and scripts.

## The `lab` command

`./lab` (macOS and Linux) and `lab.cmd` (Windows, not yet verified) wrap the learner CLI. The first run builds it. From the repository root:

```bash
./lab list                      # units and your status in each
./lab start DS-ARRAY-001        # where to read and what to implement
./lab hint DS-ARRAY-001         # next hint (1 to 5); later attempts are marked assisted
./lab test DS-ARRAY-001         # quick check; passing it does NOT complete the unit
./lab verify DS-ARRAY-001       # the full check that decides completion
./lab verify --stress DS-ARRAY-001   # large inputs; never changes completion
./lab solution DS-ARRAY-001     # asks first; marks the unit assisted
./lab assess DS-ARRAY-001       # sit the unit's assessment unaided (strict mode); --end leaves it
./lab status DS-ARRAY-001       # your attempts and revision date
./lab due                       # completed units due for revision
./lab doctor                    # JDK, Maven Wrapper, curriculum, progress file
```

`lab verify <id>` runs only the tests that belong to that exercise (the provided tests of the requested tier, plus the learner tests in the exercise's own package for the full check), so another exercise you have not started never affects the result. When a check does not pass it names each failed test with its message and, where available, the expected and actual values, says whether the test is not implemented yet, incorrect, or skipped, and prints where the Maven log and the Surefire reports are. A build that cannot be trusted (for example a compile error anywhere in the module) is reported as such and records nothing. `lab list` shows units in curriculum order (domain, level, topic, subtopic, unit), not alphabetically by id. `lab doctor` warns about learner tests that are in no exercise's package, because nothing runs them.

Every check is time-limited, so code that never ends (an endless loop, a recursion without a base case, a deadlock) gets an answer instead of hanging. A test that runs out of time is named in the output, and the unit is reported as `UNVERIFIED` (exit 4, nothing recorded): a timeout is not a verdict on your code. The limits are generous (quick 10 s per test and 120 s per run, full 20 s and 300 s, stress 60 s and 600 s); on a slow machine set `LAB_TIMEOUT_SCALE=2` (any number from above 0 to 100) to multiply them, or set `LAB_TEST_TIMEOUT_SECONDS` and `LAB_RUN_TIMEOUT_SECONDS` exactly. Ctrl-C stops the build and everything it started.

Exit codes: 0 success, 1 usage, 2 incomplete, 3 incorrect, 4 environment or an untrusted run (nothing recorded), 5 internal. Progress is the local file `.lab/progress.json`, which is git-ignored; it is never sent anywhere. Add Maven arguments with `LAB_MAVEN_ARGS` (for example `-o` to work offline).

## Repository layout

```text
tooling/             support code, curriculum validators, progress store, verdict classifier, scripts
modules/             starter code and provided tests per domain (today: 020-data-structures)
curriculum/          unit metadata, lessons, hints, assessments, verification.yaml per unit
reference-solutions/ reference overlays and negative controls (kept off the learner compile path)
docs/                planning, testing, curriculum, review reports, architecture (ADRs in docs/architecture/adr/)
.github/             CI workflows (public GitHub Actions only)
```

The documentation portal is being built in Phase 5 and is not complete yet. See `docs/planning/IMPLEMENTATION_PLAN.md` and `docs/planning/PHASE_5_PLAN.md`.

## Public dependencies only

This project builds from public sources only: Maven Central, public GitHub, and public package registries. The integrity check fails the build if a tracked file references a non-public host. See ADR-0006 and `CONTRIBUTING.md`.

## License

To be decided before the first public release. See `docs/planning/DECISION_LOG.md` (OD-001).

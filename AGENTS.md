# Instructions for AI assistants and contributors

Interview Lab is a repository-first Java learning environment. It is fully usable without any AI assistant. These instructions apply to any assistant, and to humans, working on the repository itself.

## Ground rules

- **Public sources only.** Use only public registries and hosts: Maven Central, public GitHub, public package registries. Do not add any internal or private host, mirror, tool, or path anywhere. `NonPublicHostScanner` runs in the default build and fails on violations.
- **Identity.** Commit with the repository's own identity (`git config user.name` / `user.email` as set locally). Do not add AI attribution lines to commits, PR bodies, docs, or code comments.
- **No telemetry, no hidden network calls.** Nothing in the repo may send learner data anywhere.
- **Never overwrite learner work.** Tooling and assistants must not modify a learner's implementation under `modules/`. Published starters are frozen: change them only in a backward-compatible way, and record contract changes in the decision log.
- **Push only at verified task boundaries.** The owner asked for periodic pushes to `origin` (2026-12-28). Never force-push, never push work that fails verification, and never publish anything else (releases, tags, packages) without the owner's approval.

## Process

- Work happens in phases with human approval gates. Read `docs/planning/IMPLEMENTATION_PLAN.md` and `docs/planning/PROGRESS.md` first. Do not start the next phase until the owner approves.
- Test first. Do not claim anything passes without running it and seeing the output. Report what was verified and what was not.
- Never disable, skip, or weaken a test to get a green build.
- Record decisions in `docs/planning/DECISION_LOG.md` and keep `PROGRESS.md` current.

## Exercise verification is mandatory

Every exercise, assessment, and reference solution follows `docs/testing/VERIFICATION_POLICY.md` and the checklist in `docs/curriculum/EXERCISE_AUTHORING_STANDARD.md`. In short:

- Analyse the input domain before writing tests. Record it in the unit's `verification.yaml`.
- Examples from the problem statement are never sufficient. Cover partitions, boundaries, invalid input, exact exception messages, and failure atomicity.
- Use exhaustive tests where the domain is small, property and differential tests with independent oracles, seeded random tests, and metamorphic relations. Label each claim `exhaustive`, `tested`, `sampled`, `reasoned`, or `unverified`. Never call sampled coverage exhaustive.
- Write negative controls (deliberately defective implementations) under `reference-solutions/<module>/negative-controls/`. Every control must fail at least one provided test. An exercise is not "verified" while a known materially incorrect implementation passes.
- Full verification (`-P learner-verify`), not quick verification, decides completion.
- The reference solution must pass every exercise test, including stress, under `-P reference-verify`.
- Contracts in Javadoc must be exact: types, messages, validation order, and overflow semantics. Tests enforce documented behaviour only.

## Building and checking

JDK 25 is required; set `JAVA_HOME` to it. Use the Maven Wrapper from the repository root.

| Purpose | Command |
|---|---|
| Default build (tooling, integrity, curriculum validation, starters compile) | `./mvnw -B verify` |
| Quick learner check | `./mvnw -P learner-quick -pl modules/<module> -am verify` |
| Full learner check (completion) | `./mvnw -P learner-verify -pl modules/<module> -am verify` |
| Stress learner check | `./mvnw -P learner-stress -pl modules/<module> -am verify` |
| Reference solutions | `./mvnw -P reference-verify -pl modules/<module> -am verify` |
| Reference solutions with a verdict | `tooling/scripts/reference-verify.sh <module>` |
| Negative controls | `tooling/scripts/negative-controls.sh <module>` |
| Learner-authored tests are executed | `tooling/scripts/learner-tests-check.sh <module>` |
| A partial run is never complete | `tooling/scripts/verdict-trust-check.sh <module>` |
| Controls killed by the completion check | `tooling/scripts/negative-controls.sh <module> learner-verify` |
| The learner CLI with real Maven | `tooling/scripts/cli-check.sh` |
| A seeded defect is found by a property, minimised and reproducible | `tooling/scripts/property-check.sh <module>` |
| Grading a learner's own tests against hidden defects | `tooling/scripts/graded-tests.sh <module> <unit-id>`, checked by `tooling/scripts/graded-tests-check.sh [unit-id]` (each unit with graded defects) |
| Assessments run unaided and never by a learning profile | `tooling/scripts/assessment-check.sh <module> [--with-fixture]` |
| Mutation score against each unit's threshold (PIT needs a loopback socket, so CI runs it) | `tooling/scripts/mutation-check.sh <module>` |
| The curriculum blueprint | `tooling/scripts/blueprint-check.sh` (`--self-test` first) |
| A unit's Definition of Done | `tooling/scripts/unit-dod-check.sh <unit-id>` |
| Run the learner CLI | `./lab <command>` (`./lab --help`) |

A verdict also requires every test method the sources declare for that mode (`TestPlanTool`), so a run filtered by hand with `-Dtest` is `UNVERIFIED`. The learner CLI bounds every run in time (ADR-0012: a timeout is `UNVERIFIED`, never `INCORRECT`, never recorded) and scopes its own run to one exercise (ADR-0011): its plan and its `-Dtest` classes come from the same unit, so they agree. Helpers and oracles belong in classes with no test methods. Give test methods distinct names and declare tests in the class itself; prefer plain `@Test` for completion-critical checks. A jqwik `@Property` is allowed where its `tries` and `seed` are literals and `generation = RANDOMIZED`: it counts as one required test with its tries fixed in the plan, its tags are jqwik's own `net.jqwik.api.Tag` (jqwik ignores JUnit's), and a class holds JUnit tests or jqwik properties, never both (ADR-0014).

Progress records only evidence that belongs to the unit, tier, run, and plan it is recorded for (ADR-0010): use `ProgressFile.withVerification(report, expectedScope, expectedRunId, at)`, never build attempts by hand. Every test class under a module's `src/test/java` must be selected by exactly one unit or declared in `modules/<module>/shared-tests.yaml` with a reason; a parameterized or dynamic test in a unit's full plan fails validation unless its arguments are written out literally.

Verification profiles each build in `target/<profile>` and stamp reports with `lab.run.id`. A verdict is trusted only when the reports carry the run id, mode, and source root the caller asked for (ADR-0008); anything else is `UNVERIFIED`, never progress. A new domain module must copy the POM's stamping properties and per-profile build directories.

## Optional assistant roles

When a learner asks for help, respect their learning mode. By default act as a Socratic mentor: ask guiding questions, point to the relevant hint level, and do not reveal a solution unless the learner explicitly asks. Keep assisted and unassisted attempts distinct. Context sent to any assistant must contain only what the learner selects.

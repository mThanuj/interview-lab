# Interview Lab

A repository-first Java learning environment for software engineering and interview preparation. Everything you need is in this repository: lessons, starter code, provided tests, hints, and reference solutions.

**Status:** Phases 0 to 3 are approved: build foundation, curriculum infrastructure, and one verified vertical slice (arrays: `DS-ARRAY-001`, `DS-ARRAY-002`). Phase 4 (learning CLI and progress store) is in progress. See `docs/planning/PROGRESS.md` for current evidence and `docs/planning/KNOWN_LIMITATIONS.md` for what is not yet verified.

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

## Repository layout

```text
tooling/             support code, curriculum validators, progress store, verdict classifier, scripts
modules/             starter code and provided tests per domain (today: 020-data-structures)
curriculum/          unit metadata, lessons, hints, assessments, verification.yaml per unit
reference-solutions/ reference overlays and negative controls (kept off the learner compile path)
docs/                planning, testing, curriculum, review reports, architecture (ADRs in docs/architecture/adr/)
.github/             CI workflows (public GitHub Actions only)
```

The CLI and documentation portal are added in later phases. See `docs/planning/IMPLEMENTATION_PLAN.md`.

## Public dependencies only

This project builds from public sources only: Maven Central, public GitHub, and public package registries. The integrity check fails the build if a tracked file references a non-public host. See ADR-0006 and `CONTRIBUTING.md`.

## License

To be decided before the first public release. See `docs/planning/DECISION_LOG.md` (OD-001).

# Interview Lab

A repository-first Java learning environment for software engineering and interview preparation. Everything you need is in this repository: lessons, starter code, provided tests, hints, and reference solutions.

**Status:** Phase 1 (build foundation). There is no curriculum content yet. See `docs/planning/PROGRESS.md`.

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

`verify` compiles everything, runs the unit tests, and runs the repository integrity checks. It does not run exercise tests yet, since no exercises exist.

## Repository layout

```text
tooling/      build-independent tools: support code, curriculum validators, progress store
docs/         planning, curriculum, and architecture documents (ADRs in docs/architecture/adr/)
.github/      CI workflow (public GitHub Actions only)
```

Curriculum, starters, and CLI directories are added in later phases. See `docs/planning/IMPLEMENTATION_PLAN.md`.

## Public dependencies only

This project builds from public sources only: Maven Central, public GitHub, and public package registries. The integrity check fails the build if a tracked file references a non-public host. See ADR-0006 and `CONTRIBUTING.md`.

## License

To be decided before the first public release. See `docs/planning/DECISION_LOG.md` (OD-001).

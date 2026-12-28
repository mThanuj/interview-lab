# ADR-0001: Java 25 and Maven Wrapper 3.9.x

- **Status:** Accepted, 2026-12-28

## Context

The specification requires Java 25 LTS. The development machine has Maven 4.0.0-rc-5 installed, which is a release candidate.

## Decision

- Compile and run everything on Java 25 with `<release>25</release>`.
- Pin the Maven Wrapper to the latest stable Maven 3.9.x line.

## Consequences

- Builds are reproducible for learners on stable tooling.
- Maven 4 features are unavailable until it is stable. The decision can be revisited then.
- Learners need JDK 25. `./lab doctor` detects a missing or wrong JDK and explains how to install one.

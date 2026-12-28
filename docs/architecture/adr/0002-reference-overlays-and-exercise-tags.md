# ADR-0002: Reference overlays and exercise test tags

- **Status:** Accepted, 2026-12-28

## Context

Learners need compilable starters, provided tests that detect incomplete work, and independently verified reference solutions. Reference code must not reach learners' compile paths. A single set of assertions should serve both starters and references.

## Options considered

1. **Source-root overlay.** References live in `reference-solutions/<domain>` with the same packages and class names as the starters. A profile swaps them in.
2. **Separate reference modules** that re-run the tests through a shared test JAR. This doubles the POM count and invites drift.
3. **Runtime switch.** One module chooses implementations at runtime. Reference code ends up on the learner classpath.

## Decision

Option 1. Exercise verification tests carry the JUnit tag `exercise` and run only in the verification profiles (`learner-quick`, `learner-verify`, `learner-stress`, `reference-verify`), never in the default build. Each profile builds in its own `target/<profile>` directory (amended by Review 001, ADR-0008). Starters throw `NotImplementedYet`, so a failure with that exception is reported as incomplete, and any other failure is reported as incorrect.

A validator checks that every starter class has a reference class with the same fully qualified name.

## Consequences

- One assertion set serves both paths.
- Reference code is never on the learner compile path.
- The validator guards structure, not behaviour. Behaviour is covered by the exercise tests.

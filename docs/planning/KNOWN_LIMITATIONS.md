# Known Limitations and Risks

## Environment

- **Docker, kind, and minikube are not installed** on the development machine. Phases 0–11 need only the JDK and Maven. Phase 12 infrastructure verification needs Docker installed first.
- **Windows is untested.** Development happens on macOS. `lab.cmd` and Windows paths are unverified until a later phase, and every claim about them is marked unverified until then.
- **Maven 4 release candidate is installed**, but the wrapper pins Maven 3.9.x (D-002).
- **The shell environment exports work-registry settings** (npm and Python package indexes). The repo doesn't depend on them, and its docs direct learners to public registries. The Maven configuration uses public Maven Central.
- **Global git signing is enabled** for work repositories through an external signing program. This repo has signing disabled locally (D-012).

## Process

- **Session tooling.** The development session runs through an external tooling layer that is outside the repo's control. The repo has no runtime dependency on it.
- **The owner's specification is recorded in condensed form** in `PROJECT_SPEC.md`. The full specification supplied on 2026-12-28 is authoritative.
- **Phase 0 documents were committed locally** (64b2132) after owner approval (D-016). Nothing is pushed.

## Curriculum risks

- **Content volume is large.** The spec asks for quality over quantity. Each phase ships a vertical slice, so no phase depends on finishing all content.
- **Starter and reference drift.** A validator checks that every starter class has a reference class with the same fully qualified name, but it cannot check behavioural equivalence. Verification tests cover that.
- **Java 25 on learner machines.** Learners may not have JDK 25. `doctor` detects this and the docs explain installation.
- **Testcontainers needs a container runtime.** Integration tests are behind a profile and skipped when no runtime is present.

## Open decisions

See `DECISION_LOG.md`: OD-001 (licence), OD-002 (documentation portal tool), and OD-003 (repository creation).

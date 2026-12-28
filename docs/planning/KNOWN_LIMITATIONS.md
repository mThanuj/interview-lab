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
- **Pushes.** The repository is public at `github.com/mThanuj/interview-lab`. Work is pushed at verified task boundaries (D-031); nothing is force-pushed.

## Verification limits (Independent Review 001)

- **`verification.yml` has run once on GitHub** (commit `6407695`, all three jobs passed). One run is not a track record; it has not been seen failing on a real defect in CI.
- **No mutation testing.** PIT is not integrated, so the claim that tests are strong rests on 31 hand-written negative controls and on fault injection of the tooling. Hand-written controls cannot prove the absence of other surviving defects (OD-005).
- **No property-based library.** Randomised tests use seeded `java.util.Random`, with no shrinking (OD-005).
- **Assessment execution and `UNCOVERED_FAILURE` are not built** (OD-005).
- **`NC-DS-ARRAY-002-09` is killed only by the quick tier.** The completion check (`learner-verify`) does not kill it. Moving that check into a full-tier test is a follow-up.
- **The checker validates structure, not meaning.** `VerificationChecker` confirms that cited tests exist, parse, are tagged, and are selected, that seeds appear in cited classes, and that controls are well formed. It cannot judge whether a claim's wording is true.
- **Run-id trust is local.** A learner who forges Surefire XML can still produce a COMPLETE verdict by hand. The design (ADR-0008) defends against stale, mismatched, partial, and wrong-mode reports, not against a deliberate forgery. Progress is a local, self-reported record.
- **Windows and online Maven** have not been run since the Review 001 changes.

## Curriculum risks

- **Content volume is large.** The spec asks for quality over quantity. Each phase ships a vertical slice, so no phase depends on finishing all content.
- **Starter and reference drift.** A validator checks that every starter class has a reference class with the same fully qualified name, but it cannot check behavioural equivalence. Verification tests cover that.
- **Java 25 on learner machines.** Learners may not have JDK 25. `doctor` detects this and the docs explain installation.
- **Testcontainers needs a container runtime.** Integration tests are behind a profile and skipped when no runtime is present.

## Open decisions

See `DECISION_LOG.md`: OD-001 (licence), OD-002 (documentation portal tool), and OD-005 (jqwik, PIT, assessment execution, `UNCOVERED_FAILURE`). OD-003 is closed (D-031).

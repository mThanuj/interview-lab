# Implementation Plan

Each phase ends with a verification report and a human approval gate. The next phase does not start until the owner approves.

## Standing requirement: verification policy

Every phase that publishes exercises or assessments must meet [`docs/testing/VERIFICATION_POLICY.md`](../testing/VERIFICATION_POLICY.md) and the [authoring standard](../curriculum/EXERCISE_AUTHORING_STANDARD.md) as part of its acceptance criteria. A unit is not complete until its `verification.yaml`, negative controls, and mutation results are in place and verified by a real run.

## Phase summary

| Phase | Goal | Status |
|---|---|---|
| 0 | Architecture and planning | Approved 2026-12-28; commit 64b2132 |
| 1 | Repository and build foundation | Approved 2026-12-28; commit a0c9d0d |
| 2 | Curriculum infrastructure (metadata schema, DAG, validators, templates) | Approved 2026-12-28; commit e8ed051 |
| 3 | Complete vertical slice (array fundamentals and traversal, end to end) | Approved 2026-12-28; commit 06b62b1. Reworked by Independent Review 001 (see below). jqwik, PIT, `assessment` profile, and `UNCOVERED_FAILURE` remain open (OD-005) |
| 4 | Learning CLI and progress foundation | **Approved 2026-12-29** by Independent Review 006 at commit `0c360cc` (F-020 resolved; Reviews 001 to 005 accepted; `CI` and `Verification` passing). Plan approved 2026-12-28; tasks 1-2 in `d1ac3c7`, tasks 3-6 in `eb8eb58`, reworked by Reviews 002 to 005 |
| 5 | Documentation portal | Plan **approved with conditions** 2026-12-29 by Independent Review 007 at `4ade72e`; amended (F-021 to F-023) in `docs/planning/PHASE_5_PLAN.md`; **in progress** (see `PROGRESS.md`). A gate for the OD-005 verification infrastructure follows it, before Phase 6 |
| 6 | Core computer science curriculum | Not started |
| 7 | Advanced Java engineering (internals, concurrency, advanced testing, LLD, performance) | Not started |
| 8 | Backend and system fundamentals (databases, networking, HLD, backend, infrastructure) | Not started |
| 9 | Distributed and production engineering (messaging, caching, resilience, observability, Kubernetes) | Not started |
| 10 | Capstones and interview preparation | Not started |
| 11 | Advanced learning management (spaced repetition, regression, migration tooling, AI context packages) | Not started |
| 12 | Comprehensive verification and refinement | Not started |

## Accelerated delivery plan (approved 2026-12-29)

The owner asked for a v1.0 within five days. The feasibility assessment and the proposed plan (parallel workstreams, milestone reviews M1 to M3, v1.0 acceptance criteria, the post-v1 backlog) are in [`ACCELERATED_PLAN.md`](ACCELERATED_PLAN.md). It was **approved by the owner on 2026-12-29** (D-072 to D-075). Milestone reviews M1 to M3 replace per-phase approval gates for the work it lists; no accepted decision, review fix, or verification rule is changed.

## Independent Review 001 (inserted between Phase 4 tasks 2 and 3)

An independent review of baseline `3408b9d` found false COMPLETE verdicts, oracle input-mutation and aliasing gaps, learner-authored tests not executed, a weak `verification.yaml` checker, reference/control checks not in CI, and stale documents. Six findings (F-001 to F-006) are resolved in `docs/reviews/REVIEW_001.md`; the verdict-trust design is ADR-0008. Phase 4 tasks 3 to 6 build on the new `VerificationRequest` API, so they resume only after this work is pushed.

## Independent Review 002 (inserted before Phase 4 task 3)

A second review of baseline `c6d6fc3` found that completeness was checked per test class, not per test method (F-007), plus progress-model and store integrity gaps (F-008 to F-010), a script test-discovery flaw (F-011), and an ordering and documentation inconsistency (F-012). The resolution is in `docs/reviews/REVIEW_002.md` and ADR-0009. The verification-trust and progress-integrity defects are resolved before Phase 4 continues; the CLI tasks (3 to 6) must use `UnitTestPlan` and `VerdictMapping`.

## Independent Review 003 (during Phase 4 tasks 3 to 6)

A third review of baseline `7e58f81` found that verification evidence was not bound to its unit, tier, run, and plan (F-013), that invocation-index validation was unbounded (F-014), that published test classes no unit selects went unnoticed (F-015), and that run-time-generated tests could become mastery evidence (F-016). The resolution is in `docs/reviews/REVIEW_003.md` and ADR-0010. Phase 4 tasks 3 to 6 (CLI skeleton, read-only commands, action commands, docs and gates) were built in the same change, with the F-013 integration tests in `cli/lab-cli`.

## Independent Review 004 (after Phase 4 tasks 3 to 6)

A fourth review of baseline `0569e36` found that verifying one exercise ran every test of its module, so an unrelated unfinished exercise blocked a correct one (F-017, phase blocker); that `lab list` followed unit ids, not the curriculum's directory order (F-018); and that a failed verification printed only counts (F-019). The resolution is in `docs/reviews/REVIEW_004.md` and ADR-0011. Phase 4 is not complete until the owner has reviewed it; Phase 5 does not start without approval.

## Independent Review 005 (follow-up before scaling curriculum development)

A fifth review of baseline `4252f4c` accepted F-017 to F-019, conditionally approved Phase 4 (subject to green GitHub workflows, which passed), and raised F-020: learner code that never terminates made `lab verify` wait for ever. The resolution is in `docs/reviews/REVIEW_005.md` and ADR-0012. Curriculum scale-up continues under the approved plan once the owner has reviewed it; Phase 5 does not start without approval. *Superseded by Independent Review 006 (below): the owner has reviewed it and approved Phase 4.*

## Independent Review 006 (Phase 4 approved)

A sixth review approved Phase 4 at commit `0c360cc`. F-020 is resolved, all findings of Reviews 001 to 005 are accepted, and `CI` and `Verification` pass. The record is `docs/reviews/REVIEW_006.md`. The owner asked for a detailed Phase 5 plan, presented for approval before implementation, that preserves the established architecture, curriculum ordering, independent exercise verification, progress integrity, testing standards, and AI-independent learner workflows, and that keeps every outstanding commitment tracked (`docs/planning/PROGRESS.md`, "Outstanding commitments"). Phase 5 does not start without the owner's approval of that plan.

## Independent Review 007 (Phase 5 plan approved with conditions)

A seventh review conditionally approved the Phase 5 plan at commit `4ade72e`. Approved as written: the in-repository Java generator (D-063), the publication policy (D-064), the curriculum ordering, the schedule for the remaining CLI commands, and the OD-005 verification-infrastructure gate before Phase 6 (D-066). Conditions: F-021 (learner-facing documents still tell the learner to run the module-wide verification), F-022 (output safety: canonical paths, symlinks, protected paths, failed and concurrent replacement, recovery, no assumed atomicity), and F-023 (publication boundaries: every page, index entry, and asset; remote loading; symlinked assets; tracked versus working-tree files; developer paths; encoded spoilers). They are in the plan. The record is `docs/reviews/REVIEW_007.md`.

**Gate before Phase 6.** The verification infrastructure that Review 007 approved in principle (jqwik with a classifier fixture, PIT with a CI-enforced score and the `mutation` profile, the `assessment` profile and assessment execution, `UNCOVERED_FAILURE`, and an automated check that code samples in the docs are compiled or run) gets its own detailed plan, written after Phase 5 is reviewed, and its own approval. Phase 6 does not start until Phase 5 and that gate have each been reviewed and approved.

## Phase 1 — Repository and build foundation

**Goal:** a healthy default build with integrity checks, and nothing learner-facing yet.

**Tasks, in order (test-first where code is involved):**

1. **Git hygiene.** Add `.gitignore` covering `.idea/`, `*.iml`, `.lab/`, `target/`, `out/`. Unstage the `.idea/` files and `InterviewLab.iml` that are currently staged. Confirm the staged set is empty before the first real commit.
2. **Root POM.** Packaging `pom`. Set Java release 25, UTF-8, and centralised dependency and plugin management. Add the module list: `tooling/lab-support`, `tooling/lab-curriculum`, `tooling/lab-progress`.
3. **Maven Wrapper.** Pin Maven 3.9.x (stable). Add `mvnw`, `mvnw.cmd`, and `.mvn/wrapper/`.
4. **Module skeletons.** One module each for `lab-support`, `lab-curriculum`, and `lab-progress`. `lab-support` and `lab-progress` contain only a `package-info.java`, with no tests yet. `lab-curriculum` contains the integrity scanner and its tests, since that is the Phase 1 functionality.
5. **Non-public host integrity check (test first).** Write a failing test that seeds a file containing a denylisted host and asserts the scanner reports it. Then implement the scanner in `lab-curriculum` and make the test pass. The denylist lives in the scanner's source, not in these docs. The scan runs over all tracked text files.
6. **Repo-integrity check in the default build.** `RepositoryIntegrityTest` runs the scanner over the whole repository during the default `verify`. No separate profile is needed in Phase 1. Validators join this check in Phase 2.
7. **CI workflow.** A GitHub Actions workflow on public runners with JDK 25 that runs `./mvnw -B verify`.
8. **Docs.** `README.md` (purpose, prerequisites, build command), `CONTRIBUTING.md` (identity, public-dependencies rule, commit conventions), and the ADRs listed in `docs/architecture/adr/`.
9. **LICENSE.** Deferred until the owner picks a licence (open decision).

**Acceptance criteria:**

- `./mvnw verify` passes on JDK 25 on macOS.
- The seeded violation test passes, which proves the scanner detects a denylisted host.
- The scanner, run over the repo, reports zero findings.
- The CI workflow file validates (its YAML parses) and references only public actions.
- No tracked file contains a denylisted host or internal path.

**Out of scope for Phase 1:** any curriculum content, the CLI, progress storage, Docker, and the portal.

## Phase 2 onward

Each phase gets its own detailed task list at the start of that phase. The detailed plan is written at that point, not now, because it depends on what Phase 1 shows.

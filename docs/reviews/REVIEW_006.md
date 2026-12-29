# Independent Review 006: Phase 4 approved

Baseline reviewed: commit `0c360cc`. This file records the outcome as the owner relayed it on 2026-12-29. The review's own report is not stored in this repository, so nothing here goes beyond what was relayed.

## Outcome

- **Phase 4 (learning CLI and progress foundation) is approved** at `0c360cc`.
- **F-020 is resolved** (bounded verification execution, ADR-0012; the resolution is in `docs/reviews/REVIEW_005.md`).
- **All previous independent-review findings are accepted** (Reviews 001 to 005).
- The GitHub `CI` and `Verification` workflows are passing.

## Instructions that came with the approval

1. Update the progress documentation, the implementation plan, and the decision log to record the approval (done in the commit that adds this file).
2. Prepare a detailed Phase 5 implementation plan, and present it for approval before any implementation starts.
3. Preserve the established architectural decisions, the curriculum ordering, independent exercise verification, progress integrity, the testing standards, and the AI-independent learner workflows.
4. Keep tracking the outstanding commitments, without silently dropping or weakening any of them.

## What changed in the repository because of this

- `docs/planning/IMPLEMENTATION_PLAN.md`: Phase 4 marked approved; Phase 5 marked "plan prepared, awaiting approval".
- `docs/planning/DECISION_LOG.md`: D-061 (the approval) and D-062 (how commitments are tracked).
- `docs/planning/PROGRESS.md`: current state, and the outstanding-commitments register, which now also lists items found missing from it while preparing the Phase 5 plan (see below).

## Gaps in the commitments register found while preparing the Phase 5 plan

These were true before the approval and are recorded here so they are not lost. None of them was dropped or weakened; they were simply not written down in one place.

- The project specification lists CLI commands that no phase of the implementation plan was assigned: `dashboard`, `roadmap`, `modules`, `topics`, `next`, `revise`, `weaknesses`, `progress`, `interview`, `benchmark`, `infra start|stop`, and `audit`. Nine commands exist (`list`, `status`, `due`, `doctor`, `start`, `hint`, `solution`, `test`, `verify`). The Phase 5 plan proposes a phase for each; the owner confirms or changes the assignments at approval.
- `docs/curriculum/EXERCISE_AUTHORING_STANDARD.md` requires a `mutation` profile run for every unit (sections 4 and 7), and no such profile exists yet. It is the same work as the PIT commitment of OD-005, so it is now listed under it.
- The same standard requires that "every code sample in the docs is compiled or run" (section 6). That is a manual checklist item today, with no automated check.
- `docs/curriculum/ROADMAP.md` tells the learner that "the CLI's `next` command" derives a recommendation, but `next` does not exist. This is a pre-existing documentation error, reported here as out of scope for this change. The Phase 5 plan includes its correction, because the portal would publish it.
- `docs/testing/VERIFICATION_POLICY.md` says "Audit reports live in `docs/testing/audits/`". That directory does not exist; the 2026-12-28 audit is recorded in `docs/planning/PROGRESS.md`. Also pre-existing and out of scope here. The Phase 5 plan adds an index `README.md` at that location and leaves the owner-approved policy text unchanged.

# Mastery and revision rules

These rules are fixed (D-009). They are implemented as pure functions in `tooling/lab-progress` (`MasteryRules`) and tested there. The progress file stores facts only; everything below is derived from them, so the rules can change without migrating anyone's data.

## Verification tiers

| Profile | Command | Decides completion? |
|---|---|---|
| `QUICK` | `./lab test` | No. Fast feedback only. |
| `FULL` | `./lab verify` | **Yes.** |
| `STRESS` | `./lab verify --stress` | No. Recorded separately. |

Each attempt is classified `COMPLETE` (every required test ran and passed), `INCOMPLETE` (failures that are all the starter's "not implemented yet" marker, or required tests that were skipped), or `INCORRECT` (any other failure).

### What an attempt must say about itself

An attempt stores its counts as the evidence for its outcome, and a record that contradicts itself is rejected when it is built and when a file is read (progress schema version 2):

| Outcome | Required counts |
|---|---|
| `COMPLETE` | `passed >= 1`, and `incomplete`, `incorrect`, and `skipped` all 0 |
| `INCORRECT` | `incorrect >= 1` |
| `INCOMPLETE` | `incorrect == 0` and `incomplete + skipped >= 1` |

`skipped` is stored explicitly. A skipped required test is evidence of incompleteness, never of success.

### Which verification results become attempts

| Verdict | Recorded as |
|---|---|
| `COMPLETE` | an attempt with outcome `COMPLETE` |
| `INCOMPLETE` | an attempt with outcome `INCOMPLETE` |
| `INCORRECT` | an attempt with outcome `INCORRECT` |
| `UNVERIFIED` | **nothing**. The reports could not be trusted (a stale or foreign report, a missing required test, a filtered run, a Maven failure), so the run says nothing about the learner's code. It never completes a unit, never starts one, and never changes the revision schedule |

The mapping is `VerdictMapping` in `lab-progress`. The `assisted` flag of a new attempt is taken from the unit's hint and solution history, not from the caller.

**Evidence must belong to what it is recorded for** (Review 003, F-013, ADR-0010). A result is recorded with `ProgressFile.withVerification(report, expectedScope, expectedRunId, at)`. The unit is `expectedScope.subject()` and the tier comes from `expectedScope.mode()` (`learner-quick` is `QUICK`, `learner-verify` is `FULL`, `learner-stress` is `STRESS`); they are not separate arguments. The report must carry that same scope (unit, mode, digest of the exact plan of required tests) and the run id that was started. So a quick or stress result cannot be recorded as `FULL`, a `reference-verify` result is never progress, one unit's reports cannot complete another, and a result against a smaller plan than the unit requires is refused. A mismatch throws `EvidenceMismatchException` and writes nothing.

**Only established coverage counts as completion.** A `FULL` result is recorded only when its plan is exact, that is, every required test has a known invocation count. A plan with a run-time-generated test (`DYNAMIC`) is refused for the full tier; the curriculum validator rejects such a test in a unit's full plan, so a published unit cannot depend on one.

## Unit status

- `NOT_STARTED`: no start time and no attempts.
- `IN_PROGRESS`: started, or has attempts, and the latest `FULL` attempt is not `COMPLETE` (or there is none).
- `COMPLETE`: the **latest** `FULL` attempt is `COMPLETE`. A later failing `FULL` attempt makes the unit `IN_PROGRESS` again, so a regression is visible.

## Assisted or unassisted

A hint view or a solution view makes a unit *assisted*, and that never reverts. Each attempt records whether it was assisted when it ran. A `COMPLETE` unit is reported as assisted when its latest `FULL` attempt was assisted. Assisted and unassisted results are always shown apart.

## Stress

A unit's stress result is the outcome of its latest `STRESS` attempt, or "not run". It does not change status.

## Revision schedule

Intervals in days, by stage: **1, 3, 7, 16, 35**. Only `FULL` attempts count; the stage never goes past the last interval, so the final interval repeats.

Process the `FULL` attempts in time order:

1. Before the first `COMPLETE`, nothing is scheduled.
2. The first `COMPLETE` sets stage 0, with that attempt as the reference time.
3. The next review is due at `reference + interval[stage]`.
4. A later `COMPLETE` at or after the due time moves up one stage, and that attempt becomes the reference.
5. A `COMPLETE` before the due time is ignored for scheduling. Practising early earns nothing and costs nothing.
6. Any non-`COMPLETE` `FULL` attempt after the first completion drops back to stage 0, and that attempt becomes the reference. The next review is due one day later.

Results depend only on the attempts and their timestamps, and never on the current time. "Due" is `now >= due`.

### Attempts with the same timestamp

Attempts are ordered by time. **When two attempts of the same profile have the same instant (including the same instant written differently, such as `...:00Z` and `...:00.000Z`), the one recorded later is treated as later.** Recording order is the tie-breaker: the file keeps attempts in the order they were recorded, and the sort is stable. So for a `COMPLETE` and an `INCORRECT` `FULL` attempt at one instant, the unit is `COMPLETE` if the `COMPLETE` was recorded last and `IN_PROGRESS` if it was recorded first. Attempts at different instants never depend on recording order. Tests pin all of this, including after a write and reload.

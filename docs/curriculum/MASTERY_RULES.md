# Mastery and revision rules

These rules are fixed (D-009). They are implemented as pure functions in `tooling/lab-progress` (`MasteryRules`) and tested there. The progress file stores facts only; everything below is derived from them, so the rules can change without migrating anyone's data.

## Verification tiers

| Profile | Command | Decides completion? |
|---|---|---|
| `QUICK` | `./lab test` | No. Fast feedback only. |
| `FULL` | `./lab verify` | **Yes.** |
| `STRESS` | `./lab verify --stress` | No. Recorded separately. |

Each attempt is classified `COMPLETE` (all tests in scope passed), `INCOMPLETE` (failures, all of them the starter's "not implemented yet" marker), or `INCORRECT` (any other failure).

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

Results depend only on the attempts and their timestamps, not on the order in which they were recorded, and never on the current time. "Due" is `now >= due`.

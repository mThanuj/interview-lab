# Independent Review 005: findings and resolution

Baseline reviewed: commit `4252f4c`. This report is a historical record of what the review found and what was done. Current repository status is in `docs/planning/PROGRESS.md`.

The review accepted the Review 004 resolution (F-017 to F-019) and conditionally approved Phase 4, subject to green GitHub workflows (they passed: D-056). It raised one new finding, F-020.

All results come from runs on 2026-12-29 on macOS with Temurin 25 and Maven wrapper 3.9.16, run offline (`-o`). They have not been run on Windows. The guarantees from Reviews 001 to 004 (run identity, method-level scope, evidence binding, test ownership, exercise-scoped verification, curriculum order, failure diagnostics) are unchanged and their regression tests still pass.

The first push of this change, `1d6256f`, passed `Verification` on GitHub (run 52478522295, all four jobs) but failed `CI` (run 52478522465): a termination of the CLI while the build was still starting left the build running. That defect is described below and was fixed in `3481ace`, which passed both workflows (`CI` run 52496652412, `Verification` run 52496652491).

## Confirmed versus rejected

| Finding | Verdict | Summary |
|---|---|---|
| F-020 non-terminating learner code (verification is unbounded) | **Confirmed with real Maven** | Reproduced on the baseline code in a throwaway copy of `4252f4c`: with DS-ARRAY-001 implemented from the reference, `./lab verify DS-ARRAY-001` exited 0 in 13 seconds. With `reversedCopy` replaced by `while (true) { }`, the same command was still running after 180 seconds, with 5 processes whose command line names the copy still alive (`pgrep -f`); they were killed by hand afterwards and none was left. |

## Root cause

Nothing in the verification bounded the learner's code. `ProcessMavenRunner` waited for Maven with no limit, no per-test timeout was configured for JUnit, and Surefire had no fork timeout. A learner method that never returns therefore blocked the test, which blocked the test JVM, which blocked Maven, which blocked the CLI, indefinitely. Learner code is untrusted input to the verification, and it was treated as if it always terminated.

## Resolution (ADR-0012)

- **Three nested limits per tier (`Timeouts`):** a per-test limit enforced by JUnit in a separate thread (so a loop that ignores interrupts is abandoned and the remaining tests still run), a test-JVM limit enforced by Surefire, and a whole-build limit enforced by the CLI. Defaults: quick 10 s per test and 120 s per run, full 20 s and 300 s, stress 60 s and 600 s; the build limit adds 600 s for Maven itself. `LAB_TIMEOUT_SCALE` (above 0, at most 100) multiplies the defaults; `LAB_TEST_TIMEOUT_SECONDS` and `LAB_RUN_TIMEOUT_SECONDS` (1 to 86400) set them exactly. An invalid value stops the command before Maven starts (exit 4, naming the variable). The limits are passed as `-D` properties before `LAB_MAVEN_ARGS`, so Maven arguments can still override them.
- **Process-tree supervision (`ProcessSupervisor`):** on timeout, thread interrupt, or termination of the CLI itself (a shutdown hook), it snapshots the child and all descendants first, asks them to terminate, waits a grace period, then kills the survivors and anything they started. An interrupt keeps the thread's interrupt flag.
- **Verdict semantics (`Termination`, `SurefireVerdicts`):** a test stopped by JUnit's timeout (`TimeoutException` with JUnit's `method() timed out after N unit` message, both required) is a `TIMEOUT` finding, counted in `timedOut` and in none of the other counts. Any timed-out test, and any build that was stopped (`TIMED_OUT`) or cancelled (`CANCELLED`), makes the verdict `UNVERIFIED`: never `INCORRECT`, never a pass, never recorded. For a stopped build, Maven's exit code is not blamed and the missing tests collapse to one line naming the unfinished test classes (at most ten). `MavenLog` recognises Surefire's own fork timeout in the log, because Maven then exits with an ordinary failure.
- **What the learner sees (`Diagnostics`):** "a check ran out of time, which is not a verdict on your code" (or "the check was cancelled"), the timed-out tests by name, what to look for, the limits in force with `LAB_TIMEOUT_SCALE`, and the Maven log and Surefire report locations. At most ten problems are listed.
- **No fifth verdict.** `UNVERIFIED` already means "nothing was concluded and nothing is recorded"; a new verdict would need a progress-schema change with no behavioural difference.
- **Hook before child (found in CI, fixed test-first):** the shutdown hook is registered before the child is started, and starting the child is mutually exclusive with the hook. If the CLI is terminated before the start, nothing is started; during the start, the hook waits for it to complete and then stops the child. See the last section.
- **Found while finishing this change, fixed test-first:** when Maven exited 0 although a test timed out, the disagreement message said "Maven succeeded although 0 counted tests failed". The verdict was already `UNVERIFIED`; the message now lists only the non-zero counts ("1 test(s) timed out").

## Regression tests introduced

| Area | Test | What it pins |
|---|---|---|
| Verdicts | `lab-verify` `TimeoutVerdictTest` (17) | a timed-out test is `UNVERIFIED`, not `INCORRECT`, with a `TIMEOUT` finding; a genuine failure beside it is still listed; an assertion that merely mentions timing out, a `TimeoutException` from learner code, and a JUnit-shaped message of another type stay `INCORRECT`; parameterized invocations; a stopped run is never complete even if every reported test passed or Maven exited 0; Maven's exit code is not blamed and the unfinished classes are named, bounded at ten; cancellation; bounded details; the exit-0 disagreement message |
| Limits | `cli/lab-cli` `TimeoutsTest` (13) | per-tier defaults that nest (test, run, process), larger budgets for larger tiers, scaling (including fractions, never below one second, and the allowance for Maven itself), exact overrides that are not scaled, bounds and formats of every variable, a test limit longer than the run refused, the `-D` properties, the learner-facing description |
| Supervision | `ProcessSupervisorTest` (16) | real POSIX processes: normal exit and exit codes, a process that never ends, one that ignores SIGTERM (killed after the grace), one that cleans up on SIGTERM (given the grace to finish), descendants and an orphan of a fast-exiting parent, a thread interrupt (cancelled, flag kept), an interrupt before start (no build started at all), the CLI itself receiving SIGTERM, including as the first thing the child does (while the CLI may still be inside `Process.start()`), invalid limits, a program that cannot start, the log directory |
| Fork timeout | `ForkTimeoutTest` (9) | Surefire's fork-timeout message recognised; ordinary failures, fork crashes, missing, binary, and huge logs are not timeouts; a successful or already-stopped build is never relabelled |
| CLI | `TimeoutCliTest` (13) | a stopped run is `UNVERIFIED` (exit 4), records nothing, and leaves earlier completion unchanged; the learner is told what to do and how to change the limits; output is bounded; each tier gets its own budget; the scale reaches the run; a bad setting stops before Maven; a later run is unaffected |
| Command | `ProcessMavenRunnerTest` (8, +2) | the limits are on the command line before the extra arguments, so a later `-D` can raise them |
| End to end | `tooling/scripts/cli-check.sh` scenarios 12 to 14 | real Maven through `./lab` (below) |

## Evidence

All rows are **verified here** (Temurin 25, Maven wrapper 3.9.16, offline `-o`, macOS) unless marked otherwise.

| Command | Result |
|---|---|
| F-020 reproduction on the baseline (throwaway copy of `4252f4c`, `git archive`) | correct code: exit 0 in 13 s. `reversedCopy` as `while (true) { }`: still running after 180 s, 5 processes of the copy alive; killed by hand, 0 left |
| `./mvnw -o -B verify` (default, all modules) | BUILD SUCCESS. lab-support 1, lab-verify 135, lab-curriculum 167, lab-progress 160, lab-cli 110 tests; 0 failures, 0 errors, 0 skipped |
| `tooling/scripts/reference-verify.sh 020-data-structures` | `COMPLETE passed=63`, exit 0 |
| `tooling/scripts/verdict-trust-check.sh 020-data-structures` | a run of 6 of 63 required tests is `UNVERIFIED` (exit 4) |
| `tooling/scripts/learner-tests-check.sh 020-data-structures` | passes |
| `tooling/scripts/negative-controls.sh 020-data-structures` (`reference-verify`) | 31 controls, 0 not killed |
| `tooling/scripts/negative-controls.sh 020-data-structures learner-verify` | 31 controls, 0 not killed |
| `tooling/scripts/cli-check.sh` (`LAB_MAVEN_ARGS=-o`) | passes: the eleven isolation scenarios of Review 004 (quick 26, full 31, stress 3), the new timeout scenarios 12 to 14, and the starter and whole-reference-tree scenarios, real Maven through `./lab`. 225 s on `1d6256f`; 210 s on the start-up fix (1-minute load average 10 to 34 during the run) |
| `cli-check.sh` on the start-up fix, during a period of heavy machine load (load average 35 to 48 on 8 cores, from other work on the machine) | failed in scenario 11 after 1827 s: verifying B (the reference solution, `COMPLETE` earlier in the same run) was `UNVERIFIED`, exit 4, because Surefire stopped the test JVM at the 300 s limit with 27 tests passed; nothing recorded. This is the documented limit of timeouts on an overloaded machine (`KNOWN_LIMITATIONS.md`), and the result was `UNVERIFIED`, not `INCORRECT`. The re-run above passed |
| Fault injection on the Review 005 logic (32 mutants in `SurefireVerdicts`, `ProcessSupervisor`, `Timeouts`, `ProcessMavenRunner`, `MavenLog`, `Diagnostics`, and `VerificationService`; each run against the lab-verify and lab-cli tests in a throwaway copy; not committed) | First pass: 27 killed, each by a test aimed at it; 5 survived, all real gaps, none equivalent: V11 (a timed-out run with exit 1 also blamed "a build, compilation, or environment failure"), P6 (an already-interrupted thread started a build and then stopped it), T4 (the allowance for Maven did not scale), P7 (no grace: SIGKILL at once), D4 (a cancelled run headed "could not be trusted"). Each now has a test that kills it; re-run, 32 of 32 killed. The first P7 test (a trap that only echoes) did not kill it, because an immediate SIGKILL lands a few milliseconds after SIGTERM and a shell builtin finishes first; the clean-up in the test now takes 0.5 s. After the hook fix, the eight supervisor mutants were run again on the new code, with P8 added (the hook registered after the child starts, which is the old defect): 8 of 8 killed, P8 by the new start-up test |
| Red before green | the exit-0 message test failed against the code before the fix ("Expecting no elements ... Maven succeeded although 0 counted tests failed"), then passed; the five mutation-gap tests each failed against their mutant; the start-up test failed 2 of 3 runs against the old supervisor (`process ... is still alive; the CLI exited with 143; its output: []`) and passed 6 of 6 after the fix, each run taking the 5 s grace |
| GitHub Actions on `1d6256f` | `Verification` passed (run 52478522295: reference overlay, negative controls, learner CLI end to end, learner-authored tests); `CI` failed (run 52478522465) in `ProcessSupervisorTest.killingTheCliItselfStopsTheProcessesItSupervises`: `the CLI exited with 143 319 ms after SIGTERM (its grace is 5000 ms); its output: []` |
| GitHub Actions on `3481ace` (the start-up fix) | `CI` passed (run 52496652412); `Verification` passed (run 52496652491, all four jobs) |

### `cli-check.sh` timeout scenarios (real Maven, DS-ARRAY-001 = A)

| # | Scenario | Observed |
|---|---|---|
| 12 | A implemented, with `reversedCopy` a busy loop that ignores interrupts and `indexOfFirstNegative` blocked on a latch for ever; 2 s per test | `UNVERIFIED`, exit 4, in 43 s; the output has a "timed out" section naming `ArrayBasicsTest#...`, says a timeout is not a verdict, and names `LAB_TIMEOUT_SCALE`; no `INCORRECT`; status `NOT_STARTED`, nothing recorded; no process of the build left |
| 13a | the same busy loop with `LAB_TIMEOUT_SCALE=0.01` (the test JVM is stopped) | `UNVERIFIED`, exit 4; "stopped after" and "did not finish" shown, no per-test "did not run" lines; nothing recorded; no process left |
| 13b | `LAB_TIMEOUT_SCALE=0.001` (a 2 s budget: the CLI stops Maven itself) | `UNVERIFIED`, exit 4, "stopped after 2 s"; nothing recorded; no process left |
| 14 | A verified `COMPLETE`, then re-verified with the busy loop | the re-check is `UNVERIFIED` (exit 4); `.lab/progress.json` byte-for-byte unchanged, status still `COMPLETE`; no process left |

## Found in CI: a termination during start-up left the build running (fixed)

**Symptom.** `ProcessSupervisorTest.killingTheCliItselfStopsTheProcessesItSupervises` failed four times on 2026-12-29: in the first local full build of this change, twice during the fault-injection runs (three builds in parallel), and in `CI` on GitHub on the first push. Each time the CLI JVM exited about 0.3 s after SIGTERM with exit code 143 and no output, and the supervised child (which ignores SIGTERM) survived. It passed in between: alone, in runs of its class, in three other full builds, and in 40 runs of a diagnostic copy, including under full CPU load. After the first occurrence the owner chose to leave it until it recurred, and the test was changed to put the CLI's exit value, exit time, and output into its failure message; that is how the later occurrences were diagnosed.

**Investigation.** Three hypotheses were tested first without reproducing it: a signal between starting the child and registering the hook, sent from a separate harness within 1 ms of the child starting (32 runs); the background launch of the build; and false negatives from `ProcessHandle.isAlive()` (1.2 million calls on a live process, none false). The recurrences carried the evidence. A hook that ran would have waited the 5 s grace, and a hook that threw would have printed a stack trace, so the hook had not run. The constant exit time of about 300 ms matches HotSpot's wait at exit for threads in native code (the process reaper sits in `waitpid` while a child is alive), so the JVM exited with the child still running.

**Root cause.** `ProcessSupervisor.run` started the child and only then registered the shutdown hook. In a fresh JVM, `Process.start()` can still be completing (the first start initialises the process reaper) after the child has been exec'd and has begun running. A SIGTERM in that window shut the JVM down with no hook registered, and the build kept running. In real use that is Ctrl-C, or a closed terminal, at the moment a verification starts. The external harness missed it because its JVM, on an idle machine, finished `start()` before the child got going.

**Confirmation and fix.** A new test has the child send SIGTERM to the CLI as its very first action. It failed 2 of 3 runs against the old code with the same signature, and passed 6 of 6 after the fix. The fix registers the hook before the child is started and makes the start and the hook mutually exclusive (`StartGuard`): once shutdown has begun nothing is started, and a shutdown that begins during the start waits for it and then stops the child. Under the parallel load that had reproduced the failure, three baselines passed, and the reintroduced defect (mutant P8) is killed by the new test.

## Remaining limitations

See `docs/planning/KNOWN_LIMITATIONS.md` ("Verification limits"): timeouts catch non-termination, not slowness; a hung method costs up to its per-test limit per test; a fork-level hang names the class, not the test; an abandoned test thread runs until its JVM exits; only the CLI is bounded (the scripts run trusted code without a limit); the process-tree stop is best effort against a process that forks faster than it is killed; Windows is unverified.

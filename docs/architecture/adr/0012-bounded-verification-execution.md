# ADR-0012: Bounded verification execution

- **Status:** Accepted, 2026-12-29
- **Context:** Independent Review 005 (F-020). Builds on ADR-0008 (run identity and verdict trust), ADR-0010 (evidence binding), and ADR-0011 (exercise-scoped verification).

## Context

A learner's code is untrusted input to the verification: it can loop forever, recurse without a base case, deadlock, block on something that never happens, or simply run very slowly. Until now `ProcessMavenRunner` waited for Maven with no limit, so one such method made `lab verify` hang for ever, with the Maven process and the forked test JVM still running (reproduced on `4252f4c`: a `reversedCopy` containing `while (true) {}` left `./lab verify DS-ARRAY-001` running after 120 seconds, when a normal run takes about 15).

Stopping the hang is the easy part. The decisions that matter are what a timeout *means* for the verdict, and what must be true afterwards: nothing recorded as a result, no process left running, and the evidence that did arrive still visible.

## Decision

### 1. Three nested limits, per tier (`Timeouts`)

| Layer | Enforced by | Stops |
|---|---|---|
| Per test | JUnit (`junit.jupiter.execution.timeout.default`, `thread.mode.default=SEPARATE_THREAD`) | one test; the thread is abandoned, so a loop that ignores interrupts does not stop the remaining tests |
| Test JVM | Surefire (`surefire.timeout`, `surefire.exitTimeout`) | the forked JVM, if something still blocks it |
| Whole build | the CLI (`ProcessSupervisor`) | the Maven process tree, whatever it is doing, including compilation and dependency resolution |

Defaults (seconds): quick 10 per test and 120 for the run; full 20 and 300; stress 60 and 600. The process limit is the run limit plus 600 for Maven itself to start and compile. The provided test classes take well under a second, so the limits catch non-termination, not slow machines (the stress tier gets the largest inputs and the longest limits).

Configuration, all optional environment variables: `LAB_TIMEOUT_SCALE` (a number above 0 and at most 100) multiplies every default, for a slower machine; `LAB_TEST_TIMEOUT_SECONDS` and `LAB_RUN_TIMEOUT_SECONDS` (whole seconds, 1 to 86400) set the two budgets exactly and are not scaled. A single test may not be allowed longer than the whole run. An invalid value stops the command before Maven starts (exit 4, naming the variable).

The limits are passed as ordinary `-D` properties before `LAB_MAVEN_ARGS`, so a learner can still override one with Maven arguments.

### 2. Verdict semantics

A timeout is an infrastructure fact. It is **never `INCORRECT`**, because a loop that does not end within N seconds on one machine is not a proof about the code, and it is **never a pass**.

- A test JUnit stopped for exceeding its limit (`TimeoutException`: `method() timed out after N seconds`) is a `TIMEOUT` finding, counted in `timedOut`, in none of passed, incomplete, incorrect, or skipped. Any timed-out test makes the verdict `UNVERIFIED`, even beside a genuine failure; the genuine failures are still listed.
- A build the CLI had to stop, or that the learner cancelled, is carried to the classifier as a `Termination` (`TIMED_OUT` or `CANCELLED`). The verdict is `UNVERIFIED` whatever the reports say, even if every reported test passed and Maven's exit code was 0. Maven's exit code is not blamed (it is the kill's), and the many "test did not run" problems collapse to one line naming the test classes that did not finish.
- `UNVERIFIED` is never recorded (ADR-0008, ADR-0010). A timed-out run changes no progress and leaves earlier completion as it was. The exit code is 4 (environment or untrusted run); the message says "a check ran out of time, which is not a verdict on your code", names the tests or classes, says what to look for, shows the limits in force and `LAB_TIMEOUT_SCALE`, and names the Maven log and Surefire reports.

A new verdict was considered and rejected: the four verdicts and their exit codes are a documented contract, `UNVERIFIED` already means "nothing was concluded and nothing is recorded", and a fifth state would need a progress-schema decision with no behavioural difference.

### 3. Cancellation and cleanup (`ProcessSupervisor`)

When the limit passes, the waiting thread is interrupted, or the CLI receives SIGTERM or SIGINT (a shutdown hook), the supervisor snapshots the child and **all its descendants first** (a grandchild is no longer reachable from its parent once the parent is dead), asks them to terminate, waits the grace period, then kills whatever is still alive, including processes that ignore the polite request, and anything the survivors started. A thread interrupt keeps its interrupt flag set for the caller and yields a `CANCELLED` termination.

The shutdown hook is registered **before** the child is started, and starting the child is mutually exclusive with the hook: if the CLI is terminated before the start, nothing is started; if it is terminated during the start, the hook waits for the start to complete and then stops the child. Registering the hook after the start left the build running whenever SIGTERM arrived while `Process.start()` was still completing (found in CI on the first push of this change; see REVIEW_005).

## Alternatives rejected

- **Per-test timeout only.** A busy loop that ignores interrupts is only abandoned with `SEPARATE_THREAD`; a blocked build, a hung compile, or a fork that does not exit still needs the outer limits.
- **A process timeout only.** One non-terminating test would then cost the whole budget and name no test.
- **Treating a timeout as `INCORRECT`.** Unsound on a slow or loaded machine, and it would write a failing attempt into the learner's history for an environmental cause.
- **A fixed global timeout.** The stress tier legitimately runs longer than quick.

## Consequences

- A learner whose code never ends gets an answer in bounded time and a pointer to the test.
- Each timed-out test costs up to the per-test limit, one after another, so a method that hangs and is used by many tests can use most of the run budget before the run is stopped. The result is `UNVERIFIED` either way.
- A test abandoned in a separate thread keeps spinning until its JVM exits at the end of the run; it can slow the remaining tests of that run.
- `SEPARATE_THREAD` runs each test method in another thread; tests that rely on thread-local state of the main thread would behave differently. The provided tests do not.
- The scripts that run Maven directly (`reference-verify.sh`, `negative-controls.sh`, and so on) are not bounded by this ADR. They run the reference solution and the negative controls, which are trusted, finite code. See `KNOWN_LIMITATIONS.md`.
- Windows: process-tree stopping uses `ProcessHandle`, which is portable, but `lab.cmd` and the supervisor have not been run on Windows.

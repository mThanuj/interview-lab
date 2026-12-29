# ADR-0005: Learning CLI with picocli

- **Status:** Accepted, 2026-12-28

## Context

The CLI must run on macOS, Linux, and Windows, provide consistent help text, and parse subcommands and options predictably.

## Decision

- Java with picocli, packaged as a runnable jar.
- `./lab` for macOS and Linux, and `lab.cmd` for Windows. Both are thin wrappers around the jar.
- Exit codes: 0 success, 1 usage, 2 incomplete, 3 incorrect, 4 environment, 5 internal.

## Alternatives rejected

- **Shell scripts:** poor Windows support and no structured parsing.
- **A Python CLI:** adds a second runtime to a Java learning repo.

## Consequences

- Shares code with the curriculum and progress modules.
- `lab.cmd` is unverified until it runs on Windows, which is tracked in KNOWN_LIMITATIONS.

## Update (2026-12-29, Phase 4 tasks 3 to 6)

- The CLI lives in `cli/lab-cli` (`com.interviewlab.lab.cli`). The packaged jar is not self-contained; `mvn package` writes `target/classpath.txt` next to it (maven-dependency-plugin), and `./lab` and `lab.cmd` run `java -cp <jar>:<classpath.txt>`. They build the CLI on first use, and `./lab` rebuilds when a source file is newer than the jar.
- Commands: `list`, `status <unit>`, `due`, `doctor` (read-only); `start`, `hint <unit> [level]`, `solution <unit> [--yes]`, `test <unit>` (quick tier), `verify <unit> [--stress]` (full tier, or stress).
- A verification runs Maven with a fresh `lab.run.id`, classifies the reports against the plan from `UnitTestPlan`, and records through `ProgressFile.withVerification` (ADR-0010). An UNVERIFIED result exits 4 and records nothing. Exit codes: 0 verdict COMPLETE or a successful command, 1 usage (including an unknown unit), 2 INCOMPLETE, 3 INCORRECT, 4 environment (UNVERIFIED, unreadable curriculum or progress file), 5 internal (including an evidence mismatch).
- Progress is `.lab/progress.json` in the repository root; `LAB_MAVEN_ARGS` adds Maven arguments (for example `-o`).


## Update (2026-12-29, Review 004)

- `lab verify` and `lab test` run only the requested exercise's tests (ADR-0011, F-017), so an unfinished neighbouring exercise cannot block a correct one.
- `lab list`, `lab due`, and every consumer of the loader follow the curriculum order (domain, level, topic, subtopic, unit prefixes), not the ids (F-018).
- A verdict that is not COMPLETE prints the failed tests with messages, the not-implemented, incorrect, and skipped categories, and the locations of the Maven log and Surefire reports (F-019). Output is bounded; the log has everything.
- `lab doctor` warns (exit code unchanged) about learner tests that no exercise owns.

## Update (2026-12-29, Review 005)

`lab verify` and `lab test` are time-limited (ADR-0012, F-020). `MavenRunner.run` returns a `RunResult` (exit code and how the build ended), and `ProcessMavenRunner` runs Maven under a `ProcessSupervisor` that stops the whole process tree on timeout, interrupt, or termination of the CLI. A timeout or cancellation exits 4 with `UNVERIFIED` and records nothing. `LAB_TIMEOUT_SCALE`, `LAB_TEST_TIMEOUT_SECONDS`, and `LAB_RUN_TIMEOUT_SECONDS` configure the limits.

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

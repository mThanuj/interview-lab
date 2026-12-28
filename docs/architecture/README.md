# Architecture

## Module layout

```text
interview-lab/
├── pom.xml                      root parent and aggregator
├── mvnw, mvnw.cmd, .mvn/        Maven Wrapper (3.9.x)
├── tooling/
│   ├── lab-support/             shared test support, NotImplementedYet, operation counters
│   ├── lab-curriculum/          metadata model, loader, validators, no-external-host scan
│   └── lab-progress/            progress store, mastery and revision rules
├── cli/lab-cli/                 learning CLI (Phase 4)
├── modules/                     one Maven module per domain (from Phase 3)
├── reference-solutions/         overlay source roots, not modules
├── curriculum/                  lessons and unit.yaml metadata, in educational order
├── assessments/
├── infrastructure/              Docker Compose and Kubernetes configuration
├── docs/
└── .github/workflows/
```

## Granularity rule

A Maven module is created only when a dependency set or lifecycle differs from the rest, or when the boundary is a substantial project. Everything else is a package inside its domain module.

## Naming

Educational directories use zero-padded tens (`010-…`). Java packages use `lNNN_`, `tNNN_`, `sNNN_`, and `uNNN_` prefixes, with no hyphens. Stable IDs are opaque and assigned once.

## Reference and learner separation

Reference solutions are overlays for the same packages as the starters. The `reference-verify` profile swaps them in. The default and learner profiles never compile them. See ADR-0002.

## Build profiles

| Profile | Runs |
|---|---|
| default | compile starters, unit and component tests, tooling and architecture tests, integrity checks |
| `learner-quick` | quick-tier exercise tests against starters (fast feedback, not completion) |
| `learner-verify` | quick and full tiers plus learner-authored tests against starters; the completion check |
| `learner-stress` | stress-tier tests against starters |
| `reference-verify` | every exercise test against reference overlays |

Each verification profile builds in its own `target/<profile>` directory and stamps its Surefire reports with a run id, mode, and source root, so a verdict can be tied to the run that produced it (ADR-0008).
| `integration` | Testcontainers tests through Failsafe |
| `quality` | property, concurrency, mutation, and static analysis |
| `benchmarks` | JMH |

## Decision records

| ADR | Title |
|---|---|
| [0001](adr/0001-java-25-and-maven-wrapper.md) | Java 25 and Maven Wrapper 3.9.x |
| [0002](adr/0002-reference-overlays-and-exercise-tags.md) | Reference overlays and exercise test tags |
| [0003](adr/0003-unit-metadata-yaml-jackson.md) | Unit metadata in YAML, parsed with Jackson |
| [0004](adr/0004-progress-store-versioned-json.md) | Progress store as versioned JSON |
| [0005](adr/0005-cli-picocli.md) | Learning CLI with picocli |
| [0006](adr/0006-public-dependencies-and-git-identity.md) | Public dependencies only, and repo-local git identity |

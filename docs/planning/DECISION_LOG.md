# Decision Log

Accepted decisions, newest last. Each decision that changes the architecture also has an ADR in `docs/architecture/adr/`.

| ID | Date | Decision | Status | Reference |
|---|---|---|---|---|
| D-001 | 2026-12-28 | Java 25 LTS is the baseline. Local development uses Temurin 25. | Accepted | ADR-0001 |
| D-002 | 2026-12-28 | Maven Wrapper pins Maven 3.9.x (stable). Maven 4 (release candidate) is not used. | Accepted | ADR-0001 |
| D-003 | 2026-12-28 | Reference solutions are source-root overlays, not Maven modules. Overlays are compiled only in `reference-verify`. | Accepted | ADR-0002 |
| D-004 | 2026-12-28 | One Maven module per domain (14 domains). A module is created only where dependencies or lifecycle differ. Everything else is a package. | Accepted | Architecture README |
| D-005 | 2026-12-28 | Educational directories use zero-padded tens (`010-…`). Java packages use `lNNN_`, `tNNN_`, `sNNN_`, `uNNN_` prefixes. Maven, Git, and infrastructure directories keep conventional names. | Accepted | Architecture README |
| D-006 | 2026-12-28 | Unit metadata is `unit.yaml`, parsed with Jackson in strict mode. Validators are hand-written, with no JSON Schema library. | Accepted | ADR-0003 |
| D-007 | 2026-12-28 | Exercise tests carry a JUnit tag and run only in learner or reference profiles. Starters throw `NotImplementedYet` to mark incompleteness. | Accepted | ADR-0002 |
| D-008 | 2026-12-28 | Learner progress is a versioned JSON file in `.lab/`, git-ignored, with atomic writes and quarantine on corruption. | Accepted | ADR-0004 |
| D-009 | 2026-12-28 | Mastery rules are fixed and documented. Revision uses intervals of 1, 3, 7, 16, and 35 days, and a failure drops back to 1 day. | Accepted | Phase 4 |
| D-010 | 2026-12-28 | The CLI is picocli. Exit codes: 0 success, 1 usage, 2 incomplete, 3 incorrect, 4 environment, 5 internal. | Accepted | ADR-0005 |
| D-011 | 2026-12-28 | Only public registries and hosts. No dependence on work-internal services. A no-external-host integrity check enforces this. | Accepted | ADR-0006 |
| D-012 | 2026-12-28 | Repo-local git identity `mthanuj` / `mullagurithanuj0@gmail.com`. `commit.gpgsign=false` and `tag.gpgsign=false` are set locally. The global signing configuration is unchanged because work repositories use it. | Accepted | ADR-0006 |
| D-013 | 2026-12-28 | Upstream is planned as a public GitHub repo under the personal account. Creating the repo and pushing are outward-facing actions and wait for owner confirmation. | Accepted, action pending | ADR-0006 |
| D-014 | 2026-12-28 | Planning documents live at the paths in the owner's specification, not at the skill default path. | Accepted | Planning README |
| D-015 | 2026-12-28 | Tooling never writes learner code. Published starters are frozen. Breaking contract changes receive a new unit ID. | Accepted | Architecture README |
| D-016 | 2026-12-28 | Phase 0 documents are committed locally only after the owner approves them. Nothing is pushed until the owner asks. | Accepted, applied (64b2132) | IMPLEMENTATION_PLAN |

## Open decisions

| ID | Question | Needed by |
|---|---|---|
| OD-001 | Licence: MIT or Apache-2.0 | Phase 1, step 9 |
| OD-002 | Documentation portal tool. MkDocs Material is the leading candidate, but it needs Python. | Phase 5 |
| OD-003 | Create the public GitHub repository and push. | After Phase 0 review |

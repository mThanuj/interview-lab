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
| D-017 | 2026-12-28 | Exercise verification tests stay in `src/test/java`, tagged `@Tag("exercise")`, and are excluded from the default build. This deviates from the `src/test/unit/java` layout in the spec's section 12. Learner tests use the spec's `src/test/learner/java`. | Accepted | Phase 3 |
| D-018 | 2026-12-28 | `NotImplementedYet` lives in `lab-support`. The verdict classifier lives in a new module, `tooling/lab-verify`, so the Maven tests and the later CLI share one implementation. | Accepted | Phase 3 |
| D-019 | 2026-12-28 | The reference overlay is swapped in by the `reference-verify` profile in the domain module, which overrides the `main.source.directory` property (a profile cannot set `sourceDirectory` itself). Learner tests are added with build-helper only in `learner-verify`. | Accepted | Phase 3 |
| D-020 | 2026-12-28 | A failing test is INCOMPLETE if `NotImplementedYet` appears in its failure type, message, or body. Assertion libraries wrap unexpected exceptions, so the type alone is not enough. Any other failure is INCORRECT. | Accepted | Phase 3 |
| D-021 | 2026-12-28 | The curriculum validator adds `OVERLAY_MISMATCH`: a unit's starter and reference overlay must contain the same `.java` files at the same relative paths. | Accepted | Phase 3 |
| D-022 | 2026-12-28 | `build-helper-maven-plugin` 3.9.0 is added, and only the data-structures module uses it. | Accepted | Phase 3 |
| D-023 | 2026-12-28 | The Exercise Verification Policy (`docs/testing/VERIFICATION_POLICY.md`) is mandatory for every exercise, assessment, and reference solution. | Accepted | Policy |
| D-024 | 2026-12-28 | The public GitHub repository exists at `github.com/mThanuj/interview-lab` (created on the personal account, not the work host). `origin` is set locally. Pushing is held until the owner approves. | Accepted | D-025 | 2026-12-28 | `sumRange` returns the exact sum and throws `ArithmeticException` only if that exact sum does not fit in `int`; partial sums are irrelevant (resolves OD-004). `prefixSums` throws if any prefix does not fit, because each prefix is itself an output. | Accepted | Phase 3 |
| D-026 | 2026-12-28 | Javadoc contracts now also state: `reversedCopy` and `prefixSums` always return a new array; `sumRange` checks null before bounds; `transpose` checks nulls before shape and reports the first row differing from row 0. These clarify behaviour the first draft left unspecified. | Accepted | Phase 3 |
| D-027 | 2026-12-28 | Exercise tests have three tiers by tag: quick (`exercise`), full (`exercise`+`full`), stress (`exercise`+`stress`). `learner-verify` (quick+full) is the completion check. | Accepted | Phase 3 |
| D-028 | 2026-12-28 | Every unit with starter code needs `verification.yaml`, enforced by the curriculum validator (`MISSING_VERIFICATION`, `INVALID_VERIFICATION`, `MISSING_TEST_REF`, `MISSING_NEGATIVE_CONTROL`). Negative controls live under `reference-solutions/<module>/negative-controls/`. | Accepted | Phase 3 |
| D-029 | 2026-12-28 | The curriculum domain folder is `020-data-structures`, matching the module and the spec. | Accepted | Phase 3 |
| D-030 | 2026-12-28 | Module Maven commands use `-pl modules/<module> -am` so the `lab-support` dependency resolves from the reactor. | Accepted | Phase 3 |
| D-031 | 2026-12-28 | The owner lifted the push hold and asked for periodic pushes to `origin`. Push at verified task boundaries, never force-push, run the host scan first. Supersedes OD-003. | Accepted | Phase 4 |
| D-032 | 2026-12-28 | Verdicts are trusted only when tied to one run: each verification profile builds in `target/<profile>`, Surefire stamps `lab.run.id`, mode, and source root, and `SurefireVerdicts.classify(VerificationRequest)` checks them along with required classes, declared test counts, and the Maven exit code. A new verdict `UNVERIFIED` (exit 4) never counts as progress. | Accepted | ADR-0008, Review 001 F-001 |
| D-033 | 2026-12-28 | `learner-verify` has no include filter (only `stress` is excluded), so learner-authored tests, which carry no tag, execute. | Accepted | Review 001 F-003 |
| D-034 | 2026-12-28 | Oracles are snapshot-first (copy input, compute expected from the copy, call, compare, check input unchanged); methods that may return a new object get an aliasing check. Published starter Javadoc contracts were not changed. | Accepted | Review 001 F-002 |
| D-035 | 2026-12-28 | `verification.yaml` gains `seed` and `trials` per claim and `mutation` result fields. `VerificationChecker` parses test sources, requires cited classes to be in `tests.selectors` by exact name, tagged `exercise`, and executable, requires `full` or `stress` evidence for `exhaustive` and `sampled` claims, and validates negative-control ids, headers, and overlay targets. | Accepted | Review 001 F-004 |
| D-036 | 2026-12-28 | Negative-control runs are isolated (own build directory, unique run id) and judged through `ReportCheck`. A control counts as killed only by a real failing test; the pre-flight run of the unmodified reference must be `COMPLETE`. A `verification.yml` workflow runs reference, learner, and control checks in CI. | Accepted; workflow passed its first GitHub run (6407695) | Review 001 F-005 |
| D-037 | 2026-12-28 | The required scope of a verification run is a plan of test methods derived from the test sources (never from the reports). The classifier requires every planned method and its invocations; Surefire's declared count is not used for completeness. Run-time-generated invocations need at least one gap-free invocation and carry a caveat. | Accepted | ADR-0009, Review 002 F-007 |
| D-038 | 2026-12-28 | Only classes that declare tests are required; helpers, generators, fixtures, and oracles are compiled but not required. Scripts take the plan from `TestPlanTool`. Overloaded test names, inherited tests, and `@Tags` are rejected by the planner. | Accepted | ADR-0009, F-011 |
| D-039 | 2026-12-28 | An attempt's counts must agree with its outcome. `skipped` is stored explicitly (progress schema version 2, migration 1 to 2 sets 0). | Accepted | ADR-0009, F-008 |
| D-040 | 2026-12-28 | `VerdictMapping` is the single verdict-to-attempt mapping. UNVERIFIED is never recorded. A new attempt's assistance flag comes from the unit's hint and solution history. | Accepted | ADR-0009, F-008 |
| D-041 | 2026-12-28 | The progress schema is strict: no defaults for missing or null fields except by a documented migration, duplicate keys rejected, valid unit ids required, fractional counts rejected. Only a path with nothing at all is absent. Writes use `writeFully` before `force` and the atomic move. | Accepted | ADR-0004, ADR-0009, F-009, F-010 |
| D-042 | 2026-12-29 | Attempts with equal instants keep recording order; the later recorded one wins. `negative-controls.sh` can run in `learner-verify` mode, which shows each control is killed by the completion check. | Accepted | MASTERY_RULES, F-012 |

## Open decisions

| ID | Question | Needed by |
|---|---|---|
| OD-001 | Licence: MIT or Apache-2.0 | Phase 1, step 9 |
| OD-002 | Documentation portal tool. MkDocs Material is the leading candidate, but it needs Python. | Phase 5 |
| OD-005 | Remaining amended-plan items (retained as explicit commitments by Review 001): jqwik, PIT mutation testing, `assessment` profile, `UNCOVERED_FAILURE` check. Approved in principle; needs a real run to confirm JUnit 6 compatibility. | Phase 3 follow-up or Phase 4 |

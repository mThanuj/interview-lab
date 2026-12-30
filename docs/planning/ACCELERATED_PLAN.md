# Accelerated Delivery Plan (v1.0 in five days)

- **Status:** **APPROVED by the owner 2026-12-29 (D-072 to D-075).** Day 1 (portal completion, then the verification gate and blueprint) is the first work under it.
- **Supersedes:** the sequential phase-by-phase approval gates for the work listed here (Phases 5 to 10 in part). It does not supersede any accepted decision (D-001 to D-071), any independent-review fix, the verification policy, or the commitments register.
- **Baseline:** commit `082bc9d` (Phase 5 Tasks 1 and 4 part 1 done; `CI` and `Verification` green).

## 1. Feasibility assessment

### 1.1 Remaining scope, measured

| Item | Size | Source |
|---|---|---|
| Curriculum topics named by the specification | 221 topics in 13 sections (5.1 to 5.13), across 14 domain directories with four levels each; the specification calls them "a minimum direction" | owner's specification, section 5 |
| Curriculum units today | 2 (`DS-ARRAY-001`, `DS-ARRAY-002`) | `curriculum/` |
| Size of one verified unit | about 1,900 lines in about 25 files: README, `unit.yaml`, `verification.yaml`, assessment, five hints, starter, quick/full/stress test tiers, learner test, reference solution, about 15 negative controls | measured on the two existing units |
| Full curriculum, estimated | 300 to 450 units (about 1.5 to 2 units per named topic across levels), 14 domain capstones, 3 to 5 cross-domain capstones | estimate |
| Phase 5 (portal) remaining | Tasks 2, 3, 4 part 2, 5, 6, 7, 8, 9 | `PHASE_5_PLAN.md` |
| Verification-infrastructure gate (OD-005) | jqwik with a classifier fixture, PIT with a CI-enforced score, the `assessment` profile and assessment execution, `UNCOVERED_FAILURE`, a check that code samples in the docs compile or run | D-066, Review 007 |
| CLI commands not yet built | 12 (`modules`, `topics`, `roadmap`, `next`, `progress`, `dashboard`, `benchmark`, `infra`, `interview`, `revise`, `weaknesses`, `audit`) | D-066 |
| Other phases | interview simulation (Phase 10), advanced learning management (Phase 11), comprehensive verification (Phase 12) | `IMPLEMENTATION_PLAN.md` |

### 1.2 Execution capacity, measured on this machine

| Capability | Result | Consequence |
|---|---|---|
| Daily spending limit | $200 per day (owner's standing instruction) | **the binding constraint** on how many agents run in parallel |
| Measured cost of comparable work | $28.84 for a 4 h 41 min session that produced the Review 005 fixes, the Phase 5 plan and its Review 007 amendments, Phase 5 Task 1, and Task 4 part 1 (about 4,000 lines of code, tests, and plan) | one verified unit is about the size and rigour of Task 4 part 1 (1,600 lines, 72 tests, 14 mutants); estimate **$6 to $10 per published unit** including independent checking. **Assumption, calibrated in the gate (task G6)** |
| Wall-clock throughput | Task 4 part 1 took about 30 to 60 minutes of agent time | wall time is not the limit; five parallel streams could produce about 35 units a day if money were not |
| jqwik 1.10.2 | runs offline, also under this repository's JUnit 6.1.3 platform (probe: 3 tests, 1,000 tries per property; dependency tree shows platform 6.1.3) | property testing needs no online step. Still to show in G1: the tier tags, and the method-level verdict machinery (F-007, F-013) reading jqwik's results |
| PIT 1.31.1 | **fails here**: it binds a loopback socket, and binding any loopback socket returns "Operation not permitted", sandboxed or not. Its JUnit 6 support (`pitest-junit5-plugin` 1.2.3) is unconfirmed | PIT runs in GitHub Actions and in the owner's terminal; locally, mutation evidence comes from negative controls (`negative-controls.sh`), as today. G2 settles JUnit 6 support in CI first |
| Loopback sockets in general | not permitted (probe) | real HTTP servers, embedded brokers, and Testcontainers can be verified only in CI. Networking and backend exercises use in-memory transports or Spring MockMvc (no sockets) locally, with socket-level tests in CI |
| Docker, Podman, Kubernetes | not installed | infrastructure labs (Docker Compose, Testcontainers, Kubernetes) are CI-only, or deferred |
| Maven Central | unreachable from the sandbox | every new dependency not already cached needs one online command in the owner's terminal. Not cached: commonmark (portal), Redis clients, JMH. Cached, offline use unproven: Spring Boot 4.x, Kafka, Flyway, H2, Resilience4j, ArchUnit |
| Independent reviews | seven reviews in two days, 23 findings, every one real | review throughput and rework are on the critical path; plan 20% of capacity for rework |

### 1.3 Verdict

- **A complete v1.0 of the whole specification in five days is not feasible.** At $200 a day, 15 to 20 verified units a day after integration and review overhead gives about 50 to 60 units over Days 2 to 4. The full curriculum is 300 to 450 units. Lowering the verification standard to go faster is excluded by the owner's own requirements.
- **A broad, usable v1.0 is feasible in five days**, under the conditions in section 9: a finished, reviewed portal and verification gate; about 52 verified units (2 existing, 50 new) spanning all 14 domains at foundation level, deeper in data structures, algorithms, and problem solving; the CLI commands that make it navigable; a first interview-simulation system; one cross-domain capstone. A stretch target of about 80 units is reachable only if the daily limit is raised or units come in cheaper than estimated.
- **Everything else goes to the post-v1 backlog (section 11)**, by name and specification section, not dropped silently. At the same budget, the remaining scope is roughly **6 to 8 further weeks**: 3 to 5 weeks of curriculum, about a week of domain capstones, 1 to 2 weeks of infrastructure labs (which need a machine with Docker or CI-only verification), and about a week each for Phases 11 and 12. This is an estimate, revisited at every milestone.

## 2. v1.0 definition and minimum acceptance criteria

v1.0 is the first release that a learner can use for broad interview preparation without Claude. It is accepted when all of the following hold, each shown by a real run.

1. **Portal (Phase 5) complete and reviewed.** `lab docs build|check|search`, every F-021, F-022, and F-023 requirement, `portal-check.sh` green locally and in CI, browser check done or recorded as pending the owner.
2. **Verification gate complete and reviewed.** jqwik with the classifier fixture; PIT `mutation` profile with per-exercise justified thresholds, enforced in CI; the `assessment` profile and assessment execution; `UNCOVERED_FAILURE`; the code-sample check; the two existing units retrofitted.
3. **Content.** At least 52 units published (2 existing plus the 50 "core" units in section 4), covering all 14 domains. Every published unit meets the unit Definition of Done (section 6) in full. Nothing that misses it is merged.
4. **Navigation and progress.** `lab modules`, `topics`, `roadmap`, `next`, `progress`, and `dashboard` work from metadata alone (D-066 landing for Phase 6). Topic mode and pattern mode for problem solving come from metadata tags without duplicated implementations (specification 5.3).
5. **Interview simulation, first version.** `lab interview` with at least three profiles (role, level, rounds, time limits, rubrics), a timed DSA coding round verified automatically from existing units, Java/concurrency/backend question banks and LLD/HLD design prompts with reference answers, alternatives, and rubrics (verification policy section 8), behavioural questions with a rubric, and assisted and unassisted results kept apart. No claim to reproduce any company's process.
6. **One cross-domain capstone**, infrastructure-free, with every element the specification requires (requirements, constraints, acceptance criteria, milestones, testing strategy, architecture notes, interview discussion points) and a verified reference.
7. **Repository-wide verification green, here and in CI.** Full build; `reference-verify.sh`; `verdict-trust-check.sh`; `learner-tests-check.sh`; `negative-controls.sh` in both modes; `cli-check.sh`; `portal-check.sh`; PIT in CI. Earlier test counts never drop; every earlier review regression test still passes.
8. **Honest records.** README quick start, curriculum index, coverage files, `KNOWN_LIMITATIONS.md`, the post-v1 backlog, and the commitments register all current. Every claim labelled per verification policy section 11.
9. **Independent review of the release candidate** by the owner, and approval, before the `v1.0` tag.

## 3. Dependency graph

```
M0  plan approved
 |
 +-- WS-1 Portal:  T5 search --+
 |                 T2 render (needs commonmark, owner command) -> T3 navigation -> T4p2 template/writer
 |                 -> T6 checks/audits -> T7 CLI + doc fixes -> T8 portal-check + mutants -> T9 docs/ADR
 +-- WS-2 Gate:    G1 jqwik | G3 assessment | G4 UNCOVERED_FAILURE | G5 code samples   (parallel)
 |                 G2 PIT profile + CI job ; G7 graded learner tests (after G1)
 |                 G6 retrofit DS-ARRAY-001/002 + cost calibration (after G1..G4)
 +-- WS-3 Blueprint + authoring kit (templates follow G1/G3 conventions)
 |
 v
M1  owner review (Phase 5 + gate + blueprint)  -- required before any new unit is merged (Review 007)
 |
 +-- Day 2 content: DS, AL, PS, JF             +-- WS-4: Phase 6 CLI commands
 +-- Day 3 content: CC (needs harness C0), LLD, JI, TS (needs G7)
 |                                             +-- WS-4: interview engine
 v
M2  owner review of Days 2-3 (asynchronous; Day 4 continues)
 |
 +-- Day 4 content: DB, NET, HLD, DIST (needs simulator D0), BE (needs Spring probe), DEV
 |                                             +-- WS-6: capstone spec, question banks
 v
Day 5: capstone, interview content, learning-management stretch, integration, comprehensive verification
 |
 v
M3  owner review of the release candidate -> v1.0 tag
```

Content dependencies point backwards in time only: a unit may name as a prerequisite only a unit already merged to `main`, or one reserved in the blueprint and merged in an earlier batch.

## 4. v1.0 content scope

Units are listed in recommended order inside each domain. **Core** is committed for v1.0; **stretch** is built only if the budget allows, otherwise it goes to the post-v1 backlog. Archetypes: **F** pure function or algorithm, **S** stateful structure, **C** concurrent component, **D** design or machine coding, **N** non-coding (policy section 8).

| Domain | Day | Core (50) | Stretch (about 30) |
|---|---|---|---|
| 020 Data structures (2 exist) | 2 | dynamic array (S), string building and char sequences (F), linked list (S), stack (S), ring-buffer queue and deque (S), hash map with separate chaining (S), binary search tree (S), binary heap and priority queue (S) | open-addressing hash map, trie, union-find, graph representations |
| 030 Algorithms | 2 | binary search and variants (F), elementary sorts with operation counting (F), merge sort (F), quicksort partitioning (F), BFS and DFS (F), dynamic programming fundamentals (F) | Dijkstra, topological sort, backtracking, bit manipulation |
| 040 Problem solving | 2 to 3 | two pointers, sliding window, fast and slow pointers, monotonic stack, merging intervals, top-k with a heap (all F, pattern-tagged) | binary search on the answer, union-find problems, mixed set |
| 010 Java fundamentals | 2 | equals, hashCode, and compareTo contracts (F), generics and collection contracts (F), exceptions and failure atomicity (S) | records, sealed types, and pattern matching; streams and collectors |
| 050 Java internals | 3 | reflection and annotations: a small validator (F), class loading: an isolated plugin loader (S) | references and caches, bytecode reading (N) |
| 060 Testing | 3 | write tests that catch hidden defective implementations (needs G7), property-based testing with jqwik, test doubles and isolation | characterisation tests and refactoring |
| 070 Concurrency | 3 | visibility and atomicity (C), bounded blocking queue with locks and conditions (C), executors and futures with cancellation and timeouts (C), CompletableFuture composition (C) | virtual threads, lock ordering and deadlock avoidance |
| 080 Low-level design | 3 | state machine: order lifecycle (D), strategy and observer: notifications (D), machine coding: parking lot (D), machine coding: LRU cache (D) | rate limiter with an injected clock, SOLID refactoring kata |
| 090 Databases | 4 | SQL querying on H2 (F), transactions and isolation anomalies over JDBC (S) | migrations with Flyway, index selection (N) |
| 100 Networking | 4 | message framing over streams (F), HTTP/1.1 parsing and client retries and timeouts with a fake clock (S) | connection pool, real-socket client and server (CI-only) |
| 110 High-level design | 4 | requirements and capacity estimation (F and N), design review: URL shortener (N), design review: rate-limited public API (N) | news feed or chat design, cache strategy selection |
| 120 Distributed systems | 4 | consistent hashing (S), Lamport and vector clocks (F), idempotent consumer under at-least-once delivery (S, simulated) | quorum replication, leader election (simulated network) |
| 130 Backend engineering | 4 | REST resource with validation and error handling (Spring Boot and MockMvc if the offline probe passes, otherwise a JDK-only version), rate-limiting filter (S) | background jobs with retries, a dependency-injection container |
| 140 DevOps | 4 | process supervision: exit codes and timeouts (S), configuration and secrets loading with precedence and redaction (F) | health and readiness checks |

Cross-domain capstone (Day 5): an in-memory, rate-limited key-value service that combines data structures, concurrency, low-level design, and testing. It needs no infrastructure.

The blueprint (task B1) turns this table into unit IDs, directories, packages, prerequisites, objectives, competencies, and archetypes. It is approved with M1. Changing the core list after that is a scope change for the owner.

## 5. Workstreams

At most five agents run at once, each in its own git worktree, plus the integrator (the main session). Model choice follows the owner's instruction: the strongest model for design, concurrency, distributed systems, independent checking, and review; a cheaper model for foundation units of archetypes F and S, always followed by an independent check on the strongest model.

| ID | Workstream | Days | Owns (only it may edit) | Model | Effort (agent-hours) | Cost (estimate) |
|---|---|---|---|---|---|---|
| WS-0 | Integration and release (main session) | 1 to 5 | root `pom.xml`, `.github/workflows/`, `docs/planning/`, `docs/curriculum/COVERAGE_MATRIX.md`, `ROADMAP.md`, `README.md`, `AGENTS.md`, `CLAUDE.md`, `curriculum/README.md` | strongest | 2 to 3 a day | $25 to $40 a day |
| WS-1 | Portal completion (Phase 5 Tasks 5, 2, 3, 4p2, 6, 7, 8, 9) | 1 (to 1.5) | `tooling/lab-docs/`, the `docs` command in `cli/lab-cli`, `tooling/scripts/portal-check.sh` | strongest | 8 to 10 | $50 to $70 |
| WS-2 | Verification gate (section 7) | 1 | `tooling/lab-verify/`, the validators in `tooling/lab-curriculum/` (for G4), module POM profiles, verification scripts; root POM plugin management and CI jobs through WS-0 | strongest | 6 to 8 | $40 to $60 |
| WS-3 | Blueprint and authoring kit (B1 to B4) | 1 | `curriculum/_templates/`, `docs/curriculum/blueprint/`, `docs/curriculum/coverage/`, `tooling/scripts/unit-dod-check.sh` | strongest | 4 to 5 | $20 to $30 |
| WS-4 | Learner tooling: Phase 6 CLI commands, then the interview engine, then `revise` and `weaknesses` (stretch) | 2 to 5 | `cli/lab-cli/` (except `docs`), `tooling/lab-progress/` (schema changes with a migration and tests), a new `tooling/lab-interview/` | strongest | 16 to 20 | $80 to $110 |
| WS-5 | Content streams C1, C2, C3 (one domain group each, per day, section 4) | 2 to 4 | each its own `curriculum/<domain>/`, `modules/<domain>/`, `reference-solutions/<domain>/`, `docs/curriculum/coverage/<domain>.md` | cheaper for F and S foundation units, strongest otherwise | 8 to 10 per stream per day | $100 to $140 a day for all three |
| WS-R | Independent checking (red team), one batch twice a day | 2 to 5 | writes only its reports in `docs/testing/audits/` | strongest, fresh context | 2 a batch | $10 to $15 a batch |
| WS-6 | Capstone and interview content: capstone specification and reference; question banks; profiles | 4 to 5 | the capstone and interview-content directories the blueprint assigns | strongest | 10 to 12 | $60 to $80 |

**Expected daily spend:** Day 1 about $140 to $180; Days 2 to 4 about $180 to $200; Day 5 about $150 to $190. About $830 to $970 over five days. If the measured unit cost (G6) is higher than assumed, the daily unit quota shrinks to stay within $200 and the shortfall moves to the backlog. The pause-at-$5 rule and the handoff stay in force.

### Day plan and quotas

| Day | Streams | Content quota (core units) | Integration checkpoints |
|---|---|---|---|
| 1 | WS-1, WS-2, WS-3, WS-0 | none (Review 007: no new units before the gate is approved) | I-1a midday: gate and blueprint merged; I-1b evening: portal merged; **M1**: release to the owner for review |
| 2 | C1 data structures (8), C2 algorithms (4), C3 problem solving (3) and Java fundamentals (3); WS-4 Phase 6 commands; WS-R twice | 18 | I-2a midday, I-2b evening |
| 3 | C1 concurrency (4, plus harness C0), C2 low-level design (4), C3 internals (2), testing (3), remaining algorithms (2) and problem solving (3); WS-4 interview engine; WS-R twice | 18 | I-3a midday, I-3b evening; **M2**: Days 2 and 3 to the owner (Day 4 continues meanwhile) |
| 4 | C1 databases (2) and networking (2), C2 high-level design (3) and distributed systems (3, plus simulator D0), C3 backend (2, after the Spring probe) and DevOps (2); WS-6 preparation; WS-R twice | 14 | I-4a midday, I-4b evening |
| 5 | WS-6 capstone and interview content; WS-4 finishes; review findings fixed; comprehensive verification | stretch units only if budget remains | I-5 release candidate; **M3**: owner review, then the `v1.0` tag |

## 6. Unit production pipeline and Definition of Done

Every unit goes through the same steps. None of them is optional because of the schedule.

1. **Blueprint row** (ID, path, package, prerequisites, objectives, archetype) exists in the approved blueprint.
2. **Input-domain analysis first:** `verification.yaml` written before the tests (policy section 2).
3. **Tests from the analysis:** quick, full, and stress tiers as applicable; boundary and partition tests; jqwik properties wherever an invariant exists; a differential oracle that does not share the implementation's logic; exhaustive bounds stated and true; operation counting where complexity is part of the contract; concurrency per policy section 5 with deterministic coordination.
4. **Reference solution** passes the full applicable suite in its overlay.
5. **Negative controls:** realistic defective implementations for the archetype's common mistakes (at least the policy section 10 list), every one killed under `negative-controls.sh` in both modes.
6. **PIT in CI:** score recorded with a per-exercise justification; surviving mutants investigated; equivalent ones documented.
7. **Learner material:** README (contract, explanation, worked example, complexity, trade-offs, interview questions), five progressive hints, `assessment.md` (any answer key under `reference-solutions/<module>/assessments/`, D-064), `./lab verify <unit-id>` as the learner command (F-021).
8. **Mechanical check:** `unit-dod-check.sh <unit-id>` (task B3) passes. It checks files, metadata, that every `verification.yaml` claim names an existing test, the control count and kill result, hints, the assessment, and `lab docs check`.
9. **Independent check (WS-R):** a fresh agent reads the contract and tests, not the reference, and writes further plausible wrong implementations. If any passes, the unit goes back. It also checks the verification matrix labels and spoiler exposure.
10. **Merge** by WS-0 only, after steps 1 to 9, followed by the integration build.

A unit that misses any step is not merged, is not counted, and is listed in the progress record as "in progress". Nothing unverified is labelled complete.

## 7. Verification gate (OD-005): tasks and acceptance

The gate was to receive its own plan after the Phase 5 review (Review 007). This section is that plan's task list; the detailed test-first steps are written at the start of each task, as for Phase 5. **Approving this plan is requested to count as approving the gate plan; the gate's result is reviewed at M1 together with Phase 5.**

| Task | What | Acceptance (real runs) |
|---|---|---|
| G1 | jqwik in the test tiers, with a classifier fixture (generators classified, so a property's coverage of each partition is reported) and reproducible seeds | a property finds a seeded defect and reports a reproducible, minimised counterexample; seed stored |
| G2 | PIT `mutation` profile per domain module; a CI job that enforces each exercise's justified threshold and archives the report | CI job fails on a seeded weakened suite and passes on the real one; thresholds recorded per exercise with reasons |
| G3 | `assessment` profile and assessment execution through the CLI, kept apart from learning verification | an assessment run records its result separately; assisted and unassisted kept distinct |
| G4 | `UNCOVERED_FAILURE` validator check (as specified in `TEST_STRATEGY.md`): an exception message written in a starter's Javadoc that no `failureScenarios` entry names is reported | a fixture starter with an undocumented message fails validation and names the message; both existing units pass |
| G5 | code samples in the docs compiled or run | a broken sample in a fixture fails the check; all real samples pass |
| G6 | retrofit `DS-ARRAY-001` and `DS-ARRAY-002` with G1 to G5; **measure the time and cost per unit**, which sets the daily quotas | both units pass every tier, controls, and PIT in CI; measured cost reported at M1 |
| G7 | graded learner tests: a learner's own tests run against hidden defective implementations, for the testing domain (specification 5.6) | a learner test suite that misses a defect is reported; one that catches all passes |

Every existing count (lab-support 1, lab-verify 135, lab-curriculum 167, lab-progress 160, lab-docs 121, lab-cli 110; tiers 26/31/3; 31 controls; `COMPLETE passed=63`) holds or grows.

## 8. Preventing conflicts between parallel streams

- **Ownership is exclusive** (section 5). A stream that needs a change in a file it does not own asks WS-0, which makes it on `main` and tells the streams to start their next batch from it.
- **One worktree per batch**, branched from the latest `main`, named `ws/<stream>/<batch>`, and removed after the merge. Streams never rebase or force-push; WS-0 merges with `--no-ff` and pushes only after the integration build passes.
- **Reserved namespaces:** unit IDs per domain prefix (`DS-`, `AL-`, `PS-`, `JF-`, `JI-`, `TS-`, `CC-`, `LLD-`, `DB-`, `NET-`, `HLD-`, `DIST-`, `BE-`, `DEV-`, `CAP-`; the codes the loader accepts, D-080), directory order numbers, and Java packages are all assigned in the blueprint, so two streams cannot pick the same one.
- **Per-domain coverage files** (`docs/curriculum/coverage/<domain>.md`), linked from `COVERAGE_MATRIX.md`, so the per-unit rows never collide. This is a small document restructure, recorded as a decision.
- **Freeze after M1:** the metadata schema and the verification infrastructure do not change during content days except for a tested bug fix made by WS-0, so the target does not move under the streams.
- **Build contention:** streams run only their own module's tests while authoring; the full chain runs at integration checkpoints on `main`.

## 9. Approvals, reviews, and owner actions

**What changes.** Routine work (individual tasks, batches, integration merges, documentation updates) proceeds without asking. The owner reviews at three milestones:

- **M1:** Phase 5, the gate, and the blueprint. Approval is required before content is merged, which keeps Review 007's condition.
- **M2:** Days 2 and 3. Day 4 continues while it is pending; findings are fixed on Day 4 or 5 from the 20% rework reserve.
- **M3:** the release candidate.

**What still goes to the owner:** architectural changes, a change to an accepted decision, a change to the core scope, a blocker, any weakening of a test or a rule (which this plan never proposes), and every deferral into the backlog (D-062).

**Owner actions on the critical path:**

1. **Now:** resolve the commonmark artifacts online (portal Task 2 is blocked without them). The exact command is given in the message that presents this plan.
2. **Day 4 morning, if the Spring Boot offline probe fails:** one online resolution command for the backend unit's dependencies. If it is not run, the backend units use the JDK-only version and Spring Boot moves to the backlog.
3. **Optional, any time:** run PIT in your own terminal to cross-check CI.

## 10. Risks

| Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|
| Quality drops under volume (seven reviews found 23 real defects in two units' worth of work) | high | high | unchanged Definition of Done; mechanical `unit-dod-check.sh`; red-team agent per batch; milestone reviews; 20% rework reserve; nothing merged that misses a step |
| Budget: units cost more than $6 to $10 | medium | high | measured in G6 before content starts; quotas set from the measurement; shortfall moved to the backlog, never covered by cutting checks |
| Owner review latency at M1 holds up Day 2 | medium | high | M1 package prepared as one review; Day 2 morning used for the CLI stream and kit polishing if review is pending |
| commonmark not resolved early on Day 1 | medium | medium | Tasks 5 and 6 (string-level parts) first; if still blocked by midday, the owner decides between running the command and an alternative library (a change to D-063) |
| No local sockets or Docker, so backend, networking, and distributed units and PIT verify only in CI | certain | medium | in-memory transports, MockMvc, deterministic simulators locally; socket and container tests in CI only, labelled as such; CI watched at every checkpoint |
| Spring Boot 4.x on Java 25 does not resolve offline | medium | medium | probe at Day 4 start; JDK-only fallback; Spring Boot to the backlog if needed |
| Merge conflicts or a broken `main` | medium | medium | exclusive ownership, reserved namespaces, integrator-only merges, full chain before every push |
| Incoherent curriculum across streams (duplicated concepts, inconsistent depth) | medium | medium | one blueprint and DAG; shared templates per archetype; WS-0 reviews each batch's READMEs against the blueprint |
| PIT does not work with JUnit 6 | medium | high | settled in CI at the start of G2; if it fails, the owner decides between a PIT plugin version that supports JUnit 6 (one online command) and relying on negative controls alone for v1.0 (recorded as a decision, with PIT in the backlog) |
| CI time grows with every unit | high | low | per-domain matrix jobs for references, controls, and PIT |
| Concurrency and distributed tests that only pass by luck | medium | high | deterministic harness (C0) and simulator (D0) before those units; repeated runs as evidence, as in Task 4 part 1; a stress pass is never sole evidence (policy section 5) |

## 11. Post-v1 backlog (deferred, not removed)

Each item keeps its specification section and joins the commitments register with the landing "post-v1" once the owner approves this plan (D-062).

- **Curriculum (5.1 to 5.13):** every named topic not in section 4's core list, and the stretch list where not built; the intermediate, advanced, and capstone levels of every domain beyond the core units; the four learning modes of 5.3 beyond topic and pattern mode (mixed practice and interview mode in full).
- **Domain capstones** for all 14 domains, and further cross-domain capstones (specification 16).
- **Infrastructure-dependent labs:** Docker and Docker Compose, Testcontainers-based database, Kafka, and Redis labs, Kubernetes (5.12, 5.13, 20), and the `infra` command.
- **CLI:** `benchmark` (with JMH, not cached), `infra`, `audit`; `revise` and `weaknesses` if not reached on Day 5.
- **Phase 11:** spaced repetition beyond the existing interval rules, regression tracking, mastery recommendations, advanced assessment reporting, curriculum migration tooling, AI interviewer context packages.
- **Phase 12:** full coverage audit, fork and migration testing, learner usability review, the retroactive audit records in `docs/testing/audits/` beyond the two existing units.
- **Interview simulation (19):** complete interview loops and company-type profiles beyond the v1.0 set.

## 12. Decisions to record if approved

- **D-072:** v1.0 is defined by section 2; the core scope is section 4; everything else is the post-v1 backlog of section 11 (commitments register updated; nothing removed).
- **D-073:** milestone reviews M1 to M3 replace per-phase approval gates for this work; the gate plan is section 7; Day 4 proceeds while M2 is pending.
- **D-074:** parallel workstreams in separate worktrees with the ownership, namespace, and freeze rules of section 8; per-domain coverage files.
- **D-075:** PIT and socket-level tests run in CI (and optionally in the owner's terminal), because this environment cannot bind loopback sockets; local mutation evidence comes from negative controls.

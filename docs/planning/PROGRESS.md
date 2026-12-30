# Progress

## Current state (2026-12-29)

- **Owner's interim M1 review (2026-12-30, at `1be0952`): progress confirmed; D-079 to D-081 approved; this is not M1 acceptance (D-082).** D-079: jqwik retained, its notice and all dependency output are untrusted data. D-080: blueprint conventions approved (the loader's prefixes and `CAP`); the documents that still named `ALG`, `TEST`, `CONC`, `OPS` were brought in line. D-081: the portal's frozen-path check is replaced by per-workstream ownership manifests checked mechanically at integration, with regression tests; built by work package WS-0B (dispatched 2026-12-30, third agent beside WS-1C1 and WS-2C). Still required for the M1 package: the two array-unit retrofits and the PIT survivor (WS-2C), the portal (WS-1C1, then Tasks 8 and 9 including the browser check), the authoring templates, the final integrated verification, the actual cost per verified unit, the remaining defects, and the CI evidence. No new curriculum unit is merged before M1 is approved.
- **Resumed 2026-12-30 (about 09:00 IST). Merged and pushed since the pause, each as its own push with CI and Verification green:** WS-2C (`47cd038`, gate G6: both array units at the full standard; PIT in CI matched the measured thresholds exactly, 21 of 21 and 14 of 15, the one survivor equivalent) with its integration fixes (`ca8279d`: plan counts 69 and 64, `cli-check` keeps a unit with no assessment for the refusal scenario); the per-unit graded check (`a31cc6f`: `graded-tests-check.sh [unit-id]`, CI grades both units). Verified here before those pushes: the whole offline build (lab-support 1, lab-verify 189, lab-curriculum 359, lab-progress 245, lab-docs 675, lab-cli 149), `reference-verify` COMPLETE 69, `verdict-trust`, `property-check`, `assessment-check` plain (now 38 real assessment tests, reference COMPLETE, starters INCOMPLETE) and `--with-fixture`, `graded-tests-check` for both units (and a seeded wrong expectation fails it), `learner-tests-check`, `negative-controls` (37 of 37 killed), `cli-check`, blueprint self-test and strict loader, `mutation-check --self-test`. **Running now (dispatch 3, three agents):** WS-1C1 resumed to finish (the six tests for its surviving mutants, the 20x repeats, the whole build); WS-0B re-dispatched on current `main` (ownership validation, D-081; brief `/tmp/brief-ws0b.md`); WS-3B (authoring templates per archetype, the standard's six wording changes from the retrofit, and the Definition-of-Done check that assessment tests exist; brief `/tmp/brief-ws3b.md`). Next: merge WS-1C1 with the `BLUEPRINT.md` fix and the emptied pinned findings in one push, then WS-0B and WS-3B, then WS-1C2 (portal Tasks 8 and 9, including the browser check and the amendment of Task 8 for D-081), then the M1 package. The record of the pause, kept for reference:
  **Pause record (2026-12-30, about 07:10 IST), superseded by the paragraph above; its integration-task list is still current:** `main` is at `37f7c35` (decisions D-079 to D-082 and the prefix synchronisation), pushed; `CI` green, `Verification` had 5 of 6 jobs green when work stopped (the `cli` job was still running; check it first). No agent is running; nothing from the three work packages below is merged or pushed. **WS-0B (per-workstream ownership validation, D-081): nothing built.** The agent read the brief and the conventions and stopped; its worktree was removed. The brief `/tmp/brief-ws0b.md` is complete; re-dispatch it. Notes from the agent: `ownership-check.sh` should build and run its Java class the way `mutation-check.sh` does (compile `lab-curriculum`, build the classpath, run `com.interviewlab.lab.curriculum.integrity.OwnershipCheck`); throwaway git repositories in tests need a local identity, `commit.gpgsign=false`, `-c core.hooksPath=/dev/null`, and `GIT_CONFIG_GLOBAL=/dev/null`, `GIT_CONFIG_SYSTEM=/dev/null`; a rename counts as a delete plus an add (use `-z` output, not `--no-renames` semantics that hide it). **WS-1C1 (portal Tasks 6 and 7): 12 commits on its branch, based on `98cd8a7` (so it does not yet contain the `CAP` loader change or the later fixes), last `9d710b8`, tree clean.** Done and verified in the worktree: `SiteBuilder`, `BuildReport`, `BuildOptions`, `SearchDocuments.of(Site)`, the provenance check, the host scan over the output, `MULTIPLE_TITLES`, answer keys as spoiler secrets, `lab docs build|check|search`, the F-021, ROADMAP and audits-README fixes; `PortalRealRepositoryTest`; lab-docs 675 to 817, lab-cli 149 to 202 (203 expected with the last test). A real build in a throwaway clone gave 72 pages, byte-identical twice, no hint or reference text, all 1568 internal links resolving. 92 mutants written first, 86 killed on the first pass, 25 of 25 CLI mutants killed; **6 survive because their tests are designed but not written** (P06 selector violations dropped, P13 renderer policy given only tracked units, P24 sort by absolute path, P33 unit pages sorted by path, P34 output resolved after the checks, W02 late-named plan file dropped); rerun with `python3 /tmp/ws1c1/harness.py /tmp/ws1c1/r.jsonl P06,P13,P24,P33,P34,W02` after writing them red first. Not verified: the whole build, `buildsForDifferentOutputsDoNotBlockEachOther` repeated 20 times, the browser check. Deviations to review at merge: `PortalRealRepositoryTest` lives in `cli/lab-cli`; `search` takes `--working-tree`; `OUTPUT_EXTERNAL_URL` was not built (F-023's remote-resource scan and the host scan cover it); the search ranking pins only "first among `curriculum/` pages"; the audits run only if no earlier stage found a violation; `FileOps` and `NioFileOps` are public; one line in `Lab.java`. **WS-2C (gate G6, both array units): 6 commits, based on `98cd8a7`, last `cc161a5`, tree clean.** Done: unaided assessment tests (19 each, separate source root) with unpublished answer keys under `reference-solutions/020-data-structures/assessments/`; four hidden graded defects and a learner stub for DS-ARRAY-002; six new controls (37 in all); both units' READMEs, `assessment.md` and metadata brought to the authoring standard; hint 4 of DS-ARRAY-002 corrected (it was wrong). **The PIT survivor is equivalent**: `ArrayTraversal.transpose` line 44, `columns == 0` replaced by false; checked three ways, including PIT's own mutation engine run in-process from the cached jars, which reproduced CI exactly (21 of 21 and 14 of 15) without a socket, and a differential run over 3000 matrices; listed under limitations, no test added. Mutation blocks now `status: run`: DS-ARRAY-001 100.0 (threshold 100.0), DS-ARRAY-002 93.33 (threshold 93.33); CI must confirm 21 of 21 and 14 of 15 after merge. Real gaps found by mutants and fixed first: AssertJ `isEmpty()` accepts `new int[3][0]`, a post-rejection-state hole, a last-ragged-row hole. Verified in the worktree: `reference-verify` COMPLETE 69 (was 68), `verdict-trust`, `property-check`, `assessment-check` plain and `--with-fixture`, `graded-tests-check`, `learner-tests-check`, blueprint self-test, and `unit-dod-check.sh` passing both units on a copy with the F-021 lines simulated. Not verified: `cli-check.sh` beyond scenario 12, the whole build, PIT itself, the merge with WS-1C1's edits. The agent measured about 81 minutes of active time for both retrofits and 172 mutant variants (details and the per-step table are in its report, kept in `/tmp/ws2c-timelog.txt`); dollars per unit are not yet measured and must come from the token totals at merge. **Integration tasks collected from the reports (do each in the push it belongs to):** (1) `BLUEPRINT.md`: turn the 13 planned module paths and the `lab topics <domain>` mention into plain text (or create the module skeletons), then empty the 14 pinned entries in `DocChecksRealRepositoryTest` and `PortalRealRepositoryTest`; until then the real `lab docs check` and `build` exit 4. (2) `ModuleTestPlanTest` expects 68 and 63; after WS-2C they are 69 and 64. (3) `cli-check.sh` near line 374 uses DS-ARRAY-002 as a unit with no automated assessment; it now has one, so remove it in the copy first, and check that scenario 15's `passed=5` still holds; the assessment fixture may be deletable. (4) Parameterise `graded-tests-check.sh` by unit (the agent's version for DS-ARRAY-002 is `/tmp/ws2c/graded-check-002.sh`). (5) Consider shipping WS-2C's local mutation harness (`/tmp/ws2c/mutate.py`, `pitrun.py`, `runner/`, `pitprobe/`): it ran a PIT-equivalent pass in about a minute locally. (6) Edit `EXERCISE_AUTHORING_STANDARD.md` with the agent's six wording changes (a to f in its report: where output domain and invariants are recorded, large-input tests without a documented scale, nested-array emptiness by length, the threshold rule and the equivalence argument, assessment placement and README sections, control families per archetype). (7) `unit-dod-check.sh` step 8 never checks that assessment tests exist: add that. (8) Amend `PHASE_5_PLAN.md` Task 8 (it still specifies the old frozen-path check, replaced by D-081). (9) Root `README.md` should list `./lab docs build|check|search`. (10) Update recorded counts in this file and in `AGENTS.md` after the merges. **Merge order, each as its own atomic push (owner's instruction):** WS-2C first, then WS-1C1, then the integration tasks above that are not part of either, then WS-0B re-dispatched and merged; for each: merge `--no-ff`, run every gate script the change can affect, the whole offline build and host scan, then a plain `git push`, then wait for `CI` and `Verification`. After WS-1C1: dispatch WS-1C2 (portal Tasks 8 and 9). After WS-2C: the authoring templates. Then the M1 package (actual cost per verified unit, remaining defects, CI evidence). No new curriculum unit is merged before the owner accepts M1 (D-082). Spend at this pause: about $130 of the day's $200 (session total $127.56 at 06:55; the three agents' second stints are not yet in that figure).
- **Phases 0 to 3:** approved by the owner and pushed to `origin`.
- **Independent Review 001:** addressed and pushed (`6407695`, `c6d6fc3`). Report: `docs/reviews/REVIEW_001.md`.
- **Independent Review 002:** addressed and pushed (`7e58f81`); `CI` and `Verification` both passed on GitHub. Report: `docs/reviews/REVIEW_002.md`, design in ADR-0009.
- **Independent Review 003:** F-013 to F-016 addressed and pushed (`eb8eb58`); `CI` and `Verification` (all four jobs, including the new `cli` job) passed on GitHub. Report `docs/reviews/REVIEW_003.md`, design in ADR-0010.
- **Independent Review 004:** F-017 to F-019 addressed (exercise-scoped verification, curriculum ordering, failure diagnostics). Pushed as `4252f4c`; `CI` and `Verification` passed on GitHub. Report `docs/reviews/REVIEW_004.md`, design in ADR-0011. Accepted by Review 005.
- **Independent Review 005:** accepted F-017 to F-019, conditionally approved Phase 4 (subject to green GitHub workflows, which passed: D-056), and raised F-020 (non-terminating learner code made `lab verify` hang). F-020 addressed in this change: three nested time limits per tier, process-tree supervision, and timeouts reported as `UNVERIFIED`, never `INCORRECT` and never recorded. Pushed as `1d6256f`: `Verification` passed on GitHub, `CI` failed because a termination of the CLI during the build's start-up left the build running (an intermittent test failure). Root cause found and fixed in `3481ace` (the shutdown hook is registered before the child starts); `CI` and `Verification` both passed on `3481ace` (D-060). Report `docs/reviews/REVIEW_005.md`, design in ADR-0012 (D-057 to D-059). Accepted by Review 006.
- **Independent Review 006:** approved Phase 4 at commit `0c360cc` and accepted all findings of Reviews 001 to 005; `CI` and `Verification` pass (D-061). Record: `docs/reviews/REVIEW_006.md`.
- **Phase 4:** plan approved. Tasks 1 and 2 (progress store, mastery rules) are pushed (`d1ac3c7`, reworked by Reviews 002 and 003). Tasks 3 to 6 (CLI, `./lab`, `lab.cmd`, `cli-check.sh`, docs) were built in the Review 003 change and reworked by Reviews 004 and 005. **Approved 2026-12-29** by Independent Review 006 at `0c360cc`.
- **Independent Review 007:** conditionally approved the Phase 5 plan at `4ade72e` (D-063 to D-066 accepted) on three amendments, F-021 to F-023 (D-067 to D-070), now in the plan. Record: `docs/reviews/REVIEW_007.md`.
- **Phase 5 (documentation portal):** approved with conditions; **in progress**, nine tasks, test-first (`docs/planning/PHASE_5_PLAN.md`). Done so far: Task 1 (module `tooling/lab-docs`, `PageUrls`, `TrackedFiles`, `PublicationPolicy`, `SourceSelector`; 49 tests); Task 4 part 1 (output safety, F-022: canonical output resolution, lock, staged replacement, crash recovery; 72 tests, lock tests repeated 40 times, 14 mutants killed); Task 2 (safe Markdown rendering and link resolution: `Slugger`, `LinkResolver`, `SiteRenderer`; 28 tests, 7 mutants with two test gaps found and fixed, both killed; known limits recorded in `PHASE_5_PLAN.md`). Whole build green; `lab-docs` 149 tests; every other module count unchanged. Merged from the Day 1 work packages: WS-1B (`34097a6`): Task 2 gap 1 (roots and exclusions judged on the real spelling; checked on this case-insensitive Mac and on a temporary case-sensitive APFS volume), gap 3 (percent-decoding once, then the same checks), Task 5 (search index, `search.js`; the script contract test runs `search.js` under node against the Java reference), and gap 2 decided and pinned (the visible path of a link to an excluded file may be indexed; no token from that file's content may be). Also `667e4b6`: the repository host scan skips `.claude/worktrees` (agent worktrees), by exact path only. Whole build on merged `main`: lab-curriculum 169, lab-docs 217, others unchanged. Task 2 gaps before M1: 1 and 3 fixed; 2 decided and tested in the index, and `SpoilerAudit` (WS-1B2, running) must treat path tokens the same way. Merged: WS-1A (`bd03dc0`, Tasks 3 and 4 part 2; see the as-built note in `PHASE_5_PLAN.md`), and the integrator's fix of the search contract between the template and `search.js` (three defects found at the merge; `SearchWiringTest`). Whole build: lab-docs 338. Watch item: `ProcessSupervisorTest.aProcessThatIgnoresTheTerminateSignalIsKilledAfterTheGrace` failed once in an agent's run with the machine's load average near 296 and passed alone and on rerun; not reproduced in the integrator's builds or CI so far. **All five Day 1 work packages are merged into `main`:** WS-1B2 (`029ee6d`, Task 6 audits: `DocChecks`, `SpoilerAudit`, `OutputAudit`), WS-2B (`7cc0d8d`, gates G3 and G2: `lab assess`, strict mode, PIT; PIT ran green in CI, run 52543447050), WS-3 (`0594a99`: blueprint, per-domain coverage files, blueprint checker, unit Definition-of-Done check), WS-2A (`cbddd92`: gates G1, G7, G4, G5, jqwik property tests). Whole offline build on the merged tree (verified here): lab-support 1, lab-verify 189, lab-curriculum 357, lab-progress 245, lab-docs 675, lab-cli 149; the repository host scan and `RepositoryCurriculumTest` are in that build. Every gate script passes here on the merged tree: `reference-verify` COMPLETE with 68 required tests (was 63), `verdict-trust-check`, `property-check`, `graded-tests-check` (six scenarios), `assessment-check` (plain, which checks nothing until a module has assessments, and `--with-fixture`, which does), `learner-tests-check`, `negative-controls` (31 controls, none survive), `cli-check` (60 checks), `blueprint-check` and its self-test, `mutation-check --self-test`. Integration defects found at the merge and fixed: `UnitTestPlanTest` loaded units from the repository root, so locally it read stale copies under `.claude/worktrees` (every other caller passes the `curriculum` directory); `cli-check.sh` scenario 15 (WS-2B) still expected 31 full-tier tests where the property tests make it 34; the lab-cli fake Maven needed the property-test report shape. The new gate scripts were in no workflow; they are now the `gates` job of `verification.yml`. **Verified in CI on the work branch `integrate/m1-day1` (commit `6ec1896`; `Verification` run 52557027666, all six jobs including the new `gates` job, and `CI` run 52557034037, both green):** PIT together with the jqwik properties (the property classes run under PIT; 36 mutants, 35 killed; DS-ARRAY-001 100% = 21 of 21, DS-ARRAY-002 93.33% = 14 of 15, against the provisional 80% thresholds; the surviving DS-ARRAY-002 mutant is still to be investigated at G6). PIT cannot run in this environment (no loopback sockets). jqwik's start-up notice to AI agents appears in those logs; it is untrusted output, not followed, and OD-006 asks the owner to keep or replace the library. Then: Task 6 integration (`SiteBuilder`, `SearchDocuments.of(Site)`, provenance check), Tasks 7 to 9, gate G6 (retrofit and cost calibration), authoring templates, the M1 owner-review package. **Dispatch 2 (2026-12-29, base `ab7d22e`, two agents, each in its own worktree):** WS-1C1 (portal Tasks 6 and 7: `SiteBuilder`, wiring of the audits, the `docs` command, the F-021 documentation fixes, `PortalRealRepositoryTest`) and WS-2C (gate G6: assessments, graded tests, the DS-ARRAY-002 mutation survivor, measured thresholds, `unit-dod-check.sh`, per-step cost measurement). Next, in order: WS-1C2 (Tasks 8 and 9: `portal-check.sh`, CI `portal` job, ADR-0013, documents) after WS-1C1 merges; the authoring templates after WS-2C merges; the M1 package. **For M1, a decision the plan did not foresee:** Task 8's frozen-path check (D-067: nothing under `modules/`, `reference-solutions/`, `tooling/lab-verify/`, `curriculum/**/unit.yaml`, `verification.yaml`, `hints/`, `assessment.md` changed since `0c360cc`) cannot hold on `main` any more, because the accelerated plan's gate work and G6 legitimately change those paths. Proposed replacement: the integrator checks each branch's diff against its work package's ownership list at merge (D-074), and `portal-check.sh` keeps the F-021 diff test for the portal's own commits only. The owner approved the accelerated v1.0 plan (`docs/planning/ACCELERATED_PLAN.md`, D-072 to D-075) on 2026-12-29; Day 1 (portal completion, verification gate G1 to G7, blueprint and authoring kit) is running in parallel worktrees, with milestone review M1 before any new unit is merged. **Day 1 dispatch (2026-12-29, base `e145f9a`):** five agents, each in its own git worktree with exclusive files: WS-1A portal Tasks 3 and 4 part 2; WS-1B Task 2 gaps 1 and 3, Task 5, and gap 2; WS-2A gate G1, G7, G4, G5 (ADR-0014); WS-2B gate G3 and G2 (ADR-0015); WS-3 blueprint, per-domain coverage files, blueprint checker, unit DoD check. Not yet dispatched: Task 6 to 9 of the portal (after 3, 4b, 5 merge), gate G6 retrofit, authoring templates (after G1). The integrator merges branches with `--no-ff`, runs the whole chain, and pushes; CI-only checks (PIT) use a pushed work branch and `workflow_dispatch`.

### Outstanding commitments (not built)

This is the register (D-062). An item leaves it only when it is built and verified by a real run, or by an owner decision recorded in `DECISION_LOG.md`. "Landing" was proposed in the Phase 5 plan and approved by Independent Review 007 (D-066). The documentation portal tool (OD-002) is decided (D-063) and leaves the register when Phase 5 is built and verified.

| Item | Source | Landing (approved by Review 007, D-066) |
|---|---|---|
| jqwik property tests, with a classifier fixture for its report format | OD-005, ADR-0010 | the verification gate, Day 1 (`ACCELERATED_PLAN.md` G1); reviewed at M1 |
| PIT mutation testing, and a CI job that enforces a score; this also provides the `mutation` profile that `EXERCISE_AUTHORING_STANDARD.md` sections 4 and 7 require of every unit | OD-005, authoring standard | the verification gate, Day 1 (G2); reviewed at M1 |
| `assessment` Maven profile and assessment execution (strict mode shows no hints or solutions through its normal interface) | OD-005, `PROJECT_SPEC.md` | the verification gate, Day 1 (G3); reviewed at M1 |
| `UNCOVERED_FAILURE` validator check | OD-005 | the verification gate, Day 1 (G4); reviewed at M1 |
| "Every code sample in the docs is compiled or run": a manual checklist item today, with no automated check | authoring standard section 6 | the verification gate, Day 1 (G5); reviewed at M1 |
| Windows verification, including `lab.cmd` and the process supervisor | `KNOWN_LIMITATIONS.md` | needs a Windows machine; the owner decides when. Phase 12 at the latest |
| Licence (OD-001) | `DECISION_LOG.md` | before the first public release; the owner chooses |
| Documentation portal tool (OD-002) | `DECISION_LOG.md` | decided (D-063); leaves when Phase 5 is built and verified |
| CLI commands in the specification that no phase was assigned: `modules`, `topics`, `roadmap`, `next`, `progress`, `dashboard` | `PROJECT_SPEC.md` | v1.0, Day 2 (`ACCELERATED_PLAN.md`, D-072); originally Phase 6 |
| `revise`, `weaknesses` | `PROJECT_SPEC.md` | v1.0 stretch on Day 5, otherwise post-v1 backlog (D-072); originally Phase 11 |
| `interview` | `PROJECT_SPEC.md` | v1.0 first version (profiles, timed DSA round, question banks, rubrics), Days 3 to 5; complete loops post-v1 (D-072); originally Phase 10 |
| `benchmark` | `PROJECT_SPEC.md` | post-v1 backlog (D-072); originally Phase 7 |
| `infra start|stop` | `PROJECT_SPEC.md` | post-v1 backlog (D-072); originally Phase 8 |
| `audit` | `PROJECT_SPEC.md` | post-v1 backlog (D-072); originally Phase 12 |
| Correct `docs/curriculum/ROADMAP.md`, which tells the learner that "the CLI's `next` command" exists; and add `docs/testing/audits/README.md`, because `VERIFICATION_POLICY.md` says audit reports live there and the directory does not exist | REVIEW_006 | Phase 5, Task 7 (found by the new documentation checks) |
| Curriculum topics of specification 5.1 to 5.13 not in the v1.0 core list (`ACCELERATED_PLAN.md` section 4), including the stretch list where unbuilt, and the intermediate, advanced, and capstone levels beyond the core units | `PROJECT_SPEC.md`, owner's specification section 5 | post-v1 backlog (D-072); about 3 to 5 weeks at the same budget |
| Domain-level capstones for all 14 domains, and further cross-domain capstones | specification section 16 | post-v1 backlog (D-072); one cross-domain capstone is in v1.0 |
| Infrastructure-dependent labs: Docker, Docker Compose, Testcontainers, Kafka, Redis, Kubernetes | specification 5.12, 5.13, 20 | post-v1 backlog (D-072); needs a machine with Docker, or CI-only verification |
| Problem-solving modes beyond topic and pattern mode (mixed practice, full interview mode) | specification 5.3 | post-v1 backlog (D-072) |
| Phase 11 items: spaced repetition beyond the existing interval rules, regression tracking, mastery recommendations, advanced assessment reporting, curriculum migration tooling, AI interviewer context packages | specification section 27 | post-v1 backlog (D-072) |
| Phase 12 items: full coverage audit, fork and migration testing, learner usability review, retroactive audit records for every unit | specification section 27, `VERIFICATION_POLICY.md` section 12 | post-v1 backlog (D-072); audit records for the v1.0 units are produced at M3 |
| Complete interview loops and company-type profiles beyond the v1.0 profiles | specification section 19 | post-v1 backlog (D-072) |

### Current evidence (the Review 005 resolution, commit `3481ace`; Review 006 approved `0c360cc`, which differs from it only in documentation; JDK 25 Temurin, Maven wrapper 3.9.16, offline `-o`)

All rows are **verified here** unless marked otherwise.

| Command | Result |
|---|---|
| F-020 on the baseline `4252f4c` (throwaway copy) | correct code: `lab verify` exit 0 in 13 s; a `while (true) { }` in `reversedCopy`: still running after 180 s |
| `./mvnw -o -B verify` (default) | BUILD SUCCESS. lab-support 1, lab-verify 135, lab-curriculum 167, lab-progress 160, lab-cli 110 tests, 0 failures. Exercise tests excluded |
| `tooling/scripts/reference-verify.sh 020-data-structures` | `COMPLETE passed=63`, exit 0 |
| `tooling/scripts/verdict-trust-check.sh` | a run of 6 of 63 required tests is `UNVERIFIED` (exit 4) |
| `tooling/scripts/learner-tests-check.sh` | all stages pass |
| `tooling/scripts/cli-check.sh` | real Maven through `./lab`, one exercise implemented at a time with the other a starter: 11 isolation scenarios, timeout scenarios 12 to 14 (bounded, `UNVERIFIED`, nothing recorded, no process left), plus starter and whole-reference runs all pass (quick 26, full 31, stress 3) |
| `tooling/scripts/negative-controls.sh 020-data-structures` | `reference-verify`: 31 controls, 0 not killed. `learner-verify`: 31 controls, 0 not killed |
| Fault injection on the Review 005 logic | 32 mutants: first pass 27 killed, 5 real gaps; each gap now has a test, and the re-run killed 32 of 32. After the start-up fix, the 8 supervisor mutants (including the reintroduced defect) were all killed (see REVIEW_005) |

**Not verified:** Windows and `lab.cmd`, an online Maven run, a Surefire version other than 3.7.0, and everything under "Outstanding commitments".

> **Historical reports.** Everything below this line records what was verified at the time it was written. Counts (47, 62, 21 and similar) and statements such as "nothing is pushed" were true then and are **superseded** by the current state above. They are kept as an audit trail and are not edited, except for explicit "superseded" notes.

## Verification evidence

| Check | Result | Evidence |
|---|---|---|
| Repo-local git identity set to `mthanuj` / personal email | Verified | `git config --get` returned the personal values |
| Commit and tag signing disabled for this repo | Verified | `git config --get commit.gpgsign` and `tag.gpgsign` both `false` |
| `.idea/` and `InterviewLab.iml` unstaged | Verified | `git diff --cached --name-only` is empty; the files show as untracked |
| No Apple references in `docs/` | Verified | grep returned no matches |
| Scanner compiles | Verified | `javac --release 25 -Xlint:all` on `NonPublicHostScanner.java` had no warnings or errors |
| Scanner against the repo | Verified (harness) | `NonPublicHostScanner.defaults().scan(repo)` returned 0 findings |
| Scanner catches a seeded violation | Verified (harness) | A temp file with the denylisted host gave 1 finding at the right file and line |
| `./mvnw verify` | **Verified (owner's terminal, JDK 25)** | Reactor: Interview Lab, Lab Support, Lab Curriculum, Lab Progress all SUCCESS, `BUILD SUCCESS` |
| JUnit: `NonPublicHostScannerTest` | **Verified (owner's run)** | Surefire report: 8 tests, 0 failures, 0 errors |
| JUnit: `RepositoryIntegrityTest` | **Verified (owner's run)** | Surefire report: 1 test, 0 failures; the repo has no non-public host references |
| Maven wrapper pinned | Verified | `.mvn/wrapper/maven-wrapper.properties`: `distributionUrl` for apache-maven 3.9.16 |
| CI workflow | **Not run** | Needs a push, which is pending. Not part of Phase 1 acceptance. |

**Why Maven and JUnit did not run here:** the Java process in this session cannot open network sockets. Maven and a plain JVM request both fail with `Operation not permitted`, while curl reaches Maven Central. Per the owner's verification rule, retrying with the sandbox disabled was tried and did not help, so the exact commands are handed to the owner instead of guessed. No configuration was changed to get around this.

The harness runs were done with `javac` and a throwaway `/tmp` program. They don't replace the JUnit suite.

## Completed work

- Phase 0 design and planning documents (committed).
- Phase 1 files, uncommitted:
  - Root `pom.xml` (parent, dependency management, Enforcer for JDK 25 and Maven 3.9+).
  - Module POMs for `tooling/lab-support`, `tooling/lab-curriculum`, `tooling/lab-progress`.
  - `.gitignore`.
  - `tooling/lab-curriculum`: `NonPublicHostScanner` and its tests, `RepositoryIntegrityTest`.
  - Skeletons: `package-info.java` in `lab-support` and `lab-progress`.
  - `.github/workflows/ci.yml` (public actions only).
  - `README.md`, `CONTRIBUTING.md`.

## Remaining for Phase 1

1. LICENSE (OD-001), pending the owner's choice.
2. The CI workflow runs on the first push, which needs OD-003 (repo creation).

## Next step

*Superseded.* See "Current state" at the top.

## Phase 2 status

- Approved by the owner. Tasks 1–7 written: Jackson dependency, metadata model, strict loader, validators (22 codes), template and curriculum docs, ADR-0007.
- Verified here, without JUnit (`javac` plus a `/tmp` harness, not the test suite):
  - All main sources compile with `--release 25 -Xlint:all`, against Jackson 2.23.1.
  - The repo's curriculum validates to 0 violations.
  - 22 fixture scenarios, one per validator, each produce the expected code. A valid unit produces none.
  - The unit template, filled in, validates to 0 violations.
- Owner's terminal run (`./mvnw verify`, JDK 25): BUILD SUCCESS, all four modules. Surefire reports for `lab-curriculum`: 33 tests, 0 failures, 0 errors (`NonPublicHostScannerTest` 8, `RepositoryIntegrityTest` 1, `CurriculumValidatorTest` 22, `RepositoryCurriculumTest` 1, `UnitTemplateTest` 1).

## Phase 3 status (vertical slice): approved

Approved 2026-12-28, then amended the same day after the owner's verification policy (D-023, D-025 to D-030). *Superseded:* committed as `06b62b1` and pushed. The counts below (62 tests, 21 controls) were later changed by Review 001 (63 tests, 31 controls).

### What exists

- `NotImplementedYet` (`lab-support`), with a test.
- `tooling/lab-verify`: `SurefireVerdicts` maps Surefire XML to COMPLETE, INCOMPLETE, or INCORRECT, for a whole module or for one unit's test selectors. 10 tests.
- Curriculum validator: `OVERLAY_MISMATCH` (3 tests), plus `MISSING_VERIFICATION`, `INVALID_VERIFICATION`, `MISSING_TEST_REF`, `MISSING_NEGATIVE_CONTROL` (11 tests).
- Module `modules/020-data-structures`: starters `ArrayBasics` and `ArrayTraversal`; 62 exercise tests in three tiers (quick, full with exhaustive and seeded sampled cases, stress). Profiles `learner-quick`, `learner-verify`, `learner-stress`, `reference-verify`.
- Reference overlay in `reference-solutions/020-data-structures`, and 21 negative controls (12 for DS-ARRAY-001, 9 for DS-ARRAY-002) with `tooling/scripts/negative-controls.sh`.
- Curriculum units DS-ARRAY-001 and DS-ARRAY-002, each with README, assessment, 5 hints, `unit.yaml`, and `verification.yaml`. The domain folder is now `020-data-structures` (naming mismatch fixed, D-029).
- `docs/testing/VERIFICATION_POLICY.md`, `docs/testing/TEST_STRATEGY.md`, `docs/curriculum/EXERCISE_AUTHORING_STANDARD.md`, `AGENTS.md`, `CLAUDE.md`.
- `sumRange` contract settled: exact final sum only (D-025).

### First Maven run found two defects (2026-12-28)

The owner's first run failed on the module POM: `sourceDirectory` is not allowed inside a profile's `<build>`, so `reference-verify` was malformed. The JUnit-launcher checks could not see this because they bypass the POMs. Fixed by moving the source root to a property (`main.source.directory`, default `src/main/java`, overridden by `reference-verify`).

The same run exposed a flaw in `negative-controls.sh`: it printed "21 killed" while Maven failed to read the POM, because it treated any Maven failure as a kill. That result was a false positive and is withdrawn. The script now (a) runs the unmodified reference first and aborts if it fails, and (b) counts a control as killed only when Surefire reports a failing or erroring test; any other Maven failure is reported as BROKEN.

### Verified here, with Maven (offline, JDK 25 Temurin, wrapper 3.9.16)

The plugins used here were already in the owner's local Maven cache, so `-o` worked in this sandbox. Logs are in `/tmp` and not committed.

| Command | Result |
|---|---|
| `verify` (default) | BUILD SUCCESS, all 6 modules. lab-support 1, lab-curriculum 47, lab-verify 10 tests, 0 failures. Data-structures exercise tests excluded (0 run) |
| `-P reference-verify -pl modules/020-data-structures -am verify` | exit 0, 62 tests, 0 failures (quick, full, and stress tiers) |
| `-P learner-quick ...` | exit 1 as expected: 45 tests, 15 failures and 30 errors, all caused by `NotImplementedYet` |
| `-P learner-stress ...` | exit 1 as expected: 5 tests, 5 errors, all `NotImplementedYet` |
| `tooling/scripts/negative-controls.sh 020-data-structures` (with `MAVEN_ARGS=-o`) | pre-flight ok; 21 controls, 0 not killed, each by a failing test |

### Verified on the owner's terminal (online)

| Command | Result |
|---|---|
| `-P learner-verify -pl modules/020-data-structures -am verify` | BUILD FAILURE as expected: 57 tests, 15 failures and 42 errors, every one caused by `NotImplementedYet` (the starters). The build-helper plugin downloaded and the learner test root was added to the test sources |

The earlier `-P reference-verify` and default-build results were reproduced here; the owner's first-run POM failure is described above.

### Verified here, with the JUnit launcher (not Maven)

Curriculum 47/47, support+verify 11/11, reference 62/62, starters 62/62 failing with `NotImplementedYet`, controls 21/21, validator 0 violations, host scan 0 findings.

### Not verified

- CI workflow (needs a push, which is on hold).
- Not built: jqwik, PIT and mutation scores, the `assessment` profile, `UNCOVERED_FAILURE`, a jqwik classifier fixture. jqwik and PIT compatibility with JUnit 6 is unconfirmed.

### Verification audit (2026-12-28)

The first draft of the Phase 3 tests, run against nine known-wrong implementations, caught 3 and missed 6. On review, one of the six (`transpose` compares each row with the previous row instead of row 0) is behaviourally equivalent to the correct code, so five were real misses: `indexOfFirstNegative` skipping the last element, skipping the first element, or hardcoded to one input; `reversedCopy` returning its input for length <= 1; `transpose` checking only some rows. An earlier note here and in a message to the owner said six; that overcounted by one. All five are now controls and are killed.

Other audit findings, all fixed: the first `ArrayTraversalTest` did not compile (it used an AssertJ method that does not exist; found only when the real JUnit launcher was used); the `sumRange` contract was ambiguous; the classifier gave one verdict per module; the curriculum folder name did not match the module. One control (`NC-DS-ARRAY-002-06`) was an equivalent mutant and was replaced.

### Next step

*Superseded.* See "Current state" at the top.

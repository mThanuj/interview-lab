# Independent Review 007: Phase 5 plan approved with conditions (F-021 to F-023)

Baseline reviewed: commit `4ade72e`. This report records the review's outcome as the owner relayed it on 2026-12-29, then what was found and done about the three findings. The review's own report is not stored in this repository, so nothing here goes beyond what was relayed, and the evidence below is this project's own.

## Outcome

Independent Review 007 **conditionally approves the Phase 5 implementation plan** (`docs/planning/PHASE_5_PLAN.md`). Approved without change:

- the in-repository Java documentation generator (decision A, OD-002, D-063);
- the publication policy (decision B, D-064);
- the curriculum ordering (one system, `CurriculumOrder`, D-054);
- the schedule for the remaining CLI commands (decision C, D-066);
- the OD-005 verification-infrastructure gate before Phase 6 (decision C, D-066).

The conditions are three amendments, F-021 to F-023. The plan was to be updated with them and executed, nine tasks, test-first. **Phase 6 does not start until Phase 5 and the proposed verification-infrastructure gate have been reviewed and approved.** The browser verification, deterministic generation, accessibility, offline use, and every earlier review's regression tests are to be preserved.

## Findings

| Finding | Relayed as | What I found | Where it lands |
|---|---|---|---|
| **F-021** learner instructions | Both array assessments still reference module-wide learner verification commands; use the unit-specific `./lab verify <unit-id>`. A narrow exception to the frozen-path policy is allowed for these corrections, without changing assessment contracts or requirements. Audit other learner-facing docs; keep module-wide commands where meant for maintainers | **Confirmed.** Both `assessment.md` files tell the learner to run `./mvnw -P learner-verify -pl modules/020-data-structures -am verify`, which verifies every exercise of the module (the behaviour ADR-0011 removed from the CLI). The audit below finds the same obsolete guidance in the two unit READMEs and in one paragraph of the root README | Plan, "Amendments, F-021"; Task 6 (guard `OBSOLETE_LEARNER_COMMAND`), Task 7 (the fixes, red first), Task 8 (the narrow exception is enforced by a changed-lines check); D-067 |
| **F-022** output safety | Cover canonical paths and symlink aliases; symlinks in parent directories; protection of the repository, learner progress, and `.lab/` except the portal output; failure during replacement of an existing portal; concurrent builds to one output; recovery and preservation of the previous portal. Do not assume replacing a non-empty directory is atomic; verify the actual strategy | **Confirmed against the plan as I had written it.** Task 4 said the site is written to a sibling directory and "moved into place". Renaming a directory over a non-empty one fails on POSIX, so there is no single atomic replace; the plan also compared paths lexically and had no lock and no recovery | Plan, "Amendments, F-022"; Task 4 part 1 (`FileOps`, `OutputDirectory`, lock, three-step replacement, recovery, exhaustive fault injection, concurrency), Task 7, Task 8 (two processes, `kill -9` loop); D-069 |
| **F-023** publication boundaries | Apply the restrictions to every rendered page, search-index entry, and copied asset; reject remote resource loading, references that escape the publication roots, and symlinked assets that bypass exclusions; define tracked files versus working tree and keep untracked personal notes out; no developer-specific absolute paths in learner-facing docs; test spoiler exclusion against escaped and encoded content | **Confirmed.** The plan matched exclusions on exact strings. On this filesystem, which is case-insensitive, `../HINTS/1.md` reaches a hint file (measured, below). Links were checked lexically, symbolic links were only skipped during discovery, remote images were not rejected, the source of files was undefined (the working tree, including untracked notes), spoiler checks were literal, and the plan itself contained two developer-specific absolute paths | Plan, "Amendments, F-023"; Tasks 1, 2, 3, 5, 6, 7, 8; D-068, D-070 |

## Evidence gathered while amending the plan

**Filesystem measurement.** A temporary directory with `Docs/hint.md` and a symlink `alias -> Docs`, probed with Java NIO on this machine (APFS, case-insensitive):

| Path | `Files.exists` | `toRealPath()` |
|---|---|---|
| `docs/hint.md` | true | `…/Docs/hint.md` |
| `DOCS/HINT.MD` | true | `…/Docs/hint.md` |
| `alias/hint.md` | true | `…/Docs/hint.md` |
| `Docs/../Docs/hint.md` | true | `…/Docs/hint.md` |

So an exact-string exclusion list is bypassed by a case variant, and `toRealPath()` returns the true-case, symlink-resolved path (the plan therefore canonicalises, and also matches exclusion names case-insensitively, so the rule holds on a case-sensitive filesystem that is later copied to a case-insensitive one).

**F-021 audit.** Every Markdown file that contains `-P learner-` or `-pl modules/`:

| File | Occurrences | Audience | Action |
|---|---|---|---|
| `curriculum/…/010-array-basics/assessment.md` | 1 (full check) | learner | fix: `./lab verify DS-ARRAY-001` |
| `curriculum/…/010-array-traversal/assessment.md` | 1 (full check) | learner | fix: `./lab verify DS-ARRAY-002` |
| `curriculum/…/010-array-basics/README.md` | 3 (quick, full, stress) | learner | fix inside `## Check your work`: `./lab test`, `./lab verify`, `./lab verify --stress` |
| `curriculum/…/010-array-traversal/README.md` | 2 commands and a `-P learner-stress` mention | learner | fix inside `## Check your work` |
| `README.md` | 1 (a "To check an exercise" paragraph under the build section) | mixed | keep the command as the maintainer's profile and say so; point learners to `./lab` (the section after it) |
| `AGENTS.md` | 5 | maintainer | unchanged |
| `docs/testing/TEST_STRATEGY.md`, `docs/planning/PROGRESS.md`, `KNOWN_LIMITATIONS.md`, `DECISION_LOG.md`, `docs/reviews/REVIEW_004.md` | 1, 4, 1, 1, 1 | maintainer, historical | unchanged |
| `curriculum/_templates/unit/*`, every hint, `docs/curriculum/*`, `CONTRIBUTING.md` | 0 | | nothing to do |

**Developer-specific absolute paths.** A scan of every Markdown, shell, and workflow file finds them in exactly one file: `docs/planning/PHASE_5_PLAN.md` (two lines, the shell setup). They are replaced by placeholders, and the amended plan makes the build fail on one in any published page.

**Network.** The sandbox's domain allowlist blocks Maven Central (HTTP 403 from the proxy, with or without the sandbox disabled). The allowlist is the owner's to change, and the plan's Task 1, Step 1 already runs the one-time dependency resolution in the owner's terminal. The execution order was changed so that nothing that does not need the Markdown library waits for it.

## Instructions that came with the approval

1. Update the Phase 5 plan with the amendments, and proceed with its nine tasks using TDD.
2. Preserve the planned browser verification, deterministic generation, accessibility, offline use, and all earlier regression tests.
3. Do not start Phase 6 until Phase 5 and the verification-infrastructure gate have been reviewed and approved.

## Resolution

*Filled in as Phase 5 completes: the test and script results for F-021 to F-023, the defect-injection results, the diff of the learner-facing files, and what remains pending the owner's run.*

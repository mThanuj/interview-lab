# Progress

## Current state (2026-12-28)

- **Phase 0:** approved and committed locally (`64b2132`, `198d585`). Not pushed.
- **Phase 1:** verified on the owner's terminal (`./mvnw verify`, JDK 25). Approved by the owner. Committed locally as `a0c9d0d`. Not pushed.
- **Phase 2:** verified on the owner's terminal: `./mvnw verify` BUILD SUCCESS, 33 `lab-curriculum` tests, 0 failures, 0 errors. Committed locally, awaiting the owner's approval. Not pushed.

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

Phase 2 (curriculum infrastructure): verified on the owner's terminal and committed locally. Awaiting the owner's approval before Phase 3.

## Phase 2 status

- Approved by the owner. Tasks 1–7 written: Jackson dependency, metadata model, strict loader, validators (22 codes), template and curriculum docs, ADR-0007.
- Verified here, without JUnit (`javac` plus a `/tmp` harness, not the test suite):
  - All main sources compile with `--release 25 -Xlint:all`, against Jackson 2.23.1.
  - The repo's curriculum validates to 0 violations.
  - 21 fixture scenarios, one per validator, each produce the expected code. A valid unit produces none.
  - The unit template, filled in, validates to 0 violations.
- Owner's terminal run (`./mvnw verify`, JDK 25): BUILD SUCCESS, all four modules. Surefire reports for `lab-curriculum`: 33 tests, 0 failures, 0 errors (`NonPublicHostScannerTest` 8, `RepositoryIntegrityTest` 1, `CurriculumValidatorTest` 22, `RepositoryCurriculumTest` 1, `UnitTemplateTest` 1).

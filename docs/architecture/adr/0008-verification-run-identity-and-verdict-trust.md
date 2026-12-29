# ADR-0008: Verification run identity and verdict trust

- **Status:** Accepted, 2026-12-28 (Independent Review 001, F-001, F-003, F-005)

## Context

A completion verdict feeds learner progress and the revision schedule. It must not be wrong because a Surefire reports directory held reports from another run, another mode, or reference code, or because a required test class never ran. The first classifier counted whatever reports it found.

## Decision

- Every verification run carries a unique **run id**. The domain module's Surefire configuration stamps `lab.run.id`, `lab.verification.mode`, and `lab.main.source.directory` into each report.
- Every verification profile builds in its own directory, `target/<profile>`, so class files and reports do not mix across learner, reference, and negative-control runs. The negative-controls script gives each control its own directory as well.
- `SurefireVerdicts.classify(VerificationRequest)` trusts a report only if its run id matches, and counts it only if its mode and source directory also match, its declared test count equals its contents, and it parses. Every **required** class (from `UnitTestPlan`, never from the reports themselves) must have at least one test case. Maven's exit code must agree with the results. Otherwise the verdict is **UNVERIFIED**, with the reasons listed.
- Verdicts: COMPLETE, INCOMPLETE (not-implemented failures or skipped tests), INCORRECT (any other failure), UNVERIFIED (not trustworthy evidence). UNVERIFIED never counts as progress and maps to the environment exit code (4).
- `learner-verify` has no include filter. It excludes only `stress`, so learner-authored tests run. Learner tests are not compiled or run by the default build or `reference-verify`.
- A negative control is killed only if `ReportCheck` returns INCORRECT for a fresh `reference-verify` run compiled from that control's tree.

## Consequences

- A new domain module must copy the stamping and per-profile build directory configuration from `modules/020-data-structures/pom.xml`. A module that does not cannot produce a COMPLETE verdict.
- The CLI runs Maven with a fresh run id and takes its required classes from `UnitTestPlan`.
- Verification is slightly slower, because profiles no longer share compiled classes.
- Selectors in `unit.yaml` must be exact class names. Wildcards are rejected.

## Update (2026-12-29, Review 005)

A build that was stopped for exceeding its time budget, or cancelled, is carried to the classifier (`VerificationRequest.termination`) and makes the verdict `UNVERIFIED` whatever the reports contain, even when every reported test passed and Maven's exit code is 0. A test JUnit stopped for exceeding its limit is neither passed nor failed (`timedOut`) and also makes the verdict `UNVERIFIED`. See ADR-0012.

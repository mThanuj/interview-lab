# ADR-0011: Exercise-scoped verification, curriculum ordering, and actionable diagnostics

- **Status:** Accepted, 2026-12-29
- **Context:** Independent Review 004 (F-017, F-018, F-019). Builds on ADR-0005 (CLI), ADR-0007 (validation), ADR-0009 (method-level scope), and ADR-0010 (evidence binding and ownership).

## Context

After Review 003 a verdict was trustworthy and bound to its unit, tier, and run. Three gaps remained for a learner who works through the curriculum one exercise at a time:

- `lab verify DS-ARRAY-001` derived a plan for that unit, but the Maven run executed every test of the module. Any other exercise still at its starter made Maven exit non-zero, and the classifier (correctly) refused to call a run COMPLETE when Maven failed without a counted failure. A correct exercise could not be verified until its neighbours were finished.
- `lab list` sorted by unit id, so the order followed identifiers, which are meant to be stable and opaque, and not the curriculum's own numbered directories.
- A non-COMPLETE verdict printed counts only. The learner had to open the Surefire XML to learn which test failed and why.

## Decision

### 1. Verification runs only the tests the unit owns (F-017)

`VerificationService` derives the test classes for the requested unit and tier, and `ProcessMavenRunner` passes them as `-Dtest=<Class>,<Class>$*,...` together with `-Dsurefire.failIfNoSpecifiedTests=false`:

- **Published tests:** the top-level classes of the tier's required plan (quick, full, or stress). The `Class$*` pattern selects nested classes.
- **Learner tests:** in the `full` tier only, the test classes in the unit's own package directory under `src/test/learner/java`. `LearnerTestOwnership.forUnit` owns them; a class in that directory that declares a different package is a problem, and the run stops with "learner tests of <id> cannot be trusted" before Maven starts.
- **Nothing else runs.** A failing or unfinished test of another exercise is not selected, so it cannot change this unit's verdict. A tier with no tests is refused (there is nothing to verify), and an empty class list can never reach Maven, where an empty filter would run the whole module.
- `-am` stays, so upstream reactor modules still build; `failIfNoSpecifiedTests=false` keeps them from failing for lack of matching tests.
- Because the filter is class-based, the profile's own tag filters still apply on top (quick still excludes `full` and `stress`).

The classifier counts a nested class of an owned learner test class (`Owned$Inner`, matched on the exact owner followed by `$`). Without that, a failing `@Nested` learner test would be an unexplained build failure (UNVERIFIED). Real Maven found this; see Review 004.

Ownership is explicit and validated:

- `OVERLAPPING_UNIT_PACKAGE` (validator): two units in a module must not have equal or nested starter packages, because package directories are how learner tests are assigned.
- A learner test file outside every unit's package is owned by no unit. Verification ignores it, and `lab doctor` says so (`warn ...`) without failing.

Shared module-level tests (`shared-tests.yaml`) and the reference run are unchanged: they run in `reference-verify` only and never block a unit.

Everything from ADRs 0008 to 0010 is preserved. The plan, scope, run id, evidence binding, completeness, and freshness are computed exactly as before, from the same required plan. Only the set of classes Maven executes changed, and it is a subset that still contains every required class.

### 2. One ordering system (F-018)

`CurriculumOrder` is the learning order: the numeric prefixes of the domain, level, topic, subtopic, and unit directories, compared as numbers, then the unit's relative path (always written with `/`), then its id as a last resort. `UnitLoader` returns units in this order, so every consumer (`lab list`, `lab due`, tools) sees the same sequence and `Catalog` no longer sorts. The unit's `order` field is already required to equal its directory prefix (`DIR_ORDER_MISMATCH`), so there is no second system. Identifiers play no part. A unit that is not laid out as `domain/level/topic/subtopic/unit` sorts after all well-formed units (it is also a `BAD_LAYOUT` violation).

New validator codes make ambiguity an error: `AMBIGUOUS_ORDER` (two sibling directories share a numeric prefix at the domain, level, topic, or subtopic level) and `LEVEL_ORDER_MISMATCH` (within a domain, levels must progress foundation, intermediate, advanced, capstone by prefix).

### 3. Failures are explained, boundedly (F-019)

`SurefireVerdicts` records a `TestFinding` for each counted test that failed, errored, was stubbed (`NotImplementedYet`), or was skipped: class, method (with invocation index), exception type, message, the test's source line, and the first stack frame outside the test framework (the learner's code). `expected: X but was: Y` is parsed into expected and actual values. Findings are sorted and capped (50 in the report, with a count of those omitted); each message is cut to 8 lines and 600 characters.

`Diagnostics` renders them for the CLI in separate sections (`incorrect`, `not implemented yet`, `skipped`; at most ten tests are listed with a count of the rest), always names the Maven log and the Surefire reports directory for a non-COMPLETE verdict, and for UNVERIFIED says that the run could not be trusted and quotes the first `[ERROR]` lines of the build (compilation errors are called out). It never prints reference-solution content, and hints are offered, not shown.

## Consequences

- A learner can verify any exercise in any order. Compilation is still module-wide, so a compile error anywhere in the module (a starter, or a learner test) makes every unit in the module UNVERIFIED. That is a genuine build failure and is reported as one, never as a verdict on the code.
- The quick tier does not include learner tests; the full tier does. This matches the earlier policy (learner tests are optional evidence, but when present in the unit's package they must pass).
- The `-Dtest` property and the `failIfNoSpecifiedTests` property are Surefire 3.x names. `ProcessMavenRunnerTest` pins the command line, and `tooling/scripts/cli-check.sh` runs it against real Maven.
- Ordering by directory prefix means renumbering a directory changes the learning order, as intended, and never an id.

## Update (2026-12-29, Review 005)

Bounding the run, and what a timeout means for the verdict, is ADR-0012. The exercise-scoped command line gained the time-limit properties; the class selection and ownership rules above are unchanged.

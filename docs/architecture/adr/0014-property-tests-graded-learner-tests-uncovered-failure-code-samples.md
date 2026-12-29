# ADR-0014: Property tests, graded learner tests, uncovered failures, and code samples

- **Status:** Accepted, 2026-12-29 (accelerated delivery plan, verification gate tasks G1, G7, G4 and G5; OD-005, D-066)
- **Context:** ADR-0010 left jqwik unadopted until a fixture of real report output showed a countable, gap-detectable shape or its try count was fixed and asserted. `TEST_STRATEGY.md` proposed the `UNCOVERED_FAILURE` check, the authoring standard asked for compiled code samples by hand, and the testing domain (specification 5.6) needs a learner's own tests judged against defective code. This ADR records how each was built. It extends ADR-0008 to ADR-0012 and keeps every guarantee of them.

## 1. jqwik property tests are completion evidence (G1)

jqwik 1.10.2 is a managed dependency in the root POM, test scope in `modules/020-data-structures`. It runs on the repository's JUnit 6.1.3 platform under Surefire 3.7.0 with the unchanged tag profiles. `junit-platform.properties` (jqwik 1.6 and later no longer read `jqwik.properties`) fixes the configuration: 1000 default tries, randomized generation, the failure database ignored when generating (`failures.after.default = RANDOM_SEED`), every report printed, shrinking cut off after 10 seconds. `.jqwik-database` is local state and is git-ignored.

**What real output looks like** (fixtures `tooling/lab-verify/src/test/resources/surefire/jqwik-*.xml`, captured from Maven runs of `ArrayBasicsPropertyTest`, trimmed only of environment properties, times and system-err):

- A property is one `<testcase name="method">`: no parentheses and no `[n]` index, so it counts exactly like a plain test.
- jqwik prints its summary into that case's `system-out`: a separator line `|----jqwik----`, then `tries = 1000`, `checks = 1000`, `generation = RANDOMIZED`, `seed = 20261229` and further lines. A falsified property stops at the falsifying try, so its `tries` is small, and its output carries `Shrunk Sample (n steps)` with the minimised counterexample, then `Original Sample`. The failure message of the case does not contain the counterexample.
- A disabled property is a `<skipped/>` case. A property that discards inputs (`Assume`) passes with `checks` below `tries`.
- The engine prints one start-up line before the first report of a run. It is not part of the summary block; the parser ignores everything outside the block, and the committed fixtures omit that line.

**Plan.** `TestSourceInspector` plans a jqwik `@Property` as `ExpectedTest.Kind.PROPERTY` with its tries as the count when its source fixes the whole run: literal `tries` of at least 1, a literal non-blank `seed`, `generation = GenerationMode.RANDOMIZED` (any other mode may run fewer tries than asked, for example an exhaustive run over a small domain), and a `@ForAll` parameter (without one jqwik prints no report for a single try). Anything less is planned as `DYNAMIC`, so a unit's completion plan rejects it with `UNVERIFIABLE_COMPLETION_TEST`. `@Example` is a plain test. The tries are part of the plan digest, so a changed count is a different scope.

jqwik takes only its own `net.jqwik.api.Tag` and `net.jqwik.api.Disabled` and ignores JUnit's. A property class tagged with JUnit's `@Tag` would be planned as `exercise` while jqwik runs it untagged, and the default build (which excludes `exercise`) would then run it against the starters. So in a source that uses `@Property`, `@Example` or `@Group`, the planner resolves `@Tag` and `@Disabled` through the imports and refuses anything but jqwik's. A class may not mix JUnit tests and jqwik properties (one tag cannot serve both engines), and `@Group` is refused because the plan cannot list the properties inside it.

**Verdict.** `SurefireVerdicts` treats a `PROPERTY` as one required plain case, so a property that did not run, appeared twice, or carries an invocation index is `UNVERIFIED` by the existing rules, and a disabled one is skipped and so `INCOMPLETE`. A passing property must also show, in a jqwik summary read only from the lines under the separator, exactly one summary, exactly the planned `tries`, `checks` equal to `tries` (a discarded try would leave the property weaker than its count says) and a seed; otherwise the verdict is `UNVERIFIED`. A falsified property is held to no try count. Only planned properties have their output parsed.

**Reproducible and minimised.** Each property states its seed and tries as literals and `after-failure` ignores the database, so the same inputs are generated on every run, whatever earlier runs recorded. A falsified property's `TestFinding` carries `seed()` and `counterexample()` (the shrunk sample, on one line, bounded); a stubbed property (`NotImplementedYet`) carries none, since any input falsifies it. `ReportCheck` prints `finding:` lines for them. `tooling/scripts/property-check.sh` is the acceptance run: a seeded defect is found by a property, the verdict is `INCORRECT` with the counterexample, a second independent run reports the identical counterexample, and the reference is still `COMPLETE` afterwards.

**Generators are classified.** Each property labels the partition of the case it was given (`Statistics.label(...).collect(...)`) and fails if a partition falls below a coverage floor (`Statistics.label(...).coverage(...)`), so a property cannot pass while exercising only the easy partition. `ArrayBasicsPropertyTest` and `ArrayTraversalPropertyTest` add five properties (three for `DS-ARRAY-001`, two for `DS-ARRAY-002`), listed as `sampled` claims in the two `verification.yaml` files. 20 of the 31 negative controls are also killed by a property, and no control survives, in either mode.

**Generator rules found by measurement.** A choice between several arbitraries made per element of an array (`oneOf` inside `array`) made jqwik's unbounded shrinking run for minutes on a real defect; the choice is made once per array instead, and shrinking is bounded to 10 seconds as a safety net. A cut-off only leaves the counterexample less small; it is still a failing input for the seed. For the seeded defects used here shrinking finishes in well under a second.

**Known limits.** jqwik has no per-property time limit and JUnit's `junit.jupiter.execution.timeout.default` does not apply to it, so a property whose code never returns is bounded only by the Surefire fork limit and the whole-build limit (ADR-0012): the run is `UNVERIFIED`, never `INCORRECT`, but it is not stopped per test. The summary comes from captured standard output, so code that prints a complete forged summary block could add a second one (refused as ambiguous) but nothing more; forging reports remains out of scope (ADR-0008). A property's number of tries is checked, not that its generator is any good: the coverage floors and the negative controls are what show that.

## 2. A learner's own tests are graded against hidden defects (G7)

The testing domain asks a learner to write tests, and "my tests pass" says nothing about whether they are any good. A learner's suite is therefore judged two ways: it must **pass the correct implementation**, and it must **fail each hidden defective variant** of it.

**Mechanism.** `tooling/scripts/graded-tests.sh <module> <unit>` plans the learner's own test methods (`src/test/learner/java`, in the unit's package; the published exercise tests are not run), then runs them with the existing `learner-verify` profile over a source tree: first over the reference overlay (the correct implementation), then once per defect over a copy of the reference with the defect's files laid over it. Each run is a `VerdictReport` classified by `SurefireVerdicts` against the plan of the learner's methods, so every guarantee of ADR-0008 to ADR-0012 applies to every run: a run that did not execute every learner test is `UNVERIFIED`, never a catch or a miss. `GradedTests` (in `tooling/lab-verify`) holds the grading rules; `GradedDefects` and `GradedCheck` (in `tooling/lab-curriculum`, package `grade`) read the hidden defects and bridge the script and the grader.

**Where the defects live.** `reference-solutions/<module>/graded-defects/<unit>/defects.yaml` lists defects (`id`, `breaks`) and holds one directory per id with the replacement source file or files. Like the reference solutions they are never published (D-064). The first set, for `DS-ARRAY-001`, has three defects chosen so that a plain happy-path suite lets them through: an overflowing `sumRange` that returns a wrong total instead of failing, a zero treated as negative, and a "copy" that is the input array for lengths 0 and 1. Each is a copy of a negative-control variant that the published tests are known to kill, so each is known to be detectable.

**Results.**

| Result | Meaning | Exit |
| --- | --- | --- |
| `PASSED` | the suite passes the correct implementation and fails every defect | 0 |
| `MISSED_DEFECTS` | it passes the correct code but at least one defect passes every learner test, or there are no learner tests yet | 2 |
| `WRONG_TESTS` | it fails the correct implementation | 3 |
| `UNVERIFIED` | some run could not be trusted | 4 |

The precedence is wrong, then missed, then unverified, then passed: a suite that fails the correct code is wrong and is not graded further, because failing everything "catches" every defect and proves nothing. It is called wrong, not strong. A suite with no tests, or one that caught only some defects, is not told it passed.

**What a learner sees.** For each missed defect its id and `breaks`, one line of words (at most 200 characters, no `;`, braces, backticks or line breaks, enforced when the file is read). Never the variant's code, and none of the text its run printed: the report is built from the ids and the words only, and `graded-tests-check.sh` greps every output of its scenarios for the lines of the variants' source (`GradedTestsTest` asserts the report holds the ids and words only). Grading is deliberately not a way to read the hidden implementations, one defect at a time, from failure messages.

**Limits.** A defect set is finite: a suite that catches all three is not shown to be complete, and a learner could in principle adapt tests to defects they have learned of from earlier reports (the report names what each defect breaks, which is the point: it teaches). The defect directories replace whole files, so a defect must be a variant of one source file. That each defect can be detected at all is shown only by its origin: it is a copy of a variant the published tests are known to kill.

## 3. `UNCOVERED_FAILURE` (G4)

`TEST_STRATEGY.md` proposed a validator check so that a failure a starter's Javadoc promises is never left without a claim and a test. It is built as `UncoveredFailureChecker` in `tooling/lab-curriculum`, hooked into `CurriculumValidator` beside the test-ownership check.

- A **documented message** is a string in `{@code "..."}` in a Javadoc comment of a starter source (in the unit's starter package or below it) that follows the word "message" or "messages", in any case, within 80 characters and with no braces between. Line breaks and the leading `*` of Javadoc lines are read as one space.
- It is **covered** when it appears verbatim, with every run of white space read as one space, in the text of a `failureScenarios` entry of the unit's `verification.yaml` (its statement or any other field). The file is read as a generic YAML tree, so the check does not depend on the `VerificationSpec` model that other work streams extend. A message mentioned only in another section does not count: only a failure scenario is a claim about a failure.
- A violation names the unit, the source file and the message. Units with no starter, no `verification.yaml`, or one that cannot be read are left to `MISSING_VERIFICATION` and `INVALID_VERIFICATION`.

The two published units documented their messages in Javadoc but their failure scenarios said "the exact message" without quoting it. Their statements now quote it (`F-RANGE` in `DS-ARRAY-001`, `F-TRA-JAGGED` in `DS-ARRAY-002`), so the check passes on both. The fixture unit (an undocumented message) fails the check and the violation names the message.

**Limits.** The check is textual. It finds a message written as a `{@code}` literal after the word "message"; a promise worded another way is not seen, and a quoted message does not prove a test asserts it (that is what the claim's `tests` and the exercise tests do). A message with formatting (`%d`) is matched as written, so the scenario must quote the same template.

## 4. Code samples in the documents compile (G5)

The authoring standard said every code sample in the docs is compiled or run, and nothing checked it. `CodeSampleChecker` (package `integrity`, in `tooling/lab-curriculum`) now does, as a unit test of the default build (`CodeSampleCheckerTest`), over `README.md`, `CONTRIBUTING.md`, the Markdown under `curriculum/` except `hints` and `_templates` directories, and under `docs/`.

**Convention.** The info string after `java` on the opening fence says how a block is read:

| Fence | Meaning |
| --- | --- |
| ```` ```java ```` | a complete compilation unit, compiled as written; a public top-level type names the file |
| ```` ```java snippet ```` | statements and local declarations, wrapped in a method of `final class Snippet` with a fixed set of `java.*` imports |
| ```` ```java members ```` | field, method and nested-type declarations, wrapped in a class body with the same imports |
| ```` ```java no-compile="reason" ```` | deliberately not compilable (a sketch, pseudo-code, a broken example); the reason is required and is read by people |

The tag is itself checked: a `no-compile` block that does compile (under the reading its other tag gives) is `STALE_SAMPLE_TAG`, so a sketch cannot stay excused after it becomes real code; a missing, empty or unknown tag is `INVALID_SAMPLE_TAG`.

**Checks and bounds.** `javax.tools` compiles in process with an empty class path (a sample sees the JDK and nothing else), `--release 25`, a discarding file manager (nothing is written) and no processors. Each compilation runs on a worker thread with a 30 second bound (`SAMPLE_CHECK_TIMEOUT`); a sample over 400 lines or a file over 2 MB is `SAMPLE_TOO_LARGE`; an unterminated fence is `UNCLOSED_FENCE`. A compile error is `BROKEN_CODE_SAMPLE`, reported with the first line of the compiler message (and its `symbol:` line, since that names what is missing), and with the line in the Markdown file. Fences may be indented and inside block quotes, and close by the CommonMark rules (a closing fence of the same character, at least as long, with nothing after it).

**What it does not do.** It compiles; it does not run, so a sample that compiles can still be wrong. Samples that need the repository's own classes or a library cannot be checked (they are `no-compile` with that reason, or they are written to need only the JDK). Compilation under `--release 25` needs the JDK of the build (ADR-0001), nothing else.

**Existing fences.** Eleven `java` fences in `docs/planning/PHASE_5_PLAN.md` are signature or test sketches that cannot compile by design; their info strings now say so (`no-compile="..."`). No other content of that document changed.

## Consequences

- The recorded counts change: the reference plan has 68 required tests (was 63), the quick, full and stress tiers of `DS-ARRAY-001` are 26, 34 and 3 (full was 31), and `cli-check.sh` expects them. `ModuleTestPlanTest`, `UnitTestPlanTest` and `cli-check.sh` carry the numbers.
- A new domain module that adopts property tests copies `junit-platform.properties`, adds the managed `net.jqwik:jqwik` dependency (test scope), and writes each property with a literal seed, tries and `GenerationMode.RANDOMIZED`.
- The engine prints one start-up notice to standard output at the beginning of every run, addressed to automated coding tools. It is the library's output, not an instruction of this repository, and it is not a part of the report block the verdict reads. Whether to keep jqwik under that notice is a decision for the owner; the committed fixtures drop that one line and say so in their header comment.
- Hidden graded defects are another body of never-published material (D-064): `reference-solutions/**/graded-defects/` must stay out of any learner-facing copy of the repository and of the portal's content.
- The default build gains two checks (`UNCOVERED_FAILURE`, in the curriculum validator, and the code-sample check, in the unit tests of `lab-curriculum`). New documents with `java` fences must follow the fence convention or the build fails.

## Alternatives considered

- **Count a property's tries from the report only.** A property that quietly ran fewer tries would then be indistinguishable from one that ran all of them; the plan fixes the count and the report must show it.
- **Mark `@Property` tests dynamic and leave them out of completion.** Safe, but then properties could never be required evidence, and the strongest tests of the units (the oracles) would not count.
- **Grade learner tests by coverage or mutation score.** Needs a tool that cannot run offline here and measures the code, not whether the tests catch what matters; hidden defects are simple, deterministic, and explainable in words.
- **Show the learner a failing variant's output.** It would leak the hidden implementation; only the id and the description in words are shown.
- **Check documentation samples by convention only.** It already did not work (the authoring standard asked, nothing checked it).

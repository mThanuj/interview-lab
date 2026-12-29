# Exercise Authoring Standard

The checklist every new or changed exercise must meet before it is published. It applies the [verification policy](../testing/VERIFICATION_POLICY.md). A unit is not complete until every applicable item is done.

## 1. Contract

- [ ] Every public method has Javadoc that states its inputs, outputs, and every exception, with exact messages where the tests check them.
- [ ] Validation precedence is stated where more than one input can be invalid at once (for example, "null is checked before the range").
- [ ] Ambiguous phrases are removed. "If the sum overflows" must say whether intermediate or final values count.
- [ ] Complexity is either part of the contract (and then verified) or marked as guidance only.

## 2. Input domain analysis (`verification.yaml`)

- [ ] Valid and invalid domains, limits, partitions, boundaries, special cases, output domain, invariants, unsupported scenarios, and failure scenarios are recorded.
- [ ] Every contract item maps to at least one named test.
- [ ] Every claim has one status: `exhaustive`, `tested`, `sampled`, `reasoned`, or `unverified`. Exhaustive claims state their bounds.

## 3. Tests

Apply each technique where it fits, or record why it does not:

- [ ] Example and boundary tests (quick profile).
- [ ] Equivalence partitions, including interacting combinations.
- [ ] Boundaries at, below, and above each limit, including primitive limits, overflow, and underflow.
- [ ] Exhaustive tests over small bounded domains, with the bounds documented.
- [ ] Properties and invariants (jqwik), with reproducible seeds.
- [ ] A differential oracle that is independent of the reference's logic.
- [ ] Metamorphic relations.
- [ ] Randomised inputs, including repetitive, extreme, and adversarial cases.
- [ ] Stress tests, only for documented scale or complexity requirements.
- [ ] For stateful exercises: operation sequences, model-based tests, failure atomicity, and recovery.
- [ ] For concurrent exercises: deterministic coordination, not stress alone.
- [ ] Exception tests check type, exact message, resulting state, and absence of side effects.
- [ ] Completion-critical checks are plain `@Test` methods, `@RepeatedTest` with a literal count, or `@ParameterizedTest` with one literal `@ValueSource` or `@CsvSource` array. Any other parameterized, factory, or template test in a unit's full plan fails validation (`UNVERIFIABLE_COMPLETION_TEST`): tag it `stress`, split it into `@Test` methods, or write its arguments out.
- [ ] Every test class is selected by exactly one unit (in that unit's package) or declared in `modules/<module>/shared-tests.yaml` with a reason, and every selected test carries the `exercise` tag (directly or through its class), so reference verification runs what learners are asked to pass. Give every test method in a class a distinct name, declare every test in the class itself (no inherited tests), and put shared helpers, generators, and oracles in classes that declare no test methods.
- [ ] The unit's starter package is its own: no other unit of the module has the same or a nested package (`OVERLAPPING_UNIT_PACKAGE`). Learner-authored tests for the unit live in `src/test/learner/java/<that package>`; only they are run for that unit (ADR-0011).
- [ ] Oracles are snapshot-first: copy the input, compute the expected value from the copy, call the code under test, then compare the result and check the input is unchanged. Where a method may return a new object, also check it does not alias the input (including nested rows).
- [ ] Every sampled or random test uses a fixed seed that appears in the test source, names the seed and trial in its failure message, and records `seed` and `trials` on its claim in `verification.yaml`.
- [ ] Every test class cited in `verification.yaml` is listed in `tests.selectors` by its exact class name (no wildcards), is tagged `exercise`, and runs at least one test. An `exhaustive` or `sampled` claim cites at least one test in a `full`- or `stress`-tagged class.

## 4. Negative controls

- [ ] At least the following defects are written as controls, where applicable: a naive wrong answer, a hardcoded sample output, a missed edge case, an off-by-one at each end, missing validation, an invalid state change, and the exercise's common mistakes.
- [ ] Every control fails at least one provided test. `tooling/scripts/negative-controls.sh <module> learner-verify` shows each one is killed by the completion check (quick and full tiers); the default mode shows it for every exercise test, stress included.
- [ ] Each control is a directory `negative-controls/<NC-ID>/` whose id starts `NC-<unit>-`, whose Java sources replace overlay classes, and whose first line is `// NEGATIVE CONTROL <id>: <defect>`. The defect text in `verification.yaml` must match what the control does.
- [ ] Mutation testing on the reference: every non-equivalent mutant is killed, or the survivor is documented with a reason.

## 5. Reference solution

- [ ] Passes the full suite, including stress, under `reference-verify`.
- [ ] Complexity claims are checked or marked as reasoned.
- [ ] Alternative approaches are described where they teach something.

## 6. Learning content

- [ ] Five progressive hints. Hint 5 points to the reference and does not inline it.
- [ ] The assessment has a reference explanation, stated assumptions, alternative valid answers, and evaluation criteria.
- [ ] Every code sample in the docs is compiled or run. The default build compiles every `java` fence (see "Code sample fences" below).

### Code sample fences

`CodeSampleChecker` (ADR-0014) compiles the `java` fences of `README.md`, `CONTRIBUTING.md`, the Markdown under `curriculum/` (not `hints` or `_templates`) and the Markdown under `docs/`, with the JDK only: no library and none of this repository's classes are on the class path. The words after `java` on the opening fence say how a block is read:

| Opening fence | The block is |
|---|---|
| `java` | a complete compilation unit, compiled as written (a public top-level type names the file) |
| `java snippet` | statements and local declarations, wrapped in a method of a class, with `java.io`, `java.math`, `java.nio.file`, `java.time`, `java.util`, `java.util.concurrent`, `java.util.concurrent.atomic`, `java.util.function`, and `java.util.stream` imported |
| `java members` | field, method and nested-type declarations, wrapped in a class body with the same imports |
| `java no-compile="reason"` | deliberately not compilable (a sketch of a planned API, pseudo-code, a broken example). The reason is required and is for readers |

A `no-compile` block that does compile is itself a violation (`STALE_SAMPLE_TAG`), so a sketch cannot stay excused after it becomes real code. A sample that needs a library or one of this repository's classes cannot be compiled by this check: write it so that it needs only the JDK, or mark it `no-compile` with that reason. Use another info string (`text`, `console`, `diff`) for output that is not Java. The violations are `BROKEN_CODE_SAMPLE`, `INVALID_SAMPLE_TAG`, `STALE_SAMPLE_TAG`, `UNCLOSED_FENCE`, `SAMPLE_TOO_LARGE` (over 400 lines) and `SAMPLE_CHECK_TIMEOUT`.

## 7. Publication

- [ ] The curriculum validator reports no violations.
- [ ] The default build, `reference-verify`, `negative-controls`, and `mutation` profiles pass on a real run, with the evidence in `docs/planning/PROGRESS.md`.
- [ ] Coverage matrix and verification matrix rows are filled in.

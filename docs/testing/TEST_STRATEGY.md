# Test Strategy

How the [verification policy](VERIFICATION_POLICY.md) is carried out in this repository. Items marked **(proposed)** are designed but not built. Everything else exists in the repository; "built" does not mean "verified by Maven", see `docs/planning/PROGRESS.md` for what has actually been run.

## Test categories and where they live

| Category | Location | Tags | Runs in |
|---|---|---|---|
| Tooling tests | `tooling/*/src/test/java` | none | default build |
| Exercise tests, quick | `modules/<domain>/src/test/java` (`*Test`) | `exercise` | `learner-quick`, `learner-verify`, `reference-verify` |
| Exercise tests, full (exhaustive, sampled, metamorphic) | same (`*FullTest`) | `exercise`, `full` | `learner-verify`, `reference-verify` |
| Exercise tests, stress | same (`*StressTest`) | `exercise`, `stress` | `learner-stress`, `reference-verify` |
| Learner-authored tests | `modules/<domain>/src/test/learner/java` | none | `learner-verify` |
| Negative controls | `reference-solutions/<domain>/negative-controls/<NC-ID>/` | n/a | `tooling/scripts/negative-controls.sh` |
| Assessment tests | `modules/<domain>/src/test/java` | `assessment` | `assessment` profile **(proposed)** |
| Mutation testing | PIT over the reference overlay | n/a | `mutation` profile **(proposed)** |

The default build (`./mvnw verify`) excludes the `exercise` tag, so unfinished learner work never breaks it.

## Maven profiles (all in the domain module's POM)

Use `-pl modules/<domain> -am` so the `lab-support` dependency is built from the reactor.

| Profile | Code under test | Tests | Status |
|---|---|---|---|
| default | starters (compile only) | tooling | built |
| `learner-quick` | starters | `exercise` minus `full` and `stress`. Fast feedback; **not** the completion check | built |
| `learner-verify` | starters | `exercise` minus `stress`, plus learner tests. **The completion check** | built |
| `learner-stress` | starters | `exercise` and `stress` | built |
| `reference-verify` | reference overlay, or `-Dreference.sourceDirectory=<dir>` | every `exercise` test | built |
| negative controls | each control over the reference, via `-Dreference.sourceDirectory` | every `exercise` test; each control must fail | built as `tooling/scripts/negative-controls.sh` |
| `mutation` | reference overlay | PIT | proposed |
| `assessment` | starters | `assessment` | proposed |

## Tools

| Need | Tool | Status |
|---|---|---|
| Example and boundary tests | JUnit 6 + AssertJ | in use |
| Exhaustive and seeded random generation | plain JUnit with a fixed `java.util.Random` seed, written into the tests | built. No generator library, so no automatic shrinking of counterexamples |
| Property-based testing with shrinking | jqwik 1.10.2 | proposed. JUnit 6 compatibility is unconfirmed until a real run |
| Mutation testing | PIT 1.31.1 + pitest-junit5-plugin 1.2.3 | proposed. JUnit 6 compatibility is unconfirmed until a real run. |
| Negative-control runner | `tooling/scripts/negative-controls.sh`, which swaps each control over the reference and runs `reference-verify` | built |
| Differential oracles | written in the test sources, deliberately simpler than the reference (for example, `long` or `BigInteger` arithmetic, brute force) | proposed per exercise |

## Reproducibility

- jqwik runs with a fixed seed in CI and the reference profile. Every failure prints its seed and the minimised counterexample.
- jqwik's failure database (`.jqwik-database`) is git-ignored. A minimised counterexample that reveals a real defect is turned into a permanent example test.
- No wall-clock assertions. Complexity, where it is part of a contract, is checked by operation counting or large-input correctness tests with generous limits, and benchmarks run separately.

## Verification metadata: `verification.yaml` (built)

Each unit with starter code has a `verification.yaml` next to its `unit.yaml`:

```yaml
schemaVersion: 1
unit: DS-ARRAY-001
inputDomain:
  - method: ArrayBasics.sumRange
    valid: "values non-null; 0 <= from <= to <= values.length"
    invalid: "values null; from < 0; to > length; from > to"
    limits: "element values: full int range; exact sum must fit in int"
contracts:
  - id: C-SUM-01
    statement: "sumRange returns the exact sum of values[from..to)"
    status: exhaustive            # exhaustive | tested | sampled | reasoned | unverified
    bounds: "all arrays of length 0..5 over {MIN, -1, 0, 1, MAX}, all valid ranges"
    tests: [ArrayBasicsTest#sumRangeMatchesLongOracleExhaustively]
partitions: [...]                # id, description, tests
boundaries: [...]                # id, value, tests
properties: [...]                # id, statement, tests
oracles: [...]                   # id, description, tests
randomized: { library: jqwik, seed: fixed, tries: 1000 }
stress: [...]                    # id, parameters, tests
failureScenarios: [...]          # id, input, exception, message, stateAfter, tests
negativeControls:
  - id: NC-DS-ARRAY-001-01
    defect: "loop skips the last element"
mutation: { tool: pit, threshold: "all non-equivalent mutants killed", equivalent: [], lastResult: null }
limitations: [...]
```

Validator checks:

| Code | Check |
|---|---|
| `MISSING_VERIFICATION` | a unit with `starter` has no `verification.yaml` |
| `INVALID_VERIFICATION` | unknown keys, unknown status, or an `exhaustive` claim with no `bounds` |
| `MISSING_TEST_REF` | a listed `Class#method` does not exist in the module's test sources |
| `MISSING_NEGATIVE_CONTROL` | a listed control has no overlay directory, or a control directory is not listed |
| `UNCOVERED_FAILURE` | **(proposed, not built)** an exception message written in a starter's Javadoc is not named in any `failureScenarios` entry |

## Verdicts

`tooling/lab-verify` classifies Surefire results: a failure mentioning `NotImplementedYet` anywhere in its type, message, or body is **incomplete** (AssertJ wraps unexpected exceptions, so the type alone is not enough), any other failure is **incorrect**, and all passing is **complete**. `SurefireVerdicts.classify(reportsDir, selectors)` restricts the verdict to one unit's test classes, using the selectors in its `unit.yaml`. One gap remains: jqwik reports failures in its own format, so a fixture is needed before property tests are relied on for verdicts.

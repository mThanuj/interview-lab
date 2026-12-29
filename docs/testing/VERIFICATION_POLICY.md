# Exercise Verification Policy

- **Status:** Mandatory. Adopted 2026-12-28 (D-023).
- **Scope:** every implementable exercise, coding problem, machine-coding challenge, system component, capstone, and reference solution. Also every conceptual question, design question, assessment, and interview exercise (section 8).
- **Authority:** the owner supplied this policy on 2026-12-28 as an addition to the project specification. This file restates it in full for the repository. If the two disagree, the owner's text wins and this file must be corrected.

Related documents: [Test strategy](TEST_STRATEGY.md) (how the policy is executed) and the [exercise authoring standard](../curriculum/EXERCISE_AUTHORING_STANDARD.md) (the per-exercise checklist).

## 1. Core principle

A solution must not pass just because it satisfies the examples in its problem statement. Tests must detect incorrect implementations, including ones that look correct but fail on unusual inputs, boundary conditions, unexpected states, or larger workloads.

## 2. Input domain analysis

Before writing verification tests, record for each exercise:

- valid and invalid input domains;
- minimum and maximum supported values, and input size constraints;
- equivalence partitions, boundary conditions, and special cases;
- the expected output domain, and required invariants;
- unsupported scenarios;
- documented exception types and exact messages;
- state-dependent behaviour;
- complexity and performance requirements.

This analysis becomes the exercise's verification specification (`verification.yaml`, see the test strategy). Every documented input range and behavioural requirement must map to verification coverage.

## 3. Required techniques (apply wherever relevant)

1. **Exhaustive testing.** When the domain is finite and manageable, test every valid input and relevant combination: all bit patterns for small widths, all permutations of small collections, all small graphs within bounds, all valid state transitions of a small state machine, all combinations of supported enum values. Document the exhaustively verified bounds. Never describe sampled verification as exhaustive.
2. **Equivalence partitioning.** Divide inputs into behavioural categories. Test every category, and combinations of categories where they interact.
3. **Boundary value analysis.** Test at, just below, and just above each boundary, where representable: minimum and maximum permitted values, zero, negatives, empty input, single elements, the maximum supported size, primitive limits, overflow and underflow, off-by-one positions, and transition points between algorithmic behaviours.
4. **Property-based testing.** Test properties and invariants, not only fixed expected outputs. Use generators that cover ordinary and unusual inputs. Use reproducible seeds, and keep minimised counterexamples when failures occur.
5. **Differential testing.** Where feasible, compare against an independent trustworthy implementation or mathematical oracle. The oracle must not duplicate the implementation's logic or share its likely defects.
6. **Randomised and fuzz testing.** Cover random values, highly repetitive values, adversarial arrangements, sparse and dense inputs, extreme values, random operation sequences, unusual but valid combinations, and malformed inputs where rejection is specified. Runs must be reproducible and report enough context to diagnose failures.
7. **Stress and performance testing.** Check large inputs and demanding operation sequences. Where complexity is part of the contract, detect inefficient implementations with operation counting, instrumented structures, deterministic complexity checks, large-input correctness tests, or separate benchmarks. Do not rely solely on wall-clock assertions. Do not impose performance expectations the exercise does not document.
8. **Metamorphic testing.** Transform inputs in ways that imply a predictable change in output, and check the implementation respects the relationship.
9. **Mutation testing.** Check that the suite detects realistic defects: wrong comparison operators, missing validation, off-by-one errors, wrong loop termination, wrong initial values, removed conditionals, wrong return values, wrong state transitions, missing synchronisation, and wrong exception handling. Investigate and address surviving meaningful mutants. Do not rely on statement or branch coverage alone. Do not set arbitrary score targets: justify thresholds per exercise, and document unresolved and equivalent mutants.

## 4. Stateful structures and systems

Test complete operation sequences, not only single methods: initial state, individual, repeated, and interleaved operations, invalid sequences, state transitions, internal invariants, failure atomicity, recovery after rejected operations, resource cleanup, and long-running use. Use model-based testing when a simpler reference model can describe the expected behaviour. Check state consistency after both successful and failed operations.

## 5. Concurrency and distributed systems

Where applicable, verify thread safety, race conditions, atomicity, visibility, deadlocks, liveness, concurrent invariants, cancellation, interrupt handling, timeouts, contention, duplicate requests, idempotency, retries, partial failures, message duplication and reordering, connection failures, recovery, and eventual-consistency requirements. Prefer deterministic coordination, controllable clocks, synchronisation primitives, and reproducible scheduling. A passing stress test is not evidence of concurrency correctness on its own.

## 6. Exception and failure contracts

For every documented rejection or failure, verify the exact exception type, the exact message when specified, the resulting state, the absence of unintended side effects, failure atomicity where required, and continued usability after recoverable failures. When validation precedence is part of the contract, test combinations of invalid inputs. Tests enforce documented behaviour only. They must not introduce undocumented requirements.

## 7. Execution profiles

Comprehensive verification must not make everyday learning slow. Provide independently executable modes:

| Mode | Purpose |
|---|---|
| Quick | Representative correctness and boundary tests, for fast feedback |
| Full | Comprehensive deterministic, property-based, differential, and applicable exhaustive tests |
| Stress | Large inputs and demanding workloads |
| Mutation | Test-suite effectiveness |
| Assessment | Selected independent interview-assessment tests |

**Full verification, not quick verification alone, is required for automated completion** wherever implementation correctness decides completion.

**Every mode is bounded in time** (Independent Review 005, F-020, ADR-0012). Learner code may not terminate, so each mode has a per-test limit, a limit for the test JVM, and a limit for the whole build, larger for the stress mode. A timeout is never a proof that the code is wrong and never a pass: a timed-out test, or a build that had to be stopped or was cancelled, makes the verdict `UNVERIFIED`, and `UNVERIFIED` is never recorded. Limits must be generous (a slow machine is not an incorrect implementation) and configurable, and a test may not be written to depend on a tight time threshold.

## 8. Non-coding content

For every conceptual question, design question, assessment, and interview exercise:

- the question is unambiguous, and gives enough information;
- there is an accurate reference explanation, with its assumptions stated;
- alternative valid answers are listed where they exist;
- evaluation criteria are defined;
- executable examples are tested or validated;
- no single arbitrary answer is required when several approaches are legitimate;
- architectural scenarios are checked against their stated constraints.

System design questions evaluate reasoning and trade-offs, not recall of a reference architecture.

## 9. Reference implementations

Every published reference implementation passes its complete applicable verification suite. It is not presumed correct because the project author wrote it. Where practical: share behavioural contracts between learner and reference implementations, verify references with independent oracles, cross-check alternative solutions, verify sample outputs, validate claimed complexity, and test documented limitations.

## 10. Negative controls

Each meaningful exercise demonstrates that its suite distinguishes correct implementations from incorrect ones, through deliberately defective implementations or mutation testing. The suite must detect naive incorrect implementations, hardcoded sample outputs, missing edge-case handling, wrong boundary handling, invalid state mutations, algorithm-specific common mistakes, missing documented validation, and wrong complexity where that can be evaluated reliably.

**An exercise must not be published as fully verified while a known, materially incorrect implementation passes its provided tests.**

## 11. Verification matrix

Every exercise records, where applicable: covered contracts, partitions, tested boundaries, exhaustively verified bounds, property-based invariants, differential oracles, randomised-test configuration, stress parameters, failure scenarios, mutation results, and known limitations.

Each claim is labelled with exactly one status:

| Status | Meaning |
|---|---|
| `exhaustive` | every input within the stated bounds is checked |
| `tested` | specific chosen cases are checked |
| `sampled` | randomly generated cases are checked, with a recorded seed and count |
| `reasoned` | verified by explicit argument, not by execution |
| `unverified` | not yet verified |

Passing tests never prove correctness over an unbounded input domain, and no document may claim they do.

## 12. Retroactive audit

All existing exercises and assessments are audited against this policy, with a remediation plan. Suites are improved without silently changing documented contracts and without overwriting learner implementations. Audit reports live in `docs/testing/audits/`.

## 13. Permanent integration

This policy is referenced from `AGENTS.md`, `CLAUDE.md`, `PROJECT_SPEC.md`, `IMPLEMENTATION_PLAN.md`, the test strategy, the authoring standard, the curriculum validation rules, and every phase's acceptance criteria. Future exercises inherit it automatically through the unit template and the validator. A newly published unit is not complete until it satisfies the applicable requirements here.

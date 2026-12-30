# Assessment: array basics

Complete this without hints. Record your attempt as unassisted when you run it.

## Tasks

1. Implement `reversedCopy`, `sumRange`, and `indexOfFirstNegative` in `ArrayBasics`.
2. Run `./mvnw -P learner-verify -pl modules/020-data-structures -am verify` (the full check, not only `learner-quick`). All exercise tests must pass.
3. Write at least two tests in `ArrayBasicsLearnerTest` that check a case the provided tests do not: a larger array, or a range that starts at zero and ends at the length.
4. In your own words, explain:
   - why `sumRange` can return a value for `{MAX_VALUE, 1, -1}` even though the first addition overflows `int`, and where the overflow check happens;
   - why the range is half-open, and what an empty range returns.

## Pass criteria

- Every exercise test passes, with no `NotImplementedYet` failures.
- Your learner tests pass, and each checks a behaviour the provided tests do not.
- Your explanation covers both points above without relying on the reference solution.

## Assumptions

- The contract is the Javadoc of `ArrayBasics`. Where this page and the Javadoc differ, the Javadoc wins.
- Any approach that meets the contract is accepted: loops or streams, one pass or several. The checks look at results, exceptions, and whether the input is left unchanged, never at how the code is written.
- The arrays are ordinary `int[]` values that no other thread changes while a method runs.
- You work unaided: no hints, no reference solution, no one else's code. Help you have already used is recorded, and an attempt made after it counts as assisted.

## Automated check

Independent tests that you have not seen run your three methods unaided. They are started with the assess command of the lab CLI, which keeps its results apart from your learning attempts, and refuses hints and the solution until you end the assessment. They are written from the contract and use their own inputs, so a solution that follows the contract passes whatever approach it takes.

## Evaluation criteria

| What is evaluated | How it is judged |
|---|---|
| The three methods | the automated check passes completely: no failure and no `Not implemented yet` |
| Your own tests (task 3) | at least two tests that pass, each checking a behaviour the provided tests do not |
| Your explanation (task 4) | complete: both questions are answered. Correct: it agrees with the contract (which value is compared with the `int` range and when, what half-open means, what an empty range returns). Your own: it does not depend on reading the reference solution |

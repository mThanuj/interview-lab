# Assessment: array traversal

Complete this without hints. Record your attempt as unassisted when you run it.

## Tasks

1. Implement `prefixSums` and `transpose` in `ArrayTraversal`.
2. Run `./mvnw -P learner-verify -pl modules/020-data-structures -am verify` (the full check, not only `learner-quick`). All exercise tests must pass.
3. Explain, in your own words:
   - why `prefixSums` needs only one running total;
   - why `transpose` checks every row's length before copying.

## Pass criteria

- Every exercise test passes, with no `NotImplementedYet` failures.
- Your explanation covers both points above without relying on the reference solution.

## Assumptions

- The contract is the Javadoc of `ArrayTraversal`. Where this page and the Javadoc differ, the Javadoc wins.
- Any approach that meets the contract is accepted: loops or streams, one pass or several. The checks look at results, exceptions, and whether the input is left unchanged, never at how the code is written.
- The arrays and matrices are ordinary `int[]` and `int[][]` values that no other thread changes while a method runs.
- You work unaided: no hints, no reference solution, no one else's code. Help you have already used is recorded, and an attempt made after it counts as assisted.

## Automated check

Independent tests that you have not seen run your two methods unaided. They are started with the assess command of the lab CLI, which keeps its results apart from your learning attempts, and refuses hints and the solution until you end the assessment. They are written from the contract and use their own inputs, so a solution that follows the contract passes whatever approach it takes.

## Evaluation criteria

| What is evaluated | How it is judged |
|---|---|
| The two methods | the automated check passes completely: no failure and no `Not implemented yet` |
| Your explanation (task 3) | complete: both questions are answered. Correct: it agrees with the contract (what state is carried from one element to the next, and why the shape is looked at before anything is copied). Your own: it does not depend on reading the reference solution |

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

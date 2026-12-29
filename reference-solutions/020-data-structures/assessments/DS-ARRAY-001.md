# DS-ARRAY-001 assessment: reference explanation

Not published (D-064): this file stays out of every learner-facing copy of the repository. It is the assessor's key for `curriculum/020-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics/assessment.md`.

## What the automated part checks

`ArrayBasicsAssessmentTest` (19 tests, tag `assessment`, run by `lab assess DS-ARRAY-001`) is written from the Javadoc contract with its own inputs. None of its cases is taken from the exercise tests, and each test checks one behaviour:

| Contract item | Tests |
|---|---|
| `reversedCopy`: mirrored positions, odd and even length | `reversingPutsEachElementAtTheMirroredPositionForOddAndEvenLengths` |
| `reversedCopy`: always a new array, also for lengths 0 and 1 and for a palindrome; independent of the input in both directions | `reversingAPalindromeGivesAnEqualArrayThatIsStillANewObject`, `emptyAndSingleElementArraysAlsoComeBackAsFreshArrays`, `theReversedCopyAndTheOriginalCanBeChangedIndependently` |
| `reversedCopy`: null | `reversingANullArrayIsRejected` |
| `sumRange`: half-open, exactly the elements in `[from, to)` (powers of two make every subset sum different, so any off-by-one at either end shows) | `rangeSumsOverPowersOfTwoShowExactlyWhichElementsAreIncluded` |
| `sumRange`: an empty range is valid and sums to 0, also at the end of the array and for an empty array | `anEmptyRangeSumsToZeroAtEveryPositionIncludingTheEnd` |
| `sumRange`: invalid bounds, exact message, input unchanged | `rangesOutsideTheArrayOrOutOfOrderAreRejectedWithTheDocumentedMessage` |
| `sumRange`: null before bounds | `aNullArrayIsRejectedWhateverTheBoundsAre` |
| `sumRange`: only the range decides overflow; partial sums do not matter; exact limits of `int` | `onlyTheElementsInsideTheRangeDecideWhetherTheSumOverflows`, `aPartialSumMayLeaveTheIntRangeWhenTheExactSumFits`, `theExactSumIsAcceptedUpToTheLimitsOfIntAndRejectedOneBeyond` |
| `sumRange`: agreement with an arbitrary-precision oracle on seeded random arrays (seed 20261230) | `rangeSumsOfRandomArraysAgreeWithAnArbitraryPrecisionScan` |
| `indexOfFirstNegative`: first not last, zero is not negative, `Integer.MIN_VALUE`, last position, empty, input unchanged, null | four tests |
| the three together: a running balance before the first overdraft, and a mirrored range after reversing (seeded) | `theBalanceBeforeItFirstGoesNegativeCanBeSummedWithTheOtherTwoMethods`, `reversingKeepsEveryRangeSumWhenTheRangeIsMirrored` |

Run alone, the assessment rejects all 16 negative controls of this unit, the 3 graded defects, and every non-equivalent mutant of the reference (PIT's own 24 raw mutants included), so it stands on its own beside the exercise tests.

## Reference explanation (the two prompts of task 4)

**Why can `sumRange` return a value for `{MAX_VALUE, 1, -1}` although the first addition overflows `int`, and where is the overflow checked?**
The contract constrains the exact mathematical sum of the range, not the partial sums. The reference accumulates in a `long`. A `long` cannot overflow here: an array has at most 2^31 - 1 elements and each has magnitude at most 2^31, so the total is below 2^62, inside the range of `long`. The partial sum `MAX_VALUE + 1` is therefore a perfectly good `long`, adding `-1` brings it back to `MAX_VALUE`, and the one check happens once, at the end, when the exact sum is narrowed to `int` (`Math.toIntExact` throws `ArithmeticException` if it does not fit). Plain `int` arithmetic cannot tell "the sum fits" from "the sum wrapped": wrapping is modular, so the final `int` is the exact sum modulo 2^32, which is the right answer only when the exact sum fits, and nothing in an `int` accumulator records whether it did.

**Why is the range half-open, and what does an empty range return?**
`[from, to)` has `to - from` elements, two adjacent ranges `[a, b)` and `[b, c)` neither overlap nor leave a gap, and `to == length` names the end of the array without an index that does not exist. It is the convention of `String.substring`, `List.subList`, and `Arrays.copyOfRange`. An empty range, `from == to`, is valid at every position from 0 to `length`, and its sum is 0, the identity of addition, so a loop over it needs no special case.

## Assumptions

- The Javadoc of `ArrayBasics` is the contract. The assessment text itself says so, so a learner cannot be failed for behaviour the Javadoc does not state (for example the text of the `NullPointerException`).
- A solution that passes the automated check is correct for every input the contract names, as far as tests can show: it is not proved (see `limitations` in `verification.yaml`).

## Alternative valid answers

- `reversedCopy`: an indexed loop writing `result[i] = values[n - 1 - i]` (the reference); `Arrays.copyOf` followed by swapping in the copy; a downward loop writing `result[n - 1 - i]`; an `IntStream`. All are fine when the result is a new array and the input is unchanged.
- `sumRange`: a `long` accumulator narrowed once with `Math.toIntExact` (the reference); a `long` accumulator checked against the `int` limits by hand; `BigInteger` (correct, slower); `Math.addExact` on a `long` accumulator; a stream `mapToLong(...).sum()` over the range with a final exact narrowing. Not valid: `Math.addExact` on an `int` accumulator (it fails on a partial sum, see NC-DS-ARRAY-001-08), and an unchecked `int` accumulator (NC-DS-ARRAY-001-07).
- `indexOfFirstNegative`: a loop with an early return (the reference); a stream `filter(...).findFirst()`. Not valid: scanning to the end and remembering the last match.
- Explanations: either the reasoning in the reference explanation above or an equivalent one; a learner may say "a wider type" instead of `long`, as long as they say which value is compared with the `int` range, and when.

## Evaluation criteria

Automated part: all 19 tests pass in an unaided attempt. Anything else is not yet complete: a test that fails with `Not implemented yet` means a method is still a starter, any other failure names the behaviour that is wrong.

Task 3 (the learner's own tests, graded by `tooling/scripts/graded-tests.sh 020-data-structures DS-ARRAY-001` against three hidden defects): the suite passes the correct code and fails every defect (an overflowing sum returned instead of an error, zero treated as negative, the input handed back for length 0 or 1).

Explanation (task 4), per prompt:

| Level | Looks like |
|---|---|
| Meets | states which value is compared with the `int` range (the exact sum, not each addition) and that this happens once, at the end, with a wider accumulator or an equivalent method; for the range, says that `to` is excluded, that an empty range is valid and sums to 0, and gives a reason |
| Partly | the right behaviour without the reason (for example "it uses long" without saying why a partial sum may leave `int` and still be harmless) |
| Not yet | says the first overflow is "ignored" or "wraps back" without a mechanism, or describes a check on every addition (that is the common wrong answer), or cannot say what an empty range returns |

## Common wrong answers and the tests that expose them

An `int` accumulator checked with `Math.addExact` fails `aPartialSumMayLeaveTheIntRangeWhenTheExactSumFits`. An unchecked `int` accumulator fails `onlyTheElementsInsideTheRangeDecideWhetherTheSumOverflows` and the random check. A loop that includes `to` fails `rangeSumsOverPowersOfTwoShowExactlyWhichElementsAreIncluded`. Returning the input for lengths 0 and 1 fails `emptyAndSingleElementArraysAlsoComeBackAsFreshArrays`. Treating zero as negative fails `zeroIsNotNegativeAndAnArrayWithoutNegativesGivesMinusOne`.

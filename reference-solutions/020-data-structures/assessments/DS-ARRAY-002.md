# DS-ARRAY-002 assessment: reference explanation

Not published (D-064): this file stays out of every learner-facing copy of the repository. It is the assessor's key for `curriculum/020-data-structures/010-foundation/010-arrays/020-traversal/010-array-traversal/assessment.md`.

## What the automated part checks

`ArrayTraversalAssessmentTest` (19 tests, tag `assessment`, run by `lab assess DS-ARRAY-002`) is written from the Javadoc contract with its own inputs. None of its cases is taken from the exercise tests:

| Contract item | Tests |
|---|---|
| `prefixSums`: element `i` includes `values[i]` and nothing after it (a running balance, then powers of two so that an inclusive or exclusive prefix shows at once) | `aRunningBalanceIsTheSumOfEveryTransactionUpToAndIncludingTheCurrentOne`, `powersOfTwoRevealThatEveryPrefixIncludesTheCurrentElementAndNothingAfterIt` |
| `prefixSums`: empty and single-element input give new arrays; the result is independent of the input | `aSingleElementIsItsOwnPrefixAndAnEmptyArrayHasNoPrefixes`, `theResultIsANewArrayThatCanBeChangedWithoutAffectingTheInput` |
| `prefixSums`: the limits of `int` are allowed, one beyond is not; a prefix that leaves `int` fails the call even when later elements bring the total back; an overflow at any position is reported and leaves the input unchanged; null | `prefixesMayReachTheLimitsOfIntButNotGoBeyondThem`, `aPrefixThatLeavesIntFailsTheCallEvenIfLaterElementsBringTheTotalBack`, `anOverflowIsReportedWhereverInTheArrayItHappens`, `prefixSumsRejectNull` |
| `prefixSums`: differences of neighbouring prefixes give the input back, the last prefix is the total (seeded random, seed 20261230); a range sum read off the prefixes (seeded) | `differencesOfNeighbouringPrefixesGiveBackTheInputAndTheLastPrefixIsTheTotal`, `aRangeSumCanBeReadOffThePrefixes` |
| `transpose`: every cell moves to the swapped position, for wide, tall, square, single-row, single-column and 1 by 1 shapes (each cell holds `100 * row + column`); transposing twice gives an equal matrix of new arrays | `everyCellMovesFromRowAndColumnToColumnAndRowForWideTallAndSquareShapes`, `transposingTwiceGivesAnEqualMatrixMadeOfNewArrays` |
| `transpose`: no rows or no columns gives an array with no rows at all (the length is checked itself, because AssertJ's `isEmpty()` also accepts `new int[3][0]`) | `aMatrixWithNoRowsOrWithRowsButNoColumnsTransposesToAnEmptyArray` |
| `transpose`: the result shares no row with the input or with itself, for 1 by 1 and symmetric matrices | `theResultSharesNoRowWithTheInputOrWithItself` |
| `transpose`: jagged input, the first row that differs from row 0 is named with the exact message; input unchanged | `aJaggedMatrixIsRejectedAndTheFirstRowThatDiffersFromRowZeroIsNamed`, `aRejectedMatrixIsLeftExactlyAsItWas` |
| `transpose`: null matrix or row, reported before the shape even in a jagged matrix | `aNullMatrixOrANullRowIsRejectedBeforeTheShapeIsLookedAt` |
| `transpose`: column sums become row sums (seeded random shapes); symmetry as equality with the transpose | `rowSumsOfTheTransposeAreTheColumnSumsOfTheOriginalForRandomShapes`, `aMatrixIsSymmetricExactlyWhenItEqualsItsTranspose` |

Run alone, the assessment rejects all 21 negative controls of this unit, the 4 graded defects, and every non-equivalent mutant of the reference (PIT's own 22 raw mutants included; the one survivor, `columns == 0` skipped, is equivalent, see `verification.yaml`).

## Reference explanation (the two prompts of task 3)

**Why does `prefixSums` need only one running total?**
Element `i` of the result is element `i - 1` plus `values[i]`, so the only thing that has to survive from one step to the next is the previous prefix, which is the running total. One variable, updated once per element, makes the whole pass O(n) time, and the output array is the only extra space. Recomputing each prefix from the start would give the same numbers in O(n squared). Because each running total is also an output, each addition is checked as it happens: an out-of-range prefix cannot be fixed by a later element, unlike the single range sum of DS-ARRAY-001.

**Why does `transpose` check every row's length before copying?**
`int[][]` is an array of independent rows and Java does not make them equally long, so "the number of columns" is only defined for a rectangular matrix. The contract reads it from row 0, so a row of another length makes the result undefined. Checking all rows first means a bad matrix is rejected with a message naming the first offending row before the result is allocated or a single cell is copied; checking while copying could fail half way, or, for a row that is too long, succeed and silently drop its extra cells. Null rows are looked at even before that, so that a null row is always a `NullPointerException`, whatever else is wrong with the shape.

## Assumptions

- The Javadoc of `ArrayTraversal` is the contract. A learner cannot be failed for behaviour it does not state (for example the text of the `NullPointerException`).
- A matrix with no rows or no columns has no cells, so its transpose has no rows at all: `new int[0][]`. `new int[3][0]` is not the same result, even though AssertJ's `isEmpty()` accepts it.

## Alternative valid answers

- `prefixSums`: a running `int` updated with `Math.addExact` (the reference); a running `long` with a range check on every prefix; reading each prefix from the previous result element (`result[i] = result[i - 1] + values[i]` with the same check). Not valid: an `int` that wraps (NC-DS-ARRAY-002-01), a check of only the final total, and a result that is the input.
- `transpose`: check every row for null, then every row's length, then allocate `new int[columns][rows]` and copy (the reference); two passes that do the same checks in the same order in another form; a stream over the column indexes for the copy. Not valid: one pass that reports a jagged row before it has seen a later null row (NC-DS-ARRAY-002-09). A separate branch for "no columns" is optional: `new int[0][rows]` is already an array with no rows (this is why the guard in the reference is an equivalent mutant).
- Explanations: any answer that names the carried value (the previous prefix) and says why the shape is established first (a bad matrix is rejected before the result is built, and the check cannot be done "per row as you go" without failing late) is correct.

## Evaluation criteria

Automated part: all 19 tests pass in an unaided attempt. A failure with `Not implemented yet` means a method is still a starter; any other failure names the behaviour that is wrong.

Explanation (task 3), per prompt:

| Level | Looks like |
|---|---|
| Meets | names the previous prefix as the one carried value and says that nothing else is needed; says that the shape is validated before the result exists and gives the reason (rows may differ, and the failure is clean and early) |
| Partly | the right design without the reason (for example "it is more efficient" without saying what could go wrong otherwise) |
| Not yet | says the whole array is needed at each step, or that rows are always equally long, or cannot say what the result of a jagged input is |

## Common wrong answers and the tests that expose them

An exclusive prefix fails `powersOfTwoRevealThatEveryPrefixIncludesTheCurrentElementAndNothingAfterIt`. A final-total-only overflow check fails `aPrefixThatLeavesIntFailsTheCallEvenIfLaterElementsBringTheTotalBack`. Checking only some rows fails `aJaggedMatrixIsRejectedAndTheFirstRowThatDiffersFromRowZeroIsNamed`. Checking the shape before nulls fails `aNullMatrixOrANullRowIsRejectedBeforeTheShapeIsLookedAt`. Returning the input for a 1 by 1 or a symmetric matrix fails `theResultSharesNoRowWithTheInputOrWithItself`. An array of empty rows for "no columns" fails `aMatrixWithNoRowsOrWithRowsButNoColumnsTransposesToAnEmptyArray`.

# Array traversal

Traversal means visiting every element in a defined order. Many array problems are a single pass that carries a little state from one element to the next. This unit practises that pattern on two problems: running totals, and transposing a matrix.

## Concepts for this unit

- **Carried state.** `prefixSums` keeps one running total. Element `i` of the output depends on element `i - 1`. The state is the only thing that persists between steps.
- **Two-dimensional arrays.** In Java, `int[][]` is an array of rows. Rows can in principle differ in length, so a matrix is rectangular only when every row has the same length.
- **Validate first.** `transpose` checks the shape before it allocates the output. Failing early gives a clear message and avoids wasted work.
- **Overflow.** Every output element is the exact sum of a prefix, so a prefix whose exact sum does not fit in an `int` is an error (`ArithmeticException`). Unlike `sumRange` in [DS-ARRAY-001](../../010-fundamentals/010-array-basics/README.md), there is no later step that could bring an overflowing partial sum back into range, because each partial sum is itself an output.

## Exercise

Open `modules/020-data-structures/src/main/java/com/interviewlab/datastructures/l010_foundation/t010_arrays/s020_traversal/ArrayTraversal.java`. Implement both methods:

1. `prefixSums`
2. `transpose`

Each one currently throws `NotImplementedYet`. Keep the signatures unchanged.

## Check your work

From the repository root:

Quick check while you work, then the full check, which decides whether the exercise is complete:

```bash
./mvnw -P learner-quick -pl modules/020-data-structures -am verify
./mvnw -P learner-verify -pl modules/020-data-structures -am verify
```

A `Not implemented yet` failure means the method is still a starter. Any other failure means the contract is not yet met; the failure names the input that broke it. Large inputs are checked separately with `-P learner-stress`.

## Time and space

| Method | Time | Extra space |
|---|---|---|
| `prefixSums` | O(n) | O(n), for the output |
| `transpose` | O(rows x columns) | O(rows x columns), for the output |

## Next

Return to [DS-ARRAY-001](../../010-fundamentals/010-array-basics/README.md) if any part of `sumRange` still feels unclear. The next unit in the foundation level will add searching.

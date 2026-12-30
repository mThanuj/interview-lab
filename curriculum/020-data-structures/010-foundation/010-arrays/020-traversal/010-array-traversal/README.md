# Array traversal

Traversal means visiting every element in a defined order. Many array problems are a single pass that carries a little state from one element to the next. This unit practises that pattern on two problems: running totals, and transposing a matrix.

## Concepts for this unit

- **Carried state.** `prefixSums` keeps one running total. Element `i` of the output depends on element `i - 1`. The state is the only thing that persists between steps.
- **Two-dimensional arrays.** In Java, `int[][]` is an array of rows. Rows can in principle differ in length, so a matrix is rectangular only when every row has the same length.
- **Validate first.** `transpose` checks the shape before it allocates the output. Failing early gives a clear message and avoids wasted work.
- **Overflow.** Every output element is the exact sum of a prefix, so a prefix whose exact sum does not fit in an `int` is an error (`ArithmeticException`). Unlike `sumRange` in [DS-ARRAY-001](../../010-fundamentals/010-array-basics/README.md), there is no later step that could bring an overflowing partial sum back into range, because each partial sum is itself an output.

## Contract at a glance

The Javadoc of `ArrayTraversal` is the full contract; this is the summary. Neither method changes its argument, and both always return new arrays.

| Method | Returns | Fails with |
|---|---|---|
| `prefixSums(values)` | a new array whose element `i` is the exact sum of `values[0]` up to and including `values[i]`; a new empty array for an empty input | `NullPointerException` for `null`; `ArithmeticException` when any prefix sum does not fit in an `int` |
| `transpose(matrix)` | a new matrix with `result[c][r] == matrix[r][c]`, sharing no row with the input; an array with no rows at all for a matrix with no rows or no columns | `NullPointerException` for a `null` matrix or a `null` row, checked before the shape, even in a matrix that is also jagged; `IllegalArgumentException` with the message `matrix is not rectangular: row %d has length %d, expected %d` for the first row whose length differs from row 0 |

## Worked example

The prefix sums of `{3, 1, 4, 1, 5}` are `{3, 4, 8, 9, 14}`: each result is the previous result plus the current element, and the first result is the first element. An empty array has no prefixes, so its result is a new empty array.

The transpose of the 2 by 3 matrix `{{1, 2, 3}, {4, 5, 6}}` is the 3 by 2 matrix `{{1, 4}, {2, 5}, {3, 6}}`: the cell in row 1, column 2 (the `6`) moves to row 2, column 1. A matrix with three rows and no columns has nothing to transpose, so its result has no rows at all.

A two-dimensional `int[][]` is an array of rows, and Java does not require the rows to be equally long. The shape facts, in code you can run:

```java snippet
int[][] matrix = {{1, 2, 3}, {4, 5, 6}};
System.out.println(matrix.length);        // 2: the number of rows
System.out.println(matrix[0].length);     // 3: the length of row 0, taken as the number of columns
System.out.println(matrix[1][2]);         // 6: row 1, column 2

int[][] jagged = {{1, 2}, {3}};
System.out.println(jagged[1].length);     // 1: a row may be shorter than row 0, so the shape must be checked
```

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

These costs are guidance for your explanation, not part of the contract: no test measures time, and the large-input tests only check results.

## Trade-offs

- **Carry state or start again.** Keeping one running total makes every prefix one addition away from the previous one, so the whole array costs O(n). Recomputing each prefix from the start costs O(n squared) for the same answer.
- **Pay once, answer many.** Building the prefix sums costs O(n) time and O(n) space and makes the sum of any range an O(1) subtraction afterwards. That is worth it when the array is queried many times and not changed in between.
- **Checking every prefix.** Every prefix is an output, so every addition is checked and a prefix that leaves `int` cannot be repaired later. That is different from the single range sum in [DS-ARRAY-001](../../010-fundamentals/010-array-basics/README.md), where only the final value is returned.
- **Out of place or in place.** A transpose into a new matrix always works and costs O(rows x columns) extra space. Transposing in place is possible only for a square matrix, and it changes data the caller may still be using.
- **Validate first.** Looking at the shape before allocating costs one more pass over the row lengths, and in return a bad matrix is rejected before anything is copied.

## Interview questions

1. After one pass over an array, how do you answer "what is the sum of the elements from `i` up to but not including `j`" in constant time? What goes wrong if the array changes afterwards?
2. Why can a prefix-sum overflow not be repaired later, when the overflow of a single range sum could be?
3. Can you transpose a matrix in place? When, and when not?
4. Why does `int[][]` allow a jagged input, and where in your method do you deal with it?
5. What is the transpose of a matrix with three rows and no columns? Of one with no rows? Why do both come out empty?

## Next

Return to [DS-ARRAY-001](../../010-fundamentals/010-array-basics/README.md) if any part of `sumRange` still feels unclear. The next unit in the foundation level will add searching.

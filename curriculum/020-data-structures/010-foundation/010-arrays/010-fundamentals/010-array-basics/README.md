# Array basics

An array is a block of memory holding values of one type, one after another. Each element sits at a fixed offset from the start, so reading element `i` takes the same time whatever `i` is. That is why index access is constant time, and why inserting or removing in the middle is not: every later element must move.

## Concepts for this unit

- **Indexing.** Valid indexes run from `0` to `length - 1`. Index access is O(1).
- **Half-open ranges.** `sumRange(values, from, to)` includes `from` and excludes `to`. An empty range such as `(2, 2)` is valid and sums to zero. This matches how Java's own APIs describe ranges.
- **Defensive copies.** `reversedCopy` returns a new array. The caller's array is left alone, so a later change to one cannot surprise the other.
- **Contracts.** Each method's Javadoc states its exceptions and messages. The tests check those exactly.
- **Overflow.** `int` arithmetic wraps silently. The contract asks for the *exact* sum of the range, and an `ArithmeticException` only if that exact sum does not fit in an `int`. So `{MAX_VALUE, 1, -1}` returns `MAX_VALUE`, even though adding the first two elements overflows. Think about what you need to carry while summing to get this right.

## Exercise

Open `modules/020-data-structures/src/main/java/com/interviewlab/datastructures/l010_foundation/t010_arrays/s010_fundamentals/ArrayBasics.java`. Implement the three methods, in this order:

1. `reversedCopy`
2. `sumRange`
3. `indexOfFirstNegative`

Each one currently throws `NotImplementedYet`. Replace the throw with your implementation. Keep the signatures unchanged.

## Check your work

From the repository root:

Quick check, while you work (a few seconds):

```bash
./mvnw -P learner-quick -pl modules/020-data-structures -am verify
```

Full check, which decides whether the exercise is complete. It adds exhaustive tests over every small input and randomly generated inputs:

```bash
./mvnw -P learner-verify -pl modules/020-data-structures -am verify
```

Passing the quick check is not enough. A failure that says `Not implemented yet` means that method is still a starter. Any other failure means the code runs but does not meet the contract; the failure names the input that broke it.

Large inputs are checked separately, after the full check passes:

```bash
./mvnw -P learner-stress -pl modules/020-data-structures -am verify
```

## Time and space

| Method | Time | Extra space |
|---|---|---|
| `reversedCopy` | O(n) | O(n), for the copy |
| `sumRange` | O(to - from) | O(1) |
| `indexOfFirstNegative` | O(n) worst case | O(1) |

Be ready to explain why `indexOfFirstNegative` can stop early and `reversedCopy` cannot.

## Next

[DS-ARRAY-002: Array traversal](../../020-traversal/010-array-traversal/README.md) builds on this unit by carrying state across elements.

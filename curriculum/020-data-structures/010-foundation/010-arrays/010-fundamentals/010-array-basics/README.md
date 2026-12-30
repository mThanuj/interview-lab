# Array basics

An array is a block of memory holding values of one type, one after another. Each element sits at a fixed offset from the start, so reading element `i` takes the same time whatever `i` is. That is why index access is constant time, and why inserting or removing in the middle is not: every later element must move.

## Concepts for this unit

- **Indexing.** Valid indexes run from `0` to `length - 1`. Index access is O(1).
- **Half-open ranges.** `sumRange(values, from, to)` includes `from` and excludes `to`. An empty range such as `(2, 2)` is valid and sums to zero. This matches how Java's own APIs describe ranges.
- **Defensive copies.** `reversedCopy` returns a new array. The caller's array is left alone, so a later change to one cannot surprise the other.
- **Contracts.** Each method's Javadoc states its exceptions and messages. The tests check those exactly.
- **Overflow.** `int` arithmetic wraps silently. The contract asks for the *exact* sum of the range, and an `ArithmeticException` only if that exact sum does not fit in an `int`. So `{MAX_VALUE, 1, -1}` returns `MAX_VALUE`, even though adding the first two elements overflows. Think about what you need to carry while summing to get this right.

## Contract at a glance

The Javadoc of `ArrayBasics` is the full contract; this is the summary. Every method rejects `null` with a `NullPointerException`, and none of them changes the array it is given.

| Method | Returns | Fails with |
|---|---|---|
| `reversedCopy(values)` | a new array with the elements in reverse order, even when `values` has zero or one element | `NullPointerException` for `null` |
| `sumRange(values, fromInclusive, toExclusive)` | the exact sum of `values[fromInclusive]` up to, but not including, `values[toExclusive]`; `0` for an empty range | `NullPointerException` for `null`, checked before the bounds; `IllegalArgumentException` with the message `invalid range: from=%d, to=%d, length=%d` unless `0 <= from <= to <= length`; `ArithmeticException` exactly when the exact sum does not fit in an `int` |
| `indexOfFirstNegative(values)` | the index of the first element below zero, or `-1`; zero is not negative | `NullPointerException` for `null` |

## Worked example

Take `values = {10, 20, 30, 40}`. Its indexes are `0` to `3`, so its length, `4`, is one more than the last valid index. The half-open range `[1, 3)` holds the elements at indexes `1` and `2`, which sum to `50`. The ranges `[2, 2)` and `[4, 4)` are empty, valid, and sum to `0`; the range `[3, 5)` is invalid because `5` is past the end.

The same facts, and the reason `sumRange` needs a contract about overflow, in code you can run:

```java snippet
int[] values = {10, 20, 30, 40};
System.out.println(values[0]);                  // 10, the first element
System.out.println(values[values.length - 1]);  // 40, the last element
System.out.println(values.length);              // 4, one past the last valid index

int largest = Integer.MAX_VALUE;
System.out.println(largest + 1);                // -2147483648: int arithmetic wraps without any error
```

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

These costs are guidance for your explanation, not part of the contract: no test measures time, and the large-input tests only check results.

## Trade-offs

- **Copy or reverse in place.** Returning a new array costs O(n) extra space but leaves the caller's data alone and lets the caller keep both versions. Reversing in place needs only O(1) extra space and is the usual interview answer, but it changes data the caller may still be using. This contract asks for the copy, and a copy that is secretly the input (for length 0 or 1, say) breaks it.
- **Exact or fast.** Adding `int` values with `int` arithmetic is the fastest and the most natural, and it silently gives a wrong answer when the sum is large. The contract chooses the exact answer or a clear failure; what that costs, and where the failure is raised, is part of the exercise.
- **Stopping early.** `indexOfFirstNegative` asks for the first match, so it may stop at it. A question about every match, or about the last one, would not allow that.
- **Fail early or fail late.** Checking the arguments before doing any work gives one clear error and leaves nothing half done.

## Interview questions

1. Why is reading `values[i]` constant time, and why is inserting an element in the middle of an array not?
2. What does `sumRange` return for an empty range, and why is that the useful answer?
3. How would you answer a million range-sum questions about the same array quickly? (The next unit uses the idea.)
4. What can go wrong when you reverse an array in place that a caller is still using?
5. Why is `null` checked before the bounds, and what would a caller see if the order were the other way round?

## Next

[DS-ARRAY-002: Array traversal](../../020-traversal/010-array-traversal/README.md) builds on this unit by carrying state across elements.

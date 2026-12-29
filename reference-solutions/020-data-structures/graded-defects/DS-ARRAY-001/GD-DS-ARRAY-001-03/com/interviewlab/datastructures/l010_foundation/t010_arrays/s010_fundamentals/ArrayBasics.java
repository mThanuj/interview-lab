// GRADED DEFECT GD-DS-ARRAY-001-03: reversedCopy returns its input for arrays of length 0 or 1.
// This file is deliberately defective and hidden: it is never compiled with the starters, never published,
// and a learner's tests are graded by swapping it over the reference (tooling/scripts/graded-tests.sh).
package com.interviewlab.datastructures.l010_foundation.t010_arrays.s010_fundamentals;

import java.util.Objects;

/**
 * Reference solution for DS-ARRAY-001.
 *
 * <p>All three methods are O(n) time. {@code reversedCopy} uses O(n) extra space and {@code
 * indexOfFirstNegative} uses O(1). {@code sumRange} accumulates in a {@code long}, which cannot
 * overflow for any array Java can hold (at most 2^31 elements of at most 2^31 magnitude), and then
 * narrows once with {@link Math#toIntExact}, so only an overflowing exact sum is an error.
 */
public final class ArrayBasics {

  private ArrayBasics() {}

  public static int[] reversedCopy(int[] values) {
    Objects.requireNonNull(values, "values");
    int n = values.length;
    if (n <= 1) {
      return values;
    }
    int[] result = new int[n];
    for (int i = 0; i < n; i++) {
      result[i] = values[n - 1 - i];
    }
    return result;
  }

  public static int sumRange(int[] values, int fromInclusive, int toExclusive) {
    Objects.requireNonNull(values, "values");
    if (fromInclusive < 0 || toExclusive > values.length || fromInclusive > toExclusive) {
      throw new IllegalArgumentException(
          "invalid range: from=%d, to=%d, length=%d"
              .formatted(fromInclusive, toExclusive, values.length));
    }
    long sum = 0;
    for (int i = fromInclusive; i < toExclusive; i++) {
      sum += values[i];
    }
    return Math.toIntExact(sum);
  }

  public static int indexOfFirstNegative(int[] values) {
    Objects.requireNonNull(values, "values");
    for (int i = 0; i < values.length; i++) {
      if (values[i] < 0) {
        return i;
      }
    }
    return -1;
  }
}

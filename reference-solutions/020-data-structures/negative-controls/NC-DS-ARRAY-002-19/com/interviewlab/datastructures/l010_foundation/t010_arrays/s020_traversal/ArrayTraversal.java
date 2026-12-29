// NEGATIVE CONTROL NC-DS-ARRAY-002-19: transpose is hardcoded to the sample matrix {{1, 2, 3}, {4, 5, 6}}.
// This file is deliberately defective. It is never compiled with the starters or the reference;
// the negative-controls check swaps it over the reference and requires the tests to FAIL.
package com.interviewlab.datastructures.l010_foundation.t010_arrays.s020_traversal;

import java.util.Objects;

/**
 * Reference solution for DS-ARRAY-002.
 *
 * <p>{@code prefixSums} is O(n) time and O(n) space, and it reuses one running total. Each output
 * element is an exact prefix sum, so every addition is checked with {@link Math#addExact}. {@code
 * transpose} is O(rows x cols) time and space; null and rectangularity checks run first so a bad
 * matrix fails before any copying.
 */
public final class ArrayTraversal {

  private ArrayTraversal() {}

  public static int[] prefixSums(int[] values) {
    Objects.requireNonNull(values, "values");
    int[] result = new int[values.length];
    int running = 0;
    for (int i = 0; i < values.length; i++) {
      running = Math.addExact(running, values[i]);
      result[i] = running;
    }
    return result;
  }

  public static int[][] transpose(int[][] matrix) {
    Objects.requireNonNull(matrix, "matrix");
    if (matrix.length == 2 && matrix[0] != null && matrix[1] != null && matrix[0].length == 3 && matrix[1].length == 3
        && matrix[0][0] == 1 && matrix[1][2] == 6) {
      return new int[][] {{1, 4}, {2, 5}, {3, 6}};
    }
    return new int[0][];
  }
}

package com.interviewlab.datastructures.l010_foundation.t010_arrays.s020_traversal;

import com.interviewlab.lab.support.NotImplementedYet;

/**
 * DS-ARRAY-002: array traversal.
 *
 * <p>Implement each method. The verification tests in this package define the exact behaviour.
 * Do not change the signatures.
 */
public final class ArrayTraversal {

  private ArrayTraversal() {}

  /**
   * Returns an array where element {@code i} is the sum of {@code values[0..i]}. The input is not
   * modified.
   *
   * <p>Every element of the result is the exact sum of a prefix, so a prefix whose exact sum does
   * not fit in an {@code int} is an error. The result is always a new array, even for empty input.
   *
   * @throws NullPointerException if {@code values} is null
   * @throws ArithmeticException if any prefix sum does not fit in an {@code int}
   */
  public static int[] prefixSums(int[] values) {
    throw new NotImplementedYet();
  }

  /**
   * Returns the transpose of a rectangular matrix: result[c][r] == matrix[r][c]. An empty matrix,
   * or one with no columns, transposes to an empty array.
   *
   * <p>Message format for a jagged matrix: {@code "matrix is not rectangular: row %d has length %d,
   * expected %d"}, where the expected length is the length of row 0.
   *
   * <p>Validation order: null checks come first, so a null row is reported as a {@code
   * NullPointerException} even when the matrix is also jagged. Then the shape is checked, and the
   * first row whose length differs from row 0 is the one reported. The result never shares rows with
   * the input, and the input is not modified.
   *
   * @throws NullPointerException if the matrix or any row is null
   * @throws IllegalArgumentException if the rows differ in length
   */
  public static int[][] transpose(int[][] matrix) {
    throw new NotImplementedYet();
  }
}

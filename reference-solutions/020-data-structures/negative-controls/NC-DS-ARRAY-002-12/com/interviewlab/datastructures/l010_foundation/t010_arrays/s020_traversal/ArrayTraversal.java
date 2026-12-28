// NEGATIVE CONTROL NC-DS-ARRAY-002-12: transpose returns the input matrix itself when it is square and symmetric (result shares every row with the input).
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
    if (matrix.length == 0) {
      return new int[0][];
    }
    for (int[] row : matrix) {
      Objects.requireNonNull(row, "row");
    }
    int columns = matrix[0].length;
    for (int r = 1; r < matrix.length; r++) {
      if (matrix[r].length != columns) {
        throw new IllegalArgumentException(
            "matrix is not rectangular: row %d has length %d, expected %d"
                .formatted(r, matrix[r].length, columns));
      }
    }
    if (columns == 0) {
      return new int[0][];
    }
    if (columns == matrix.length) {
      boolean symmetric = true;
      for (int r = 0; r < columns; r++) {
        for (int c = 0; c < columns; c++) {
          symmetric &= matrix[r][c] == matrix[c][r];
        }
      }
      if (symmetric) {
        return matrix;
      }
    }
    int[][] result = new int[columns][matrix.length];
    for (int r = 0; r < matrix.length; r++) {
      for (int c = 0; c < columns; c++) {
        result[c][r] = matrix[r][c];
      }
    }
    return result;
  }
}

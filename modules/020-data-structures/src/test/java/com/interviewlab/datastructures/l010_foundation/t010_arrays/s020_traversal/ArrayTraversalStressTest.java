package com.interviewlab.datastructures.l010_foundation.t010_arrays.s020_traversal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Stress verification for {@code DS-ARRAY-002}: correctness on large inputs. There are no timing
 * assertions, because the exercise states no performance requirement beyond linear-time guidance.
 */
@Tag("exercise")
@Tag("stress")
class ArrayTraversalStressTest {

  @Test
  void prefixSumsAreCorrectOnALargeArray() {
    int size = 5_000_000;
    int[] values = new int[size];
    Arrays.fill(values, 1);

    int[] result = ArrayTraversal.prefixSums(values);

    assertThat(result).hasSize(size);
    assertThat(result[0]).isEqualTo(1);
    assertThat(result[size - 1]).isEqualTo(size);
    for (int i = 0; i < size; i += 997) {
      assertThat(result[i]).isEqualTo(i + 1);
    }
  }

  @Test
  void transposeIsCorrectOnALargeMatrix() {
    int rows = 1500;
    int columns = 1200;
    int[][] matrix = new int[rows][columns];
    for (int r = 0; r < rows; r++) {
      for (int c = 0; c < columns; c++) {
        matrix[r][c] = r * columns + c;
      }
    }

    int[][] result = ArrayTraversal.transpose(matrix);

    assertThat(result).hasDimensions(columns, rows);
    for (int r = 0; r < rows; r += 37) {
      for (int c = 0; c < columns; c += 41) {
        assertThat(result[c][r]).isEqualTo(r * columns + c);
      }
    }
  }
}

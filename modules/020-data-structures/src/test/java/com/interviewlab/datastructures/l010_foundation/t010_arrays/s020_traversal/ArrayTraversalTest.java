package com.interviewlab.datastructures.l010_foundation.t010_arrays.s020_traversal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Quick verification tests for {@code DS-ARRAY-002}: chosen examples, partitions, boundaries, and
 * failure contracts. Exhaustive and sampled tests are in {@code ArrayTraversalFullTest}, and
 * large-input tests are in {@code ArrayTraversalStressTest}.
 */
@Tag("exercise")
class ArrayTraversalTest {

  private static final int MAX = Integer.MAX_VALUE;
  private static final int MIN = Integer.MIN_VALUE;

  // ---- prefixSums --------------------------------------------------------------------------

  @Test
  void prefixSumsAccumulateLeftToRight() {
    assertThat(ArrayTraversal.prefixSums(new int[] {1, 2, 3})).containsExactly(1, 3, 6);
    assertThat(ArrayTraversal.prefixSums(new int[] {5, 5, 5, 5})).containsExactly(5, 10, 15, 20);
  }

  @Test
  void prefixSumsIncludeTheCurrentElement() {
    assertThat(ArrayTraversal.prefixSums(new int[] {4})).containsExactly(4);
    assertThat(ArrayTraversal.prefixSums(new int[] {4, 6})).containsExactly(4, 10);
  }

  @Test
  void prefixSumsHandleNegativeValuesAndZeros() {
    assertThat(ArrayTraversal.prefixSums(new int[] {2, -2, 5})).containsExactly(2, 0, 5);
    assertThat(ArrayTraversal.prefixSums(new int[] {0, 0, 0})).containsExactly(0, 0, 0);
    assertThat(ArrayTraversal.prefixSums(new int[] {-1, -2, -3})).containsExactly(-1, -3, -6);
  }

  @Test
  void prefixSumsOfEmptyArrayIsAnEmptyNewArray() {
    int[] empty = new int[0];

    int[] result = ArrayTraversal.prefixSums(empty);

    assertThat(result).isEmpty();
    assertThat(result).isNotSameAs(empty);
  }

  @Test
  void prefixSumsAlwaysReturnsANewArrayAndLeavesTheInputAlone() {
    int[] input = {1, 2, 3};

    int[] result = ArrayTraversal.prefixSums(input);

    assertThat(result).isNotSameAs(input);
    assertThat(input).containsExactly(1, 2, 3);
  }

  @Test
  void prefixSumsAcceptSumsExactlyAtTheIntLimits() {
    assertThat(ArrayTraversal.prefixSums(new int[] {MAX})).containsExactly(MAX);
    assertThat(ArrayTraversal.prefixSums(new int[] {MIN})).containsExactly(MIN);
    assertThat(ArrayTraversal.prefixSums(new int[] {MAX - 1, 1})).containsExactly(MAX - 1, MAX);
    assertThat(ArrayTraversal.prefixSums(new int[] {MIN + 1, -1})).containsExactly(MIN + 1, MIN);
    assertThat(ArrayTraversal.prefixSums(new int[] {MAX, -1, 1})).containsExactly(MAX, MAX - 1, MAX);
  }

  @Test
  void prefixSumsThrowWhenAnyPrefixDoesNotFitInInt() {
    assertThatThrownBy(() -> ArrayTraversal.prefixSums(new int[] {MAX, 1})).isInstanceOf(ArithmeticException.class);
    assertThatThrownBy(() -> ArrayTraversal.prefixSums(new int[] {MIN, -1})).isInstanceOf(ArithmeticException.class);
    assertThatThrownBy(() -> ArrayTraversal.prefixSums(new int[] {1, 2, MAX})).isInstanceOf(ArithmeticException.class);
    assertThatThrownBy(() -> ArrayTraversal.prefixSums(new int[] {MAX, 1, -1})).isInstanceOf(ArithmeticException.class);
    assertThatThrownBy(() -> ArrayTraversal.prefixSums(new int[] {-5, MIN})).isInstanceOf(ArithmeticException.class);
  }

  @Test
  void prefixSumsLeaveTheInputUnchangedWhenTheyThrow() {
    int[] input = {MAX, 1, 5};

    assertThatThrownBy(() -> ArrayTraversal.prefixSums(input)).isInstanceOf(ArithmeticException.class);

    assertThat(input).containsExactly(MAX, 1, 5);
  }

  @Test
  void prefixSumsRejectNull() {
    assertThatThrownBy(() -> ArrayTraversal.prefixSums(null)).isInstanceOf(NullPointerException.class);
  }

  // ---- transpose ---------------------------------------------------------------------------

  @Test
  void transposeSwapsRowsAndColumnsForWideAndTallMatrices() {
    assertThat(ArrayTraversal.transpose(new int[][] {{1, 2, 3}, {4, 5, 6}}))
        .isDeepEqualTo(new int[][] {{1, 4}, {2, 5}, {3, 6}});
    assertThat(ArrayTraversal.transpose(new int[][] {{1, 2}, {3, 4}, {5, 6}}))
        .isDeepEqualTo(new int[][] {{1, 3, 5}, {2, 4, 6}});
  }

  @Test
  void transposeHandlesSquareRowAndColumnMatrices() {
    assertThat(ArrayTraversal.transpose(new int[][] {{1, 2}, {3, 4}})).isDeepEqualTo(new int[][] {{1, 3}, {2, 4}});
    assertThat(ArrayTraversal.transpose(new int[][] {{1, 2, 3}})).isDeepEqualTo(new int[][] {{1}, {2}, {3}});
    assertThat(ArrayTraversal.transpose(new int[][] {{1}, {2}, {3}})).isDeepEqualTo(new int[][] {{1, 2, 3}});
    assertThat(ArrayTraversal.transpose(new int[][] {{9}})).isDeepEqualTo(new int[][] {{9}});
  }

  @Test
  void transposeTwiceRestoresANonEmptyMatrix() {
    int[][] matrix = {{1, 2, 3}, {4, 5, 6}};

    assertThat(ArrayTraversal.transpose(ArrayTraversal.transpose(matrix))).isDeepEqualTo(matrix);
  }

  @Test
  void transposeOfEmptyMatrixOrMatrixWithNoColumnsIsAnEmptyArray() {
    assertHasNoRows(ArrayTraversal.transpose(new int[0][]));
    assertHasNoRows(ArrayTraversal.transpose(new int[][] {{}}));
    assertHasNoRows(ArrayTraversal.transpose(new int[][] {{}, {}}));
    assertHasNoRows(ArrayTraversal.transpose(new int[][] {{}, {}, {}}));
  }

  /**
   * AssertJ's {@code isEmpty()} also accepts a 2D array whose rows are all empty, such as {@code
   * new int[3][0]}, so "an empty array" is checked as "no rows at all".
   */
  private static void assertHasNoRows(int[][] result) {
    assertThat(result).isNotNull();
    assertThat(result.length).as("number of rows of %s", java.util.Arrays.deepToString(result)).isZero();
  }

  @Test
  void transposeDoesNotModifyTheInputOrShareRowsWithIt() {
    int[][] matrix = {{1, 2}, {3, 4}};

    int[][] result = ArrayTraversal.transpose(matrix);
    result[0][0] = 99;

    assertThat(matrix).isDeepEqualTo(new int[][] {{1, 2}, {3, 4}});
  }

  @Test
  void transposeNeverReturnsTheInputOrReusesAnInputRowEvenWhenTheShapeAllowsIt() {
    // A 1x1 matrix and a symmetric square matrix are their own transpose in value, which makes
    // returning the input (or one of its rows) tempting. The result must still be independent.
    int[][][] shapes = {{{7}}, {{1, 2}, {2, 1}}, {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}}};
    for (int[][] matrix : shapes) {
      int[][] snapshot = java.util.Arrays.stream(matrix).map(int[]::clone).toArray(int[][]::new);

      int[][] result = ArrayTraversal.transpose(matrix);

      assertThat(result).isNotSameAs(matrix);
      for (int[] resultRow : result) {
        for (int[] inputRow : matrix) {
          assertThat(resultRow).isNotSameAs(inputRow);
        }
      }
      result[0][0] = 99;
      assertThat(matrix).isDeepEqualTo(snapshot);
    }
  }

  @Test
  void transposeReportsTheFirstRowWhoseLengthDiffersFromRowZero() {
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {{1, 2}, {3}}))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("matrix is not rectangular: row 1 has length 1, expected 2");
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {{1}, {2, 3}}))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("matrix is not rectangular: row 1 has length 2, expected 1");
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {{1, 2}, {3, 4}, {5}}))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("matrix is not rectangular: row 2 has length 1, expected 2");
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {{1, 2}, {3, 4}, {5, 6}, {7, 8, 9}}))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("matrix is not rectangular: row 3 has length 3, expected 2");
    // several rows differ from row 0: the first of them is the one reported, not the last
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {{1, 2}, {3}, {4, 5, 6}, {7}}))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("matrix is not rectangular: row 1 has length 1, expected 2");
  }

  @Test
  void transposeRejectsAZeroLengthRowAmongNonEmptyRows() {
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {{1, 2}, {}}))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("matrix is not rectangular: row 1 has length 0, expected 2");
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {{}, {1}}))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("matrix is not rectangular: row 1 has length 1, expected 0");
  }

  @Test
  void transposeRejectsNullMatrixAndNullRows() {
    assertThatThrownBy(() -> ArrayTraversal.transpose(null)).isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {{1, 2}, null})).isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {null, {1, 2}})).isInstanceOf(NullPointerException.class);
  }

  @Test
  void transposeChecksNullRowsBeforeShape() {
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {{1, 2}, {3}, null}))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void transposeLeavesTheInputUnchangedWhenItThrows() {
    int[][] matrix = {{1, 2}, {3}};

    assertThatThrownBy(() -> ArrayTraversal.transpose(matrix)).isInstanceOf(IllegalArgumentException.class);

    assertThat(matrix).isDeepEqualTo(new int[][] {{1, 2}, {3}});
  }
}

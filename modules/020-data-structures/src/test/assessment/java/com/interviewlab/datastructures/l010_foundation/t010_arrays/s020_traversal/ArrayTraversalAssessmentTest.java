package com.interviewlab.datastructures.l010_foundation.t010_arrays.s020_traversal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The unaided assessment of {@code DS-ARRAY-002}, written the way an interviewer would check it
 * from the contract in the Javadoc of {@link ArrayTraversal}: small scenarios with their own
 * inputs, none taken from the published exercise tests. It is tagged {@code assessment} only, so it
 * runs in the {@code assessment} profile (and through {@code lab assess}), never in a learning
 * tier. Inputs are snapshotted before every call, because "does not modify its input" is part of
 * the contract, and the matrix checks encode each cell's position in its value so that a swapped
 * or shifted index shows up as a wrong number.
 *
 * <p>The few random checks use a fixed seed ({@value #SEED}) and name the seed and the trial in
 * their failure message.
 */
@Tag("assessment")
class ArrayTraversalAssessmentTest {

  private static final long SEED = 20261230L;
  private static final int MAX = Integer.MAX_VALUE;
  private static final int MIN = Integer.MIN_VALUE;

  private static int[][] copyOf(int[][] matrix) {
    return Arrays.stream(matrix).map(row -> row == null ? null : row.clone()).toArray(int[][]::new);
  }

  /** A rows x columns matrix whose cell (r, c) holds 100 * r + c, so every cell names its own position. */
  private static int[][] positioned(int rows, int columns) {
    int[][] matrix = new int[rows][columns];
    for (int r = 0; r < rows; r++) {
      for (int c = 0; c < columns; c++) {
        matrix[r][c] = 100 * r + c;
      }
    }
    return matrix;
  }

  // ---- prefixSums ----------------------------------------------------------------------------

  @Test
  void aRunningBalanceIsTheSumOfEveryTransactionUpToAndIncludingTheCurrentOne() {
    int[] transactions = {100, -30, -80, 50};
    int[] before = transactions.clone();

    int[] balances = ArrayTraversal.prefixSums(transactions);

    assertThat(balances).containsExactly(100, 70, -10, 40);
    assertThat(transactions).containsExactly(before);
  }

  @Test
  void powersOfTwoRevealThatEveryPrefixIncludesTheCurrentElementAndNothingAfterIt() {
    int[] powers = {1, 2, 4, 8, 16, 32, 64};

    int[] result = ArrayTraversal.prefixSums(powers);

    for (int i = 0; i < powers.length; i++) {
      assertThat(result[i]).as("prefix at %d", i).isEqualTo((1 << (i + 1)) - 1);
    }
    assertThat(result).hasSameSizeAs(powers);
  }

  @Test
  void aSingleElementIsItsOwnPrefixAndAnEmptyArrayHasNoPrefixes() {
    int[] single = {-7};
    int[] empty = {};

    int[] singleResult = ArrayTraversal.prefixSums(single);
    int[] emptyResult = ArrayTraversal.prefixSums(empty);

    assertThat(singleResult).containsExactly(-7);
    assertThat(singleResult).isNotSameAs(single);
    assertThat(emptyResult).isEmpty();
    assertThat(emptyResult).isNotSameAs(empty);
  }

  @Test
  void theResultIsANewArrayThatCanBeChangedWithoutAffectingTheInput() {
    int[] input = {3, 3, 3};

    int[] result = ArrayTraversal.prefixSums(input);
    result[0] = 99;

    assertThat(input).containsExactly(3, 3, 3);
    assertThat(result).isNotSameAs(input);
    assertThat(ArrayTraversal.prefixSums(input)).containsExactly(3, 6, 9);
  }

  @Test
  void prefixesMayReachTheLimitsOfIntButNotGoBeyondThem() {
    assertThat(ArrayTraversal.prefixSums(new int[] {MAX - 3, 3})).containsExactly(MAX - 3, MAX);
    assertThat(ArrayTraversal.prefixSums(new int[] {MIN + 3, -3})).containsExactly(MIN + 3, MIN);
    assertThat(ArrayTraversal.prefixSums(new int[] {0, MAX, 0, 0})).containsExactly(0, MAX, MAX, MAX);
    assertThatThrownBy(() -> ArrayTraversal.prefixSums(new int[] {MAX - 3, 4})).isInstanceOf(ArithmeticException.class);
    assertThatThrownBy(() -> ArrayTraversal.prefixSums(new int[] {MIN + 3, -4})).isInstanceOf(ArithmeticException.class);
  }

  @Test
  void aPrefixThatLeavesIntFailsTheCallEvenIfLaterElementsBringTheTotalBack() {
    // Unlike a single range sum, every prefix is an output, so an out-of-range prefix cannot be repaired.
    assertThatThrownBy(() -> ArrayTraversal.prefixSums(new int[] {MAX, 1, -1})).isInstanceOf(ArithmeticException.class);
    assertThatThrownBy(() -> ArrayTraversal.prefixSums(new int[] {MIN, -1, 1})).isInstanceOf(ArithmeticException.class);
    assertThatThrownBy(() -> ArrayTraversal.prefixSums(new int[] {1_000_000_000, 1_500_000_000, -2_000_000_000}))
        .isInstanceOf(ArithmeticException.class);
  }

  @Test
  void anOverflowIsReportedWhereverInTheArrayItHappens() {
    for (int length = 2; length <= 8; length++) {
      for (int position = 1; position < length; position++) {
        int[] values = new int[length];
        values[0] = MAX;
        values[position] = 1;
        int[] before = values.clone();

        assertThatThrownBy(() -> ArrayTraversal.prefixSums(values))
            .as("overflow at position %d of %d", position, length)
            .isInstanceOf(ArithmeticException.class);
        assertThat(values).as("input unchanged after the failure").containsExactly(before);

        values[position] = 0;
        assertThat(ArrayTraversal.prefixSums(values)).as("no overflow with a zero at %d of %d", position, length).containsOnly(MAX).hasSize(length);
      }
    }
  }

  @Test
  void prefixSumsRejectNull() {
    assertThatThrownBy(() -> ArrayTraversal.prefixSums(null)).isInstanceOf(NullPointerException.class);
  }

  @Test
  void differencesOfNeighbouringPrefixesGiveBackTheInputAndTheLastPrefixIsTheTotal() {
    Random random = new Random(SEED);
    for (int trial = 0; trial < 200; trial++) {
      int length = 1 + random.nextInt(40);
      int[] values = new int[length];
      long total = 0;
      for (int i = 0; i < length; i++) {
        values[i] = random.nextInt(2001) - 1000;
        total += values[i];
      }
      int[] before = values.clone();

      int[] prefixes = ArrayTraversal.prefixSums(values);

      String context = "seed=" + SEED + " trial=" + trial + " length=" + length;
      assertThat(prefixes).as(context).hasSize(length);
      assertThat(prefixes[0]).as(context + " first").isEqualTo(before[0]);
      for (int i = 1; i < length; i++) {
        assertThat(prefixes[i] - prefixes[i - 1]).as(context + " difference at " + i).isEqualTo(before[i]);
      }
      assertThat((long) prefixes[length - 1]).as(context + " total").isEqualTo(total);
      assertThat(values).as(context + " input unchanged").containsExactly(before);
    }
  }

  @Test
  void aRangeSumCanBeReadOffThePrefixes() {
    // The classic use of prefix sums: sum(from, to) = prefix[to - 1] - prefix[from - 1].
    Random random = new Random(SEED + 1);
    for (int trial = 0; trial < 100; trial++) {
      int length = 1 + random.nextInt(25);
      int[] values = new int[length];
      for (int i = 0; i < length; i++) {
        values[i] = random.nextInt(201) - 100;
      }
      int[] prefixes = ArrayTraversal.prefixSums(values);
      int from = random.nextInt(length);
      int to = from + 1 + random.nextInt(length - from);
      int direct = 0;
      for (int i = from; i < to; i++) {
        direct += values[i];
      }

      int fromPrefixes = prefixes[to - 1] - (from == 0 ? 0 : prefixes[from - 1]);

      assertThat(fromPrefixes).as("seed=%d trial=%d range=[%d, %d)", SEED + 1, trial, from, to).isEqualTo(direct);
    }
  }

  // ---- transpose -----------------------------------------------------------------------------

  @Test
  void everyCellMovesFromRowAndColumnToColumnAndRowForWideTallAndSquareShapes() {
    int[][] shapes = {{2, 3}, {3, 2}, {1, 4}, {4, 1}, {5, 3}, {3, 3}, {1, 1}, {6, 7}};
    for (int[] shape : shapes) {
      int rows = shape[0];
      int columns = shape[1];
      int[][] matrix = positioned(rows, columns);
      int[][] before = copyOf(matrix);

      int[][] result = ArrayTraversal.transpose(matrix);

      assertThat(result.length).as("%d x %d: number of rows", rows, columns).isEqualTo(columns);
      for (int c = 0; c < columns; c++) {
        assertThat(result[c]).as("%d x %d: length of row %d", rows, columns, c).hasSize(rows);
        for (int r = 0; r < rows; r++) {
          assertThat(result[c][r]).as("%d x %d: cell [%d][%d]", rows, columns, c, r).isEqualTo(100 * r + c);
        }
      }
      assertThat(matrix).as("%d x %d: input unchanged", rows, columns).isDeepEqualTo(before);
    }
  }

  @Test
  void transposingTwiceGivesAnEqualMatrixMadeOfNewArrays() {
    int[][] matrix = positioned(4, 3);

    int[][] twice = ArrayTraversal.transpose(ArrayTraversal.transpose(matrix));

    assertThat(twice).isDeepEqualTo(matrix);
    assertThat(twice).isNotSameAs(matrix);
    for (int r = 0; r < matrix.length; r++) {
      assertThat(twice[r]).as("row %d", r).isNotSameAs(matrix[r]);
    }
  }

  @Test
  void aMatrixWithNoRowsOrWithRowsButNoColumnsTransposesToAnEmptyArray() {
    // "An empty array" means no rows at all: AssertJ's isEmpty() also accepts rows that are all empty,
    // so the length is checked itself.
    int[][][] matrices = {new int[0][], new int[0][5], new int[4][0], {{}}, {{}, {}}};
    for (int[][] matrix : matrices) {
      int rows = matrix.length;
      int[][] result = ArrayTraversal.transpose(matrix);

      assertThat(result.length).as("rows of the transpose of a matrix with %d empty or missing rows", rows).isZero();
      assertThat(result).isNotSameAs(matrix);
    }
  }

  @Test
  void theResultSharesNoRowWithTheInputOrWithItself() {
    // 1 x 1 and symmetric matrices are tempting to return as they are.
    int[][][] matrices = {{{5}}, {{1, 2, 3}, {2, 4, 5}, {3, 5, 6}}, positioned(2, 2)};
    for (int[][] matrix : matrices) {
      int[][] before = copyOf(matrix);

      int[][] result = ArrayTraversal.transpose(matrix);

      assertThat(result).isNotSameAs(matrix);
      for (int i = 0; i < result.length; i++) {
        for (int[] inputRow : matrix) {
          assertThat(result[i]).isNotSameAs(inputRow);
        }
        for (int j = i + 1; j < result.length; j++) {
          assertThat(result[i]).isNotSameAs(result[j]);
        }
        Arrays.fill(result[i], -1);
      }
      assertThat(matrix).as("writing to the result must not change the input").isDeepEqualTo(before);
    }
  }

  @Test
  void aJaggedMatrixIsRejectedAndTheFirstRowThatDiffersFromRowZeroIsNamed() {
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {{1, 2}, {3, 4}, {5, 6, 7}, {8}}))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("matrix is not rectangular: row 2 has length 3, expected 2");
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {{1}, {2, 3}, {4, 5, 6}}))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("matrix is not rectangular: row 1 has length 2, expected 1");
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {{}, {1}}))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("matrix is not rectangular: row 1 has length 1, expected 0");
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {{1, 2, 3}, {4, 5, 6}, {7, 8, 9}, {}}))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("matrix is not rectangular: row 3 has length 0, expected 3");
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {{1, 2}, {3, 4}, {5, 6}, {7, 8}, {9}}))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("matrix is not rectangular: row 4 has length 1, expected 2");
  }

  @Test
  void aRejectedMatrixIsLeftExactlyAsItWas() {
    int[][] jagged = {{1, 2, 3}, {4, 5}, {6}};
    int[][] before = copyOf(jagged);

    assertThatThrownBy(() -> ArrayTraversal.transpose(jagged)).isInstanceOf(IllegalArgumentException.class);

    assertThat(jagged).isDeepEqualTo(before);
  }

  @Test
  void aNullMatrixOrANullRowIsRejectedBeforeTheShapeIsLookedAt() {
    assertThatThrownBy(() -> ArrayTraversal.transpose(null)).isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {null})).isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {{1, 2}, null, {3}})).isInstanceOf(NullPointerException.class);
    // jagged AND null: the null is what is reported, although row 1 already has the wrong length
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {{1, 2, 3}, {4}, {5, 6, 7}, null}))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {{1, 2}, {3}, {4, 5, 6}, {7}, null}))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void rowSumsOfTheTransposeAreTheColumnSumsOfTheOriginalForRandomShapes() {
    Random random = new Random(SEED + 2);
    for (int trial = 0; trial < 100; trial++) {
      int rows = 1 + random.nextInt(12);
      int columns = 1 + random.nextInt(12);
      int[][] matrix = new int[rows][columns];
      for (int[] row : matrix) {
        for (int c = 0; c < columns; c++) {
          row[c] = random.nextInt(2001) - 1000;
        }
      }
      int[][] before = copyOf(matrix);

      int[][] result = ArrayTraversal.transpose(matrix);

      String context = "seed=" + (SEED + 2) + " trial=" + trial + " " + rows + " x " + columns;
      assertThat(result).as(context).hasDimensions(columns, rows);
      for (int c = 0; c < columns; c++) {
        long columnSum = 0;
        for (int r = 0; r < rows; r++) {
          columnSum += before[r][c];
        }
        assertThat(Arrays.stream(result[c]).asLongStream().sum()).as(context + " column " + c).isEqualTo(columnSum);
      }
      assertThat(matrix).as(context + " input unchanged").isDeepEqualTo(before);
    }
  }

  @Test
  void aMatrixIsSymmetricExactlyWhenItEqualsItsTranspose() {
    int[][] symmetric = {{1, 7, 3}, {7, 2, 9}, {3, 9, 4}};
    int[][] almost = {{1, 7, 3}, {7, 2, 9}, {3, 8, 4}};

    assertThat(ArrayTraversal.transpose(symmetric)).isDeepEqualTo(symmetric);
    assertThat(Arrays.deepEquals(ArrayTraversal.transpose(almost), almost)).isFalse();
    assertThat(ArrayTraversal.transpose(almost)).isDeepEqualTo(new int[][] {{1, 7, 3}, {7, 2, 8}, {3, 9, 4}});
  }
}

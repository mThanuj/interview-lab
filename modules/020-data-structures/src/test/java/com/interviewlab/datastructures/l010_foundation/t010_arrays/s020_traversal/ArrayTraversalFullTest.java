package com.interviewlab.datastructures.l010_foundation.t010_arrays.s020_traversal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.Random;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Full verification tests for {@code DS-ARRAY-002}.
 *
 * <p><b>Exhaustive</b> (every input in the stated bounds is checked, none sampled):
 *
 * <ul>
 *   <li>{@code prefixSums}: every array of length 0 to {@value #PREFIX_MAX_LENGTH} over {@code
 *       {MIN, -1, 0, 1, MAX}} (3,906 arrays).
 *   <li>{@code transpose}, rectangular: every matrix with 0 to {@value #SHAPE_MAX} rows and 0 to
 *       {@value #SHAPE_MAX} columns over {@code {-1, 0, 1}}.
 *   <li>{@code transpose}, jagged: every vector of 1 to 4 row lengths drawn from 0 to 3.
 * </ul>
 *
 * <p><b>Sampled</b> (fixed seed {@value #SEED}): larger random arrays and matrices.
 *
 * <p>Oracles use {@link BigInteger} for sums and index arithmetic through streams for the
 * transpose, so they do not share logic with a loop-based solution.
 */
@Tag("exercise")
@Tag("full")
class ArrayTraversalFullTest {

  static final int PREFIX_MAX_LENGTH = 5;
  static final int SHAPE_MAX = 3;
  static final long SEED = 20261228L;
  private static final int[] WIDE = {Integer.MIN_VALUE, -1, 0, 1, Integer.MAX_VALUE};
  private static final int[] SMALL = {-1, 0, 1};

  private static void forEveryArray(int[] alphabet, int length, Consumer<int[]> action) {
    int[] indexes = new int[length];
    while (true) {
      int[] values = new int[length];
      for (int i = 0; i < length; i++) {
        values[i] = alphabet[indexes[i]];
      }
      action.accept(values);
      int position = length - 1;
      while (position >= 0 && ++indexes[position] == alphabet.length) {
        indexes[position] = 0;
        position--;
      }
      if (position < 0) {
        return;
      }
    }
  }

  /** The prefix sums, or null if any prefix does not fit in an int. */
  static int[] oraclePrefixSums(int[] values) {
    int[] result = new int[values.length];
    BigInteger running = BigInteger.ZERO;
    for (int i = 0; i < values.length; i++) {
      running = running.add(BigInteger.valueOf(values[i]));
      if (running.bitLength() > 31) {
        return null;
      }
      result[i] = running.intValueExact();
    }
    return result;
  }

  static int[][] oracleTranspose(int[][] matrix) {
    int rows = matrix.length;
    int columns = rows == 0 ? 0 : matrix[0].length;
    if (columns == 0) {
      return new int[0][];
    }
    return IntStream.range(0, columns)
        .mapToObj(c -> IntStream.range(0, rows).map(r -> matrix[r][c]).toArray())
        .toArray(int[][]::new);
  }

  private static void checkPrefixSums(int[] values, String context) {
    int[] before = values.clone();
    int[] expected = oraclePrefixSums(values);
    String message = context + " prefixSums(" + Arrays.toString(values) + ")";
    if (expected == null) {
      try {
        ArrayTraversal.prefixSums(values);
        fail(message + " should have thrown ArithmeticException");
      } catch (ArithmeticException expectedException) {
        // expected: some prefix does not fit in an int
      }
    } else {
      int[] actual = ArrayTraversal.prefixSums(values);
      assertThat(actual).as(message).containsExactly(expected);
      assertThat(actual).isNotSameAs(values);
    }
    assertThat(values).as("input unchanged after " + message).containsExactly(before);
  }

  // ---- exhaustive tests ----------------------------------------------------------------------

  @Test
  void prefixSumsMatchTheOracleForEveryArray() {
    for (int length = 0; length <= PREFIX_MAX_LENGTH; length++) {
      forEveryArray(WIDE, length, values -> checkPrefixSums(values, "exhaustive"));
    }
  }

  @Test
  void prefixSumsSatisfyTheDifferenceProperty() {
    // Property: for every array whose prefixes fit, prefix[i] - prefix[i - 1] == values[i].
    for (int length = 1; length <= PREFIX_MAX_LENGTH; length++) {
      forEveryArray(
          SMALL,
          length,
          values -> {
            int[] prefixes = ArrayTraversal.prefixSums(values);
            assertThat(prefixes[0]).isEqualTo(values[0]);
            for (int i = 1; i < values.length; i++) {
              assertThat(prefixes[i] - prefixes[i - 1]).as("difference at %d in %s", i, Arrays.toString(values)).isEqualTo(values[i]);
            }
          });
    }
  }

  @Test
  void transposeMatchesTheOracleForEveryRectangularMatrix() {
    for (int rows = 0; rows <= SHAPE_MAX; rows++) {
      for (int columns = 0; columns <= SHAPE_MAX; columns++) {
        final int r = rows;
        final int c = columns;
        if (r * c == 0) {
          // No cells to enumerate: a single matrix of this shape.
          int[][] matrix = new int[r][c];
          int[][] copy = Arrays.stream(matrix).map(int[]::clone).toArray(int[][]::new);
          int[][] result = ArrayTraversal.transpose(matrix);
          assertThat(result).as("%dx%d", r, c).isEmpty();
          assertThat(matrix).isDeepEqualTo(copy);
          continue;
        }
        forEveryArray(
            SMALL,
            r * c,
            cells -> {
              int[][] matrix = new int[r][c];
              for (int i = 0; i < r; i++) {
                matrix[i] = Arrays.copyOfRange(cells, i * c, (i + 1) * c);
              }
              int[][] before = Arrays.stream(matrix).map(int[]::clone).toArray(int[][]::new);

              int[][] result = ArrayTraversal.transpose(matrix);

              assertThat(result).as("transpose of %s", Arrays.deepToString(matrix)).isDeepEqualTo(oracleTranspose(matrix));
              assertThat(matrix).as("input unchanged").isDeepEqualTo(before);
              assertThat(ArrayTraversal.transpose(result)).as("transposing twice restores %s", Arrays.deepToString(matrix)).isDeepEqualTo(before);
            });
      }
    }
  }

  @Test
  void transposeRejectsEveryJaggedShapeAndNamesTheFirstDeviatingRow() {
    for (int rows = 1; rows <= 4; rows++) {
      final int rowCount = rows;
      forEveryArray(
          new int[] {0, 1, 2, 3},
          rowCount,
          lengths -> {
            int[][] matrix = new int[rowCount][];
            for (int r = 0; r < rowCount; r++) {
              matrix[r] = new int[lengths[r]];
              Arrays.fill(matrix[r], r + 1);
            }
            int firstDeviation = -1;
            for (int r = 1; r < rowCount; r++) {
              if (lengths[r] != lengths[0]) {
                firstDeviation = r;
                break;
              }
            }
            String context = "row lengths " + Arrays.toString(lengths);
            if (firstDeviation < 0) {
              assertThat(ArrayTraversal.transpose(matrix)).as(context).isDeepEqualTo(oracleTranspose(matrix));
            } else {
              final int deviating = firstDeviation;
              try {
                ArrayTraversal.transpose(matrix);
                fail(context + " should have been rejected");
              } catch (IllegalArgumentException e) {
                assertThat(e)
                    .as(context)
                    .hasMessage("matrix is not rectangular: row %d has length %d, expected %d".formatted(deviating, lengths[deviating], lengths[0]));
              }
            }
          });
    }
  }

  // ---- sampled tests -----------------------------------------------------------------------------

  @Test
  void sampledArraysAgreeWithThePrefixSumOracle() {
    Random random = new Random(SEED);
    for (int trial = 0; trial < 2000; trial++) {
      int length = random.nextInt(201);
      int[] values = new int[length];
      for (int i = 0; i < length; i++) {
        values[i] =
            switch (trial % 4) {
              case 0 -> random.nextInt(21) - 10;
              case 1 -> random.nextInt();
              case 2 -> WIDE[random.nextInt(WIDE.length)];
              default -> 1;
            };
      }
      checkPrefixSums(values, "seed=" + SEED + " trial=" + trial);
    }
  }

  @Test
  void prefixOfAConcatenationStartsWithThePrefixesOfTheFirstPart() {
    // Metamorphic relation: prefixSums(a ++ b) begins with prefixSums(a).
    Random random = new Random(SEED);
    for (int trial = 0; trial < 500; trial++) {
      int[] a = random.ints(random.nextInt(30), -1000, 1000).toArray();
      int[] b = random.ints(random.nextInt(30), -1000, 1000).toArray();
      int[] joined = IntStream.concat(Arrays.stream(a), Arrays.stream(b)).toArray();

      int[] whole = ArrayTraversal.prefixSums(joined);

      assertThat(Arrays.copyOf(whole, a.length)).as("seed=%d trial=%d", SEED, trial).containsExactly(ArrayTraversal.prefixSums(a));
    }
  }

  @Test
  void sampledMatricesAgreeWithTheTransposeOracle() {
    Random random = new Random(SEED);
    for (int trial = 0; trial < 300; trial++) {
      int rows = 1 + random.nextInt(40);
      int columns = 1 + random.nextInt(40);
      int[][] matrix = new int[rows][columns];
      for (int[] row : matrix) {
        for (int c = 0; c < columns; c++) {
          row[c] = random.nextInt();
        }
      }
      assertThat(ArrayTraversal.transpose(matrix)).as("seed=%d trial=%d %dx%d", SEED, trial, rows, columns).isDeepEqualTo(oracleTranspose(matrix));
    }
  }
}

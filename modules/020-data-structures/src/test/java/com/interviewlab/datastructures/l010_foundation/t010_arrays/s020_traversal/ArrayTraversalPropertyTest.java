package com.interviewlab.datastructures.l010_foundation.t010_arrays.s020_traversal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigInteger;
import java.util.Arrays;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.GenerationMode;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.RandomDistribution;
import net.jqwik.api.Tag;
import net.jqwik.api.statistics.Statistics;

/**
 * Property tests for {@code DS-ARRAY-002} (jqwik, ADR-0014). Same rules as {@code
 * ArrayBasicsPropertyTest}: literal tries, seed, and generation mode, jqwik's own {@code @Tag},
 * classified generators with a coverage floor per partition.
 */
@Tag("exercise")
@Tag("full")
class ArrayTraversalPropertyTest {

  private static final int MAX_LENGTH = 30;

  /** Small values, where prefix sums fit, or values spread over the whole int range, where they overflow. */
  @Provide
  Arbitrary<int[]> arrays() {
    Arbitrary<int[]> small = Arbitraries.integers().between(-3, 3).array(int[].class).ofMaxSize(MAX_LENGTH);
    Arbitrary<int[]> wide =
        Arbitraries.integers().withDistribution(RandomDistribution.uniform()).array(int[].class).ofMaxSize(MAX_LENGTH);
    return Arbitraries.oneOf(small, wide);
  }

  /** A rectangular matrix, from its two dimensions and a flat pool of values. */
  @Provide
  Arbitrary<int[][]> rectangularMatrices() {
    return Combinators.combine(
            Arbitraries.integers().between(0, 6),
            Arbitraries.integers().between(0, 6),
            Arbitraries.integers().between(-9, 9).array(int[].class).ofSize(36))
        .as(
            (rows, columns, pool) -> {
              int[][] matrix = new int[rows][columns];
              for (int r = 0; r < rows; r++) {
                for (int c = 0; c < columns; c++) {
                  matrix[r][c] = pool[r * 6 + c];
                }
              }
              return matrix;
            });
  }

  @Property(tries = 1000, seed = "20261229", generation = GenerationMode.RANDOMIZED)
  void prefixSumsAgreeWithABigIntegerOracleAndLeaveTheInputUnchanged(@ForAll("arrays") int[] values) {
    int[] snapshot = values.clone();
    BigInteger running = BigInteger.ZERO;
    boolean overflows = false;
    BigInteger[] exact = new BigInteger[values.length];
    for (int i = 0; i < values.length; i++) {
      running = running.add(BigInteger.valueOf(values[i]));
      exact[i] = running;
      overflows |= running.bitLength() > 31;
    }
    String partition = overflows ? "overflow" : values.length == 0 ? "empty" : "fits";
    Statistics.label("partition").collect(partition);
    Statistics.label("partition")
        .coverage(
            coverage -> {
              coverage.check("overflow").percentage(p -> p >= 10.0);
              coverage.check("empty").percentage(p -> p >= 1.0);
              coverage.check("fits").percentage(p -> p >= 10.0);
            });

    if (overflows) {
      assertThatThrownBy(() -> ArrayTraversal.prefixSums(values)).isInstanceOf(ArithmeticException.class);
    } else {
      int[] result = ArrayTraversal.prefixSums(values);
      assertThat(result).isNotSameAs(values).hasSameSizeAs(values);
      for (int i = 0; i < values.length; i++) {
        assertThat((long) result[i]).isEqualTo(exact[i].longValueExact());
      }
    }
    assertThat(values).as("the input array must not change").containsExactly(snapshot);
  }

  @Property(tries = 1000, seed = "20261229", generation = GenerationMode.RANDOMIZED)
  void transposingARectangularMatrixTwiceRestoresItAndSwapsTheShape(@ForAll("rectangularMatrices") int[][] matrix) {
    int rows = matrix.length;
    int columns = rows == 0 ? 0 : matrix[0].length;
    int[][] snapshot = Arrays.stream(matrix).map(int[]::clone).toArray(int[][]::new);
    Statistics.label("shape").collect(rows == 0 || columns == 0 ? "no-cells" : rows == columns ? "square" : "rectangular");
    Statistics.label("shape")
        .coverage(
            coverage -> {
              coverage.check("no-cells").percentage(p -> p >= 5.0);
              coverage.check("square").percentage(p -> p >= 5.0);
              coverage.check("rectangular").percentage(p -> p >= 30.0);
            });

    int[][] once = ArrayTraversal.transpose(matrix);

    assertThat(matrix).as("the input matrix must not change").isDeepEqualTo(snapshot);
    if (rows == 0 || columns == 0) {
      assertThat(once).isNotNull();
      assertThat(once.length).as("a matrix with no cells transposes to an array with no rows at all").isZero();
      return;
    }
    assertThat(once.length).isEqualTo(columns);
    for (int c = 0; c < columns; c++) {
      assertThat(once[c]).hasSize(rows);
      for (int r = 0; r < rows; r++) {
        assertThat(once[c][r]).isEqualTo(snapshot[r][c]);
      }
    }
    assertThat(ArrayTraversal.transpose(once)).isDeepEqualTo(snapshot);
  }
}

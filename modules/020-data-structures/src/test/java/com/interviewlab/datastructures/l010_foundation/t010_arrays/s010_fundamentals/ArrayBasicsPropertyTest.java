package com.interviewlab.datastructures.l010_foundation.t010_arrays.s010_fundamentals;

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
 * Property tests for {@code DS-ARRAY-001} (jqwik, ADR-0014).
 *
 * <p>Every property here states its trial count and its seed as literals, and generates
 * randomly ({@code RANDOMIZED}), so a run executes exactly that many tries and the same ones every
 * time. The verification tooling reads the literals from this source and holds the Surefire report
 * to them: a property that did not run, ran fewer tries, or was skipped never completes the unit.
 * A failure prints the seed and the minimised counterexample.
 *
 * <p>The tags are jqwik's own {@code net.jqwik.api.Tag}: jqwik ignores JUnit's {@code
 * org.junit.jupiter.api.Tag}, so that one would silently leave a property untagged.
 *
 * <p>Generators are classified: each property records which partition a generated case falls in and
 * fails if a partition is covered too rarely, so a property cannot pass while only exercising the
 * easy partition.
 */
@Tag("exercise")
@Tag("full")
class ArrayBasicsPropertyTest {

  private static final int MAX_LENGTH = 40;

  /**
   * Arrays of small values, where exact sums fit, or of values spread uniformly over the whole int
   * range, where sums overflow. The choice is made once per array, not per element: jqwik shrinks
   * a choice between many arbitraries inside an array extremely slowly, and a failing property must
   * shrink in seconds.
   */
  @Provide
  Arbitrary<int[]> arrays() {
    Arbitrary<int[]> small = Arbitraries.integers().between(-3, 3).array(int[].class).ofMaxSize(MAX_LENGTH);
    Arbitrary<int[]> wide =
        Arbitraries.integers().withDistribution(RandomDistribution.uniform()).array(int[].class).ofMaxSize(MAX_LENGTH);
    return Arbitraries.oneOf(small, wide);
  }

  /** An array with a (from, to) pair that is valid or invalid, so both partitions are generated. */
  record RangeCase(int[] values, int from, int to) {
    @Override
    public String toString() {
      return "values=" + Arrays.toString(values) + ", from=" + from + ", to=" + to;
    }
  }

  /**
   * Built with {@code combine}, not {@code flatMap}, so a failing case shrinks well: the array, the
   * two positions, and the mode shrink independently. Modes 0 to 3 give a valid range; 4, 5, and 6
   * give an invalid one (from below zero, to past the end, from after to).
   */
  @Provide
  Arbitrary<RangeCase> rangeCases() {
    return Combinators.combine(
            arrays(),
            Arbitraries.integers().between(0, MAX_LENGTH),
            Arbitraries.integers().between(0, MAX_LENGTH),
            Arbitraries.integers().between(0, 6))
        .as(ArrayBasicsPropertyTest::rangeCase);
  }

  static RangeCase rangeCase(int[] values, int a, int b, int mode) {
    int length = values.length;
    int low = Math.min(Math.min(a, b), length);
    int high = Math.min(Math.max(a, b), length);
    return switch (mode) {
      case 4 -> new RangeCase(values, -1 - a % 3, high);
      case 5 -> new RangeCase(values, low, length + 1 + b % 3);
      case 6 -> new RangeCase(values, high + 1, low);
      default -> new RangeCase(values, low, high);
    };
  }

  @Property(tries = 1000, seed = "20261229", generation = GenerationMode.RANDOMIZED)
  void sumRangeAgreesWithABigIntegerOracleOnRandomRanges(@ForAll("rangeCases") RangeCase c) {
    int[] values = c.values();
    int[] snapshot = values.clone();
    int length = values.length;
    boolean valid = 0 <= c.from() && c.from() <= c.to() && c.to() <= length;
    BigInteger exact = BigInteger.ZERO;
    if (valid) {
      for (int i = c.from(); i < c.to(); i++) {
        exact = exact.add(BigInteger.valueOf(values[i]));
      }
    }
    String partition = !valid ? "invalid-bounds" : exact.bitLength() > 31 ? "overflow" : c.from() == c.to() ? "empty-range" : "sum-fits";
    Statistics.label("partition").collect(partition);
    Statistics.label("partition")
        .coverage(
            coverage -> {
              coverage.check("invalid-bounds").percentage(p -> p >= 10.0);
              coverage.check("overflow").percentage(p -> p >= 3.0);
              coverage.check("empty-range").percentage(p -> p >= 5.0);
              coverage.check("sum-fits").percentage(p -> p >= 10.0);
            });

    if (!valid) {
      assertThatThrownBy(() -> ArrayBasics.sumRange(values, c.from(), c.to()))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessage("invalid range: from=%d, to=%d, length=%d", c.from(), c.to(), length);
    } else if (exact.bitLength() > 31) {
      assertThatThrownBy(() -> ArrayBasics.sumRange(values, c.from(), c.to())).isInstanceOf(ArithmeticException.class);
    } else {
      assertThat(ArrayBasics.sumRange(values, c.from(), c.to())).isEqualTo(exact.intValueExact());
    }
    assertThat(values).as("the input array must not change").containsExactly(snapshot);
  }

  @Property(tries = 1000, seed = "20261229", generation = GenerationMode.RANDOMIZED)
  void reversingTwiceRestoresTheArrayAndNeverTouchesTheInput(@ForAll("arrays") int[] values) {
    int[] snapshot = values.clone();
    int[] once = ArrayBasics.reversedCopy(values);
    Statistics.label("length").collect(values.length == 0 ? "empty" : values.length == 1 ? "single" : "several");
    Statistics.label("length")
        .coverage(
            coverage -> {
              coverage.check("empty").percentage(p -> p >= 1.0);
              coverage.check("single").percentage(p -> p >= 1.0);
              coverage.check("several").percentage(p -> p >= 50.0);
            });

    assertThat(values).as("the input array must not change").containsExactly(snapshot);
    assertThat(once).isNotSameAs(values).hasSameSizeAs(values);
    assertThat(ArrayBasics.reversedCopy(once)).containsExactly(snapshot);
    for (int i = 0; i < values.length; i++) {
      assertThat(once[i]).isEqualTo(snapshot[values.length - 1 - i]);
    }
  }

  @Property(tries = 1000, seed = "20261229", generation = GenerationMode.RANDOMIZED)
  void indexOfFirstNegativeIsTheFirstNegativeAndNothingBeforeItIsNegative(@ForAll("arrays") int[] values) {
    int[] snapshot = values.clone();
    int index = ArrayBasics.indexOfFirstNegative(values);
    boolean any = Arrays.stream(snapshot).anyMatch(v -> v < 0);
    Statistics.label("negative").collect(any ? "has-negative" : "none");
    Statistics.label("negative")
        .coverage(
            coverage -> {
              coverage.check("has-negative").percentage(p -> p >= 30.0);
              coverage.check("none").percentage(p -> p >= 1.0);
            });

    assertThat(values).as("the input array must not change").containsExactly(snapshot);
    if (!any) {
      assertThat(index).isEqualTo(-1);
    } else {
      assertThat(index).isBetween(0, snapshot.length - 1);
      assertThat(snapshot[index]).isNegative();
      for (int i = 0; i < index; i++) {
        assertThat(snapshot[i]).as("element before the reported index %d", index).isGreaterThanOrEqualTo(0);
      }
    }
  }
}

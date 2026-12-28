package com.interviewlab.datastructures.l010_foundation.t010_arrays.s010_fundamentals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Full verification tests for {@code DS-ARRAY-001}.
 *
 * <p><b>Exhaustive</b> (every input in the stated bounds is checked, none sampled): every array of
 * length 0 to {@value #EXHAUSTIVE_MAX_LENGTH} over the alphabet {@code {MIN, -1, 0, 1, MAX}}, which
 * is 3,906 arrays, with every valid {@code (from, to)} pair and every {@code (from, to)} pair in
 * {@code [-2, length + 2]}.
 *
 * <p><b>Sampled</b> (random inputs, fixed seed {@value #SEED}): arrays up to length 200 drawn from
 * several value distributions. Sampled coverage is not exhaustive and is reported as sampled.
 *
 * <p>The oracles are deliberately written differently from any sensible solution: {@link
 * BigInteger} for sums, a stream for the first negative, and {@link Collections#reverse} for
 * reversal.
 */
@Tag("exercise")
@Tag("full")
class ArrayBasicsFullTest {

  static final int EXHAUSTIVE_MAX_LENGTH = 5;
  static final long SEED = 20261228L;
  private static final int[] ALPHABET = {Integer.MIN_VALUE, -1, 0, 1, Integer.MAX_VALUE};

  /** Calls {@code action} with every array over the alphabet, lengths 0 to the maximum. */
  private static void forEveryArray(java.util.function.Consumer<int[]> action) {
    for (int length = 0; length <= EXHAUSTIVE_MAX_LENGTH; length++) {
      int[] indexes = new int[length];
      while (true) {
        int[] values = new int[length];
        for (int i = 0; i < length; i++) {
          values[i] = ALPHABET[indexes[i]];
        }
        action.accept(values);
        int position = length - 1;
        while (position >= 0 && ++indexes[position] == ALPHABET.length) {
          indexes[position] = 0;
          position--;
        }
        if (position < 0) {
          break;
        }
      }
    }
  }

  // ---- oracles -----------------------------------------------------------------------------

  /** The exact sum, or null if it does not fit in an int. */
  static Integer oracleSum(int[] values, int from, int to) {
    BigInteger sum = BigInteger.ZERO;
    for (int i = from; i < to; i++) {
      sum = sum.add(BigInteger.valueOf(values[i]));
    }
    return sum.bitLength() <= 31 ? Integer.valueOf(sum.intValueExact()) : null;
  }

  static int oracleFirstNegative(int[] values) {
    return IntStream.range(0, values.length).filter(i -> values[i] < 0).findFirst().orElse(-1);
  }

  static int[] oracleReverse(int[] values) {
    List<Integer> boxed = new ArrayList<>();
    for (int value : values) {
      boxed.add(value);
    }
    Collections.reverse(boxed);
    return boxed.stream().mapToInt(Integer::intValue).toArray();
  }

  private static String describe(int[] values) {
    return Arrays.toString(values);
  }

  // ---- checks ------------------------------------------------------------------------------

  private static void checkSumRange(int[] values, int from, int to) {
    int[] before = values.clone();
    boolean valid = from >= 0 && to <= before.length && from <= to;
    String context = "sumRange(" + describe(before) + ", " + from + ", " + to + ")";

    if (!valid) {
      try {
        ArrayBasics.sumRange(values, from, to);
        fail(context + " should have thrown IllegalArgumentException");
      } catch (IllegalArgumentException e) {
        assertThat(e).as(context).hasMessage("invalid range: from=%d, to=%d, length=%d".formatted(from, to, values.length));
      }
    } else {
      Integer expected = oracleSum(before, from, to);
      if (expected == null) {
        try {
          ArrayBasics.sumRange(values, from, to);
          fail(context + " should have thrown ArithmeticException");
        } catch (ArithmeticException expectedException) {
          // expected: the exact sum does not fit in an int
        }
      } else {
        assertThat(ArrayBasics.sumRange(values, from, to)).as(context).isEqualTo(expected);
      }
    }
    assertThat(values).as("input unchanged after " + context).containsExactly(before);
  }

  /**
   * Every check below follows the same order: snapshot the input, compute the expected result from
   * the snapshot, call the method under test, then compare. The oracle never reads an input that the
   * method under test has had a chance to modify.
   */
  private static void checkReversedCopy(int[] values) {
    int[] snapshot = values.clone();
    int[] expected = oracleReverse(snapshot);

    int[] result = ArrayBasics.reversedCopy(values);

    assertThat(result).as("reversedCopy(%s)", describe(snapshot)).containsExactly(expected);
    assertThat(result).as("a new array for %s", describe(snapshot)).isNotSameAs(values);
    assertThat(values).as("input unchanged by reversedCopy(%s)", describe(snapshot)).containsExactly(snapshot);
  }

  private static void checkIndexOfFirstNegative(int[] values) {
    int[] snapshot = values.clone();
    int expected = oracleFirstNegative(snapshot);

    int actual = ArrayBasics.indexOfFirstNegative(values);

    assertThat(actual).as("indexOfFirstNegative(%s)", describe(snapshot)).isEqualTo(expected);
    assertThat(values).as("input unchanged by indexOfFirstNegative(%s)", describe(snapshot)).containsExactly(snapshot);
  }

  // ---- exhaustive tests ----------------------------------------------------------------------

  @Test
  void sumRangeMatchesTheExactSumForEveryArrayAndEveryRange() {
    forEveryArray(
        values -> {
          for (int from = -2; from <= values.length + 2; from++) {
            for (int to = -2; to <= values.length + 2; to++) {
              checkSumRange(values, from, to);
            }
          }
        });
  }

  @Test
  void reversedCopyMatchesTheOracleForEveryArray() {
    forEveryArray(
        values -> {
          checkReversedCopy(values);
          // Reversing the result must give back the original, and must not change the result.
          int[] original = values.clone();
          int[] result = ArrayBasics.reversedCopy(values);
          int[] resultSnapshot = result.clone();
          assertThat(ArrayBasics.reversedCopy(result)).as("reversing twice restores %s", describe(original)).containsExactly(original);
          assertThat(result).as("the argument of the second reversal is unchanged").containsExactly(resultSnapshot);
        });
  }

  @Test
  void indexOfFirstNegativeMatchesTheOracleForEveryArray() {
    forEveryArray(
        ArrayBasicsFullTest::checkIndexOfFirstNegative);
  }

  @Test
  void reversingTheArrayMirrorsTheRangeAndKeepsTheSum() {
    // Metamorphic relation: sumRange(reverse(v), n - to, n - from) == sumRange(v, from, to).
    forEveryArray(
        values -> {
          int n = values.length;
          int[] snapshot = values.clone();
          int[] reversed = ArrayBasics.reversedCopy(values);
          assertThat(values).as("input unchanged by reversedCopy(%s)", describe(snapshot)).containsExactly(snapshot);
          for (int from = 0; from <= n; from++) {
            for (int to = from; to <= n; to++) {
              Integer original = oracleSum(values, from, to);
              Integer mirrored = oracleSum(reversed, n - to, n - from);
              assertThat(mirrored).isEqualTo(original);
              if (original != null) {
                assertThat(ArrayBasics.sumRange(reversed, n - to, n - from))
                    .as("mirror of sumRange(%s, %d, %d)", describe(values), from, to)
                    .isEqualTo(original);
              }
            }
          }
        });
  }

  // ---- sampled tests -----------------------------------------------------------------------------

  private static int[] randomArray(Random random, int distribution, int length) {
    int[] values = new int[length];
    for (int i = 0; i < length; i++) {
      values[i] =
          switch (distribution) {
            case 0 -> random.nextInt();
            case 1 -> random.nextInt(21) - 10;
            case 2 -> ALPHABET[random.nextInt(ALPHABET.length)];
            case 3 -> 7;
            default -> random.nextBoolean() ? Integer.MAX_VALUE - random.nextInt(3) : Integer.MIN_VALUE + random.nextInt(3);
          };
    }
    return values;
  }

  @Test
  void sampledArraysAgreeWithTheOracles() {
    Random random = new Random(SEED);
    for (int trial = 0; trial < 2000; trial++) {
      int distribution = trial % 5;
      int length = random.nextInt(201);
      int[] values = randomArray(random, distribution, length);
      String context = "seed=" + SEED + " trial=" + trial + " distribution=" + distribution + " length=" + length;

      int from = random.nextInt(length + 1);
      int to = from + random.nextInt(length - from + 1);
      try {
        checkReversedCopy(values);
        checkIndexOfFirstNegative(values);
        checkSumRange(values, from, to);
        checkSumRange(values, 0, length);
      } catch (AssertionError e) {
        throw new AssertionError(context + ": " + e.getMessage(), e);
      }
    }
  }
}

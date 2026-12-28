package com.interviewlab.datastructures.l010_foundation.t010_arrays.s010_fundamentals;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Stress verification for {@code DS-ARRAY-001}: correctness on large inputs. There are no timing
 * assertions, because the exercise states no performance requirement beyond linear-time guidance.
 */
@Tag("exercise")
@Tag("stress")
class ArrayBasicsStressTest {

  private static final int SIZE = 5_000_000;

  @Test
  void reversedCopyIsCorrectOnALargeArray() {
    int[] values = new int[SIZE];
    for (int i = 0; i < SIZE; i++) {
      values[i] = i;
    }

    int[] result = ArrayBasics.reversedCopy(values);

    assertThat(result).hasSize(SIZE);
    assertThat(result[0]).isEqualTo(SIZE - 1);
    assertThat(result[SIZE - 1]).isZero();
    for (int i = 0; i < SIZE; i += 997) {
      assertThat(result[i]).isEqualTo(SIZE - 1 - i);
    }
  }

  @Test
  void sumRangeIsCorrectOverALargeArray() {
    int[] values = new int[SIZE];
    Arrays.fill(values, 1);

    assertThat(ArrayBasics.sumRange(values, 0, SIZE)).isEqualTo(SIZE);
    assertThat(ArrayBasics.sumRange(values, 1000, SIZE - 1000)).isEqualTo(SIZE - 2000);
  }

  @Test
  void indexOfFirstNegativeFindsTheLastElementOfALargeArray() {
    int[] values = new int[SIZE];
    Arrays.fill(values, 3);
    values[SIZE - 1] = -3;

    assertThat(ArrayBasics.indexOfFirstNegative(values)).isEqualTo(SIZE - 1);
    values[SIZE - 1] = 3;
    assertThat(ArrayBasics.indexOfFirstNegative(values)).isEqualTo(-1);
  }
}

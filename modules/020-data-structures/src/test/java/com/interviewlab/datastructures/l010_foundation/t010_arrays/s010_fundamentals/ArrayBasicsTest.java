package com.interviewlab.datastructures.l010_foundation.t010_arrays.s010_fundamentals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Quick verification tests for {@code DS-ARRAY-001}: chosen examples, partitions, boundaries, and
 * failure contracts. The exhaustive and sampled tests are in {@code ArrayBasicsFullTest}, and the
 * large-input tests are in {@code ArrayBasicsStressTest}. These run only in the learner and
 * reference profiles.
 */
@Tag("exercise")
class ArrayBasicsTest {

  private static final int MAX = Integer.MAX_VALUE;
  private static final int MIN = Integer.MIN_VALUE;

  // ---- reversedCopy ------------------------------------------------------------------------

  @Test
  void reversedCopyReversesOddAndEvenLengths() {
    assertThat(ArrayBasics.reversedCopy(new int[] {1, 2, 3})).containsExactly(3, 2, 1);
    assertThat(ArrayBasics.reversedCopy(new int[] {1, 2})).containsExactly(2, 1);
    assertThat(ArrayBasics.reversedCopy(new int[] {10, 20, 30, 40, 50})).containsExactly(50, 40, 30, 20, 10);
    assertThat(ArrayBasics.reversedCopy(new int[] {1, 2, 3, 4})).containsExactly(4, 3, 2, 1);
  }

  @Test
  void reversedCopyHandlesEmptyAndSingleElementArrays() {
    assertThat(ArrayBasics.reversedCopy(new int[0])).isEmpty();
    assertThat(ArrayBasics.reversedCopy(new int[] {7})).containsExactly(7);
  }

  @Test
  void reversedCopyKeepsDuplicatesAndExtremeValues() {
    assertThat(ArrayBasics.reversedCopy(new int[] {5, 5, 5})).containsExactly(5, 5, 5);
    assertThat(ArrayBasics.reversedCopy(new int[] {MIN, 0, MAX})).containsExactly(MAX, 0, MIN);
  }

  @Test
  void reversedCopyAlwaysReturnsANewArrayEvenForShortInput() {
    int[] empty = new int[0];
    int[] single = {7};
    int[] longer = {1, 2, 3};

    assertThat(ArrayBasics.reversedCopy(empty)).isNotSameAs(empty);
    assertThat(ArrayBasics.reversedCopy(single)).isNotSameAs(single);
    assertThat(ArrayBasics.reversedCopy(longer)).isNotSameAs(longer);
  }

  @Test
  void reversedCopyDoesNotModifyItsInput() {
    int[] input = {1, 2, 3, 4};

    ArrayBasics.reversedCopy(input);

    assertThat(input).containsExactly(1, 2, 3, 4);
  }

  @Test
  void reversedCopyResultIsIndependentOfInput() {
    int[] input = {1, 2, 3};

    int[] result = ArrayBasics.reversedCopy(input);
    result[0] = 99;

    assertThat(input).containsExactly(1, 2, 3);
  }

  @Test
  void reversedCopyRejectsNull() {
    assertThatThrownBy(() -> ArrayBasics.reversedCopy(null)).isInstanceOf(NullPointerException.class);
  }

  // ---- sumRange ----------------------------------------------------------------------------

  @Test
  void sumRangeIsHalfOpenAndIgnoresElementsOutsideTheRange() {
    assertThat(ArrayBasics.sumRange(new int[] {100, 1, 2, 100}, 1, 3)).isEqualTo(3);
    assertThat(ArrayBasics.sumRange(new int[] {1, 2, 3, 4}, 1, 3)).isEqualTo(5);
  }

  @Test
  void sumRangeCoversWholeArrayFirstElementAndLastElement() {
    int[] values = {1, 2, 3, 4};

    assertThat(ArrayBasics.sumRange(values, 0, 4)).isEqualTo(10);
    assertThat(ArrayBasics.sumRange(values, 0, 1)).isEqualTo(1);
    assertThat(ArrayBasics.sumRange(values, 3, 4)).isEqualTo(4);
  }

  @Test
  void sumRangeOfEmptyRangeIsZeroAtEveryValidPosition() {
    int[] values = {1, 2, 3};

    for (int position = 0; position <= values.length; position++) {
      assertThat(ArrayBasics.sumRange(values, position, position)).as("empty range at %d", position).isZero();
    }
    assertThat(ArrayBasics.sumRange(new int[0], 0, 0)).isZero();
  }

  @Test
  void sumRangeHandlesNegativeAndCancellingValues() {
    assertThat(ArrayBasics.sumRange(new int[] {-5, 3, 2}, 0, 3)).isZero();
    assertThat(ArrayBasics.sumRange(new int[] {-1, -2, -3}, 0, 3)).isEqualTo(-6);
  }

  @Test
  void sumRangeRejectsInvalidBoundsWithExactMessage() {
    int[] values = {1, 2, 3, 4};

    assertThatThrownBy(() -> ArrayBasics.sumRange(values, -1, 2))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("invalid range: from=-1, to=2, length=4");
    assertThatThrownBy(() -> ArrayBasics.sumRange(values, 1, 5))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("invalid range: from=1, to=5, length=4");
    assertThatThrownBy(() -> ArrayBasics.sumRange(values, 3, 2))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("invalid range: from=3, to=2, length=4");
    assertThat(values).as("a rejected call leaves the input unchanged").containsExactly(1, 2, 3, 4);
  }

  @Test
  void sumRangeRejectsBoundsJustOutsideTheValidRange() {
    int[] values = {1, 2, 3, 4};

    assertThatThrownBy(() -> ArrayBasics.sumRange(values, 0, values.length + 1))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("invalid range: from=0, to=5, length=4");
    assertThatThrownBy(() -> ArrayBasics.sumRange(values, values.length + 1, values.length + 1))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("invalid range: from=5, to=5, length=4");
    assertThatThrownBy(() -> ArrayBasics.sumRange(new int[0], 0, 1))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("invalid range: from=0, to=1, length=0");
    assertThat(values).as("a rejected call leaves the input unchanged").containsExactly(1, 2, 3, 4);
  }

  @Test
  void sumRangeRejectsExtremeIntBounds() {
    int[] values = {1, 2};

    assertThatThrownBy(() -> ArrayBasics.sumRange(values, MIN, 1))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("invalid range: from=" + MIN + ", to=1, length=2");
    assertThatThrownBy(() -> ArrayBasics.sumRange(values, 0, MAX))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("invalid range: from=0, to=" + MAX + ", length=2");
    assertThat(values).as("a rejected call leaves the input unchanged").containsExactly(1, 2);
  }

  @Test
  void sumRangeChecksNullBeforeBounds() {
    assertThatThrownBy(() -> ArrayBasics.sumRange(null, 0, 0)).isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> ArrayBasics.sumRange(null, -1, 5)).isInstanceOf(NullPointerException.class);
  }

  @Test
  void sumRangeThrowsWhenTheExactSumDoesNotFitInInt() {
    assertThatThrownBy(() -> ArrayBasics.sumRange(new int[] {MAX, 1}, 0, 2)).isInstanceOf(ArithmeticException.class);
    assertThatThrownBy(() -> ArrayBasics.sumRange(new int[] {MIN, -1}, 0, 2)).isInstanceOf(ArithmeticException.class);
    assertThatThrownBy(() -> ArrayBasics.sumRange(new int[] {MAX, MAX}, 0, 2)).isInstanceOf(ArithmeticException.class);
    assertThatThrownBy(() -> ArrayBasics.sumRange(new int[] {MIN, MIN}, 0, 2)).isInstanceOf(ArithmeticException.class);
  }

  @Test
  void sumRangeReturnsTheExactSumWhenItFitsEvenIfPartialSumsOverflow() {
    assertThat(ArrayBasics.sumRange(new int[] {MAX, 1, -1}, 0, 3)).isEqualTo(MAX);
    assertThat(ArrayBasics.sumRange(new int[] {-1, MAX, 1}, 0, 3)).isEqualTo(MAX);
    assertThat(ArrayBasics.sumRange(new int[] {MAX, MAX, MIN, MIN}, 0, 4)).isEqualTo(-2);
    assertThat(ArrayBasics.sumRange(new int[] {MIN, -1, 1}, 0, 3)).isEqualTo(MIN);
  }

  @Test
  void sumRangeAcceptsSumsExactlyAtTheIntLimits() {
    assertThat(ArrayBasics.sumRange(new int[] {MAX, 0}, 0, 2)).isEqualTo(MAX);
    assertThat(ArrayBasics.sumRange(new int[] {MIN, 0}, 0, 2)).isEqualTo(MIN);
    assertThat(ArrayBasics.sumRange(new int[] {MIN, MAX}, 0, 2)).isEqualTo(-1);
    assertThat(ArrayBasics.sumRange(new int[] {MAX - 1, 1}, 0, 2)).isEqualTo(MAX);
  }

  @Test
  void sumRangeDoesNotModifyItsInput() {
    int[] values = {1, 2, 3};

    ArrayBasics.sumRange(values, 0, 3);

    assertThat(values).containsExactly(1, 2, 3);
  }

  // ---- indexOfFirstNegative ----------------------------------------------------------------

  @Test
  void indexOfFirstNegativeFindsANegativeAtEveryPosition() {
    int length = 6;
    for (int position = 0; position < length; position++) {
      int[] values = new int[length];
      java.util.Arrays.fill(values, 5);
      values[position] = -1;

      assertThat(ArrayBasics.indexOfFirstNegative(values)).as("negative at %d", position).isEqualTo(position);
    }
  }

  @Test
  void indexOfFirstNegativeReturnsTheFirstOfSeveral() {
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {3, -1, -5})).isEqualTo(1);
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {-3, -1, -5})).isEqualTo(0);
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {1, 2, -3, 4, -5})).isEqualTo(2);
  }

  @Test
  void indexOfFirstNegativeTreatsZeroAsNotNegative() {
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {0, 2, 9})).isEqualTo(-1);
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {0, 0, -1})).isEqualTo(2);
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {0})).isEqualTo(-1);
  }

  @Test
  void indexOfFirstNegativeHandlesEmptyAndSingleElementArrays() {
    assertThat(ArrayBasics.indexOfFirstNegative(new int[0])).isEqualTo(-1);
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {-4})).isEqualTo(0);
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {4})).isEqualTo(-1);
  }

  @Test
  void indexOfFirstNegativeHandlesExtremeValues() {
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {MAX, MAX})).isEqualTo(-1);
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {MAX, MIN})).isEqualTo(1);
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {MIN})).isEqualTo(0);
  }

  @Test
  void indexOfFirstNegativeDoesNotModifyItsInput() {
    int[] values = {3, -1, 2};

    ArrayBasics.indexOfFirstNegative(values);

    assertThat(values).containsExactly(3, -1, 2);
  }

  @Test
  void indexOfFirstNegativeRejectsNull() {
    assertThatThrownBy(() -> ArrayBasics.indexOfFirstNegative(null)).isInstanceOf(NullPointerException.class);
  }
}

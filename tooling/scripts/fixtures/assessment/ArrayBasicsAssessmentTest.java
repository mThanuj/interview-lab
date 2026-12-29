package com.interviewlab.datastructures.l010_foundation.t010_arrays.s010_fundamentals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * FIXTURE for tooling/scripts/assessment-check.sh and cli-check.sh, not part of any module: the two
 * scripts copy it into a throwaway copy of the repository, at
 * modules/020-data-structures/src/test/assessment/java/<this package>/, to show that assessment
 * tests run only in the assessment profile and through `lab assess`. It checks DS-ARRAY-001
 * independently of the exercise tests (different inputs, written as an interviewer would) and is
 * tagged assessment only, never exercise.
 */
@Tag("assessment")
class ArrayBasicsAssessmentTest {

  @Test
  void reversingKeepsTheInputAndReturnsAFreshArray() {
    int[] input = {3, 1, 2};
    int[] before = input.clone();
    int[] reversed = ArrayBasics.reversedCopy(input);
    assertThat(reversed).containsExactly(2, 1, 3);
    assertThat(input).containsExactly(before);
    assertThat(reversed).isNotSameAs(input);
    int[] single = {9};
    assertThat(ArrayBasics.reversedCopy(single)).isNotSameAs(single).containsExactly(9);
  }

  @Test
  void aRangeIsHalfOpenAndAnEmptyRangeSumsToZero() {
    int[] values = {1, 2, 3, 4};
    assertThat(ArrayBasics.sumRange(values, 1, 3)).isEqualTo(5);
    assertThat(ArrayBasics.sumRange(values, 0, 4)).isEqualTo(10);
    assertThat(ArrayBasics.sumRange(values, 4, 4)).isZero();
    assertThat(ArrayBasics.sumRange(values, 2, 2)).isZero();
  }

  @Test
  void aRangeOutsideTheArrayIsRejectedWithTheDocumentedMessage() {
    assertThatThrownBy(() -> ArrayBasics.sumRange(new int[] {1, 2}, 1, 3))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("invalid range: from=1, to=3, length=2");
    assertThatThrownBy(() -> ArrayBasics.sumRange(new int[] {1, 2}, 2, 1))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("invalid range: from=2, to=1, length=2");
  }

  @Test
  void onlyTheExactSumDecidesWhetherARangeOverflows() {
    assertThat(ArrayBasics.sumRange(new int[] {Integer.MAX_VALUE, 1, -1}, 0, 3)).isEqualTo(Integer.MAX_VALUE);
    assertThatThrownBy(() -> ArrayBasics.sumRange(new int[] {Integer.MAX_VALUE, 1}, 0, 2)).isInstanceOf(ArithmeticException.class);
  }

  @Test
  void theFirstNegativeIsFoundNotTheLastAndZeroIsNotNegative() {
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {0, 5, -1, -7})).isEqualTo(2);
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {-4})).isZero();
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {0, 0, 7})).isEqualTo(-1);
    assertThat(ArrayBasics.indexOfFirstNegative(new int[0])).isEqualTo(-1);
  }
}

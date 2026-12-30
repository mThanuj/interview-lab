package com.interviewlab.datastructures.l010_foundation.t010_arrays.s010_fundamentals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigInteger;
import java.util.Random;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The unaided assessment of {@code DS-ARRAY-001}, written the way an interviewer would check it
 * from the contract in the Javadoc of {@link ArrayBasics}: small scenarios, each with its own
 * inputs, none taken from the published exercise tests. It is tagged {@code assessment} only, so it
 * runs in the {@code assessment} profile (and through {@code lab assess}), never in a learning
 * tier. Every check snapshots the input first and compares afterwards, because "does not modify
 * its input" is part of the contract of all three methods.
 *
 * <p>The few random checks use a fixed seed ({@value #SEED}) and name the seed and the trial in
 * their failure message. Their oracles use {@link BigInteger} and a plain scan, so they share
 * nothing with a solution that accumulates in a {@code long} or returns early.
 */
@Tag("assessment")
class ArrayBasicsAssessmentTest {

  private static final long SEED = 20261230L;
  private static final int MAX = Integer.MAX_VALUE;
  private static final int MIN = Integer.MIN_VALUE;

  // ---- reversedCopy ------------------------------------------------------------------------

  @Test
  void reversingPutsEachElementAtTheMirroredPositionForOddAndEvenLengths() {
    int[] odd = {7, -3, 0, 12, 5, 5, 9};
    int[] even = {4, 8, 15, 16, 23, 42};
    int[] oddBefore = odd.clone();
    int[] evenBefore = even.clone();

    assertThat(ArrayBasics.reversedCopy(odd)).containsExactly(9, 5, 5, 12, 0, -3, 7);
    assertThat(ArrayBasics.reversedCopy(even)).containsExactly(42, 23, 16, 15, 8, 4);
    assertThat(odd).containsExactly(oddBefore);
    assertThat(even).containsExactly(evenBefore);
  }

  @Test
  void reversingAPalindromeGivesAnEqualArrayThatIsStillANewObject() {
    int[] palindrome = {1, 2, 3, 2, 1};

    int[] result = ArrayBasics.reversedCopy(palindrome);

    assertThat(result).containsExactly(1, 2, 3, 2, 1);
    assertThat(result).isNotSameAs(palindrome);
  }

  @Test
  void emptyAndSingleElementArraysAlsoComeBackAsFreshArrays() {
    int[] empty = {};
    int[] single = {42};

    int[] emptyResult = ArrayBasics.reversedCopy(empty);
    int[] singleResult = ArrayBasics.reversedCopy(single);

    assertThat(emptyResult).isEmpty();
    assertThat(emptyResult).isNotSameAs(empty);
    assertThat(singleResult).containsExactly(42);
    assertThat(singleResult).isNotSameAs(single);
    assertThat(ArrayBasics.reversedCopy(single)).isNotSameAs(singleResult);
  }

  @Test
  void theReversedCopyAndTheOriginalCanBeChangedIndependently() {
    int[] original = {1, 2, 3, 4};

    int[] copy = ArrayBasics.reversedCopy(original);
    copy[0] = -1;
    original[3] = -2;

    assertThat(original).containsExactly(1, 2, 3, -2);
    assertThat(copy).containsExactly(-1, 3, 2, 1);
  }

  @Test
  void reversingANullArrayIsRejected() {
    assertThatThrownBy(() -> ArrayBasics.reversedCopy(null)).isInstanceOf(NullPointerException.class);
  }

  // ---- sumRange ----------------------------------------------------------------------------

  @Test
  void rangeSumsOverPowersOfTwoShowExactlyWhichElementsAreIncluded() {
    // With values 2^0, 2^1, ... every subset has a different sum, so the sum of the range
    // [from, to) is (1 << to) - (1 << from) only if exactly those elements were added.
    int[] powers = {1, 2, 4, 8, 16, 32, 64};
    int[] before = powers.clone();

    for (int from = 0; from <= powers.length; from++) {
      for (int to = from; to <= powers.length; to++) {
        assertThat(ArrayBasics.sumRange(powers, from, to)).as("range [%d, %d)", from, to).isEqualTo((1 << to) - (1 << from));
      }
    }
    assertThat(powers).containsExactly(before);
  }

  @Test
  void anEmptyRangeSumsToZeroAtEveryPositionIncludingTheEnd() {
    int[] values = {5, -5, 9, 9};

    for (int position = 0; position <= values.length; position++) {
      assertThat(ArrayBasics.sumRange(values, position, position)).as("empty range at %d", position).isZero();
    }
    assertThat(ArrayBasics.sumRange(new int[0], 0, 0)).isZero();
  }

  @Test
  void rangesOutsideTheArrayOrOutOfOrderAreRejectedWithTheDocumentedMessage() {
    int[] values = {3, 1, 4, 1, 5};
    int[] before = values.clone();

    assertThatThrownBy(() -> ArrayBasics.sumRange(values, -3, 2))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("invalid range: from=-3, to=2, length=5");
    assertThatThrownBy(() -> ArrayBasics.sumRange(values, 2, 6))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("invalid range: from=2, to=6, length=5");
    assertThatThrownBy(() -> ArrayBasics.sumRange(values, 4, 3))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("invalid range: from=4, to=3, length=5");
    assertThatThrownBy(() -> ArrayBasics.sumRange(values, 6, 6))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("invalid range: from=6, to=6, length=5");
    assertThatThrownBy(() -> ArrayBasics.sumRange(values, MIN, MAX))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("invalid range: from=" + MIN + ", to=" + MAX + ", length=5");
    assertThat(values).containsExactly(before);
  }

  @Test
  void aNullArrayIsRejectedWhateverTheBoundsAre() {
    assertThatThrownBy(() -> ArrayBasics.sumRange(null, 0, 0)).isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> ArrayBasics.sumRange(null, 3, 1)).isInstanceOf(NullPointerException.class);
  }

  @Test
  void onlyTheElementsInsideTheRangeDecideWhetherTheSumOverflows() {
    int[] values = {MAX, MAX, 1, 1};

    assertThat(ArrayBasics.sumRange(values, 2, 4)).isEqualTo(2);
    assertThat(ArrayBasics.sumRange(values, 1, 2)).isEqualTo(MAX);
    assertThat(ArrayBasics.sumRange(values, 3, 4)).isEqualTo(1);
    assertThatThrownBy(() -> ArrayBasics.sumRange(values, 0, 2)).isInstanceOf(ArithmeticException.class);
    assertThatThrownBy(() -> ArrayBasics.sumRange(values, 1, 3)).isInstanceOf(ArithmeticException.class);
    assertThat(values).containsExactly(MAX, MAX, 1, 1);
  }

  @Test
  void aPartialSumMayLeaveTheIntRangeWhenTheExactSumFits() {
    assertThat(ArrayBasics.sumRange(new int[] {1_500_000_000, 1_500_000_000, -1_500_000_000}, 0, 3)).isEqualTo(1_500_000_000);
    assertThat(ArrayBasics.sumRange(new int[] {-2_000_000_000, -2_000_000_000, 2_000_000_000}, 0, 3)).isEqualTo(-2_000_000_000);
    assertThat(ArrayBasics.sumRange(new int[] {MAX, 1, MIN}, 0, 3)).isZero();
    assertThat(ArrayBasics.sumRange(new int[] {MIN, MIN, MAX, MAX, 1}, 0, 5)).isEqualTo(-1);
  }

  @Test
  void theExactSumIsAcceptedUpToTheLimitsOfIntAndRejectedOneBeyond() {
    assertThat(ArrayBasics.sumRange(new int[] {9, MAX - 5, 5, 9}, 1, 3)).isEqualTo(MAX);
    assertThatThrownBy(() -> ArrayBasics.sumRange(new int[] {9, MAX - 5, 6, 9}, 1, 3)).isInstanceOf(ArithmeticException.class);
    assertThat(ArrayBasics.sumRange(new int[] {9, MIN + 5, -5, 9}, 1, 3)).isEqualTo(MIN);
    assertThatThrownBy(() -> ArrayBasics.sumRange(new int[] {9, MIN + 5, -6, 9}, 1, 3)).isInstanceOf(ArithmeticException.class);
  }

  @Test
  void rangeSumsOfRandomArraysAgreeWithAnArbitraryPrecisionScan() {
    Random random = new Random(SEED);
    for (int trial = 0; trial < 300; trial++) {
      int length = random.nextInt(40);
      int[] values = new int[length];
      for (int i = 0; i < length; i++) {
        values[i] = trial % 3 == 0 ? random.nextInt() : random.nextInt(2001) - 1000;
      }
      int[] before = values.clone();
      int from = random.nextInt(length + 1);
      int to = from + random.nextInt(length - from + 1);
      BigInteger exact = BigInteger.ZERO;
      for (int i = from; i < to; i++) {
        exact = exact.add(BigInteger.valueOf(before[i]));
      }
      String context = "seed=" + SEED + " trial=" + trial + " range=[" + from + ", " + to + ") of " + length;

      if (exact.bitLength() > 31) {
        assertThatThrownBy(() -> ArrayBasics.sumRange(values, from, to)).as(context).isInstanceOf(ArithmeticException.class);
      } else {
        assertThat(ArrayBasics.sumRange(values, from, to)).as(context).isEqualTo(exact.intValueExact());
      }
      assertThat(values).as("input unchanged, " + context).containsExactly(before);
    }
  }

  // ---- indexOfFirstNegative ------------------------------------------------------------------

  @Test
  void theFirstNegativeIsReportedNotTheLastAndNotTheSmallest() {
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {0, 7, -2, -9, 0})).isEqualTo(2);
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {5, -1, -1_000_000, MIN})).isEqualTo(1);
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {-8, 3, -9})).isZero();
  }

  @Test
  void zeroIsNotNegativeAndAnArrayWithoutNegativesGivesMinusOne() {
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {0, 0, 0})).isEqualTo(-1);
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {1, 0, MAX, 2})).isEqualTo(-1);
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {0, 0, 0, -1})).isEqualTo(3);
  }

  @Test
  void theLastPositionAndTheSmallestIntAreChecked() {
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {1, 2, 3, 4, 5, -6})).isEqualTo(5);
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {MIN})).isZero();
    assertThat(ArrayBasics.indexOfFirstNegative(new int[] {2, MIN})).isEqualTo(1);
    assertThat(ArrayBasics.indexOfFirstNegative(new int[0])).isEqualTo(-1);
  }

  @Test
  void searchingForANegativeLeavesTheArrayAloneAndRejectsNull() {
    int[] values = {4, -4, 4, -4};

    assertThat(ArrayBasics.indexOfFirstNegative(values)).isEqualTo(1);

    assertThat(values).containsExactly(4, -4, 4, -4);
    assertThatThrownBy(() -> ArrayBasics.indexOfFirstNegative(null)).isInstanceOf(NullPointerException.class);
  }

  // ---- the three methods used together -------------------------------------------------------

  @Test
  void theBalanceBeforeItFirstGoesNegativeCanBeSummedWithTheOtherTwoMethods() {
    // A running account: how much was deposited before the first withdrawal that overdrew it?
    int[] moves = {50, 30, 20, -10, 40, -200, 5};
    int firstOverdraft = ArrayBasics.indexOfFirstNegative(moves);

    assertThat(firstOverdraft).isEqualTo(3);
    assertThat(ArrayBasics.sumRange(moves, 0, firstOverdraft)).isEqualTo(100);
    assertThat(ArrayBasics.sumRange(moves, firstOverdraft, moves.length)).isEqualTo(-165);

    int[] noOverdraft = {1, 2, 3};
    int none = ArrayBasics.indexOfFirstNegative(noOverdraft);
    assertThat(none).isEqualTo(-1);
    assertThat(ArrayBasics.sumRange(noOverdraft, 0, none < 0 ? noOverdraft.length : none)).isEqualTo(6);
  }

  @Test
  void reversingKeepsEveryRangeSumWhenTheRangeIsMirrored() {
    Random random = new Random(SEED + 1);
    for (int trial = 0; trial < 100; trial++) {
      int length = 1 + random.nextInt(30);
      int[] values = new int[length];
      for (int i = 0; i < length; i++) {
        values[i] = random.nextInt(2001) - 1000;
      }
      int[] before = values.clone();
      int[] reversed = ArrayBasics.reversedCopy(values);
      int from = random.nextInt(length + 1);
      int to = from + random.nextInt(length - from + 1);

      assertThat(ArrayBasics.sumRange(reversed, length - to, length - from))
          .as("seed=%d trial=%d mirrored range of [%d, %d) in %d elements", SEED + 1, trial, from, to, length)
          .isEqualTo(ArrayBasics.sumRange(before, from, to));
      assertThat(values).as("input unchanged, seed=%d trial=%d", SEED + 1, trial).containsExactly(before);
    }
  }
}

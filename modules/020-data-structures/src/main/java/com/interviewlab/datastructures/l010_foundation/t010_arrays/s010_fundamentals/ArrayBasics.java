package com.interviewlab.datastructures.l010_foundation.t010_arrays.s010_fundamentals;

import com.interviewlab.lab.support.NotImplementedYet;

/**
 * DS-ARRAY-001: array basics.
 *
 * <p>Implement each method. Every method is a contract: the verification tests in this package
 * define the exact behaviour, including the exception types and messages. Do not change the
 * signatures.
 */
public final class ArrayBasics {

  private ArrayBasics() {}

  /**
   * Returns a new array holding {@code values} in reverse order. The input is not modified, and the
   * result is always a new array, even when the input has zero or one element.
   *
   * @throws NullPointerException if {@code values} is null
   */
  public static int[] reversedCopy(int[] values) {
    throw new NotImplementedYet();
  }

  /**
   * Returns the sum of {@code values[fromInclusive]} up to, but not including, {@code toExclusive}.
   * An empty range ({@code fromInclusive == toExclusive}) sums to 0.
   *
   * <p>Validation order: a null array is rejected first, then the bounds. Valid bounds satisfy
   * {@code 0 <= fromInclusive <= toExclusive <= values.length}. Message format for invalid bounds:
   * {@code "invalid range: from=%d, to=%d, length=%d"}.
   *
   * <p>Overflow: the result is the exact mathematical sum of the range. If that exact sum does not
   * fit in an {@code int} the method throws; partial sums along the way do not matter. For example
   * {@code {MAX_VALUE, 1, -1}} returns {@code MAX_VALUE}, because the exact sum fits.
   *
   * @throws NullPointerException if {@code values} is null
   * @throws IllegalArgumentException if the bounds are outside the array or out of order
   * @throws ArithmeticException if the exact sum of the range does not fit in an {@code int}
   */
  public static int sumRange(int[] values, int fromInclusive, int toExclusive) {
    throw new NotImplementedYet();
  }

  /**
   * Returns the index of the first negative element, or -1 if there is none. Zero is not negative.
   *
   * @throws NullPointerException if {@code values} is null
   */
  public static int indexOfFirstNegative(int[] values) {
    throw new NotImplementedYet();
  }
}

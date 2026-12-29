package com.interviewlab.datastructures.support;

import java.util.Arrays;

/**
 * Shared test support: copying helpers used by the exercise tests' snapshot-first oracles. This is
 * a reusable helper, not a test: it declares no test methods, so it is compiled with the test
 * sources but never required to produce a Surefire report (Independent Review 002, F-011, and the
 * regression fixture for it).
 */
public final class Matrices {

  private Matrices() {}

  /** A copy that shares no array with {@code matrix}, row arrays included. */
  public static int[][] deepCopy(int[][] matrix) {
    return Arrays.stream(matrix).map(int[]::clone).toArray(int[][]::new);
  }
}

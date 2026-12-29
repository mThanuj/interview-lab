package com.interviewlab.lab.progress;

import java.time.Instant;

/**
 * One verification run recorded for a unit. The counts are the evidence for the outcome, and the
 * constructor rejects any outcome its counts contradict (Independent Review 002, F-008):
 *
 * <ul>
 *   <li>{@link Outcome#COMPLETE}: {@code passed >= 1} and no incomplete, incorrect, or skipped
 *       test.
 *   <li>{@link Outcome#INCORRECT}: {@code incorrect >= 1}.
 *   <li>{@link Outcome#INCOMPLETE}: {@code incorrect == 0} and {@code incomplete + skipped >= 1}.
 * </ul>
 *
 * A run whose reports could not be trusted (verdict {@code UNVERIFIED}) has no outcome here and is
 * never recorded; see {@link VerdictMapping}.
 *
 * @param at ISO-8601 instant of the run
 * @param skipped required tests that were skipped (stored explicitly since schema version 2)
 * @param assisted true if a hint or the solution had been viewed when the run happened
 */
public record Attempt(
    String at,
    Profile profile,
    Outcome outcome,
    int passed,
    int incomplete,
    int incorrect,
    int skipped,
    boolean assisted) {

  public Attempt {
    if (at == null) {
      throw new IllegalArgumentException("attempt time is missing");
    }
    Instant.parse(at);
    if (profile == null || outcome == null) {
      throw new IllegalArgumentException("attempt profile and outcome are required");
    }
    if (passed < 0 || incomplete < 0 || incorrect < 0 || skipped < 0) {
      throw new IllegalArgumentException("attempt counts must not be negative");
    }
    requireConsistentCounts(outcome, passed, incomplete, incorrect, skipped);
  }

  /**
   * Rejects an outcome its counts contradict (Independent Review 002, F-008). Shared with {@link
   * AssessmentAttempt}, which carries the same evidence rules.
   */
  static void requireConsistentCounts(Outcome outcome, int passed, int incomplete, int incorrect, int skipped) {
    String counts =
        "passed=" + passed + ", incomplete=" + incomplete + ", incorrect=" + incorrect + ", skipped=" + skipped;
    switch (outcome) {
      case COMPLETE -> {
        if (passed < 1) {
          throw new IllegalArgumentException(
              "a COMPLETE attempt needs at least one passed test (" + counts + ")");
        }
        if (incomplete > 0 || incorrect > 0 || skipped > 0) {
          throw new IllegalArgumentException(
              "a COMPLETE attempt cannot have incomplete, incorrect, or skipped tests (" + counts + ")");
        }
      }
      case INCORRECT -> {
        if (incorrect < 1) {
          throw new IllegalArgumentException(
              "an INCORRECT attempt needs at least one incorrect test (" + counts + ")");
        }
      }
      case INCOMPLETE -> {
        if (incorrect > 0) {
          throw new IllegalArgumentException(
              "an INCOMPLETE attempt cannot have incorrect tests; that is INCORRECT (" + counts + ")");
        }
        if (incomplete == 0 && skipped == 0) {
          throw new IllegalArgumentException(
              "an INCOMPLETE attempt needs incomplete or skipped tests as evidence (" + counts + ")");
        }
      }
    }
  }

  public static Attempt of(
      Instant at,
      Profile profile,
      Outcome outcome,
      int passed,
      int incomplete,
      int incorrect,
      int skipped,
      boolean assisted) {
    return new Attempt(at.toString(), profile, outcome, passed, incomplete, incorrect, skipped, assisted);
  }

  public Instant instant() {
    return Instant.parse(at);
  }
}

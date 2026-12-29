package com.interviewlab.lab.progress;

import java.time.Instant;

/**
 * One assessment run recorded for a unit (G3, schema version 3). Assessment attempts live in their
 * own list on {@link UnitProgress}, apart from the learning {@link Attempt}s, so nothing that
 * derives learning status, revision dates, or the stress result can ever see one, and an
 * assessment can never complete, start, or schedule a unit for learning.
 *
 * <p>The counts are the evidence for the outcome, with the rules of {@link Attempt} (Independent
 * Review 002, F-008): a record that contradicts itself is rejected when it is built and when a file
 * is read. A run whose reports could not be trusted ({@code UNVERIFIED}) is never recorded.
 *
 * @param at ISO-8601 instant of the run
 * @param skipped required tests that were skipped
 * @param assisted true if a hint or the solution had been viewed for the unit when the run was
 *     recorded. An assisted attempt can never count as unaided mastery (see {@link AssessmentRules})
 */
public record AssessmentAttempt(
    String at, Outcome outcome, int passed, int incomplete, int incorrect, int skipped, boolean assisted) {

  /** The Maven mode ({@code lab.verification.mode}) whose results are recorded as assessment attempts. */
  public static final String MODE = "assessment";

  public AssessmentAttempt {
    if (at == null) {
      throw new IllegalArgumentException("assessment attempt time is missing");
    }
    Instant.parse(at);
    if (outcome == null) {
      throw new IllegalArgumentException("assessment attempt outcome is required");
    }
    if (passed < 0 || incomplete < 0 || incorrect < 0 || skipped < 0) {
      throw new IllegalArgumentException("assessment attempt counts must not be negative");
    }
    Attempt.requireConsistentCounts(outcome, passed, incomplete, incorrect, skipped);
  }

  public static AssessmentAttempt of(
      Instant at, Outcome outcome, int passed, int incomplete, int incorrect, int skipped, boolean assisted) {
    return new AssessmentAttempt(at.toString(), outcome, passed, incomplete, incorrect, skipped, assisted);
  }

  public Instant instant() {
    return Instant.parse(at);
  }
}

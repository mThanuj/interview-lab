package com.interviewlab.lab.progress;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Recorded facts for one unit. Nothing derived is stored. Every field is required: there are no
 * silent defaults, so a document that omits one is rejected instead of read as empty data.
 *
 * @param startedAt ISO-8601 instant the learner started the unit, or null
 * @param hintLevel highest hint level viewed, 0 to 5
 * @param solutionViewed whether the reference solution was ever viewed
 * @param attempts attempts in the order they were recorded (required; may be empty). Recording
 *     order is the tie-breaker for attempts with equal times (see {@code MasteryRules})
 * @param assessments assessment attempts (schema version 3), in the order they were recorded
 *     (required; may be empty). They are kept apart from {@code attempts}: nothing that derives
 *     learning status sees them
 * @param strictSince ISO-8601 instant the unit's assessment was opened, or null when it is not.
 *     While it is set, hints and the solution are refused ({@link StrictModeException})
 */
public record UnitProgress(
    String startedAt,
    int hintLevel,
    boolean solutionViewed,
    List<Attempt> attempts,
    List<AssessmentAttempt> assessments,
    String strictSince) {

  public static final int MAX_HINT_LEVEL = 5;

  public UnitProgress {
    if (startedAt != null) {
      Instant.parse(startedAt);
    }
    if (hintLevel < 0 || hintLevel > MAX_HINT_LEVEL) {
      throw new IllegalArgumentException("hintLevel must be between 0 and " + MAX_HINT_LEVEL);
    }
    if (attempts == null) {
      throw new IllegalArgumentException("attempts is required (use an empty list for none)");
    }
    for (Attempt attempt : attempts) {
      if (attempt == null) {
        throw new IllegalArgumentException("attempts must not contain null");
      }
      if (attempt.assisted() && hintLevel == 0 && !solutionViewed) {
        throw new IllegalArgumentException(
            "an attempt is marked assisted but no hint or solution was ever viewed for this unit");
      }
    }
    attempts = List.copyOf(attempts);
    if (assessments == null) {
      throw new IllegalArgumentException("assessments is required (use an empty list for none)");
    }
    boolean sawAssisted = false;
    for (AssessmentAttempt assessment : assessments) {
      if (assessment == null) {
        throw new IllegalArgumentException("assessments must not contain null");
      }
      if (assessment.assisted() && hintLevel == 0 && !solutionViewed) {
        throw new IllegalArgumentException(
            "an assessment attempt is marked assisted but no hint or solution was ever viewed for this unit");
      }
      if (sawAssisted && !assessment.assisted()) {
        throw new IllegalArgumentException(
            "an unassisted assessment attempt follows an assisted one, but assistance never reverts");
      }
      sawAssisted |= assessment.assisted();
    }
    assessments = List.copyOf(assessments);
    if (strictSince != null) {
      Instant.parse(strictSince);
    }
  }

  /** A record of the learning facts only, with no assessments and the assessment closed. */
  public UnitProgress(String startedAt, int hintLevel, boolean solutionViewed, List<Attempt> attempts) {
    this(startedAt, hintLevel, solutionViewed, attempts, List.of(), null);
  }

  public static UnitProgress empty() {
    return new UnitProgress(null, 0, false, List.of(), List.of(), null);
  }

  /** True when a hint or the solution has been viewed. */
  public boolean assisted() {
    return hintLevel > 0 || solutionViewed;
  }

  UnitProgress started(Instant now) {
    return startedAt != null
        ? this
        : new UnitProgress(now.toString(), hintLevel, solutionViewed, attempts, assessments, strictSince);
  }

  UnitProgress withHint(int level) {
    return new UnitProgress(startedAt, Math.max(hintLevel, level), solutionViewed, attempts, assessments, strictSince);
  }

  UnitProgress withSolutionViewed() {
    return new UnitProgress(startedAt, hintLevel, true, attempts, assessments, strictSince);
  }

  /**
   * Appends a new attempt. Its assistance flag must equal the unit's current assistance state, so a
   * new attempt can never be recorded with a status that contradicts the hint and solution history.
   */
  UnitProgress withAttempt(Attempt attempt) {
    if (attempt.assisted() != assisted()) {
      throw new IllegalArgumentException(
          "a new attempt must record assisted="
              + assisted()
              + " (hintLevel="
              + hintLevel
              + ", solutionViewed="
              + solutionViewed
              + ") but was assisted="
              + attempt.assisted());
    }
    List<Attempt> next = new ArrayList<>(attempts);
    next.add(attempt);
    return new UnitProgress(
        startedAt != null ? startedAt : attempt.at(), hintLevel, solutionViewed, next, assessments, strictSince);
  }

  /**
   * Appends an assessment attempt, with the same rule as {@link #withAttempt}: its assistance flag
   * must equal the unit's current assistance state. Unlike a learning attempt it does not start the
   * unit, because an assessment is recorded apart from learning and must not change learning status.
   */
  UnitProgress withAssessment(AssessmentAttempt attempt) {
    if (attempt.assisted() != assisted()) {
      throw new IllegalArgumentException(
          "a new assessment attempt must record assisted="
              + assisted()
              + " (hintLevel="
              + hintLevel
              + ", solutionViewed="
              + solutionViewed
              + ") but was assisted="
              + attempt.assisted());
    }
    List<AssessmentAttempt> next = new ArrayList<>(assessments);
    next.add(attempt);
    return new UnitProgress(startedAt, hintLevel, solutionViewed, attempts, next, strictSince);
  }

  /** Opens the assessment (strict mode). Keeps the first time if it is already open. */
  UnitProgress withAssessmentOpened(Instant now) {
    return strictSince != null
        ? this
        : new UnitProgress(startedAt, hintLevel, solutionViewed, attempts, assessments, now.toString());
  }

  /** Closes the assessment. Hints and the solution become available again; nothing else changes. */
  UnitProgress withAssessmentClosed() {
    return new UnitProgress(startedAt, hintLevel, solutionViewed, attempts, assessments, null);
  }
}

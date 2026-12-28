package com.interviewlab.lab.progress;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Recorded facts for one unit. Nothing derived is stored.
 *
 * @param startedAt ISO-8601 instant the learner started the unit, or null
 * @param hintLevel highest hint level viewed, 0 to 5
 * @param solutionViewed whether the reference solution was ever viewed
 * @param attempts attempts in the order they were recorded
 */
public record UnitProgress(
    String startedAt, int hintLevel, boolean solutionViewed, List<Attempt> attempts) {

  public static final int MAX_HINT_LEVEL = 5;

  public UnitProgress {
    if (startedAt != null) {
      Instant.parse(startedAt);
    }
    if (hintLevel < 0 || hintLevel > MAX_HINT_LEVEL) {
      throw new IllegalArgumentException("hintLevel must be between 0 and " + MAX_HINT_LEVEL);
    }
    attempts = attempts == null ? List.of() : List.copyOf(attempts);
  }

  public static UnitProgress empty() {
    return new UnitProgress(null, 0, false, List.of());
  }

  /** True when a hint or the solution has been viewed. */
  public boolean assisted() {
    return hintLevel > 0 || solutionViewed;
  }

  UnitProgress started(Instant now) {
    return startedAt != null ? this : new UnitProgress(now.toString(), hintLevel, solutionViewed, attempts);
  }

  UnitProgress withHint(int level) {
    return new UnitProgress(startedAt, Math.max(hintLevel, level), solutionViewed, attempts);
  }

  UnitProgress withSolutionViewed() {
    return new UnitProgress(startedAt, hintLevel, true, attempts);
  }

  UnitProgress withAttempt(Attempt attempt) {
    List<Attempt> next = new ArrayList<>(attempts);
    next.add(attempt);
    return new UnitProgress(
        startedAt != null ? startedAt : attempt.at(), hintLevel, solutionViewed, next);
  }
}

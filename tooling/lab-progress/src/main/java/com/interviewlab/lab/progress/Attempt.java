package com.interviewlab.lab.progress;

import java.time.Instant;

/**
 * One verification run recorded for a unit.
 *
 * @param at ISO-8601 instant of the run
 * @param assisted true if a hint or the solution had been viewed when the run happened
 */
public record Attempt(
    String at,
    Profile profile,
    Outcome outcome,
    int passed,
    int incomplete,
    int incorrect,
    boolean assisted) {

  public Attempt {
    if (at == null) {
      throw new IllegalArgumentException("attempt time is missing");
    }
    Instant.parse(at);
    if (profile == null || outcome == null) {
      throw new IllegalArgumentException("attempt profile and outcome are required");
    }
    if (passed < 0 || incomplete < 0 || incorrect < 0) {
      throw new IllegalArgumentException("attempt counts must not be negative");
    }
  }

  public static Attempt of(
      Instant at, Profile profile, Outcome outcome, int passed, int incomplete, int incorrect,
      boolean assisted) {
    return new Attempt(at.toString(), profile, outcome, passed, incomplete, incorrect, assisted);
  }

  public Instant instant() {
    return Instant.parse(at);
  }
}

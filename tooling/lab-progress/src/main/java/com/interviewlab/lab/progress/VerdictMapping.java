package com.interviewlab.lab.progress;

import com.interviewlab.lab.verify.Verdict;
import com.interviewlab.lab.verify.VerdictReport;
import java.time.Instant;
import java.util.Optional;

/**
 * The one place a verification verdict becomes progress (Independent Review 002, F-008):
 *
 * <table>
 *   <caption>Verdict to attempt</caption>
 *   <tr><th>Verdict</th><th>Recorded as</th></tr>
 *   <tr><td>COMPLETE</td><td>an attempt with outcome COMPLETE</td></tr>
 *   <tr><td>INCOMPLETE</td><td>an attempt with outcome INCOMPLETE (skipped tests included)</td></tr>
 *   <tr><td>INCORRECT</td><td>an attempt with outcome INCORRECT</td></tr>
 *   <tr><td>UNVERIFIED</td><td>nothing: the reports could not be trusted, so the run says
 *       nothing about the learner's code and must not change mastery</td></tr>
 * </table>
 *
 * The counts are copied unchanged. If a report's counts contradict its verdict, {@link Attempt}
 * rejects it with an {@link IllegalArgumentException}; a bad report is never quietly recorded.
 */
public final class VerdictMapping {

  private VerdictMapping() {}

  /** True when the verdict may be recorded as an attempt (everything except UNVERIFIED). */
  public static boolean recordable(VerdictReport report) {
    return report.verdict() != Verdict.UNVERIFIED;
  }

  /** The attempt for a verified result, or empty for an UNVERIFIED one. */
  public static Optional<Attempt> attempt(
      VerdictReport report, Profile profile, Instant at, boolean assisted) {
    if (!recordable(report)) {
      return Optional.empty();
    }
    Outcome outcome =
        switch (report.verdict()) {
          case COMPLETE -> Outcome.COMPLETE;
          case INCOMPLETE -> Outcome.INCOMPLETE;
          case INCORRECT -> Outcome.INCORRECT;
          case UNVERIFIED -> throw new IllegalStateException("unreachable: UNVERIFIED is not recordable");
        };
    return Optional.of(
        Attempt.of(
            at,
            profile,
            outcome,
            report.passed(),
            report.incomplete(),
            report.incorrect(),
            report.skipped(),
            assisted));
  }
}

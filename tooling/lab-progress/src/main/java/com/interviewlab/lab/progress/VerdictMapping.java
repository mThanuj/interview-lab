package com.interviewlab.lab.progress;

import com.interviewlab.lab.verify.Verdict;
import com.interviewlab.lab.verify.VerdictReport;
import com.interviewlab.lab.verify.VerificationScope;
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

  /**
   * The attempt for a verified result, or empty for an UNVERIFIED one.
   *
   * <p>The evidence is first bound to what the caller expected (Independent Review 003, F-013): the
   * report must carry the run id the caller started and exactly the scope the caller derived from
   * the curriculum (same unit, same Maven mode, same plan of required tests). The tier recorded is
   * derived from that expected scope, never supplied separately, so a profile and a report cannot
   * contradict each other. Only learner tiers are recordable, and a full-tier result is rejected
   * unless its plan is exact (F-016). Binding is checked before the UNVERIFIED shortcut, so a
   * mismatched report is an error whatever its verdict.
   *
   * @throws EvidenceMismatchException if the report is not evidence for {@code expected}
   */
  public static Optional<Attempt> attempt(
      VerdictReport report, VerificationScope expected, String expectedRunId, Instant at, boolean assisted) {
    Profile profile = bind(report, expected, expectedRunId);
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

  /**
   * The assessment attempt for a verified assessment result, or empty for an UNVERIFIED one (G3).
   *
   * <p>The evidence is bound exactly as for a learning result: the expected scope must be the
   * assessment mode, the report must carry that scope and the run id the caller started, and the
   * plan must be exact, because an assessment whose tests are generated at run time cannot establish
   * what it covered. Binding is checked before the UNVERIFIED shortcut. A learning tier or the
   * reference mode is never an assessment: it is rejected here, just as {@link #attempt} rejects the
   * assessment mode as "not a learner tier", so neither can be recorded as the other.
   *
   * @throws EvidenceMismatchException if the report is not evidence for {@code expected}
   */
  public static Optional<AssessmentAttempt> assessmentAttempt(
      VerdictReport report, VerificationScope expected, String expectedRunId, Instant at, boolean assisted) {
    UnitIds.require(expected.subject());
    if (!AssessmentAttempt.MODE.equals(expected.mode())) {
      throw new EvidenceMismatchException(
          "mode '" + expected.mode() + "' is not the assessment mode, so it cannot be recorded as an assessment attempt");
    }
    if (!expected.equals(report.scope())) {
      throw new EvidenceMismatchException(
          "the report is for " + describe(report.scope()) + " but progress is being recorded for " + describe(expected));
    }
    if (!expectedRunId.equals(report.runId())) {
      throw new EvidenceMismatchException(
          "the report is from run '" + report.runId() + "', not the run '" + expectedRunId + "' that was started");
    }
    if (!expected.exact()) {
      throw new EvidenceMismatchException(
          "the assessment of " + expected.subject()
              + " includes tests whose invocations are generated at run time, so its coverage cannot be established and it cannot be recorded");
    }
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
        AssessmentAttempt.of(at, outcome, report.passed(), report.incomplete(), report.incorrect(), report.skipped(), assisted));
  }

  /** Checks that the report is evidence for {@code expected} and returns the tier it records as. */
  static Profile bind(VerdictReport report, VerificationScope expected, String expectedRunId) {
    UnitIds.require(expected.subject());
    Profile profile =
        Profile.ofMode(expected.mode())
            .orElseThrow(
                () ->
                    new EvidenceMismatchException(
                        "mode '" + expected.mode() + "' is not a learner tier, so it cannot be recorded as progress"));
    if (!expected.equals(report.scope())) {
      throw new EvidenceMismatchException(
          "the report is for " + describe(report.scope()) + " but progress is being recorded for " + describe(expected));
    }
    if (!expectedRunId.equals(report.runId())) {
      throw new EvidenceMismatchException(
          "the report is from run '" + report.runId() + "', not the run '" + expectedRunId + "' that was started");
    }
    if (profile == Profile.FULL && !expected.exact()) {
      throw new EvidenceMismatchException(
          "the full verification of " + expected.subject()
              + " includes tests whose invocations are generated at run time, so its coverage cannot be established and it cannot count towards mastery");
    }
    return profile;
  }

  private static String describe(VerificationScope scope) {
    return scope.subject() + " in " + scope.mode() + " (plan " + scope.planDigest().substring(0, Math.min(12, scope.planDigest().length())) + ", " + scope.testCount() + " tests)";
  }
}

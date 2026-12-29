package com.interviewlab.lab.curriculum.validate;

import com.interviewlab.lab.curriculum.model.VerificationSpec.Mutation;
import com.interviewlab.lab.curriculum.model.Violation;
import java.nio.file.Path;
import java.util.List;

/**
 * What a unit's {@code mutation} section must say about its PIT threshold (G2, OD-005). The CI
 * mutation job fails when a unit's score is below {@code threshold}, so a unit with no threshold
 * would be silently unenforced, and the verification policy forbids arbitrary score targets, so a
 * threshold with no stated reason is refused. Both are required whenever the section exists, which
 * every {@code verification.yaml} must have.
 *
 * <ul>
 *   <li>{@code threshold}: a number above 0 and at most 100, in percent;
 *   <li>{@code justification}: text of at least {@value #MIN_JUSTIFICATION_CHARS} characters once
 *       trimmed, so "ok" is not a reason;
 *   <li>a recorded run (status {@code run}) must not score below its own threshold: a failing
 *       result is not written down as if it were met.
 * </ul>
 */
final class MutationThresholds {

  /** The shortest justification accepted, after trimming. */
  static final int MIN_JUSTIFICATION_CHARS = 20;

  private MutationThresholds() {}

  static void check(Mutation mutation, Path file, List<Violation> out) {
    if (mutation == null) {
      return; // VerificationChecker already reports a missing mutation section
    }
    Double threshold = mutation.threshold();
    boolean thresholdUsable = false;
    if (threshold == null) {
      out.add(invalid(file, "mutation threshold is required: the lowest PIT score, in percent, this unit's tests must reach (the CI mutation job enforces it)"));
    } else if (!(threshold > 0 && threshold <= 100)) {
      out.add(invalid(file, "mutation threshold must be above 0 and at most 100 (percent), got: " + threshold));
    } else {
      thresholdUsable = true;
    }
    String justification = mutation.justification() == null ? "" : mutation.justification().strip();
    if (justification.isEmpty()) {
      out.add(invalid(file, "mutation justification is required: say why the threshold is the right one (the verification policy forbids arbitrary score targets)"));
    } else if (justification.length() < MIN_JUSTIFICATION_CHARS) {
      out.add(invalid(file, "mutation justification is too short to justify a threshold (at least " + MIN_JUSTIFICATION_CHARS + " characters)"));
    }
    if (thresholdUsable && "run".equals(mutation.status()) && mutation.score() != null && mutation.score() < threshold) {
      out.add(invalid(file, "mutation score " + mutation.score() + " is below its threshold " + threshold
          + ": strengthen the tests, or document the equivalent mutants and lower the threshold with a justification"));
    }
  }

  private static Violation invalid(Path file, String message) {
    return new Violation("INVALID_VERIFICATION", file, message);
  }
}

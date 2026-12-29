package com.interviewlab.lab.progress;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * What the recorded assessment attempts mean (G3). Pure and deterministic, like {@link
 * MasteryRules}, and kept apart from it on purpose: nothing here changes learning status.
 *
 * <ul>
 *   <li>An attempt is <em>assisted</em> when a hint or the solution had been viewed for the unit
 *       when it was recorded; assistance never reverts (the same definition as learning attempts).
 *   <li>The <em>unaided result</em> is the outcome of the latest unassisted attempt, and <em>unaided
 *       mastery</em> means that result is {@link Outcome#COMPLETE}. An assisted attempt, however it
 *       ended, never counts, so a learner cannot reach unaided mastery with help.
 *   <li>The <em>assisted result</em> is the latest assisted attempt's outcome, always reported apart.
 *   <li>"Latest" is by time; equal times keep their recorded order, as in {@link MasteryRules}.
 * </ul>
 */
public final class AssessmentRules {

  private AssessmentRules() {}

  /** True while the unit's assessment is open: hints and the solution are refused. */
  public static boolean strictMode(UnitProgress unit) {
    return unit.strictSince() != null;
  }

  /** The unit's assessment attempts with this assistance flag, in the order they were recorded. */
  public static List<AssessmentAttempt> attempts(UnitProgress unit, boolean assisted) {
    return unit.assessments().stream().filter(a -> a.assisted() == assisted).toList();
  }

  /** The latest attempt with this assistance flag. */
  public static Optional<AssessmentAttempt> latest(UnitProgress unit, boolean assisted) {
    return attempts(unit, assisted).stream().sorted(Comparator.comparing(AssessmentAttempt::instant)).reduce((first, second) -> second);
  }

  /** The outcome of the latest unassisted attempt, or empty if there is none. */
  public static Optional<Outcome> unaidedResult(UnitProgress unit) {
    return latest(unit, false).map(AssessmentAttempt::outcome);
  }

  /** The outcome of the latest assisted attempt, or empty if there is none. */
  public static Optional<Outcome> assistedResult(UnitProgress unit) {
    return latest(unit, true).map(AssessmentAttempt::outcome);
  }

  /** True when the latest unassisted attempt is {@link Outcome#COMPLETE}. */
  public static boolean unaidedMastery(UnitProgress unit) {
    return unaidedResult(unit).filter(o -> o == Outcome.COMPLETE).isPresent();
  }

  /** The time of the latest attempt of any kind, or empty. */
  public static Optional<Instant> lastAttemptAt(UnitProgress unit) {
    return unit.assessments().stream().map(AssessmentAttempt::instant).max(Comparator.naturalOrder());
  }
}

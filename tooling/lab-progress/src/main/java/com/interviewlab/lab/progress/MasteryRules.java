package com.interviewlab.lab.progress;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Derives status, assistance, stress result, and revision dates from recorded facts. Pure and
 * deterministic: nothing here reads the clock. The rules are written in {@code
 * docs/curriculum/MASTERY_RULES.md}.
 */
public final class MasteryRules {

  /** Revision intervals in days by stage. The last interval repeats. */
  public static final List<Integer> INTERVAL_DAYS = List.of(1, 3, 7, 16, 35);

  private MasteryRules() {}

  public static UnitStatus status(UnitProgress unit) {
    Optional<Attempt> latestFull = latest(unit, Profile.FULL);
    if (latestFull.isPresent() && latestFull.get().outcome() == Outcome.COMPLETE) {
      return UnitStatus.COMPLETE;
    }
    if (unit.startedAt() != null || !unit.attempts().isEmpty()) {
      return UnitStatus.IN_PROGRESS;
    }
    return UnitStatus.NOT_STARTED;
  }

  /** True when the unit is complete and its latest full attempt was assisted. */
  public static boolean completedWithAssistance(UnitProgress unit) {
    return status(unit) == UnitStatus.COMPLETE
        && latest(unit, Profile.FULL).map(Attempt::assisted).orElse(false);
  }

  /** The outcome of the latest stress attempt, if any. It never changes {@link #status}. */
  public static Optional<Outcome> stressResult(UnitProgress unit) {
    return latest(unit, Profile.STRESS).map(Attempt::outcome);
  }

  /** When the next revision is due, or empty if the unit has never been completed. */
  public static Optional<Instant> nextRevisionDue(UnitProgress unit) {
    int stage = -1;
    Instant reference = null;
    for (Attempt attempt : inTimeOrder(unit, Profile.FULL)) {
      boolean complete = attempt.outcome() == Outcome.COMPLETE;
      if (stage < 0) {
        if (complete) {
          stage = 0;
          reference = attempt.instant();
        }
      } else if (complete) {
        if (!attempt.instant().isBefore(due(reference, stage))) {
          stage = Math.min(stage + 1, INTERVAL_DAYS.size() - 1);
          reference = attempt.instant();
        }
      } else {
        stage = 0;
        reference = attempt.instant();
      }
    }
    return stage < 0 ? Optional.empty() : Optional.of(due(reference, stage));
  }

  public static boolean revisionDue(UnitProgress unit, Instant now) {
    return nextRevisionDue(unit).map(due -> !now.isBefore(due)).orElse(false);
  }

  private static Instant due(Instant reference, int stage) {
    return reference.plus(Duration.ofDays(INTERVAL_DAYS.get(stage)));
  }

  private static Optional<Attempt> latest(UnitProgress unit, Profile profile) {
    List<Attempt> ordered = inTimeOrder(unit, profile);
    return ordered.isEmpty() ? Optional.empty() : Optional.of(ordered.get(ordered.size() - 1));
  }

  /** Attempts of one profile by time. Equal times keep their recorded order. */
  private static List<Attempt> inTimeOrder(UnitProgress unit, Profile profile) {
    return unit.attempts().stream()
        .filter(a -> a.profile() == profile)
        .sorted(Comparator.comparing(Attempt::instant))
        .toList();
  }
}

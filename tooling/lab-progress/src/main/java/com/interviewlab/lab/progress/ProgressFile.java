package com.interviewlab.lab.progress;

import com.interviewlab.lab.verify.VerdictReport;
import com.interviewlab.lab.verify.VerificationScope;
import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;

/** The whole progress file: a schema version and per-unit facts keyed by unit ID. */
public record ProgressFile(int schemaVersion, Map<String, UnitProgress> units) {

  /** The schema version this build reads and writes. */
  public static final int CURRENT_SCHEMA = 3;

  public ProgressFile {
    if (schemaVersion < 1) {
      throw new IllegalArgumentException("schemaVersion must be at least 1");
    }
    if (units == null) {
      throw new IllegalArgumentException("units is required (use an empty object for none)");
    }
    for (Map.Entry<String, UnitProgress> entry : units.entrySet()) {
      UnitIds.require(entry.getKey());
      if (entry.getValue() == null) {
        throw new IllegalArgumentException("unit " + entry.getKey() + " has no progress object");
      }
    }
    units = Map.copyOf(units);
  }

  public static ProgressFile empty() {
    return new ProgressFile(CURRENT_SCHEMA, Map.of());
  }

  /** Progress for a unit, or an empty record if the learner has not touched it. */
  public UnitProgress unit(String id) {
    return units.getOrDefault(id, UnitProgress.empty());
  }

  public boolean hasUnit(String id) {
    return units.containsKey(id);
  }

  public ProgressFile withStarted(String id, Instant now) {
    return with(id, unit(id).started(now));
  }

  /**
   * Records a hint view.
   *
   * @throws StrictModeException while the unit's assessment is open (strict mode): a hint cannot be
   *     viewed then, so none can be shown
   */
  public ProgressFile withHint(String id, int level) {
    requireAssessmentClosed(id);
    return with(id, unit(id).withHint(level));
  }

  /**
   * Records a solution view.
   *
   * @throws StrictModeException while the unit's assessment is open (strict mode)
   */
  public ProgressFile withSolutionViewed(String id) {
    requireAssessmentClosed(id);
    return with(id, unit(id).withSolutionViewed());
  }

  /** Opens the unit's assessment: strict mode, in which hints and the solution are refused. */
  public ProgressFile withAssessmentOpened(String id, Instant now) {
    return with(id, unit(id).withAssessmentOpened(now));
  }

  /** Closes the unit's assessment. Hints and the solution are available again. */
  public ProgressFile withAssessmentClosed(String id) {
    return with(id, unit(id).withAssessmentClosed());
  }

  private void requireAssessmentClosed(String id) {
    String since = unit(id).strictSince();
    if (since != null) {
      throw new StrictModeException(id, since);
    }
  }

  /** Records an attempt. Package-private: callers outside this package go through {@link #withVerification}. */
  ProgressFile withAttempt(String id, Attempt attempt) {
    return with(id, unit(id).withAttempt(attempt));
  }

  /**
   * Records a verification result (Independent Review 003, F-013). The unit is {@code
   * expected.subject()}, the tier is derived from {@code expected.mode()}, and the report must carry
   * exactly that scope and the run id that was started, so a result cannot be recorded against a
   * different unit, tier, or plan than the one it was produced for. The assistance flag comes from
   * the unit's hint and solution history. An UNVERIFIED result changes nothing: this very same
   * object is returned, so it cannot start a unit, complete it, or disturb its mastery.
   *
   * @throws EvidenceMismatchException if the report is not evidence for {@code expected}
   */
  public ProgressFile withVerification(
      VerdictReport report, VerificationScope expected, String expectedRunId, Instant at) {
    String id = expected.subject();
    return VerdictMapping.attempt(report, expected, expectedRunId, at, unit(id).assisted())
        .map(attempt -> withAttempt(id, attempt))
        .orElse(this);
  }

  /**
   * Records an assessment result, apart from learning (G3). The same evidence binding as {@link
   * #withVerification} applies: the unit is {@code expected.subject()}, {@code expected.mode()} must
   * be {@value AssessmentAttempt#MODE}, and the report must carry exactly that scope and the run id
   * that was started. The assistance flag comes from the unit's hint and solution history, so an
   * attempt made after a hint or the solution was viewed is recorded as assisted and can never count
   * as unaided mastery. The result never starts, completes, or schedules the unit for learning. An
   * UNVERIFIED result changes nothing: this very same object is returned.
   *
   * @throws EvidenceMismatchException if the report is not evidence for {@code expected}
   */
  public ProgressFile withAssessment(
      VerdictReport report, VerificationScope expected, String expectedRunId, Instant at) {
    String id = expected.subject();
    return VerdictMapping.assessmentAttempt(report, expected, expectedRunId, at, unit(id).assisted())
        .map(attempt -> with(id, unit(id).withAssessment(attempt)))
        .orElse(this);
  }

  private ProgressFile with(String id, UnitProgress progress) {
    Map<String, UnitProgress> next = new TreeMap<>(units);
    next.put(id, progress);
    return new ProgressFile(schemaVersion, next);
  }
}

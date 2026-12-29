package com.interviewlab.lab.progress;

import com.interviewlab.lab.verify.VerdictReport;
import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;

/** The whole progress file: a schema version and per-unit facts keyed by unit ID. */
public record ProgressFile(int schemaVersion, Map<String, UnitProgress> units) {

  /** The schema version this build reads and writes. */
  public static final int CURRENT_SCHEMA = 2;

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

  public ProgressFile withHint(String id, int level) {
    return with(id, unit(id).withHint(level));
  }

  public ProgressFile withSolutionViewed(String id) {
    return with(id, unit(id).withSolutionViewed());
  }

  /**
   * Records an attempt. Its assistance flag must match the unit's current hint and solution
   * history; prefer {@link #withVerification}, which takes it from there.
   */
  public ProgressFile withAttempt(String id, Attempt attempt) {
    return with(id, unit(id).withAttempt(attempt));
  }

  /**
   * Records a verification result through {@link VerdictMapping}, taking the assistance flag from
   * the unit's hint and solution history. An UNVERIFIED result changes nothing: this very same
   * object is returned, so it cannot start a unit, complete it, or disturb its mastery.
   */
  public ProgressFile withVerification(String id, VerdictReport report, Profile profile, Instant at) {
    return VerdictMapping.attempt(report, profile, at, unit(id).assisted())
        .map(attempt -> withAttempt(id, attempt))
        .orElse(this);
  }

  private ProgressFile with(String id, UnitProgress progress) {
    Map<String, UnitProgress> next = new TreeMap<>(units);
    next.put(id, progress);
    return new ProgressFile(schemaVersion, next);
  }
}

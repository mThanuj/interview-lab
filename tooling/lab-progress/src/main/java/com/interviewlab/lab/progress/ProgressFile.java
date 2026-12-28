package com.interviewlab.lab.progress;

import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;

/** The whole progress file: a schema version and per-unit facts keyed by unit ID. */
public record ProgressFile(int schemaVersion, Map<String, UnitProgress> units) {

  /** The schema version this build reads and writes. */
  public static final int CURRENT_SCHEMA = 1;

  public ProgressFile {
    if (schemaVersion < 1) {
      throw new IllegalArgumentException("schemaVersion must be at least 1");
    }
    units = units == null ? Map.of() : Map.copyOf(units);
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

  public ProgressFile withAttempt(String id, Attempt attempt) {
    return with(id, unit(id).withAttempt(attempt));
  }

  private ProgressFile with(String id, UnitProgress progress) {
    Map<String, UnitProgress> next = new TreeMap<>(units);
    next.put(id, progress);
    return new ProgressFile(schemaVersion, next);
  }
}

package com.interviewlab.lab.curriculum.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * Declarative metadata for one learning unit, read from {@code unit.yaml}. Unknown keys are
 * rejected at parse time. Null lists are read as empty.
 */
public record UnitMetadata(
    int schemaVersion,
    String id,
    String title,
    String domain,
    String level,
    String topic,
    String subtopic,
    int order,
    List<String> prerequisites,
    List<String> objectives,
    List<String> competencies,
    String effort,
    List<String> exercises,
    List<String> patterns,
    String docs,
    String hints,
    String assessment,
    Starter starter,
    TestSelectors tests,
    Reference reference,
    List<String> infrastructure,
    Revision revision,
    int curriculumVersion) {

  public UnitMetadata {
    prerequisites = orEmpty(prerequisites);
    objectives = orEmpty(objectives);
    competencies = orEmpty(competencies);
    exercises = orEmpty(exercises);
    patterns = orEmpty(patterns);
    infrastructure = orEmpty(infrastructure);
  }

  private static List<String> orEmpty(List<String> values) {
    return values == null ? List.of() : values;
  }

  /** Where a unit's starter code lives, relative to the repository root. */
  public record Starter(String mainRoot, @JsonProperty("package") String packageName) {}

  /** Test selectors for the unit's verification tests. */
  public record TestSelectors(List<String> selectors) {}

  /** A reference overlay, relative to the repository root. */
  public record Reference(String overlay, boolean required) {}

  /** Authoring and review dates, as written in the YAML. */
  public record Revision(String authoredAt, String lastReviewed) {}
}

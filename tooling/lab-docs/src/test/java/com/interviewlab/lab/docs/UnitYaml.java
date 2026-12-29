package com.interviewlab.lab.docs;

import java.util.ArrayList;
import java.util.List;

/** Test helper: a complete, valid {@code unit.yaml} with the fields a navigation test cares about. */
final class UnitYaml {

  private final String id;
  private String title;
  private String domain = "data-structures";
  private final List<String> prerequisites = new ArrayList<>();
  private List<String> objectives = List.of("Explain something");
  private List<String> competencies = List.of("implementation");
  private List<String> patterns = List.of();
  private String docs = "README.md";
  private String assessment = "assessment.md";

  private UnitYaml(String id) {
    this.id = id;
    this.title = "Title of " + id;
  }

  static UnitYaml of(String id) {
    return new UnitYaml(id);
  }

  UnitYaml title(String value) {
    title = value;
    return this;
  }

  UnitYaml domain(String value) {
    domain = value;
    return this;
  }

  UnitYaml requires(String... ids) {
    prerequisites.addAll(List.of(ids));
    return this;
  }

  UnitYaml objectives(String... values) {
    objectives = List.of(values);
    return this;
  }

  UnitYaml competencies(String... values) {
    competencies = List.of(values);
    return this;
  }

  UnitYaml patterns(String... values) {
    patterns = List.of(values);
    return this;
  }

  UnitYaml docs(String value) {
    docs = value;
    return this;
  }

  UnitYaml assessment(String value) {
    assessment = value;
    return this;
  }

  /** Every value is written as a single-quoted YAML string, so any text survives. */
  private static String quoted(String value) {
    return "'" + value.replace("'", "''") + "'";
  }

  private static String list(List<String> values) {
    if (values.isEmpty()) {
      return "[]";
    }
    StringBuilder b = new StringBuilder();
    for (String value : values) {
      b.append("\n  - ").append(quoted(value));
    }
    return b.toString();
  }

  String text() {
    return """
        schemaVersion: 1
        id: %s
        title: %s
        domain: %s
        level: foundation
        topic: arrays
        subtopic: fundamentals
        order: 10
        prerequisites: %s
        objectives: %s
        competencies: %s
        effort: 2h
        exercises:
          - %s
        patterns: %s
        docs: %s
        hints: hints/
        assessment: %s
        infrastructure: []
        starter:
          mainRoot: modules/m/src/main/java
          package: fixture.pkg
        tests:
          selectors:
            - fixture.pkg.XTest
        reference:
          overlay: reference-solutions/m/src/main/java
          required: true
        revision:
          authoredAt: 2026-12-29
          lastReviewed: 2026-12-30
        curriculumVersion: 1
        """.formatted(
            quoted(id), quoted(title), domain, list(prerequisites), list(objectives), list(competencies), quoted(id + "-E1"), list(patterns), docs, assessment);
  }

  /** Writes this unit into a fixture, in {@code curriculum/<dir>}, with a README and an assessment. */
  void into(RepoFixture repo, String dirUnderCurriculum) throws java.io.IOException {
    String dir = "curriculum/" + dirUnderCurriculum;
    repo.write(dir + "/unit.yaml", text());
    repo.write(dir + "/" + docs, "# Unit " + id + "\n\nBody of " + id + ".\n");
    repo.write(dir + "/" + assessment, "# Assessment " + id + "\n\nTasks.\n");
  }
}

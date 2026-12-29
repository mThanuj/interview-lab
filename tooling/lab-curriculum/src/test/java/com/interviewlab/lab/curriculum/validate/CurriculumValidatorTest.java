package com.interviewlab.lab.curriculum.validate;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CurriculumValidatorTest {

  static final String UNIT =
      "010-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics";

  @TempDir Path repo;

  /** A valid unit's metadata. Tests change it with String.replace or append blocks. */
  static String yaml(String id, int order, String prerequisites) {
    return """
        schemaVersion: 1
        id: %s
        title: Array basics
        domain: data-structures
        level: foundation
        topic: arrays
        subtopic: fundamentals
        order: %d
        prerequisites: %s
        objectives:
          - Explain array indexing
        competencies:
          - implementation
        effort: 2h
        exercises: []
        patterns: []
        docs: README.md
        hints: hints/
        assessment: assessment.md
        infrastructure: []
        revision:
          authoredAt: 2026-12-28
          lastReviewed: 2026-12-28
        curriculumVersion: 1
        """
        .formatted(id, order, prerequisites);
  }

  static String validYaml() {
    return yaml("DS-ARRAY-001", 10, "[]");
  }

  /** Writes a unit's metadata plus the docs and five hint files a valid unit needs. */
  Path writeUnit(String relDir, String unitYaml) throws IOException {
    Path dir = repo.resolve("curriculum").resolve(relDir);
    Files.createDirectories(dir.resolve("hints"));
    Files.writeString(dir.resolve("unit.yaml"), unitYaml);
    Files.writeString(dir.resolve("README.md"), "# Array basics\n\nSee [the assessment](assessment.md).\n");
    Files.writeString(dir.resolve("assessment.md"), "# Assessment\n");
    for (int i = 1; i <= 5; i++) {
      Files.writeString(dir.resolve("hints/" + i + ".md"), "Hint " + i + "\n");
    }
    return dir;
  }

  List<String> codes() throws IOException {
    return CurriculumValidator.validate(repo).stream().map(Violation::code).toList();
  }

  @Test
  void validUnitHasNoViolations() throws IOException {
    writeUnit(UNIT, validYaml());

    assertThat(CurriculumValidator.validate(repo)).isEmpty();
  }

  @Test
  void missingCurriculumDirectoryHasNoViolations() throws IOException {
    assertThat(CurriculumValidator.validate(repo)).isEmpty();
  }

  @Test
  void rejectsMalformedId() throws IOException {
    writeUnit(UNIT, yaml("ds-array-001", 10, "[]"));

    assertThat(codes()).contains("INVALID_ID");
  }

  @Test
  void acceptsTheCapstonePrefix() throws IOException {
    writeUnit(UNIT, yaml("CAP-KV-001", 10, "[]"));

    assertThat(codes()).doesNotContain("INVALID_ID");
  }

  @Test
  void theReadmeListsExactlyTheDomainCodesTheIdPatternAccepts() throws IOException {
    java.nio.file.Path root = java.nio.file.Path.of("").toAbsolutePath();
    while (root != null && !Files.isRegularFile(root.resolve("curriculum/README.md"))) {
      root = root.getParent();
    }
    assertThat(root).as("the repository root").isNotNull();
    String table = Files.readString(root.resolve("curriculum/README.md"));
    java.util.Set<String> documented = new java.util.TreeSet<>();
    java.util.regex.Matcher row = java.util.regex.Pattern.compile("\\| ([A-Z]{2,4}) \\| [^|]+(?:\\| ([A-Z]{2,4}) \\| [^|]+)?\\|").matcher(table);
    while (row.find()) {
      documented.add(row.group(1));
      if (row.group(2) != null) {
        documented.add(row.group(2));
      }
    }
    java.util.regex.Matcher group = java.util.regex.Pattern.compile("^\\(([A-Z|]+)\\)").matcher(CurriculumValidator.ID.pattern());
    assertThat(group.find()).isTrue();
    java.util.Set<String> accepted = new java.util.TreeSet<>(java.util.List.of(group.group(1).split("\\|")));

    assertThat(documented).isEqualTo(accepted);
  }

  @Test
  void rejectsDuplicateIds() throws IOException {
    writeUnit(UNIT, validYaml());
    writeUnit(
        "010-data-structures/010-foundation/010-arrays/010-fundamentals/020-array-more",
        yaml("DS-ARRAY-001", 20, "[]"));

    assertThat(codes()).contains("DUP_ID");
  }

  @Test
  void rejectsDuplicateSiblingOrder() throws IOException {
    writeUnit(UNIT, validYaml());
    writeUnit(
        "010-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-advanced",
        yaml("DS-ARRAY-002", 10, "[]"));

    assertThat(codes()).contains("DUP_ORDER");
  }

  @Test
  void rejectsUnknownPrerequisite() throws IOException {
    writeUnit(UNIT, yaml("DS-ARRAY-001", 10, "[DS-ARRAY-999]"));

    assertThat(codes()).containsExactly("UNKNOWN_PREREQ");
  }

  @Test
  void rejectsPrerequisiteCycle() throws IOException {
    writeUnit(UNIT, yaml("DS-ARRAY-001", 10, "[DS-ARRAY-002]"));
    writeUnit(
        "010-data-structures/010-foundation/010-arrays/010-fundamentals/020-array-b",
        yaml("DS-ARRAY-002", 20, "[DS-ARRAY-001]"));

    assertThat(codes()).contains("CYCLE");
  }

  @Test
  void unitDownstreamOfCycleIsUnreachable() throws IOException {
    writeUnit(UNIT, yaml("DS-ARRAY-001", 10, "[DS-ARRAY-002]"));
    writeUnit(
        "010-data-structures/010-foundation/010-arrays/010-fundamentals/020-array-b",
        yaml("DS-ARRAY-002", 20, "[DS-ARRAY-001]"));
    writeUnit(
        "010-data-structures/010-foundation/010-arrays/010-fundamentals/030-array-c",
        yaml("DS-ARRAY-003", 30, "[DS-ARRAY-001]"));

    assertThat(codes()).contains("CYCLE", "UNREACHABLE");
  }

  @Test
  void rejectsMissingDocumentation() throws IOException {
    Path dir = writeUnit(UNIT, validYaml());
    Files.delete(dir.resolve("README.md"));

    assertThat(codes()).containsExactly("MISSING_DOC");
  }

  @Test
  void rejectsMissingHintFile() throws IOException {
    Path dir = writeUnit(UNIT, validYaml());
    Files.delete(dir.resolve("hints/3.md"));

    assertThat(codes()).containsExactly("MISSING_HINTS");
  }

  @Test
  void rejectsUnitDirectoryPrefixThatDoesNotMatchOrder() throws IOException {
    writeUnit(
        "010-data-structures/010-foundation/010-arrays/010-fundamentals/020-array-basics",
        validYaml());

    assertThat(codes()).contains("DIR_ORDER_MISMATCH");
  }

  @Test
  void rejectsTopicDirectoryThatDoesNotMatchMetadata() throws IOException {
    writeUnit(
        "010-data-structures/010-foundation/010-stacks/010-fundamentals/010-array-basics",
        validYaml());

    assertThat(codes()).contains("DIR_NAME_MISMATCH");
  }

  @Test
  void rejectsUnitNotAtFiveLevelLayout() throws IOException {
    writeUnit("010-data-structures/010-foundation/010-arrays/010-array-basics", validYaml());

    assertThat(codes()).contains("BAD_LAYOUT");
  }

  @Test
  void rejectsMalformedEffort() throws IOException {
    writeUnit(UNIT, validYaml().replace("effort: 2h", "effort: two hours"));

    assertThat(codes()).containsExactly("INVALID_META");
  }

  @Test
  void rejectsUnknownCompetency() throws IOException {
    writeUnit(UNIT, validYaml().replace("- implementation", "- magic"));

    assertThat(codes()).containsExactly("INVALID_META");
  }

  @Test
  void rejectsUnknownInfrastructure() throws IOException {
    writeUnit(UNIT, validYaml().replace("infrastructure: []", "infrastructure: [carrier-pigeon]"));

    assertThat(codes()).containsExactly("INVALID_META");
  }

  @Test
  void rejectsUnknownMetadataField() throws IOException {
    writeUnit(UNIT, validYaml() + "colour: red\n");

    assertThat(codes()).containsExactly("INVALID_META");
  }

  @Test
  void rejectsStarterPathThatDoesNotExist() throws IOException {
    writeUnit(
        UNIT,
        validYaml() + "starter:\n  mainRoot: modules/missing/src/main/java\n  package: com.x\n");

    // A unit with a starter also needs verification.yaml, so MISSING_VERIFICATION is expected too.
    assertThat(codes()).containsExactlyInAnyOrder("MISSING_PATH", "MISSING_VERIFICATION");
  }

  @Test
  void rejectsRequiredReferenceOverlayThatDoesNotExist() throws IOException {
    writeUnit(
        UNIT,
        validYaml() + "reference:\n  overlay: reference-solutions/missing\n  required: true\n");

    assertThat(codes()).containsExactly("MISSING_REFERENCE");
  }

  @Test
  void rejectsBrokenRelativeLink() throws IOException {
    Path dir = writeUnit(UNIT, validYaml());
    Files.writeString(dir.resolve("README.md"), "See [notes](missing.md).\n");

    assertThat(codes()).containsExactly("BROKEN_LINK");
  }

  @Test
  void ignoresExternalLinksAndAnchors() throws IOException {
    Path dir = writeUnit(UNIT, validYaml());
    Files.writeString(dir.resolve("README.md"), "[site](https://example.com) [top](#top)\n");

    assertThat(CurriculumValidator.validate(repo)).isEmpty();
  }

  @Test
  void ignoresTemplateDirectories() throws IOException {
    Path template = repo.resolve("curriculum/_templates/unit");
    Files.createDirectories(template);
    Files.writeString(template.resolve("unit.yaml"), "not: [valid\n");

    assertThat(CurriculumValidator.validate(repo)).isEmpty();
  }
}

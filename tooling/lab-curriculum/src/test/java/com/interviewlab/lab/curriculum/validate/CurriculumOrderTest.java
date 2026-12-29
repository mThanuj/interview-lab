package com.interviewlab.lab.curriculum.validate;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.load.CurriculumOrder;
import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Independent Review 004, F-018: units are ordered by the curriculum's own numbered directories
 * (domain, level, topic, subtopic) and the unit's {@code order}, never by their identifiers, and the
 * result does not depend on the order the filesystem lists them in.
 */
class CurriculumOrderTest {

  @TempDir Path repo;

  /** Writes a unit at {@code domain/level/topic/subtopic/NNN-name}, with metadata matching the path. */
  private void unit(String id, String domain, String level, String topic, String subtopic, int order) throws IOException {
    String yaml =
        CurriculumValidatorTest.yaml(id, order, "[]")
            .replace("domain: data-structures", "domain: " + name(domain))
            .replace("level: foundation", "level: " + name(level))
            .replace("topic: arrays", "topic: " + name(topic))
            .replace("subtopic: fundamentals", "subtopic: " + name(subtopic));
    Path dir =
        repo.resolve("curriculum").resolve(domain).resolve(level).resolve(topic).resolve(subtopic)
            .resolve(String.format("%03d-unit", order));
    Files.createDirectories(dir.resolve("hints"));
    Files.writeString(dir.resolve("unit.yaml"), yaml);
    Files.writeString(dir.resolve("README.md"), "# U\n");
    Files.writeString(dir.resolve("assessment.md"), "# A\n");
    for (int i = 1; i <= 5; i++) {
      Files.writeString(dir.resolve("hints/" + i + ".md"), "h\n");
    }
  }

  private static String name(String dir) {
    return dir.substring(4);
  }

  private List<String> ids(List<LoadedUnit> units) {
    return units.stream().map(u -> u.metadata().id()).toList();
  }

  private List<LoadedUnit> loaded() throws IOException {
    return UnitLoader.load(repo.resolve("curriculum")).units();
  }

  private List<String> codes() throws IOException {
    return CurriculumValidator.validate(repo).stream().map(Violation::code).toList();
  }

  /** Eight units over two domains, four levels, several topics and subtopics, with scrambled IDs. */
  private void sampleCurriculum() throws IOException {
    String ds = "020-data-structures";
    String al = "030-algorithms";
    unit("DS-ZZZ-001", ds, "010-foundation", "010-arrays", "010-fundamentals", 10);
    unit("DS-AAA-001", ds, "010-foundation", "010-arrays", "010-fundamentals", 20);
    unit("DS-MMM-005", ds, "010-foundation", "010-arrays", "020-traversal", 10);
    unit("DS-BBB-002", ds, "010-foundation", "020-lists", "010-singly", 10);
    unit("DS-CCC-003", ds, "020-intermediate", "010-trees", "010-binary", 10);
    unit("DS-DDD-004", ds, "030-advanced", "010-graphs", "010-search", 10);
    unit("DS-EEE-006", ds, "040-capstone", "010-systems", "010-design", 10);
    unit("AL-AAA-001", al, "010-foundation", "010-sorting", "010-basic", 10);
  }

  private static final List<String> EXPECTED =
      List.of("DS-ZZZ-001", "DS-AAA-001", "DS-MMM-005", "DS-BBB-002", "DS-CCC-003", "DS-DDD-004", "DS-EEE-006", "AL-AAA-001");

  @Test
  void unitsFollowDomainLevelTopicSubtopicAndOrderNotTheirIds() throws IOException {
    sampleCurriculum();
    assertThat(ids(loaded())).isEqualTo(EXPECTED);
  }

  @Test
  void theOrderDoesNotDependOnTheOrderUnitsAreDiscovered() throws IOException {
    sampleCurriculum();
    List<LoadedUnit> base = loaded();
    Random random = new Random(20261229L);
    for (int round = 0; round < 50; round++) {
      List<LoadedUnit> shuffled = new ArrayList<>(base);
      Collections.shuffle(shuffled, random);
      assertThat(ids(CurriculumOrder.sort(shuffled, repo.resolve("curriculum")))).isEqualTo(EXPECTED);
    }
  }

  @Test
  void prefixesAreComparedAsNumbersNotText() throws IOException {
    // 100 sorts before 20 as text; the curriculum means 20 before 100.
    unit("DS-AAA-001", "020-data-structures", "010-foundation", "100-late", "010-x", 10);
    unit("DS-BBB-001", "020-data-structures", "010-foundation", "020-early", "010-x", 10);
    assertThat(ids(loaded())).containsExactly("DS-BBB-001", "DS-AAA-001");
  }

  @Test
  void theValidCurriculumHasNoViolations() throws IOException {
    sampleCurriculum();
    assertThat(codes()).doesNotContain("AMBIGUOUS_ORDER", "LEVEL_ORDER_MISMATCH", "DUP_ORDER", "DIR_ORDER_MISMATCH");
  }

  // ---- ambiguous or conflicting ordering metadata

  @Test
  void twoTopicsWithTheSamePrefixUnderOneLevelAreAmbiguous() throws IOException {
    unit("DS-AAA-001", "020-data-structures", "010-foundation", "010-arrays", "010-x", 10);
    unit("DS-BBB-001", "020-data-structures", "010-foundation", "010-lists", "010-x", 10);
    assertThat(codes()).contains("AMBIGUOUS_ORDER");
  }

  @Test
  void twoSubtopicsLevelsAndDomainsWithTheSamePrefixAreAmbiguous() throws IOException {
    unit("DS-AAA-001", "020-data-structures", "010-foundation", "010-arrays", "010-x", 10);
    unit("DS-BBB-001", "020-data-structures", "010-foundation", "010-arrays", "010-y", 10);
    assertThat(codes()).contains("AMBIGUOUS_ORDER");

    unit("DS-CCC-001", "020-data-structures", "020-intermediate", "010-trees", "010-z", 10);
    unit("DS-DDD-001", "020-data-structures", "020-advanced", "010-trees", "010-z", 10);
    assertThat(CurriculumValidator.validate(repo)).filteredOn(v -> v.code().equals("AMBIGUOUS_ORDER")).hasSizeGreaterThanOrEqualTo(2);

    unit("AL-AAA-001", "030-algorithms", "010-foundation", "010-sorting", "010-basic", 10);
    unit("AL-BBB-001", "030-searching", "010-foundation", "010-search", "010-basic", 10);
    assertThat(CurriculumValidator.validate(repo)).filteredOn(v -> v.code().equals("AMBIGUOUS_ORDER") && v.message().contains("domain")).isNotEmpty();
  }

  @Test
  void theSameDirectoryIsNeverAmbiguousWithItself() throws IOException {
    unit("DS-AAA-001", "020-data-structures", "010-foundation", "010-arrays", "010-x", 10);
    unit("DS-BBB-001", "020-data-structures", "010-foundation", "010-arrays", "010-x", 20);
    assertThat(codes()).doesNotContain("AMBIGUOUS_ORDER");
  }

  @Test
  void levelsMustFollowFoundationIntermediateAdvancedCapstone() throws IOException {
    unit("DS-AAA-001", "020-data-structures", "010-advanced", "010-arrays", "010-x", 10);
    unit("DS-BBB-001", "020-data-structures", "020-foundation", "010-arrays", "010-x", 10);
    assertThat(CurriculumValidator.validate(repo))
        .filteredOn(v -> v.code().equals("LEVEL_ORDER_MISMATCH"))
        .isNotEmpty()
        .allSatisfy(v -> assertThat(v.message()).contains("foundation").contains("advanced"));
  }

  @Test
  void levelPrefixesMayHaveGapsAsLongAsTheProgressionHolds() throws IOException {
    unit("DS-AAA-001", "020-data-structures", "010-foundation", "010-arrays", "010-x", 10);
    unit("DS-BBB-001", "020-data-structures", "050-capstone", "010-arrays", "010-x", 10);
    assertThat(codes()).doesNotContain("LEVEL_ORDER_MISMATCH");
  }

  @Test
  void aUnitWhoseDirectoryPrefixContradictsItsOrderIsStillReported() throws IOException {
    unit("DS-AAA-001", "020-data-structures", "010-foundation", "010-arrays", "010-x", 10);
    Path yaml = repo.resolve("curriculum/020-data-structures/010-foundation/010-arrays/010-x/010-unit/unit.yaml");
    Files.writeString(yaml, Files.readString(yaml).replace("order: 10", "order: 20"));
    assertThat(codes()).contains("DIR_ORDER_MISMATCH");
  }

  @Test
  void aUnitOutsideTheFiveLevelLayoutSortsLastAndDeterministically() throws IOException {
    sampleCurriculum();
    Path odd = repo.resolve("curriculum/010-odd/DS-QQQ-009/unit.yaml");
    Files.createDirectories(odd.getParent());
    Files.writeString(odd, CurriculumValidatorTest.yaml("DS-QQQ-009", 10, "[]"));
    List<String> ids = ids(loaded());
    assertThat(ids).hasSize(9);
    assertThat(ids.get(8)).isEqualTo("DS-QQQ-009");
    assertThat(codes()).contains("BAD_LAYOUT");
  }

  @Test
  void unitsWithEqualKeysAreOrderedByTheirPathNotTheirIds() throws IOException {
    // Both are outside the five-level layout, so their keys are equal; the path decides, not the id.
    Path first = repo.resolve("curriculum/010-odd/a-first/unit.yaml");
    Path second = repo.resolve("curriculum/010-odd/b-second/unit.yaml");
    Files.createDirectories(first.getParent());
    Files.createDirectories(second.getParent());
    Files.writeString(first, CurriculumValidatorTest.yaml("DS-ZZZ-009", 10, "[]"));
    Files.writeString(second, CurriculumValidatorTest.yaml("DS-AAA-009", 10, "[]"));
    List<LoadedUnit> base = loaded();
    Random random = new Random(7L);
    for (int round = 0; round < 10; round++) {
      List<LoadedUnit> shuffled = new ArrayList<>(base);
      Collections.shuffle(shuffled, random);
      assertThat(ids(CurriculumOrder.sort(shuffled, repo.resolve("curriculum")))).containsExactly("DS-ZZZ-009", "DS-AAA-009");
    }
  }
}

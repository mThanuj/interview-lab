package com.interviewlab.lab.curriculum.validate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UnitTestPlanTest {

  @TempDir Path repo;

  private static String source(String name, String... tags) {
    StringBuilder annotations = new StringBuilder();
    for (String tag : tags) {
      annotations.append("@org.junit.jupiter.api.Tag(\"").append(tag).append("\")\n");
    }
    return "package p;\n" + annotations + "class " + name + " { @org.junit.jupiter.api.Test void t() {} }\n";
  }

  private UnitMetadata unit(String... selectors) throws IOException {
    Path dir = repo.resolve("curriculum/020-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics");
    Files.createDirectories(dir.resolve("hints"));
    StringBuilder list = new StringBuilder();
    for (String s : selectors) {
      list.append("    - ").append(s).append("\n");
    }
    Files.writeString(
        dir.resolve("unit.yaml"),
        CurriculumValidatorTest.yaml("DS-ARRAY-001", 10, "[]")
            + "starter:\n  mainRoot: modules/m/src/main/java\n  package: p\n"
            + "tests:\n  selectors:\n" + list);
    return UnitLoader.load(repo).units().get(0).metadata();
  }

  private void write(String name, String content) throws IOException {
    Path dir = repo.resolve("modules/m/src/test/java/p");
    Files.createDirectories(dir);
    Files.writeString(dir.resolve(name + ".java"), content);
  }

  @Test
  void eachProfileRequiresExactlyTheClassesItRuns() throws IOException {
    write("QuickTest", source("QuickTest", "exercise"));
    write("FullTest", source("FullTest", "exercise", "full"));
    write("StressTest", source("StressTest", "exercise", "stress"));

    UnitTestPlan plan = UnitTestPlan.of(unit("p.QuickTest", "p.FullTest", "p.StressTest"), repo);

    assertThat(UnitTestPlan.classes(plan.quick())).containsExactly("p.QuickTest");
    assertThat(UnitTestPlan.classes(plan.full())).containsExactly("p.QuickTest", "p.FullTest");
    assertThat(UnitTestPlan.classes(plan.stress())).containsExactly("p.StressTest");
  }

  @Test
  void stressClassesAreNeverRequiredByTheCompletionCheck() throws IOException {
    write("StressTest", source("StressTest", "exercise", "stress"));
    write("FullTest", source("FullTest", "exercise", "full"));
    assertThat(UnitTestPlan.classes(UnitTestPlan.of(unit("p.FullTest", "p.StressTest"), repo).full())).doesNotContain("p.StressTest");
  }

  @Test
  void aSelectorWithNoSourceIsAnError() throws IOException {
    UnitMetadata unit = unit("p.GhostTest");
    assertThatThrownBy(() -> UnitTestPlan.of(unit, repo)).isInstanceOf(IOException.class).hasMessageContaining("GhostTest");
  }

  @Test
  void theRealUnitsPlansMatchTheMavenProfiles() throws IOException {
    Path root = Path.of("").toAbsolutePath();
    while (root != null && !Files.isDirectory(root.resolve("curriculum"))) {
      root = root.getParent();
    }
    List<UnitMetadata> units = UnitLoader.load(root.resolve("curriculum")).units().stream().map(u -> u.metadata()).toList();
    UnitMetadata basics = units.stream().filter(u -> u.id().equals("DS-ARRAY-001")).findFirst().orElseThrow();

    UnitTestPlan plan = UnitTestPlan.of(basics, root);

    String pkg = "com.interviewlab.datastructures.l010_foundation.t010_arrays.s010_fundamentals.";
    assertThat(UnitTestPlan.classes(plan.quick())).containsExactly(pkg + "ArrayBasicsTest");
    assertThat(UnitTestPlan.classes(plan.full()))
        .containsExactlyInAnyOrder(pkg + "ArrayBasicsTest", pkg + "ArrayBasicsFullTest", pkg + "ArrayBasicsPropertyTest");
    assertThat(UnitTestPlan.classes(plan.stress())).containsExactly(pkg + "ArrayBasicsStressTest");
    // Method by method: every plain @Test of the published classes, one case each, and the three
    // jqwik properties (ADR-0014), each with its 1000 fixed tries.
    assertThat(plan.full().stream().filter(t -> t.kind() == com.interviewlab.lab.verify.ExpectedTest.Kind.PROPERTY))
        .hasSize(3)
        .allMatch(t -> t.invocations() == 1000 && t.className().endsWith("ArrayBasicsPropertyTest"));
    assertThat(plan.full())
        .allMatch(t -> t.kind() == com.interviewlab.lab.verify.ExpectedTest.Kind.SINGLE || t.kind() == com.interviewlab.lab.verify.ExpectedTest.Kind.PROPERTY);
    assertThat(plan.full().stream().filter(t -> t.className().endsWith("ArrayBasicsTest")).count()).isGreaterThan(5);
  }
}

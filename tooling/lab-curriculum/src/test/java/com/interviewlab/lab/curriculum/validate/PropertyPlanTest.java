package com.interviewlab.lab.curriculum.validate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.interviewlab.lab.curriculum.validate.TestSourceInspector.Inspected;
import com.interviewlab.lab.verify.ExpectedTest;
import com.interviewlab.lab.verify.ExpectedTest.Kind;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * jqwik properties in the plan of required tests (ADR-0014). A property is planned as one required
 * test with its tries fixed in the source; anything that would leave its coverage open (no literal
 * tries or seed, a generation mode that can change the try count) is planned as a dynamic test,
 * which a unit's completion plan rejects. jqwik ignores JUnit's {@code @Tag} and {@code @Disabled},
 * so a jqwik class that uses them would be planned as tagged or disabled while jqwik runs it
 * untagged and enabled: that is refused outright.
 */
class PropertyPlanTest {

  @TempDir Path root;

  private static final String HEAD = "package p;\nimport net.jqwik.api.*;\n";
  private static final String FIXED = "@Property(tries = 1000, seed = \"20261229\", generation = GenerationMode.RANDOMIZED)";

  private void write(String path, String content) throws IOException {
    Path file = root.resolve(path);
    Files.createDirectories(file.getParent());
    Files.writeString(file, content);
  }

  private static String cls(String body) {
    return HEAD + "@Tag(\"exercise\")\n@Tag(\"full\")\nclass PropTest {\n" + body + "\n}\n";
  }

  private List<ExpectedTest> plan(VerificationMode mode) throws IOException {
    return ModuleTestPlan.discover(root, mode);
  }

  // ---- what a property is planned as

  @Test
  void aPropertyWithFixedTriesSeedAndGenerationIsOneRequiredTestWithItsTries() throws IOException {
    write("p/PropTest.java", cls("  " + FIXED + "\n  void holds(@ForAll int x) {}"));

    assertThat(plan(VerificationMode.REFERENCE_VERIFY)).containsExactly(ExpectedTest.property("p.PropTest", "holds", 1000));
    assertThat(plan(VerificationMode.LEARNER_VERIFY)).containsExactly(ExpectedTest.property("p.PropTest", "holds", 1000));
    assertThat(plan(VerificationMode.LEARNER_QUICK)).as("tagged full, so not in the quick tier").isEmpty();
    assertThat(plan(VerificationMode.LEARNER_STRESS)).isEmpty();
  }

  @Test
  void theAttributesMayComeInAnyOrderAndTheGenerationModeMayBeWrittenInSeveralWays() throws IOException {
    write(
        "p/PropTest.java",
        HEAD + "import static net.jqwik.api.GenerationMode.RANDOMIZED;\n@Tag(\"exercise\")\nclass PropTest {\n"
            + "  @Property(seed = \"1\", generation = RANDOMIZED, tries = 7) void a(@ForAll int x) {}\n"
            + "  @Property(generation = net.jqwik.api.GenerationMode.RANDOMIZED, tries = 8, seed = \"2\") void b(@ForAll int x) {}\n"
            + "  @Property(tries = 1_000, seed = \"3\", generation = GenerationMode.RANDOMIZED) void c(@ForAll int x) {}\n}\n");

    assertThat(plan(VerificationMode.REFERENCE_VERIFY))
        .containsExactly(
            ExpectedTest.property("p.PropTest", "a", 7),
            ExpectedTest.property("p.PropTest", "b", 8),
            ExpectedTest.property("p.PropTest", "c", 1000));
  }

  @Test
  void aPropertyWhoseCoverageIsLeftOpenIsPlannedAsDynamicSoACompletionPlanRejectsIt() throws IOException {
    String[] open = {
      "@Property",
      "@Property(tries = 1000, seed = \"1\")",
      "@Property(seed = \"1\", generation = GenerationMode.RANDOMIZED)",
      "@Property(tries = 1000, generation = GenerationMode.RANDOMIZED)",
      "@Property(tries = 0, seed = \"1\", generation = GenerationMode.RANDOMIZED)",
      "@Property(tries = TRIES, seed = \"1\", generation = GenerationMode.RANDOMIZED)",
      "@Property(tries = 1000, seed = SEED, generation = GenerationMode.RANDOMIZED)",
      "@Property(tries = 1000, seed = \"\", generation = GenerationMode.RANDOMIZED)",
      "@Property(tries = 1000, seed = \"  \", generation = GenerationMode.RANDOMIZED)",
      "@Property(tries = 1000, seed = \"1\", generation = GenerationMode.AUTO)",
      "@Property(tries = 1000, seed = \"1\", generation = GenerationMode.EXHAUSTIVE)",
      "@Property(tries = 1000, seed = \"1\", generation = RANDOMIZED_LOOKALIKE)",
    };
    for (String annotation : open) {
      write("p/PropTest.java", cls("  static final int TRIES = 1000;\n  static final String SEED = \"1\";\n  " + annotation + "\n  void holds(@ForAll int x) {}"));

      assertThat(plan(VerificationMode.REFERENCE_VERIFY))
          .as(annotation)
          .containsExactly(ExpectedTest.dynamic("p.PropTest", "holds"));
    }
  }

  @Test
  void aPropertyWithNoForAllParameterIsDynamicBecauseJqwikPrintsNoReportForASingleTry() throws IOException {
    write("p/PropTest.java", cls("  " + FIXED + "\n  void holds() {}"));

    assertThat(plan(VerificationMode.REFERENCE_VERIFY)).containsExactly(ExpectedTest.dynamic("p.PropTest", "holds"));
  }

  @Test
  void anExampleIsOnePlainTest() throws IOException {
    write("p/PropTest.java", cls("  @Example\n  void holds() {}"));

    assertThat(plan(VerificationMode.REFERENCE_VERIFY)).containsExactly(ExpectedTest.single("p.PropTest", "holds"));
  }

  @Test
  void helpersAndNonPropertyMethodsOfAPropertyClassAreNotPlanned() throws IOException {
    write(
        "p/PropTest.java",
        cls("  @Provide Arbitrary<Integer> numbers() { return Arbitraries.integers(); }\n  " + FIXED + "\n  void holds(@ForAll(\"numbers\") int x) {}\n"
            + "  " + FIXED + "\n  private void notRunnable(@ForAll int x) {}\n  " + FIXED + "\n  static void alsoNot(@ForAll int x) {}"));

    assertThat(plan(VerificationMode.REFERENCE_VERIFY)).containsExactly(ExpectedTest.property("p.PropTest", "holds", 1000));
  }

  @Test
  void aMethodLevelTagOfTheJqwikKindSelectsTheProperty() throws IOException {
    write("p/PropTest.java", HEAD + "class PropTest {\n  @Tag(\"exercise\") @Tag(\"stress\") " + FIXED + "\n  void holds(@ForAll int x) {}\n}\n");

    assertThat(plan(VerificationMode.LEARNER_STRESS)).containsExactly(ExpectedTest.property("p.PropTest", "holds", 1000));
    assertThat(plan(VerificationMode.LEARNER_VERIFY)).isEmpty();
  }

  // ---- jqwik ignores JUnit's annotations: refuse the mismatch

  @Test
  void aJqwikClassTaggedWithJUnitsTagIsRefusedBecauseJqwikWouldRunItUntagged() throws IOException {
    for (String imports :
        new String[] {
          "import net.jqwik.api.Property;\nimport net.jqwik.api.ForAll;\nimport net.jqwik.api.GenerationMode;\nimport org.junit.jupiter.api.Tag;\n",
          "import net.jqwik.api.Property;\nimport net.jqwik.api.ForAll;\nimport net.jqwik.api.GenerationMode;\nimport org.junit.jupiter.api.*;\n",
        }) {
      write("p/PropTest.java", "package p;\n" + imports + "@Tag(\"exercise\")\nclass PropTest {\n  " + FIXED + "\n  void holds(@ForAll int x) {}\n}\n");

      assertThatThrownBy(() -> plan(VerificationMode.REFERENCE_VERIFY))
          .as(imports)
          .isInstanceOf(IOException.class)
          .hasMessageContaining("PropTest.java")
          .hasMessageContaining("net.jqwik.api.Tag");
    }
  }

  @Test
  void theFullyQualifiedFormsAreResolvedToo() throws IOException {
    write(
        "p/PropTest.java",
        "package p;\nimport net.jqwik.api.*;\n@org.junit.jupiter.api.Tag(\"exercise\")\nclass PropTest {\n  " + FIXED + "\n  void holds(@ForAll int x) {}\n}\n");
    assertThatThrownBy(() -> plan(VerificationMode.REFERENCE_VERIFY)).isInstanceOf(IOException.class).hasMessageContaining("net.jqwik.api.Tag");

    write(
        "p/PropTest.java",
        "package p;\nimport net.jqwik.api.*;\n@net.jqwik.api.Tag(\"exercise\")\nclass PropTest {\n  " + FIXED + "\n  void holds(@ForAll int x) {}\n}\n");
    assertThat(plan(VerificationMode.REFERENCE_VERIFY)).hasSize(1);
  }

  @Test
  void aMethodLevelJUnitTagInAJqwikClassIsRefusedToo() throws IOException {
    write(
        "p/PropTest.java",
        "package p;\nimport net.jqwik.api.*;\nimport org.junit.jupiter.api.Tag;\nclass PropTest {\n  @Tag(\"exercise\") " + FIXED + "\n  void holds(@ForAll int x) {}\n}\n");

    assertThatThrownBy(() -> plan(VerificationMode.REFERENCE_VERIFY)).isInstanceOf(IOException.class).hasMessageContaining("net.jqwik.api.Tag");
  }

  @Test
  void aTagThatCannotBeResolvedInAJqwikClassIsRefused() throws IOException {
    write("p/PropTest.java", "package p;\nimport net.jqwik.api.Property;\nimport net.jqwik.api.ForAll;\n@Tag(\"exercise\")\nclass PropTest {\n  @Property(tries = 5, seed = \"1\", generation = net.jqwik.api.GenerationMode.RANDOMIZED)\n  void holds(@ForAll int x) {}\n}\n");

    assertThatThrownBy(() -> plan(VerificationMode.REFERENCE_VERIFY)).isInstanceOf(IOException.class).hasMessageContaining("cannot tell");
  }

  @Test
  void aJUnitDisabledOnAJqwikPropertyIsRefusedAndJqwiksOwnDisabledIsPlannedAsDisabled() throws IOException {
    write("p/PropTest.java", cls("  @org.junit.jupiter.api.Disabled " + FIXED + "\n  void holds(@ForAll int x) {}"));
    assertThatThrownBy(() -> plan(VerificationMode.REFERENCE_VERIFY)).isInstanceOf(IOException.class).hasMessageContaining("net.jqwik.api.Disabled");

    write("p/PropTest.java", cls("  @Disabled " + FIXED + "\n  void holds(@ForAll int x) {}"));
    assertThat(plan(VerificationMode.REFERENCE_VERIFY)).as("a disabled property is still required, and skipped").containsExactly(ExpectedTest.property("p.PropTest", "holds", 1000));
    Inspected inspected = TestSourceInspector.inspect(root.resolve("p/PropTest.java"));
    assertThat(inspected.tests()).as("not an executable test").isEmpty();
    assertThat(inspected.classes().get(0).methods().get(0).disabled()).isTrue();
  }

  @Test
  void aJqwikClassMayNotAlsoHoldJUnitTestsBecauseTheirTagsCannotBeShared() throws IOException {
    write("p/PropTest.java", cls("  " + FIXED + "\n  void holds(@ForAll int x) {}\n  @org.junit.jupiter.api.Test void plain() {}"));

    assertThatThrownBy(() -> plan(VerificationMode.REFERENCE_VERIFY))
        .isInstanceOf(IOException.class)
        .hasMessageContaining("PropTest.java")
        .hasMessageContaining("both");
  }

  @Test
  void jqwikGroupsAreRefusedBecauseThePlanCannotListTheirTests() throws IOException {
    write("p/PropTest.java", cls("  @Group class Inner {\n    " + FIXED + "\n    void holds(@ForAll int x) {}\n  }"));

    assertThatThrownBy(() -> plan(VerificationMode.REFERENCE_VERIFY)).isInstanceOf(IOException.class).hasMessageContaining("@Group");
  }

  @Test
  void aPlainJUnitClassKeepsUsingJUnitsTagExactlyAsBefore() throws IOException {
    write("p/PlainTest.java", "package p;\nimport org.junit.jupiter.api.*;\n@Tag(\"exercise\")\nclass PlainTest { @Test void works() {} }\n");

    assertThat(plan(VerificationMode.REFERENCE_VERIFY)).containsExactly(ExpectedTest.single("p.PlainTest", "works"));
  }

  // ---- claims may cite properties

  @Test
  void propertiesAndExamplesAreExecutableTestsForVerificationClaims() throws IOException {
    write("p/PropTest.java", cls("  " + FIXED + "\n  void holds(@ForAll int x) {}\n  @Example void one() {}\n  void helper() {}"));

    assertThat(TestSourceInspector.inspect(root.resolve("p/PropTest.java")).tests()).containsOnlyKeys("holds", "one");
  }

  // ---- the real module

  private static Path repoRoot() {
    Path dir = Path.of("").toAbsolutePath();
    while (dir != null && !Files.isDirectory(dir.resolve("modules"))) {
      dir = dir.getParent();
    }
    return dir;
  }

  @Test
  void theRealModuleHasFivePropertiesEachWithFixedTries() throws IOException {
    Path tests = repoRoot().resolve("modules/020-data-structures/src/test/java");

    List<ExpectedTest> properties =
        ModuleTestPlan.discover(tests, VerificationMode.REFERENCE_VERIFY).stream().filter(t -> t.kind() == Kind.PROPERTY).toList();

    assertThat(properties).hasSize(5).allMatch(t -> t.invocations() == 1000);
    assertThat(ModuleTestPlan.classesOf(properties)).hasSize(2).allMatch(c -> c.endsWith("PropertyTest"));
  }
}

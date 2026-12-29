package com.interviewlab.lab.curriculum.validate;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Independent Review 003, F-015 and F-016: every published exercise test class belongs to exactly
 * one unit (or is declared shared with a reason), sits in that unit's package, is part of the
 * reference verification too, and does not depend on tests whose coverage cannot be established.
 */
class TestOwnershipCheckTest {

  private static final String MODULE = "modules/020-data-structures";
  private static final String TESTS = MODULE + "/src/test/java";

  @TempDir Path repo;

  private static String test(String pkg, String name, String tags, String body) {
    return "package " + pkg + ";\nimport org.junit.jupiter.api.*;\nimport org.junit.jupiter.params.*;\nimport org.junit.jupiter.params.provider.*;\n"
        + tags + "class " + name + " {\n" + body + "\n}\n";
  }

  private static final String EX = "@Tag(\"exercise\")\n";
  private static final String OK = "@Test void works() {}";

  private void unit(String relDir, String id, String pkg, String... selectors) throws IOException {
    Path dir = repo.resolve("curriculum").resolve(relDir);
    Files.createDirectories(dir);
    StringBuilder yaml = new StringBuilder(CurriculumValidatorTest.yaml(id, 10, "[]"));
    yaml.append("starter:\n  mainRoot: ").append(MODULE).append("/src/main/java\n  package: ").append(pkg).append("\n");
    yaml.append("tests:\n  selectors:\n");
    for (String s : selectors) {
      yaml.append("    - ").append(s).append("\n");
    }
    Files.writeString(dir.resolve("unit.yaml"), yaml.toString());
  }

  private void source(String pkg, String name, String content) throws IOException {
    Path file = repo.resolve(TESTS).resolve(pkg.replace('.', '/')).resolve(name + ".java");
    Files.createDirectories(file.getParent());
    Files.writeString(file, content);
  }

  private void shared(String yaml) throws IOException {
    Files.createDirectories(repo.resolve(MODULE));
    Files.writeString(repo.resolve(MODULE + "/shared-tests.yaml"), yaml);
  }

  private List<Violation> check() throws IOException {
    return TestOwnershipChecker.check(UnitLoader.load(repo.resolve("curriculum")).units(), repo);
  }

  private List<String> codes() throws IOException {
    return check().stream().map(Violation::code).toList();
  }

  /** Two well-formed units, each owning one test class in its own package. */
  private void twoUnits() throws IOException {
    unit("a/array-basics", "DS-ARRAY-001", "p.a", "p.a.ATest");
    unit("b/array-traversal", "DS-ARRAY-002", "p.b", "p.b.BTest");
    source("p.a", "ATest", test("p.a", "ATest", EX, OK));
    source("p.b", "BTest", test("p.b", "BTest", EX, OK));
  }

  // ---- valid associations

  @Test
  void everyTestClassOwnedByExactlyOneUnitInItsPackageIsValid() throws IOException {
    twoUnits();
    assertThat(check()).isEmpty();
  }

  @Test
  void helperClassesWithoutTestMethodsNeedNoOwner() throws IOException {
    twoUnits();
    source("p.support", "Matrices", "package p.support;\nfinal class Matrices { static int x() { return 1; } }\n");
    assertThat(check()).isEmpty();
  }

  @Test
  void learnerOnlyTestsUnderSrcTestLearnerAreNotPublishedExerciseTests() throws IOException {
    twoUnits();
    Path learner = repo.resolve(MODULE + "/src/test/learner/java/p/a/MyTest.java");
    Files.createDirectories(learner.getParent());
    Files.writeString(learner, test("p.a", "MyTest", "", OK));
    assertThat(check()).isEmpty();
  }

  // ---- shared tests

  @Test
  void aDeclaredSharedTestWithAReasonIsValidWhereverItLives() throws IOException {
    twoUnits();
    source("p.shared", "ContractTest", test("p.shared", "ContractTest", EX, OK));
    shared("schemaVersion: 1\nshared:\n  - class: p.shared.ContractTest\n    reason: module-wide contract checked once for every unit\n");
    assertThat(check()).isEmpty();
  }

  // ---- unassigned and incorrect associations

  @Test
  void aTestClassNoUnitSelectsIsReported() throws IOException {
    twoUnits();
    source("p.a", "OrphanTest", test("p.a", "OrphanTest", EX, OK));
    assertThat(check()).singleElement().satisfies(v -> {
      assertThat(v.code()).isEqualTo("UNSELECTED_TEST_CLASS");
      assertThat(v.message()).contains("p.a.OrphanTest");
    });
  }

  @Test
  void anUnselectedTestInAModuleWithNoUnitAtAllIsReported() throws IOException {
    twoUnits();
    Path file = repo.resolve("modules/030-algorithms/src/test/java/q/StrayTest.java");
    Files.createDirectories(file.getParent());
    Files.writeString(file, test("q", "StrayTest", EX, OK));
    assertThat(codes()).containsExactly("UNSELECTED_TEST_CLASS");
  }

  @Test
  void aNestedTestClassBelongsToItsOutermostClass() throws IOException {
    twoUnits();
    source(
        "p.a", "ATest",
        "package p.a;\nimport org.junit.jupiter.api.*;\n@Tag(\"exercise\")\nclass ATest {\n  @Test void works() {}\n  @Nested class Inner { @Test void more() {} }\n}\n");
    assertThat(check()).isEmpty();
  }

  @Test
  void aClassSelectedByTwoUnitsIsReported() throws IOException {
    twoUnits();
    unit("c/another", "DS-ARRAY-003", "p.a", "p.a.ATest");
    assertThat(codes()).contains("TEST_SELECTED_BY_MULTIPLE_UNITS");
  }

  @Test
  void aSelectedClassOutsideTheUnitsStarterPackageIsReported() throws IOException {
    twoUnits();
    unit("c/another", "DS-ARRAY-003", "p.c", "p.b.BTest2");
    source("p.b", "BTest2", test("p.b", "BTest2", EX, OK));
    assertThat(codes()).contains("TEST_OUTSIDE_UNIT_PACKAGE");
  }

  @Test
  void aSharedDeclarationNamingNoTestClassIsInvalid() throws IOException {
    twoUnits();
    shared("schemaVersion: 1\nshared:\n  - class: p.nope.GhostTest\n    reason: x\n");
    assertThat(codes()).containsExactly("INVALID_TEST_OWNERSHIP");
  }

  @Test
  void aSharedDeclarationWithoutAReasonIsInvalid() throws IOException {
    twoUnits();
    source("p.shared", "ContractTest", test("p.shared", "ContractTest", EX, OK));
    shared("schemaVersion: 1\nshared:\n  - class: p.shared.ContractTest\n    reason: \"\"\n");
    assertThat(codes()).contains("INVALID_TEST_OWNERSHIP");
  }

  @Test
  void aClassBothSharedAndSelectedIsInvalidBecauseItsOwnerIsAmbiguous() throws IOException {
    twoUnits();
    shared("schemaVersion: 1\nshared:\n  - class: p.a.ATest\n    reason: both\n");
    assertThat(codes()).contains("INVALID_TEST_OWNERSHIP");
  }

  @Test
  void aMalformedSharedFileIsInvalid() throws IOException {
    twoUnits();
    shared("schemaVersion: 1\nshared: [not, objects]\n");
    assertThat(codes()).contains("INVALID_TEST_OWNERSHIP");
    shared("schemaVersion: 2\nshared: []\n");
    assertThat(codes()).contains("INVALID_TEST_OWNERSHIP");
    shared("schemaVersion: 1\nshared: []\nsurprise: true\n");
    assertThat(codes()).contains("INVALID_TEST_OWNERSHIP");
  }

  // ---- learner and reference verification must not diverge

  @Test
  void aSelectedTestWithoutTheExerciseTagRunsForLearnersButNeverAgainstTheReference() throws IOException {
    twoUnits();
    source("p.a", "ATest", test("p.a", "ATest", "", OK));
    assertThat(check()).singleElement().satisfies(v -> {
      assertThat(v.code()).isEqualTo("SELECTED_TEST_NOT_EXERCISE");
      assertThat(v.message()).contains("p.a.ATest#works");
    });
  }

  @Test
  void aTestThatCannotBeParsedIsReportedNotSkipped() throws IOException {
    twoUnits();
    source("p.a", "ATest", "package p.a;\nclass ATest extends Base { @org.junit.jupiter.api.Test void t() {} }\n");
    assertThat(codes()).contains("INVALID_TEST_OWNERSHIP");
  }

  // ---- F-016: completion cannot depend on tests whose coverage is not established

  @Test
  void aDynamicTestInAUnitsFullPlanCannotBeCompletionEvidence() throws IOException {
    twoUnits();
    source("p.a", "ATest", test("p.a", "ATest", EX, "@ParameterizedTest @MethodSource(\"src\") void many(int x) {}\n static java.util.stream.IntStream src() { return java.util.stream.IntStream.of(1); }"));
    assertThat(check()).singleElement().satisfies(v -> {
      assertThat(v.code()).isEqualTo("UNVERIFIABLE_COMPLETION_TEST");
      assertThat(v.message()).contains("p.a.ATest#many").contains("cannot count towards mastery");
    });
  }

  @Test
  void aLiteralParameterizedTestIsCountableSoItIsAcceptedAsCompletionEvidence() throws IOException {
    twoUnits();
    source("p.a", "ATest", test("p.a", "ATest", EX, "@ParameterizedTest @ValueSource(ints = {1, 2}) void many(int x) {}"));
    assertThat(check()).isEmpty();
  }

  @Test
  void aDynamicTestOnlyInTheStressTierDoesNotDecideCompletion() throws IOException {
    twoUnits();
    source(
        "p.a", "AStressTest",
        test("p.a", "AStressTest", EX + "@Tag(\"stress\")\n", "@TestFactory java.util.stream.Stream<DynamicTest> f() { return java.util.stream.Stream.empty(); }"));
    unit("a/array-basics", "DS-ARRAY-001", "p.a", "p.a.ATest", "p.a.AStressTest");
    assertThat(check()).isEmpty();
  }

  // ---- ADR-0014: jqwik properties in a completion plan

  private static String propertyClass(String pkg, String name, String propertyAnnotation) {
    return "package " + pkg + ";\nimport net.jqwik.api.*;\n@Tag(\"exercise\")\n@Tag(\"full\")\nclass " + name + " {\n  "
        + propertyAnnotation + "\n  void holds(@ForAll int x) {}\n}\n";
  }

  @Test
  void aPropertyWithFixedTriesSeedAndGenerationIsAcceptedAsCompletionEvidence() throws IOException {
    twoUnits();
    source("p.a", "ATest", propertyClass("p.a", "ATest", "@Property(tries = 1000, seed = \"20261229\", generation = GenerationMode.RANDOMIZED)"));

    assertThat(check()).isEmpty();
  }

  @Test
  void aPropertyWhoseTriesOrSeedAreNotFixedCannotBeCompletionEvidenceAndTheMessageSaysWhatToWrite() throws IOException {
    twoUnits();
    for (String annotation : new String[] {"@Property", "@Property(tries = 1000)", "@Property(tries = 1000, seed = \"1\")"}) {
      source("p.a", "ATest", propertyClass("p.a", "ATest", annotation));

      assertThat(check()).as(annotation).singleElement().satisfies(v -> {
        assertThat(v.code()).isEqualTo("UNVERIFIABLE_COMPLETION_TEST");
        assertThat(v.message()).contains("p.a.ATest#holds").contains("tries").contains("seed").contains("GenerationMode.RANDOMIZED");
      });
    }
  }

  @Test
  void aPropertyClassTaggedWithJUnitsTagIsReportedAsUnreadableNotSilentlyUntagged() throws IOException {
    twoUnits();
    source(
        "p.a", "ATest",
        "package p.a;\nimport net.jqwik.api.Property;\nimport net.jqwik.api.ForAll;\nimport org.junit.jupiter.api.Tag;\n@Tag(\"exercise\")\nclass ATest {\n"
            + "  @Property(tries = 5, seed = \"1\", generation = net.jqwik.api.GenerationMode.RANDOMIZED)\n  void holds(@ForAll int x) {}\n}\n");

    assertThat(check()).anySatisfy(v -> {
      assertThat(v.code()).isEqualTo("INVALID_TEST_OWNERSHIP");
      assertThat(v.message()).contains("net.jqwik.api.Tag");
    });
  }
}

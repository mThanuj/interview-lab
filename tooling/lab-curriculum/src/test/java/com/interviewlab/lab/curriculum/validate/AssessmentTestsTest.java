package com.interviewlab.lab.curriculum.validate;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.verify.ExpectedTest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Assessment tests (OD-005, G3) are kept apart from every learning tier. They live in their own
 * test source root, {@code src/test/assessment/java}, which only the {@code assessment} profile
 * compiles, and belong to the unit whose starter package contains them, exactly as learner-written
 * tests do. This class pins the mode's tag selection and the ownership rules.
 */
class AssessmentTestsTest {

  private static final String MODULE = "modules/020-data-structures";
  private static final String ROOT = MODULE + "/src/test/assessment/java";

  @TempDir Path repo;

  // ---- the mode

  @Test
  void theAssessmentModeSelectsOnlyAssessmentTaggedTests() {
    assertThat(VerificationMode.ASSESSMENT.selects(Set.of("assessment"))).isTrue();
    assertThat(VerificationMode.ASSESSMENT.selects(Set.of("assessment", "stress"))).isTrue();
    assertThat(VerificationMode.ASSESSMENT.selects(Set.of("exercise"))).isFalse();
    assertThat(VerificationMode.ASSESSMENT.selects(Set.of("exercise", "full"))).isFalse();
    assertThat(VerificationMode.ASSESSMENT.selects(Set.of())).isFalse();
  }

  @Test
  void noLearningModeRunsATestTaggedOnlyAssessmentExceptTheOpenCompletionCheck() {
    Set<String> assessment = Set.of("assessment");
    // Quick, stress, and reference verification each need the exercise tag.
    assertThat(VerificationMode.LEARNER_QUICK.selects(assessment)).isFalse();
    assertThat(VerificationMode.LEARNER_STRESS.selects(assessment)).isFalse();
    assertThat(VerificationMode.REFERENCE_VERIFY.selects(assessment)).isFalse();
    // The completion check has no include filter (Review 001, F-003), so what keeps assessment tests
    // out of it is the separate source root, which learner-verify never compiles. Pin both facts.
    assertThat(VerificationMode.LEARNER_VERIFY.selects(assessment)).isTrue();
    assertThat(AssessmentTests.ROOT).isEqualTo("src/test/assessment/java");
  }

  @Test
  void theModeIsFoundByItsProfileIdAndIsNotALearnerTier() {
    assertThat(VerificationMode.of("assessment")).isEqualTo(VerificationMode.ASSESSMENT);
    assertThat(VerificationMode.ASSESSMENT.mode()).isEqualTo("assessment");
    assertThat(VerificationMode.ASSESSMENT.groups()).isEqualTo("assessment");
    assertThat(VerificationMode.ASSESSMENT.excludedGroups()).isNull();
  }

  // ---- ownership by package

  private void unit(String relDir, String id, int order, String pkg) throws IOException {
    Path dir = repo.resolve("curriculum").resolve(relDir);
    Files.createDirectories(dir);
    Files.writeString(
        dir.resolve("unit.yaml"),
        """
        schemaVersion: 1
        id: %s
        title: A unit
        domain: data-structures
        level: foundation
        topic: arrays
        subtopic: fundamentals
        order: %d
        prerequisites: []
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
        starter:
          mainRoot: %s/src/main/java
          package: %s
        tests:
          selectors:
            - %s.PublishedTest
        revision:
          authoredAt: 2026-12-28
          lastReviewed: 2026-12-28
        curriculumVersion: 1
        """
            .formatted(id, order, MODULE, pkg, pkg));
  }

  private void assessmentTest(String pkg, String name, String header, String body) throws IOException {
    Path file = repo.resolve(ROOT).resolve(pkg.replace('.', '/')).resolve(name + ".java");
    Files.createDirectories(file.getParent());
    Files.writeString(
        file, "package " + pkg + ";\nimport org.junit.jupiter.api.*;\n" + header + "\nclass " + name + " {\n" + body + "\n}\n");
  }

  private static final String TAGGED = "@Tag(\"assessment\")";
  private static final String TEST = "@Test void works() {}";

  private UnitMetadata unit(String id) throws IOException {
    return UnitLoader.load(repo.resolve("curriculum")).units().stream()
        .map(LoadedUnit::metadata)
        .filter(u -> u.id().equals(id))
        .findFirst()
        .orElseThrow();
  }

  private void twoUnits() throws IOException {
    unit("a/010-one", "DS-ARRAY-001", 10, "p.a");
    unit("b/010-two", "DS-ARRAY-002", 10, "p.b");
  }

  @Test
  void aUnitWithoutAnAssessmentDirectoryHasNoAutomatedAssessment() throws IOException {
    twoUnits();
    AssessmentTests.Owned owned = AssessmentTests.forUnit(unit("DS-ARRAY-001"), repo);
    assertThat(owned.hasTests()).isFalse();
    assertThat(owned.tests()).isEmpty();
    assertThat(owned.classes()).isEmpty();
    assertThat(owned.problems()).isEmpty();
  }

  @Test
  void aTaggedClassInAUnitsPackageBelongsToThatUnitOnly() throws IOException {
    twoUnits();
    assessmentTest("p.a", "AAssessmentTest", TAGGED, TEST);
    assessmentTest("p.b", "BAssessmentTest", TAGGED, TEST);
    AssessmentTests.Owned a = AssessmentTests.forUnit(unit("DS-ARRAY-001"), repo);
    assertThat(a.hasTests()).isTrue();
    assertThat(a.classes()).containsExactly("p.a.AAssessmentTest");
    assertThat(a.tests()).containsExactly(ExpectedTest.single("p.a.AAssessmentTest", "works"));
    assertThat(AssessmentTests.forUnit(unit("DS-ARRAY-002"), repo).classes()).containsExactly("p.b.BAssessmentTest");
  }

  @Test
  void subPackagesBelongToTheUnitAndASiblingPrefixDoesNot() throws IOException {
    twoUnits();
    assessmentTest("p.a.deeper", "DeepAssessmentTest", TAGGED, TEST);
    assessmentTest("p.ab", "LookalikeAssessmentTest", TAGGED, TEST);
    assertThat(AssessmentTests.forUnit(unit("DS-ARRAY-001"), repo).classes()).containsExactly("p.a.deeper.DeepAssessmentTest");
  }

  @Test
  void theMethodLevelTagAloneAlsoCounts() throws IOException {
    twoUnits();
    assessmentTest("p.a", "MixedTest", "", "@Test @Tag(\"assessment\") void tagged() {}");
    assertThat(AssessmentTests.forUnit(unit("DS-ARRAY-001"), repo).tests())
        .containsExactly(ExpectedTest.single("p.a.MixedTest", "tagged"));
  }

  @Test
  void repeatedAndNestedTestsKeepTheirKindsInThePlan() throws IOException {
    twoUnits();
    assessmentTest(
        "p.a",
        "ShapesTest",
        TAGGED,
        "@RepeatedTest(3) void three() {}\n@Nested class Inner { @Test void inside() {} }");
    List<ExpectedTest> tests = AssessmentTests.forUnit(unit("DS-ARRAY-001"), repo).tests();
    assertThat(tests)
        .containsExactlyInAnyOrder(
            ExpectedTest.repeated("p.a.ShapesTest", "three", 3), ExpectedTest.single("p.a.ShapesTest$Inner", "inside"));
    assertThat(AssessmentTests.forUnit(unit("DS-ARRAY-001"), repo).classes()).containsExactly("p.a.ShapesTest");
  }

  @Test
  void aClassWithTestsThatIsNotTaggedAssessmentIsAProblemBecauseItWouldNeverRun() throws IOException {
    twoUnits();
    assessmentTest("p.a", "ForgotTheTagTest", "", TEST);
    assessmentTest("p.a", "ExerciseTaggedTest", "@Tag(\"exercise\")", TEST);
    AssessmentTests.Owned owned = AssessmentTests.forUnit(unit("DS-ARRAY-001"), repo);
    assertThat(owned.problems())
        .anySatisfy(p -> assertThat(p).contains("ForgotTheTagTest").contains("assessment"))
        .anySatisfy(p -> assertThat(p).contains("ExerciseTaggedTest").contains("assessment"));
    assertThat(owned.tests()).isEmpty();
  }

  @Test
  void aClassThatClaimsAnotherPackageThanItsDirectoryIsAProblem() throws IOException {
    twoUnits();
    Path file = repo.resolve(ROOT).resolve("p/a/SneakyTest.java");
    Files.createDirectories(file.getParent());
    Files.writeString(file, "package p.b;\nimport org.junit.jupiter.api.*;\n" + TAGGED + "\nclass SneakyTest { " + TEST + " }\n");
    AssessmentTests.Owned owned = AssessmentTests.forUnit(unit("DS-ARRAY-001"), repo);
    assertThat(owned.problems()).singleElement().satisfies(p -> assertThat(p).contains("SneakyTest").contains("p.a"));
    assertThat(owned.classes()).isEmpty();
  }

  @Test
  void aClassDeclaringALookalikePackageOfTheUnitsIsAProblemToo() throws IOException {
    twoUnits();
    Path file = repo.resolve(ROOT).resolve("p/a/LookalikeTest.java");
    Files.createDirectories(file.getParent());
    Files.writeString(file, "package p.ab;\nimport org.junit.jupiter.api.*;\n" + TAGGED + "\nclass LookalikeTest { " + TEST + " }\n");
    AssessmentTests.Owned owned = AssessmentTests.forUnit(unit("DS-ARRAY-001"), repo);
    assertThat(owned.problems()).singleElement().satisfies(p -> assertThat(p).contains("LookalikeTest"));
    assertThat(owned.classes()).isEmpty();
  }

  @Test
  void aSourceThatDoesNotParseIsAProblemNotAnEmptyAssessment() throws IOException {
    twoUnits();
    Path file = repo.resolve(ROOT).resolve("p/a/BrokenTest.java");
    Files.createDirectories(file.getParent());
    Files.writeString(file, "package p.a;\nclass BrokenTest { void ( }\n");
    assertThat(AssessmentTests.forUnit(unit("DS-ARRAY-001"), repo).problems())
        .singleElement()
        .satisfies(p -> assertThat(p).contains("BrokenTest.java"));
  }

  @Test
  void helperClassesWithoutTestMethodsAreNotTests() throws IOException {
    twoUnits();
    assessmentTest("p.a", "Helper", TAGGED, "static int util() { return 1; }");
    AssessmentTests.Owned owned = AssessmentTests.forUnit(unit("DS-ARRAY-001"), repo);
    assertThat(owned.hasTests()).isFalse();
    assertThat(owned.problems()).isEmpty();
  }

  @Test
  void assessmentTestsInNoUnitsPackageAreReported() throws IOException {
    twoUnits();
    assessmentTest("p.a", "OwnedTest", TAGGED, TEST);
    assessmentTest("stray", "StrayTest", TAGGED, TEST);
    List<AssessmentTests.Unowned> unowned = AssessmentTests.unowned(List.of(unit("DS-ARRAY-001"), unit("DS-ARRAY-002")), repo);
    assertThat(unowned).singleElement().satisfies(u -> {
      assertThat(u.file().getFileName().toString()).isEqualTo("StrayTest.java");
      assertThat(u.message()).contains("StrayTest.java").contains("no unit");
    });
  }

  @Test
  void aStrayHelperWithoutTestsIsNotReported() throws IOException {
    twoUnits();
    assessmentTest("stray", "StrayHelper", TAGGED, "static int util() { return 1; }");
    assertThat(AssessmentTests.unowned(List.of(unit("DS-ARRAY-001"), unit("DS-ARRAY-002")), repo)).isEmpty();
  }

  @Test
  void aTwoPackageSiblingDoesNotMakeAnotherUnitsTestsUnowned() throws IOException {
    twoUnits();
    assessmentTest("p.a", "OwnedTest", TAGGED, TEST);
    assessmentTest("p.b", "OtherOwnedTest", TAGGED, TEST);
    assertThat(AssessmentTests.unowned(List.of(unit("DS-ARRAY-001"), unit("DS-ARRAY-002")), repo)).isEmpty();
  }
}

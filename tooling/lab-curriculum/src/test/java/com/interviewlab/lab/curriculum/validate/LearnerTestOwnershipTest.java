package com.interviewlab.lab.curriculum.validate;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Independent Review 004, F-017: a learner-written test belongs to exactly one unit, decided by the
 * unit's starter package, so it counts for that unit and cannot affect any other.
 */
class LearnerTestOwnershipTest {

  private static final String MODULE = "modules/020-data-structures";
  private static final String LEARNER = MODULE + "/src/test/learner/java";

  @TempDir Path repo;

  private void unit(String relDir, String id, int order, String pkg) throws IOException {
    Path dir = repo.resolve("curriculum").resolve(relDir);
    Files.createDirectories(dir);
    Files.writeString(
        dir.resolve("unit.yaml"),
        CurriculumValidatorTest.yaml(id, order, "[]")
            + "starter:\n  mainRoot: " + MODULE + "/src/main/java\n  package: " + pkg + "\n"
            + "tests:\n  selectors:\n    - " + pkg + ".PublishedTest\n");
  }

  private void learnerTest(String pkg, String name, String body) throws IOException {
    Path file = repo.resolve(LEARNER).resolve(pkg.replace('.', '/')).resolve(name + ".java");
    Files.createDirectories(file.getParent());
    Files.writeString(file, "package " + pkg + ";\nimport org.junit.jupiter.api.*;\nclass " + name + " {\n" + body + "\n}\n");
  }

  private static final String TEST = "@Test void works() {}";

  private List<UnitMetadata> units() throws IOException {
    return UnitLoader.load(repo.resolve("curriculum")).units().stream().map(LoadedUnit::metadata).toList();
  }

  private UnitMetadata unit(String id) throws IOException {
    return units().stream().filter(u -> u.id().equals(id)).findFirst().orElseThrow();
  }

  private void twoUnits() throws IOException {
    unit("a/010-one", "DS-ARRAY-001", 10, "p.a");
    unit("b/010-two", "DS-ARRAY-002", 10, "p.b");
  }

  @Test
  void aLearnerTestInAUnitsPackageBelongsToThatUnitOnly() throws IOException {
    twoUnits();
    learnerTest("p.a", "MineTest", TEST);
    learnerTest("p.b", "OtherTest", TEST);
    assertThat(LearnerTestOwnership.forUnit(unit("DS-ARRAY-001"), repo).classes()).containsExactly("p.a.MineTest");
    assertThat(LearnerTestOwnership.forUnit(unit("DS-ARRAY-002"), repo).classes()).containsExactly("p.b.OtherTest");
  }

  @Test
  void subPackagesBelongToTheUnitToo() throws IOException {
    twoUnits();
    learnerTest("p.a.deeper", "DeepTest", TEST);
    assertThat(LearnerTestOwnership.forUnit(unit("DS-ARRAY-001"), repo).classes()).containsExactly("p.a.deeper.DeepTest");
  }

  @Test
  void aUnitWithNoLearnerTestsOwnsNone() throws IOException {
    twoUnits();
    assertThat(LearnerTestOwnership.forUnit(unit("DS-ARRAY-001"), repo).classes()).isEmpty();
    learnerTest("p.b", "OtherTest", TEST);
    assertThat(LearnerTestOwnership.forUnit(unit("DS-ARRAY-001"), repo).classes()).isEmpty();
  }

  @Test
  void aSiblingPackageWithTheSamePrefixIsNotOwned() throws IOException {
    twoUnits();
    learnerTest("p.ab", "LookalikeTest", TEST);
    assertThat(LearnerTestOwnership.forUnit(unit("DS-ARRAY-001"), repo).classes()).isEmpty();
  }

  @Test
  void helperClassesWithoutTestMethodsAreNotOwnedTests() throws IOException {
    twoUnits();
    learnerTest("p.a", "Helper", "int x() { return 1; }");
    assertThat(LearnerTestOwnership.forUnit(unit("DS-ARRAY-001"), repo).classes()).isEmpty();
  }

  @Test
  void aStressTaggedLearnerTestIsNotPartOfTheFullTier() throws IOException {
    twoUnits();
    learnerTest("p.a", "SlowTest", "@Tag(\"stress\") @Test void slow() {}");
    assertThat(LearnerTestOwnership.forUnit(unit("DS-ARRAY-001"), repo).classes()).isEmpty();
  }

  @Test
  void aTestDeclaringAPackageOutsideItsDirectoryIsAProblemNotSilentlyOwned() throws IOException {
    twoUnits();
    Path file = repo.resolve(LEARNER + "/p/a/SneakyTest.java");
    Files.createDirectories(file.getParent());
    Files.writeString(file, "package p.b;\nimport org.junit.jupiter.api.*;\nclass SneakyTest { " + TEST + " }\n");
    LearnerTestOwnership.Owned owned = LearnerTestOwnership.forUnit(unit("DS-ARRAY-001"), repo);
    assertThat(owned.classes()).isEmpty();
    assertThat(owned.problems()).singleElement().asString().contains("SneakyTest").contains("p.b");
  }

  @Test
  void anUnreadableLearnerTestInThisUnitIsReportedButOneInAnotherUnitIsNot() throws IOException {
    twoUnits();
    Path broken = repo.resolve(LEARNER + "/p/b/BrokenTest.java");
    Files.createDirectories(broken.getParent());
    Files.writeString(broken, "package p.b; class BrokenTest { this is not java");
    assertThat(LearnerTestOwnership.forUnit(unit("DS-ARRAY-001"), repo).problems()).isEmpty();
    assertThat(LearnerTestOwnership.forUnit(unit("DS-ARRAY-002"), repo).problems()).isNotEmpty();
  }

  @Test
  void learnerTestsOutsideEveryUnitsPackageAreListedAsUnowned() throws IOException {
    twoUnits();
    learnerTest("p.a", "MineTest", TEST);
    learnerTest("q.stray", "StrayTest", TEST);
    learnerTest("q.stray", "HelperOnly", "int x() { return 1; }");
    List<LearnerTestOwnership.Unowned> unowned = LearnerTestOwnership.unowned(units(), repo);
    assertThat(unowned).singleElement().satisfies(u -> {
      assertThat(u.file().toString()).endsWith("StrayTest.java");
      assertThat(u.message()).contains("no unit owns it");
    });
  }

  // ---- the validator keeps ownership unambiguous

  @Test
  void twoUnitsOfOneModuleMayNotShareOrNestStarterPackages() throws IOException {
    unit("a/010-one", "DS-ARRAY-001", 10, "p.a");
    unit("b/010-two", "DS-ARRAY-002", 10, "p.a");
    unit("c/010-three", "DS-ARRAY-003", 10, "p.a.inner");
    unit("d/010-four", "DS-ARRAY-004", 10, "p.d");
    List<Violation> found = TestOwnershipChecker.check(UnitLoader.load(repo.resolve("curriculum")).units(), repo);
    assertThat(found).filteredOn(v -> v.code().equals("OVERLAPPING_UNIT_PACKAGE")).hasSizeGreaterThanOrEqualTo(3);
    assertThat(found).filteredOn(v -> v.code().equals("OVERLAPPING_UNIT_PACKAGE")).noneMatch(v -> v.message().contains("DS-ARRAY-004"));
  }

  @Test
  void twoUnitsWithExactlyTheSameStarterPackageOverlap() throws IOException {
    unit("a/010-one", "DS-ARRAY-001", 10, "p.a");
    unit("b/010-two", "DS-ARRAY-002", 10, "p.a");
    List<Violation> found = TestOwnershipChecker.check(UnitLoader.load(repo.resolve("curriculum")).units(), repo);
    assertThat(found).filteredOn(v -> v.code().equals("OVERLAPPING_UNIT_PACKAGE")).isNotEmpty();
  }

  @Test
  void aTestInTheUnitsDirectoryDeclaringALookalikePackageIsAProblem() throws IOException {
    twoUnits();
    Path file = repo.resolve(LEARNER + "/p/a/LookalikeTest.java");
    Files.createDirectories(file.getParent());
    Files.writeString(file, "package p.ab;\nimport org.junit.jupiter.api.*;\nclass LookalikeTest { " + TEST + " }\n");
    LearnerTestOwnership.Owned owned = LearnerTestOwnership.forUnit(unit("DS-ARRAY-001"), repo);
    assertThat(owned.classes()).isEmpty();
    assertThat(owned.problems()).singleElement().asString().contains("LookalikeTest").contains("p.ab");
  }
}

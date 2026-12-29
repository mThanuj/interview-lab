package com.interviewlab.lab.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.progress.Attempt;
import com.interviewlab.lab.progress.MasteryRules;
import com.interviewlab.lab.progress.Outcome;
import com.interviewlab.lab.progress.Profile;
import com.interviewlab.lab.progress.ProgressFile;
import com.interviewlab.lab.progress.ProgressStore;
import com.interviewlab.lab.progress.UnitStatus;
import com.interviewlab.lab.verify.ExpectedTest;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * End-to-end tests of the learner commands against a copy of the real curriculum and the real test
 * sources, with a fake Maven that writes the reports. They are the Independent Review 003, F-013
 * integration tests: whatever a verification produced, progress records it only as the unit, tier,
 * and run it was for.
 */
class LabCliTest extends CliTestBase {

  // ---- F-013: the five required scenarios

  @Test
  void aCorrectlyAssociatedFullLearnerVerificationRecordsCompletion() {
    assertThat(lab(honest(A, "pass", 0), "", "verify", A)).isZero();
    assertThat(stdout()).contains("COMPLETE").contains("recorded in");
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.COMPLETE);
    assertThat(progress().unit(A).attempts()).singleElement().satisfies(a -> {
      assertThat(a.profile()).isEqualTo(Profile.FULL);
      assertThat(a.outcome()).isEqualTo(Outcome.COMPLETE);
    });
  }

  @Test
  void aQuickResultCanNeverBeRecordedAsFullOrCompleteTheUnit() {
    assertThat(lab(honest(A, "pass", 0), "", "test", A)).isZero();
    assertThat(stdout()).contains("does not complete").doesNotContain("recorded as full");
    Attempt attempt = progress().unit(A).attempts().get(0);
    assertThat(attempt.profile()).isEqualTo(Profile.QUICK);
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.IN_PROGRESS);
  }

  @Test
  void quickReportsPresentedAsTheFullRunAreRejectedAndChangeNothing() {
    // Maven was asked for learner-verify but the run wrote the learner-quick reports, tagged as such.
    FakeMaven wrongTier =
        maven(
            inv -> {
              try {
                return new FakeMaven.Run("learner-quick", inv.runId(), FakeMaven.planOf(unit(A), repo, "learner-quick"), "pass", 0);
              } catch (IOException e) {
                throw new IllegalStateException(e);
              }
            });
    // They land in target/learner-quick, so the full tier finds no reports at all.
    assertThat(lab(wrongTier, "", "verify", A)).isEqualTo(4);
    assertThat(stdout()).contains("UNVERIFIED").contains("not recorded");
    assertThat(progress().hasUnit(A)).isFalse();
  }

  @Test
  void aReferenceRunCannotEstablishMastery() {
    // Reports stamped reference-verify but placed where learner-verify reads them.
    FakeMaven reference =
        new FakeMaven(
            repo,
            inv -> {
              try {
                FakeMaven.Run run = new FakeMaven.Run("reference-verify", inv.runId(), FakeMaven.planOf(unit(A), repo, "learner-verify"), "pass", 0);
                return run;
              } catch (IOException e) {
                throw new IllegalStateException(e);
              }
            }) {
          @Override
          public RunResult run(Invocation invocation) throws IOException {
            // Write as reference-verify, then move the reports to the directory the learner tier reads.
            RunResult exit = super.run(new Invocation(invocation.repoRoot(), invocation.moduleDir(), "reference-verify", invocation.runId(), invocation.log(), invocation.testClasses(), invocation.timeouts()));
            Path module = repo.resolve("modules").resolve(invocation.moduleDir()).resolve("target");
            copy(module.resolve("reference-verify"), module.resolve("learner-verify"));
            return exit;
          }
        };
    assertThat(lab(reference, "", "verify", A)).isEqualTo(4);
    assertThat(stdout()).contains("UNVERIFIED");
    assertThat(progress().hasUnit(A)).isFalse();
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.NOT_STARTED);
  }

  @Test
  void oneUnitsVerificationCannotCompleteAnother() throws IOException {
    // `lab verify A` runs, but the build wrote passing reports for B's tests.
    FakeMaven other =
        maven(
            inv -> {
              try {
                return new FakeMaven.Run(inv.mode(), inv.runId(), FakeMaven.planOf(unit(B), repo, inv.mode()), "pass", 0);
              } catch (IOException e) {
                throw new IllegalStateException(e);
              }
            });
    assertThat(lab(other, "", "verify", A)).isEqualTo(4);
    assertThat(stdout()).contains("UNVERIFIED");
    assertThat(progress().hasUnit(A)).isFalse();
    assertThat(progress().hasUnit(B)).isFalse();
  }

  @Test
  void anUnverifiedResultNeverModifiesExistingMastery() {
    assertThat(lab(honest(A, "pass", 0), "", "verify", A)).isZero();
    ProgressFile completed = progress();
    // Maven now dies without writing reports.
    assertThat(lab(maven(inv -> null), "", "verify", A)).isEqualTo(4);
    assertThat(stdout()).contains("UNVERIFIED");
    assertThat(progress()).isEqualTo(completed);
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.COMPLETE);
  }

  // ---- F-017: a unit is verified by its own tests only

  private static final String PKG_A = "com.interviewlab.datastructures.l010_foundation.t010_arrays.s010_fundamentals";
  private static final String PKG_B = "com.interviewlab.datastructures.l010_foundation.t010_arrays.s020_traversal";

  private void learnerTest(String pkg, String name, String body) throws IOException {
    Path file = repo.resolve("modules/020-data-structures/src/test/learner/java").resolve(pkg.replace('.', '/')).resolve(name + ".java");
    Files.createDirectories(file.getParent());
    Files.writeString(file, "package " + pkg + ";\nimport org.junit.jupiter.api.*;\nclass " + name + " {\n" + body + "\n}\n");
  }

  @Test
  void mavenIsToldToRunOnlyTheSelectedUnitsTestsOfTheRequestedTier() {
    FakeMaven quick = honest(A, "pass", 0);
    assertThat(lab(quick, "", "test", A)).isZero();
    assertThat(quick.invocations.get(0).testClasses()).containsExactly(PKG_A + ".ArrayBasicsTest");

    FakeMaven full = honest(A, "pass", 0);
    assertThat(lab(full, "", "verify", A)).isZero();
    assertThat(full.invocations.get(0).testClasses())
        .containsExactlyInAnyOrder(PKG_A + ".ArrayBasicsTest", PKG_A + ".ArrayBasicsFullTest", PKG_A + ".ArrayBasicsPropertyTest");

    FakeMaven stress = honest(A, "pass", 0);
    assertThat(lab(stress, "", "verify", "--stress", A)).isZero();
    assertThat(stress.invocations.get(0).testClasses()).containsExactly(PKG_A + ".ArrayBasicsStressTest");

    for (FakeMaven maven : List.of(quick, full, stress)) {
      assertThat(maven.invocations.get(0).testClasses()).noneMatch(c -> c.startsWith(PKG_B));
    }
  }

  @Test
  void theFullTierAddsTheLearnerTestsTheUnitOwnsAndNothingElse() throws IOException {
    learnerTest(PKG_A, "MineTest", "@Test void works() {}");
    learnerTest(PKG_B, "MyTraversalTest", "@Test void fails() { Assertions.fail(\"mine\"); }");
    FakeMaven maven = honest(A, "pass", 0);
    assertThat(lab(maven, "", "verify", A)).isZero();
    assertThat(maven.invocations.get(0).testClasses())
        .contains(PKG_A + ".MineTest")
        .doesNotContain(PKG_B + ".MyTraversalTest");
    // The quick and stress tiers do not compile learner tests, so they are not asked for.
    FakeMaven quick = honest(A, "pass", 0);
    lab(quick, "", "test", A);
    assertThat(quick.invocations.get(0).testClasses()).noneMatch(c -> c.contains("MineTest"));
  }

  @Test
  void aLearnerTestTheUnitOwnsCountsInItsVerdict() throws IOException {
    learnerTest(PKG_A, "MineTest", "@Test void mine() {}");
    FakeMaven failingLearnerTest =
        maven(
            inv -> {
              try {
                List<ExpectedTest> plan = new java.util.ArrayList<>(FakeMaven.planOf(unit(A), repo, inv.mode()));
                plan.add(ExpectedTest.single(PKG_A + ".MineTest", "mine"));
                return new FakeMaven.Run(inv.mode(), inv.runId(), plan, "pass", 1).failing(PKG_A + ".MineTest");
              } catch (IOException e) {
                throw new IllegalStateException(e);
              }
            });
    assertThat(lab(failingLearnerTest, "", "verify", A)).isEqualTo(3);
    assertThat(stdout()).contains("INCORRECT");
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.IN_PROGRESS);
  }

  @Test
  void learnerTestsInNoUnitsPackageAreIgnoredAndDoctorSaysSo() throws IOException {
    Path stray = repo.resolve("modules/020-data-structures/src/test/learner/java/stray/StrayTest.java");
    Files.createDirectories(stray.getParent());
    Files.writeString(stray, "package stray;\nimport org.junit.jupiter.api.*;\nclass StrayTest { @Test void fails() { Assertions.fail(\"x\"); } }\n");
    FakeMaven maven = honest(A, "pass", 0);
    assertThat(lab(maven, "", "verify", A)).isZero();
    assertThat(maven.invocations.get(0).testClasses()).noneMatch(c -> c.contains("Stray"));
    assertThat(lab("doctor")).isZero();
    assertThat(stdout()).contains("warn").contains("StrayTest.java").contains("no unit owns it");
  }

  @Test
  void aLearnerTestThatClaimsAnotherUnitsPackageStopsTheVerificationBeforeMavenRuns() throws IOException {
    Path sneaky = repo.resolve("modules/020-data-structures/src/test/learner/java").resolve(PKG_A.replace('.', '/')).resolve("SneakyTest.java");
    Files.writeString(sneaky, "package " + PKG_B + ";\nimport org.junit.jupiter.api.*;\nclass SneakyTest { @Test void t() {} }\n");
    FakeMaven maven = honest(A, "pass", 0);
    assertThat(lab(maven, "", "verify", A)).isEqualTo(4);
    assertThat(stderr()).contains("SneakyTest");
    assertThat(maven.invocations).isEmpty();
    assertThat(progress().hasUnit(A)).isFalse();
  }

  @Test
  void verifyingOneUnitNeverTouchesAnotherUnitsProgress() {
    assertThat(lab(honest(B, "pass", 0), "", "verify", B)).isZero();
    ProgressFile before = progress();
    assertThat(lab(honest(A, "wrong", 1), "", "verify", A)).isEqualTo(3);
    assertThat(progress().unit(B)).isEqualTo(before.unit(B));
    assertThat(MasteryRules.status(progress().unit(B))).isEqualTo(UnitStatus.COMPLETE);
    assertThat(progress().unit(A).attempts()).hasSize(1);
  }

  @Test
  void aRunThatCannotNameAnyTestToRunIsRefusedNotRunAsTheWholeModule() throws IOException {
    // A stress plan with no tests would otherwise be an empty filter, which Maven treats as "everything".
    Path stress = repo.resolve("modules/020-data-structures/src/test/java").resolve(PKG_A.replace('.', '/')).resolve("ArrayBasicsStressTest.java");
    Files.delete(stress);
    Files.writeString(
        repo.resolve("curriculum/020-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics/unit.yaml"),
        Files.readString(repo.resolve("curriculum/020-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics/unit.yaml"))
            .replace("    - " + PKG_A + ".ArrayBasicsStressTest\n", ""));
    FakeMaven maven = honest(A, "pass", 0);
    assertThat(lab(maven, "", "verify", "--stress", A)).isEqualTo(4);
    assertThat(maven.invocations).isEmpty();
    assertThat(stderr()).contains("no tests");
  }

  // ---- verdict outcomes and exit codes

  @Test
  void aStubbedSolutionIsIncompleteAndExitsTwo() {
    assertThat(lab(honest(A, "stub", 1), "", "verify", A)).isEqualTo(2);
    assertThat(stdout()).contains("INCOMPLETE");
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.IN_PROGRESS);
  }

  @Test
  void aWrongSolutionIsIncorrectAndExitsThree() {
    assertThat(lab(honest(A, "wrong", 1), "", "verify", A)).isEqualTo(3);
    assertThat(stdout()).contains("INCORRECT");
  }

  @Test
  void aFailedQuickRunAfterACompletionDoesNotUndoIt() {
    assertThat(lab(honest(A, "pass", 0), "", "verify", A)).isZero();
    assertThat(lab(honest(A, "wrong", 1), "", "test", A)).isEqualTo(3);
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.COMPLETE);
  }

  @Test
  void aStressRunIsRecordedAsStressAndNeverChangesStatus() {
    assertThat(lab(honest(A, "pass", 0), "", "verify", "--stress", A)).isZero();
    assertThat(progress().unit(A).attempts()).singleElement().satisfies(a -> assertThat(a.profile()).isEqualTo(Profile.STRESS));
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.IN_PROGRESS);
  }

  @Test
  void eachVerificationGetsAFreshRunIdPassedToMaven() {
    FakeMaven maven = honest(A, "pass", 0);
    lab(maven, "", "test", A);
    lab(maven, "", "test", A);
    assertThat(maven.invocations).extracting(MavenRunner.Invocation::runId).containsExactly("run-1", "run-2");
    assertThat(maven.invocations).allSatisfy(i -> {
      assertThat(i.mode()).isEqualTo("learner-quick");
      assertThat(i.moduleDir()).isEqualTo("020-data-structures");
    });
  }

  // ---- the other commands

  @Test
  void anUnknownUnitIsAUsageError() {
    assertThat(lab("verify", "DS-NOPE-999")).isEqualTo(1);
    assertThat(stderr()).contains("no unit with id DS-NOPE-999");
    assertThat(lab("status", "DS-NOPE-999")).isEqualTo(1);
  }

  @Test
  void anUnknownCommandIsAUsageError() {
    assertThat(lab("frobnicate")).isEqualTo(1);
  }

  @Test
  void listShowsEveryUnitWithItsStatus() {
    assertThat(lab("list")).isZero();
    assertThat(stdout()).contains(A).contains(B).contains("NOT_STARTED");
  }

  @Test
  void listFollowsTheCurriculumOrderNotTheUnitIds() throws IOException {
    // An ID that sorts first alphabetically but sits last in the curriculum (Independent Review 004, F-018).
    Path source = repo.resolve("curriculum/020-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics/unit.yaml");
    Path extra = repo.resolve("curriculum/020-data-structures/010-foundation/010-arrays/030-extra/010-first-by-id/unit.yaml");
    Files.createDirectories(extra.getParent());
    Files.writeString(extra, Files.readString(source).replace("id: DS-ARRAY-001", "id: DS-AAA-001").replace("subtopic: fundamentals", "subtopic: extra"));
    assertThat(lab("list")).isZero();
    List<String> ids = stdout().lines().map(l -> l.split("\\s+")[0]).toList();
    assertThat(ids).containsExactly(A, B, "DS-AAA-001");
  }

  @Test
  void startRecordsTheStartAndPointsAtTheStarterCode() {
    assertThat(lab("start", A)).isZero();
    assertThat(stdout()).contains("modules/020-data-structures/src/main/java").contains("lab verify " + A);
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.IN_PROGRESS);
  }

  @Test
  void hintsAreProgressiveAndMarkLaterAttemptsAssisted() {
    assertThat(lab("hint", A, "3")).isEqualTo(1);
    assertThat(stderr()).contains("view hint 1 first");
    assertThat(lab("hint", A)).isZero();
    assertThat(stdout()).contains("Hint 1 of 5");
    assertThat(lab("hint", A)).isZero();
    assertThat(progress().unit(A).hintLevel()).isEqualTo(2);
    assertThat(lab("hint", A, "1")).isZero();
    assertThat(progress().unit(A).hintLevel()).isEqualTo(2);
    assertThat(lab(honest(A, "pass", 0), "", "verify", A)).isZero();
    assertThat(progress().unit(A).attempts().get(0).assisted()).isTrue();
    assertThat(MasteryRules.completedWithAssistance(progress().unit(A))).isTrue();
  }

  @Test
  void thereAreOnlyFiveHints() {
    for (int i = 0; i < 5; i++) {
      assertThat(lab("hint", A)).isZero();
    }
    assertThat(lab("hint", A)).isEqualTo(1);
    assertThat(stderr()).contains("viewed every hint");
  }

  @Test
  void theSolutionIsOnlyRevealedAfterConfirmation() {
    assertThat(lab(maven(i -> null), "no\n", "solution", A)).isEqualTo(1);
    assertThat(stdout()).contains("not revealed");
    assertThat(progress().unit(A).solutionViewed()).isFalse();
    assertThat(lab(maven(i -> null), "yes\n", "solution", A)).isZero();
    assertThat(stdout()).contains("reference-solutions/020-data-structures/src/main/java");
    assertThat(progress().unit(A).solutionViewed()).isTrue();
    assertThat(lab(maven(i -> null), "", "solution", "--yes", A)).isZero();
  }

  @Test
  void aSolutionPromptWithNoInputIsNotConfirmation() {
    assertThat(lab(maven(i -> null), "", "solution", A)).isEqualTo(1);
    assertThat(progress().unit(A).solutionViewed()).isFalse();
  }

  @Test
  void statusShowsAttemptsAndAssistance() {
    lab("hint", A);
    lab(honest(A, "pass", 0), "", "verify", A);
    assertThat(lab("status", A)).isZero();
    assertThat(stdout()).contains("status: COMPLETE").contains("completed with assistance").contains("FULL").contains("passed=");
  }

  @Test
  void dueListsOnlyCompletedUnitsWhoseRevisionIsDue() {
    assertThat(lab("due")).isZero();
    assertThat(stdout()).contains("nothing is due");
  }

  @Test
  void aCorruptProgressFileIsAnEnvironmentErrorAndIsLeftAlone() throws IOException {
    Files.createDirectories(repo.resolve(".lab"));
    Files.writeString(repo.resolve(".lab/progress.json"), "{not json");
    assertThat(lab("list")).isEqualTo(4);
    assertThat(stderr()).contains("lab:");
    assertThat(Files.readString(repo.resolve(".lab/progress.json"))).isEqualTo("{not json");
  }

  @Test
  void doctorPassesOnTheRealCurriculum() {
    assertThat(lab("doctor")).isZero();
    assertThat(stdout()).contains("ok   curriculum: 0 violation(s)");
  }
}

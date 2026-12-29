package com.interviewlab.lab.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.validate.AssessmentTests;
import com.interviewlab.lab.progress.AssessmentAttempt;
import com.interviewlab.lab.progress.AssessmentRules;
import com.interviewlab.lab.progress.MasteryRules;
import com.interviewlab.lab.progress.Outcome;
import com.interviewlab.lab.progress.ProgressFile;
import com.interviewlab.lab.progress.UnitStatus;
import com.interviewlab.lab.verify.ExpectedTest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * G3 (OD-005): assessment execution through the CLI, kept entirely apart from learning verification.
 * `lab assess` runs a unit's independent assessment tests unaided, in the `assessment` Maven profile,
 * records the result separately from learning completion, keeps assisted and unassisted attempts
 * distinct, and puts the unit in strict mode, in which `lab hint` and `lab solution` refuse.
 */
class AssessmentCliTest extends CliTestBase {

  static final String PKG_A = "com.interviewlab.datastructures.l010_foundation.t010_arrays.s010_fundamentals";
  static final String PKG_B = "com.interviewlab.datastructures.l010_foundation.t010_arrays.s020_traversal";
  static final String CLASS_A = PKG_A + ".ArrayBasicsAssessmentTest";
  static final String CLASS_B = PKG_B + ".ArrayTraversalAssessmentTest";

  private Path assessmentRoot() {
    return repo.resolve("modules/020-data-structures/src/test/assessment/java");
  }

  private void writeAssessment(String pkg, String name, String header) throws IOException {
    Path file = assessmentRoot().resolve(pkg.replace('.', '/')).resolve(name + ".java");
    Files.createDirectories(file.getParent());
    Files.writeString(
        file,
        "package " + pkg + ";\nimport org.junit.jupiter.api.*;\n" + header + "\nclass " + name + " {\n"
            + "  @Test void first() {}\n  @Test void second() {}\n  @RepeatedTest(2) void repeated() {}\n}\n");
  }

  @BeforeEach
  void everyUnitHasAnAssessment() throws IOException {
    writeAssessment(PKG_A, "ArrayBasicsAssessmentTest", "@Tag(\"assessment\")");
    writeAssessment(PKG_B, "ArrayTraversalAssessmentTest", "@Tag(\"assessment\")");
  }

  /** The assessment tests of a unit, as the plan Maven must have run. */
  private List<ExpectedTest> plan(String unitId) throws IOException {
    return AssessmentTests.forUnit(unit(unitId), repo).tests();
  }

  /** A Maven that runs the unit's assessment tests with this outcome. */
  private FakeMaven assessing(String unitId, String outcome, int exit) {
    return maven(
        inv -> {
          try {
            return new FakeMaven.Run(inv.mode(), inv.runId(), plan(unitId), outcome, exit);
          } catch (IOException e) {
            throw new IllegalStateException(e);
          }
        });
  }

  // ---- running the assessment

  @Test
  void assessRunsOnlyTheUnitsAssessmentTestsInTheAssessmentProfile() {
    FakeMaven maven = assessing(A, "pass", 0);
    assertThat(lab(maven, "", "assess", A)).isZero();
    assertThat(maven.invocations).singleElement().satisfies(i -> {
      assertThat(i.mode()).isEqualTo("assessment");
      assertThat(i.moduleDir()).isEqualTo("020-data-structures");
      assertThat(i.testClasses()).containsExactly(CLASS_A);
      assertThat(i.runId()).isEqualTo("run-1");
    });
    assertThat(stdout()).contains("COMPLETE").contains("passed=4");
  }

  @Test
  void theAssessmentTierHasItsOwnTimeLimits() {
    FakeMaven maven = assessing(A, "pass", 0);
    variables.put("LAB_TEST_TIMEOUT_SECONDS", "7");
    variables.put("LAB_RUN_TIMEOUT_SECONDS", "70");
    assertThat(lab(maven, "", "assess", A)).isZero();
    assertThat(maven.invocations.get(0).timeouts().test().toSeconds()).isEqualTo(7);
    assertThat(maven.invocations.get(0).timeouts().run().toSeconds()).isEqualTo(70);
  }

  @Test
  void anInvalidTimeLimitStopsTheCommandBeforeMavenRuns() {
    FakeMaven maven = assessing(A, "pass", 0);
    variables.put("LAB_TIMEOUT_SCALE", "fast");
    assertThat(lab(maven, "", "assess", A)).isEqualTo(4);
    assertThat(stderr()).contains("LAB_TIMEOUT_SCALE");
    assertThat(maven.invocations).isEmpty();
  }

  @Test
  void eachAssessmentRunGetsAFreshRunId() {
    FakeMaven maven = assessing(A, "pass", 0);
    lab(maven, "", "assess", A);
    lab(maven, "", "assess", A);
    assertThat(maven.invocations).extracting(MavenRunner.Invocation::runId).containsExactly("run-1", "run-2");
  }

  @Test
  void exitCodesFollowTheVerdictAsTheyDoForLearning() {
    assertThat(lab(assessing(A, "pass", 0), "", "assess", A)).isEqualTo(0);
    assertThat(lab(assessing(A, "stub", 1), "", "assess", A)).isEqualTo(2);
    assertThat(stdout()).contains("INCOMPLETE");
    assertThat(lab(assessing(A, "wrong", 1), "", "assess", A)).isEqualTo(3);
    assertThat(stdout()).contains("INCORRECT");
    assertThat(lab(maven(inv -> null), "", "assess", A)).isEqualTo(4);
    assertThat(stdout()).contains("UNVERIFIED");
  }

  // ---- recorded separately

  @Test
  void anAssessmentIsRecordedSeparatelyFromLearning() {
    assertThat(lab(assessing(A, "pass", 0), "", "assess", A)).isZero();
    var unit = progress().unit(A);
    assertThat(unit.assessments()).singleElement().satisfies(a -> {
      assertThat(a.outcome()).isEqualTo(Outcome.COMPLETE);
      assertThat(a.passed()).isEqualTo(4);
      assertThat(a.assisted()).isFalse();
    });
    assertThat(unit.attempts()).as("learning attempts").isEmpty();
    assertThat(MasteryRules.status(unit)).as("learning status").isEqualTo(UnitStatus.NOT_STARTED);
    assertThat(stdout()).contains("recorded as an unassisted assessment attempt");
  }

  @Test
  void everyVerdictThatCountsIsRecordedWithItsOutcome() {
    lab(assessing(A, "stub", 1), "", "assess", A);
    lab(assessing(A, "wrong", 1), "", "assess", A);
    assertThat(progress().unit(A).assessments()).extracting(AssessmentAttempt::outcome).containsExactly(Outcome.INCOMPLETE, Outcome.INCORRECT);
  }

  @Test
  void learningVerificationOfTheSameUnitIsUnaffectedByAssessments() {
    assertThat(lab(honest(A, "pass", 0), "", "verify", A)).isZero();
    var learningBefore = progress().unit(A).attempts();
    assertThat(lab(assessing(A, "wrong", 1), "", "assess", A)).isEqualTo(3);
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.COMPLETE);
    assertThat(progress().unit(A).attempts()).isEqualTo(learningBefore);
    // ... and the other way round: a learning verification changes no assessment record.
    var assessmentsBefore = progress().unit(A).assessments();
    assertThat(lab(honest(A, "pass", 0), "", "verify", A)).isZero();
    assertThat(progress().unit(A).assessments()).isEqualTo(assessmentsBefore);
    assertThat(progress().unit(A).attempts()).hasSize(2);
  }

  @Test
  void learningVerificationNeverRunsAssessmentTests() {
    FakeMaven quick = honest(A, "pass", 0);
    FakeMaven full = honest(A, "pass", 0);
    FakeMaven stress = honest(A, "pass", 0);
    lab(quick, "", "test", A);
    lab(full, "", "verify", A);
    lab(stress, "", "verify", "--stress", A);
    for (FakeMaven maven : List.of(quick, full, stress)) {
      assertThat(maven.invocations.get(0).testClasses()).noneMatch(c -> c.contains("Assessment"));
      assertThat(maven.invocations.get(0).mode()).startsWith("learner-");
    }
  }

  @Test
  void anAssessmentOfOneUnitNeverTouchesAnotherUnitsProgress() {
    assertThat(lab(honest(B, "pass", 0), "", "verify", B)).isZero();
    ProgressFile before = progress();
    assertThat(lab(assessing(A, "pass", 0), "", "assess", A)).isZero();
    assertThat(progress().unit(B)).isEqualTo(before.unit(B));
  }

  // ---- UNVERIFIED is never recorded

  @Test
  void anUnverifiedRunRecordsNoAttemptAndChangesNoMastery() {
    assertThat(lab(assessing(A, "pass", 0), "", "assess", A)).isZero();
    ProgressFile done = progress();
    assertThat(lab(maven(inv -> null), "", "assess", A)).isEqualTo(4);
    assertThat(progress().unit(A).assessments()).isEqualTo(done.unit(A).assessments());
    assertThat(AssessmentRules.unaidedMastery(progress().unit(A))).isTrue();
    assertThat(stdout()).contains("no assessment attempt was recorded");
  }

  @Test
  void reportsOfTheWrongTierOrUnitCannotRecordAnAssessment() throws IOException {
    FakeMaven wrongTier =
        maven(inv -> {
          try {
            return new FakeMaven.Run("learner-verify", inv.runId(), plan(A), "pass", 0);
          } catch (IOException e) {
            throw new IllegalStateException(e);
          }
        });
    assertThat(lab(wrongTier, "", "assess", A)).isEqualTo(4);
    assertThat(stdout()).contains("UNVERIFIED");
    FakeMaven otherUnit = assessing(B, "pass", 0);
    assertThat(lab(otherUnit, "", "assess", A)).isEqualTo(4);
    assertThat(progress().unit(A).assessments()).isEmpty();
    assertThat(progress().unit(B).assessments()).isEmpty();
  }

  @Test
  void aRunThatWasStoppedForTimeIsUnverifiedNeverIncorrectAndNothingIsRecorded() {
    FakeMaven stopped =
        maven(inv -> {
          try {
            return new FakeMaven.Run(inv.mode(), inv.runId(), plan(A), "pass", 0).stopped("stopped after 300 s");
          } catch (IOException e) {
            throw new IllegalStateException(e);
          }
        });
    assertThat(lab(stopped, "", "assess", A)).isEqualTo(4);
    assertThat(stdout()).contains("UNVERIFIED").contains("stopped after 300 s").doesNotContain("INCORRECT");
    assertThat(progress().unit(A).assessments()).isEmpty();
  }

  @Test
  void aSkippedAssessmentTestIsNeverComplete() {
    FakeMaven maven =
        maven(inv -> {
          try {
            return new FakeMaven.Run(inv.mode(), inv.runId(), plan(A), "pass", 0).with("com.interviewlab.datastructures.l010_foundation.t010_arrays.s010_fundamentals.ArrayBasicsAssessmentTest#first", "skip");
          } catch (IOException e) {
            throw new IllegalStateException(e);
          }
        });
    int exit = lab(maven, "", "assess", A);
    assertThat(exit).isNotZero();
    assertThat(stdout().lines()).noneMatch(l -> l.startsWith("COMPLETE "));
    assertThat(progress().unit(A).assessments()).allSatisfy(a -> assertThat(a.outcome()).isNotEqualTo(Outcome.COMPLETE));
  }

  // ---- strict mode: no hints, no solutions

  @Test
  void assessPutsTheUnitInStrictModeAndHintAndSolutionRefuse() {
    assertThat(lab(assessing(A, "wrong", 1), "", "assess", A)).isEqualTo(3);
    assertThat(AssessmentRules.strictMode(progress().unit(A))).isTrue();

    assertThat(lab("hint", A)).isEqualTo(1);
    assertThat(stderr()).contains("assessment").contains("lab assess " + A + " --end");
    assertThat(stdout()).doesNotContain("Hint 1 of 5");
    assertThat(lab("hint", A, "1")).isEqualTo(1);
    assertThat(progress().unit(A).hintLevel()).isZero();

    assertThat(lab(maven(i -> null), "yes\n", "solution", A)).isEqualTo(1);
    assertThat(lab(maven(i -> null), "", "solution", "--yes", A)).isEqualTo(1);
    assertThat(stderr()).contains("assessment");
    assertThat(stdout()).doesNotContain("reference solution:").doesNotContain("reference-solutions");
    assertThat(progress().unit(A).solutionViewed()).isFalse();
  }

  @Test
  void theSolutionRefusalComesBeforeAnyPrompt() {
    lab(assessing(A, "wrong", 1), "", "assess", A);
    assertThat(lab(maven(i -> null), "yes\n", "solution", A)).isEqualTo(1);
    assertThat(stdout()).doesNotContain("Type 'yes'").doesNotContain("reference-solutions");
    assertThat(stderr()).contains("assessment").contains("lab assess " + A + " --end");
  }

  @Test
  void anAssessmentOpenedWhileTheSolutionPromptIsWaitingStillRefusesAndRevealsNothing() throws IOException {
    // The race the pre-check cannot close: the learner opens the assessment (in another terminal) after
    // `lab solution` has loaded their progress and while it waits for "yes". The write is the guard.
    out = new java.io.ByteArrayOutputStream();
    err = new java.io.ByteArrayOutputStream();
    var store = new com.interviewlab.lab.progress.ProgressStore(repo.resolve(".lab/progress.json"), java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC));
    java.io.BufferedReader opensTheAssessmentThenSaysYes =
        new java.io.BufferedReader(new java.io.StringReader("")) {
          @Override
          public String readLine() {
            store.update(p -> p.withAssessmentOpened(A, NOW));
            return "yes";
          }
        };
    Environment env =
        new Environment(
            repo,
            repo.resolve(".lab/progress.json"),
            java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC),
            new java.io.PrintStream(out, true, java.nio.charset.StandardCharsets.UTF_8),
            new java.io.PrintStream(err, true, java.nio.charset.StandardCharsets.UTF_8),
            opensTheAssessmentThenSaysYes,
            maven(i -> null),
            () -> "run-x",
            java.util.Map.of());
    assertThat(Lab.execute(new String[] {"solution", A}, env)).isEqualTo(1);
    assertThat(stdout()).doesNotContain("reference solution:").doesNotContain("reference-solutions");
    assertThat(stderr()).contains("assessment").contains("strict mode since " + NOW);
    assertThat(progress().unit(A).solutionViewed()).isFalse();
  }

  @Test
  void strictModeIsAlreadyOpenWhenMavenStartsSoNoHintCanBeRecordedDuringTheRun() {
    boolean[] openDuringTheRun = {false};
    FakeMaven maven =
        maven(inv -> {
          openDuringTheRun[0] = AssessmentRules.strictMode(progress().unit(A));
          try {
            return new FakeMaven.Run(inv.mode(), inv.runId(), plan(A), "pass", 0);
          } catch (IOException e) {
            throw new IllegalStateException(e);
          }
        });
    assertThat(lab(maven, "", "assess", A)).isZero();
    assertThat(openDuringTheRun[0]).isTrue();
  }

  @Test
  void theDefaultTimeLimitsAreThoseOfTheCompletionCheck() {
    FakeMaven maven = assessing(A, "pass", 0);
    lab(maven, "", "assess", A);
    assertThat(maven.invocations.get(0).timeouts())
        .isEqualTo(Timeouts.forTier(com.interviewlab.lab.progress.Profile.FULL, java.util.Map.of()));
  }

  @Test
  void theRefusalNeedsNoPromptAndRevealsNothingEvenForAnInvalidLevel() {
    lab(assessing(A, "wrong", 1), "", "assess", A);
    assertThat(lab("hint", A, "9")).isEqualTo(1);
    assertThat(stderr()).contains("assessment");
    assertThat(stdout()).isEmpty();
  }

  @Test
  void aHintOfAnotherUnitIsNotRefused() {
    lab(assessing(A, "wrong", 1), "", "assess", A);
    assertThat(lab("hint", B)).isZero();
    assertThat(progress().unit(B).hintLevel()).isEqualTo(1);
  }

  @Test
  void theAssessmentOutputNeverOffersHintsOrNamesTheSolution() {
    assertThat(lab(assessing(A, "wrong", 1), "", "assess", A)).isEqualTo(3);
    assertThat(stdout()).doesNotContain("lab hint").doesNotContain("stuck?").doesNotContain("reference").contains("incorrect (");
    assertThat(lab(assessing(A, "stub", 1), "", "assess", A)).isEqualTo(2);
    assertThat(stdout()).doesNotContain("lab hint").doesNotContain("stuck?").doesNotContain("reference");
    // The learning tier, by contrast, does point at the next hint.
    assertThat(lab(honest(A, "wrong", 1), "", "verify", A)).isEqualTo(3);
    assertThat(stdout()).contains("stuck? `lab hint " + A + "`");
  }

  @Test
  void learningVerificationStillWorksInStrictModeAndLeavesItOn() {
    lab(assessing(A, "wrong", 1), "", "assess", A);
    assertThat(lab(honest(A, "pass", 0), "", "verify", A)).isZero();
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.COMPLETE);
    assertThat(AssessmentRules.strictMode(progress().unit(A))).isTrue();
    assertThat(lab("start", A)).isZero();
  }

  @Test
  void endingTheAssessmentMakesHintsAvailableAgain() {
    lab(assessing(A, "wrong", 1), "", "assess", A);
    FakeMaven none = maven(i -> null);
    assertThat(lab(none, "", "assess", A, "--end")).isZero();
    assertThat(none.invocations).as("--end runs no Maven").isEmpty();
    assertThat(stdout()).contains("assisted");
    assertThat(AssessmentRules.strictMode(progress().unit(A))).isFalse();
    assertThat(lab("hint", A)).isZero();
    assertThat(stdout()).contains("Hint 1 of 5");
    assertThat(progress().unit(A).assessments()).hasSize(1);
  }

  @Test
  void endingAnAssessmentThatIsNotOpenChangesNothing() {
    assertThat(lab("assess", A, "--end")).isZero();
    assertThat(stdout()).contains("not open");
    assertThat(progress().hasUnit(A)).isFalse();
  }

  // ---- assisted and unassisted attempts are distinct

  @Test
  void anAttemptBeforeAndAfterAHintAreStoredAsUnassistedAndAssisted() {
    assertThat(lab(assessing(A, "pass", 0), "", "assess", A)).isZero();
    assertThat(lab("assess", A, "--end")).isZero();
    assertThat(lab("hint", A)).isZero();
    assertThat(lab(assessing(A, "pass", 0), "", "assess", A)).isZero();
    assertThat(stdout()).contains("recorded as an assisted assessment attempt").contains("does not count as unaided");
    var unit = progress().unit(A);
    assertThat(unit.assessments()).extracting(AssessmentAttempt::assisted).containsExactly(false, true);
    assertThat(AssessmentRules.unaidedMastery(unit)).isTrue();
  }

  @Test
  void anAssessmentAfterAHintCanNeverBeUnaidedMastery() {
    assertThat(lab("hint", A)).isZero();
    assertThat(lab(assessing(A, "pass", 0), "", "assess", A)).isZero();
    var unit = progress().unit(A);
    assertThat(unit.assessments()).singleElement().satisfies(a -> assertThat(a.assisted()).isTrue());
    assertThat(AssessmentRules.unaidedMastery(unit)).isFalse();
    assertThat(AssessmentRules.assistedResult(unit)).contains(Outcome.COMPLETE);
  }

  @Test
  void aSolutionViewBeforeTheAssessmentAlsoMakesItAssisted() {
    assertThat(lab(maven(i -> null), "", "solution", "--yes", A)).isZero();
    assertThat(lab(assessing(A, "pass", 0), "", "assess", A)).isZero();
    assertThat(progress().unit(A).assessments().get(0).assisted()).isTrue();
  }

  @Test
  void statusReportsAssistedAndUnassistedAttemptsApart() {
    // Two unassisted attempts and one assisted one, so the two counts cannot be mistaken for each other.
    lab(assessing(A, "wrong", 1), "", "assess", A);
    lab(assessing(A, "pass", 0), "", "assess", A);
    lab("assess", A, "--end");
    lab("hint", A);
    lab(assessing(A, "wrong", 1), "", "assess", A);
    assertThat(lab("status", A)).isZero();
    assertThat(stdout())
        .contains("assessment: strict mode is ON since")
        .contains("assessment attempts: 3 (unassisted 2, assisted 1)")
        .contains("unaided assessment result: COMPLETE (unaided mastery)")
        .contains("assisted assessment result: INCORRECT (never counts as unaided mastery)")
        .contains("ASSESS COMPLETE")
        .contains("ASSESS INCORRECT")
        .contains("(assisted)");
    assertThat(stdout()).contains("status: NOT_STARTED");
  }

  @Test
  void statusSaysNothingAboutAssessmentsForAUnitWithNone() {
    assertThat(lab("status", A)).isZero();
    assertThat(stdout()).doesNotContain("assessment");
  }

  // ---- refusals before anything is run

  @Test
  void aUnitWithoutAssessmentTestsIsRefusedBeforeAnythingIsRunOrRecorded() throws IOException {
    deleteTree(assessmentRoot().resolve(PKG_A.replace('.', '/')));
    FakeMaven maven = assessing(A, "pass", 0);
    assertThat(lab(maven, "", "assess", A)).isEqualTo(1);
    assertThat(stderr()).contains("no automated assessment").contains("assessment.md");
    assertThat(maven.invocations).isEmpty();
    assertThat(progress().hasUnit(A)).isFalse();
    assertThat(lab("hint", A)).as("strict mode was not entered").isZero();
  }

  @Test
  void aUnitWithoutStarterCodeHasNoAutomatedAssessmentAndIsRefusedWithoutAnError() throws IOException {
    Path yaml = repo.resolve("curriculum/020-data-structures/010-foundation/010-arrays/020-traversal/010-array-traversal/unit.yaml");
    String text = Files.readString(yaml);
    int from = text.indexOf("starter:");
    int to = text.indexOf("reference:");
    Files.writeString(yaml, text.substring(0, from) + text.substring(to));
    FakeMaven maven = assessing(A, "pass", 0);
    assertThat(lab(maven, "", "assess", B)).isEqualTo(1);
    assertThat(stderr()).contains("no starter code").contains("no automated assessment");
    assertThat(maven.invocations).isEmpty();
    assertThat(progress().hasUnit(B)).isFalse();
  }

  @Test
  void anAssessmentWhoseTestsCannotBeTrustedStopsBeforeMavenRuns() throws IOException {
    writeAssessment(PKG_A, "ForgotTheTagTest", "");
    FakeMaven maven = assessing(A, "pass", 0);
    assertThat(lab(maven, "", "assess", A)).isEqualTo(4);
    assertThat(stderr()).contains("ForgotTheTagTest").contains("cannot be trusted");
    assertThat(maven.invocations).isEmpty();
    assertThat(progress().hasUnit(A)).isFalse();
  }

  @Test
  void anUnknownUnitIsAUsageError() {
    assertThat(lab("assess", "DS-NOPE-999")).isEqualTo(1);
    assertThat(stderr()).contains("no unit with id DS-NOPE-999");
    assertThat(lab("assess", "DS-NOPE-999", "--end")).isEqualTo(1);
  }

  @Test
  void aMissingOrExtraArgumentIsAUsageError() {
    assertThat(lab("assess")).isEqualTo(1);
    assertThat(lab("assess", A, B)).isEqualTo(1);
  }

  @Test
  void aCorruptProgressFileIsAnEnvironmentErrorAndMavenIsNotRun() throws IOException {
    Files.createDirectories(repo.resolve(".lab"));
    Files.writeString(repo.resolve(".lab/progress.json"), "{not json");
    FakeMaven maven = assessing(A, "pass", 0);
    assertThat(lab(maven, "", "assess", A)).isEqualTo(4);
    assertThat(maven.invocations).isEmpty();
    assertThat(Files.readString(repo.resolve(".lab/progress.json"))).isEqualTo("{not json");
  }

  // ---- the other commands

  @Test
  void doctorReportsAssessmentTestsInNoUnitsPackage() throws IOException {
    writeAssessment("stray", "StrayAssessmentTest", "@Tag(\"assessment\")");
    assertThat(lab("doctor")).isZero();
    assertThat(stdout()).contains("warn").contains("StrayAssessmentTest.java").contains("no unit");
  }

  @Test
  void helpListsTheAssessCommandAndExplainsStrictMode() {
    assertThat(lab("--help")).isZero();
    assertThat(unwrapped(stdout())).contains("assess").contains("Refused during an assessment");
    assertThat(lab("assess", "--help")).isZero();
    assertThat(unwrapped(stdout())).contains("strict mode").contains("--end").contains("unaided").contains("`lab hint` and `lab solution` refuse");
  }

  @Test
  void hintAndSolutionHelpSayTheyAreRefusedDuringAnAssessmentAndHowToLeaveIt() {
    assertThat(lab("hint", "--help")).isZero();
    assertThat(unwrapped(stdout())).contains("no hint is shown and nothing is recorded").contains("lab assess <unit-id> --end").contains("assisted");
    assertThat(lab("solution", "--help")).isZero();
    assertThat(unwrapped(stdout())).contains("the solution is not revealed and nothing is recorded").contains("lab assess <unit-id> --end").contains("assisted");
  }

  /** Help text is wrapped to the terminal width, so compare it with the line breaks folded into spaces. */
  private static String unwrapped(String text) {
    return text.replaceAll("\\s+", " ");
  }

  private static void deleteTree(Path root) throws IOException {
    try (var files = Files.walk(root)) {
      for (Path p : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
        Files.delete(p);
      }
    }
  }
}

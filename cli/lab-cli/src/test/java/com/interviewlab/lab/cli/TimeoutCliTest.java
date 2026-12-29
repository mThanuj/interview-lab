package com.interviewlab.lab.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.progress.Profile;
import com.interviewlab.lab.verify.ExpectedTest;
import java.io.IOException;
import java.util.List;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

/**
 * Independent Review 005, F-020: what the CLI does when a verification runs out of time or is
 * cancelled. A timeout is never a verdict on the learner's code, never completes anything, never
 * changes progress, and the learner is told what happened and what to do about it.
 */
class TimeoutCliTest extends CliTestBase {

  private FakeMaven maven(String outcome, int exit, UnaryOperator<FakeMaven.Run> change) {
    return maven(
        inv -> {
          try {
            return change.apply(new FakeMaven.Run(inv.mode(), inv.runId(), FakeMaven.planOf(unit(A), repo, inv.mode()), outcome, exit));
          } catch (IOException e) {
            throw new IllegalStateException(e);
          }
        });
  }

  private static List<ExpectedTest> withoutClass(List<ExpectedTest> tests, String simpleName) {
    return tests.stream().filter(t -> !t.className().endsWith("." + simpleName)).toList();
  }

  // ---- a stopped run

  @Test
  void aRunThatWasStoppedIsUnverifiedNeverIncorrectAndNothingIsRecorded() {
    FakeMaven maven = maven("pass", 0, run -> run.reporting(withoutClass(run.tests(), "ArrayBasicsFullTest")).stopped("stopped after 300 s"));
    assertThat(lab(maven, "", "verify", A)).isEqualTo(4);
    assertThat(stdout())
        .contains("UNVERIFIED")
        .contains("stopped after 300 s")
        .contains("did not finish")
        .contains("ArrayBasicsFullTest")
        .contains("not a verdict")
        .contains("maven log: .lab/logs/")
        .contains("not recorded");
    assertThat(stdout()).doesNotContain("INCORRECT").doesNotContain("incorrect (").doesNotContain("COMPLETE passed");
    assertThat(progress().units()).isEmpty();
  }

  @Test
  void aStoppedRunNeverCompletesEvenIfEveryReportedTestPassed() {
    FakeMaven maven = maven("pass", 0, run -> run.stopped("stopped after 300 s"));
    assertThat(lab(maven, "", "verify", A)).isEqualTo(4);
    assertThat(stdout()).startsWith("verifying").contains("UNVERIFIED");
    assertThat(progress().units()).isEmpty();
  }

  @Test
  void aStoppedRunLeavesEarlierCompletionAsItWas() {
    assertThat(lab(honest(A, "pass", 0), "", "verify", A)).isEqualTo(0);
    var before = progress().units().get(A);
    FakeMaven maven = maven("pass", 0, run -> run.reporting(List.of()).stopped("stopped after 300 s"));
    assertThat(lab(maven, "", "verify", A)).isEqualTo(4);
    assertThat(progress().units().get(A)).isEqualTo(before);
    assertThat(lab("status", A)).isEqualTo(0);
    assertThat(stdout()).contains("status: COMPLETE");
  }

  @Test
  void aStoppedRunThatLeftNoReportsAtAllStillExplainsItself() {
    FakeMaven maven = maven("pass", 0, run -> run.reporting(List.of()).stopped("stopped after 5 s"));
    assertThat(lab(maven, "", "verify", A)).isEqualTo(4);
    assertThat(stdout()).contains("stopped after 5 s").contains("maven log: ");
  }

  @Test
  void theLearnerIsToldWhatToDoAndHowToChangeTheLimits() {
    FakeMaven maven = maven("pass", 0, run -> run.reporting(List.of()).stopped("stopped after 300 s"));
    assertThat(lab(maven, "", "verify", A)).isEqualTo(4);
    assertThat(stdout())
        .contains("loop that never ends")
        .contains("recursion")
        .contains("LAB_TIMEOUT_SCALE")
        .contains("per test")
        .contains("for all tests");
  }

  @Test
  void aStoppedRunPrintsABoundedNumberOfProblems() throws IOException {
    // Maven died before writing any report: one "did not run" problem per planned test, far more than are shown.
    FakeMaven maven = maven("pass", 1, run -> run.reporting(List.of()));
    assertThat(lab(maven, "", "verify", A)).isEqualTo(4);
    long problemLines = stdout().lines().filter(l -> l.startsWith("  - ")).count();
    assertThat(problemLines).isLessThanOrEqualTo(Diagnostics.MAX_PROBLEMS);
    assertThat(stdout()).contains("more not shown; see the Maven log");
  }

  // ---- a cancelled run

  @Test
  void aCancelledRunIsUnverifiedAndRecordsNothing() {
    FakeMaven maven = maven("pass", 0, run -> run.reporting(List.of()).cancelled("interrupted"));
    assertThat(lab(maven, "", "verify", A)).isEqualTo(4);
    assertThat(stdout()).contains("UNVERIFIED").contains("cancelled");
    assertThat(stdout()).contains("the check was cancelled, which is not a verdict on your code");
    assertThat(stdout()).doesNotContain("loop that never ends");
    assertThat(progress().units()).isEmpty();
  }

  // ---- a test JUnit stopped

  @Test
  void aTestThatTimedOutIsNamedAndIsNotCountedAsIncorrect() throws IOException {
    String first = FakeMaven.planOf(unit(A), repo, "learner-verify").get(0).className() + "#" + FakeMaven.planOf(unit(A), repo, "learner-verify").get(0).method();
    FakeMaven maven = maven("pass", 1, run -> run.with(first, "timeout"));
    assertThat(lab(maven, "", "verify", A)).isEqualTo(4);
    assertThat(stdout())
        .contains("UNVERIFIED")
        .contains("timed out (1)")
        .contains("timed out after 10 seconds")
        .contains("not a verdict")
        .contains("LAB_TIMEOUT_SCALE");
    assertThat(stdout()).doesNotContain("INCORRECT");
    assertThat(progress().units()).isEmpty();
  }

  @Test
  void aGenuineFailureBesideATimeoutIsStillShown() throws IOException {
    List<ExpectedTest> plan = FakeMaven.planOf(unit(A), repo, "learner-verify");
    String slow = plan.get(0).className() + "#" + plan.get(0).method();
    String wrong = plan.get(1).className() + "#" + plan.get(1).method();
    FakeMaven maven = maven("pass", 1, run -> run.with(slow, "timeout").with(wrong, "wrong"));
    assertThat(lab(maven, "", "verify", A)).isEqualTo(4);
    assertThat(stdout()).contains("timed out (1)").contains("incorrect (1)").contains("expected: 3");
  }

  // ---- the budget each tier gets

  @Test
  void eachTierIsRunWithItsOwnBudget() {
    FakeMaven maven = honest(A, "pass", 0);
    lab(maven, "", "test", A);
    lab(maven, "", "verify", A);
    lab(maven, "", "verify", "--stress", A);
    assertThat(maven.invocations).extracting(MavenRunner.Invocation::timeouts)
        .containsExactly(
            Timeouts.forTier(Profile.QUICK, java.util.Map.of()),
            Timeouts.forTier(Profile.FULL, java.util.Map.of()),
            Timeouts.forTier(Profile.STRESS, java.util.Map.of()));
  }

  @Test
  void theScaleReachesTheRunAndIsShownToTheLearner() {
    variables.put("LAB_TIMEOUT_SCALE", "3");
    FakeMaven maven = maven("pass", 0, run -> run.reporting(List.of()).stopped("stopped"));
    lab(maven, "", "verify", A);
    Timeouts expected = Timeouts.forTier(Profile.FULL, java.util.Map.of("LAB_TIMEOUT_SCALE", "3"));
    assertThat(maven.invocations).singleElement().satisfies(i -> assertThat(i.timeouts()).isEqualTo(expected));
    assertThat(stdout()).contains(expected.run().toSeconds() + " s for all tests");
  }

  @Test
  void aBadSettingStopsBeforeMavenIsStartedAndNamesTheVariable() {
    variables.put("LAB_TEST_TIMEOUT_SECONDS", "soon");
    FakeMaven maven = honest(A, "pass", 0);
    assertThat(lab(maven, "", "verify", A)).isEqualTo(4);
    assertThat(stderr()).contains("LAB_TEST_TIMEOUT_SECONDS");
    assertThat(maven.invocations).isEmpty();
    assertThat(progress().units()).isEmpty();
  }

  @Test
  void aRunAfterATimeoutIsNotAffectedByIt() {
    FakeMaven stopped = maven("pass", 0, run -> run.reporting(List.of()).stopped("stopped after 300 s"));
    assertThat(lab(stopped, "", "verify", A)).isEqualTo(4);
    assertThat(lab(honest(A, "pass", 0), "", "verify", A)).isEqualTo(0);
    assertThat(stdout()).contains("recorded in");
    assertThat(progress().units().get(A)).isNotNull();
  }
}

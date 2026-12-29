package com.interviewlab.lab.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Independent Review 004, F-019: what the CLI tells a learner about a verdict that is not COMPLETE.
 * The learner must be able to see which tests failed and why without any assistant, the output must
 * be bounded, the Maven log must be named, and no solution may be shown.
 */
class DiagnosticsCliTest extends CliTestBase {

  private static final String PKG = "com.interviewlab.datastructures.l010_foundation.t010_arrays.s010_fundamentals";

  private FakeMaven withCases(String outcome, int exit, java.util.function.UnaryOperator<FakeMaven.Run> change) {
    return maven(
        inv -> {
          try {
            return change.apply(new FakeMaven.Run(inv.mode(), inv.runId(), FakeMaven.planOf(unit(A), repo, inv.mode()), outcome, exit));
          } catch (IOException e) {
            throw new IllegalStateException(e);
          }
        });
  }

  private List<ExpectedTestName> names() throws IOException {
    return FakeMaven.planOf(unit(A), repo, "learner-verify").stream().map(t -> new ExpectedTestName(t.className(), t.method())).toList();
  }

  private record ExpectedTestName(String className, String method) {
    String id() {
      return className + "#" + method;
    }
  }

  // ---- each verdict category is explained

  @Test
  void anIncompleteVerdictNamesTheTestsThatAreNotImplementedYet() {
    assertThat(lab(honest(A, "stub", 1), "", "verify", A)).isEqualTo(2);
    assertThat(stdout())
        .contains("INCOMPLETE")
        .contains("not implemented yet")
        .contains("ArrayBasicsTest#")
        .contains("Not implemented yet")
        .contains("maven log: .lab/logs/");
  }

  @Test
  void anIncorrectVerdictShowsMessageExpectedActualAndLocations() throws IOException {
    String first = names().get(0).id();
    FakeMaven maven = withCases("pass", 1, run -> run.with(first, "wrong"));
    assertThat(lab(maven, "", "verify", A)).isEqualTo(3);
    assertThat(stdout())
        .contains("INCORRECT")
        .contains("incorrect (1)")
        .contains(first.substring(first.lastIndexOf('.') + 1))
        .contains("expected: 3")
        .contains("actual:   4")
        .contains("ArrayBasicsTest.java:42")
        .contains("ArrayBasics.java:23")
        .contains("maven log: .lab/logs/");
  }

  @Test
  void aSkippedTestIsNamedAndNotMistakenForAPass() throws IOException {
    String first = names().get(0).id();
    FakeMaven maven = withCases("pass", 0, run -> run.with(first, "skip"));
    assertThat(lab(maven, "", "verify", A)).isEqualTo(2);
    assertThat(stdout()).contains("INCOMPLETE").contains("skipped (1)").contains("disabled for now");
    assertThat(progress().unit(A).attempts().get(0).skipped()).isEqualTo(1);
  }

  @Test
  void multipleSimultaneousFailuresAreAllListedByCategory() throws IOException {
    List<ExpectedTestName> all = names();
    FakeMaven maven = withCases("pass", 1, run -> run.with(all.get(0).id(), "wrong").with(all.get(1).id(), "stub").with(all.get(2).id(), "skip"));
    assertThat(lab(maven, "", "verify", A)).isEqualTo(3);
    assertThat(stdout()).contains("incorrect (1)").contains("not implemented yet (1)").contains("skipped (1)");
  }

  // ---- infrastructure failures are not blamed on the learner's tests

  @Test
  void aMavenRunThatWroteNoReportsIsUnverifiedAndShowsTheBuildErrors() {
    FakeMaven maven = maven(inv -> null);
    maven.logText =
        "[INFO] Compiling\n[ERROR] COMPILATION ERROR :\n[ERROR] /repo/modules/m/src/main/java/p/ArrayBasics.java:[12,5] ';' expected\n"
            + "[ERROR] -> [Help 1]\n[ERROR] Re-run Maven using the -X switch\n";
    assertThat(lab(maven, "", "verify", A)).isEqualTo(4);
    assertThat(stdout())
        .contains("UNVERIFIED")
        .contains("could not be verified")
        .contains("does not compile")
        .contains("ArrayBasics.java:[12,5] ';' expected")
        .contains("maven log: .lab/logs/")
        .doesNotContain("-> [Help 1]")
        .doesNotContain("Re-run Maven");
    assertThat(stdout()).doesNotContain("incorrect (");
  }

  @Test
  void aBuildFailureWithoutCompilerErrorsStillPointsAtTheLog() {
    FakeMaven maven = maven(inv -> null);
    maven.logText = "[ERROR] Failed to execute goal on project data-structures: something odd\n";
    assertThat(lab(maven, "", "verify", A)).isEqualTo(4);
    assertThat(stdout()).contains("something odd").contains("maven log:");
  }

  @Test
  void anEmptyLogIsHandled() {
    FakeMaven maven = maven(inv -> null);
    maven.logText = "";
    assertThat(lab(maven, "", "verify", A)).isEqualTo(4);
    assertThat(stdout()).contains("maven log:");
  }

  @Test
  void theMavenLogIsNamedForEveryVerdictThatIsNotComplete() {
    assertThat(lab(honest(A, "pass", 0), "", "verify", A)).isZero();
    assertThat(stdout()).doesNotContain("maven log");
    assertThat(lab(honest(A, "wrong", 1), "", "verify", A)).isEqualTo(3);
    assertThat(stdout()).contains("maven log:").contains("surefire reports:");
  }

  // ---- bounded output, and no solutions

  @Test
  void aHundredFailuresAreSummarisedNotDumped() throws IOException {
    FakeMaven maven = honest(A, "wrong", 1);
    assertThat(lab(maven, "", "verify", A)).isEqualTo(3);
    long listed = stdout().lines().filter(l -> l.startsWith("  ") && l.contains("#")).count();
    assertThat(listed).isLessThanOrEqualTo(10);
    assertThat(stdout()).contains("more not shown").contains("complete list");
    assertThat(stdout().lines().count()).isLessThan(120);
  }

  @Test
  void aHostileLogLineIsCutAndHugeLogsAreReadOnlyInPart() {
    FakeMaven maven = maven(inv -> null);
    StringBuilder log = new StringBuilder();
    log.append("[ERROR] ").append("x".repeat(100_000)).append('\n');
    for (int i = 0; i < 200_000; i++) {
      log.append("[ERROR] line ").append(i).append('\n');
    }
    maven.logText = log.toString();
    assertThat(lab(maven, "", "verify", A)).isEqualTo(4);
    assertThat(stdout().length()).isLessThan(8_000);
  }

  @Test
  void noDiagnosticEverRevealsTheReferenceSolution() {
    for (String outcome : List.of("stub", "wrong")) {
      lab(honest(A, outcome, 1), "", "verify", A);
      assertThat(stdout()).doesNotContain("reference-solutions").doesNotContain("lab solution");
    }
    lab(maven(inv -> null), "", "verify", A);
    assertThat(stdout()).doesNotContain("reference-solutions");
  }

  @Test
  void theHintCommandIsOfferedButNeverAutomaticallyRun() {
    lab(honest(A, "stub", 1), "", "verify", A);
    assertThat(stdout()).contains("lab hint " + A);
    assertThat(progress().unit(A).hintLevel()).isZero();
    assertThat(progress().unit(A).solutionViewed()).isFalse();
  }
}

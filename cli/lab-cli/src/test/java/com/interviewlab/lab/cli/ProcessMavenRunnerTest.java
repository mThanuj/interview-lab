package com.interviewlab.lab.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Independent Review 004, F-017: the Maven command line a verification runs. */
class ProcessMavenRunnerTest {

  private static MavenRunner.Invocation invocation(String... classes) {
    return new MavenRunner.Invocation(Path.of("/repo"), "020-data-structures", "learner-verify", "run-7", Path.of("/repo/.lab/logs/x.log"), List.of(classes), Timeouts.forTier(com.interviewlab.lab.progress.Profile.FULL, java.util.Map.of()));
  }

  private static List<String> command(MavenRunner.Invocation invocation, List<String> extra) {
    return ProcessMavenRunner.command(invocation, "mvnw", extra);
  }

  @Test
  void runsOnlyTheNamedTestClassesAndTheirNestedClasses() {
    List<String> command = command(invocation("p.ATest", "p.q.BTest"), List.of());
    assertThat(command).contains("-Dtest=p.ATest,p.ATest$*,p.q.BTest,p.q.BTest$*");
  }

  @Test
  void upstreamModulesWithNoMatchingTestsDoNotFailTheBuild() {
    assertThat(command(invocation("p.ATest"), List.of())).contains("-Dsurefire.failIfNoSpecifiedTests=false");
  }

  @Test
  void selectsTheModuleProfileAndStampsTheRunId() {
    List<String> command = command(invocation("p.ATest"), List.of());
    assertThat(command)
        .containsSubsequence("-pl", "modules/020-data-structures", "-am")
        .containsSubsequence("-P", "learner-verify")
        .contains("-Dlab.run.id=run-7");
    assertThat(command.get(command.size() - 1)).isEqualTo("verify");
  }

  @Test
  void extraArgumentsComeAfterOurOwnSoTheyCanOverrideButNeverBeforeTheGoal() {
    List<String> command = command(invocation("p.ATest"), List.of("-o", "-Dtest=Other"));
    assertThat(command.indexOf("-o")).isGreaterThan(command.indexOf("-Dtest=p.ATest,p.ATest$*"));
    assertThat(command.indexOf("-Dtest=Other")).isLessThan(command.indexOf("verify"));
  }

  @Test
  void theTimeLimitsOfTheTierAreOnTheCommandLineBeforeExtraArguments() {
    MavenRunner.Invocation inv = invocation("p.ATest");
    List<String> command = command(inv, List.of("-o"));
    assertThat(command).containsAll(inv.timeouts().mavenArguments());
    assertThat(command.indexOf("-Dsurefire.timeout=" + inv.timeouts().run().toSeconds())).isLessThan(command.indexOf("-o"));
    assertThat(command.indexOf("-Dsurefire.timeout=" + inv.timeouts().run().toSeconds())).isLessThan(command.indexOf("verify"));
  }

  @Test
  void aLaterExtraArgumentCanRaiseTheLimitBecauseTheLastPropertyWins() {
    List<String> command = command(invocation("p.ATest"), List.of("-Dsurefire.timeout=9999"));
    assertThat(command.lastIndexOf("-Dsurefire.timeout=9999")).isGreaterThan(command.indexOf("-Dsurefire.timeout=300"));
  }

  @Test
  void aRunWithNoTestsIsRefusedBecauseAnEmptyFilterMeansEverything() {
    assertThatThrownBy(() -> command(invocation(), List.of())).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no tests");
  }

  @Test
  void nothingBuildsAShellString() {
    // Arguments are passed one by one to the process; a hostile class name is just data.
    List<String> command = command(invocation("p.A Test; rm -rf /"), List.of());
    assertThat(command).contains("-Dtest=p.A Test; rm -rf /,p.A Test; rm -rf /$*");
  }
}

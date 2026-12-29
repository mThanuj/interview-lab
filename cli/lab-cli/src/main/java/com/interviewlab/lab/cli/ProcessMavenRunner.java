package com.interviewlab.lab.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Runs the repository's Maven Wrapper in a child process. Extra Maven arguments (for example
 * {@code -o} for offline) come from the {@code LAB_MAVEN_ARGS} environment variable. The build runs
 * under a {@link ProcessSupervisor}: if it outlives its time limit, or the learner cancels it, it is
 * stopped together with everything it started (Independent Review 005, F-020).
 */
public final class ProcessMavenRunner implements MavenRunner {

  @Override
  public RunResult run(Invocation invocation) throws IOException {
    boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
    Path wrapper = invocation.repoRoot().resolve(windows ? "mvnw.cmd" : "mvnw");
    String extra = System.getenv("LAB_MAVEN_ARGS");
    List<String> extraArgs = extra == null || extra.isBlank() ? List.of() : Arrays.asList(extra.trim().split("\\s+"));
    List<String> command = command(invocation, wrapper.toString(), extraArgs);
    ProcessSupervisor.Outcome outcome =
        ProcessSupervisor.run(command, invocation.repoRoot(), invocation.log(), invocation.timeouts().process(), invocation.timeouts().grace());
    return new RunResult(outcome.exitCode(), terminationOf(outcome, invocation.log(), invocation.timeouts()));
  }

  /**
   * How the build really ended. A build the supervisor stopped keeps its own reason. A build that
   * ended by itself with a failure may still have been stopped from inside: Surefire kills the test
   * JVM at its time limit and Maven then exits with an ordinary error, which the log reveals.
   */
  static com.interviewlab.lab.verify.Termination terminationOf(ProcessSupervisor.Outcome outcome, Path log, Timeouts timeouts) {
    if (!outcome.termination().normal() || outcome.exitCode() == 0 || !MavenLog.surefireForkTimedOut(log)) {
      return outcome.termination();
    }
    return com.interviewlab.lab.verify.Termination.timedOut(
        "the test JVM was stopped after " + timeouts.run().toSeconds() + " s, the limit for all tests");
  }

  /**
   * The Maven command line. {@code -Dtest} limits the run to the named classes (and their nested
   * classes), so unrelated exercises in the module neither run nor fail the build; {@code
   * failIfNoSpecifiedTests=false} keeps upstream reactor modules, which have none of those tests,
   * from failing it. Surefire's tag filters from the profile still apply. An empty class list would
   * mean "everything", so it is refused. Extra arguments go last, so they can override ours.
   */
  static List<String> command(Invocation invocation, String wrapper, List<String> extraArgs) {
    if (invocation.testClasses().isEmpty()) {
      throw new IllegalArgumentException("there are no tests to run for this verification, and an empty filter would run the whole module");
    }
    List<String> command = new ArrayList<>();
    command.add(wrapper);
    command.addAll(List.of("-B", "-q", "-f", invocation.repoRoot().resolve("pom.xml").toString()));
    command.addAll(List.of("-pl", "modules/" + invocation.moduleDir(), "-am"));
    command.addAll(List.of("-P", invocation.mode(), "-Dlab.run.id=" + invocation.runId()));
    command.add(
        "-Dtest="
            + invocation.testClasses().stream().flatMap(c -> java.util.stream.Stream.of(c, c + "$*")).collect(Collectors.joining(",")));
    command.add("-Dsurefire.failIfNoSpecifiedTests=false");
    command.addAll(invocation.timeouts().mavenArguments());
    command.addAll(extraArgs);
    command.add("verify");
    return command;
  }
}

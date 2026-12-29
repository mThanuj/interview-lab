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
 * {@code -o} for offline) come from the {@code LAB_MAVEN_ARGS} environment variable.
 */
public final class ProcessMavenRunner implements MavenRunner {

  @Override
  public int run(Invocation invocation) throws IOException, InterruptedException {
    boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
    Path wrapper = invocation.repoRoot().resolve(windows ? "mvnw.cmd" : "mvnw");
    String extra = System.getenv("LAB_MAVEN_ARGS");
    List<String> extraArgs = extra == null || extra.isBlank() ? List.of() : Arrays.asList(extra.trim().split("\\s+"));
    List<String> command = command(invocation, wrapper.toString(), extraArgs);
    Files.createDirectories(invocation.log().getParent());
    Process process =
        new ProcessBuilder(command)
            .directory(invocation.repoRoot().toFile())
            .redirectErrorStream(true)
            .redirectOutput(invocation.log().toFile())
            .start();
    return process.waitFor();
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
    command.addAll(extraArgs);
    command.add("verify");
    return command;
  }
}

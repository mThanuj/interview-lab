package com.interviewlab.lab.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Runs the repository's Maven Wrapper in a child process. Extra Maven arguments (for example
 * {@code -o} for offline) come from the {@code LAB_MAVEN_ARGS} environment variable.
 */
public final class ProcessMavenRunner implements MavenRunner {

  @Override
  public int run(Invocation invocation) throws IOException, InterruptedException {
    boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
    Path wrapper = invocation.repoRoot().resolve(windows ? "mvnw.cmd" : "mvnw");
    List<String> command = new ArrayList<>();
    command.add(wrapper.toString());
    command.addAll(List.of("-B", "-q", "-f", invocation.repoRoot().resolve("pom.xml").toString()));
    command.addAll(List.of("-pl", "modules/" + invocation.moduleDir(), "-am"));
    command.addAll(List.of("-P", invocation.mode(), "-Dlab.run.id=" + invocation.runId()));
    String extra = System.getenv("LAB_MAVEN_ARGS");
    if (extra != null && !extra.isBlank()) {
      command.addAll(Arrays.asList(extra.trim().split("\\s+")));
    }
    command.add("verify");
    Files.createDirectories(invocation.log().getParent());
    Process process =
        new ProcessBuilder(command)
            .directory(invocation.repoRoot().toFile())
            .redirectErrorStream(true)
            .redirectOutput(invocation.log().toFile())
            .start();
    return process.waitFor();
  }
}

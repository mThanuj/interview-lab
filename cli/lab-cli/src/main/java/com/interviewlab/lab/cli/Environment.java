package com.interviewlab.lab.cli;

import java.io.BufferedReader;
import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Everything the commands touch outside themselves, so tests can replace each part. {@code
 * variables} are the {@code LAB_*} settings (time limits), a copy of the process environment in
 * production.
 */
public record Environment(
    Path repoRoot,
    Path progressFile,
    Clock clock,
    PrintStream out,
    PrintStream err,
    BufferedReader in,
    MavenRunner maven,
    Supplier<String> runIds,
    Map<String, String> variables) {

  public Path logDirectory() {
    return repoRoot.resolve(".lab").resolve("logs");
  }
}

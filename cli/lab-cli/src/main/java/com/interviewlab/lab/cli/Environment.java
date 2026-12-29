package com.interviewlab.lab.cli;

import java.io.BufferedReader;
import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Clock;
import java.util.function.Supplier;

/** Everything the commands touch outside themselves, so tests can replace each part. */
public record Environment(
    Path repoRoot,
    Path progressFile,
    Clock clock,
    PrintStream out,
    PrintStream err,
    BufferedReader in,
    MavenRunner maven,
    Supplier<String> runIds) {

  public Path logDirectory() {
    return repoRoot.resolve(".lab").resolve("logs");
  }
}

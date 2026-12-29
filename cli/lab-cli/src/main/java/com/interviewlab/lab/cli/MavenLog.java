package com.interviewlab.lab.cli;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * What the Maven log says about how the build ended, for the one case the exit code cannot tell:
 * Surefire stopped the test JVM for exceeding its time limit, after which Maven exits by itself with
 * an ordinary build failure (Independent Review 005, F-020; seen with real Maven, Surefire 3.7.0).
 * The log is read only up to {@value #MAX_LINES} lines, so a runaway log costs a bounded amount of work.
 */
final class MavenLog {

  static final int MAX_LINES = 100_000;
  /** Surefire's message when it stops the forked JVM for exceeding {@code forkedProcessTimeoutInSeconds}. */
  private static final String FORK_TIMEOUT = "There was a timeout in the fork";

  private MavenLog() {}

  static boolean surefireForkTimedOut(Path log) {
    if (log == null || !Files.isRegularFile(log)) {
      return false;
    }
    try (BufferedReader reader = Files.newBufferedReader(log, StandardCharsets.UTF_8)) {
      String line;
      int read = 0;
      while ((line = reader.readLine()) != null && read++ < MAX_LINES) {
        if (line.contains(FORK_TIMEOUT)) {
          return true;
        }
      }
    } catch (IOException e) {
      return false; // an unreadable log says nothing; the verdict does not depend on it
    }
    return false;
  }
}

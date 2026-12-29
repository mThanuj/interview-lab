package com.interviewlab.lab.cli;

import java.nio.file.Path;

/** Runs the Maven build for one verification. A seam so tests need no real Maven. */
public interface MavenRunner {

  /**
   * What to run: module {@code moduleDir} of the repository at {@code repoRoot}, in the Maven
   * profile {@code mode}, with {@code runId} stamped into every report it writes, logging to {@code log}.
   */
  record Invocation(Path repoRoot, String moduleDir, String mode, String runId, Path log) {}

  /** Runs the build and returns Maven's exit code. The verdict never trusts this alone. */
  int run(Invocation invocation) throws java.io.IOException, InterruptedException;
}

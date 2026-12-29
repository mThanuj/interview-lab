package com.interviewlab.lab.cli;

import java.nio.file.Path;
import java.util.List;

/** Runs the Maven build for one verification. A seam so tests need no real Maven. */
public interface MavenRunner {

  /**
   * What to run: module {@code moduleDir} of the repository at {@code repoRoot}, in the Maven
   * profile {@code mode}, with {@code runId} stamped into every report it writes, logging to
   * {@code log}. Only the test classes in {@code testClasses} (fully qualified top-level names) are
   * to run: one unit is verified by its own tests, never by the whole module's (Review 004, F-017).
   */
  record Invocation(Path repoRoot, String moduleDir, String mode, String runId, Path log, List<String> testClasses) {
    public Invocation {
      testClasses = List.copyOf(testClasses);
    }
  }

  /** Runs the build and returns Maven's exit code. The verdict never trusts this alone. */
  int run(Invocation invocation) throws java.io.IOException, InterruptedException;
}

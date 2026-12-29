package com.interviewlab.lab.cli;

import com.interviewlab.lab.verify.Termination;
import java.nio.file.Path;
import java.util.List;

/** Runs the Maven build for one verification. A seam so tests need no real Maven. */
public interface MavenRunner {

  /**
   * What to run: module {@code moduleDir} of the repository at {@code repoRoot}, in the Maven
   * profile {@code mode}, with {@code runId} stamped into every report it writes, logging to
   * {@code log}. Only the test classes in {@code testClasses} (fully qualified top-level names) are
   * to run: one unit is verified by its own tests, never by the whole module's (Review 004, F-017).
   * The build must end within {@code timeouts} or be stopped, with every process it started
   * (Review 005, F-020).
   */
  record Invocation(Path repoRoot, String moduleDir, String mode, String runId, Path log, List<String> testClasses, Timeouts timeouts) {
    public Invocation {
      testClasses = List.copyOf(testClasses);
    }
  }

  /**
   * What a build produced: Maven's exit code and how it ended. A build that was stopped for taking
   * too long, or cancelled, has the exit code of the kill; it is never evidence about the code.
   */
  record RunResult(int exitCode, Termination termination) {
    public RunResult {
      termination = termination == null ? Termination.NORMAL : termination;
    }
  }

  /** Runs the build and returns how it ended. The verdict never trusts the exit code alone. */
  RunResult run(Invocation invocation) throws java.io.IOException, InterruptedException;
}

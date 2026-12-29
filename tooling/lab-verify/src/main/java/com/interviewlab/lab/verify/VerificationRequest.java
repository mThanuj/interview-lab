package com.interviewlab.lab.verify;

import java.nio.file.Path;
import java.util.List;
import java.util.OptionalInt;

/**
 * What one verification run was expected to produce.
 *
 * @param reportsDir the Surefire reports directory of the run
 * @param mode the expected {@code lab.verification.mode} (for example {@code learner-verify})
 * @param runId the {@code lab.run.id} passed to this run; reports with another id are ignored
 * @param mainSourceDirectory the expected {@code lab.main.source.directory}, or null to skip
 * @param requiredTests every test method the run must execute (see {@link ExpectedTest}); derived
 *     from the test sources, never from the reports being classified
 * @param additionalClasses test classes whose results count if they ran (learner-authored tests)
 * @param mavenExitCode Maven's exit code, if known
 */
public record VerificationRequest(
    Path reportsDir,
    String mode,
    String runId,
    String mainSourceDirectory,
    List<ExpectedTest> requiredTests,
    List<String> additionalClasses,
    OptionalInt mavenExitCode) {

  /** The distinct classes of the required tests, in plan order. */
  public List<String> requiredClasses() {
    return requiredTests.stream().map(ExpectedTest::className).distinct().toList();
  }

  public VerificationRequest {
    if (reportsDir == null || mode == null || mode.isBlank() || runId == null || runId.isBlank()) {
      throw new IllegalArgumentException("reportsDir, mode, and runId are required");
    }
    requiredTests = List.copyOf(requiredTests);
    additionalClasses = List.copyOf(additionalClasses);
    mavenExitCode = mavenExitCode == null ? OptionalInt.empty() : mavenExitCode;
  }
}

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
 * @param requiredClasses test classes that must each have run at least one test
 * @param additionalClasses test classes whose results count if they ran (learner-authored tests)
 * @param mavenExitCode Maven's exit code, if known
 */
public record VerificationRequest(
    Path reportsDir,
    String mode,
    String runId,
    String mainSourceDirectory,
    List<String> requiredClasses,
    List<String> additionalClasses,
    OptionalInt mavenExitCode) {

  public VerificationRequest {
    if (reportsDir == null || mode == null || mode.isBlank() || runId == null || runId.isBlank()) {
      throw new IllegalArgumentException("reportsDir, mode, and runId are required");
    }
    requiredClasses = List.copyOf(requiredClasses);
    additionalClasses = List.copyOf(additionalClasses);
    mavenExitCode = mavenExitCode == null ? OptionalInt.empty() : mavenExitCode;
  }
}

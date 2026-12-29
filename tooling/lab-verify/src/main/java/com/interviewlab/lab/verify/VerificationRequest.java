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
 * @param subject what is being verified: a unit identifier (or a module name for module-level runs);
 *     it is carried into the verdict so evidence cannot later be attributed to another exercise
 * @param mainSourceDirectory the expected {@code lab.main.source.directory}, or null to skip
 * @param requiredTests every test method the run must execute (see {@link ExpectedTest}); derived
 *     from the test sources, never from the reports being classified
 * @param additionalClasses test classes whose results count if they ran (learner-authored tests)
 * @param mavenExitCode Maven's exit code, if known
 * @param termination how the build ended: by itself, stopped for exceeding its time budget, or
 *     cancelled (Independent Review 005, F-020); a stopped run can never be complete
 */
public record VerificationRequest(
    Path reportsDir,
    String mode,
    String runId,
    String mainSourceDirectory,
    String subject,
    List<ExpectedTest> requiredTests,
    List<String> additionalClasses,
    OptionalInt mavenExitCode,
    Termination termination) {

  /** A request for a build that ended by itself. */
  public VerificationRequest(
      Path reportsDir,
      String mode,
      String runId,
      String mainSourceDirectory,
      String subject,
      List<ExpectedTest> requiredTests,
      List<String> additionalClasses,
      OptionalInt mavenExitCode) {
    this(reportsDir, mode, runId, mainSourceDirectory, subject, requiredTests, additionalClasses, mavenExitCode, Termination.NORMAL);
  }

  /** The distinct classes of the required tests, in plan order. */
  public List<String> requiredClasses() {
    return requiredTests.stream().map(ExpectedTest::className).distinct().toList();
  }

  /** The scope this request verifies: its subject, mode, and the exact plan of required tests. */
  public VerificationScope scope() {
    return VerificationScope.of(subject, mode, requiredTests);
  }

  public VerificationRequest {
    if (reportsDir == null || mode == null || mode.isBlank() || runId == null || runId.isBlank()
        || subject == null || subject.isBlank()) {
      throw new IllegalArgumentException("reportsDir, mode, runId, and subject are required");
    }
    requiredTests = List.copyOf(requiredTests);
    additionalClasses = List.copyOf(additionalClasses);
    mavenExitCode = mavenExitCode == null ? OptionalInt.empty() : mavenExitCode;
    termination = termination == null ? Termination.NORMAL : termination;
  }
}

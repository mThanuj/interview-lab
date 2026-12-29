package com.interviewlab.lab.cli;

import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.validate.AssessmentTests;
import com.interviewlab.lab.progress.AssessmentAttempt;
import com.interviewlab.lab.progress.Profile;
import com.interviewlab.lab.progress.ProgressFile;
import com.interviewlab.lab.progress.ProgressStore;
import com.interviewlab.lab.progress.VerdictMapping;
import com.interviewlab.lab.verify.ExpectedTest;
import com.interviewlab.lab.verify.SurefireVerdicts;
import com.interviewlab.lab.verify.VerdictReport;
import com.interviewlab.lab.verify.VerificationRequest;
import com.interviewlab.lab.verify.VerificationScope;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.OptionalInt;

/**
 * Runs one unit's assessment tests in the {@code assessment} Maven profile and records the result
 * apart from learning (G3). It is a sibling of {@link VerificationService}, not a mode of it, so
 * nothing in the learning path can reach it and nothing here can touch learning progress.
 *
 * <p>What it guarantees, each pinned by {@code AssessmentCliTest}: the required tests and the scope
 * the result must belong to come from the curriculum and the assessment sources, never from the
 * reports; Maven is told a fresh run id and only the unit's own assessment classes; the verdict is
 * computed by {@link SurefireVerdicts}; the result is recorded through {@link
 * ProgressFile#withAssessment}, which refuses evidence that is not for exactly this unit, mode, run,
 * and plan; and an UNVERIFIED result records nothing.
 */
final class AssessmentService {

  private final Environment env;
  private final Catalog catalog;
  private final ProgressStore store;

  AssessmentService(Environment env, Catalog catalog, ProgressStore store) {
    this.env = env;
    this.catalog = catalog;
    this.store = store;
  }

  VerificationService.Result assess(LoadedUnit unit, AssessmentTests.Owned owned) throws IOException, InterruptedException {
    UnitMetadata m = unit.metadata();
    List<ExpectedTest> required = owned.tests();
    String mode = AssessmentAttempt.MODE;
    String runId = env.runIds().get();
    String moduleDir = Catalog.moduleDir(m);
    Path moduleRoot = catalog.moduleRoot(m);
    Path log = env.logDirectory().resolve(m.id() + "-" + mode + "-" + runId + ".log");
    if (owned.classes().isEmpty() || required.isEmpty()) {
      throw new IOException(m.id() + " has no assessment tests, so there is nothing to run");
    }

    Timeouts timeouts;
    try {
      // An assessment is held to the limits of the completion check; the same variables change them.
      timeouts = Timeouts.forTier(Profile.FULL, env.variables());
    } catch (IllegalArgumentException e) {
      throw new IOException("invalid time limit setting: " + e.getMessage(), e);
    }
    MavenRunner.RunResult ran = env.maven().run(new MavenRunner.Invocation(env.repoRoot(), moduleDir, mode, runId, log, owned.classes(), timeouts));

    Path reportsDir = moduleRoot.resolve("target").resolve(mode).resolve("surefire-reports");
    VerificationRequest request =
        new VerificationRequest(
            reportsDir,
            mode,
            runId,
            moduleRoot.resolve("src/main/java").toString(),
            m.id(),
            required,
            List.of(),
            OptionalInt.of(ran.exitCode()),
            ran.termination());
    VerdictReport report = SurefireVerdicts.classify(request);

    // The scope progress expects is derived here from the sources, not read back from the report.
    VerificationScope expected = VerificationScope.of(m.id(), mode, required);
    Instant at = env.clock().instant();
    store.update(p -> p.withAssessment(report, expected, runId, at));
    return new VerificationService.Result(report, expected, VerdictMapping.recordable(report), log, reportsDir, timeouts);
  }
}

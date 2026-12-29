package com.interviewlab.lab.cli;

import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.validate.LearnerTestOwnership;
import com.interviewlab.lab.curriculum.validate.UnitTestPlan;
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
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

/**
 * Verifies one unit in one learner tier and records the result (Independent Review 003, F-013).
 *
 * <p>The required tests and the scope the result must belong to come only from the curriculum and
 * the tier requested, never from the reports. Maven is told a fresh run id, the verdict is computed
 * by {@link SurefireVerdicts}, and the result is recorded through {@link ProgressFile#withVerification},
 * which rejects any report that is not evidence for exactly this unit, tier, run, and plan.
 */
final class VerificationService {

  /** The outcome of one verification: the report, and whether it changed progress. */
  record Result(VerdictReport report, VerificationScope scope, boolean recorded, Path log, Path reportsDir, Timeouts timeouts) {}

  private final Environment env;
  private final Catalog catalog;
  private final ProgressStore store;

  VerificationService(Environment env, Catalog catalog, ProgressStore store) {
    this.env = env;
    this.catalog = catalog;
    this.store = store;
  }

  Result verify(LoadedUnit unit, Profile profile) throws IOException, InterruptedException {
    UnitMetadata m = unit.metadata();
    UnitTestPlan plan = UnitTestPlan.of(m, env.repoRoot());
    List<ExpectedTest> required =
        switch (profile) {
          case QUICK -> plan.quick();
          case FULL -> plan.full();
          case STRESS -> plan.stress();
        };
    String mode = profile.mode();
    String runId = env.runIds().get();
    String moduleDir = Catalog.moduleDir(m);
    Path moduleRoot = catalog.moduleRoot(m);
    Path log = env.logDirectory().resolve(m.id() + "-" + mode + "-" + runId + ".log");

    List<String> learnerTests = profile == Profile.FULL ? ownedLearnerTests(m, env.repoRoot()) : List.of();
    List<String> testClasses = new ArrayList<>(UnitTestPlan.classes(required).stream().map(VerificationService::topLevel).distinct().toList());
    testClasses.addAll(learnerTests);
    if (testClasses.isEmpty()) {
      throw new IOException(m.id() + " has no tests in the " + mode + " tier, so there is nothing to verify");
    }

    Timeouts timeouts;
    try {
      timeouts = Timeouts.forTier(profile, env.variables());
    } catch (IllegalArgumentException e) {
      throw new IOException("invalid time limit setting: " + e.getMessage(), e);
    }
    MavenRunner.RunResult ran = env.maven().run(new MavenRunner.Invocation(env.repoRoot(), moduleDir, mode, runId, log, testClasses, timeouts));

    Path reportsDir = moduleRoot.resolve("target").resolve(mode).resolve("surefire-reports");
    VerificationRequest request =
        new VerificationRequest(
            reportsDir,
            mode,
            runId,
            moduleRoot.resolve("src/main/java").toString(),
            m.id(),
            required,
            learnerTests,
            OptionalInt.of(ran.exitCode()),
            ran.termination());
    VerdictReport report = SurefireVerdicts.classify(request);

    // The scope progress expects is derived here from the curriculum, not read back from the report.
    VerificationScope expected = VerificationScope.of(m.id(), mode, required);
    Instant at = env.clock().instant();
    store.update(p -> p.withVerification(report, expected, runId, at));
    return new Result(report, expected, VerdictMapping.recordable(report), log, reportsDir, timeouts);
  }

  /**
   * The learner-written test classes this unit owns, which count in its full tier. A learner test
   * in no unit's package belongs to nobody and is left out; one that contradicts its directory is an
   * error, because the unit's evidence could not be trusted to be complete.
   */
  private static List<String> ownedLearnerTests(UnitMetadata m, Path repoRoot) throws IOException {
    LearnerTestOwnership.Owned owned = LearnerTestOwnership.forUnit(m, repoRoot);
    if (!owned.problems().isEmpty()) {
      throw new IOException("learner tests of " + m.id() + " cannot be trusted: " + String.join("; ", owned.problems()));
    }
    return owned.classes();
  }

  private static String topLevel(String binaryName) {
    int nested = binaryName.indexOf('$');
    return nested < 0 ? binaryName : binaryName.substring(0, nested);
  }
}

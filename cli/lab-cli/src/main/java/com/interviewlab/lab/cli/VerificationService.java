package com.interviewlab.lab.cli;

import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.validate.ModuleTestPlan;
import com.interviewlab.lab.curriculum.validate.UnitTestPlan;
import com.interviewlab.lab.curriculum.validate.VerificationMode;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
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
  record Result(VerdictReport report, VerificationScope scope, boolean recorded, Path log) {}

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

    int mavenExit = env.maven().run(new MavenRunner.Invocation(env.repoRoot(), moduleDir, mode, runId, log));

    VerificationRequest request =
        new VerificationRequest(
            moduleRoot.resolve("target").resolve(mode).resolve("surefire-reports"),
            mode,
            runId,
            moduleRoot.resolve("src/main/java").toString(),
            m.id(),
            required,
            profile == Profile.FULL ? learnerTestClasses(moduleRoot) : List.of(),
            OptionalInt.of(mavenExit));
    VerdictReport report = SurefireVerdicts.classify(request);

    // The scope progress expects is derived here from the curriculum, not read back from the report.
    VerificationScope expected = VerificationScope.of(m.id(), mode, required);
    Instant at = env.clock().instant();
    store.update(p -> p.withVerification(report, expected, runId, at));
    return new Result(report, expected, VerdictMapping.recordable(report), log);
  }

  /** Learner-authored test classes, which count in the full tier when they run. */
  private static List<String> learnerTestClasses(Path moduleRoot) throws IOException {
    Path learnerRoot = moduleRoot.resolve("src/test/learner/java");
    if (!Files.isDirectory(learnerRoot)) {
      return List.of();
    }
    return ModuleTestPlan.classesOf(ModuleTestPlan.discover(learnerRoot, VerificationMode.LEARNER_VERIFY));
  }
}

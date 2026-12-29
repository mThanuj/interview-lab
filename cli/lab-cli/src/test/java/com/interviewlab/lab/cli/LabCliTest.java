package com.interviewlab.lab.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.progress.Attempt;
import com.interviewlab.lab.progress.MasteryRules;
import com.interviewlab.lab.progress.Outcome;
import com.interviewlab.lab.progress.Profile;
import com.interviewlab.lab.progress.ProgressFile;
import com.interviewlab.lab.progress.ProgressStore;
import com.interviewlab.lab.progress.UnitStatus;
import com.interviewlab.lab.verify.ExpectedTest;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * End-to-end tests of the learner commands against a copy of the real curriculum and the real test
 * sources, with a fake Maven that writes the reports. They are the Independent Review 003, F-013
 * integration tests: whatever a verification produced, progress records it only as the unit, tier,
 * and run it was for.
 */
class LabCliTest {

  private static final String A = "DS-ARRAY-001";
  private static final String B = "DS-ARRAY-002";
  private static final Instant NOW = Instant.parse("2026-12-29T12:00:00Z");

  @TempDir Path repo;

  private ByteArrayOutputStream out;
  private ByteArrayOutputStream err;
  private final AtomicInteger runCounter = new AtomicInteger();

  @BeforeEach
  void copyTheRealRepositoryParts() throws IOException {
    Path real = realRepoRoot();
    for (String part : List.of("curriculum", "modules/020-data-structures/src", "reference-solutions")) {
      copy(real.resolve(part), repo.resolve(part));
    }
    Files.writeString(repo.resolve("mvnw"), "#!/bin/sh\n");
  }

  private static Path realRepoRoot() {
    Path p = Path.of("").toAbsolutePath();
    while (p != null && !Files.isDirectory(p.resolve("curriculum"))) {
      p = p.getParent();
    }
    if (p == null) {
      throw new IllegalStateException("cannot find the repository root from " + Path.of("").toAbsolutePath());
    }
    return p;
  }

  private static void copy(Path from, Path to) throws IOException {
    try (Stream<Path> files = Files.walk(from)) {
      for (Path f : files.toList()) {
        Path target = to.resolve(from.relativize(f).toString());
        if (Files.isDirectory(f)) {
          Files.createDirectories(target);
        } else {
          Files.createDirectories(target.getParent());
          Files.copy(f, target);
        }
      }
    }
  }

  private int lab(FakeMaven maven, String stdin, String... args) {
    out = new ByteArrayOutputStream();
    err = new ByteArrayOutputStream();
    Environment env =
        new Environment(
            repo,
            repo.resolve(".lab/progress.json"),
            Clock.fixed(NOW, ZoneOffset.UTC),
            new PrintStream(out, true, StandardCharsets.UTF_8),
            new PrintStream(err, true, StandardCharsets.UTF_8),
            new BufferedReader(new StringReader(stdin)),
            maven,
            () -> "run-" + runCounter.incrementAndGet());
    return Lab.execute(args, env);
  }

  private int lab(String... args) {
    return lab(maven(inv -> null), "", args);
  }

  private String stdout() {
    return out.toString(StandardCharsets.UTF_8);
  }

  private String stderr() {
    return err.toString(StandardCharsets.UTF_8);
  }

  private UnitMetadata unit(String id) throws IOException {
    return UnitLoader.load(repo.resolve("curriculum")).units().stream()
        .map(UnitLoader.LoadedUnit::metadata)
        .filter(m -> m.id().equals(id))
        .findFirst()
        .orElseThrow();
  }

  private FakeMaven maven(Function<MavenRunner.Invocation, FakeMaven.Run> behaviour) {
    return new FakeMaven(repo, behaviour);
  }

  /** A well-behaved Maven: runs the unit's tests for the requested tier with this outcome. */
  private FakeMaven honest(String unitId, String outcome, int mavenExit) {
    return maven(
        inv -> {
          try {
            return new FakeMaven.Run(inv.mode(), inv.runId(), FakeMaven.planOf(unit(unitId), repo, inv.mode()), outcome, mavenExit);
          } catch (IOException e) {
            throw new IllegalStateException(e);
          }
        });
  }

  private ProgressFile progress() {
    return new ProgressStore(repo.resolve(".lab/progress.json"), Clock.fixed(NOW, ZoneOffset.UTC)).load();
  }

  // ---- F-013: the five required scenarios

  @Test
  void aCorrectlyAssociatedFullLearnerVerificationRecordsCompletion() {
    assertThat(lab(honest(A, "pass", 0), "", "verify", A)).isZero();
    assertThat(stdout()).contains("COMPLETE").contains("recorded in");
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.COMPLETE);
    assertThat(progress().unit(A).attempts()).singleElement().satisfies(a -> {
      assertThat(a.profile()).isEqualTo(Profile.FULL);
      assertThat(a.outcome()).isEqualTo(Outcome.COMPLETE);
    });
  }

  @Test
  void aQuickResultCanNeverBeRecordedAsFullOrCompleteTheUnit() {
    assertThat(lab(honest(A, "pass", 0), "", "test", A)).isZero();
    assertThat(stdout()).contains("does not complete").doesNotContain("recorded as full");
    Attempt attempt = progress().unit(A).attempts().get(0);
    assertThat(attempt.profile()).isEqualTo(Profile.QUICK);
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.IN_PROGRESS);
  }

  @Test
  void quickReportsPresentedAsTheFullRunAreRejectedAndChangeNothing() {
    // Maven was asked for learner-verify but the run wrote the learner-quick reports, tagged as such.
    FakeMaven wrongTier =
        maven(
            inv -> {
              try {
                return new FakeMaven.Run("learner-quick", inv.runId(), FakeMaven.planOf(unit(A), repo, "learner-quick"), "pass", 0);
              } catch (IOException e) {
                throw new IllegalStateException(e);
              }
            });
    // They land in target/learner-quick, so the full tier finds no reports at all.
    assertThat(lab(wrongTier, "", "verify", A)).isEqualTo(4);
    assertThat(stdout()).contains("UNVERIFIED").contains("not recorded");
    assertThat(progress().hasUnit(A)).isFalse();
  }

  @Test
  void aReferenceRunCannotEstablishMastery() {
    // Reports stamped reference-verify but placed where learner-verify reads them.
    FakeMaven reference =
        new FakeMaven(
            repo,
            inv -> {
              try {
                FakeMaven.Run run = new FakeMaven.Run("reference-verify", inv.runId(), FakeMaven.planOf(unit(A), repo, "learner-verify"), "pass", 0);
                return run;
              } catch (IOException e) {
                throw new IllegalStateException(e);
              }
            }) {
          @Override
          public int run(Invocation invocation) throws IOException {
            // Write as reference-verify, then move the reports to the directory the learner tier reads.
            int exit = super.run(new Invocation(invocation.repoRoot(), invocation.moduleDir(), "reference-verify", invocation.runId(), invocation.log()));
            Path module = repo.resolve("modules").resolve(invocation.moduleDir()).resolve("target");
            copy(module.resolve("reference-verify"), module.resolve("learner-verify"));
            return exit;
          }
        };
    assertThat(lab(reference, "", "verify", A)).isEqualTo(4);
    assertThat(stdout()).contains("UNVERIFIED");
    assertThat(progress().hasUnit(A)).isFalse();
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.NOT_STARTED);
  }

  @Test
  void oneUnitsVerificationCannotCompleteAnother() throws IOException {
    // `lab verify A` runs, but the build wrote passing reports for B's tests.
    FakeMaven other =
        maven(
            inv -> {
              try {
                return new FakeMaven.Run(inv.mode(), inv.runId(), FakeMaven.planOf(unit(B), repo, inv.mode()), "pass", 0);
              } catch (IOException e) {
                throw new IllegalStateException(e);
              }
            });
    assertThat(lab(other, "", "verify", A)).isEqualTo(4);
    assertThat(stdout()).contains("UNVERIFIED");
    assertThat(progress().hasUnit(A)).isFalse();
    assertThat(progress().hasUnit(B)).isFalse();
  }

  @Test
  void anUnverifiedResultNeverModifiesExistingMastery() {
    assertThat(lab(honest(A, "pass", 0), "", "verify", A)).isZero();
    ProgressFile completed = progress();
    // Maven now dies without writing reports.
    assertThat(lab(maven(inv -> null), "", "verify", A)).isEqualTo(4);
    assertThat(stdout()).contains("UNVERIFIED");
    assertThat(progress()).isEqualTo(completed);
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.COMPLETE);
  }

  // ---- verdict outcomes and exit codes

  @Test
  void aStubbedSolutionIsIncompleteAndExitsTwo() {
    assertThat(lab(honest(A, "stub", 1), "", "verify", A)).isEqualTo(2);
    assertThat(stdout()).contains("INCOMPLETE");
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.IN_PROGRESS);
  }

  @Test
  void aWrongSolutionIsIncorrectAndExitsThree() {
    assertThat(lab(honest(A, "wrong", 1), "", "verify", A)).isEqualTo(3);
    assertThat(stdout()).contains("INCORRECT");
  }

  @Test
  void aFailedQuickRunAfterACompletionDoesNotUndoIt() {
    assertThat(lab(honest(A, "pass", 0), "", "verify", A)).isZero();
    assertThat(lab(honest(A, "wrong", 1), "", "test", A)).isEqualTo(3);
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.COMPLETE);
  }

  @Test
  void aStressRunIsRecordedAsStressAndNeverChangesStatus() {
    assertThat(lab(honest(A, "pass", 0), "", "verify", "--stress", A)).isZero();
    assertThat(progress().unit(A).attempts()).singleElement().satisfies(a -> assertThat(a.profile()).isEqualTo(Profile.STRESS));
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.IN_PROGRESS);
  }

  @Test
  void eachVerificationGetsAFreshRunIdPassedToMaven() {
    FakeMaven maven = honest(A, "pass", 0);
    lab(maven, "", "test", A);
    lab(maven, "", "test", A);
    assertThat(maven.invocations).extracting(MavenRunner.Invocation::runId).containsExactly("run-1", "run-2");
    assertThat(maven.invocations).allSatisfy(i -> {
      assertThat(i.mode()).isEqualTo("learner-quick");
      assertThat(i.moduleDir()).isEqualTo("020-data-structures");
    });
  }

  // ---- the other commands

  @Test
  void anUnknownUnitIsAUsageError() {
    assertThat(lab("verify", "DS-NOPE-999")).isEqualTo(1);
    assertThat(stderr()).contains("no unit with id DS-NOPE-999");
    assertThat(lab("status", "DS-NOPE-999")).isEqualTo(1);
  }

  @Test
  void anUnknownCommandIsAUsageError() {
    assertThat(lab("frobnicate")).isEqualTo(1);
  }

  @Test
  void listShowsEveryUnitWithItsStatus() {
    assertThat(lab("list")).isZero();
    assertThat(stdout()).contains(A).contains(B).contains("NOT_STARTED");
  }

  @Test
  void startRecordsTheStartAndPointsAtTheStarterCode() {
    assertThat(lab("start", A)).isZero();
    assertThat(stdout()).contains("modules/020-data-structures/src/main/java").contains("lab verify " + A);
    assertThat(MasteryRules.status(progress().unit(A))).isEqualTo(UnitStatus.IN_PROGRESS);
  }

  @Test
  void hintsAreProgressiveAndMarkLaterAttemptsAssisted() {
    assertThat(lab("hint", A, "3")).isEqualTo(1);
    assertThat(stderr()).contains("view hint 1 first");
    assertThat(lab("hint", A)).isZero();
    assertThat(stdout()).contains("Hint 1 of 5");
    assertThat(lab("hint", A)).isZero();
    assertThat(progress().unit(A).hintLevel()).isEqualTo(2);
    assertThat(lab("hint", A, "1")).isZero();
    assertThat(progress().unit(A).hintLevel()).isEqualTo(2);
    assertThat(lab(honest(A, "pass", 0), "", "verify", A)).isZero();
    assertThat(progress().unit(A).attempts().get(0).assisted()).isTrue();
    assertThat(MasteryRules.completedWithAssistance(progress().unit(A))).isTrue();
  }

  @Test
  void thereAreOnlyFiveHints() {
    for (int i = 0; i < 5; i++) {
      assertThat(lab("hint", A)).isZero();
    }
    assertThat(lab("hint", A)).isEqualTo(1);
    assertThat(stderr()).contains("viewed every hint");
  }

  @Test
  void theSolutionIsOnlyRevealedAfterConfirmation() {
    assertThat(lab(maven(i -> null), "no\n", "solution", A)).isEqualTo(1);
    assertThat(stdout()).contains("not revealed");
    assertThat(progress().unit(A).solutionViewed()).isFalse();
    assertThat(lab(maven(i -> null), "yes\n", "solution", A)).isZero();
    assertThat(stdout()).contains("reference-solutions/020-data-structures/src/main/java");
    assertThat(progress().unit(A).solutionViewed()).isTrue();
    assertThat(lab(maven(i -> null), "", "solution", "--yes", A)).isZero();
  }

  @Test
  void aSolutionPromptWithNoInputIsNotConfirmation() {
    assertThat(lab(maven(i -> null), "", "solution", A)).isEqualTo(1);
    assertThat(progress().unit(A).solutionViewed()).isFalse();
  }

  @Test
  void statusShowsAttemptsAndAssistance() {
    lab("hint", A);
    lab(honest(A, "pass", 0), "", "verify", A);
    assertThat(lab("status", A)).isZero();
    assertThat(stdout()).contains("status: COMPLETE").contains("completed with assistance").contains("FULL").contains("passed=");
  }

  @Test
  void dueListsOnlyCompletedUnitsWhoseRevisionIsDue() {
    assertThat(lab("due")).isZero();
    assertThat(stdout()).contains("nothing is due");
  }

  @Test
  void aCorruptProgressFileIsAnEnvironmentErrorAndIsLeftAlone() throws IOException {
    Files.createDirectories(repo.resolve(".lab"));
    Files.writeString(repo.resolve(".lab/progress.json"), "{not json");
    assertThat(lab("list")).isEqualTo(4);
    assertThat(stderr()).contains("lab:");
    assertThat(Files.readString(repo.resolve(".lab/progress.json"))).isEqualTo("{not json");
  }

  @Test
  void doctorPassesOnTheRealCurriculum() {
    assertThat(lab("doctor")).isZero();
    assertThat(stdout()).contains("ok   curriculum: 0 violation(s)");
  }
}

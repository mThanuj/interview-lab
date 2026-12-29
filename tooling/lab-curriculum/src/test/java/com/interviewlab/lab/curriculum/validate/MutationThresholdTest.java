package com.interviewlab.lab.curriculum.validate;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.model.VerificationSpec.Mutation;
import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * G2 (OD-005): each exercise records the PIT score its tests must reach, and why. The verification
 * policy forbids arbitrary score targets, so a threshold without a stated reason is rejected, and a
 * recorded result below its own threshold is rejected. The CI job (MutationCheck) enforces the
 * threshold against a real PIT report; this class pins what a verification.yaml may say.
 */
class MutationThresholdTest {

  private static final Path FILE = Path.of("verification.yaml");
  private static final String REASON = "kills all 16 negative controls; 2 documented equivalent mutants";

  private static Mutation notRun(Double threshold, String justification) {
    return new Mutation("pit", "not-run", null, null, null, null, null, threshold, justification);
  }

  private static Mutation run(double score, Double threshold, String justification) {
    return new Mutation("pit", "run", null, "2026-12-29", 40, (int) Math.round(score * 40 / 100), score, threshold, justification);
  }

  private static List<String> messages(Mutation mutation) {
    List<Violation> out = new ArrayList<>();
    MutationThresholds.check(mutation, FILE, out);
    out.forEach(v -> assertThat(v.code()).isEqualTo("INVALID_VERIFICATION"));
    return out.stream().map(Violation::message).toList();
  }

  // ---- a threshold needs a reason

  @Test
  void aThresholdWithAJustificationIsAccepted() {
    assertThat(messages(notRun(90.0, REASON))).isEmpty();
  }

  @Test
  void aMissingThresholdIsRejectedBecauseTheCiJobHasNothingToEnforce() {
    assertThat(messages(notRun(null, REASON))).singleElement().satisfies(m -> assertThat(m).contains("mutation threshold is required"));
  }

  @Test
  void aThresholdWithoutAJustificationIsRejectedWhateverTheNumber() {
    for (String blank : new String[] {null, "", "   ", "\n\t "}) {
      assertThat(messages(notRun(90.0, blank))).as("justification '%s'", blank).singleElement().satisfies(m -> assertThat(m).contains("justification is required"));
    }
  }

  @Test
  void aJustificationTooShortToExplainAnythingIsRejected() {
    assertThat(messages(notRun(90.0, "x".repeat(19)))).singleElement().satisfies(m -> assertThat(m).contains("too short").contains("20"));
    assertThat(messages(notRun(90.0, "x".repeat(20)))).isEmpty();
    assertThat(messages(notRun(90.0, "   " + "x".repeat(10) + "   "))).as("padding does not count").hasSize(1);
  }

  @Test
  void aMissingThresholdAndAMissingJustificationAreBothReported() {
    assertThat(messages(notRun(null, null))).hasSize(2);
  }

  // ---- the number

  @Test
  void aThresholdMustBeAboveZeroAndAtMostOneHundred() {
    for (double bad : new double[] {0.0, -1.0, -0.0001, 100.0001, 101.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
      assertThat(messages(notRun(bad, REASON))).as("threshold %s", bad).singleElement().satisfies(m -> assertThat(m).contains("above 0 and at most 100"));
    }
    for (double good : new double[] {0.0001, 1.0, 50.0, 99.9, 100.0}) {
      assertThat(messages(notRun(good, REASON))).as("threshold %s", good).isEmpty();
    }
  }

  // ---- a recorded result must meet its own threshold

  @Test
  void aRecordedScoreBelowItsThresholdIsRejected() {
    assertThat(messages(run(87.5, 90.0, REASON))).singleElement().satisfies(m -> assertThat(m).contains("below its threshold").contains("87.5").contains("90.0"));
  }

  @Test
  void aRecordedScoreAtOrAboveItsThresholdIsAccepted() {
    assertThat(messages(run(90.0, 90.0, REASON))).isEmpty();
    assertThat(messages(run(95.0, 90.0, REASON))).isEmpty();
    assertThat(messages(run(100.0, 100.0, REASON))).isEmpty();
  }

  @Test
  void aNotRunMutationIsNotComparedWithItsThreshold() {
    assertThat(messages(notRun(100.0, REASON))).isEmpty();
  }

  @Test
  void aScoreOnANotRunMutationIsLeftToTheExistingCheckAndNotComparedHere() {
    Mutation scoredButNotRun = new Mutation("pit", "not-run", null, null, null, null, 50.0, 90.0, REASON);
    assertThat(messages(scoredButNotRun)).isEmpty();
  }

  @Test
  void anUnusableThresholdIsReportedOnceWithoutBeingComparedWithTheScore() {
    assertThat(messages(run(50.0, null, REASON))).singleElement().satisfies(m -> assertThat(m).contains("threshold is required"));
    assertThat(messages(run(50.0, Double.NaN, REASON))).singleElement().satisfies(m -> assertThat(m).contains("above 0 and at most 100"));
    assertThat(messages(run(50.0, 150.0, REASON))).singleElement().satisfies(m -> assertThat(m).contains("above 0 and at most 100"));
  }

  @Test
  void aMissingMutationSectionIsLeftToTheExistingCheck() {
    assertThat(messages(null)).isEmpty();
  }

  // ---- end to end, on copies of the real units

  @TempDir Path repo;

  private static final String UNIT_A =
      "curriculum/020-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics/verification.yaml";

  private void copyRealRepository() throws IOException {
    Path real = Path.of("").toAbsolutePath();
    while (real != null && !Files.isDirectory(real.resolve("curriculum"))) {
      real = real.getParent();
    }
    for (String part : List.of("curriculum", "modules/020-data-structures/src", "reference-solutions/020-data-structures/src", "reference-solutions/020-data-structures/negative-controls")) {
      Path from = real.resolve(part);
      try (Stream<Path> files = Files.walk(from)) {
        for (Path f : files.toList()) {
          Path target = repo.resolve(real.relativize(f).toString());
          if (Files.isDirectory(f)) {
            Files.createDirectories(target);
          } else {
            Files.createDirectories(target.getParent());
            Files.copy(f, target);
          }
        }
      }
    }
  }

  private String mutationBlock() throws IOException {
    String text = Files.readString(repo.resolve(UNIT_A));
    int from = text.indexOf("\nmutation:\n") + 1;
    int to = text.indexOf("\nlimitations:");
    return text.substring(from, to + 1);
  }

  private List<String> validateWith(String block) throws IOException {
    String text = Files.readString(repo.resolve(UNIT_A));
    Files.writeString(repo.resolve(UNIT_A), text.replace(mutationBlock(), block));
    return CurriculumValidator.validate(repo).stream().map(v -> v.code() + ": " + v.message()).toList();
  }

  @Test
  void bothRealUnitsRecordAThresholdAndItsReasonAndValidate() throws IOException {
    copyRealRepository();
    assertThat(CurriculumValidator.validate(repo)).isEmpty();
    assertThat(mutationBlock()).contains("threshold:").contains("justification:");
  }

  @Test
  void aRealUnitWithoutAJustificationFailsTheCurriculumValidator() throws IOException {
    copyRealRepository();
    assertThat(validateWith("mutation:\n  tool: pit\n  status: not-run\n  threshold: 90\n")).singleElement().satisfies(m -> assertThat(m).startsWith("INVALID_VERIFICATION").contains("justification is required"));
  }

  @Test
  void aRealUnitWithoutAThresholdFailsTheCurriculumValidator() throws IOException {
    copyRealRepository();
    assertThat(validateWith("mutation:\n  tool: pit\n  status: not-run\n")).anySatisfy(m -> assertThat(m).contains("threshold is required"));
  }

  @Test
  void anUnknownMutationKeyIsStillRejectedByTheStrictLoader() throws IOException {
    copyRealRepository();
    String block = mutationBlock();
    assertThat(validateWith(block + "  thresold: 90\n")).anySatisfy(m -> assertThat(m).startsWith("INVALID_VERIFICATION").contains("thresold"));
  }

  @Test
  void aRealUnitWithAThresholdAndAReasonIsAccepted() throws IOException {
    copyRealRepository();
    assertThat(validateWith("mutation:\n  tool: pit\n  status: not-run\n  threshold: 85.5\n  justification: \"" + REASON + "\"\n")).isEmpty();
  }
}

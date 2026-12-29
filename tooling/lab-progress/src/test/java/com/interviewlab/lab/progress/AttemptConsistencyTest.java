package com.interviewlab.lab.progress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Independent Review 002, F-008: an attempt cannot record an outcome its counts contradict. */
class AttemptConsistencyTest {

  private static final Instant T = Instant.parse("2026-12-28T10:00:00Z");

  private static Attempt make(Outcome outcome, int passed, int incomplete, int incorrect, int skipped) {
    return Attempt.of(T, Profile.FULL, outcome, passed, incomplete, incorrect, skipped, false);
  }

  private static void rejected(Outcome outcome, int passed, int incomplete, int incorrect, int skipped, String why) {
    assertThatThrownBy(() -> make(outcome, passed, incomplete, incorrect, skipped))
        .as(outcome + " " + passed + "/" + incomplete + "/" + incorrect + "/" + skipped)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining(why);
  }

  // ---- COMPLETE

  @Test
  void completeNeedsAtLeastOnePassedTestAndNothingElse() {
    assertThat(make(Outcome.COMPLETE, 1, 0, 0, 0).outcome()).isEqualTo(Outcome.COMPLETE);
    assertThat(make(Outcome.COMPLETE, 63, 0, 0, 0).passed()).isEqualTo(63);
  }

  @Test
  void completeWithNoPassedTestsIsRejectedBecauseNothingWasVerified() {
    rejected(Outcome.COMPLETE, 0, 0, 0, 0, "passed");
  }

  @Test
  void completeWithAnIncompleteTestIsRejected() {
    rejected(Outcome.COMPLETE, 5, 1, 0, 0, "COMPLETE");
  }

  @Test
  void completeWithAnIncorrectTestIsRejected() {
    rejected(Outcome.COMPLETE, 5, 0, 1, 0, "COMPLETE");
  }

  @Test
  void completeWithASkippedRequiredTestIsRejected() {
    rejected(Outcome.COMPLETE, 5, 0, 0, 1, "COMPLETE");
  }

  // ---- INCORRECT

  @Test
  void incorrectNeedsAtLeastOneIncorrectTest() {
    assertThat(make(Outcome.INCORRECT, 0, 0, 1, 0).outcome()).isEqualTo(Outcome.INCORRECT);
    assertThat(make(Outcome.INCORRECT, 40, 3, 2, 1).outcome()).isEqualTo(Outcome.INCORRECT);
  }

  @Test
  void incorrectWithoutAnIncorrectTestIsRejected() {
    rejected(Outcome.INCORRECT, 10, 0, 0, 0, "INCORRECT");
    rejected(Outcome.INCORRECT, 0, 5, 0, 0, "INCORRECT");
    rejected(Outcome.INCORRECT, 0, 0, 0, 3, "INCORRECT");
  }

  // ---- INCOMPLETE

  @Test
  void countsAtTheTopOfTheIntRangeDoNotOverflowTheIncompleteCheck() {
    // incomplete + skipped overflows int and goes negative; the rule must not read that as "no evidence".
    int max = Integer.MAX_VALUE;
    assertThat(make(Outcome.INCOMPLETE, 0, max, 0, max).outcome()).isEqualTo(Outcome.INCOMPLETE);
    assertThat(make(Outcome.INCOMPLETE, max, max, 0, 1).outcome()).isEqualTo(Outcome.INCOMPLETE);
    assertThat(make(Outcome.INCOMPLETE, 0, 1, 0, max).outcome()).isEqualTo(Outcome.INCOMPLETE);
    assertThat(make(Outcome.COMPLETE, max, 0, 0, 0).outcome()).isEqualTo(Outcome.COMPLETE);
    assertThat(make(Outcome.INCORRECT, 0, max, max, max).outcome()).isEqualTo(Outcome.INCORRECT);
    assertThatThrownBy(() -> make(Outcome.COMPLETE, max, max, 0, max)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void incompleteNeedsIncompleteOrSkippedEvidenceAndNoIncorrectTest() {
    assertThat(make(Outcome.INCOMPLETE, 0, 45, 0, 0).outcome()).isEqualTo(Outcome.INCOMPLETE);
    assertThat(make(Outcome.INCOMPLETE, 10, 0, 0, 2).outcome()).isEqualTo(Outcome.INCOMPLETE);
    assertThat(make(Outcome.INCOMPLETE, 10, 3, 0, 2).outcome()).isEqualTo(Outcome.INCOMPLETE);
  }

  @Test
  void incompleteWithNoIncompleteOrSkippedEvidenceIsRejected() {
    rejected(Outcome.INCOMPLETE, 10, 0, 0, 0, "INCOMPLETE");
    rejected(Outcome.INCOMPLETE, 0, 0, 0, 0, "INCOMPLETE");
  }

  @Test
  void incompleteWithAnIncorrectTestIsRejectedBecauseThatIsIncorrect() {
    rejected(Outcome.INCOMPLETE, 0, 5, 1, 0, "INCOMPLETE");
  }

  // ---- skipped counts are validated like the others

  @Test
  void aNegativeSkippedCountIsRejected() {
    assertThatThrownBy(() -> make(Outcome.INCOMPLETE, 0, 1, 0, -1)).isInstanceOf(IllegalArgumentException.class);
  }

  // ---- exhaustive: every outcome and small count combination is accepted only if it matches the rules

  @Test
  void everySmallCombinationIsAcceptedExactlyWhenItMatchesTheDocumentedRules() {
    int checked = 0;
    for (Outcome outcome : Outcome.values()) {
      for (int passed = 0; passed <= 2; passed++) {
        for (int incomplete = 0; incomplete <= 2; incomplete++) {
          for (int incorrect = 0; incorrect <= 2; incorrect++) {
            for (int skipped = 0; skipped <= 2; skipped++) {
              boolean expected =
                  switch (outcome) {
                    case COMPLETE -> passed >= 1 && incomplete == 0 && incorrect == 0 && skipped == 0;
                    case INCORRECT -> incorrect >= 1;
                    case INCOMPLETE -> incorrect == 0 && (incomplete >= 1 || skipped >= 1);
                  };
              boolean accepted;
              try {
                make(outcome, passed, incomplete, incorrect, skipped);
                accepted = true;
              } catch (IllegalArgumentException e) {
                accepted = false;
              }
              assertThat(accepted)
                  .as(outcome + " passed=" + passed + " incomplete=" + incomplete + " incorrect=" + incorrect + " skipped=" + skipped)
                  .isEqualTo(expected);
              checked++;
            }
          }
        }
      }
    }
    assertThat(checked).isEqualTo(3 * 81);
  }

  // ---- assistance consistency

  @Test
  void anAttemptMarkedAssistedNeedsAHintOrSolutionViewInTheUnit() {
    Attempt assisted = Attempt.of(T, Profile.FULL, Outcome.COMPLETE, 1, 0, 0, 0, true);
    assertThatThrownBy(() -> new UnitProgress(null, 0, false, java.util.List.of(assisted)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("assisted");
    assertThat(new UnitProgress(null, 1, false, java.util.List.of(assisted)).attempts()).hasSize(1);
    assertThat(new UnitProgress(null, 0, true, java.util.List.of(assisted)).attempts()).hasSize(1);
  }

  @Test
  void recordingANewAttemptMustMatchTheUnitsCurrentAssistanceState() {
    ProgressFile viewed = ProgressFile.empty().withHint("DS-ARRAY-001", 2);
    Attempt unassisted = Attempt.of(T, Profile.FULL, Outcome.COMPLETE, 1, 0, 0, 0, false);
    assertThatThrownBy(() -> viewed.withAttempt("DS-ARRAY-001", unassisted))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("assist");

    ProgressFile fresh = ProgressFile.empty();
    Attempt claimsAssistance = Attempt.of(T, Profile.FULL, Outcome.COMPLETE, 1, 0, 0, 0, true);
    assertThatThrownBy(() -> fresh.withAttempt("DS-ARRAY-001", claimsAssistance))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aHintViewedAfterAnAttemptDoesNotRewriteThatAttemptsAssistance() {
    ProgressFile p =
        ProgressFile.empty()
            .withAttempt("DS-ARRAY-001", Attempt.of(T, Profile.FULL, Outcome.COMPLETE, 1, 0, 0, 0, false))
            .withHint("DS-ARRAY-001", 1);
    assertThat(p.unit("DS-ARRAY-001").attempts().get(0).assisted()).isFalse();
    assertThat(p.unit("DS-ARRAY-001").assisted()).isTrue();
  }
}

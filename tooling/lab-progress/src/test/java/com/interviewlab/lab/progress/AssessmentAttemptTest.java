package com.interviewlab.lab.progress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * An assessment attempt carries the same evidence rules as a learning attempt (Independent Review
 * 002, F-008): its counts are the evidence for its outcome, and a record that contradicts itself is
 * rejected when it is built and when a file is read.
 */
class AssessmentAttemptTest {

  private static final Instant T = Instant.parse("2026-12-29T10:00:00Z");

  private static AssessmentAttempt make(Outcome outcome, int passed, int incomplete, int incorrect, int skipped) {
    return AssessmentAttempt.of(T, outcome, passed, incomplete, incorrect, skipped, false);
  }

  private static void rejected(Outcome outcome, int passed, int incomplete, int incorrect, int skipped, String why) {
    assertThatThrownBy(() -> make(outcome, passed, incomplete, incorrect, skipped))
        .as(outcome + " " + passed + "/" + incomplete + "/" + incorrect + "/" + skipped)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining(why);
  }

  @Test
  void theModeThatProducesAnAssessmentAttemptIsAssessmentAndNothingElse() {
    assertThat(AssessmentAttempt.MODE).isEqualTo("assessment");
  }

  @Test
  void completeNeedsAtLeastOnePassedTestAndNothingElse() {
    assertThat(make(Outcome.COMPLETE, 1, 0, 0, 0).outcome()).isEqualTo(Outcome.COMPLETE);
    rejected(Outcome.COMPLETE, 0, 0, 0, 0, "passed");
    rejected(Outcome.COMPLETE, 5, 1, 0, 0, "COMPLETE");
    rejected(Outcome.COMPLETE, 5, 0, 1, 0, "COMPLETE");
    rejected(Outcome.COMPLETE, 5, 0, 0, 1, "COMPLETE");
  }

  @Test
  void incorrectNeedsAnIncorrectTest() {
    assertThat(make(Outcome.INCORRECT, 40, 3, 2, 1).outcome()).isEqualTo(Outcome.INCORRECT);
    rejected(Outcome.INCORRECT, 10, 0, 0, 0, "INCORRECT");
    rejected(Outcome.INCORRECT, 0, 5, 0, 3, "INCORRECT");
  }

  @Test
  void incompleteNeedsIncompleteOrSkippedEvidenceAndNoIncorrectTest() {
    assertThat(make(Outcome.INCOMPLETE, 0, 4, 0, 0).outcome()).isEqualTo(Outcome.INCOMPLETE);
    assertThat(make(Outcome.INCOMPLETE, 2, 0, 0, 1).outcome()).isEqualTo(Outcome.INCOMPLETE);
    rejected(Outcome.INCOMPLETE, 5, 0, 0, 0, "INCOMPLETE");
    rejected(Outcome.INCOMPLETE, 0, 1, 1, 0, "INCORRECT");
  }

  @Test
  void countsAtTheTopOfTheIntRangeDoNotOverflowTheEvidenceChecks() {
    int max = Integer.MAX_VALUE;
    assertThat(make(Outcome.INCOMPLETE, 0, max, 0, max).outcome()).isEqualTo(Outcome.INCOMPLETE);
    assertThat(make(Outcome.COMPLETE, max, 0, 0, 0).outcome()).isEqualTo(Outcome.COMPLETE);
    assertThatThrownBy(() -> make(Outcome.COMPLETE, max, max, 0, max)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aNegativeCountIsRejected() {
    for (int[] counts : new int[][] {{-1, 0, 0, 0}, {1, -1, 0, 0}, {1, 0, -1, 0}, {1, 0, 0, -1}}) {
      assertThatThrownBy(() -> make(Outcome.COMPLETE, counts[0], counts[1], counts[2], counts[3]))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("negative");
    }
  }

  @Test
  void theTimeAndOutcomeAreRequiredAndTheTimeMustBeAnInstant() {
    assertThatThrownBy(() -> new AssessmentAttempt(null, Outcome.COMPLETE, 1, 0, 0, 0, false))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("time");
    assertThatThrownBy(() -> new AssessmentAttempt("tomorrow", Outcome.COMPLETE, 1, 0, 0, 0, false))
        .isInstanceOf(RuntimeException.class);
    assertThatThrownBy(() -> new AssessmentAttempt(T.toString(), null, 1, 0, 0, 0, false))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("outcome");
  }

  @Test
  void theInstantIsTheParsedTime() {
    assertThat(make(Outcome.COMPLETE, 1, 0, 0, 0).instant()).isEqualTo(T);
    assertThat(AssessmentAttempt.of(T, Outcome.COMPLETE, 1, 0, 0, 0, true).assisted()).isTrue();
  }
}

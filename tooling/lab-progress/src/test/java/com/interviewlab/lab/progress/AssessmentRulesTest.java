package com.interviewlab.lab.progress;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * What the recorded assessment attempts mean (G3). An assisted attempt never counts as unaided
 * mastery, however it ended; the unaided result is the latest unassisted attempt, so a regression
 * shows, exactly as for learning completion (docs/curriculum/MASTERY_RULES.md).
 */
class AssessmentRulesTest {

  private static final Instant T0 = Instant.parse("2026-12-29T00:00:00Z");

  private static Instant minute(long n) {
    return T0.plus(Duration.ofMinutes(n));
  }

  private static AssessmentAttempt a(long minute, Outcome o, boolean assisted) {
    return AssessmentAttempt.of(
        minute(minute), o, o == Outcome.COMPLETE ? 1 : 0, o == Outcome.INCOMPLETE ? 1 : 0, o == Outcome.INCORRECT ? 1 : 0, 0, assisted);
  }

  private static UnitProgress unit(AssessmentAttempt... attempts) {
    boolean anyAssisted = List.of(attempts).stream().anyMatch(AssessmentAttempt::assisted);
    return new UnitProgress(null, anyAssisted ? 1 : 0, false, List.of(), List.of(attempts), null);
  }

  @Test
  void aUnitWithNoAssessmentHasNoResultAndNoMastery() {
    UnitProgress none = UnitProgress.empty();
    assertThat(AssessmentRules.unaidedResult(none)).isEmpty();
    assertThat(AssessmentRules.assistedResult(none)).isEmpty();
    assertThat(AssessmentRules.unaidedMastery(none)).isFalse();
    assertThat(AssessmentRules.attempts(none, false)).isEmpty();
    assertThat(AssessmentRules.attempts(none, true)).isEmpty();
  }

  @Test
  void anUnassistedCompleteAttemptIsUnaidedMastery() {
    UnitProgress u = unit(a(1, Outcome.COMPLETE, false));
    assertThat(AssessmentRules.unaidedMastery(u)).isTrue();
    assertThat(AssessmentRules.unaidedResult(u)).contains(Outcome.COMPLETE);
    assertThat(AssessmentRules.assistedResult(u)).isEmpty();
  }

  @Test
  void anAssistedCompleteAttemptIsNeverUnaidedMastery() {
    UnitProgress u = unit(a(1, Outcome.COMPLETE, true));
    assertThat(AssessmentRules.unaidedMastery(u)).isFalse();
    assertThat(AssessmentRules.unaidedResult(u)).isEmpty();
    assertThat(AssessmentRules.assistedResult(u)).contains(Outcome.COMPLETE);
  }

  @Test
  void onlyUnassistedAttemptsDecideTheUnaidedResult() {
    UnitProgress u =
        unit(a(1, Outcome.INCORRECT, false), a(2, Outcome.COMPLETE, true), a(3, Outcome.COMPLETE, true));
    assertThat(AssessmentRules.unaidedResult(u)).contains(Outcome.INCORRECT);
    assertThat(AssessmentRules.unaidedMastery(u)).isFalse();
    assertThat(AssessmentRules.assistedResult(u)).contains(Outcome.COMPLETE);
  }

  @Test
  void aLaterUnassistedFailureRevokesUnaidedMasteryLikeLearningCompletion() {
    UnitProgress u = unit(a(1, Outcome.COMPLETE, false), a(2, Outcome.INCORRECT, false));
    assertThat(AssessmentRules.unaidedMastery(u)).isFalse();
    assertThat(AssessmentRules.unaidedResult(u)).contains(Outcome.INCORRECT);
  }

  @Test
  void aLaterAssistedAttemptDoesNotRevokeAnEarlierUnaidedCompletion() {
    UnitProgress u = unit(a(1, Outcome.COMPLETE, false), a(2, Outcome.INCORRECT, true));
    assertThat(AssessmentRules.unaidedMastery(u)).isTrue();
    assertThat(AssessmentRules.assistedResult(u)).contains(Outcome.INCORRECT);
  }

  @Test
  void theLatestAttemptDecidesByTimeNotByListingOrder() {
    UnitProgress u = unit(a(5, Outcome.COMPLETE, false), a(2, Outcome.INCORRECT, false));
    assertThat(AssessmentRules.unaidedResult(u)).contains(Outcome.COMPLETE);
    assertThat(AssessmentRules.latest(u, false)).get().extracting(AssessmentAttempt::at).isEqualTo(minute(5).toString());
  }

  @Test
  void attemptsAtTheSameInstantKeepTheirRecordedOrder() {
    UnitProgress completeLast = unit(a(3, Outcome.INCORRECT, false), a(3, Outcome.COMPLETE, false));
    UnitProgress completeFirst = unit(a(3, Outcome.COMPLETE, false), a(3, Outcome.INCORRECT, false));
    assertThat(AssessmentRules.unaidedMastery(completeLast)).isTrue();
    assertThat(AssessmentRules.unaidedMastery(completeFirst)).isFalse();
  }

  @Test
  void theSameInstantWrittenDifferentlyIsTheSameInstant() {
    AssessmentAttempt first = new AssessmentAttempt("2026-12-29T00:03:00Z", Outcome.INCORRECT, 0, 0, 1, 0, false);
    AssessmentAttempt second = new AssessmentAttempt("2026-12-29T00:03:00.000Z", Outcome.COMPLETE, 1, 0, 0, 0, false);
    assertThat(AssessmentRules.unaidedMastery(unit(first, second))).isTrue();
  }

  @Test
  void attemptsAreListedByAssistanceInRecordedOrder() {
    AssessmentAttempt one = a(1, Outcome.INCORRECT, false);
    AssessmentAttempt two = a(2, Outcome.COMPLETE, true);
    AssessmentAttempt three = a(3, Outcome.COMPLETE, true);
    UnitProgress u = unit(one, two, three);
    assertThat(AssessmentRules.attempts(u, false)).containsExactly(one);
    assertThat(AssessmentRules.attempts(u, true)).containsExactly(two, three);
  }

  @Test
  void assessmentsNeverChangeLearningStatusOrRevisionDates() {
    UnitProgress withAssessments = unit(a(1, Outcome.COMPLETE, false));
    assertThat(MasteryRules.status(withAssessments)).isEqualTo(UnitStatus.NOT_STARTED);
    assertThat(MasteryRules.nextRevisionDue(withAssessments)).isEmpty();
    assertThat(MasteryRules.revisionDue(withAssessments, minute(10_000_000))).isFalse();
  }
}

package com.interviewlab.lab.progress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.interviewlab.lab.verify.Verdict;
import com.interviewlab.lab.verify.VerdictReport;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Independent Review 002, F-008: the explicit mapping from a verification verdict to a progress
 * attempt, before any CLI command uses it.
 */
class VerdictMappingTest {

  private static final Instant T = Instant.parse("2026-12-28T10:00:00Z");
  private static final String ID = "DS-ARRAY-001";

  private static VerdictReport report(Verdict v, int passed, int incomplete, int incorrect, int skipped) {
    return new VerdictReport(v, passed, incomplete, incorrect, skipped, 0, List.of());
  }

  @Test
  void completeMapsToACompleteAttemptWithTheSameCounts() {
    Optional<Attempt> a = VerdictMapping.attempt(report(Verdict.COMPLETE, 63, 0, 0, 0), Profile.FULL, T, false);
    assertThat(a).isPresent();
    assertThat(a.get().outcome()).isEqualTo(Outcome.COMPLETE);
    assertThat(a.get().passed()).isEqualTo(63);
    assertThat(a.get().profile()).isEqualTo(Profile.FULL);
    assertThat(a.get().instant()).isEqualTo(T);
  }

  @Test
  void incompleteMapsToAnIncompleteAttemptIncludingSkippedTests() {
    Attempt a = VerdictMapping.attempt(report(Verdict.INCOMPLETE, 10, 3, 0, 2), Profile.QUICK, T, true).orElseThrow();
    assertThat(a.outcome()).isEqualTo(Outcome.INCOMPLETE);
    assertThat(a.incomplete()).isEqualTo(3);
    assertThat(a.skipped()).isEqualTo(2);
    assertThat(a.assisted()).isTrue();
  }

  @Test
  void incorrectMapsToAnIncorrectAttempt() {
    Attempt a = VerdictMapping.attempt(report(Verdict.INCORRECT, 50, 0, 4, 0), Profile.STRESS, T, false).orElseThrow();
    assertThat(a.outcome()).isEqualTo(Outcome.INCORRECT);
    assertThat(a.incorrect()).isEqualTo(4);
  }

  @Test
  void unverifiedMapsToNothingWhateverTheCountsSay() {
    for (int passed : new int[] {0, 63}) {
      assertThat(VerdictMapping.attempt(report(Verdict.UNVERIFIED, passed, 0, 0, 0), Profile.FULL, T, false)).isEmpty();
    }
    assertThat(VerdictMapping.recordable(report(Verdict.UNVERIFIED, 63, 0, 0, 0))).isFalse();
    assertThat(VerdictMapping.recordable(report(Verdict.COMPLETE, 63, 0, 0, 0))).isTrue();
  }

  @Test
  void aReportWhoseCountsContradictItsVerdictIsRejectedNotRecorded() {
    assertThatThrownBy(() -> VerdictMapping.attempt(report(Verdict.COMPLETE, 5, 0, 1, 0), Profile.FULL, T, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> VerdictMapping.attempt(report(Verdict.COMPLETE, 0, 0, 0, 0), Profile.FULL, T, false))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void everyProfileHasTheMavenModeItIsVerifiedWith() {
    assertThat(Profile.QUICK.mode()).isEqualTo("learner-quick");
    assertThat(Profile.FULL.mode()).isEqualTo("learner-verify");
    assertThat(Profile.STRESS.mode()).isEqualTo("learner-stress");
  }

  // ---- recording through ProgressFile takes assistance from the unit, not from the caller

  @Test
  void recordingAVerdictCapturesAssistanceFromHintAndSolutionHistory() {
    ProgressFile fresh = ProgressFile.empty();
    ProgressFile unassisted = fresh.withVerification(ID, report(Verdict.COMPLETE, 5, 0, 0, 0), Profile.FULL, T);
    assertThat(unassisted.unit(ID).attempts().get(0).assisted()).isFalse();

    ProgressFile hinted = fresh.withHint(ID, 1).withVerification(ID, report(Verdict.COMPLETE, 5, 0, 0, 0), Profile.FULL, T);
    assertThat(hinted.unit(ID).attempts().get(0).assisted()).isTrue();

    ProgressFile viewed = fresh.withSolutionViewed(ID).withVerification(ID, report(Verdict.COMPLETE, 5, 0, 0, 0), Profile.FULL, T);
    assertThat(viewed.unit(ID).attempts().get(0).assisted()).isTrue();
  }

  // ---- unverified results never change progress or mastery

  @Test
  void anUnverifiedResultLeavesProgressExactlyAsItWas() {
    ProgressFile before = ProgressFile.empty().withStarted(ID, T).withHint(ID, 2);
    ProgressFile after = before.withVerification(ID, report(Verdict.UNVERIFIED, 63, 0, 0, 0), Profile.FULL, T.plusSeconds(60));
    assertThat(after).isEqualTo(before);
    assertThat(MasteryRules.status(after.unit(ID))).isEqualTo(UnitStatus.IN_PROGRESS);
  }

  @Test
  void anUnverifiedResultCannotEstablishCompletionOnAFreshUnit() {
    ProgressFile after = ProgressFile.empty().withVerification(ID, report(Verdict.UNVERIFIED, 63, 0, 0, 0), Profile.FULL, T);
    assertThat(after.hasUnit(ID)).isFalse();
    assertThat(MasteryRules.status(after.unit(ID))).isEqualTo(UnitStatus.NOT_STARTED);
  }

  @Test
  void anUnverifiedResultDoesNotUndoACompletionOrTriggerARelapse() {
    ProgressFile complete = ProgressFile.empty().withVerification(ID, report(Verdict.COMPLETE, 63, 0, 0, 0), Profile.FULL, T);
    ProgressFile after = complete.withVerification(ID, report(Verdict.UNVERIFIED, 0, 0, 0, 0), Profile.FULL, T.plusSeconds(3600));
    assertThat(after).isEqualTo(complete);
    assertThat(MasteryRules.status(after.unit(ID))).isEqualTo(UnitStatus.COMPLETE);
    assertThat(MasteryRules.nextRevisionDue(after.unit(ID))).isEqualTo(MasteryRules.nextRevisionDue(complete.unit(ID)));
  }

  @Test
  void aQuickCompleteNeverCompletesTheUnit() {
    ProgressFile quick = ProgressFile.empty().withVerification(ID, report(Verdict.COMPLETE, 46, 0, 0, 0), Profile.QUICK, T);
    assertThat(MasteryRules.status(quick.unit(ID))).isEqualTo(UnitStatus.IN_PROGRESS);
  }
}

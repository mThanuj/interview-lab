package com.interviewlab.lab.progress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.interviewlab.lab.verify.Verdict;
import com.interviewlab.lab.verify.ExpectedTest;
import com.interviewlab.lab.verify.VerdictReport;
import com.interviewlab.lab.verify.VerificationScope;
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

  private static final String RUN = "run-1";

  private static VerificationScope scope(Profile profile) {
    return VerificationScope.of(ID, profile.mode(), List.of(new ExpectedTest("p.A", "t", ExpectedTest.Kind.SINGLE, 0)));
  }

  private static VerdictReport report(Verdict v, int passed, int incomplete, int incorrect, int skipped) {
    return report(v, passed, incomplete, incorrect, skipped, Profile.FULL);
  }

  private static VerdictReport report(Verdict v, int passed, int incomplete, int incorrect, int skipped, Profile p) {
    return new VerdictReport(v, passed, incomplete, incorrect, skipped, 0, List.of(), List.of(), RUN, scope(p));
  }

  private static Optional<Attempt> attempt(VerdictReport r, Profile p, boolean assisted) {
    return VerdictMapping.attempt(r, scope(p), RUN, T, assisted);
  }

  @Test
  void completeMapsToACompleteAttemptWithTheSameCounts() {
    Optional<Attempt> a = attempt(report(Verdict.COMPLETE, 63, 0, 0, 0, Profile.FULL), Profile.FULL, false);
    assertThat(a).isPresent();
    assertThat(a.get().outcome()).isEqualTo(Outcome.COMPLETE);
    assertThat(a.get().passed()).isEqualTo(63);
    assertThat(a.get().profile()).isEqualTo(Profile.FULL);
    assertThat(a.get().instant()).isEqualTo(T);
  }

  @Test
  void incompleteMapsToAnIncompleteAttemptIncludingSkippedTests() {
    Attempt a = attempt(report(Verdict.INCOMPLETE, 10, 3, 0, 2, Profile.QUICK), Profile.QUICK, true).orElseThrow();
    assertThat(a.outcome()).isEqualTo(Outcome.INCOMPLETE);
    assertThat(a.incomplete()).isEqualTo(3);
    assertThat(a.skipped()).isEqualTo(2);
    assertThat(a.assisted()).isTrue();
  }

  @Test
  void incorrectMapsToAnIncorrectAttempt() {
    Attempt a = attempt(report(Verdict.INCORRECT, 50, 0, 4, 0, Profile.STRESS), Profile.STRESS, false).orElseThrow();
    assertThat(a.outcome()).isEqualTo(Outcome.INCORRECT);
    assertThat(a.incorrect()).isEqualTo(4);
  }

  @Test
  void unverifiedMapsToNothingWhateverTheCountsSay() {
    for (int passed : new int[] {0, 63}) {
      assertThat(attempt(report(Verdict.UNVERIFIED, passed, 0, 0, 0), Profile.FULL, false)).isEmpty();
    }
    assertThat(VerdictMapping.recordable(report(Verdict.UNVERIFIED, 63, 0, 0, 0))).isFalse();
    assertThat(VerdictMapping.recordable(report(Verdict.COMPLETE, 63, 0, 0, 0))).isTrue();
  }

  @Test
  void aReportWhoseCountsContradictItsVerdictIsRejectedNotRecorded() {
    assertThatThrownBy(() -> attempt(report(Verdict.COMPLETE, 5, 0, 1, 0, Profile.FULL), Profile.FULL, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> attempt(report(Verdict.COMPLETE, 0, 0, 0, 0, Profile.FULL), Profile.FULL, false))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aSubjectThatIsNotAUnitIdentifierIsRejectedByTheMappingItself() {
    VerificationScope module =
        VerificationScope.of("020-data-structures", Profile.FULL.mode(), List.of(new ExpectedTest("p.A", "t", ExpectedTest.Kind.SINGLE, 0)));
    VerdictReport r = new VerdictReport(Verdict.COMPLETE, 5, 0, 0, 0, 0, List.of(), List.of(), RUN, module);
    assertThatThrownBy(() -> VerdictMapping.attempt(r, module, RUN, T, false)).isInstanceOf(IllegalArgumentException.class);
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
    ProgressFile unassisted = fresh.withVerification(report(Verdict.COMPLETE, 5, 0, 0, 0, Profile.FULL), scope(Profile.FULL), RUN, T);
    assertThat(unassisted.unit(ID).attempts().get(0).assisted()).isFalse();

    ProgressFile hinted = fresh.withHint(ID, 1).withVerification(report(Verdict.COMPLETE, 5, 0, 0, 0, Profile.FULL), scope(Profile.FULL), RUN, T);
    assertThat(hinted.unit(ID).attempts().get(0).assisted()).isTrue();

    ProgressFile viewed = fresh.withSolutionViewed(ID).withVerification(report(Verdict.COMPLETE, 5, 0, 0, 0, Profile.FULL), scope(Profile.FULL), RUN, T);
    assertThat(viewed.unit(ID).attempts().get(0).assisted()).isTrue();
  }

  // ---- unverified results never change progress or mastery

  @Test
  void anUnverifiedResultLeavesProgressExactlyAsItWas() {
    ProgressFile before = ProgressFile.empty().withStarted(ID, T).withHint(ID, 2);
    ProgressFile after = before.withVerification(report(Verdict.UNVERIFIED, 63, 0, 0, 0, Profile.FULL), scope(Profile.FULL), RUN, T.plusSeconds(60));
    assertThat(after).isEqualTo(before);
    assertThat(MasteryRules.status(after.unit(ID))).isEqualTo(UnitStatus.IN_PROGRESS);
  }

  @Test
  void anUnverifiedResultCannotEstablishCompletionOnAFreshUnit() {
    ProgressFile after = ProgressFile.empty().withVerification(report(Verdict.UNVERIFIED, 63, 0, 0, 0, Profile.FULL), scope(Profile.FULL), RUN, T);
    assertThat(after.hasUnit(ID)).isFalse();
    assertThat(MasteryRules.status(after.unit(ID))).isEqualTo(UnitStatus.NOT_STARTED);
  }

  @Test
  void anUnverifiedResultDoesNotUndoACompletionOrTriggerARelapse() {
    ProgressFile complete = ProgressFile.empty().withVerification(report(Verdict.COMPLETE, 63, 0, 0, 0, Profile.FULL), scope(Profile.FULL), RUN, T);
    ProgressFile after = complete.withVerification(report(Verdict.UNVERIFIED, 0, 0, 0, 0, Profile.FULL), scope(Profile.FULL), RUN, T.plusSeconds(3600));
    assertThat(after).isEqualTo(complete);
    assertThat(MasteryRules.status(after.unit(ID))).isEqualTo(UnitStatus.COMPLETE);
    assertThat(MasteryRules.nextRevisionDue(after.unit(ID))).isEqualTo(MasteryRules.nextRevisionDue(complete.unit(ID)));
  }

  @Test
  void aQuickCompleteNeverCompletesTheUnit() {
    ProgressFile quick = ProgressFile.empty().withVerification(report(Verdict.COMPLETE, 46, 0, 0, 0, Profile.QUICK), scope(Profile.QUICK), RUN, T);
    assertThat(MasteryRules.status(quick.unit(ID))).isEqualTo(UnitStatus.IN_PROGRESS);
  }
}

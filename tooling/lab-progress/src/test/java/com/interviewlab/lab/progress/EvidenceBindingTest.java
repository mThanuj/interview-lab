package com.interviewlab.lab.progress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.interviewlab.lab.verify.ExpectedTest;
import com.interviewlab.lab.verify.ExpectedTest.Kind;
import com.interviewlab.lab.verify.Verdict;
import com.interviewlab.lab.verify.VerdictReport;
import com.interviewlab.lab.verify.VerificationScope;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Independent Review 003, F-013: a verification result can only be recorded as the unit, tier, run,
 * and plan it was produced for. These are the five required scenarios plus the ways a caller could
 * try to cross the streams.
 */
class EvidenceBindingTest {

  private static final Instant T = Instant.parse("2026-12-29T10:00:00Z");
  private static final String A = "DS-ARRAY-001";
  private static final String B = "DS-ARRAY-002";
  private static final String RUN = "run-1";

  private static final List<ExpectedTest> PLAN_A = List.of(new ExpectedTest("p.ATest", "t", Kind.SINGLE, 0));
  private static final List<ExpectedTest> PLAN_B = List.of(new ExpectedTest("p.BTest", "t", Kind.SINGLE, 0));
  private static final List<ExpectedTest> DYNAMIC_A = List.of(new ExpectedTest("p.ATest", "t", Kind.DYNAMIC, 0));

  private static VerificationScope scope(String unit, String mode, List<ExpectedTest> plan) {
    return VerificationScope.of(unit, mode, plan);
  }

  private static VerdictReport complete(VerificationScope s) {
    return new VerdictReport(Verdict.COMPLETE, 5, 0, 0, 0, 0, List.of(), List.of(), RUN, s);
  }

  private static VerdictReport unverified(VerificationScope s) {
    return new VerdictReport(Verdict.UNVERIFIED, 0, 0, 0, 0, 0, List.of("bad"), List.of(), RUN, s);
  }

  // ---- the correctly associated full learner verification records progress

  @Test
  void aFullLearnerVerificationOfTheUnitCompletesIt() {
    VerificationScope s = scope(A, "learner-verify", PLAN_A);
    ProgressFile file = ProgressFile.empty().withVerification(complete(s), s, RUN, T);
    assertThat(MasteryRules.status(file.unit(A))).isEqualTo(UnitStatus.COMPLETE);
    assertThat(file.unit(A).attempts().get(0).profile()).isEqualTo(Profile.FULL);
  }

  // ---- a quick result can never be recorded as full

  @Test
  void aQuickResultIsRecordedAsQuickAndNeverCompletes() {
    VerificationScope s = scope(A, "learner-quick", PLAN_A);
    ProgressFile file = ProgressFile.empty().withVerification(complete(s), s, RUN, T);
    assertThat(file.unit(A).attempts().get(0).profile()).isEqualTo(Profile.QUICK);
    assertThat(MasteryRules.status(file.unit(A))).isEqualTo(UnitStatus.IN_PROGRESS);
  }

  @Test
  void aQuickReportCannotBePassedOffAsTheFullVerification() {
    VerificationScope quick = scope(A, "learner-quick", PLAN_A);
    VerificationScope full = scope(A, "learner-verify", PLAN_A);
    assertThatThrownBy(() -> ProgressFile.empty().withVerification(complete(quick), full, RUN, T))
        .isInstanceOf(EvidenceMismatchException.class);
  }

  @Test
  void aFullReportCannotBePassedOffAsAQuickOrStressOne() {
    VerificationScope full = scope(A, "learner-verify", PLAN_A);
    for (String mode : List.of("learner-quick", "learner-stress")) {
      VerificationScope other = scope(A, mode, PLAN_A);
      assertThatThrownBy(() -> ProgressFile.empty().withVerification(complete(full), other, RUN, T))
          .isInstanceOf(EvidenceMismatchException.class);
    }
  }

  // ---- reference results cannot establish mastery

  @Test
  void aReferenceVerificationIsNotRecordableAsProgressEvenWithAMatchingScope() {
    VerificationScope reference = scope(A, "reference-verify", PLAN_A);
    assertThatThrownBy(() -> ProgressFile.empty().withVerification(complete(reference), reference, RUN, T))
        .isInstanceOf(EvidenceMismatchException.class)
        .hasMessageContaining("not a learner tier");
  }

  @Test
  void aReferenceReportCannotBePassedOffAsALearnerFullVerification() {
    VerificationScope reference = scope(A, "reference-verify", PLAN_A);
    VerificationScope full = scope(A, "learner-verify", PLAN_A);
    assertThatThrownBy(() -> ProgressFile.empty().withVerification(complete(reference), full, RUN, T))
        .isInstanceOf(EvidenceMismatchException.class);
  }

  // ---- one exercise's verification cannot complete another

  @Test
  void aReportForAnotherUnitCannotCompleteThisOne() {
    VerificationScope forB = scope(B, "learner-verify", PLAN_B);
    VerificationScope expectedA = scope(A, "learner-verify", PLAN_A);
    assertThatThrownBy(() -> ProgressFile.empty().withVerification(complete(forB), expectedA, RUN, T))
        .isInstanceOf(EvidenceMismatchException.class);
  }

  @Test
  void aReportForTheSameUnitButADifferentPlanIsRejected() {
    VerificationScope smaller = scope(A, "learner-verify", List.of(new ExpectedTest("p.ATest", "other", Kind.SINGLE, 0)));
    VerificationScope expected = scope(A, "learner-verify", PLAN_A);
    assertThatThrownBy(() -> ProgressFile.empty().withVerification(complete(smaller), expected, RUN, T))
        .isInstanceOf(EvidenceMismatchException.class);
  }

  @Test
  void aMatchingScopeCannotBeRecordedAgainstAnotherUnitsProgress() {
    VerificationScope s = scope(B, "learner-verify", PLAN_B);
    ProgressFile file = ProgressFile.empty().withVerification(complete(s), s, RUN, T);
    assertThat(file.hasUnit(A)).isFalse();
    assertThat(file.hasUnit(B)).isTrue();
  }

  @Test
  void aReportFromAnotherRunIsRejected() {
    VerificationScope s = scope(A, "learner-verify", PLAN_A);
    assertThatThrownBy(() -> ProgressFile.empty().withVerification(complete(s), s, "some-other-run", T))
        .isInstanceOf(EvidenceMismatchException.class)
        .hasMessageContaining("run");
  }

  @Test
  void aSubjectThatIsNotAUnitIdentifierIsRejected() {
    VerificationScope module = scope("020-data-structures", "learner-verify", PLAN_A);
    assertThatThrownBy(() -> ProgressFile.empty().withVerification(complete(module), module, RUN, T))
        .isInstanceOf(IllegalArgumentException.class);
  }

  // ---- UNVERIFIED cannot modify mastery, and a mismatched UNVERIFIED is still an error

  @Test
  void anUnverifiedResultLeavesProgressUntouched() {
    VerificationScope s = scope(A, "learner-verify", PLAN_A);
    ProgressFile done = ProgressFile.empty().withVerification(complete(s), s, RUN, T);
    ProgressFile after = done.withVerification(unverified(s), s, RUN, T.plusSeconds(60));
    assertThat(after).isSameAs(done);
    assertThat(ProgressFile.empty().withVerification(unverified(s), s, RUN, T)).isEqualTo(ProgressFile.empty());
  }

  @Test
  void anUnverifiedResultForTheWrongScopeIsStillRejected() {
    VerificationScope s = scope(A, "learner-verify", PLAN_A);
    VerificationScope other = scope(B, "learner-verify", PLAN_B);
    assertThatThrownBy(() -> ProgressFile.empty().withVerification(unverified(other), s, RUN, T))
        .isInstanceOf(EvidenceMismatchException.class);
  }

  // ---- F-016: coverage that cannot be established is not mastery evidence

  @Test
  void aFullVerificationWithDynamicTestsCannotCompleteAUnit() {
    VerificationScope s = scope(A, "learner-verify", DYNAMIC_A);
    assertThat(s.exact()).isFalse();
    assertThatThrownBy(() -> ProgressFile.empty().withVerification(complete(s), s, RUN, T))
        .isInstanceOf(EvidenceMismatchException.class)
        .hasMessageContaining("cannot count towards mastery");
  }

  @Test
  void aQuickVerificationWithDynamicTestsIsStillRecordableBecauseItNeverDecidesMastery() {
    VerificationScope s = scope(A, "learner-quick", DYNAMIC_A);
    ProgressFile file = ProgressFile.empty().withVerification(complete(s), s, RUN, T);
    assertThat(MasteryRules.status(file.unit(A))).isEqualTo(UnitStatus.IN_PROGRESS);
  }

  // ---- the scope itself

  @Test
  void theDigestDoesNotDependOnListingOrderButDoesDependOnContent() {
    ExpectedTest x = new ExpectedTest("p.ATest", "x", Kind.SINGLE, 0);
    ExpectedTest y = new ExpectedTest("p.ATest", "y", Kind.REPEATED, 3);
    assertThat(scope(A, "learner-verify", List.of(x, y))).isEqualTo(scope(A, "learner-verify", List.of(y, x)));
    assertThat(scope(A, "learner-verify", List.of(x, y)))
        .isNotEqualTo(scope(A, "learner-verify", List.of(x, new ExpectedTest("p.ATest", "y", Kind.REPEATED, 4))));
  }
}

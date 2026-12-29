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
 * G3 (OD-005): an assessment result is recorded in its own list, separately from learning completion,
 * with the same evidence binding as a learning result (Independent Review 003, F-013), and each
 * attempt says whether it was assisted by the unit's hint and solution history.
 */
class AssessmentRecordingTest {

  private static final Instant T = Instant.parse("2026-12-29T10:00:00Z");
  private static final String A = "DS-ARRAY-001";
  private static final String B = "DS-ARRAY-002";
  private static final String RUN = "run-1";

  private static final List<ExpectedTest> PLAN_A = List.of(new ExpectedTest("p.AAssessmentTest", "t", Kind.SINGLE, 0));
  private static final List<ExpectedTest> PLAN_B = List.of(new ExpectedTest("p.BAssessmentTest", "t", Kind.SINGLE, 0));
  private static final List<ExpectedTest> DYNAMIC_A = List.of(new ExpectedTest("p.AAssessmentTest", "t", Kind.DYNAMIC, 0));

  private static VerificationScope assessment(String unit, List<ExpectedTest> plan) {
    return VerificationScope.of(unit, "assessment", plan);
  }

  private static VerdictReport report(Verdict v, int passed, int incomplete, int incorrect, int skipped, VerificationScope s) {
    return new VerdictReport(v, passed, incomplete, incorrect, skipped, 0, v == Verdict.UNVERIFIED ? List.of("bad") : List.of(), List.of(), RUN, s);
  }

  private static VerdictReport complete(VerificationScope s) {
    return report(Verdict.COMPLETE, 5, 0, 0, 0, s);
  }

  // ---- recorded separately from learning

  @Test
  void aCompleteAssessmentIsRecordedAsAnAssessmentAttemptAndNothingElse() {
    VerificationScope s = assessment(A, PLAN_A);
    ProgressFile file = ProgressFile.empty().withAssessment(complete(s), s, RUN, T);
    UnitProgress unit = file.unit(A);
    assertThat(unit.assessments()).singleElement().satisfies(a -> {
      assertThat(a.outcome()).isEqualTo(Outcome.COMPLETE);
      assertThat(a.passed()).isEqualTo(5);
      assertThat(a.at()).isEqualTo(T.toString());
      assertThat(a.assisted()).isFalse();
    });
    assertThat(unit.attempts()).as("the learning attempts").isEmpty();
  }

  @Test
  void anAssessmentNeverCompletesStartsOrSchedulesTheUnitForLearning() {
    VerificationScope s = assessment(A, PLAN_A);
    UnitProgress unit = ProgressFile.empty().withAssessment(complete(s), s, RUN, T).unit(A);
    assertThat(MasteryRules.status(unit)).isEqualTo(UnitStatus.NOT_STARTED);
    assertThat(unit.startedAt()).isNull();
    assertThat(MasteryRules.nextRevisionDue(unit)).isEmpty();
    assertThat(MasteryRules.stressResult(unit)).isEmpty();
    assertThat(MasteryRules.completedWithAssistance(unit)).isFalse();
  }

  @Test
  void aLearningCompletionDoesNotCreateAnAssessmentAttempt() {
    VerificationScope s = VerificationScope.of(A, "learner-verify", PLAN_A);
    UnitProgress unit = ProgressFile.empty().withVerification(complete(s), s, RUN, T).unit(A);
    assertThat(MasteryRules.status(unit)).isEqualTo(UnitStatus.COMPLETE);
    assertThat(unit.assessments()).isEmpty();
    assertThat(AssessmentRules.unaidedMastery(unit)).isFalse();
  }

  @Test
  void aFailedAssessmentDoesNotUndoALearningCompletion() {
    VerificationScope learn = VerificationScope.of(A, "learner-verify", PLAN_A);
    VerificationScope assess = assessment(A, PLAN_A);
    ProgressFile file =
        ProgressFile.empty()
            .withVerification(complete(learn), learn, RUN, T)
            .withAssessment(report(Verdict.INCORRECT, 3, 0, 2, 0, assess), assess, RUN, T.plusSeconds(60));
    assertThat(MasteryRules.status(file.unit(A))).isEqualTo(UnitStatus.COMPLETE);
    assertThat(file.unit(A).attempts()).hasSize(1);
    assertThat(file.unit(A).assessments()).singleElement().satisfies(a -> assertThat(a.outcome()).isEqualTo(Outcome.INCORRECT));
  }

  @Test
  void everyVerdictThatMapsToAnOutcomeIsRecordedWithItsCounts() {
    VerificationScope s = assessment(A, PLAN_A);
    ProgressFile file =
        ProgressFile.empty()
            .withAssessment(report(Verdict.INCOMPLETE, 1, 4, 0, 2, s), s, RUN, T)
            .withAssessment(report(Verdict.INCORRECT, 7, 1, 3, 5, s), s, RUN, T.plusSeconds(1));
    assertThat(file.unit(A).assessments())
        .extracting(AssessmentAttempt::outcome, AssessmentAttempt::passed, AssessmentAttempt::incomplete, AssessmentAttempt::incorrect, AssessmentAttempt::skipped)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple(Outcome.INCOMPLETE, 1, 4, 0, 2),
            org.assertj.core.groups.Tuple.tuple(Outcome.INCORRECT, 7, 1, 3, 5));
  }

  @Test
  void unverifiedIsNeverRecordedAsAnAssessment() {
    VerificationScope s = assessment(A, PLAN_A);
    ProgressFile done = ProgressFile.empty().withAssessment(complete(s), s, RUN, T);
    ProgressFile after = done.withAssessment(report(Verdict.UNVERIFIED, 0, 0, 0, 0, s), s, RUN, T.plusSeconds(60));
    assertThat(after).isSameAs(done);
    ProgressFile empty = ProgressFile.empty();
    assertThat(empty.withAssessment(report(Verdict.UNVERIFIED, 0, 0, 0, 0, s), s, RUN, T)).isSameAs(empty);
  }

  // ---- assisted and unassisted attempts

  @Test
  void anAttemptWithNoHintOrSolutionIsUnassisted() {
    VerificationScope s = assessment(A, PLAN_A);
    assertThat(ProgressFile.empty().withAssessment(complete(s), s, RUN, T).unit(A).assessments().get(0).assisted()).isFalse();
  }

  @Test
  void aViewedHintMakesTheAttemptAssisted() {
    VerificationScope s = assessment(A, PLAN_A);
    ProgressFile file = ProgressFile.empty().withHint(A, 1).withAssessment(complete(s), s, RUN, T);
    assertThat(file.unit(A).assessments().get(0).assisted()).isTrue();
  }

  @Test
  void aViewedSolutionMakesTheAttemptAssisted() {
    VerificationScope s = assessment(A, PLAN_A);
    ProgressFile file = ProgressFile.empty().withSolutionViewed(A).withAssessment(complete(s), s, RUN, T);
    assertThat(file.unit(A).assessments().get(0).assisted()).isTrue();
  }

  @Test
  void assistedAndUnassistedAttemptsAreStoredAndTheAssistanceNeverReverts() {
    VerificationScope s = assessment(A, PLAN_A);
    ProgressFile file =
        ProgressFile.empty()
            .withAssessment(complete(s), s, RUN, T)
            .withHint(A, 2)
            .withAssessment(complete(s), s, RUN, T.plusSeconds(60))
            .withAssessment(complete(s), s, RUN, T.plusSeconds(120));
    assertThat(file.unit(A).assessments()).extracting(AssessmentAttempt::assisted).containsExactly(false, true, true);
  }

  @Test
  void theAssistanceOfOneUnitDoesNotLeakIntoAnother() {
    VerificationScope b = assessment(B, PLAN_B);
    ProgressFile file = ProgressFile.empty().withHint(A, 3).withAssessment(complete(b), b, RUN, T);
    assertThat(file.unit(B).assessments().get(0).assisted()).isFalse();
  }

  @Test
  void anAttemptCannotBeAddedWithAnAssistanceFlagThatContradictsTheUnitsHistory() {
    UnitProgress unassistedUnit = UnitProgress.empty();
    AssessmentAttempt claimsHelp = AssessmentAttempt.of(T, Outcome.COMPLETE, 1, 0, 0, 0, true);
    AssessmentAttempt claimsNone = AssessmentAttempt.of(T, Outcome.COMPLETE, 1, 0, 0, 0, false);
    assertThatThrownBy(() -> unassistedUnit.withAssessment(claimsHelp)).isInstanceOf(IllegalArgumentException.class);
    UnitProgress assistedUnit = unassistedUnit.withHint(1);
    assertThatThrownBy(() -> assistedUnit.withAssessment(claimsNone)).isInstanceOf(IllegalArgumentException.class);
  }

  // ---- evidence binding (the same guarantees as learning results)

  @Test
  void aLearningReportCannotBePassedOffAsTheAssessment() {
    VerificationScope learning = VerificationScope.of(A, "learner-verify", PLAN_A);
    VerificationScope assess = assessment(A, PLAN_A);
    assertThatThrownBy(() -> ProgressFile.empty().withAssessment(complete(learning), assess, RUN, T))
        .isInstanceOf(EvidenceMismatchException.class);
  }

  @Test
  void aLearningTierIsNotAnAssessmentEvenWithAMatchingScope() {
    for (String mode : List.of("learner-quick", "learner-verify", "learner-stress", "reference-verify", "default", "mutation")) {
      VerificationScope s = VerificationScope.of(A, mode, PLAN_A);
      assertThatThrownBy(() -> ProgressFile.empty().withAssessment(complete(s), s, RUN, T))
          .as(mode)
          .isInstanceOf(EvidenceMismatchException.class)
          .hasMessageContaining("not the assessment");
    }
  }

  @Test
  void anAssessmentReportCannotBePassedOffAsALearningTier() {
    VerificationScope assess = assessment(A, PLAN_A);
    assertThatThrownBy(() -> ProgressFile.empty().withVerification(complete(assess), assess, RUN, T))
        .isInstanceOf(EvidenceMismatchException.class)
        .hasMessageContaining("not a learner tier");
    VerificationScope full = VerificationScope.of(A, "learner-verify", PLAN_A);
    assertThatThrownBy(() -> ProgressFile.empty().withVerification(complete(assess), full, RUN, T))
        .isInstanceOf(EvidenceMismatchException.class);
  }

  @Test
  void aReportForAnotherUnitCannotRecordThisUnitsAssessment() {
    VerificationScope forB = assessment(B, PLAN_B);
    VerificationScope expectedA = assessment(A, PLAN_A);
    assertThatThrownBy(() -> ProgressFile.empty().withAssessment(complete(forB), expectedA, RUN, T))
        .isInstanceOf(EvidenceMismatchException.class);
  }

  @Test
  void aReportAgainstASmallerPlanIsRejected() {
    VerificationScope smaller = assessment(A, List.of(new ExpectedTest("p.AAssessmentTest", "other", Kind.SINGLE, 0)));
    assertThatThrownBy(() -> ProgressFile.empty().withAssessment(complete(smaller), assessment(A, PLAN_A), RUN, T))
        .isInstanceOf(EvidenceMismatchException.class);
  }

  @Test
  void aReportFromAnotherRunIsRejected() {
    VerificationScope s = assessment(A, PLAN_A);
    assertThatThrownBy(() -> ProgressFile.empty().withAssessment(complete(s), s, "some-other-run", T))
        .isInstanceOf(EvidenceMismatchException.class)
        .hasMessageContaining("run");
  }

  @Test
  void aMismatchedUnverifiedReportIsStillAnError() {
    VerificationScope s = assessment(A, PLAN_A);
    VerificationScope other = assessment(B, PLAN_B);
    assertThatThrownBy(() -> ProgressFile.empty().withAssessment(report(Verdict.UNVERIFIED, 0, 0, 0, 0, other), s, RUN, T))
        .isInstanceOf(EvidenceMismatchException.class);
  }

  @Test
  void anAssessmentWithRunTimeGeneratedTestsCannotCountBecauseItsCoverageCannotBeEstablished() {
    VerificationScope s = assessment(A, DYNAMIC_A);
    assertThat(s.exact()).isFalse();
    assertThatThrownBy(() -> ProgressFile.empty().withAssessment(complete(s), s, RUN, T))
        .isInstanceOf(EvidenceMismatchException.class)
        .hasMessageContaining("run time");
  }

  @Test
  void aSubjectThatIsNotAUnitIdentifierIsRejected() {
    VerificationScope module = assessment("020-data-structures", PLAN_A);
    assertThatThrownBy(() -> ProgressFile.empty().withAssessment(complete(module), module, RUN, T))
        .isInstanceOf(IllegalArgumentException.class);
  }
}

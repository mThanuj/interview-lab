package com.interviewlab.lab.verify;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.interviewlab.lab.verify.GradedTests.Defect;
import com.interviewlab.lab.verify.GradedTests.DefectResult;
import com.interviewlab.lab.verify.GradedTests.Outcome;
import com.interviewlab.lab.verify.GradedTests.Report;
import com.interviewlab.lab.verify.GradedTests.Result;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Graded learner tests (ADR-0014): a learner's own test suite is run against the correct
 * implementation, which it must pass, and against each hidden defective variant, which it must fail.
 * The verdict says which defects were missed by id and in words, never with the variant's code, and
 * a suite that fails the correct implementation is reported as wrong, not as strong.
 */
class GradedTestsTest {

  private static final VerificationScope SCOPE = VerificationScope.of("DS-ARRAY-001", "learner-verify", List.of(ExpectedTest.single("p.MyTest", "t")));
  private static final Defect WRAPS = new Defect("GD-1", "sumRange gives the wrong total when the exact sum does not fit in an int");
  private static final Defect ZERO = new Defect("GD-2", "indexOfFirstNegative treats zero as a negative number");
  private static final Defect ALIAS = new Defect("GD-3", "reversedCopy hands back the input array itself for short input");
  private static final List<Defect> DEFECTS = List.of(WRAPS, ZERO, ALIAS);

  private static VerdictReport verdict(Verdict v, List<String> problems, List<TestFinding> findings, int skipped) {
    return new VerdictReport(v, v == Verdict.COMPLETE ? 3 : 0, 0, v == Verdict.INCORRECT ? findings.size() : 0, skipped, 0, problems, List.of(), "run", SCOPE, findings, 0);
  }

  private static VerdictReport complete() {
    return verdict(Verdict.COMPLETE, List.of(), List.of(), 0);
  }

  private static VerdictReport incorrect(String test) {
    return verdict(Verdict.INCORRECT, List.of(), List.of(new TestFinding(TestFinding.Kind.INCORRECT, "p.MyTest", test, "x", "expected: <3> but was: <4> VARIANT_RUN_TEXT", "MyTest.java:9", "ArrayBasics.java:33")), 0);
  }

  private static VerdictReport unverified(String problem) {
    return verdict(Verdict.UNVERIFIED, List.of(problem), List.of(), 0);
  }

  private static Map<String, VerdictReport> variants(VerdictReport wraps, VerdictReport zero, VerdictReport alias) {
    Map<String, VerdictReport> map = new LinkedHashMap<>();
    map.put("GD-1", wraps);
    map.put("GD-2", zero);
    map.put("GD-3", alias);
    return map;
  }

  // ---- a suite that catches every defect passes

  @Test
  void aSuiteThatPassesTheCorrectImplementationAndFailsEveryVariantPasses() {
    Report report = GradedTests.grade(complete(), DEFECTS, variants(incorrect("a"), incorrect("b"), incorrect("c")));

    assertThat(report.result()).isEqualTo(Result.PASSED);
    assertThat(report.exitCode()).isZero();
    assertThat(report.defects()).extracting(DefectResult::outcome).containsOnly(Outcome.CAUGHT);
    assertThat(report.render().lines().findFirst()).hasValueSatisfying(l -> assertThat(l).startsWith("GRADED PASSED").contains("all 3 defects"));
  }

  // ---- a suite that misses a defect is told which one, in words

  @Test
  void aMissedDefectIsReportedWithItsIdAndWhatItBreaksInWordsAndTheOthersAreCaught() {
    Report report = GradedTests.grade(complete(), DEFECTS, variants(incorrect("a"), complete(), incorrect("c")));

    assertThat(report.result()).isEqualTo(Result.MISSED_DEFECTS);
    assertThat(report.exitCode()).isEqualTo(2);
    assertThat(report.defects()).extracting(DefectResult::outcome).containsExactly(Outcome.CAUGHT, Outcome.MISSED, Outcome.CAUGHT);
    String text = report.render();
    assertThat(text.lines().findFirst()).hasValueSatisfying(l -> assertThat(l).startsWith("GRADED MISSED").contains("1 of 3"));
    assertThat(text).contains("missed GD-2: indexOfFirstNegative treats zero as a negative number");
    assertThat(text).contains("caught GD-1").contains("caught GD-3");
    assertThat(text).doesNotContain("missed GD-1").doesNotContain("missed GD-3");
  }

  @Test
  void everyDefectMissedIsListedAndNoneIsHidden() {
    Report report = GradedTests.grade(complete(), DEFECTS, variants(complete(), complete(), complete()));

    assertThat(report.result()).isEqualTo(Result.MISSED_DEFECTS);
    assertThat(report.render()).contains("missed GD-1:").contains("missed GD-2:").contains("missed GD-3:").contains("3 of 3");
  }

  @Test
  void theReportCarriesOnlyIdsAndWordsNeverTextFromTheVariantRuns() {
    Report report = GradedTests.grade(complete(), DEFECTS, variants(incorrect("secretTestName"), complete(), incorrect("c")));

    String text = report.render();

    assertThat(text).doesNotContain("VARIANT_RUN_TEXT").doesNotContain("ArrayBasics.java").doesNotContain("secretTestName").doesNotContain("expected:");
  }

  // ---- a suite that fails the correct implementation is wrong, not strong

  @Test
  void aSuiteThatFailsTheCorrectImplementationIsWrongAndIsNotGradedAgainstTheDefects() {
    VerdictReport wrong = incorrect("alwaysFails");

    Report report = GradedTests.grade(wrong, DEFECTS, variants(incorrect("a"), incorrect("b"), incorrect("c")));

    assertThat(report.result()).isEqualTo(Result.WRONG_TESTS);
    assertThat(report.exitCode()).isEqualTo(3);
    assertThat(report.defects()).as("a suite that fails everything would 'catch' every defect, which proves nothing").isEmpty();
    assertThat(report.failingOnCorrect()).containsExactly("p.MyTest#alwaysFails");
    String text = report.render();
    assertThat(text.lines().findFirst()).hasValueSatisfying(l -> assertThat(l).startsWith("GRADED WRONG").contains("wrong, not strong"));
    assertThat(text).contains("p.MyTest#alwaysFails").doesNotContain("caught").doesNotContain("PASSED");
  }

  // ---- what cannot be concluded

  @Test
  void whenTheCorrectImplementationCannotBeVerifiedNothingIsGraded() {
    Report report = GradedTests.grade(unverified("required test p.MyTest#t did not run in this run"), DEFECTS, variants(incorrect("a"), incorrect("b"), incorrect("c")));

    assertThat(report.result()).isEqualTo(Result.UNVERIFIED);
    assertThat(report.exitCode()).isEqualTo(4);
    assertThat(report.problems()).anyMatch(p -> p.contains("did not run"));
    assertThat(report.defects()).isEmpty();
  }

  @Test
  void aSkippedLearnerTestMakesTheCorrectRunInconclusive() {
    VerdictReport skipped = verdict(Verdict.INCOMPLETE, List.of(), List.of(), 1);

    Report report = GradedTests.grade(skipped, DEFECTS, variants(incorrect("a"), incorrect("b"), incorrect("c")));

    assertThat(report.result()).isEqualTo(Result.UNVERIFIED);
    assertThat(report.problems()).anyMatch(p -> p.contains("skipped"));
  }

  @Test
  void aVariantThatCouldNotBeVerifiedIsNeverCountedAsCaughtAndTheSuiteDoesNotPass() {
    Report report = GradedTests.grade(complete(), DEFECTS, variants(incorrect("a"), unverified("Maven exited with 1"), incorrect("c")));

    assertThat(report.result()).isEqualTo(Result.UNVERIFIED);
    assertThat(report.defects()).extracting(DefectResult::outcome).containsExactly(Outcome.CAUGHT, Outcome.UNVERIFIED, Outcome.CAUGHT);
    assertThat(report.render()).contains("could not check GD-2").contains("Maven exited with 1");
  }

  @Test
  void aDefinitelyMissedDefectOutranksAnInconclusiveOne() {
    Report report = GradedTests.grade(complete(), DEFECTS, variants(complete(), unverified("x"), incorrect("c")));

    assertThat(report.result()).isEqualTo(Result.MISSED_DEFECTS);
    assertThat(report.render()).contains("missed GD-1").contains("could not check GD-2");
  }

  @Test
  void aVariantWithNoVerdictIsInconclusive() {
    Map<String, VerdictReport> partial = variants(incorrect("a"), incorrect("b"), incorrect("c"));
    partial.remove("GD-3");

    Report report = GradedTests.grade(complete(), DEFECTS, partial);

    assertThat(report.result()).isEqualTo(Result.UNVERIFIED);
    assertThat(report.defects().get(2).outcome()).isEqualTo(Outcome.UNVERIFIED);
  }

  @Test
  void aVariantThatMerelyStaysIncompleteIsInconclusiveNotCaught() {
    Report report = GradedTests.grade(complete(), DEFECTS, variants(incorrect("a"), verdict(Verdict.INCOMPLETE, List.of(), List.of(), 1), incorrect("c")));

    assertThat(report.defects().get(1).outcome()).isEqualTo(Outcome.UNVERIFIED);
    assertThat(report.result()).isEqualTo(Result.UNVERIFIED);
  }

  @Test
  void withNoDefectsThereIsNothingToGradeAgainst() {
    Report report = GradedTests.grade(complete(), List.of(), Map.of());

    assertThat(report.result()).isEqualTo(Result.UNVERIFIED);
    assertThat(report.problems()).anyMatch(p -> p.contains("no defects"));
  }

  @Test
  void verdictsForDefectsThatAreNotListedAreIgnored() {
    Map<String, VerdictReport> extra = variants(incorrect("a"), incorrect("b"), incorrect("c"));
    extra.put("GD-99", complete());

    assertThat(GradedTests.grade(complete(), DEFECTS, extra).result()).isEqualTo(Result.PASSED);
  }

  // ---- what a defect description may be

  @Test
  void aDefectNeedsAnIdAndADescriptionInWords() {
    assertThat(new Defect("GD-DS-ARRAY-001-01", "sumRange wraps around").id()).isEqualTo("GD-DS-ARRAY-001-01");
    for (String badId : new String[] {"", " ", "has space", "-leading", "a/b", "x".repeat(65)}) {
      assertThatThrownBy(() -> new Defect(badId, "words")).as(badId).isInstanceOf(IllegalArgumentException.class);
    }
    for (String badWords : new String[] {"", "   ", "two\nlines", "int x = 1;", "if (a) { return 0; }", "uses `Math.abs`", "x".repeat(201)}) {
      assertThatThrownBy(() -> new Defect("GD-1", badWords)).as(badWords).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("words");
    }
    assertThatThrownBy(() -> new Defect("GD-1", null)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void theTwoHundredCharacterLimitIsInclusive() {
    assertThat(new Defect("GD-1", "x".repeat(200)).breaks()).hasSize(200);
  }
}

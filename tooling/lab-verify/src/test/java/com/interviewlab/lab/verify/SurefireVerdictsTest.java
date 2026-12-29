package com.interviewlab.lab.verify;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Regression tests for Independent Review 001, F-001: an exercise is COMPLETE only when every
 * required test class ran in this run, in the expected mode, against the expected sources, and
 * passed.
 */
class SurefireVerdictsTest {

  private static final String RUN = "run-1";
  private static final String MODE = "learner-verify";
  private static final String SOURCES = "/repo/modules/m/src/main/java";
  private static final String A = "pkg.ATest";
  private static final String B = "pkg.AFullTest";
  private static final String LEARNER = "pkg.MyOwnTest";

  @TempDir Path reports;

  // ---- fixture helpers

  private static String pass(String cls, String name) {
    return "<testcase name=\"" + name + "\" classname=\"" + cls + "\"/>";
  }

  private static String notImplemented(String cls, String name) {
    return "<testcase name=\"" + name + "\" classname=\"" + cls + "\">"
        + "<error type=\"com.interviewlab.lab.support.NotImplementedYet\""
        + " message=\"Not implemented yet: complete this exercise\"/></testcase>";
  }

  private static String wrappedNotImplemented(String cls, String name) {
    return "<testcase name=\"" + name + "\" classname=\"" + cls + "\">"
        + "<failure type=\"java.lang.AssertionError\" message=\"Expecting actual throwable\">"
        + "but was: com.interviewlab.lab.support.NotImplementedYet: Not implemented yet</failure></testcase>";
  }

  private static String wrong(String cls, String name) {
    return "<testcase name=\"" + name + "\" classname=\"" + cls + "\">"
        + "<failure type=\"org.opentest4j.AssertionFailedError\" message=\"expected 3\"/></testcase>";
  }

  private static String skipped(String cls, String name) {
    return "<testcase name=\"" + name + "\" classname=\"" + cls + "\"><skipped/></testcase>";
  }

  /** Writes TEST-cls.xml with the given properties; counts in the suite header are computed. */
  private void report(String cls, String run, String mode, String sources, String... cases)
      throws IOException {
    report(cls, run, mode, sources, -1, cases);
  }

  private void report(
      String cls, String run, String mode, String sources, int declaredTests, String... cases)
      throws IOException {
    int tests = cases.length;
    int failures = 0;
    int errors = 0;
    int skipped = 0;
    for (String c : cases) {
      if (c.contains("<failure")) failures++;
      if (c.contains("<error")) errors++;
      if (c.contains("<skipped")) skipped++;
    }
    StringBuilder props = new StringBuilder("<properties>");
    if (run != null) props.append("<property name=\"lab.run.id\" value=\"").append(run).append("\"/>");
    if (mode != null) props.append("<property name=\"lab.verification.mode\" value=\"").append(mode).append("\"/>");
    if (sources != null) props.append("<property name=\"lab.main.source.directory\" value=\"").append(sources).append("\"/>");
    props.append("</properties>");
    Files.writeString(
        reports.resolve("TEST-" + cls + ".xml"),
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<testsuite name=\"" + cls + "\" tests=\""
            + (declaredTests >= 0 ? declaredTests : tests) + "\" errors=\"" + errors + "\" skipped=\"" + skipped
            + "\" failures=\"" + failures + "\">" + props + String.join("", cases) + "</testsuite>\n");
  }

  private void fresh(String cls, String... cases) throws IOException {
    report(cls, RUN, MODE, SOURCES, cases);
  }

  /** The plan the existing fixtures were written against: one test each in A and B. */
  private static List<ExpectedTest> plan(String... classes) {
    return java.util.Arrays.stream(classes)
        .map(c -> ExpectedTest.single(c, c.equals(A) ? "a1" : c.equals(B) ? "b1" : "t"))
        .toList();
  }

  private VerdictReport classify(int mavenExit) throws IOException {
    return classify(List.of(A, B), List.of(), OptionalInt.of(mavenExit));
  }

  private VerdictReport classify(List<String> required, List<String> additional, OptionalInt exit)
      throws IOException {
    return SurefireVerdicts.classify(
        new VerificationRequest(
            reports, MODE, RUN, SOURCES, "DS-ARRAY-001", plan(required.toArray(String[]::new)), additional, exit));
  }

  // ---- the happy paths

  @Test
  void everyRequiredClassRanAndPassedIsComplete() throws IOException {
    fresh(A, pass(A, "a1"), pass(A, "a2"));
    fresh(B, pass(B, "b1"));
    VerdictReport r = classify(0);
    assertThat(r.verdict()).isEqualTo(Verdict.COMPLETE);
    assertThat(r.passed()).isEqualTo(3);
    assertThat(r.problems()).isEmpty();
  }

  @Test
  void notImplementedYetIsIncompleteEvenWhenWrappedByAnAssertion() throws IOException {
    fresh(A, notImplemented(A, "a1"), wrappedNotImplemented(A, "a2"));
    fresh(B, pass(B, "b1"));
    VerdictReport r = classify(1);
    assertThat(r.verdict()).isEqualTo(Verdict.INCOMPLETE);
    assertThat(r.incomplete()).isEqualTo(2);
    assertThat(r.incorrect()).isZero();
  }

  @Test
  void anyOtherFailureIsIncorrectAndOutranksIncomplete() throws IOException {
    fresh(A, notImplemented(A, "a1"), wrong(A, "a2"));
    fresh(B, pass(B, "b1"));
    VerdictReport r = classify(1);
    assertThat(r.verdict()).isEqualTo(Verdict.INCORRECT);
    assertThat(r.incorrect()).isEqualTo(1);
    assertThat(r.incomplete()).isEqualTo(1);
  }

  // ---- F-001 regression scenarios

  @Test
  void aMissingRequiredTestClassIsUnverifiedNotComplete() throws IOException {
    fresh(A, pass(A, "a1"));
    VerdictReport r = classify(0);
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains(B));
  }

  @Test
  void noReportsAtAllIsUnverified() throws IOException {
    assertThat(classify(0).verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void aMissingReportsDirectoryIsUnverified() throws IOException {
    VerdictReport r =
        SurefireVerdicts.classify(
            new VerificationRequest(
                reports.resolve("nope"), MODE, RUN, SOURCES, "DS-ARRAY-001", plan(A), List.of(), OptionalInt.of(0)));
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void aPartiallyWrittenReportIsUnverified() throws IOException {
    report(A, RUN, MODE, SOURCES, 5, pass(A, "a1"), pass(A, "a2"));
    fresh(B, pass(B, "b1"));
    VerdictReport r = classify(0);
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("declares 5"));
  }

  @Test
  void aTruncatedReportFileIsUnverified() throws IOException {
    fresh(B, pass(B, "b1"));
    Files.writeString(reports.resolve("TEST-" + A + ".xml"), "<?xml version=\"1.0\"?><testsuite name=\"pkg.ATest\" tests=\"2\"><testc");
    assertThat(classify(0).verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void quickModeReportsFromTheSameRunAreRejected() throws IOException {
    report(A, RUN, "learner-quick", SOURCES, pass(A, "a1"));
    report(B, RUN, "learner-quick", SOURCES, pass(B, "b1"));
    VerdictReport r = classify(0);
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("learner-quick"));
  }

  @Test
  void staleReportsFromAnEarlierRunAreIgnored() throws IOException {
    fresh(A, pass(A, "a1"));
    report(B, "an-earlier-run", MODE, SOURCES, pass(B, "b1"));
    VerdictReport r = classify(0);
    assertThat(r.verdict()).as("the only report for B is stale, so B did not run").isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.ignoredReports()).isEqualTo(1);
  }

  @Test
  void staleFailingReportsDoNotTaintAFreshPass() throws IOException {
    fresh(A, pass(A, "a1"));
    fresh(B, pass(B, "b1"));
    report("pkg.OtherUnitTest", "an-earlier-run", MODE, SOURCES, wrong("pkg.OtherUnitTest", "x"));
    assertThat(classify(0).verdict()).isEqualTo(Verdict.COMPLETE);
  }

  @Test
  void reportsWithoutARunIdAreIgnored() throws IOException {
    report(A, null, null, null, pass(A, "a1"));
    report(B, null, null, null, pass(B, "b1"));
    assertThat(classify(0).verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void reportsFromReferenceCodeAreRejected() throws IOException {
    String reference = "/repo/reference-solutions/m/src/main/java";
    report(A, RUN, "reference-verify", reference, pass(A, "a1"));
    report(B, RUN, "reference-verify", reference, pass(B, "b1"));
    VerdictReport r = classify(0);
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("reference-verify"));
  }

  @Test
  void theRightModeAgainstTheWrongSourcesIsRejected() throws IOException {
    String reference = "/repo/reference-solutions/m/src/main/java";
    report(A, RUN, MODE, reference, pass(A, "a1"));
    report(B, RUN, MODE, reference, pass(B, "b1"));
    VerdictReport r = classify(0);
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains(reference));
  }

  @Test
  void equivalentSpellingsOfTheSameSourcePathAreAccepted() throws IOException {
    report(A, RUN, MODE, "/repo/modules/m/src/main/java", pass(A, "a1"));
    report(B, RUN, MODE, "/repo//modules/./m/src/main/java/", pass(B, "b1"));
    assertThat(classify(0).verdict()).isEqualTo(Verdict.COMPLETE);
  }

  @Test
  void skippedTestsPreventCompletion() throws IOException {
    fresh(A, pass(A, "a1"), skipped(A, "a2"));
    fresh(B, pass(B, "b1"));
    VerdictReport r = classify(0);
    assertThat(r.verdict()).isEqualTo(Verdict.INCOMPLETE);
    assertThat(r.skipped()).isEqualTo(1);
  }

  @Test
  void aRequiredClassWhoseTestsWereAllSkippedIsNotComplete() throws IOException {
    fresh(A, skipped(A, "a1"));
    fresh(B, pass(B, "b1"));
    assertThat(classify(0).verdict()).isNotEqualTo(Verdict.COMPLETE);
  }

  @Test
  void aMavenFailureWithoutAnyTestFailureIsUnverified() throws IOException {
    // For example, compilation failed after an earlier run in this run id, or the fork crashed.
    fresh(A, pass(A, "a1"));
    fresh(B, pass(B, "b1"));
    VerdictReport r = classify(1);
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("Maven"));
  }

  @Test
  void aCompilationFailureWithNoReportsIsUnverified() throws IOException {
    assertThat(classify(1).verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void mavenSucceedingDespiteTestFailuresIsInconsistentAndUnverified() throws IOException {
    fresh(A, wrong(A, "a1"));
    fresh(B, pass(B, "b1"));
    assertThat(classify(0).verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void anUnknownMavenExitCodeSkipsOnlyThatCheck() throws IOException {
    fresh(A, pass(A, "a1"));
    fresh(B, pass(B, "b1"));
    assertThat(classify(List.of(A, B), List.of(), OptionalInt.empty()).verdict()).isEqualTo(Verdict.COMPLETE);
  }

  @Test
  void aRequiredClassWithNoTestcasesIsUnverified() throws IOException {
    fresh(A);
    fresh(B, pass(B, "b1"));
    assertThat(classify(0).verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void anEmptyRequiredListIsRejected() throws IOException {
    fresh(A, pass(A, "a1"));
    assertThat(classify(List.of(), List.of(), OptionalInt.of(0)).verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  // ---- learner-authored tests

  @Test
  void aFailingLearnerTestMakesTheVerdictIncorrect() throws IOException {
    fresh(A, pass(A, "a1"));
    fresh(B, pass(B, "b1"));
    fresh(LEARNER, wrong(LEARNER, "mine"));
    assertThat(classify(List.of(A, B), List.of(LEARNER), OptionalInt.of(1)).verdict()).isEqualTo(Verdict.INCORRECT);
  }

  @Test
  void learnerTestsAreOptionalButCountWhenTheyRun() throws IOException {
    fresh(A, pass(A, "a1"));
    fresh(B, pass(B, "b1"));
    VerdictReport without = classify(List.of(A, B), List.of(LEARNER), OptionalInt.of(0));
    assertThat(without.verdict()).isEqualTo(Verdict.COMPLETE);
    fresh(LEARNER, pass(LEARNER, "mine"));
    VerdictReport with = classify(List.of(A, B), List.of(LEARNER), OptionalInt.of(0));
    assertThat(with.verdict()).isEqualTo(Verdict.COMPLETE);
    assertThat(with.passed()).isEqualTo(3);
  }

  @Test
  void testsFromUnrelatedClassesInTheSameRunAreNotCounted() throws IOException {
    fresh(A, pass(A, "a1"));
    fresh(B, pass(B, "b1"));
    fresh("pkg.OtherUnitTest", notImplemented("pkg.OtherUnitTest", "x"));
    assertThat(classify(1).verdict()).as("another unit's failure is not this unit's").isEqualTo(Verdict.UNVERIFIED);
    assertThat(classify(1).incomplete()).isZero();
  }

  // ---- report parsing safety

  @Test
  void aReportWithADoctypeIsRejectedNotExpanded() throws IOException {
    fresh(B, pass(B, "b1"));
    Files.writeString(
        reports.resolve("TEST-" + A + ".xml"),
        "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e \"boom\">]><testsuite name=\"pkg.ATest\" tests=\"1\">"
            + "<testcase name=\"a\" classname=\"pkg.ATest\"/></testsuite>");
    assertThat(classify(0).verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void nonReportFilesAreIgnored() throws IOException {
    fresh(A, pass(A, "a1"));
    fresh(B, pass(B, "b1"));
    Files.writeString(reports.resolve("pkg.ATest.txt"), "garbage");
    Files.writeString(reports.resolve("notes.xml"), "<not-a-report/>");
    assertThat(classify(0).verdict()).isEqualTo(Verdict.COMPLETE);
  }
}

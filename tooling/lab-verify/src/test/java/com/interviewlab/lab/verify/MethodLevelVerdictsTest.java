package com.interviewlab.lab.verify;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Independent Review 002, F-007: a verdict must establish that every required test method ran, not
 * only that every required class produced a case. Surefire's declared count cannot be used for
 * this, because a filtered run declares exactly the subset it ran.
 */
class MethodLevelVerdictsTest {

  private static final String RUN = "run-7";
  private static final String MODE = "learner-verify";
  private static final String SRC = "/repo/modules/m/src/main/java";
  private static final String A = "pkg.ATest";
  private static final String B = "pkg.BTest";

  @TempDir Path reports;

  // ---- fixtures

  private static String props(String run) {
    return "<properties><property name=\"lab.run.id\" value=\"" + run + "\"/>"
        + "<property name=\"lab.verification.mode\" value=\"" + MODE + "\"/>"
        + "<property name=\"lab.main.source.directory\" value=\"" + SRC + "\"/></properties>";
  }

  private static String pass(String cls, String name) {
    return "<testcase name=\"" + name + "\" classname=\"" + cls + "\"/>";
  }

  private static String wrong(String cls, String name) {
    return "<testcase name=\"" + name + "\" classname=\"" + cls + "\"><failure type=\"x\" message=\"nope\"/></testcase>";
  }

  /** Writes a report whose declared count equals what it contains, as Surefire does, even when filtered. */
  private void write(String file, String... cases) throws IOException {
    Files.writeString(
        reports.resolve("TEST-" + file + ".xml"),
        "<testsuite name=\"" + file + "\" tests=\"" + cases.length + "\">" + props(RUN) + String.join("", cases) + "</testsuite>");
  }

  private VerdictReport classify(List<ExpectedTest> required, int mavenExit) throws IOException {
    return SurefireVerdicts.classify(
        new VerificationRequest(reports, MODE, RUN, SRC, "DS-ARRAY-001", required, List.of(), OptionalInt.of(mavenExit)));
  }

  private static List<ExpectedTest> singles(String cls, String... methods) {
    return java.util.Arrays.stream(methods).map(m -> ExpectedTest.single(cls, m)).toList();
  }

  private static List<ExpectedTest> concat(List<ExpectedTest> a, List<ExpectedTest> b) {
    return java.util.stream.Stream.concat(a.stream(), b.stream()).toList();
  }

  // ---- the headline hole: one passing test from a class that has several

  @Test
  void oneExecutedTestOutOfThreeIsUnverifiedNotComplete() throws IOException {
    write(A, pass(A, "one"));
    VerdictReport r = classify(singles(A, "one", "two", "three"), 0);
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains(A + "#two")).anyMatch(p -> p.contains(A + "#three"));
    assertThat(r.passed()).as("the passing test is still counted, just never enough").isEqualTo(1);
  }

  @Test
  void theDeclaredCountOfAFilteredReportIsConsistentAndStillNotEnough() throws IOException {
    write(A, pass(A, "one"));
    String xml = Files.readString(reports.resolve("TEST-" + A + ".xml"));
    assertThat(xml).contains("tests=\"1\"");
    assertThat(classify(singles(A, "one", "two"), 0).verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void everyRequiredMethodRanAndPassedIsComplete() throws IOException {
    write(A, pass(A, "one"), pass(A, "two"));
    write(B, pass(B, "x"));
    VerdictReport r = classify(concat(singles(A, "one", "two"), singles(B, "x")), 0);
    assertThat(r.verdict()).isEqualTo(Verdict.COMPLETE);
    assertThat(r.problems()).isEmpty();
    assertThat(r.caveats()).isEmpty();
  }

  // ---- method-level Maven filtering across every required class

  @Test
  void aMethodFilterThatLeavesOneTestPerClassIsUnverified() throws IOException {
    // mvn -Dtest='ATest#one,BTest#x' produces consistent, passing, tiny reports.
    write(A, pass(A, "one"));
    write(B, pass(B, "x"));
    VerdictReport r = classify(concat(singles(A, "one", "two"), singles(B, "x", "y")), 0);
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).hasSize(2).anyMatch(p -> p.contains(A + "#two")).anyMatch(p -> p.contains(B + "#y"));
  }

  @Test
  void aFilterThatSelectsNothingInOneClassIsUnverifiedForThatClass() throws IOException {
    write(A, pass(A, "one"), pass(A, "two"));
    VerdictReport r = classify(concat(singles(A, "one", "two"), singles(B, "x")), 0);
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains(B + "#x"));
  }

  @Test
  void aMissingMethodIsUnverifiedEvenWhenTheOtherMethodsFail() throws IOException {
    write(A, wrong(A, "one"));
    VerdictReport r = classify(singles(A, "one", "two"), 1);
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.incorrect()).isEqualTo(1);
  }

  // ---- duplicates must not stand in for missing tests

  @Test
  void aDuplicatedCaseDoesNotMaskAMissingTest() throws IOException {
    // Two cases for "one", none for "two": the count (2) equals the plan size (2).
    write(A, pass(A, "one"), pass(A, "one"));
    VerdictReport r = classify(singles(A, "one", "two"), 0);
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains(A + "#one") && p.contains("2 times"));
    assertThat(r.problems()).anyMatch(p -> p.contains(A + "#two") && p.contains("did not run"));
  }

  @Test
  void aDuplicateAcrossTwoReportFilesOfTheSameRunIsStillDetected() throws IOException {
    write(A, pass(A, "one"));
    write("copy-of-" + A, pass(A, "one"));
    assertThat(classify(singles(A, "one"), 0).verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void aCaseForADifferentClassWithTheSameMethodNameDoesNotCount() throws IOException {
    write(A, pass(A, "one"));
    write(B, pass(B, "two"));
    VerdictReport r = classify(singles(A, "one", "two"), 0);
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains(A + "#two"));
  }

  @Test
  void extraCasesBeyondThePlanAreCountedButDoNotMakeAPassIncomplete() throws IOException {
    write(A, pass(A, "one"), pass(A, "extra"));
    VerdictReport r = classify(singles(A, "one"), 0);
    assertThat(r.verdict()).isEqualTo(Verdict.COMPLETE);
    assertThat(r.passed()).isEqualTo(2);
  }

  @Test
  void aFailingExtraCaseStillMakesTheVerdictIncorrect() throws IOException {
    write(A, pass(A, "one"), wrong(A, "extra"));
    assertThat(classify(singles(A, "one"), 1).verdict()).isEqualTo(Verdict.INCORRECT);
  }

  // ---- an empty plan can never establish completion

  @Test
  void anEmptyPlanIsUnverifiedEvenWhenLearnerTestsRanAndPassed() throws IOException {
    write("pkg.MyOwnTest", pass("pkg.MyOwnTest", "mine"));
    VerdictReport r =
        SurefireVerdicts.classify(
            new VerificationRequest(reports, MODE, RUN, SRC, "DS-ARRAY-001", List.of(), List.of("pkg.MyOwnTest"), OptionalInt.of(0)));
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("no required tests"));
    assertThat(r.passed()).isEqualTo(1);
  }

  // ---- repeated tests

  private static List<ExpectedTest> repeated(int n) {
    return List.of(ExpectedTest.repeated(A, "again", n));
  }

  @Test
  void aRepeatedTestNeedsEveryRepetition() throws IOException {
    write(A, pass(A, "again()[1]"), pass(A, "again()[2]"), pass(A, "again()[3]"));
    assertThat(classify(repeated(3), 0).verdict()).isEqualTo(Verdict.COMPLETE);
  }

  @Test
  void aRepeatedTestMissingARepetitionIsUnverified() throws IOException {
    write(A, pass(A, "again()[1]"), pass(A, "again()[2]"), pass(A, "again()[4]"));
    VerdictReport r = classify(repeated(4), 0);
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("missing invocation") && p.contains("[3]"));
  }

  @Test
  void aRepeatedTestStoppedEarlyIsUnverified() throws IOException {
    write(A, pass(A, "again()[1]"));
    assertThat(classify(repeated(4), 0).verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void aRepetitionNumberedTwiceCannotStandInForAMissingOne() throws IOException {
    write(A, pass(A, "again()[1]"), pass(A, "again()[2]"), pass(A, "again()[2]"));
    VerdictReport r = classify(repeated(3), 0);
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("[2]") && p.contains("2 times"));
    assertThat(r.problems()).anyMatch(p -> p.contains("missing invocation") && p.contains("[3]"));
  }

  @Test
  void moreRepetitionsThanDeclaredIsUnverifiedBecauseThePlanIsStale() throws IOException {
    write(A, pass(A, "again()[1]"), pass(A, "again()[2]"), pass(A, "again()[3]"));
    assertThat(classify(repeated(2), 0).verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void aRepeatedTestReportedWithoutNumbersIsUnverified() throws IOException {
    write(A, pass(A, "again"));
    assertThat(classify(repeated(1), 0).verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void aFailingRepetitionMakesTheVerdictIncorrect() throws IOException {
    write(A, pass(A, "again()[1]"), wrong(A, "again()[2]"));
    assertThat(classify(repeated(2), 1).verdict()).isEqualTo(Verdict.INCORRECT);
  }

  // ---- parameterized and other dynamic tests: count unknown beforehand

  private static List<ExpectedTest> dynamic() {
    return List.of(ExpectedTest.dynamic(A, "param"));
  }

  @Test
  void aParameterizedTestNeedsAtLeastOneInvocationAndIsFlaggedAsWeaklyVerified() throws IOException {
    write(A, pass(A, "param(int)[1]"), pass(A, "param(int)[2]"), pass(A, "param(int)[3]"));
    VerdictReport r = classify(dynamic(), 0);
    assertThat(r.verdict()).isEqualTo(Verdict.COMPLETE);
    assertThat(r.caveats()).hasSize(1).first().asString().contains("run time").contains("cannot be told apart");
  }

  @Test
  void aParameterizedTestWithNoInvocationIsUnverified() throws IOException {
    write(A, pass(A, "other"));
    assertThat(classify(dynamic(), 0).verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void aParameterizedTestWithAGapInItsInvocationsIsUnverified() throws IOException {
    write(A, pass(A, "param(int)[1]"), pass(A, "param(int)[3]"));
    VerdictReport r = classify(dynamic(), 0);
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("[2]"));
  }

  @Test
  void aSingleLaterInvocationAloneIsUnverifiedBecauseTheFirstIsMissing() throws IOException {
    write(A, pass(A, "param(int)[2]"));
    assertThat(classify(dynamic(), 0).verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void aDuplicatedInvocationIsUnverified() throws IOException {
    write(A, pass(A, "param(int)[1]"), pass(A, "param(int)[1]"));
    assertThat(classify(dynamic(), 0).verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void theLimitationIsRealAParameterizedRunCutShortAfterTheFirstInvocationLooksComplete() throws IOException {
    // Documented in ExpectedTest and in docs/testing/TEST_STRATEGY.md: with no static count there is
    // nothing to compare against. The verdict is COMPLETE, and the caveat says why that is weaker.
    write(A, pass(A, "param(int)[1]"));
    VerdictReport r = classify(dynamic(), 0);
    assertThat(r.verdict()).isEqualTo(Verdict.COMPLETE);
    assertThat(r.caveats()).isNotEmpty();
  }

  @Test
  void aTestWithNoDynamicMethodsHasNoCaveats() throws IOException {
    write(A, pass(A, "one"));
    assertThat(classify(singles(A, "one"), 0).caveats()).isEmpty();
  }

  // ---- real Surefire 3.7.0 / JUnit 6.1.3 output (src/test/resources/surefire)

  private void realReport(String resource, String cls) throws IOException {
    String xml;
    try (InputStream in = MethodLevelVerdictsTest.class.getResourceAsStream("/surefire/" + resource + ".xml")) {
      xml = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("<properties/>", props(RUN));
    }
    Files.writeString(reports.resolve("TEST-" + cls + ".xml"), xml);
  }

  @Test
  void realSurefireNamesForEveryKindOfTestMatchThePlan() throws IOException {
    realReport("DynTest", "exp.DynTest");
    List<ExpectedTest> plan =
        List.of(
            ExpectedTest.single("exp.DynTest", "plain"),
            ExpectedTest.single("exp.DynTest", "other"),
            ExpectedTest.single("exp.DynTest", "failing"),
            ExpectedTest.single("exp.DynTest", "disabled"),
            ExpectedTest.dynamic("exp.DynTest", "param"),
            ExpectedTest.dynamic("exp.DynTest", "named"),
            ExpectedTest.repeated("exp.DynTest", "repeated", 4),
            ExpectedTest.repeated("exp.DynTest", "repeatedNamed", 2),
            ExpectedTest.dynamic("exp.DynTest", "factory"),
            ExpectedTest.single("exp.DynTest$Inner", "innerTest"));
    VerdictReport r = classify(plan, 1);
    assertThat(r.problems()).as("every planned method is found in real Surefire output").isEmpty();
    assertThat(r.verdict()).as("the failing test outranks the skipped one").isEqualTo(Verdict.INCORRECT);
    assertThat(r.passed()).isEqualTo(16);
    assertThat(r.incorrect()).isEqualTo(1);
    assertThat(r.skipped()).isEqualTo(1);
    assertThat(r.caveats()).hasSize(1);
  }

  @Test
  void aDisabledMethodInThePlanIsSkippedNotMissingAndPreventsCompletion() throws IOException {
    write(A, pass(A, "one"), "<testcase name=\"off\" classname=\"" + A + "\"><skipped/></testcase>");
    VerdictReport r = classify(singles(A, "one", "off"), 0);
    assertThat(r.problems()).isEmpty();
    assertThat(r.verdict()).isEqualTo(Verdict.INCOMPLETE);
    assertThat(r.skipped()).isEqualTo(1);
  }

  @Test
  void aRepeatedPlanThatDisagreesWithRealOutputIsCaught() throws IOException {
    realReport("DynTest", "exp.DynTest");
    VerdictReport r = classify(List.of(ExpectedTest.repeated("exp.DynTest", "repeated", 5)), 1);
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("[5]"));
  }

  @Test
  void displayNamesDoNotChangeSurefireCaseNamesAndATestInfoParameterIsStillOnePlainTest() throws IOException {
    realReport("NamedTest", "exp.NamedTest");
    VerdictReport r =
        classify(
            List.of(
                ExpectedTest.single("exp.NamedTest", "withDisplay"),
                ExpectedTest.single("exp.NamedTest", "withInfo"),
                ExpectedTest.single("exp.NamedTest", "under_scored"),
                ExpectedTest.dynamic("exp.NamedTest", "pdisplay")),
            0);
    assertThat(r.problems()).isEmpty();
    assertThat(r.verdict()).isEqualTo(Verdict.COMPLETE);
  }

  @Test
  void aNestedClassIsMatchedByItsBinaryNameAndNotByItsOuterClass() throws IOException {
    realReport("DynTest", "exp.DynTest");
    VerdictReport r = classify(List.of(ExpectedTest.single("exp.DynTest", "innerTest")), 0);
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
  }
}

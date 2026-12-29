package com.interviewlab.lab.verify;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.verify.TestFinding.Kind;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Independent Review 004, F-019: a verdict names the tests behind it, with their messages, so the
 * learner can see what failed without any assistant, and the amount of text is bounded.
 */
class FindingsTest {

  private static final String RUN = "run-1";
  private static final String MODE = "learner-verify";
  private static final String SRC = "/repo/modules/m/src/main/java";
  private static final String A = "pkg.ATest";
  private static final String B = "pkg.BTest";

  @TempDir Path reports;

  private static String esc(String s) {
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
  }

  private static String pass(String cls, String name) {
    return "<testcase name=\"" + name + "\" classname=\"" + cls + "\"/>";
  }

  private static String fail(String cls, String name, String type, String message, String trace) {
    return "<testcase name=\"" + name + "\" classname=\"" + cls + "\"><failure type=\"" + type + "\" message=\"" + esc(message) + "\">"
        + esc(trace) + "</failure></testcase>";
  }

  private static String error(String cls, String name, String type, String message) {
    return "<testcase name=\"" + name + "\" classname=\"" + cls + "\"><error type=\"" + type + "\" message=\"" + esc(message) + "\"/></testcase>";
  }

  private static String skipped(String cls, String name, String message) {
    return "<testcase name=\"" + name + "\" classname=\"" + cls + "\"><skipped" + (message == null ? "" : " message=\"" + esc(message) + "\"") + "/></testcase>";
  }

  private void write(String cls, String... cases) throws IOException {
    Files.writeString(
        reports.resolve("TEST-" + cls + ".xml"),
        "<testsuite name=\"" + cls + "\" tests=\"" + cases.length + "\"><properties><property name=\"lab.run.id\" value=\"" + RUN
            + "\"/><property name=\"lab.verification.mode\" value=\"" + MODE + "\"/><property name=\"lab.main.source.directory\" value=\""
            + SRC + "\"/></properties>" + String.join("", cases) + "</testsuite>");
  }

  private VerdictReport classify(int exit, ExpectedTest... required) throws IOException {
    return SurefireVerdicts.classify(
        new VerificationRequest(reports, MODE, RUN, SRC, "DS-ARRAY-001", List.of(required), List.of(), OptionalInt.of(exit)));
  }

  private VerdictReport classifyWithOwned(int exit, List<String> owned, ExpectedTest... required) throws IOException {
    return SurefireVerdicts.classify(
        new VerificationRequest(reports, MODE, RUN, SRC, "DS-ARRAY-001", List.of(required), owned, OptionalInt.of(exit)));
  }

  // ---- Review 004, F-017: a nested class of a learner test class the unit owns is the unit's too

  @Test
  void aFailingNestedClassOfAnOwnedLearnerTestIsIncorrectNotUnverified() throws IOException {
    String mine = "pkg.MineTest";
    String nested = "pkg.MineTest$Inner";
    write(A, pass(A, "a1"));
    write(nested, fail(nested, "nestedFails", "java.lang.AssertionError", "boom", ""));
    VerdictReport r = classifyWithOwned(1, List.of(mine), ExpectedTest.single(A, "a1"));
    assertThat(r.verdict()).isEqualTo(Verdict.INCORRECT);
    assertThat(r.findings()).singleElement().satisfies(f -> assertThat(f.className()).isEqualTo(nested));
  }

  @Test
  void aPassingNestedClassOfAnOwnedLearnerTestIsCounted() throws IOException {
    String mine = "pkg.MineTest";
    String nested = "pkg.MineTest$Inner";
    write(A, pass(A, "a1"));
    write(nested, pass(nested, "nestedPasses"));
    VerdictReport r = classifyWithOwned(0, List.of(mine), ExpectedTest.single(A, "a1"));
    assertThat(r.verdict()).isEqualTo(Verdict.COMPLETE);
    assertThat(r.passed()).isEqualTo(2);
  }

  @Test
  void aNestedClassOfAnUnownedClassIsStillIgnored() throws IOException {
    String other = "pkg.OtherTest$Inner";
    write(A, pass(A, "a1"));
    write(other, fail(other, "unrelated", "java.lang.AssertionError", "boom", ""));
    VerdictReport r = classifyWithOwned(1, List.of("pkg.MineTest"), ExpectedTest.single(A, "a1"));
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void aClassThatOnlySharesANamePrefixWithAnOwnedClassIsNotOwned() throws IOException {
    String lookalike = "pkg.MineTestExtra$Inner";
    write(A, pass(A, "a1"));
    write(lookalike, fail(lookalike, "unrelated", "java.lang.AssertionError", "boom", ""));
    VerdictReport r = classifyWithOwned(1, List.of("pkg.MineTest"), ExpectedTest.single(A, "a1"));
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  private static final String STUB =
      "com.interviewlab.lab.support.NotImplementedYet: Not implemented yet: reverse";

  // ---- one finding per failed, incomplete, or skipped test

  @Test
  void aStubbedMethodIsAnIncompleteFindingNamingTheTest() throws IOException {
    write(A, error(A, "reverses", "com.interviewlab.lab.support.NotImplementedYet", "Not implemented yet: reverse"), pass(A, "other"));
    VerdictReport r = classify(1, ExpectedTest.single(A, "reverses"), ExpectedTest.single(A, "other"));
    assertThat(r.verdict()).isEqualTo(Verdict.INCOMPLETE);
    assertThat(r.findings()).singleElement().satisfies(f -> {
      assertThat(f.kind()).isEqualTo(Kind.INCOMPLETE);
      assertThat(f.className()).isEqualTo(A);
      assertThat(f.testName()).isEqualTo("reverses");
      assertThat(f.message()).contains("Not implemented yet: reverse");
    });
  }

  @Test
  void aWrappedStubFailureIsStillIncomplete() throws IOException {
    write(A, fail(A, "t", "java.lang.AssertionError", "Expecting actual throwable", "but was: " + STUB));
    VerdictReport r = classify(1, ExpectedTest.single(A, "t"));
    assertThat(r.findings()).singleElement().satisfies(f -> assertThat(f.kind()).isEqualTo(Kind.INCOMPLETE));
  }

  @Test
  void anIncorrectResultShowsTheAssertionMessageAndExpectedAndActualValues() throws IOException {
    write(A, fail(A, "adds", "org.opentest4j.AssertionFailedError", "expected: <3> but was: <4>", "org.opentest4j.AssertionFailedError: expected: <3> but was: <4>\n\tat pkg.ATest.adds(ATest.java:42)"));
    VerdictReport r = classify(1, ExpectedTest.single(A, "adds"));
    assertThat(r.verdict()).isEqualTo(Verdict.INCORRECT);
    TestFinding f = r.findings().get(0);
    assertThat(f.kind()).isEqualTo(Kind.INCORRECT);
    assertThat(f.message()).isEqualTo("expected: <3> but was: <4>");
    assertThat(f.expected()).contains("3");
    assertThat(f.actual()).contains("4");
    assertThat(f.exceptionType()).isEqualTo("org.opentest4j.AssertionFailedError");
  }

  @Test
  void assertJStyleMultilineExpectedAndActualAreRecognised() throws IOException {
    write(A, fail(A, "t", "java.lang.AssertionError", "\nexpected: 3\n but was: 4", ""));
    TestFinding f = classify(1, ExpectedTest.single(A, "t")).findings().get(0);
    assertThat(f.expected()).contains("3");
    assertThat(f.actual()).contains("4");
  }

  @Test
  void aMessageWithoutExpectedAndActualHasNeither() throws IOException {
    write(A, fail(A, "t", "java.lang.IllegalStateException", "boom", ""));
    TestFinding f = classify(1, ExpectedTest.single(A, "t")).findings().get(0);
    assertThat(f.expected()).isEmpty();
    assertThat(f.actual()).isEmpty();
  }

  @Test
  void theStackTraceLocatesTheFailingAssertionAndTheCodeUnderTest() throws IOException {
    String trace =
        "org.opentest4j.AssertionFailedError: expected: <1> but was: <2>\n"
            + "\tat org.junit.jupiter.api.AssertionFailureBuilder.build(AssertionFailureBuilder.java:151)\n"
            + "\tat org.junit.jupiter.api.AssertEquals.assertEquals(AssertEquals.java:145)\n"
            + "\tat com.interviewlab.ds.ArrayBasics.reverse(ArrayBasics.java:23)\n"
            + "\tat pkg.ATest.reverses(ATest.java:42)\n"
            + "\tat java.base/java.lang.reflect.Method.invoke(Method.java:565)\n";
    write(A, fail(A, "reverses", "org.opentest4j.AssertionFailedError", "expected: <1> but was: <2>", trace));
    TestFinding f = classify(1, ExpectedTest.single(A, "reverses")).findings().get(0);
    assertThat(f.testLocation()).isEqualTo("ATest.java:42");
    assertThat(f.codeLocation()).isEqualTo("ArrayBasics.java:23");
  }

  @Test
  void aTraceWithNoUsableFrameLeavesTheLocationsEmpty() throws IOException {
    write(A, fail(A, "t", "x", "m", "no frames here"));
    TestFinding f = classify(1, ExpectedTest.single(A, "t")).findings().get(0);
    assertThat(f.testLocation()).isEmpty();
    assertThat(f.codeLocation()).isEmpty();
  }

  @Test
  void aSkippedTestIsASkippedFindingWithItsReason() throws IOException {
    write(A, skipped(A, "off", "disabled for now"), pass(A, "on"));
    VerdictReport r = classify(0, ExpectedTest.single(A, "off"), ExpectedTest.single(A, "on"));
    assertThat(r.verdict()).isEqualTo(Verdict.INCOMPLETE);
    assertThat(r.findings()).singleElement().satisfies(f -> {
      assertThat(f.kind()).isEqualTo(Kind.SKIPPED);
      assertThat(f.testName()).isEqualTo("off");
      assertThat(f.message()).isEqualTo("disabled for now");
    });
  }

  @Test
  void aSkippedTestWithNoReasonHasAnEmptyMessage() throws IOException {
    write(A, skipped(A, "off", null));
    assertThat(classify(0, ExpectedTest.single(A, "off")).findings().get(0).message()).isEmpty();
  }

  @Test
  void parameterizedInvocationsKeepTheirIndexInTheName() throws IOException {
    write(
        A,
        pass(A, "many(int)[1]"),
        fail(A, "many(int)[2]", "org.opentest4j.AssertionFailedError", "expected: <2> but was: <9>", ""),
        pass(A, "many(int)[3]"));
    VerdictReport r = classify(1, ExpectedTest.repeated(A, "many", 3));
    assertThat(r.findings()).singleElement().satisfies(f -> {
      assertThat(f.testName()).isEqualTo("many(int)[2]");
      assertThat(f.id()).isEqualTo(A + "#many(int)[2]");
    });
  }

  @Test
  void severalSimultaneousFailuresAreAllReportedInAStableOrder() throws IOException {
    write(B, fail(B, "z", "x", "bz", ""), error(B, "a", "com.interviewlab.lab.support.NotImplementedYet", "stub"));
    write(A, fail(A, "m", "x", "am", ""), skipped(A, "k", null), pass(A, "ok"));
    VerdictReport r =
        classify(1, ExpectedTest.single(A, "m"), ExpectedTest.single(A, "k"), ExpectedTest.single(A, "ok"), ExpectedTest.single(B, "z"), ExpectedTest.single(B, "a"));
    assertThat(r.verdict()).isEqualTo(Verdict.INCORRECT);
    assertThat(r.findings()).extracting(TestFinding::id).containsExactly(A + "#k", A + "#m", B + "#a", B + "#z");
    assertThat(r.findings()).extracting(TestFinding::kind).containsExactly(Kind.SKIPPED, Kind.INCORRECT, Kind.INCOMPLETE, Kind.INCORRECT);
  }

  @Test
  void theNumberOfFindingsAlwaysEqualsTheNonPassingCounts() throws IOException {
    write(A, fail(A, "m", "x", "am", ""), skipped(A, "k", null), error(A, "s", "NotImplementedYet", "stub"), pass(A, "ok"));
    VerdictReport r = classify(1, ExpectedTest.single(A, "m"), ExpectedTest.single(A, "k"), ExpectedTest.single(A, "s"), ExpectedTest.single(A, "ok"));
    assertThat(r.findings()).hasSize(r.incomplete() + r.incorrect() + r.skipped());
  }

  @Test
  void aPassingRunHasNoFindings() throws IOException {
    write(A, pass(A, "ok"));
    assertThat(classify(0, ExpectedTest.single(A, "ok")).findings()).isEmpty();
  }

  // ---- failures that are not about one test

  @Test
  void missingReportsGiveAProblemAndNoFindings() throws IOException {
    VerdictReport r = classify(1, ExpectedTest.single(A, "ok"));
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.findings()).isEmpty();
    assertThat(r.problems()).isNotEmpty();
  }

  @Test
  void aClassThatIsNotCountedContributesNoFindings() throws IOException {
    write(A, pass(A, "ok"));
    write(B, fail(B, "unrelated", "x", "other exercise", ""));
    VerdictReport r = classify(1, ExpectedTest.single(A, "ok"));
    assertThat(r.findings()).isEmpty();
  }

  // ---- bounded output

  @Test
  void aHugeMessageIsCutToABoundedSizeAndSaysSo() throws IOException {
    String huge = "x".repeat(100_000);
    write(A, fail(A, "t", "x", huge, huge));
    TestFinding f = classify(1, ExpectedTest.single(A, "t")).findings().get(0);
    assertThat(f.message().length()).isLessThanOrEqualTo(TestFinding.MAX_MESSAGE_CHARS + 20);
    assertThat(f.message()).endsWith("[cut]");
  }

  @Test
  void aShortMessageOfManyLinesIsCutByLinesNotOnlyByCharacters() throws IOException {
    // Surefire writes a newline inside the message attribute as &#10;, which survives XML parsing.
    String message = String.join("&#10;", java.util.Collections.nCopies(20, "ln"));
    write(A, "<testcase name=\"t\" classname=\"" + A + "\"><failure type=\"x\" message=\"" + message + "\"/></testcase>");
    TestFinding f = classify(1, ExpectedTest.single(A, "t")).findings().getFirst();
    assertThat(f.message().lines().count()).isEqualTo(TestFinding.MAX_MESSAGE_LINES);
    assertThat(f.message()).endsWith("[cut]");
  }

  @Test
  void aMessageWithManyLinesKeepsOnlyTheFirstFew() throws IOException {
    String lines = String.join("\n", java.util.Collections.nCopies(500, "line"));
    write(A, fail(A, "t", "x", lines, ""));
    TestFinding f = classify(1, ExpectedTest.single(A, "t")).findings().get(0);
    assertThat(f.message().lines().count()).isLessThanOrEqualTo(TestFinding.MAX_MESSAGE_LINES + 1);
    assertThat(f.message()).endsWith("[cut]");
  }

  @Test
  void aTraceWithAHugeNumberOfFramesIsScannedWithoutBlowingUp() throws IOException {
    String trace = String.join("\n", java.util.Collections.nCopies(200_000, "\tat org.junit.Foo.bar(Foo.java:1)"));
    write(A, fail(A, "t", "x", "m", trace));
    TestFinding f = classify(1, ExpectedTest.single(A, "t")).findings().get(0);
    assertThat(f.testLocation()).isEmpty();
  }

  @Test
  void findingsAreCappedSoAThousandFailuresDoNotMakeAThousandRecords() throws IOException {
    String[] cases = new String[1000];
    ExpectedTest[] required = new ExpectedTest[1000];
    for (int i = 0; i < 1000; i++) {
      cases[i] = fail(A, "t" + i, "x", "m" + i, "");
      required[i] = ExpectedTest.single(A, "t" + i);
    }
    write(A, cases);
    VerdictReport r = classify(1, required);
    assertThat(r.incorrect()).isEqualTo(1000);
    assertThat(r.findings()).hasSize(VerdictReport.MAX_FINDINGS);
    assertThat(r.findingsOmitted()).isEqualTo(1000 - VerdictReport.MAX_FINDINGS);
  }
}

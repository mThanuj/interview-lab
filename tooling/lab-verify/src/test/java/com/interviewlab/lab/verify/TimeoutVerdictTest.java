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
 * Independent Review 005, F-020: a timeout is an infrastructure fact, never a proof that the
 * learner's code is wrong, and never a pass. A test that timed out, or a run that was stopped, is
 * {@code UNVERIFIED}: nothing is recorded, and the evidence that did arrive is still reported.
 */
class TimeoutVerdictTest {

  private static final String RUN = "run-1";
  private static final String MODE = "learner-verify";
  private static final String SRC = "/repo/modules/m/src/main/java";
  private static final String A = "pkg.ATest";
  private static final String B = "pkg.BTest";
  private static final String JUNIT_TIMEOUT = "java.util.concurrent.TimeoutException";

  @TempDir Path reports;

  private static String esc(String s) {
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
  }

  private static String pass(String cls, String name) {
    return "<testcase name=\"" + name + "\" classname=\"" + cls + "\"/>";
  }

  private static String error(String cls, String name, String type, String message) {
    return "<testcase name=\"" + name + "\" classname=\"" + cls + "\"><error type=\"" + type + "\" message=\"" + esc(message) + "\"/></testcase>";
  }

  private void write(String cls, String... cases) throws IOException {
    Files.writeString(
        reports.resolve("TEST-" + cls + ".xml"),
        "<testsuite name=\"" + cls + "\" tests=\"" + cases.length + "\"><properties><property name=\"lab.run.id\" value=\"" + RUN
            + "\"/><property name=\"lab.verification.mode\" value=\"" + MODE + "\"/><property name=\"lab.main.source.directory\" value=\""
            + SRC + "\"/></properties>" + String.join("", cases) + "</testsuite>");
  }

  private VerdictReport classify(int exit, Termination termination, List<ExpectedTest> required) throws IOException {
    return SurefireVerdicts.classify(
        new VerificationRequest(reports, MODE, RUN, SRC, "DS-ARRAY-001", required, List.of(), OptionalInt.of(exit), termination));
  }

  private VerdictReport classify(int exit, ExpectedTest... required) throws IOException {
    return classify(exit, Termination.NORMAL, List.of(required));
  }

  // ---- a test that timed out (JUnit's own per-test timeout)

  @Test
  void aTestThatTimedOutIsUnverifiedNotIncorrect() throws IOException {
    write(A, pass(A, "fine"), error(A, "loops", JUNIT_TIMEOUT, "loops() timed out after 10 seconds"));
    VerdictReport r = classify(1, ExpectedTest.single(A, "fine"), ExpectedTest.single(A, "loops"));
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.incorrect()).isZero();
    assertThat(r.timedOut()).isEqualTo(1);
    assertThat(r.passed()).isEqualTo(1);
    assertThat(r.problems()).anyMatch(p -> p.contains("timed out") && p.contains("not a verdict"));
    assertThat(r.problems()).as("Maven's exit 1 is explained by the timeout, not blamed on the build").noneMatch(p -> p.contains("Maven exited with"));
    assertThat(r.findings()).singleElement().satisfies(f -> {
      assertThat(f.kind()).isEqualTo(Kind.TIMEOUT);
      assertThat(f.testName()).isEqualTo("loops");
      assertThat(f.message()).contains("timed out after 10 seconds");
    });
  }

  @Test
  void aGenuineFailureBesideATimeoutIsStillReportedButTheRunIsUnverified() throws IOException {
    write(
        A,
        error(A, "loops", JUNIT_TIMEOUT, "loops() timed out after 10 seconds"),
        error(A, "wrong", "java.lang.AssertionError", "expected: <3> but was: <4>"),
        error(A, "stub", "com.interviewlab.lab.support.NotImplementedYet", "Not implemented yet: x"));
    VerdictReport r = classify(1, ExpectedTest.single(A, "loops"), ExpectedTest.single(A, "wrong"), ExpectedTest.single(A, "stub"));
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.timedOut()).isEqualTo(1);
    assertThat(r.incorrect()).isEqualTo(1);
    assertThat(r.incomplete()).isEqualTo(1);
    assertThat(r.findings()).extracting(TestFinding::kind).containsExactlyInAnyOrder(Kind.TIMEOUT, Kind.INCORRECT, Kind.INCOMPLETE);
  }

  @Test
  void anAssertionThatMerelyMentionsTimingOutIsStillIncorrect() throws IOException {
    write(A, error(A, "t", "java.lang.AssertionError", "the queue timed out after 3 retries"));
    VerdictReport r = classify(1, ExpectedTest.single(A, "t"));
    assertThat(r.verdict()).isEqualTo(Verdict.INCORRECT);
    assertThat(r.timedOut()).isZero();
  }

  @Test
  void aTimeoutExceptionFromTheLearnersCodeIsNotAJUnitTimeout() throws IOException {
    write(A, error(A, "t", JUNIT_TIMEOUT, "connection to the lock failed"));
    VerdictReport r = classify(1, ExpectedTest.single(A, "t"));
    assertThat(r.verdict()).isEqualTo(Verdict.INCORRECT);
    assertThat(r.timedOut()).isZero();
  }

  @Test
  void aTimedOutParameterizedInvocationIsATimeoutToo() throws IOException {
    write(A, error(A, "many(int)[2]", JUNIT_TIMEOUT, "many(int) timed out after 1 seconds"), pass(A, "many(int)[1]"));
    VerdictReport r = SurefireVerdicts.classify(
        new VerificationRequest(reports, MODE, RUN, SRC, "DS-ARRAY-001", List.of(ExpectedTest.repeated(A, "many", 2)), List.of(), OptionalInt.of(1)));
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.timedOut()).isEqualTo(1);
  }

  @Test
  void aJUnitShapedMessageFromAnotherExceptionTypeIsStillIncorrect() throws IOException {
    write(A, error(A, "t", "java.lang.AssertionError", "loops() timed out after 3 seconds"));
    VerdictReport r = classify(1, ExpectedTest.single(A, "t"));
    assertThat(r.verdict()).isEqualTo(Verdict.INCORRECT);
    assertThat(r.timedOut()).isZero();
  }

  @Test
  void mavenSucceedingDespiteATimedOutTestNamesTheTimeoutNotZeroFailures() throws IOException {
    write(A, pass(A, "fine"), error(A, "loops", JUNIT_TIMEOUT, "loops() timed out after 10 seconds"));
    VerdictReport r = classify(0, ExpectedTest.single(A, "fine"), ExpectedTest.single(A, "loops"));
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).noneMatch(p -> p.contains("0 counted tests failed"));
    assertThat(r.problems()).anyMatch(p -> p.startsWith("Maven succeeded although 1 test(s) timed out"));
  }

  @Test
  void mavenSucceedingDespiteFailuresAndATimeoutNamesBoth() throws IOException {
    write(
        A,
        error(A, "loops", JUNIT_TIMEOUT, "loops() timed out after 10 seconds"),
        error(A, "wrong", "java.lang.AssertionError", "expected: <3> but was: <4>"));
    VerdictReport r = classify(0, ExpectedTest.single(A, "loops"), ExpectedTest.single(A, "wrong"));
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.startsWith("Maven succeeded although 1 counted tests failed and 1 test(s) timed out"));
  }

  // ---- a run that was stopped

  @Test
  void aStoppedRunIsNeverCompleteEvenIfEveryReportedTestPassed() throws IOException {
    write(A, pass(A, "a1"));
    write(B, pass(B, "b1"));
    VerdictReport r =
        classify(143, Termination.timedOut("stopped after 120 seconds"), List.of(ExpectedTest.single(A, "a1"), ExpectedTest.single(B, "b1")));
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.passed()).isEqualTo(2);
    assertThat(r.termination().kind()).isEqualTo(Termination.Kind.TIMED_OUT);
    assertThat(r.problems()).anyMatch(p -> p.contains("stopped after 120 seconds"));
  }

  @Test
  void aStoppedRunDoesNotBlameMavensExitCodeOrListEveryMissingTest() throws IOException {
    write(A, pass(A, "a1"));
    VerdictReport r =
        classify(
            143,
            Termination.timedOut("stopped after 120 seconds"),
            List.of(ExpectedTest.single(A, "a1"), ExpectedTest.single(B, "b1"), ExpectedTest.single(B, "b2"), ExpectedTest.single(B, "b3")));
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).noneMatch(p -> p.contains("Maven exited with"));
    assertThat(r.problems()).noneMatch(p -> p.contains("did not run in this run"));
    assertThat(r.problems()).anyMatch(p -> p.contains("did not finish") && p.contains(B) && !p.contains(A));
  }

  @Test
  void aStoppedRunWithNoReportsAtAllNamesEveryUnfinishedClass() throws IOException {
    VerdictReport r =
        classify(143, Termination.timedOut("stopped after 5 seconds"), List.of(ExpectedTest.single(A, "a1"), ExpectedTest.single(B, "b1")));
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("did not finish") && p.contains(A) && p.contains(B));
  }

  @Test
  void theListOfUnfinishedClassesIsBounded() throws IOException {
    List<ExpectedTest> required = new java.util.ArrayList<>();
    for (int i = 0; i < 25; i++) {
      required.add(ExpectedTest.single("pkg.C" + i + "Test", "t"));
    }
    VerdictReport r = classify(143, Termination.timedOut("stopped"), required);
    String line = r.problems().stream().filter(p -> p.contains("did not finish")).findFirst().orElseThrow();
    assertThat(line).startsWith("25 test class(es) did not finish").contains("and 15 more");
    assertThat(line).doesNotContain("C24Test");
  }

  @Test
  void aCancelledRunIsUnverifiedAndSaysSo() throws IOException {
    write(A, pass(A, "a1"));
    VerdictReport r = classify(143, Termination.cancelled("interrupted"), List.of(ExpectedTest.single(A, "a1")));
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.termination().kind()).isEqualTo(Termination.Kind.CANCELLED);
    assertThat(r.problems()).anyMatch(p -> p.contains("cancelled"));
  }

  @Test
  void aStoppedRunWithExitCodeZeroIsStillNotComplete() throws IOException {
    write(A, pass(A, "a1"));
    VerdictReport r = classify(0, Termination.timedOut("stopped"), List.of(ExpectedTest.single(A, "a1")));
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void aNormalRunIsUnchanged() throws IOException {
    write(A, pass(A, "a1"));
    VerdictReport r = classify(0, ExpectedTest.single(A, "a1"));
    assertThat(r.verdict()).isEqualTo(Verdict.COMPLETE);
    assertThat(r.termination()).isEqualTo(Termination.NORMAL);
    assertThat(r.timedOut()).isZero();
  }

  @Test
  void aDetailThatIsHugeOrMultilineIsBounded() throws IOException {
    write(A, pass(A, "a1"));
    String huge = ("line\n").repeat(5000);
    VerdictReport r = classify(143, Termination.timedOut(huge), List.of(ExpectedTest.single(A, "a1")));
    assertThat(r.termination().detail().length()).isLessThanOrEqualTo(Termination.MAX_DETAIL_CHARS + 10);
    assertThat(r.problems()).allSatisfy(p -> assertThat(p.length()).isLessThan(2000));
  }

  @Test
  void terminationNeedsAKindAndTheNormalOneHasNoDetail() {
    org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> new Termination(null, "x"));
    assertThat(Termination.NORMAL.kind()).isEqualTo(Termination.Kind.NORMAL);
    assertThat(Termination.NORMAL.detail()).isEmpty();
  }
}

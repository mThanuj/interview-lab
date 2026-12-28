package com.interviewlab.lab.verify;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SurefireVerdictsTest {

  @TempDir Path reports;

  private void writeReport(String testcases) throws IOException {
    Files.writeString(
        reports.resolve("TEST-sample.xml"),
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<testsuite name=\"sample\">\n"
            + testcases
            + "\n</testsuite>\n");
  }

  private static final String PASS = "<testcase name=\"passes\" classname=\"x\"/>";

  private static final String NOT_IMPLEMENTED =
      "<testcase name=\"starter\" classname=\"x\">"
          + "<error type=\"com.interviewlab.lab.support.NotImplementedYet\""
          + " message=\"Not implemented yet: complete this exercise\"/></testcase>";

  private static final String WRONG_ANSWER =
      "<testcase name=\"wrong\" classname=\"x\">"
          + "<failure type=\"org.opentest4j.AssertionFailedError\" message=\"expected 3\"/></testcase>";

  private static final String SKIPPED =
      "<testcase name=\"later\" classname=\"x\"><skipped/></testcase>";

  @Test
  void allPassingIsComplete() throws IOException {
    writeReport(PASS + PASS);

    VerdictReport report = SurefireVerdicts.classify(reports);

    assertThat(report.verdict()).isEqualTo(Verdict.COMPLETE);
    assertThat(report.passed()).isEqualTo(2);
  }

  @Test
  void notImplementedYetIsIncomplete() throws IOException {
    writeReport(NOT_IMPLEMENTED + PASS);

    VerdictReport report = SurefireVerdicts.classify(reports);

    assertThat(report.verdict()).isEqualTo(Verdict.INCOMPLETE);
    assertThat(report.incomplete()).isEqualTo(1);
    assertThat(report.incorrect()).isZero();
  }

  @Test
  void assertionFailureIsIncorrect() throws IOException {
    writeReport(WRONG_ANSWER + PASS);

    VerdictReport report = SurefireVerdicts.classify(reports);

    assertThat(report.verdict()).isEqualTo(Verdict.INCORRECT);
    assertThat(report.incorrect()).isEqualTo(1);
  }

  @Test
  void incorrectOutranksIncomplete() throws IOException {
    writeReport(NOT_IMPLEMENTED + WRONG_ANSWER);

    VerdictReport report = SurefireVerdicts.classify(reports);

    assertThat(report.verdict()).isEqualTo(Verdict.INCORRECT);
    assertThat(report.incomplete()).isEqualTo(1);
    assertThat(report.incorrect()).isEqualTo(1);
  }

  @Test
  void skippedTestCountsAsIncomplete() throws IOException {
    writeReport(PASS + SKIPPED);

    VerdictReport report = SurefireVerdicts.classify(reports);

    assertThat(report.verdict()).isEqualTo(Verdict.INCOMPLETE);
    assertThat(report.incomplete()).isEqualTo(1);
  }

  @Test
  void assertionThatWrapsNotImplementedYetIsIncomplete() throws IOException {
    // AssertJ's assertThatThrownBy reports an unexpected exception as an assertion failure.
    writeReport(
        "<testcase name=\"npe\" classname=\"x\"><failure"
            + " type=\"org.opentest4j.AssertionFailedError\""
            + " message=\"Expecting throwable of type NullPointerException but was"
            + " com.interviewlab.lab.support.NotImplementedYet\"/></testcase>");

    VerdictReport report = SurefireVerdicts.classify(reports);

    assertThat(report.verdict()).isEqualTo(Verdict.INCOMPLETE);
    assertThat(report.incomplete()).isEqualTo(1);
  }

  @Test
  void selectorsRestrictTheVerdictToOneUnitsTestClasses() throws IOException {
    writeReport(
        "<testcase name=\"ok\" classname=\"p.UnitATest\"/>"
            + "<testcase name=\"bad\" classname=\"p.UnitBTest\"><failure type=\"org.opentest4j.AssertionFailedError\" message=\"x\"/></testcase>");

    assertThat(SurefireVerdicts.classify(reports, List.of("p.UnitATest")).verdict()).isEqualTo(Verdict.COMPLETE);
    assertThat(SurefireVerdicts.classify(reports, List.of("p.UnitBTest")).verdict()).isEqualTo(Verdict.INCORRECT);
    assertThat(SurefireVerdicts.classify(reports, List.of()).verdict()).isEqualTo(Verdict.INCORRECT);
  }

  @Test
  void selectorsMatchEveryClassUnderAWildcardPackage() throws IOException {
    writeReport(
        "<testcase name=\"a\" classname=\"p.q.ATest\"/><testcase name=\"b\" classname=\"p.q.BTest\"/><testcase name=\"c\" classname=\"p.r.CTest\"><failure type=\"x\" message=\"x\"/></testcase>");

    VerdictReport report = SurefireVerdicts.classify(reports, List.of("p.q.*"));

    assertThat(report.verdict()).isEqualTo(Verdict.COMPLETE);
    assertThat(report.passed()).isEqualTo(2);
  }

  @Test
  void selectorsThatMatchNothingAreIncomplete() throws IOException {
    writeReport(PASS);

    assertThat(SurefireVerdicts.classify(reports, List.of("no.such.Test")).verdict()).isEqualTo(Verdict.INCOMPLETE);
  }

  @Test
  void noReportsIsIncomplete() throws IOException {
    VerdictReport report = SurefireVerdicts.classify(reports.resolve("missing"));

    assertThat(report.verdict()).isEqualTo(Verdict.INCOMPLETE);
    assertThat(report.passed()).isZero();
  }
}

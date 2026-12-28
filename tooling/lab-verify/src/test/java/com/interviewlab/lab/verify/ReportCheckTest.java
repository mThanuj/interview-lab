package com.interviewlab.lab.verify;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReportCheckTest {

  @TempDir Path reports;

  private void report(String cls, String run, String mode, String sources, String testcase) throws IOException {
    Files.writeString(
        reports.resolve("TEST-" + cls + ".xml"),
        "<testsuite name=\"" + cls + "\" tests=\"1\"><properties>"
            + "<property name=\"lab.run.id\" value=\"" + run + "\"/>"
            + "<property name=\"lab.verification.mode\" value=\"" + mode + "\"/>"
            + "<property name=\"lab.main.source.directory\" value=\"" + sources + "\"/>"
            + "</properties>" + testcase + "</testsuite>");
  }

  private int run(ByteArrayOutputStream out, String... args) {
    return ReportCheck.run(args, new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(new ByteArrayOutputStream()));
  }

  private static String pass(String cls) {
    return "<testcase name=\"t\" classname=\"" + cls + "\"/>";
  }

  private static String fail(String cls) {
    return "<testcase name=\"t\" classname=\"" + cls + "\"><failure type=\"x\" message=\"wrong\"/></testcase>";
  }

  @Test
  void aFreshPassingRunExitsZero() throws IOException {
    report("p.A", "r1", "reference-verify", "/src", pass("p.A"));
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    assertThat(run(out, reports.toString(), "reference-verify", "r1", "/src", "0", "p.A")).isZero();
    assertThat(out.toString(StandardCharsets.UTF_8)).startsWith("COMPLETE");
  }

  @Test
  void aFreshFailingRunExitsThree() throws IOException {
    report("p.A", "r1", "reference-verify", "/src", fail("p.A"));
    assertThat(run(new ByteArrayOutputStream(), reports.toString(), "reference-verify", "r1", "/src", "1", "p.A")).isEqualTo(3);
  }

  @Test
  void aStaleFailureIsNotAKill() throws IOException {
    report("p.A", "old", "reference-verify", "/src", fail("p.A"));
    assertThat(run(new ByteArrayOutputStream(), reports.toString(), "reference-verify", "r1", "/src", "1", "p.A")).isEqualTo(4);
  }

  @Test
  void aMavenFailureWithoutATestFailureIsNotAKill() throws IOException {
    report("p.A", "r1", "reference-verify", "/src", pass("p.A"));
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    assertThat(run(out, reports.toString(), "reference-verify", "r1", "/src", "1", "p.A")).isEqualTo(4);
    assertThat(out.toString(StandardCharsets.UTF_8)).contains("problem:");
  }

  @Test
  void usageErrorsExitOne() {
    assertThat(run(new ByteArrayOutputStream(), "only", "three", "args")).isEqualTo(1);
    assertThat(run(new ByteArrayOutputStream(), "d", "m", "r", "/s", "not-a-number", "p.A")).isEqualTo(1);
  }
}

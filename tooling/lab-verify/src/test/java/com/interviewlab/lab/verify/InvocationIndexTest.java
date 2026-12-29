package com.interviewlab.lab.verify;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * Independent Review 003, F-014: invocation indices are validated explicitly (zero, out of bounds,
 * duplicated, missing, enormous, empty), and an invalid sequence is reported without allocating or
 * walking a range as large as its biggest index.
 */
@Timeout(value = 20, unit = java.util.concurrent.TimeUnit.SECONDS)
class InvocationIndexTest {

  private static final String RUN = "run-9";
  private static final String MODE = "learner-verify";
  private static final String SRC = "/repo/m/src/main/java";
  private static final String A = "pkg.ATest";

  @TempDir Path reports;

  private static String props() {
    return "<properties><property name=\"lab.run.id\" value=\"" + RUN + "\"/>"
        + "<property name=\"lab.verification.mode\" value=\"" + MODE + "\"/>"
        + "<property name=\"lab.main.source.directory\" value=\"" + SRC + "\"/></properties>";
  }

  private void write(String... names) throws IOException {
    StringBuilder cases = new StringBuilder();
    for (String n : names) {
      cases.append("<testcase name=\"").append(n).append("\" classname=\"").append(A).append("\"/>");
    }
    Files.writeString(
        reports.resolve("TEST-" + A + ".xml"),
        "<testsuite name=\"" + A + "\" tests=\"" + names.length + "\">" + props() + cases + "</testsuite>");
  }

  private VerdictReport dynamic(String... names) throws IOException {
    write(names);
    return classify(ExpectedTest.dynamic(A, "t"));
  }

  private VerdictReport counted(int n, String... names) throws IOException {
    write(names);
    return classify(ExpectedTest.repeated(A, "t", n));
  }

  private VerdictReport classify(ExpectedTest test) throws IOException {
    return SurefireVerdicts.classify(
        new VerificationRequest(reports, MODE, RUN, SRC, "DS-ARRAY-001", List.of(test), List.of(), OptionalInt.of(0)));
  }

  // ---- valid sequences

  @Test
  void aContiguousSequenceIsAccepted() throws IOException {
    VerdictReport r = dynamic("t()[1]", "t()[2]", "t()[3]");
    assertThat(r.problems()).isEmpty();
    assertThat(r.verdict()).isEqualTo(Verdict.COMPLETE);
    assertThat(counted(3, "t()[3]", "t()[1]", "t()[2]").verdict()).as("order does not matter").isEqualTo(Verdict.COMPLETE);
  }

  @Test
  void aSingleInvocationNumberedOneIsAccepted() throws IOException {
    assertThat(dynamic("t()[1]").verdict()).isEqualTo(Verdict.COMPLETE);
  }

  // ---- empty

  @Test
  void anEmptySequenceIsUnverified() throws IOException {
    VerdictReport r = dynamic();
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("did not run"));
    assertThat(counted(2).verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  // ---- zero and out-of-bounds

  @Test
  void indexZeroIsInvalidEvenWhenItIsTheOnlyInvocation() throws IOException {
    VerdictReport r = dynamic("t()[0]");
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("[0]") && p.contains("starts at 1"));
  }

  @Test
  void indexZeroAlongsideAValidSequenceIsInvalid() throws IOException {
    assertThat(dynamic("t()[0]", "t()[1]", "t()[2]").verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(counted(2, "t()[0]", "t()[1]", "t()[2]").verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void anIndexAboveTheCountedBoundIsReported() throws IOException {
    VerdictReport r = counted(2, "t()[1]", "t()[2]", "t()[3]");
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("[3]") && p.contains("beyond"));
  }

  @Test
  void aCountedSequenceThatSkipsTheLowIndicesIsMissingThem() throws IOException {
    VerdictReport r = counted(3, "t()[3]");
    assertThat(r.problems()).anyMatch(p -> p.contains("missing") && p.contains("[1, 2]"));
  }

  // ---- duplicates and missing

  @Test
  void duplicatesAreReported() throws IOException {
    VerdictReport r = dynamic("t()[1]", "t()[1]", "t()[2]");
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("[1]") && p.contains("2 times"));
  }

  @Test
  void missingIndicesAreListedWithTheirCount() throws IOException {
    VerdictReport r = dynamic("t()[1]", "t()[4]");
    assertThat(r.problems()).anyMatch(p -> p.contains("missing invocation(s) [2, 3]"));
  }

  @Test
  void aNumberedAndAnUnnumberedCaseCannotBeMixed() throws IOException {
    assertThat(dynamic("t()[1]", "t").verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  // ---- extremely large indices: bounded work and memory

  @Test
  void aHugeButParseableIndexIsReportedWithoutWalkingTheRange() throws IOException {
    long start = System.nanoTime();
    VerdictReport r = dynamic("t()[1]", "t()[999999999]");
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("missing") && p.contains("999999997"));
    assertThat(r.problems()).allMatch(p -> p.length() < 400);
  }

  @Test
  void aHugeIndexAgainstACountedBoundIsReportedQuickly() throws IOException {
    long start = System.nanoTime();
    VerdictReport r = counted(3, "t()[1]", "t()[2]", "t()[3]", "t()[999999999]");
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
    assertThat(r.problems()).anyMatch(p -> p.contains("beyond"));
  }

  @Test
  void aHugeCountedBoundWithFewInvocationsIsReportedQuickly() throws IOException {
    long start = System.nanoTime();
    VerdictReport r = counted(Integer.MAX_VALUE, "t()[1]", "t()[2]");
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("missing") && p.contains("2147483645"));
  }

  @Test
  void anIndexTooLargeForAnIntIsInvalidNotWrappedAround() throws IOException {
    for (String index : List.of("1000000000", "2147483648", "4294967297", "99999999999999999999999999999")) {
      VerdictReport r = dynamic("t()[1]", "t()[" + index + "]");
      assertThat(r.verdict()).as(index).isEqualTo(Verdict.UNVERIFIED);
      assertThat(r.problems()).as(index).anyMatch(p -> p.contains("not a valid invocation index"));
    }
  }

  @Test
  void anIndexThatWouldOverflowIfAddedToIsStillHandled() throws IOException {
    VerdictReport r = counted(Integer.MAX_VALUE, "t()[2147483647]");
    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
  }

  @Test
  void manyInvocationsStillClassifyQuickly() throws IOException {
    String[] names = new String[20000];
    for (int i = 0; i < names.length; i++) {
      names[i] = "t()[" + (i + 1) + "]";
    }
    long start = System.nanoTime();
    assertThat(dynamic(names).verdict()).isEqualTo(Verdict.COMPLETE);
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
  }
}

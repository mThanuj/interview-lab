package com.interviewlab.lab.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.verify.ExpectedTest;
import com.interviewlab.lab.verify.TestFinding;
import com.interviewlab.lab.verify.TestFinding.Kind;
import com.interviewlab.lab.verify.Verdict;
import com.interviewlab.lab.verify.VerdictReport;
import com.interviewlab.lab.verify.VerificationScope;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Independent Review 004, F-019: the rendering of findings and build errors, in isolation. */
class DiagnosticsTest {

  @TempDir Path repo;

  private static final VerificationScope SCOPE =
      VerificationScope.of("DS-ARRAY-001", "learner-verify", List.of(ExpectedTest.single("p.ATest", "t")));

  private String render(Verdict verdict, int incomplete, int incorrect, int skipped, List<String> problems, List<TestFinding> findings, int omitted) {
    VerdictReport report = new VerdictReport(verdict, 0, incomplete, incorrect, skipped, 0, problems, List.of(), "run", SCOPE, findings, omitted);
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    Diagnostics.print(new PrintStream(out, true, StandardCharsets.UTF_8), repo, "DS-ARRAY-001", report, repo.resolve(".lab/logs/x.log"), repo.resolve("m/target/surefire-reports"), true, null);
    return out.toString(StandardCharsets.UTF_8);
  }

  private static TestFinding finding(Kind kind, String test, String message) {
    return new TestFinding(kind, "p.q.ATest", test, "x.Y", message, "", "");
  }

  @Test
  void aParameterizedInvocationIsShownWithItsIndex() {
    String text = render(Verdict.INCORRECT, 0, 1, 0, List.of(), List.of(finding(Kind.INCORRECT, "many(int)[2]", "expected: <2> but was: <9>")), 0);
    assertThat(text).contains("ATest#many(int)[2]").contains("expected: 2").contains("actual:   9");
  }

  @Test
  void aMessageWithNoExpectedAndActualIsShownAsIs() {
    String text = render(Verdict.INCORRECT, 0, 1, 0, List.of(), List.of(finding(Kind.INCORRECT, "t", "index 5 out of bounds for length 3")), 0);
    assertThat(text).contains("index 5 out of bounds for length 3").doesNotContain("expected:");
  }

  @Test
  void anExceptionMessageThatLooksLikeMarkupOrAnAnsiEscapeIsPrintedAsText() {
    String text = render(Verdict.INCORRECT, 0, 1, 0, List.of(), List.of(finding(Kind.INCORRECT, "t", "<b>&amp;</b> \u001b[31m")), 0);
    assertThat(text).contains("<b>&amp;</b>");
  }

  @Test
  void onlyTheFirstTenAreListedAndTheRestAreCounted() {
    List<TestFinding> many = new ArrayList<>();
    for (int i = 0; i < 25; i++) {
      many.add(finding(Kind.INCORRECT, "t" + i, "m"));
    }
    String text = render(Verdict.INCORRECT, 0, 25, 0, List.of(), many, 0);
    assertThat(text.lines().filter(l -> l.startsWith("  ATest#")).count()).isEqualTo(Diagnostics.MAX_SHOWN);
    assertThat(text).contains("incorrect (25)").contains("15 more not shown");
  }

  @Test
  void findingsOmittedByTheReportAreCountedToo() {
    List<TestFinding> some = List.of(finding(Kind.INCORRECT, "t", "m"));
    String text = render(Verdict.INCORRECT, 0, 1000, 0, List.of(), some, 999);
    assertThat(text).contains("incorrect (1000)").contains("999 more not shown");
  }

  @Test
  void aCompleteVerdictPrintsNothingAboutLogs() {
    assertThat(render(Verdict.COMPLETE, 0, 0, 0, List.of(), List.of(), 0)).doesNotContain("maven log");
  }

  @Test
  void buildErrorsSkipMavensAdviceLinesAndAreBounded() throws Exception {
    Path log = repo.resolve("build.log");
    StringBuilder text = new StringBuilder("[INFO] x\n[ERROR] COMPILATION ERROR :\n[ERROR] \n[ERROR] -> [Help 1]\n");
    for (int i = 0; i < 50; i++) {
      text.append("[ERROR] real problem ").append(i).append('\n');
    }
    Files.writeString(log, text.toString());
    List<String> errors = Diagnostics.buildErrors(log);
    assertThat(errors).hasSize(Diagnostics.MAX_BUILD_LINES);
    assertThat(errors.get(0)).isEqualTo("COMPILATION ERROR :");
    assertThat(errors).noneMatch(l -> l.contains("Help 1"));
  }

  @Test
  void aMissingOrBinaryLogIsHandled() throws Exception {
    assertThat(Diagnostics.buildErrors(repo.resolve("nope.log"))).isEmpty();
    Path binary = repo.resolve("bin.log");
    Files.write(binary, new byte[] {(byte) 0xff, (byte) 0xfe, '\n', (byte) 0x80});
    assertThat(Diagnostics.buildErrors(binary)).hasSizeLessThanOrEqualTo(Diagnostics.MAX_BUILD_LINES + 1);
  }
}

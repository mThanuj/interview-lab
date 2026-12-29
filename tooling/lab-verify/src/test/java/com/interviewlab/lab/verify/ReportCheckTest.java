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

  /** Tests pass "p.A" as the last argument; it stands for a plan file listing p.A#t. */
  private int run(ByteArrayOutputStream out, String... args) throws IOException {
    if (args.length == 6 && args[5].equals("p.A")) {
      Path plan = reports.resolveSibling("plan-" + reports.getFileName() + ".txt");
      Files.writeString(plan, "p.A\tt\tSINGLE\t0\n");
      args = java.util.Arrays.copyOf(args, 7);
      args[5] = plan.toString();
      args[6] = "DS-ARRAY-001";
    }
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
  void usageErrorsExitOne() throws IOException {
    assertThat(run(new ByteArrayOutputStream(), "only", "three", "args")).isEqualTo(1);
    assertThat(run(new ByteArrayOutputStream(), "d", "m", "r", "/s", "not-a-number", "p.A")).isEqualTo(1);
  }

  // ---- the plan file (Independent Review 002, F-007)

  @Test
  void aMissingPlanFileIsAUsageError() throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    assertThat(run(out, reports.toString(), "reference-verify", "r1", "/src", "0", reports.resolve("nope.txt").toString())).isEqualTo(1);
  }

  @Test
  void aMalformedPlanFileIsAUsageError() throws IOException {
    Path plan = reports.resolveSibling("bad-" + reports.getFileName() + ".txt");
    Files.writeString(plan, "p.A\tt\tSOMETIMES\t0\n");
    assertThat(run(new ByteArrayOutputStream(), reports.toString(), "reference-verify", "r1", "/src", "0", plan.toString(), "DS-ARRAY-001")).isEqualTo(1);
  }

  @Test
  void aPlannedMethodThatDidNotRunIsUnverifiedEvenIfEveryExecutedTestPassed() throws IOException {
    report("p.A", "r1", "reference-verify", "/src", pass("p.A"));
    Path plan = reports.resolveSibling("two-" + reports.getFileName() + ".txt");
    Files.writeString(plan, "p.A\tt\tSINGLE\t0\np.A\tmissing\tSINGLE\t0\n");
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    assertThat(run(out, reports.toString(), "reference-verify", "r1", "/src", "0", plan.toString(), "DS-ARRAY-001")).isEqualTo(4);
    assertThat(out.toString(StandardCharsets.UTF_8)).contains("p.A#missing");
  }

  @Test
  void dynamicTestsAreReportedAsACaveatNotAProblem() throws IOException {
    Files.writeString(
        reports.resolve("TEST-p.A.xml"),
        "<testsuite name=\"p.A\" tests=\"2\"><properties>"
            + "<property name=\"lab.run.id\" value=\"r1\"/>"
            + "<property name=\"lab.verification.mode\" value=\"reference-verify\"/>"
            + "<property name=\"lab.main.source.directory\" value=\"/src\"/></properties>"
            + "<testcase name=\"param(int)[1]\" classname=\"p.A\"/><testcase name=\"param(int)[2]\" classname=\"p.A\"/></testsuite>");
    Path plan = reports.resolveSibling("dyn-" + reports.getFileName() + ".txt");
    Files.writeString(plan, "p.A\tparam\tDYNAMIC\t0\n");
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    assertThat(run(out, reports.toString(), "reference-verify", "r1", "/src", "0", plan.toString(), "DS-ARRAY-001")).isZero();
    assertThat(out.toString(StandardCharsets.UTF_8)).startsWith("COMPLETE").contains("caveat:");
  }

  // ---- a falsified property prints its seed and minimised counterexample (ADR-0014)

  private static final String PROPERTY_CLASS =
      "com.interviewlab.datastructures.l010_foundation.t010_arrays.s010_fundamentals.ArrayBasicsPropertyTest";

  private int runFalsifiedProperty(ByteArrayOutputStream out) throws IOException {
    String xml;
    try (java.io.InputStream in = ReportCheckTest.class.getResourceAsStream("/surefire/jqwik-falsified.xml")) {
      xml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
    Files.writeString(
        reports.resolve("TEST-" + PROPERTY_CLASS + ".xml"),
        xml.replace(
            "<properties/>",
            "<properties><property name=\"lab.run.id\" value=\"r1\"/><property name=\"lab.verification.mode\" value=\"reference-verify\"/>"
                + "<property name=\"lab.main.source.directory\" value=\"/src\"/></properties>"));
    Path plan = reports.resolveSibling("plan-property-" + reports.getFileName() + ".txt");
    String first = "sumRangeAgreesWithABigIntegerOracleOnRandomRanges";
    String second = "reversingTwiceRestoresTheArrayAndNeverTouchesTheInput";
    String third = "indexOfFirstNegativeIsTheFirstNegativeAndNothingBeforeItIsNegative";
    Files.writeString(
        plan,
        PROPERTY_CLASS + "\t" + first + "\tPROPERTY\t1000\n" + PROPERTY_CLASS + "\t" + second + "\tPROPERTY\t1000\n" + PROPERTY_CLASS + "\t" + third + "\tPROPERTY\t1000\n");
    return ReportCheck.run(
        new String[] {reports.toString(), "reference-verify", "r1", "/src", "1", plan.toString(), "DS-ARRAY-001"},
        new PrintStream(out, true, StandardCharsets.UTF_8),
        new PrintStream(new ByteArrayOutputStream()));
  }

  @Test
  void aFalsifiedPropertyIsIncorrectAndItsSeedAndCounterexampleArePrinted() throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();

    int code = runFalsifiedProperty(out);

    assertThat(code).isEqualTo(3);
    String text = out.toString(StandardCharsets.UTF_8);
    assertThat(text).startsWith("INCORRECT passed=2 incomplete=0 incorrect=1");
    assertThat(text.lines().filter(l -> l.startsWith("finding: ")).toList())
        .singleElement()
        .isEqualTo(
            "finding: INCORRECT " + PROPERTY_CLASS + "#sumRangeAgreesWithABigIntegerOracleOnRandomRanges seed=20261229 counterexample=arg0: values=[1, 2147483647], from=0, to=2");
  }

  @Test
  void aFailureThatIsNotAFalsifiedPropertyPrintsNoFindingLines() throws IOException {
    report("p.A", "r1", "reference-verify", "/src", fail("p.A"));
    ByteArrayOutputStream out = new ByteArrayOutputStream();

    run(out, reports.toString(), "reference-verify", "r1", "/src", "1", "p.A");

    assertThat(out.toString(StandardCharsets.UTF_8)).doesNotContain("finding:");
  }
}

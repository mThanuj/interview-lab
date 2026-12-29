package com.interviewlab.lab.verify;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
 * Property tests as completion evidence (ADR-0010, ADR-0014). Every report here is real Surefire
 * 3.7.0 output with jqwik 1.10.2 (see the comment at the top of each {@code jqwik-*.xml} fixture),
 * stamped with the run's {@code lab.*} properties. A property counts as exactly one required test; it
 * must have run, with exactly the fixed number of tries, none discarded, and not be skipped.
 */
class JqwikPropertyVerdictsTest {

  private static final String RUN = "run-31";
  private static final String MODE = "reference-verify";
  private static final String SRC = "/repo/reference-solutions/m/src/main/java";
  private static final String CLS =
      "com.interviewlab.datastructures.l010_foundation.t010_arrays.s010_fundamentals.ArrayBasicsPropertyTest";
  private static final String SUM = "sumRangeAgreesWithABigIntegerOracleOnRandomRanges";
  private static final String REVERSE = "reversingTwiceRestoresTheArrayAndNeverTouchesTheInput";
  private static final String NEGATIVE = "indexOfFirstNegativeIsTheFirstNegativeAndNothingBeforeItIsNegative";

  @TempDir Path reports;

  private static List<ExpectedTest> plan() {
    return List.of(
        ExpectedTest.property(CLS, SUM, 1000),
        ExpectedTest.property(CLS, REVERSE, 1000),
        ExpectedTest.property(CLS, NEGATIVE, 1000));
  }

  private static String stamped(String xml) {
    String props =
        "<properties><property name=\"lab.run.id\" value=\"" + RUN + "\"/>"
            + "<property name=\"lab.verification.mode\" value=\"" + MODE + "\"/>"
            + "<property name=\"lab.main.source.directory\" value=\"" + SRC + "\"/></properties>";
    return xml.replace("<properties/>", props);
  }

  private static String fixture(String name) throws IOException {
    try (InputStream in = JqwikPropertyVerdictsTest.class.getResourceAsStream("/surefire/" + name + ".xml")) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  private void report(String xml) throws IOException {
    Files.writeString(reports.resolve("TEST-" + CLS + ".xml"), stamped(xml));
  }

  private VerdictReport classify(List<ExpectedTest> required, int mavenExit) throws IOException {
    return SurefireVerdicts.classify(
        new VerificationRequest(reports, MODE, RUN, SRC, "DS-ARRAY-001", required, List.of(), OptionalInt.of(mavenExit)));
  }

  // ---- the plan side

  @Test
  void aPropertyIsOneRequiredTestWithAFixedTryCount() {
    ExpectedTest p = ExpectedTest.property(CLS, SUM, 1000);

    assertThat(p.kind()).isEqualTo(ExpectedTest.Kind.PROPERTY);
    assertThat(p.invocations()).isEqualTo(1000);
    assertThat(p.id()).isEqualTo(CLS + "#" + SUM);
  }

  @Test
  void aPropertyNeedsAPositiveTryCountAndNothingElseHasOne() {
    assertThatThrownBy(() -> ExpectedTest.property(CLS, SUM, 0)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("tries");
    assertThatThrownBy(() -> ExpectedTest.property(CLS, SUM, -5)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new ExpectedTest(CLS, SUM, ExpectedTest.Kind.SINGLE, 3)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aPropertyPlanSurvivesTheTextFormatAndItsTriesAreInTheDigest() throws IOException {
    List<ExpectedTest> plan = plan();

    assertThat(TestPlanFile.parse(TestPlanFile.format(plan), "t")).isEqualTo(plan);
    VerificationScope thousand = VerificationScope.of("U", MODE, plan);
    VerificationScope fewer = VerificationScope.of("U", MODE, List.of(ExpectedTest.property(CLS, SUM, 500), plan.get(1), plan.get(2)));
    assertThat(thousand.exact()).as("a fixed-tries property is countable, so the plan is exact").isTrue();
    assertThat(thousand).as("a different try count is a different plan").isNotEqualTo(fewer);
  }

  // ---- real reports

  @Test
  void threePassingPropertiesWithTheFixedTriesAreComplete() throws IOException {
    report(fixture("jqwik-passing"));

    VerdictReport r = classify(plan(), 0);

    assertThat(r.problems()).isEmpty();
    assertThat(r.caveats()).isEmpty();
    assertThat(r.verdict()).isEqualTo(Verdict.COMPLETE);
    assertThat(r.passed()).isEqualTo(3);
  }

  @Test
  void aPropertyThatDidNotRunIsUnverifiedAndNamed() throws IOException {
    report(fixture("jqwik-passing"));
    List<ExpectedTest> withExtra = new java.util.ArrayList<>(plan());
    withExtra.add(ExpectedTest.property(CLS, "aPropertyTheReportDoesNotHave", 1000));

    VerdictReport r = classify(withExtra, 0);

    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("aPropertyTheReportDoesNotHave") && p.contains("did not run"));
  }

  @Test
  void aPropertyThatRanFewerTriesThanTheFixedCountIsUnverified() throws IOException {
    report(fixture("jqwik-fewer-tries"));

    VerdictReport r = classify(plan(), 0);

    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).hasSize(1).first().asString().contains(REVERSE).contains("500").contains("1000");
  }

  @Test
  void aPropertyThatRanMoreTriesThanTheFixedCountIsAlsoUnverified() throws IOException {
    report(fixture("jqwik-passing").replace("tries = 1000                  | # of calls to property", "tries = 2000                  | # of calls to property"));

    VerdictReport r = classify(plan(), 0);

    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("2000") && p.contains("1000"));
  }

  @Test
  void aPropertyThatDiscardedTriesIsUnverified() throws IOException {
    report(fixture("jqwik-discards"));

    VerdictReport r = classify(plan(), 0);

    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).hasSize(1).first().asString().contains(NEGATIVE).contains("816").contains("1000").contains("discard");
  }

  @Test
  void aDisabledPropertyIsSkippedAndNeverComplete() throws IOException {
    report(fixture("jqwik-skipped"));

    VerdictReport r = classify(plan(), 0);

    assertThat(r.problems()).isEmpty();
    assertThat(r.verdict()).isEqualTo(Verdict.INCOMPLETE);
    assertThat(r.skipped()).isEqualTo(1);
    assertThat(r.passed()).isEqualTo(2);
    assertThat(r.findings()).singleElement().satisfies(f -> {
      assertThat(f.kind()).isEqualTo(TestFinding.Kind.SKIPPED);
      assertThat(f.testName()).isEqualTo(REVERSE);
    });
  }

  @Test
  void aPassingPropertyWithoutAnyJqwikReportCannotBeConfirmedAndIsUnverified() throws IOException {
    String xml = fixture("jqwik-passing");
    int start = xml.indexOf("<testcase name=\"" + REVERSE);
    int out = xml.indexOf("<system-out>", start);
    int end = xml.indexOf("</system-out>", out) + "</system-out>".length();
    report(xml.substring(0, out) + xml.substring(end));

    VerdictReport r = classify(plan(), 0);

    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).hasSize(1).first().asString().contains(REVERSE).contains("no jqwik report");
  }

  @Test
  void twoJqwikSummariesInOnePropertyAreRefusedAsAmbiguous() throws IOException {
    String xml = fixture("jqwik-passing");
    String block = "tries = 1000                  | # of calls to property";
    String doubled = xml.replaceFirst("(?s)(<testcase name=\"" + REVERSE + ".*?)(\\]\\]></system-out>)", "$1\n                              |-----jqwik-----\n" + block + "\nchecks = 1000                 | x\nseed = 1                      | x\n\n$2");
    assertThat(doubled).isNotEqualTo(xml);
    report(doubled);

    VerdictReport r = classify(plan(), 0);

    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains(REVERSE) && p.contains("2 jqwik"));
  }

  @Test
  void aPropertyWhoseReportHasNoSeedIsUnverifiedBecauseItCannotBeReproduced() throws IOException {
    report(fixture("jqwik-passing").replaceFirst("seed = 20261229               \\| random seed to reproduce generated values\n", ""));

    VerdictReport r = classify(plan(), 0);

    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains("seed"));
  }

  @Test
  void aSummaryWhoseTriesOrChecksAreNotNumbersIsUnverifiedNotAnError() throws IOException {
    report(fixture("jqwik-passing").replaceFirst("tries = 1000 ", "tries = many "));
    VerdictReport tries = classify(plan(), 0);
    report(fixture("jqwik-passing").replaceFirst("checks = 1000 ", "checks = many "));
    VerdictReport checks = classify(plan(), 0);

    assertThat(tries.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(tries.problems()).anyMatch(p -> p.contains("no valid number of tries"));
    assertThat(checks.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(checks.problems()).anyMatch(p -> p.contains("no valid number of checks"));
  }

  @Test
  void aPropertyReportedWithAnInvocationIndexIsNotTheOnePlainTestThatWasPlanned() throws IOException {
    report(fixture("jqwik-passing").replace("name=\"" + REVERSE + "\"", "name=\"" + REVERSE + "[1]\""));

    VerdictReport r = classify(plan(), 0);

    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains(REVERSE) && p.contains("one plain test"));
  }

  @Test
  void theSameCaseReportedTwiceIsUnverifiedNotCounted() throws IOException {
    String xml = fixture("jqwik-passing");
    int start = xml.indexOf("<testcase name=\"" + REVERSE);
    int end = xml.indexOf("</testcase>", start) + "</testcase>".length();
    String copy = xml.substring(start, end);
    report(xml.replaceFirst("(?s)</testsuite>", copy + "</testsuite>").replace("tests=\"3\"", "tests=\"4\""));

    VerdictReport r = classify(plan(), 0);

    assertThat(r.verdict()).isEqualTo(Verdict.UNVERIFIED);
    assertThat(r.problems()).anyMatch(p -> p.contains(REVERSE) && p.contains("2 times"));
  }

  // ---- a seeded defect

  @Test
  void aFalsifiedPropertyIsIncorrectAndTheFindingCarriesTheSeedAndTheMinimisedCounterexample() throws IOException {
    report(fixture("jqwik-falsified"));

    VerdictReport r = classify(plan(), 1);

    assertThat(r.verdict()).isEqualTo(Verdict.INCORRECT);
    assertThat(r.problems()).as("stopping at the falsifying try is not a missing try").isEmpty();
    assertThat(r.incorrect()).isEqualTo(1);
    assertThat(r.passed()).isEqualTo(2);
    TestFinding f = r.findings().get(0);
    assertThat(f.kind()).isEqualTo(TestFinding.Kind.INCORRECT);
    assertThat(f.id()).isEqualTo(CLS + "#" + SUM);
    assertThat(f.seed()).isEqualTo("20261229");
    assertThat(f.counterexample()).isEqualTo("arg0: values=[1, 2147483647], from=0, to=2");
    assertThat(f.counterexample()).as("the shrunk sample, not the original").doesNotContain("382698478");
    assertThat(f.message()).as("the failure message is left as the framework wrote it").contains("Expecting code to raise a throwable");
  }

  @Test
  void aStubbedPropertyIsIncompleteAndCarriesNoCounterexample() throws IOException {
    report(
        fixture("jqwik-falsified")
            .replace("type=\"java.lang.AssertionError\"", "type=\"com.interviewlab.lab.support.NotImplementedYet\"")
            .replace("Expecting code to raise a throwable.", "not implemented yet"));

    VerdictReport r = classify(plan(), 1);

    assertThat(r.verdict()).isEqualTo(Verdict.INCOMPLETE);
    assertThat(r.findings().get(0).kind()).isEqualTo(TestFinding.Kind.INCOMPLETE);
    assertThat(r.findings().get(0).counterexample()).isEmpty();
    assertThat(r.findings().get(0).seed()).isEmpty();
  }

  @Test
  void aNonPropertyFailureNeverGetsASeedOrACounterexampleEvenIfItsOutputLooksLikeAJqwikReport() throws IOException {
    String lookAlike =
        "                              |-------------------jqwik-------------------\ntries = 5                     | x\nseed = 99                     | x\n\n"
            + "Shrunk Sample (3 steps)\n-----------------------\n  arg0: [1, 2]\n\n";
    Files.writeString(
        reports.resolve("TEST-p.ATest.xml"),
        stamped(
            "<testsuite name=\"p.ATest\" tests=\"1\"><properties/><testcase name=\"t\" classname=\"p.ATest\"><failure type=\"x\" message=\"nope\"/>"
                + "<system-out>" + lookAlike + "</system-out></testcase></testsuite>"));

    VerdictReport r = SurefireVerdicts.classify(
        new VerificationRequest(reports, MODE, RUN, SRC, "U", List.of(ExpectedTest.single("p.ATest", "t")), List.of(), OptionalInt.of(1)));

    assertThat(r.verdict()).isEqualTo(Verdict.INCORRECT);
    assertThat(r.findings().get(0).seed()).isEmpty();
    assertThat(r.findings().get(0).counterexample()).isEmpty();
  }

  @Test
  void theSevenArgumentFindingConstructorStillWorksForExistingCallers() {
    TestFinding f = new TestFinding(TestFinding.Kind.INCORRECT, "p.A", "t", "x", "m", "A.java:1", "B.java:2");

    assertThat(f.seed()).isEmpty();
    assertThat(f.counterexample()).isEmpty();
  }
}

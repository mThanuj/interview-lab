package com.interviewlab.lab.verify;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * The jqwik summary as the engine prints it into a test case's {@code system-out} (jqwik 1.10.2),
 * read from the real Surefire reports under {@code src/test/resources/surefire/jqwik-*.xml}. The
 * summary is the only evidence of how many tries a property ran, so the parser must find exactly the
 * block jqwik prints, ignore text that merely looks like it, and never guess.
 */
@Timeout(value = 20, unit = java.util.concurrent.TimeUnit.SECONDS)
class JqwikReportTest {

  private static final String SEPARATOR = "                              |-------------------jqwik-------------------\n";
  private static final String BLOCK =
      SEPARATOR
          + "tries = 1000                  | # of calls to property\n"
          + "checks = 1000                 | # of not rejected calls\n"
          + "generation = RANDOMIZED       | parameters are randomly generated\n"
          + "seed = 20261229               | random seed to reproduce generated values\n";

  /** The system-out of the first (or only) test case with the given name in a real fixture. */
  private static String systemOutOf(String fixture, String testName) throws IOException {
    String xml;
    try (InputStream in = JqwikReportTest.class.getResourceAsStream("/surefire/" + fixture + ".xml")) {
      xml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
    Matcher m =
        Pattern.compile("<testcase name=\"" + Pattern.quote(testName) + "\".*?<system-out><!\\[CDATA\\[(.*?)\\]\\]></system-out>", Pattern.DOTALL)
            .matcher(xml);
    assertThat(m.find()).as("fixture %s has output for %s", fixture, testName).isTrue();
    return m.group(1);
  }

  @Test
  void aRealPassingReportGivesTriesChecksAndSeed() throws IOException {
    JqwikReport r = JqwikReport.parse(systemOutOf("jqwik-passing", "reversingTwiceRestoresTheArrayAndNeverTouchesTheInput"));

    assertThat(r.blocks()).isEqualTo(1);
    assertThat(r.tries()).isEqualTo(1000);
    assertThat(r.checks()).isEqualTo(1000);
    assertThat(r.seed()).isEqualTo("20261229");
    assertThat(r.counterexample()).as("a passing property has no counterexample").isEmpty();
  }

  @Test
  void aRealDiscardingPropertyReportsFewerChecksThanTries() throws IOException {
    JqwikReport r = JqwikReport.parse(systemOutOf("jqwik-discards", "indexOfFirstNegativeIsTheFirstNegativeAndNothingBeforeItIsNegative"));

    assertThat(r.tries()).isEqualTo(1000);
    assertThat(r.checks()).isEqualTo(816);
  }

  @Test
  void aRealFalsifiedReportGivesTheShrunkCounterexampleNotTheOriginal() throws IOException {
    JqwikReport r = JqwikReport.parse(systemOutOf("jqwik-falsified", "sumRangeAgreesWithABigIntegerOracleOnRandomRanges"));

    assertThat(r.tries()).as("stopped at the falsifying try").isEqualTo(4);
    assertThat(r.seed()).isEqualTo("20261229");
    assertThat(r.counterexample()).isEqualTo("arg0: values=[1, 2147483647], from=0, to=2");
    assertThat(r.shrinkingSteps()).isEqualTo(25);
  }

  @Test
  void aSampleThatWrapsOntoTheNextLineIsJoinedIntoOne() {
    String text = BLOCK + "\nShrunk Sample (7 steps)\n------------------------\n  arg0:\n    values=[1, 2], from=0, to=2\n  arg1: 5\n\nOriginal Sample\n---------------\n  arg0:\n    values=[9]\n";

    assertThat(JqwikReport.parse(text).counterexample()).isEqualTo("arg0: values=[1, 2], from=0, to=2 arg1: 5");
  }

  @Test
  void anUnshrunkSampleIsUsedWhenThereIsNoShrunkOne() {
    String text = BLOCK + "\nSample\n------\n  arg0: [1]\n\n";

    JqwikReport r = JqwikReport.parse(text);

    assertThat(r.counterexample()).isEqualTo("arg0: [1]");
    assertThat(r.shrinkingSteps()).isZero();
  }

  @Test
  void aSampleSectionThatComesBeforeAnyReportBlockIsNotACounterexample() {
    String text = "Sample\n------\n  arg0: [1]\n\n" + BLOCK;

    assertThat(JqwikReport.parse(text).counterexample()).isEmpty();
  }

  @Test
  void aSampleHeadingWithoutItsUnderlineIsNotASample() {
    String text = BLOCK + "\nSample\n  arg0: [1]\n\n";

    assertThat(JqwikReport.parse(text).counterexample()).isEmpty();
  }

  @Test
  void anUnderlineThatIsNotDashesIsNotASample() {
    String text = BLOCK + "\nSample\nxxxxxx\n  arg0: [1]\n\n";

    assertThat(JqwikReport.parse(text).counterexample()).isEmpty();
  }

  @Test
  void anEngineLineBeforeTheReportOnTheSameLineIsHarmless() {
    String text = "some start-up notice.timestamp = 2026-12-29T18:20:19.853828, [exercise, full] T:p = \n" + BLOCK;

    assertThat(JqwikReport.parse(text).tries()).isEqualTo(1000);
  }

  // ---- what must not be believed

  @Test
  void noReportAtAllIsZeroBlocks() {
    JqwikReport r = JqwikReport.parse("timestamp = now\nsome output\n");

    assertThat(r.blocks()).isZero();
    assertThat(r.tries()).isNull();
    assertThat(JqwikReport.parse("").blocks()).isZero();
  }

  @Test
  void aLineThatOnlyLooksLikeASummaryOutsideTheBlockIsIgnored() {
    String text = "tries = 5\nchecks = 5\nseed = 1\n" + BLOCK + "tries = 7\n";

    JqwikReport r = JqwikReport.parse(text);

    assertThat(r.blocks()).isEqualTo(1);
    assertThat(r.tries()).as("only the lines under the jqwik separator count").isEqualTo(1000);
    assertThat(r.seed()).isEqualTo("20261229");
  }

  @Test
  void twoCompleteBlocksAreReportedAsTwoSoTheCallerCanRefuseThem() {
    JqwikReport r = JqwikReport.parse(BLOCK + "\n" + BLOCK.replace("1000", "10"));

    assertThat(r.blocks()).isEqualTo(2);
    assertThat(r.tries()).as("the values are the first block's, never a mixture").isEqualTo(1000);
  }

  @Test
  void onlyABarLedDashedLineWithJqwikInItIsASeparator() {
    for (String notASeparator :
        new String[] {
          "-------------------jqwik-------------------",
          "|jqwik|",
          "|-------------------jqwik",
          "|-------------------jqwik---x---",
          "|---x---jqwik-------------------",
          "|----jqwik",
          "jqwik",
          ""
        }) {
      String text = notASeparator + "\ntries = 1000                  | # of calls to property\n";
      assertThat(JqwikReport.parse(text).blocks()).as(notASeparator).isZero();
    }
    assertThat(JqwikReport.parse("|-jqwik-\ntries = 1000 | x\n").blocks()).as("the shortest well-formed separator").isEqualTo(1);
  }

  @Test
  void aTriesValueThatIsNotAReasonableNumberIsNull() {
    for (String bad : new String[] {"tries = 99999999999", "tries = -3", "tries = many", "tries =", "tries = 12x", "tries = 1 000"}) {
      String text = BLOCK.replace("tries = 1000", bad);
      assertThat(JqwikReport.parse(text).tries()).as(bad).isNull();
    }
  }

  @Test
  void aKeyThatAppearsTwiceInTheBlockIsNotBelieved() {
    String text = BLOCK + "tries = 10                    | # of calls to property\n";

    assertThat(JqwikReport.parse(text).tries()).isNull();
  }

  @Test
  void aSeparatorWithNothingUnderItIsABlockWithNoValues() {
    JqwikReport r = JqwikReport.parse(SEPARATOR + "\nand then other text\n");

    assertThat(r.blocks()).isEqualTo(1);
    assertThat(r.tries()).isNull();
    assertThat(r.checks()).isNull();
    assertThat(r.seed()).isEmpty();
  }

  @Test
  void aHugeCounterexampleAndSeedAreBounded() {
    String huge = "x".repeat(100_000);
    String text = BLOCK.replace("20261229", huge) + "\nShrunk Sample (1 steps)\n------------------------\n  arg0: " + huge + "\n\n";

    JqwikReport r = JqwikReport.parse(text);

    assertThat(r.counterexample()).hasSizeLessThanOrEqualTo(JqwikReport.MAX_COUNTEREXAMPLE_CHARS + 10).endsWith("[cut]");
    assertThat(r.seed()).hasSizeLessThanOrEqualTo(JqwikReport.MAX_SEED_CHARS + 10).endsWith("[cut]");
  }

  @Test
  void aVeryLargeOutputIsScannedInBoundedTime() {
    String text = "noise\n".repeat(2_000_000) + BLOCK;

    assertThat(JqwikReport.parse(text).tries()).isEqualTo(1000);
  }
}

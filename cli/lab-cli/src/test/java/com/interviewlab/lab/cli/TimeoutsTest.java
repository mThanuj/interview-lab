package com.interviewlab.lab.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.interviewlab.lab.progress.Profile;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Independent Review 005, F-020: the time budget of a verification, per tier, with a scale for a
 * slower machine and explicit overrides, and no way to configure a nonsensical one.
 */
class TimeoutsTest {

  private static Timeouts of(Profile tier, String... keyValues) {
    Map<String, String> env = new java.util.HashMap<>();
    for (int i = 0; i < keyValues.length; i += 2) {
      env.put(keyValues[i], keyValues[i + 1]);
    }
    return Timeouts.forTier(tier, env);
  }

  // ---- defaults

  @Test
  void everyTierHasAPositiveBudgetThatNestsFromTestToRunToProcess() {
    for (Profile tier : Profile.values()) {
      Timeouts t = of(tier);
      assertThat(t.test()).isPositive();
      assertThat(t.run()).isGreaterThan(t.test());
      assertThat(t.process()).isGreaterThan(t.run());
      assertThat(t.grace()).isPositive();
    }
  }

  @Test
  void aTierWithLargerInputsGetsMoreTime() {
    assertThat(of(Profile.FULL).test()).isGreaterThan(of(Profile.QUICK).test());
    assertThat(of(Profile.STRESS).test()).isGreaterThan(of(Profile.FULL).test());
    assertThat(of(Profile.FULL).run()).isGreaterThan(of(Profile.QUICK).run());
    assertThat(of(Profile.STRESS).run()).isGreaterThan(of(Profile.FULL).run());
  }

  @Test
  void theDefaultsAreFarAboveWhatTheProvidedTestsNeed() {
    // The slowest provided test class takes under a second on a modest machine (measured in Review 005).
    assertThat(of(Profile.QUICK).test()).isGreaterThanOrEqualTo(Duration.ofSeconds(5));
    assertThat(of(Profile.QUICK).run()).isGreaterThanOrEqualTo(Duration.ofSeconds(60));
  }

  @Test
  void blankAndMissingVariablesMeanTheDefault() {
    assertThat(of(Profile.FULL, "LAB_TIMEOUT_SCALE", "  ", "LAB_TEST_TIMEOUT_SECONDS", "")).isEqualTo(of(Profile.FULL));
  }

  // ---- scale

  @Test
  void theScaleMultipliesTheDefaults() {
    Timeouts base = of(Profile.FULL);
    Timeouts doubled = of(Profile.FULL, "LAB_TIMEOUT_SCALE", "2");
    assertThat(doubled.test()).isEqualTo(base.test().multipliedBy(2));
    assertThat(doubled.run()).isEqualTo(base.run().multipliedBy(2));
    assertThat(doubled.process()).isGreaterThan(base.process());
    // The allowance for Maven itself is a default too, so it scales with the rest (600 s becomes 1200 s).
    assertThat(doubled.process()).isEqualTo(doubled.run().plusSeconds(1200));
  }

  @Test
  void aFractionalScaleShrinksButNeverBelowOneSecond() {
    Timeouts tiny = of(Profile.QUICK, "LAB_TIMEOUT_SCALE", "0.0001");
    assertThat(tiny.test()).isEqualTo(Duration.ofSeconds(1));
    assertThat(tiny.run()).isGreaterThanOrEqualTo(tiny.test());
    assertThat(of(Profile.FULL, "LAB_TIMEOUT_SCALE", "0.5").test()).isEqualTo(of(Profile.FULL).test().dividedBy(2));
  }

  @Test
  void theScaleBoundariesAreEnforced() {
    assertThat(of(Profile.QUICK, "LAB_TIMEOUT_SCALE", "100").test()).isEqualTo(of(Profile.QUICK).test().multipliedBy(100));
    for (String bad : new String[] {"0", "-1", "abc", "NaN", "Infinity", "-Infinity", "100.01", "1e3", "2x", "0x10"}) {
      assertThatThrownBy(() -> of(Profile.QUICK, "LAB_TIMEOUT_SCALE", bad))
          .as("scale " + bad)
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("LAB_TIMEOUT_SCALE");
    }
  }

  // ---- explicit overrides

  @Test
  void anExplicitTestTimeoutIsAbsoluteAndNotScaled() {
    Timeouts t = of(Profile.QUICK, "LAB_TEST_TIMEOUT_SECONDS", "7", "LAB_TIMEOUT_SCALE", "3");
    assertThat(t.test()).isEqualTo(Duration.ofSeconds(7));
    assertThat(t.run()).isEqualTo(of(Profile.QUICK, "LAB_TIMEOUT_SCALE", "3").run());
  }

  @Test
  void anExplicitRunTimeoutMovesTheProcessLimitWithIt() {
    Timeouts base = of(Profile.QUICK);
    Timeouts t = of(Profile.QUICK, "LAB_RUN_TIMEOUT_SECONDS", "900");
    assertThat(t.run()).isEqualTo(Duration.ofSeconds(900));
    assertThat(t.process().minus(t.run())).isEqualTo(base.process().minus(base.run()));
  }

  @Test
  void secondsAreWholeNumbersWithinOneAndADay() {
    assertThat(of(Profile.STRESS, "LAB_TEST_TIMEOUT_SECONDS", "1", "LAB_RUN_TIMEOUT_SECONDS", "86400").test()).isEqualTo(Duration.ofSeconds(1));
    assertThat(of(Profile.STRESS, "LAB_RUN_TIMEOUT_SECONDS", " 90 ").run()).isEqualTo(Duration.ofSeconds(90));
    for (String bad : new String[] {"0", "-5", "1.5", "5s", "+5", "abc", "86401", "99999999999999999999", "0x10", "1_000"}) {
      assertThatThrownBy(() -> of(Profile.QUICK, "LAB_TEST_TIMEOUT_SECONDS", bad))
          .as("test timeout " + bad)
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("LAB_TEST_TIMEOUT_SECONDS");
      assertThatThrownBy(() -> of(Profile.QUICK, "LAB_RUN_TIMEOUT_SECONDS", bad))
          .as("run timeout " + bad)
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("LAB_RUN_TIMEOUT_SECONDS");
    }
  }

  @Test
  void aSingleTestMayNotBeAllowedLongerThanTheWholeRun() {
    assertThatThrownBy(() -> of(Profile.QUICK, "LAB_TEST_TIMEOUT_SECONDS", "500", "LAB_RUN_TIMEOUT_SECONDS", "100"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("longer than the whole run");
    // equal is allowed: the boundary
    Timeouts t = of(Profile.QUICK, "LAB_TEST_TIMEOUT_SECONDS", "100", "LAB_RUN_TIMEOUT_SECONDS", "100");
    assertThat(t.test()).isEqualTo(t.run());
  }

  // ---- how the budget reaches Maven

  @Test
  void theBudgetIsPassedToJUnitAndSurefireAsPlainProperties() {
    Timeouts t = of(Profile.FULL, "LAB_TEST_TIMEOUT_SECONDS", "12", "LAB_RUN_TIMEOUT_SECONDS", "345");
    assertThat(t.mavenArguments())
        .contains(
            "-Djunit.jupiter.execution.timeout.default=12s",
            "-Djunit.jupiter.execution.timeout.thread.mode.default=SEPARATE_THREAD",
            "-Dsurefire.timeout=345",
            "-Dsurefire.exitTimeout=" + t.grace().toSeconds());
    assertThat(t.mavenArguments()).allSatisfy(a -> assertThat(a).doesNotContain(" "));
  }

  @Test
  void aDescriptionNamesTheLimitsForTheLearner() {
    String text = of(Profile.QUICK, "LAB_TEST_TIMEOUT_SECONDS", "9", "LAB_RUN_TIMEOUT_SECONDS", "99").describe();
    assertThat(text).contains("9 s").contains("99 s").contains("LAB_TIMEOUT_SCALE");
  }
}

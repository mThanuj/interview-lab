package com.interviewlab.lab.cli;

import com.interviewlab.lab.progress.Profile;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The time budget of one verification (Independent Review 005, F-020), in three nested layers so
 * that whatever a learner's code does, the check ends:
 *
 * <ol>
 *   <li>{@link #test()}: JUnit stops a single test after this long, in a separate thread, so a loop
 *       that ignores interrupts is abandoned and the remaining tests still run.
 *   <li>{@link #run()}: Surefire kills the test JVM after this long (a deadlock or a blocked thread
 *       that even JUnit cannot get past).
 *   <li>{@link #process()}: the CLI stops the whole Maven process tree after this long: {@link
 *       #run()} plus an allowance for Maven itself to start and compile.
 * </ol>
 *
 * The defaults are generous by design: the provided tests of a whole class take well under a
 * second, so the limits catch non-termination, not slow machines. A slow machine raises every
 * default with {@code LAB_TIMEOUT_SCALE}; {@code LAB_TEST_TIMEOUT_SECONDS} and {@code
 * LAB_RUN_TIMEOUT_SECONDS} set the two budgets exactly (they are not scaled).
 *
 * @param test the limit of one test
 * @param run the limit of the test JVM
 * @param process the limit of the whole Maven process tree
 * @param grace how long a process is given to exit after being asked to, before it is killed
 */
public record Timeouts(Duration test, Duration run, Duration process, Duration grace) {

  static final String SCALE = "LAB_TIMEOUT_SCALE";
  static final String TEST_SECONDS = "LAB_TEST_TIMEOUT_SECONDS";
  static final String RUN_SECONDS = "LAB_RUN_TIMEOUT_SECONDS";

  static final double MAX_SCALE = 100;
  static final int MAX_SECONDS = 86_400;
  /** Maven's own start-up and compilation are not part of the test JVM's budget. */
  private static final int BUILD_ALLOWANCE_SECONDS = 600;
  private static final int GRACE_SECONDS = 30;

  private static final Pattern SCALE_FORMAT = Pattern.compile("\\d+(?:\\.\\d+)?");
  private static final Pattern SECONDS_FORMAT = Pattern.compile("[1-9]\\d{0,5}");

  public Timeouts {
    if (test.isNegative() || test.isZero() || run.compareTo(test) < 0 || process.compareTo(run) <= 0 || grace.isNegative() || grace.isZero()) {
      throw new IllegalArgumentException("timeouts must be positive and nest: test, then run, then process");
    }
  }

  /** The budget for one tier, from the defaults and the {@code LAB_*} variables in {@code env}. */
  public static Timeouts forTier(Profile tier, Map<String, String> env) {
    int testDefault = switch (tier) {
      case QUICK -> 10;
      case FULL -> 20;
      case STRESS -> 60;
    };
    int runDefault = switch (tier) {
      case QUICK -> 120;
      case FULL -> 300;
      case STRESS -> 600;
    };
    double scale = scale(env.get(SCALE));
    long test = seconds(env.get(TEST_SECONDS), TEST_SECONDS).orElse(scaled(testDefault, scale));
    long run = seconds(env.get(RUN_SECONDS), RUN_SECONDS).orElse(scaled(runDefault, scale));
    if (test > run) {
      throw new IllegalArgumentException(
          "a single test cannot be allowed longer than the whole run (" + test + " s test, " + run + " s run);"
              + " set " + RUN_SECONDS + " as well, or lower " + TEST_SECONDS);
    }
    return new Timeouts(
        Duration.ofSeconds(test),
        Duration.ofSeconds(run),
        Duration.ofSeconds(run + scaled(BUILD_ALLOWANCE_SECONDS, scale)),
        Duration.ofSeconds(GRACE_SECONDS));
  }

  private static long scaled(int seconds, double scale) {
    return Math.max(1, Math.round(seconds * scale));
  }

  private static double scale(String raw) {
    if (raw == null || raw.isBlank()) {
      return 1;
    }
    String text = raw.strip();
    if (!SCALE_FORMAT.matcher(text).matches()) {
      throw new IllegalArgumentException(SCALE + " must be a positive number such as 2 or 0.5, got: " + abbreviate(raw));
    }
    double value = Double.parseDouble(text);
    if (value <= 0 || value > MAX_SCALE) {
      throw new IllegalArgumentException(SCALE + " must be above 0 and at most " + (int) MAX_SCALE + ", got: " + abbreviate(raw));
    }
    return value;
  }

  private static java.util.OptionalLong seconds(String raw, String name) {
    if (raw == null || raw.isBlank()) {
      return java.util.OptionalLong.empty();
    }
    String text = raw.strip();
    if (!SECONDS_FORMAT.matcher(text).matches() || Long.parseLong(text) > MAX_SECONDS) {
      throw new IllegalArgumentException(name + " must be a whole number of seconds from 1 to " + MAX_SECONDS + ", got: " + abbreviate(raw));
    }
    return java.util.OptionalLong.of(Long.parseLong(text));
  }

  private static String abbreviate(String raw) {
    String text = raw.strip().replaceAll("\\p{Cntrl}", "?");
    return text.length() > 40 ? text.substring(0, 40) + "..." : text;
  }

  /** The Maven properties that carry the test and fork limits down to JUnit and Surefire. */
  public List<String> mavenArguments() {
    return List.of(
        "-Djunit.jupiter.execution.timeout.default=" + test.toSeconds() + "s",
        "-Djunit.jupiter.execution.timeout.thread.mode.default=SEPARATE_THREAD",
        "-Dsurefire.timeout=" + run.toSeconds(),
        "-Dsurefire.exitTimeout=" + grace.toSeconds());
  }

  /** One line for the learner: the limits in force and how to change them. */
  public String describe() {
    return "time limits: " + test.toSeconds() + " s per test, " + run.toSeconds() + " s for all tests (set " + SCALE
        + " to give a slower machine more time)";
  }
}

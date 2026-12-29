package com.interviewlab.lab.verify;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One test that did not pass in a verification, with what a learner needs to find out why
 * (Independent Review 004, F-019): which test, how it did not pass, the message, the expected and
 * actual values when the message carries them, and where in the test and in the code under test
 * the failure was raised. Everything is bounded, so a hostile or huge failure cannot flood the
 * terminal; the complete text stays in the Surefire report and the Maven log.
 *
 * @param kind {@link Kind#INCOMPLETE} for a stubbed method ({@code NotImplementedYet}), {@link
 *     Kind#INCORRECT} for any other failure, {@link Kind#SKIPPED} for a test that did not run
 * @param className the test class, as in the report
 * @param testName the case name, with its invocation index for a repeated or parameterized test
 * @param exceptionType the failure's exception type, or empty
 * @param message the failure message or skip reason, cut to {@value #MAX_MESSAGE_LINES} lines and
 *     {@value #MAX_MESSAGE_CHARS} characters, or empty
 * @param testLocation {@code File.java:line} of the test frame, or empty
 * @param codeLocation {@code File.java:line} of the first frame in the code under test, or empty
 * @param seed for a falsified jqwik property, the seed that reproduces the failing run, else empty
 * @param counterexample for a falsified jqwik property, the minimised falsifying input on one line
 *     (cut at {@value JqwikReport#MAX_COUNTEREXAMPLE_CHARS} characters), else empty. A stubbed
 *     ({@link Kind#INCOMPLETE}) property carries none: its "counterexample" would be any input
 */
public record TestFinding(
    Kind kind,
    String className,
    String testName,
    String exceptionType,
    String message,
    String testLocation,
    String codeLocation,
    String seed,
    String counterexample) {

  public enum Kind {
    INCOMPLETE,
    INCORRECT,
    SKIPPED,
    /** JUnit stopped the test for exceeding its time limit: neither a pass nor proof of a wrong answer. */
    TIMEOUT
  }

  public static final int MAX_MESSAGE_LINES = 8;
  public static final int MAX_MESSAGE_CHARS = 600;
  static final int MAX_VALUE_CHARS = 200;
  private static final String CUT = "[cut]";

  private static final Pattern EXPECTED_ACTUAL =
      Pattern.compile("expected:\\s*(.{0,400}?)\\s*but was:\\s*(.{0,400})", Pattern.DOTALL);

  /** A finding that is not a falsified property: no seed and no counterexample. */
  public TestFinding(
      Kind kind,
      String className,
      String testName,
      String exceptionType,
      String message,
      String testLocation,
      String codeLocation) {
    this(kind, className, testName, exceptionType, message, testLocation, codeLocation, "", "");
  }

  public TestFinding {
    if (kind == null || className == null || testName == null) {
      throw new IllegalArgumentException("a finding needs a kind, a class, and a test name");
    }
    exceptionType = exceptionType == null ? "" : exceptionType;
    testLocation = testLocation == null ? "" : testLocation;
    codeLocation = codeLocation == null ? "" : codeLocation;
    message = bound(message);
    seed = seed == null ? "" : seed;
    counterexample = counterexample == null ? "" : counterexample;
  }

  /** The same finding with the seed and minimised counterexample of a falsified property. */
  TestFinding withProperty(String seed, String counterexample) {
    return new TestFinding(kind, className, testName, exceptionType, message, testLocation, codeLocation, seed, counterexample);
  }

  /** {@code class#test}, the identifier used elsewhere for a test. */
  public String id() {
    return className + "#" + testName;
  }

  /** The expected value, when the message has the form {@code expected: X but was: Y}. */
  public Optional<String> expected() {
    return group(1);
  }

  /** The actual value, when the message has the form {@code expected: X but was: Y}. */
  public Optional<String> actual() {
    return group(2);
  }

  private Optional<String> group(int index) {
    Matcher m = EXPECTED_ACTUAL.matcher(message);
    if (!m.find()) {
      return Optional.empty();
    }
    String value = m.group(index).strip();
    if (value.length() > 1 && value.startsWith("<") && value.endsWith(">")) {
      value = value.substring(1, value.length() - 1);
    }
    // The actual value runs to the end of the message; keep its first line only.
    int newline = value.indexOf('\n');
    if (newline >= 0) {
      value = value.substring(0, newline).strip();
    }
    if (value.length() > MAX_VALUE_CHARS) {
      value = value.substring(0, MAX_VALUE_CHARS) + CUT;
    }
    return value.isEmpty() ? Optional.empty() : Optional.of(value);
  }

  /** The message with surrounding blank space removed, cut to its line and character bounds. */
  static String bound(String raw) {
    if (raw == null) {
      return "";
    }
    String text = raw.strip();
    boolean cut = false;
    int lines = 0;
    int end = 0;
    while (end < text.length() && lines < MAX_MESSAGE_LINES) {
      int next = text.indexOf('\n', end);
      if (next < 0) {
        end = text.length();
        break;
      }
      end = next + 1;
      lines++;
    }
    if (end < text.length()) {
      text = text.substring(0, end).stripTrailing();
      cut = true;
    }
    if (text.length() > MAX_MESSAGE_CHARS) {
      text = text.substring(0, MAX_MESSAGE_CHARS);
      cut = true;
    }
    return cut ? text + " " + CUT : text;
  }
}

package com.interviewlab.lab.verify;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What jqwik 1.10.2 prints into a test case's {@code system-out} for one property (ADR-0014). The
 * engine writes a summary block under a separator line:
 *
 * <pre>
 *                               |-------------------jqwik-------------------
 * tries = 1000                  | # of calls to property
 * checks = 1000                 | # of not rejected calls
 * generation = RANDOMIZED       | parameters are randomly generated
 * seed = 20261229               | random seed to reproduce generated values
 * </pre>
 *
 * and, for a falsified property, a {@code Shrunk Sample (n steps)} section (or {@code Sample} when
 * nothing was shrunk) holding the minimised counterexample. The shapes were captured from real
 * Surefire output ({@code src/test/resources/surefire/jqwik-*.xml}).
 *
 * <p>The parser believes only the lines directly under a separator, so text elsewhere that merely
 * looks like a summary line (a test printing {@code tries = 5}) is ignored; a key repeated inside
 * the block, or a value that is not a plain number of at most nine digits, yields no value rather
 * than a guess; and several blocks are counted so the caller can refuse them. Work is linear in the
 * size of the output, and everything kept is bounded.
 *
 * @param blocks how many summary blocks the output holds (the caller requires exactly one)
 * @param tries {@code # of calls to property}, or null if absent, repeated, or not a valid number
 * @param checks {@code # of not rejected calls}, or null likewise
 * @param seed the seed, or empty if absent or repeated (cut at {@value #MAX_SEED_CHARS} characters)
 * @param counterexample the minimised (else the only) falsifying sample on one line, cut at {@value
 *     #MAX_COUNTEREXAMPLE_CHARS} characters, or empty
 * @param shrinkingSteps the number of shrinking steps jqwik reports, or 0
 */
record JqwikReport(int blocks, Integer tries, Integer checks, String seed, String counterexample, int shrinkingSteps) {

  static final int MAX_SEED_CHARS = 64;
  static final int MAX_COUNTEREXAMPLE_CHARS = 600;
  private static final int MAX_DIGITS = 9;
  private static final String CUT = " [cut]";

  static JqwikReport parse(String text) {
    List<String> lines = text.lines().toList();
    int blocks = 0;
    Map<String, String> values = new HashMap<>();
    Set<String> repeated = new HashSet<>();
    String counterexample = "";
    int steps = 0;
    for (int i = 0; i < lines.size(); i++) {
      String line = lines.get(i).strip();
      if (isSeparator(line)) {
        blocks++;
        if (blocks == 1) {
          readBlock(lines, i + 1, values, repeated);
        }
      } else if (blocks > 0 && counterexample.isEmpty() && isSampleHeading(line) && underlined(lines, i + 1)) {
        counterexample = readSample(lines, i + 2);
        steps = stepsOf(line);
      }
    }
    return new JqwikReport(
        blocks,
        number(values, repeated, "tries"),
        number(values, repeated, "checks"),
        repeated.contains("seed") ? "" : cut(values.getOrDefault("seed", ""), MAX_SEED_CHARS),
        counterexample,
        steps);
  }

  /** {@code |-----jqwik-----}: a bar, dashes, the word jqwik, dashes. */
  private static boolean isSeparator(String line) {
    if (line.isEmpty() || line.charAt(0) != '|') {
      return false;
    }
    int word = line.indexOf("jqwik");
    return allDashes(line, 1, word) && allDashes(line, word + 5, line.length());
  }

  private static boolean allDashes(String s, int from, int to) {
    if (from >= to) {
      return false;
    }
    for (int i = from; i < to; i++) {
      if (s.charAt(i) != '-') {
        return false;
      }
    }
    return true;
  }

  /** The {@code key = value  | description} lines directly under the separator. */
  private static void readBlock(List<String> lines, int from, Map<String, String> values, Set<String> repeated) {
    for (int i = from; i < lines.size(); i++) {
      String line = lines.get(i);
      int bar = line.indexOf('|');
      if (bar < 0) {
        return;
      }
      String entry = line.substring(0, bar);
      int equals = entry.indexOf('=');
      if (equals <= 0) {
        return;
      }
      String key = entry.substring(0, equals).strip();
      String value = entry.substring(equals + 1).strip();
      if (key.isEmpty() || values.putIfAbsent(key, value) != null) {
        repeated.add(key);
      }
    }
  }

  private static Integer number(Map<String, String> values, Set<String> repeated, String key) {
    String value = values.get(key);
    if (value == null || repeated.contains(key) || value.isEmpty() || value.length() > MAX_DIGITS) {
      return null;
    }
    for (int i = 0; i < value.length(); i++) {
      if (value.charAt(i) < '0' || value.charAt(i) > '9') {
        return null;
      }
    }
    return Integer.parseInt(value);
  }

  private static boolean isSampleHeading(String line) {
    return line.equals("Sample") || (line.startsWith("Shrunk Sample (") && line.endsWith(" steps)"));
  }

  private static boolean underlined(List<String> lines, int index) {
    if (index >= lines.size()) {
      return false;
    }
    String next = lines.get(index).strip();
    return next.length() >= 3 && allDashes(next, 0, next.length());
  }

  private static int stepsOf(String heading) {
    if (!heading.startsWith("Shrunk Sample (")) {
      return 0;
    }
    String digits = heading.substring("Shrunk Sample (".length(), heading.length() - " steps)".length());
    return digits.length() <= MAX_DIGITS && digits.chars().allMatch(Character::isDigit) && !digits.isEmpty()
        ? Integer.parseInt(digits)
        : 0;
  }

  /** The lines of a sample up to the blank line that ends it, stripped and joined by single spaces. */
  private static String readSample(List<String> lines, int from) {
    StringBuilder out = new StringBuilder();
    for (int i = from; i < lines.size(); i++) {
      String line = lines.get(i).strip();
      if (line.isEmpty()) {
        break;
      }
      if (out.length() > 0) {
        out.append(' ');
      }
      out.append(line);
      if (out.length() > MAX_COUNTEREXAMPLE_CHARS) {
        break;
      }
    }
    return cut(out.toString(), MAX_COUNTEREXAMPLE_CHARS);
  }

  private static String cut(String text, int max) {
    return text.length() > max ? text.substring(0, max) + CUT : text;
  }
}

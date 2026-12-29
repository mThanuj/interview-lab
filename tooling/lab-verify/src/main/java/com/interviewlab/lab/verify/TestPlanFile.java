package com.interviewlab.lab.verify;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The plain-text form of a list of {@link ExpectedTest}s, so a shell script can pass the plan that
 * the tooling derived from the test sources to {@link ReportCheck}. One test per line, tab
 * separated: {@code className, method, KIND, repetitions}. Blank lines and lines starting with
 * {@code #} are ignored. A duplicated test is an error, so a plan cannot hide a missing test behind
 * a repeated line.
 */
public final class TestPlanFile {

  private TestPlanFile() {}

  public static String format(List<ExpectedTest> tests) {
    StringBuilder out = new StringBuilder("# className<TAB>method<TAB>KIND<TAB>repetitions\n");
    for (ExpectedTest t : tests) {
      out.append(t.className()).append('\t').append(t.method()).append('\t').append(t.kind()).append('\t')
          .append(t.invocations()).append('\n');
    }
    return out.toString();
  }

  public static void write(Path file, List<ExpectedTest> tests) throws IOException {
    Files.writeString(file, format(tests), StandardCharsets.UTF_8);
  }

  public static List<ExpectedTest> read(Path file) throws IOException {
    return parse(Files.readString(file, StandardCharsets.UTF_8), file.toString());
  }

  public static List<ExpectedTest> parse(String text, String origin) throws IOException {
    List<ExpectedTest> tests = new ArrayList<>();
    Set<String> seen = new LinkedHashSet<>();
    int lineNo = 0;
    for (String line : text.split("\n", -1)) {
      lineNo++;
      if (line.isBlank() || line.startsWith("#")) {
        continue;
      }
      String[] parts = line.split("\t", -1);
      if (parts.length != 4) {
        throw new IOException(origin + ":" + lineNo + ": expected 4 tab-separated fields, found " + parts.length);
      }
      try {
        ExpectedTest test =
            new ExpectedTest(parts[0], parts[1], ExpectedTest.Kind.valueOf(parts[2]), Integer.parseInt(parts[3]));
        if (!seen.add(test.id())) {
          throw new IOException(origin + ":" + lineNo + ": duplicate test " + test.id());
        }
        tests.add(test);
      } catch (IllegalArgumentException e) {
        throw new IOException(origin + ":" + lineNo + ": " + e.getMessage(), e);
      }
    }
    return List.copyOf(tests);
  }
}

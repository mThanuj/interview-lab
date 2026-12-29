package com.interviewlab.lab.cli;

import com.interviewlab.lab.verify.Termination;
import com.interviewlab.lab.verify.TestFinding;
import com.interviewlab.lab.verify.TestFinding.Kind;
import com.interviewlab.lab.verify.Verdict;
import com.interviewlab.lab.verify.VerdictReport;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * What a learner is told about a verification that is not COMPLETE (Independent Review 004, F-019):
 * which tests did not pass and why, in three clearly separate categories (not implemented yet,
 * incorrect, skipped), or, when the run could not be trusted, why and what the build said. All of it
 * is bounded: at most {@value #MAX_SHOWN} tests are listed, each with a bounded message, and at most
 * {@value #MAX_BUILD_LINES} build-log lines are quoted, each cut. The complete text stays in the
 * Surefire reports and the Maven log, which are always named. A solution is never shown or implied.
 */
final class Diagnostics {

  static final int MAX_SHOWN = 10;
  static final int MAX_PROBLEMS = 10;
  static final int MAX_BUILD_LINES = 8;
  static final int MAX_LINE_CHARS = 300;
  /** The log is read only this far, so a runaway log costs a bounded amount of work. */
  static final int MAX_LOG_LINES = 20_000;

  private Diagnostics() {}

  static void print(
      PrintStream out, Path repoRoot, String unitId, VerdictReport report, Path log, Path reportsDir, boolean recorded, Timeouts timeouts) {
    print(out, repoRoot, unitId, report, log, reportsDir, recorded, timeouts, false);
  }

  /**
   * As above. With {@code assessment} true (strict assessment mode) no hint is offered, because none
   * can be shown, and the "not recorded" line speaks of the assessment, not of progress as a whole.
   */
  static void print(
      PrintStream out,
      Path repoRoot,
      String unitId,
      VerdictReport report,
      Path log,
      Path reportsDir,
      boolean recorded,
      Timeouts timeouts,
      boolean assessment) {
    if (report.verdict() == Verdict.UNVERIFIED) {
      printUnverified(out, report, log);
      boolean ranOutOfTime = report.timedOut() > 0 || report.termination().kind() == Termination.Kind.TIMED_OUT;
      if (report.timedOut() > 0 || !report.termination().normal()) {
        printFindings(out, report);
      }
      if (ranOutOfTime) {
        out.println("look for a loop that never ends, a recursion without a base case, or code that waits for something that never happens;");
        out.println("`lab test " + unitId + "` is the quick check, and the failing test above shows where to look.");
        if (timeouts != null) {
          out.println(timeouts.describe());
        }
      }
    } else if (report.verdict() != Verdict.COMPLETE) {
      printFindings(out, report);
      if (!assessment) {
        out.println("stuck? `lab hint " + unitId + "` shows the next hint; nothing is shown unless you ask.");
      }
    }
    if (report.verdict() != Verdict.COMPLETE) {
      out.println("maven log: " + display(repoRoot, log));
      out.println("surefire reports: " + display(repoRoot, reportsDir) + " (full failure text)");
    }
    if (!recorded) {
      out.println(
          assessment
              ? "not recorded: this run could not be trusted, so no assessment attempt was recorded"
              : "not recorded: this run could not be trusted, so your progress is unchanged");
    }
  }

  // ---- incomplete, incorrect, skipped

  private static void printFindings(PrintStream out, VerdictReport report) {
    int shown = 0;
    int budget = MAX_SHOWN;
    for (Kind kind : List.of(Kind.TIMEOUT, Kind.INCORRECT, Kind.INCOMPLETE, Kind.SKIPPED)) {
      int total = switch (kind) {
        case INCORRECT -> report.incorrect();
        case INCOMPLETE -> report.incomplete();
        case SKIPPED -> report.skipped();
        case TIMEOUT -> report.timedOut();
      };
      if (total == 0) {
        continue;
      }
      out.println(heading(kind) + " (" + total + "):");
      for (TestFinding finding : report.findings()) {
        if (finding.kind() != kind) {
          continue;
        }
        if (budget == 0) {
          break;
        }
        budget--;
        shown++;
        printFinding(out, finding);
      }
    }
    int all = report.incorrect() + report.incomplete() + report.skipped();
    if (all > shown) {
      out.println("  ... " + (all - shown) + " more not shown; the complete list is in the Surefire reports and the Maven log");
    }
  }

  private static String heading(Kind kind) {
    return switch (kind) {
      case INCORRECT -> "incorrect";
      case INCOMPLETE -> "not implemented yet";
      case SKIPPED -> "skipped";
      case TIMEOUT -> "timed out";
    };
  }

  private static void printFinding(PrintStream out, TestFinding f) {
    out.println("  " + simple(f.className()) + "#" + f.testName());
    String where = f.testLocation().isEmpty() ? "" : "test " + f.testLocation();
    if (!f.codeLocation().isEmpty()) {
      where += (where.isEmpty() ? "" : ", ") + "your code " + f.codeLocation();
    }
    if (!where.isEmpty()) {
      out.println("      at " + where);
    }
    if (f.expected().isPresent() && f.actual().isPresent()) {
      out.println("      expected: " + f.expected().get());
      out.println("      actual:   " + f.actual().get());
    } else if (!f.message().isEmpty()) {
      f.message().lines().forEach(line -> out.println("      " + cut(line)));
    }
  }

  // ---- the run could not be trusted

  private static void printUnverified(PrintStream out, VerdictReport report, Path log) {
    boolean ranOutOfTime = report.timedOut() > 0 || report.termination().kind() == Termination.Kind.TIMED_OUT;
    String why =
        report.termination().kind() == Termination.Kind.CANCELLED
            ? "the check was cancelled, which is not a verdict on your code"
            : ranOutOfTime
                ? "a check ran out of time, which is not a verdict on your code"
                : "the build or its reports could not be trusted, which is not a verdict on your code";
    out.println("this unit could not be verified (" + why + "):");
    report.problems().stream().limit(MAX_PROBLEMS).forEach(p -> out.println("  - " + cut(p)));
    if (report.problems().size() > MAX_PROBLEMS) {
      out.println("  ... " + (report.problems().size() - MAX_PROBLEMS) + " more not shown; see the Maven log");
    }
    List<String> errors = buildErrors(log);
    if (!errors.isEmpty()) {
      boolean compile = errors.stream().anyMatch(l -> l.contains("COMPILATION ERROR") || l.contains(".java:["));
      out.println(compile ? "your code or a test does not compile; the build said:" : "the build said:");
      errors.forEach(l -> out.println("  " + l));
    }
  }

  /**
   * The first few meaningful {@code [ERROR]} lines of a Maven log: Maven's generic advice lines are
   * dropped, each line is cut, and the log is read only for its first {@value #MAX_LOG_LINES} lines.
   */
  static List<String> buildErrors(Path log) {
    List<String> out = new ArrayList<>();
    if (log == null || !Files.isRegularFile(log)) {
      return out;
    }
    try (BufferedReader reader = Files.newBufferedReader(log, StandardCharsets.UTF_8)) {
      String line;
      int read = 0;
      while ((line = reader.readLine()) != null && read++ < MAX_LOG_LINES && out.size() < MAX_BUILD_LINES) {
        if (line.startsWith("[ERROR]") && meaningful(line)) {
          out.add(cut(line.substring("[ERROR]".length()).strip()));
        }
      }
    } catch (IOException e) {
      out.add("(the Maven log could not be read: " + e.getMessage() + ")");
    }
    return out;
  }

  private static boolean meaningful(String line) {
    String body = line.substring("[ERROR]".length()).strip();
    return !body.isEmpty()
        && !body.startsWith("-> [Help")
        && !body.startsWith("[Help")
        && !body.startsWith("To see the full stack trace")
        && !body.startsWith("Re-run Maven")
        && !body.startsWith("For more information")
        && !body.startsWith("After correcting")
        && !body.startsWith("mvn <args>");
  }

  private static String cut(String line) {
    return line.length() <= MAX_LINE_CHARS ? line : line.substring(0, MAX_LINE_CHARS) + " [cut]";
  }

  private static String simple(String className) {
    return className.substring(className.lastIndexOf('.') + 1);
  }

  private static String display(Path repoRoot, Path path) {
    return path.startsWith(repoRoot) ? repoRoot.relativize(path).toString() : path.toString();
  }
}

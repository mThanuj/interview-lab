package com.interviewlab.lab.verify;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

/**
 * Command-line entry point that classifies one verification run, for scripts that cannot link to
 * this library (such as {@code tooling/scripts/negative-controls.sh}).
 *
 * <pre>
 * ReportCheck &lt;reportsDir&gt; &lt;mode&gt; &lt;runId&gt; &lt;mainSourceDirectory&gt; &lt;mavenExit&gt; &lt;requiredClass&gt;...
 * </pre>
 *
 * Prints the verdict and every problem. Exit codes follow ADR-0005: 0 complete, 2 incomplete, 3
 * incorrect, 4 unverified (the reports are not trustworthy), 1 usage error.
 */
public final class ReportCheck {

  private ReportCheck() {}

  public static void main(String[] args) {
    System.exit(run(args, System.out, System.err));
  }

  static int run(String[] args, PrintStream out, PrintStream err) {
    if (args.length < 6) {
      err.println("usage: ReportCheck <reportsDir> <mode> <runId> <mainSourceDirectory> <mavenExit> <requiredClass>...");
      return 1;
    }
    int mavenExit;
    try {
      mavenExit = Integer.parseInt(args[4]);
    } catch (NumberFormatException e) {
      err.println("mavenExit must be an integer, got: " + args[4]);
      return 1;
    }
    List<String> required = new ArrayList<>(List.of(args).subList(5, args.length));
    VerdictReport report;
    try {
      report =
          SurefireVerdicts.classify(
              new VerificationRequest(
                  Path.of(args[0]), args[1], args[2], args[3], required, List.of(), OptionalInt.of(mavenExit)));
    } catch (IOException | IllegalArgumentException e) {
      err.println("cannot classify: " + e.getMessage());
      return 4;
    }
    out.println(
        report.verdict()
            + " passed=" + report.passed()
            + " incomplete=" + report.incomplete()
            + " incorrect=" + report.incorrect()
            + " skipped=" + report.skipped()
            + " ignoredReports=" + report.ignoredReports());
    report.problems().forEach(p -> out.println("problem: " + p));
    return switch (report.verdict()) {
      case COMPLETE -> 0;
      case INCOMPLETE -> 2;
      case INCORRECT -> 3;
      case UNVERIFIED -> 4;
    };
  }
}

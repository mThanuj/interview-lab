package com.interviewlab.lab.verify;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.List;
import java.util.OptionalInt;

/**
 * Command-line entry point that classifies one verification run, for scripts that cannot link to
 * this library (such as {@code tooling/scripts/negative-controls.sh}).
 *
 * <pre>
 * ReportCheck &lt;reportsDir&gt; &lt;mode&gt; &lt;runId&gt; &lt;mainSourceDirectory&gt; &lt;mavenExit&gt; &lt;planFile&gt; &lt;subject&gt;
 * </pre>
 *
 * The plan file lists every test method the run must execute (see {@link TestPlanFile}); scripts
 * produce it from the test sources with the curriculum tooling, never from the reports.
 *
 * Prints the verdict, every problem and caveat, and one {@code finding:} line (kind, id, seed,
 * minimised counterexample) for each falsified property. Exit codes follow ADR-0005: 0 complete, 2 incomplete, 3
 * incorrect, 4 unverified (the reports are not trustworthy), 1 usage error.
 */
public final class ReportCheck {

  private ReportCheck() {}

  public static void main(String[] args) {
    System.exit(run(args, System.out, System.err));
  }

  static int run(String[] args, PrintStream out, PrintStream err) {
    if (args.length != 7) {
      err.println("usage: ReportCheck <reportsDir> <mode> <runId> <mainSourceDirectory> <mavenExit> <planFile> <subject>");
      return 1;
    }
    int mavenExit;
    try {
      mavenExit = Integer.parseInt(args[4]);
    } catch (NumberFormatException e) {
      err.println("mavenExit must be an integer, got: " + args[4]);
      return 1;
    }
    String subject = args[6];
    List<ExpectedTest> required;
    try {
      required = TestPlanFile.read(Path.of(args[5]));
    } catch (IOException e) {
      err.println("cannot read the test plan: " + e.getMessage());
      return 1;
    }
    VerdictReport report;
    try {
      report =
          SurefireVerdicts.classify(
              new VerificationRequest(
                  Path.of(args[0]), args[1], args[2], args[3], subject, required, List.of(), OptionalInt.of(mavenExit)));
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
    report.caveats().forEach(c -> out.println("caveat: " + c));
    // A falsified property: its seed and minimised counterexample, so a script can show and compare them.
    report.findings().stream()
        .filter(f -> !f.counterexample().isEmpty())
        .forEach(f -> out.println("finding: " + f.kind() + " " + f.id() + " seed=" + f.seed() + " counterexample=" + f.counterexample()));
    return switch (report.verdict()) {
      case COMPLETE -> 0;
      case INCOMPLETE -> 2;
      case INCORRECT -> 3;
      case UNVERIFIED -> 4;
    };
  }
}

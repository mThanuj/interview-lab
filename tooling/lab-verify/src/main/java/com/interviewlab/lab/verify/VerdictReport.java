package com.interviewlab.lab.verify;

import java.util.List;

/**
 * Counts per outcome over the counted test cases, the overall verdict, and every reason the reports
 * could not be trusted. {@code ignoredReports} counts reports from other runs. {@code caveats} lists
 * what was verified only weakly (for example dynamic tests whose invocation count cannot be known
 * beforehand); they never change the verdict.
 */
public record VerdictReport(
    Verdict verdict,
    int passed,
    int incomplete,
    int incorrect,
    int skipped,
    int ignoredReports,
    List<String> problems,
    List<String> caveats) {

  public VerdictReport(
      Verdict verdict,
      int passed,
      int incomplete,
      int incorrect,
      int skipped,
      int ignoredReports,
      List<String> problems) {
    this(verdict, passed, incomplete, incorrect, skipped, ignoredReports, problems, List.of());
  }

  public VerdictReport {
    problems = List.copyOf(problems);
    caveats = List.copyOf(caveats);
  }
}

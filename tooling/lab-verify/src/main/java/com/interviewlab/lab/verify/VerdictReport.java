package com.interviewlab.lab.verify;

import java.util.List;

/**
 * Counts per outcome over the counted test cases, the overall verdict, and every reason the reports
 * could not be trusted. {@code ignoredReports} counts reports from other runs.
 */
public record VerdictReport(
    Verdict verdict,
    int passed,
    int incomplete,
    int incorrect,
    int skipped,
    int ignoredReports,
    List<String> problems) {

  public VerdictReport {
    problems = List.copyOf(problems);
  }
}

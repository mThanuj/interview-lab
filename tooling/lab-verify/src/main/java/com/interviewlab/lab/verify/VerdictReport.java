package com.interviewlab.lab.verify;

import java.util.List;

/**
 * Counts per outcome over the counted test cases, the overall verdict, and every reason the reports
 * could not be trusted. {@code ignoredReports} counts reports from other runs. {@code caveats} lists
 * what was verified only weakly (for example dynamic tests whose invocation count cannot be known
 * beforehand); they never change the verdict. {@code runId} and {@code scope} record what the verdict
 * is evidence of (Independent Review 003, F-013).
 */
public record VerdictReport(
    Verdict verdict,
    int passed,
    int incomplete,
    int incorrect,
    int skipped,
    int ignoredReports,
    List<String> problems,
    List<String> caveats,
    String runId,
    VerificationScope scope) {

  public VerdictReport {
    if (verdict == null || runId == null || runId.isBlank() || scope == null) {
      throw new IllegalArgumentException("a verdict needs the run id and the scope it was classified against");
    }
    problems = List.copyOf(problems);
    caveats = List.copyOf(caveats);
  }
}

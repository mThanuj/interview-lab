package com.interviewlab.lab.verify;

import java.util.List;

/**
 * Counts per outcome over the counted test cases, the overall verdict, and every reason the reports
 * could not be trusted. {@code ignoredReports} counts reports from other runs. {@code caveats} lists
 * what was verified only weakly (for example dynamic tests whose invocation count cannot be known
 * beforehand); they never change the verdict. {@code runId} and {@code scope} record what the verdict
 * is evidence of (Independent Review 003, F-013). {@code findings} names the tests behind the
 * incomplete, incorrect, and skipped counts, sorted by class and test, at most {@value
 * #MAX_FINDINGS} of them; {@code findingsOmitted} counts the rest (Independent Review 004, F-019).
 * {@code timedOut} counts tests that JUnit stopped for exceeding their time limit, and {@code
 * termination} says whether the build itself was stopped; either makes the verdict {@link
 * Verdict#UNVERIFIED}, never {@link Verdict#INCORRECT} (Independent Review 005, F-020).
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
    VerificationScope scope,
    List<TestFinding> findings,
    int findingsOmitted,
    int timedOut,
    Termination termination) {

  /** The most findings a report carries; the Surefire reports and the Maven log hold the rest. */
  public static final int MAX_FINDINGS = 50;

  /** A report with findings that timed nothing out and whose build ended by itself. */
  public VerdictReport(
      Verdict verdict,
      int passed,
      int incomplete,
      int incorrect,
      int skipped,
      int ignoredReports,
      List<String> problems,
      List<String> caveats,
      String runId,
      VerificationScope scope,
      List<TestFinding> findings,
      int findingsOmitted) {
    this(verdict, passed, incomplete, incorrect, skipped, ignoredReports, problems, caveats, runId, scope, findings, findingsOmitted, 0, Termination.NORMAL);
  }

  /** A report with no findings, for callers that only have counts. */
  public VerdictReport(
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
    this(verdict, passed, incomplete, incorrect, skipped, ignoredReports, problems, caveats, runId, scope, List.of(), 0, 0, Termination.NORMAL);
  }

  public VerdictReport {
    if (verdict == null || runId == null || runId.isBlank() || scope == null) {
      throw new IllegalArgumentException("a verdict needs the run id and the scope it was classified against");
    }
    problems = List.copyOf(problems);
    caveats = List.copyOf(caveats);
    findings = List.copyOf(findings);
    termination = termination == null ? Termination.NORMAL : termination;
    if (timedOut < 0) {
      throw new IllegalArgumentException("timedOut cannot be negative");
    }
    if (findingsOmitted < 0 || findings.size() > MAX_FINDINGS) {
      throw new IllegalArgumentException("findings are capped at " + MAX_FINDINGS);
    }
  }
}

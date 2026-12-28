package com.interviewlab.lab.verify;

/** The verdict for one exercise, from the test reports of one verification run. */
public enum Verdict {
  /** Every required test class ran in this run, in the expected mode, and every test passed. */
  COMPLETE,
  /** Failures are all "not implemented yet", or some tests were skipped. */
  INCOMPLETE,
  /** At least one test failed for another reason: the implementation is wrong. */
  INCORRECT,
  /**
   * The reports are not trustworthy evidence for this run: a required class did not run, a report
   * is stale, partial, unreadable, or from another mode or source tree, or Maven failed for a
   * reason other than a test failure. Never counts as progress.
   */
  UNVERIFIED
}

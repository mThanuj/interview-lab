package com.interviewlab.lab.progress;

/**
 * The classified result of one attempt. {@link Attempt} rejects counts that contradict the outcome,
 * so a stored outcome can be trusted without re-reading the counts.
 */
public enum Outcome {
  /** At least one test passed, and nothing failed, was incomplete, or was skipped. */
  COMPLETE,
  /**
   * No test failed for another reason, and at least one was incomplete (the starter's "not
   * implemented yet" marker) or skipped. Skipped tests are incomplete evidence: a required test
   * that did not run cannot count as passed.
   */
  INCOMPLETE,
  /** At least one test failed for a reason other than "not implemented yet". */
  INCORRECT
}

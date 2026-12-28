package com.interviewlab.lab.progress;

/** The classified result of one attempt. */
public enum Outcome {
  /** Every test in scope passed. */
  COMPLETE,
  /** Some tests failed, and every failure was the starter's "not implemented yet" marker. */
  INCOMPLETE,
  /** At least one test failed for another reason. */
  INCORRECT
}

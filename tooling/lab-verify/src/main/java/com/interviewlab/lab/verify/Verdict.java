package com.interviewlab.lab.verify;

/** The verdict for one exercise, from its test reports. */
public enum Verdict {
  /** Every test passes. */
  COMPLETE,
  /** Some tests fail only because the starter code is not written yet. */
  INCOMPLETE,
  /** Some tests fail for another reason: the implementation is wrong. */
  INCORRECT
}

package com.interviewlab.lab.progress;

/**
 * Verification evidence does not belong to the unit, tier, and plan it is being recorded for
 * (Independent Review 003, F-013). This is a programming or tooling error, never a learner result:
 * nothing is recorded and no mastery changes.
 */
public final class EvidenceMismatchException extends IllegalArgumentException {

  private static final long serialVersionUID = 1L;

  public EvidenceMismatchException(String message) {
    super(message);
  }
}

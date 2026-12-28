package com.interviewlab.lab.support;

/**
 * Thrown by starter code that a learner has not implemented yet.
 *
 * <p>Verification reports treat a failure caused by this exception as <em>incomplete</em>, and any
 * other failure as <em>incorrect</em>. Starter methods throw this, and nothing else.
 */
public final class NotImplementedYet extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public NotImplementedYet() {
    super("Not implemented yet: complete this exercise");
  }
}

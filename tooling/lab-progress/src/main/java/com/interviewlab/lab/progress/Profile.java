package com.interviewlab.lab.progress;

/** Which verification tier an attempt ran. Only {@link #FULL} decides completion. */
public enum Profile {
  QUICK("learner-quick"),
  FULL("learner-verify"),
  STRESS("learner-stress");

  private final String mode;

  Profile(String mode) {
    this.mode = mode;
  }

  /** The {@code lab.verification.mode} the Maven profile for this tier stamps into its reports. */
  public String mode() {
    return mode;
  }
}

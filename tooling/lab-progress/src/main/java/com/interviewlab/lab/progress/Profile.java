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

  /**
   * The learner tier for a Maven mode, or empty for any other mode. {@code reference-verify} and
   * the default build are deliberately not tiers: they verify the reference solution, not a
   * learner, and must never be recorded as learner progress.
   */
  public static java.util.Optional<Profile> ofMode(String mode) {
    for (Profile p : values()) {
      if (p.mode.equals(mode)) {
        return java.util.Optional.of(p);
      }
    }
    return java.util.Optional.empty();
  }
}

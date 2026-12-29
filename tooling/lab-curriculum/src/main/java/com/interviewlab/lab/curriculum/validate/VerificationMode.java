package com.interviewlab.lab.curriculum.validate;

import java.util.Set;

/**
 * The Maven verification profiles of a domain module, as far as test selection goes. {@link
 * #selects} must agree with each profile's Surefire {@code groups} and {@code excludedGroups} in
 * the module POM; {@code VerificationModeTest} reads the POM and compares the two so they cannot
 * drift apart. A test's tags are its own {@code @Tag} values plus those of every enclosing class.
 */
public enum VerificationMode {
  /** Fast feedback: {@code exercise} tests that are neither {@code full} nor {@code stress}. */
  LEARNER_QUICK("learner-quick", "exercise", "full | stress") {
    @Override
    public boolean selects(Set<String> tags) {
      return tags.contains("exercise") && !tags.contains("full") && !tags.contains("stress");
    }
  },
  /** The completion check: everything except {@code stress}, tagged or not (learner tests are untagged). */
  LEARNER_VERIFY("learner-verify", null, "stress") {
    @Override
    public boolean selects(Set<String> tags) {
      return !tags.contains("stress");
    }
  },
  LEARNER_STRESS("learner-stress", "exercise & stress", null) {
    @Override
    public boolean selects(Set<String> tags) {
      return tags.contains("exercise") && tags.contains("stress");
    }
  },
  /** Every {@code exercise} test, including stress, against the reference overlay. */
  REFERENCE_VERIFY("reference-verify", "exercise", null) {
    @Override
    public boolean selects(Set<String> tags) {
      return tags.contains("exercise");
    }
  },
  /**
   * The independent interview-assessment tests (OD-005, G3), run against the learner's starters,
   * unaided. They live in their own source root ({@link AssessmentTests#ROOT}), which only this
   * profile compiles, so no learning tier can ever run them.
   */
  ASSESSMENT("assessment", "assessment", null) {
    @Override
    public boolean selects(Set<String> tags) {
      return tags.contains("assessment");
    }
  };

  private final String mode;
  private final String groups;
  private final String excludedGroups;

  VerificationMode(String mode, String groups, String excludedGroups) {
    this.mode = mode;
    this.groups = groups;
    this.excludedGroups = excludedGroups;
  }

  /** The {@code lab.verification.mode} value, which is also the Maven profile id. */
  public String mode() {
    return mode;
  }

  /** Surefire {@code groups} in the POM, or null when the profile sets none. */
  public String groups() {
    return groups;
  }

  /** Surefire {@code excludedGroups} written for the profile, or null when it only inherits one. */
  public String excludedGroups() {
    return excludedGroups;
  }

  /** True if a test with these (effective) tags runs under this mode. */
  public abstract boolean selects(Set<String> tags);

  public static VerificationMode of(String mode) {
    for (VerificationMode m : values()) {
      if (m.mode.equals(mode)) {
        return m;
      }
    }
    throw new IllegalArgumentException("unknown verification mode: " + mode);
  }
}

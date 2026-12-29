package com.interviewlab.lab.verify;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * What a verification run was for: the subject (a unit identifier, or a module name for module-level
 * runs), the Maven mode, and a digest of the exact plan of required tests (Independent Review 003,
 * F-013). A {@link VerdictReport} carries the scope it was classified against, and the progress
 * store only accepts evidence whose scope equals the scope the caller derived independently from
 * the curriculum. So a quick, stress, or reference result, or the result for another exercise, or a
 * result against a smaller plan than the unit requires, cannot be recorded as something else.
 *
 * @param subject unit identifier, or module name
 * @param mode the Maven profile id, such as {@code learner-verify}
 * @param planDigest SHA-256 of the canonical plan, so two different plans never share a scope
 * @param testCount number of planned test methods
 * @param exact true when every planned test has a known invocation count; false when some tests
 *     generate invocations at run time and their coverage cannot be fully established (F-016)
 */
public record VerificationScope(String subject, String mode, String planDigest, int testCount, boolean exact) {

  public VerificationScope {
    if (subject == null || subject.isBlank() || mode == null || mode.isBlank() || planDigest == null || planDigest.isBlank()) {
      throw new IllegalArgumentException("subject, mode, and planDigest are required");
    }
    if (testCount < 0) {
      throw new IllegalArgumentException("testCount must not be negative");
    }
  }

  public static VerificationScope of(String subject, String mode, List<ExpectedTest> plan) {
    boolean exact = plan.stream().noneMatch(t -> t.kind() == ExpectedTest.Kind.DYNAMIC);
    return new VerificationScope(subject, mode, digest(plan), plan.size(), exact);
  }

  /** SHA-256 over the plan's tests in a canonical order, so the digest does not depend on listing order. */
  static String digest(List<ExpectedTest> plan) {
    try {
      MessageDigest sha = MessageDigest.getInstance("SHA-256");
      plan.stream()
          .map(t -> t.className() + "\t" + t.method() + "\t" + t.kind() + "\t" + t.invocations())
          .sorted()
          .forEach(line -> sha.update((line + "\n").getBytes(StandardCharsets.UTF_8)));
      return HexFormat.of().formatHex(sha.digest());
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is required by the Java platform", e);
    }
  }
}

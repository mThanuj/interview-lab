package com.interviewlab.lab.verify;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.interviewlab.lab.verify.ExpectedTest.Kind;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Independent Review 003, F-013 and F-016: what a scope says about a plan. */
class VerificationScopeTest {

  private static final ExpectedTest SINGLE = new ExpectedTest("p.ATest", "a", Kind.SINGLE, 0);
  private static final ExpectedTest REPEATED = new ExpectedTest("p.ATest", "b", Kind.REPEATED, 3);
  private static final ExpectedTest DYNAMIC = new ExpectedTest("p.ATest", "c", Kind.DYNAMIC, 0);

  private static VerificationScope scope(ExpectedTest... plan) {
    return VerificationScope.of("DS-ARRAY-001", "learner-verify", List.of(plan));
  }

  @Test
  void aPlanWithoutDynamicTestsIsExact() {
    assertThat(scope(SINGLE, REPEATED).exact()).isTrue();
    assertThat(scope().exact()).isTrue();
  }

  @Test
  void aPlanWithADynamicTestIsNotExact() {
    assertThat(scope(SINGLE, DYNAMIC).exact()).isFalse();
  }

  @Test
  void theScopeRecordsSubjectModeAndSize() {
    VerificationScope s = scope(SINGLE, REPEATED);
    assertThat(s.subject()).isEqualTo("DS-ARRAY-001");
    assertThat(s.mode()).isEqualTo("learner-verify");
    assertThat(s.testCount()).isEqualTo(2);
  }

  @Test
  void theDigestIgnoresListingOrderButNotContent() {
    assertThat(scope(SINGLE, REPEATED)).isEqualTo(scope(REPEATED, SINGLE));
    assertThat(scope(SINGLE, REPEATED)).isNotEqualTo(scope(SINGLE));
    assertThat(scope(SINGLE, REPEATED)).isNotEqualTo(scope(SINGLE, new ExpectedTest("p.ATest", "b", Kind.REPEATED, 4)));
    assertThat(scope(SINGLE)).isNotEqualTo(scope(new ExpectedTest("p.BTest", "a", Kind.SINGLE, 0)));
    assertThat(scope(SINGLE).planDigest()).hasSize(64);
  }

  @Test
  void aScopeNeedsASubjectAModeAndADigest() {
    assertThatThrownBy(() -> new VerificationScope(" ", "m", "d", 0, true)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new VerificationScope("s", null, "d", 0, true)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new VerificationScope("s", "m", "", 0, true)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new VerificationScope("s", "m", "d", -1, true)).isInstanceOf(IllegalArgumentException.class);
  }
}

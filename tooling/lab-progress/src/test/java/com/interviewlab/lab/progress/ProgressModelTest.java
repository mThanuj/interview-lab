package com.interviewlab.lab.progress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProgressModelTest {

  private static final Instant T0 = Instant.parse("2026-12-28T10:00:00Z");
  private static final Instant T1 = Instant.parse("2026-12-28T11:00:00Z");

  private static Attempt attempt(Instant at, Profile p, Outcome o) {
    return Attempt.of(at, p, o, o == Outcome.COMPLETE ? 1 : 0, o == Outcome.INCOMPLETE ? 1 : 0, o == Outcome.INCORRECT ? 1 : 0, 0, false);
  }

  @Test
  void unknownUnitHasEmptyProgress() {
    UnitProgress u = ProgressFile.empty().unit("DS-ARRAY-001");
    assertThat(u.startedAt()).isNull();
    assertThat(u.hintLevel()).isZero();
    assertThat(u.solutionViewed()).isFalse();
    assertThat(u.attempts()).isEmpty();
    assertThat(u.assisted()).isFalse();
  }

  @Test
  void startKeepsTheFirstStartTime() {
    ProgressFile p = ProgressFile.empty().withStarted("DS-ARRAY-001", T0).withStarted("DS-ARRAY-001", T1);
    assertThat(p.unit("DS-ARRAY-001").startedAt()).isEqualTo(T0.toString());
  }

  @Test
  void hintLevelOnlyRises() {
    ProgressFile p = ProgressFile.empty().withHint("DS-ARRAY-001", 3).withHint("DS-ARRAY-001", 1);
    assertThat(p.unit("DS-ARRAY-001").hintLevel()).isEqualTo(3);
    assertThat(p.unit("DS-ARRAY-001").assisted()).isTrue();
  }

  @Test
  void viewingTheSolutionMakesTheUnitAssisted() {
    assertThat(ProgressFile.empty().withSolutionViewed("DS-ARRAY-001").unit("DS-ARRAY-001").assisted()).isTrue();
  }

  @Test
  void anAttemptOnAnUnstartedUnitStartsItAtTheAttemptTime() {
    ProgressFile p = ProgressFile.empty().withAttempt("DS-ARRAY-001", attempt(T1, Profile.FULL, Outcome.COMPLETE));
    assertThat(p.unit("DS-ARRAY-001").startedAt()).isEqualTo(T1.toString());
    assertThat(p.unit("DS-ARRAY-001").attempts()).hasSize(1);
  }

  @Test
  void attemptsKeepTheOrderTheyWereRecorded() {
    ProgressFile p =
        ProgressFile.empty()
            .withAttempt("DS-ARRAY-001", attempt(T1, Profile.FULL, Outcome.INCORRECT))
            .withAttempt("DS-ARRAY-001", attempt(T0, Profile.QUICK, Outcome.COMPLETE));
    assertThat(p.unit("DS-ARRAY-001").attempts()).extracting(Attempt::profile)
        .containsExactly(Profile.FULL, Profile.QUICK);
  }

  @Test
  void updatesNeverChangeTheOriginal() {
    ProgressFile before = ProgressFile.empty().withStarted("DS-ARRAY-001", T0);
    before.withAttempt("DS-ARRAY-001", attempt(T1, Profile.FULL, Outcome.COMPLETE)).withHint("DS-ARRAY-001", 4);
    assertThat(before.unit("DS-ARRAY-001").hintLevel()).isZero();
    assertThat(before.unit("DS-ARRAY-001").attempts()).isEmpty();
    assertThatThrownBy(() -> before.units().put("Y", UnitProgress.empty()))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> before.unit("DS-ARRAY-001").attempts().add(attempt(T1, Profile.FULL, Outcome.COMPLETE)))
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void unitsInOneFileAreIndependent() {
    ProgressFile p = ProgressFile.empty().withHint("DS-ARRAY-001", 5).withStarted("DS-ARRAY-002", T0);
    assertThat(p.unit("DS-ARRAY-001").hintLevel()).isEqualTo(5);
    assertThat(p.unit("DS-ARRAY-002").hintLevel()).isZero();
    assertThat(p.hasUnit("DS-ARRAY-003")).isFalse();
  }

  @Test
  void rejectsInvalidValues() {
    assertThatThrownBy(() -> new Attempt("not-a-time", Profile.FULL, Outcome.INCOMPLETE, 0, 1, 0, 0, false))
        .isInstanceOf(RuntimeException.class);
    assertThatThrownBy(() -> new Attempt(null, Profile.FULL, Outcome.INCOMPLETE, 0, 1, 0, 0, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Attempt(T0.toString(), null, Outcome.INCOMPLETE, 0, 1, 0, 0, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Attempt(T0.toString(), Profile.FULL, Outcome.INCOMPLETE, -1, 1, 0, 0, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Attempt(T0.toString(), Profile.FULL, Outcome.INCOMPLETE, 0, -1, 0, 0, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Attempt(T0.toString(), Profile.FULL, Outcome.INCOMPLETE, 0, 1, -1, 0, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new UnitProgress(null, -1, false, List.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new UnitProgress(null, 6, false, List.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new UnitProgress("yesterday", 0, false, List.of()))
        .isInstanceOf(RuntimeException.class);
    assertThatThrownBy(() -> new ProgressFile(0, null)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void hintLevelBoundsAreAcceptedAtBothEnds() {
    assertThat(new UnitProgress(null, 0, false, List.of()).attempts()).isEmpty();
    assertThat(new UnitProgress(null, 5, false, List.of()).hintLevel()).isEqualTo(5);
  }

  @Test
  void collectionsAreRequiredNotDefaulted() {
    assertThatThrownBy(() -> new UnitProgress(null, 0, false, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("attempts");
    assertThatThrownBy(() -> new ProgressFile(ProgressFile.CURRENT_SCHEMA, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("units");
    assertThatThrownBy(() -> new UnitProgress(null, 0, false, java.util.Arrays.asList((Attempt) null)))
        .isInstanceOf(IllegalArgumentException.class);
    java.util.Map<String, UnitProgress> withNull = new java.util.HashMap<>();
    withNull.put("DS-ARRAY-001", null);
    assertThatThrownBy(() -> new ProgressFile(ProgressFile.CURRENT_SCHEMA, withNull))
        .isInstanceOf(IllegalArgumentException.class);
  }
}

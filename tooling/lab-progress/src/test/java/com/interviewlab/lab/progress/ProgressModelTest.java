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
    return Attempt.of(at, p, o, 1, 0, 0, false);
  }

  @Test
  void unknownUnitHasEmptyProgress() {
    UnitProgress u = ProgressFile.empty().unit("X-1");
    assertThat(u.startedAt()).isNull();
    assertThat(u.hintLevel()).isZero();
    assertThat(u.solutionViewed()).isFalse();
    assertThat(u.attempts()).isEmpty();
    assertThat(u.assisted()).isFalse();
  }

  @Test
  void startKeepsTheFirstStartTime() {
    ProgressFile p = ProgressFile.empty().withStarted("X-1", T0).withStarted("X-1", T1);
    assertThat(p.unit("X-1").startedAt()).isEqualTo(T0.toString());
  }

  @Test
  void hintLevelOnlyRises() {
    ProgressFile p = ProgressFile.empty().withHint("X-1", 3).withHint("X-1", 1);
    assertThat(p.unit("X-1").hintLevel()).isEqualTo(3);
    assertThat(p.unit("X-1").assisted()).isTrue();
  }

  @Test
  void viewingTheSolutionMakesTheUnitAssisted() {
    assertThat(ProgressFile.empty().withSolutionViewed("X-1").unit("X-1").assisted()).isTrue();
  }

  @Test
  void anAttemptOnAnUnstartedUnitStartsItAtTheAttemptTime() {
    ProgressFile p = ProgressFile.empty().withAttempt("X-1", attempt(T1, Profile.FULL, Outcome.COMPLETE));
    assertThat(p.unit("X-1").startedAt()).isEqualTo(T1.toString());
    assertThat(p.unit("X-1").attempts()).hasSize(1);
  }

  @Test
  void attemptsKeepTheOrderTheyWereRecorded() {
    ProgressFile p =
        ProgressFile.empty()
            .withAttempt("X-1", attempt(T1, Profile.FULL, Outcome.INCORRECT))
            .withAttempt("X-1", attempt(T0, Profile.QUICK, Outcome.COMPLETE));
    assertThat(p.unit("X-1").attempts()).extracting(Attempt::profile)
        .containsExactly(Profile.FULL, Profile.QUICK);
  }

  @Test
  void updatesNeverChangeTheOriginal() {
    ProgressFile before = ProgressFile.empty().withStarted("X-1", T0);
    before.withHint("X-1", 4).withAttempt("X-1", attempt(T1, Profile.FULL, Outcome.COMPLETE));
    assertThat(before.unit("X-1").hintLevel()).isZero();
    assertThat(before.unit("X-1").attempts()).isEmpty();
    assertThatThrownBy(() -> before.units().put("Y", UnitProgress.empty()))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> before.unit("X-1").attempts().add(attempt(T1, Profile.FULL, Outcome.COMPLETE)))
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void unitsInOneFileAreIndependent() {
    ProgressFile p = ProgressFile.empty().withHint("A-1", 5).withStarted("B-1", T0);
    assertThat(p.unit("A-1").hintLevel()).isEqualTo(5);
    assertThat(p.unit("B-1").hintLevel()).isZero();
    assertThat(p.hasUnit("C-1")).isFalse();
  }

  @Test
  void rejectsInvalidValues() {
    assertThatThrownBy(() -> new Attempt("not-a-time", Profile.FULL, Outcome.COMPLETE, 0, 0, 0, false))
        .isInstanceOf(RuntimeException.class);
    assertThatThrownBy(() -> new Attempt(null, Profile.FULL, Outcome.COMPLETE, 0, 0, 0, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Attempt(T0.toString(), null, Outcome.COMPLETE, 0, 0, 0, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Attempt(T0.toString(), Profile.FULL, Outcome.COMPLETE, -1, 0, 0, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Attempt(T0.toString(), Profile.FULL, Outcome.COMPLETE, 0, -1, 0, false))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Attempt(T0.toString(), Profile.FULL, Outcome.COMPLETE, 0, 0, -1, false))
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
    assertThat(new UnitProgress(null, 0, false, null).attempts()).isEmpty();
    assertThat(new UnitProgress(null, 5, false, null).hintLevel()).isEqualTo(5);
  }
}

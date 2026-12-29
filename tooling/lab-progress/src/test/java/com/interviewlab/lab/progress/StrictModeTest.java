package com.interviewlab.lab.progress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * Strict assessment mode (G3): while a unit's assessment is open, no hint and no solution can be
 * recorded as viewed for it, so no hint or solution can be shown. The refusal is in the progress
 * model, the one place a view is recorded, so a command cannot forget it.
 */
class StrictModeTest {

  private static final Instant T0 = Instant.parse("2026-12-29T10:00:00Z");
  private static final Instant T1 = Instant.parse("2026-12-29T11:00:00Z");
  private static final String A = "DS-ARRAY-001";
  private static final String B = "DS-ARRAY-002";

  @Test
  void aFreshUnitIsNotInStrictMode() {
    assertThat(ProgressFile.empty().unit(A).strictSince()).isNull();
    assertThat(AssessmentRules.strictMode(ProgressFile.empty().unit(A))).isFalse();
  }

  @Test
  void openingRecordsTheTimeAndKeepsTheFirstOneWhenOpenedAgain() {
    ProgressFile open = ProgressFile.empty().withAssessmentOpened(A, T0);
    assertThat(open.unit(A).strictSince()).isEqualTo(T0.toString());
    assertThat(AssessmentRules.strictMode(open.unit(A))).isTrue();
    assertThat(open.withAssessmentOpened(A, T1).unit(A).strictSince()).isEqualTo(T0.toString());
  }

  @Test
  void openingDoesNotStartTheUnitForLearningOrTouchItsFacts() {
    UnitProgress unit = ProgressFile.empty().withHint(A, 2).withAssessmentOpened(A, T0).unit(A);
    assertThat(unit.startedAt()).isNull();
    assertThat(unit.hintLevel()).isEqualTo(2);
    assertThat(MasteryRules.status(unit)).isEqualTo(UnitStatus.NOT_STARTED);
  }

  @Test
  void closingLeavesStrictModeAndChangesNothingElse() {
    ProgressFile open = ProgressFile.empty().withStarted(A, T0).withAssessmentOpened(A, T0);
    ProgressFile closed = open.withAssessmentClosed(A);
    assertThat(closed.unit(A).strictSince()).isNull();
    assertThat(closed.unit(A).startedAt()).isEqualTo(T0.toString());
    assertThat(closed.withAssessmentClosed(A)).as("closing twice").isEqualTo(closed);
  }

  @Test
  void closingAUnitThatWasNeverOpenedIsHarmless() {
    assertThat(ProgressFile.empty().withAssessmentClosed(A).unit(A)).isEqualTo(UnitProgress.empty());
  }

  @Test
  void aHintCannotBeRecordedWhileTheAssessmentIsOpen() {
    ProgressFile open = ProgressFile.empty().withAssessmentOpened(A, T0);
    assertThatThrownBy(() -> open.withHint(A, 1))
        .isInstanceOf(StrictModeException.class)
        .hasMessageContaining(A)
        .hasMessageContaining("assessment");
    assertThat(open.unit(A).hintLevel()).isZero();
  }

  @Test
  void everyHintLevelIsRefusedIncludingOneAlreadyViewed() {
    ProgressFile open = ProgressFile.empty().withHint(A, 3).withAssessmentOpened(A, T0);
    for (int level = 1; level <= 5; level++) {
      int l = level;
      assertThatThrownBy(() -> open.withHint(A, l)).as("level " + l).isInstanceOf(StrictModeException.class);
    }
  }

  @Test
  void theSolutionCannotBeRecordedWhileTheAssessmentIsOpen() {
    ProgressFile open = ProgressFile.empty().withAssessmentOpened(A, T0);
    assertThatThrownBy(() -> open.withSolutionViewed(A)).isInstanceOf(StrictModeException.class).hasMessageContaining(A);
    assertThat(open.unit(A).solutionViewed()).isFalse();
  }

  @Test
  void hintsAndTheSolutionWorkAgainAfterLeavingStrictMode() {
    ProgressFile closed = ProgressFile.empty().withAssessmentOpened(A, T0).withAssessmentClosed(A);
    assertThat(closed.withHint(A, 1).unit(A).hintLevel()).isEqualTo(1);
    assertThat(closed.withSolutionViewed(A).unit(A).solutionViewed()).isTrue();
  }

  @Test
  void strictModeOnOneUnitDoesNotBlockAnother() {
    ProgressFile open = ProgressFile.empty().withAssessmentOpened(A, T0);
    assertThat(open.withHint(B, 1).unit(B).hintLevel()).isEqualTo(1);
    assertThat(open.withSolutionViewed(B).unit(B).solutionViewed()).isTrue();
  }

  @Test
  void learningAttemptsAreNotBlockedByStrictMode() {
    ProgressFile open = ProgressFile.empty().withAssessmentOpened(A, T0);
    ProgressFile after = open.withAttempt(A, Attempt.of(T1, Profile.FULL, Outcome.COMPLETE, 3, 0, 0, 0, false));
    assertThat(MasteryRules.status(after.unit(A))).isEqualTo(UnitStatus.COMPLETE);
    assertThat(after.unit(A).strictSince()).as("learning verification does not leave strict mode").isEqualTo(T0.toString());
  }

  @Test
  void theExceptionCarriesTheUnit() {
    ProgressFile open = ProgressFile.empty().withAssessmentOpened(A, T0);
    assertThatThrownBy(() -> open.withHint(A, 1))
        .isInstanceOfSatisfying(
            StrictModeException.class,
            e -> {
              assertThat(e.unit()).isEqualTo(A);
              assertThat(e.since()).isEqualTo(T0.toString());
              assertThat(e.getMessage()).contains(T0.toString());
            });
  }
}

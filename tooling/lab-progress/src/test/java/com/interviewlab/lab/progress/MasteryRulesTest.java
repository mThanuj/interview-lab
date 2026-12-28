package com.interviewlab.lab.progress;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

class MasteryRulesTest {

  private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");

  private static Instant day(long n) {
    return T0.plus(Duration.ofDays(n));
  }

  private static Attempt a(Instant at, Profile p, Outcome o) {
    return Attempt.of(at, p, o, 1, 0, 0, false);
  }

  private static Attempt a(Instant at, Profile p, Outcome o, boolean assisted) {
    return Attempt.of(at, p, o, 1, 0, 0, assisted);
  }

  private static UnitProgress unit(String startedAt, Attempt... attempts) {
    return new UnitProgress(startedAt, 0, false, List.of(attempts));
  }

  private static UnitProgress full(Outcome o, long day) {
    return unit(T0.toString(), a(day(day), Profile.FULL, o));
  }

  // ---- status

  @Test
  void anUntouchedUnitIsNotStarted() {
    assertThat(MasteryRules.status(UnitProgress.empty())).isEqualTo(UnitStatus.NOT_STARTED);
  }

  @Test
  void hintsOrSolutionViewsAloneDoNotStartAUnit() {
    assertThat(MasteryRules.status(new UnitProgress(null, 3, true, List.of())))
        .isEqualTo(UnitStatus.NOT_STARTED);
  }

  @Test
  void aStartedUnitWithNoAttemptsIsInProgress() {
    assertThat(MasteryRules.status(unit(T0.toString()))).isEqualTo(UnitStatus.IN_PROGRESS);
  }

  @Test
  void anAttemptWithoutAStartTimeStillCountsAsStarted() {
    assertThat(MasteryRules.status(unit(null, a(day(0), Profile.QUICK, Outcome.INCOMPLETE))))
        .isEqualTo(UnitStatus.IN_PROGRESS);
  }

  @Test
  void onlyAFullCompleteAttemptCompletesAUnit() {
    for (Profile p : Profile.values()) {
      for (Outcome o : Outcome.values()) {
        UnitProgress u = unit(T0.toString(), a(day(1), p, o));
        UnitStatus expected =
            p == Profile.FULL && o == Outcome.COMPLETE
                ? UnitStatus.COMPLETE
                : UnitStatus.IN_PROGRESS;
        assertThat(MasteryRules.status(u)).as("%s %s", p, o).isEqualTo(expected);
      }
    }
  }

  @Test
  void aLaterFailingFullAttemptMakesAnUnitInProgressAgain() {
    UnitProgress u =
        unit(T0.toString(), a(day(1), Profile.FULL, Outcome.COMPLETE), a(day(2), Profile.FULL, Outcome.INCORRECT));
    assertThat(MasteryRules.status(u)).isEqualTo(UnitStatus.IN_PROGRESS);
  }

  @Test
  void aLaterQuickOrStressFailureDoesNotUndoCompletion() {
    UnitProgress u =
        unit(
            T0.toString(),
            a(day(1), Profile.FULL, Outcome.COMPLETE),
            a(day(2), Profile.QUICK, Outcome.INCORRECT),
            a(day(3), Profile.STRESS, Outcome.INCORRECT));
    assertThat(MasteryRules.status(u)).isEqualTo(UnitStatus.COMPLETE);
  }

  @Test
  void statusUsesTheLatestAttemptByTimeNotByRecordingOrder() {
    UnitProgress u =
        unit(T0.toString(), a(day(5), Profile.FULL, Outcome.COMPLETE), a(day(2), Profile.FULL, Outcome.INCORRECT));
    assertThat(MasteryRules.status(u)).isEqualTo(UnitStatus.COMPLETE);
  }

  // ---- assistance and stress

  @Test
  void assistanceIsReportedFromTheLatestFullAttemptOfACompleteUnit() {
    assertThat(
            MasteryRules.completedWithAssistance(
                unit(T0.toString(), a(day(1), Profile.FULL, Outcome.COMPLETE, true))))
        .isTrue();
    assertThat(
            MasteryRules.completedWithAssistance(
                unit(T0.toString(), a(day(1), Profile.FULL, Outcome.COMPLETE, false))))
        .isFalse();
    assertThat(
            MasteryRules.completedWithAssistance(
                unit(T0.toString(), a(day(1), Profile.FULL, Outcome.INCORRECT, true))))
        .as("an incomplete unit is not completed with assistance")
        .isFalse();
  }

  @Test
  void stressResultIsTheLatestStressAttemptOrAbsent() {
    assertThat(MasteryRules.stressResult(full(Outcome.COMPLETE, 1))).isEmpty();
    UnitProgress u =
        unit(
            T0.toString(),
            a(day(1), Profile.STRESS, Outcome.COMPLETE),
            a(day(2), Profile.STRESS, Outcome.INCORRECT));
    assertThat(MasteryRules.stressResult(u)).contains(Outcome.INCORRECT);
  }

  // ---- revision schedule

  @Test
  void nothingIsScheduledBeforeTheFirstCompletion() {
    assertThat(MasteryRules.nextRevisionDue(UnitProgress.empty())).isEmpty();
    assertThat(MasteryRules.nextRevisionDue(full(Outcome.INCOMPLETE, 1))).isEmpty();
    assertThat(MasteryRules.nextRevisionDue(full(Outcome.INCORRECT, 1))).isEmpty();
    assertThat(
            MasteryRules.nextRevisionDue(
                unit(T0.toString(), a(day(1), Profile.QUICK, Outcome.COMPLETE), a(day(1), Profile.STRESS, Outcome.COMPLETE))))
        .isEmpty();
  }

  @Test
  void theFirstCompletionIsDueForRevisionOneDayLater() {
    assertThat(MasteryRules.nextRevisionDue(full(Outcome.COMPLETE, 4))).contains(day(5));
  }

  @Test
  void reviewingExactlyWhenDueClimbsThroughEveryInterval() {
    List<Attempt> attempts = new ArrayList<>();
    long at = 0;
    attempts.add(a(day(at), Profile.FULL, Outcome.COMPLETE));
    int[] expectedGaps = {1, 3, 7, 16, 35, 35, 35};
    for (int gap : expectedGaps) {
      UnitProgress so = new UnitProgress(T0.toString(), 0, false, attempts);
      Instant due = MasteryRules.nextRevisionDue(so).orElseThrow();
      assertThat(Duration.between(attempts.get(attempts.size() - 1).instant(), due))
          .isEqualTo(Duration.ofDays(gap));
      attempts.add(a(due, Profile.FULL, Outcome.COMPLETE));
    }
  }

  @Test
  void reviewingExactlyAtTheDueTimeCountsAndOneSecondEarlyDoesNot() {
    UnitProgress onTime =
        unit(T0.toString(), a(day(0), Profile.FULL, Outcome.COMPLETE), a(day(1), Profile.FULL, Outcome.COMPLETE));
    assertThat(MasteryRules.nextRevisionDue(onTime)).contains(day(4));

    UnitProgress early =
        unit(
            T0.toString(),
            a(day(0), Profile.FULL, Outcome.COMPLETE),
            a(day(1).minusSeconds(1), Profile.FULL, Outcome.COMPLETE));
    assertThat(MasteryRules.nextRevisionDue(early)).contains(day(1));
  }

  @Test
  void aFailureDropsBackToOneDayFromTheFailure() {
    UnitProgress u =
        unit(
            T0.toString(),
            a(day(0), Profile.FULL, Outcome.COMPLETE),
            a(day(1), Profile.FULL, Outcome.COMPLETE),
            a(day(4), Profile.FULL, Outcome.COMPLETE),
            a(day(20), Profile.FULL, Outcome.INCORRECT));
    assertThat(MasteryRules.nextRevisionDue(u)).contains(day(21));
  }

  @Test
  void anIncompleteFullAttemptAfterCompletionAlsoDropsBack() {
    UnitProgress u =
        unit(T0.toString(), a(day(0), Profile.FULL, Outcome.COMPLETE), a(day(9), Profile.FULL, Outcome.INCOMPLETE));
    assertThat(MasteryRules.nextRevisionDue(u)).contains(day(10));
  }

  @Test
  void afterAFailureTheClimbStartsAgainFromTheFirstInterval() {
    UnitProgress u =
        unit(
            T0.toString(),
            a(day(0), Profile.FULL, Outcome.COMPLETE),
            a(day(1), Profile.FULL, Outcome.COMPLETE),
            a(day(4), Profile.FULL, Outcome.INCORRECT),
            a(day(5), Profile.FULL, Outcome.COMPLETE));
    assertThat(MasteryRules.nextRevisionDue(u)).contains(day(8));
  }

  @Test
  void aCompleteBeforeAnyEarlierFailureWasDueStillCountsAsPracticeOnly() {
    UnitProgress u =
        unit(
            T0.toString(),
            a(day(0), Profile.FULL, Outcome.COMPLETE),
            a(day(5), Profile.FULL, Outcome.INCORRECT),
            a(day(5).plusSeconds(60), Profile.FULL, Outcome.COMPLETE));
    assertThat(MasteryRules.nextRevisionDue(u)).contains(day(6));
  }

  @Test
  void quickAndStressAttemptsNeverChangeTheSchedule() {
    UnitProgress base =
        unit(T0.toString(), a(day(0), Profile.FULL, Outcome.COMPLETE), a(day(1), Profile.FULL, Outcome.COMPLETE));
    UnitProgress noisy =
        unit(
            T0.toString(),
            a(day(0), Profile.FULL, Outcome.COMPLETE),
            a(day(1), Profile.QUICK, Outcome.INCORRECT),
            a(day(1), Profile.FULL, Outcome.COMPLETE),
            a(day(2), Profile.STRESS, Outcome.INCORRECT),
            a(day(3), Profile.QUICK, Outcome.COMPLETE));
    assertThat(MasteryRules.nextRevisionDue(noisy)).isEqualTo(MasteryRules.nextRevisionDue(base));
  }

  @Test
  void revisionDueUsesAnInclusiveBoundary() {
    UnitProgress u = full(Outcome.COMPLETE, 0);
    assertThat(MasteryRules.revisionDue(u, day(1).minusSeconds(1))).isFalse();
    assertThat(MasteryRules.revisionDue(u, day(1))).isTrue();
    assertThat(MasteryRules.revisionDue(u, day(100))).isTrue();
    assertThat(MasteryRules.revisionDue(UnitProgress.empty(), day(100))).isFalse();
  }

  // ---- properties over seeded random histories

  private static List<Attempt> randomHistory(Random random, boolean distinctTimes) {
    int n = random.nextInt(14);
    List<Attempt> attempts = new ArrayList<>();
    long seconds = 0;
    for (int i = 0; i < n; i++) {
      seconds += distinctTimes ? 1 + random.nextInt(60 * 60 * 24 * 40) : random.nextInt(60 * 60 * 24 * 40);
      Profile p = Profile.values()[random.nextInt(3)];
      Outcome o = Outcome.values()[random.nextInt(3)];
      attempts.add(a(T0.plusSeconds(seconds), p, o));
    }
    return attempts;
  }

  private static UnitProgress of(List<Attempt> attempts) {
    return new UnitProgress(T0.toString(), 0, false, attempts);
  }

  @Test
  void theScheduleDoesNotDependOnTheRecordingOrder() {
    Random random = new Random(20261228L);
    for (int i = 0; i < 2000; i++) {
      List<Attempt> attempts = randomHistory(random, true);
      UnitProgress expected = of(attempts);
      List<Attempt> shuffled = new ArrayList<>(attempts);
      Collections.shuffle(shuffled, random);
      UnitProgress other = of(shuffled);
      assertThat(MasteryRules.nextRevisionDue(other)).isEqualTo(MasteryRules.nextRevisionDue(expected));
      assertThat(MasteryRules.status(other)).isEqualTo(MasteryRules.status(expected));
      assertThat(MasteryRules.stressResult(other)).isEqualTo(MasteryRules.stressResult(expected));
    }
  }

  @Test
  void aScheduleExistsExactlyWhenSomeFullAttemptCompleted() {
    Random random = new Random(1L);
    for (int i = 0; i < 2000; i++) {
      List<Attempt> attempts = randomHistory(random, false);
      boolean anyFullComplete =
          attempts.stream().anyMatch(x -> x.profile() == Profile.FULL && x.outcome() == Outcome.COMPLETE);
      assertThat(MasteryRules.nextRevisionDue(of(attempts)).isPresent()).isEqualTo(anyFullComplete);
    }
  }

  @Test
  void theDueTimeIsOneToThirtyFiveDaysAfterSomeFullAttemptAndNeverBeforeTheFirstCompletion() {
    Random random = new Random(2L);
    for (int i = 0; i < 2000; i++) {
      List<Attempt> attempts = randomHistory(random, false);
      Optional<Instant> due = MasteryRules.nextRevisionDue(of(attempts));
      if (due.isEmpty()) {
        continue;
      }
      Instant firstComplete =
          attempts.stream()
              .filter(x -> x.profile() == Profile.FULL && x.outcome() == Outcome.COMPLETE)
              .map(Attempt::instant)
              .min(Instant::compareTo)
              .orElseThrow();
      assertThat(due.get()).isAfterOrEqualTo(firstComplete.plus(Duration.ofDays(1)));
      boolean explained =
          attempts.stream()
              .filter(x -> x.profile() == Profile.FULL)
              .anyMatch(
                  x ->
                      MasteryRules.INTERVAL_DAYS.stream()
                          .anyMatch(d -> x.instant().plus(Duration.ofDays(d)).equals(due.get())));
      assertThat(explained).as("due must be an interval after some full attempt").isTrue();
    }
  }

  @Test
  void addingQuickOrStressAttemptsNeverChangesAnything() {
    Random random = new Random(3L);
    for (int i = 0; i < 2000; i++) {
      List<Attempt> attempts = randomHistory(random, false);
      List<Attempt> onlyFull = attempts.stream().filter(x -> x.profile() == Profile.FULL).toList();
      assertThat(MasteryRules.nextRevisionDue(of(attempts)))
          .isEqualTo(MasteryRules.nextRevisionDue(of(onlyFull)));
      boolean noFull = onlyFull.isEmpty();
      if (noFull) {
        assertThat(MasteryRules.status(of(attempts))).isNotEqualTo(UnitStatus.COMPLETE);
      }
    }
  }
}

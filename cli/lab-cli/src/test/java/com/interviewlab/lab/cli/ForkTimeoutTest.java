package com.interviewlab.lab.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.progress.Profile;
import com.interviewlab.lab.verify.Termination;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Independent Review 005, F-020: when Surefire stops the test JVM for exceeding its limit, Maven
 * itself exits (with an error), so the build looks like an ordinary failure. Real Maven showed
 * this; the learner must still be told it was a timeout, not that "the reports could not be trusted".
 */
class ForkTimeoutTest {

  private static final String SUREFIRE_LINE =
      "[ERROR] Failed to execute goal org.apache.maven.plugins:maven-surefire-plugin:3.7.0:test (default-test) on project data-structures: There was a timeout in the fork -> [Help 1]";

  @TempDir Path dir;

  private Path log(String... lines) throws IOException {
    Path log = dir.resolve("maven.log");
    Files.write(log, List.of(lines));
    return log;
  }

  private static ProcessSupervisor.Outcome ended(int exit) {
    return new ProcessSupervisor.Outcome(exit, Termination.NORMAL, Duration.ofSeconds(5));
  }

  private static final Timeouts TIMEOUTS = Timeouts.forTier(Profile.FULL, Map.of("LAB_RUN_TIMEOUT_SECONDS", "42"));

  // ---- detecting it

  @Test
  void surefiresForkTimeoutMessageIsRecognised() throws IOException {
    assertThat(MavenLog.surefireForkTimedOut(log("[INFO] building", "Surefire is going to kill self fork JVM.", SUREFIRE_LINE, "[ERROR] Help"))).isTrue();
  }

  @Test
  void anOrdinaryFailureIsNotATimeout() throws IOException {
    assertThat(MavenLog.surefireForkTimedOut(log("[ERROR] There are test failures.", "[ERROR] COMPILATION ERROR"))).isFalse();
  }

  @Test
  void aCrashOfTheForkIsNotATimeout() throws IOException {
    assertThat(MavenLog.surefireForkTimedOut(log("[ERROR] The forked VM terminated without properly saying goodbye. VM crash or System.exit called?"))).isFalse();
  }

  @Test
  void aMissingOrBinaryLogIsNotATimeoutAndDoesNotThrow() throws IOException {
    assertThat(MavenLog.surefireForkTimedOut(dir.resolve("none.log"))).isFalse();
    Path binary = dir.resolve("binary.log");
    Files.write(binary, new byte[] {(byte) 0xff, (byte) 0xfe, 0, 1, 2, (byte) 0x80});
    assertThat(MavenLog.surefireForkTimedOut(binary)).isFalse();
  }

  @Test
  void aHugeLogIsReadOnlyUpToABound() throws IOException {
    Path big = dir.resolve("big.log");
    try (var writer = Files.newBufferedWriter(big)) {
      for (int i = 0; i < MavenLog.MAX_LINES + 10; i++) {
        writer.write("[INFO] noise " + i + "\n");
      }
      writer.write(SUREFIRE_LINE + "\n");
    }
    assertThat(MavenLog.surefireForkTimedOut(big)).as("the line is beyond the bound, so it is not read").isFalse();
    Path early = dir.resolve("early.log");
    try (var writer = Files.newBufferedWriter(early)) {
      writer.write(SUREFIRE_LINE + "\n");
      for (int i = 0; i < MavenLog.MAX_LINES + 10; i++) {
        writer.write("[INFO] noise " + i + "\n");
      }
    }
    assertThat(MavenLog.surefireForkTimedOut(early)).isTrue();
  }

  // ---- what the runner makes of a finished build

  @Test
  void aBuildThatFailedBecauseTheForkTimedOutIsATimedOutRun() throws IOException {
    ProcessSupervisor.Outcome outcome = ended(1);
    Termination t = ProcessMavenRunner.terminationOf(outcome, log(SUREFIRE_LINE), TIMEOUTS);
    assertThat(t.kind()).isEqualTo(Termination.Kind.TIMED_OUT);
    assertThat(t.detail()).contains("42 s").contains("test JVM");
  }

  @Test
  void aBuildThatFailedForAnotherReasonStaysNormal() throws IOException {
    assertThat(ProcessMavenRunner.terminationOf(ended(1), log("[ERROR] COMPILATION ERROR"), TIMEOUTS)).isEqualTo(Termination.NORMAL);
  }

  @Test
  void aBuildThatSucceededIsNeverRelabelled() throws IOException {
    assertThat(ProcessMavenRunner.terminationOf(ended(0), log(SUREFIRE_LINE), TIMEOUTS)).isEqualTo(Termination.NORMAL);
  }

  @Test
  void aBuildThatTheSupervisorAlreadyStoppedKeepsItsOwnReason() throws IOException {
    Termination stopped = Termination.timedOut("stopped after 9 s");
    ProcessSupervisor.Outcome outcome = new ProcessSupervisor.Outcome(143, stopped, Duration.ofSeconds(9));
    assertThat(ProcessMavenRunner.terminationOf(outcome, log(SUREFIRE_LINE), TIMEOUTS)).isEqualTo(stopped);
    Termination cancelled = Termination.cancelled("interrupted");
    assertThat(ProcessMavenRunner.terminationOf(new ProcessSupervisor.Outcome(143, cancelled, Duration.ZERO), log(SUREFIRE_LINE), TIMEOUTS))
        .isEqualTo(cancelled);
  }
}

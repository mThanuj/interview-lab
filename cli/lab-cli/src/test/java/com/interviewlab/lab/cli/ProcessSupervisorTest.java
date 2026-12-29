package com.interviewlab.lab.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.interviewlab.lab.verify.Termination;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Independent Review 005, F-020: a child process that never ends is stopped, with everything it
 * started, and the outcome says why. These run real POSIX processes; the limits are short only to
 * keep the tests quick, and every assertion about elapsed time has a very large margin, so a slow
 * machine cannot fail them.
 */
@org.junit.jupiter.api.Timeout(value = 3, unit = java.util.concurrent.TimeUnit.MINUTES)
class ProcessSupervisorTest {

  private static final Duration SHORT = Duration.ofSeconds(1);
  private static final Duration GRACE = Duration.ofSeconds(2);
  /** Far above anything a loaded machine needs; only guards against a supervisor that never returns. */
  private static final Duration SANE = Duration.ofSeconds(90);

  @TempDir Path dir;

  @BeforeEach
  void posixOnly() {
    assumeTrue(!System.getProperty("os.name", "").toLowerCase().contains("win"), "these tests drive sh");
  }

  private ProcessSupervisor.Outcome run(String script, Duration timeout) throws IOException {
    return ProcessSupervisor.run(List.of("sh", "-c", script), dir, dir.resolve("out.log"), timeout, GRACE);
  }

  private long waitForPid(Path file) throws Exception {
    long deadline = System.nanoTime() + SANE.toNanos();
    while (System.nanoTime() < deadline) {
      if (Files.exists(file) && !Files.readString(file).isBlank()) {
        return Long.parseLong(Files.readString(file).strip());
      }
      Thread.sleep(50);
    }
    throw new AssertionError("the child never wrote " + file);
  }

  private void assertDead(long pid) throws Exception {
    assertDead(pid, "");
  }

  private void assertDead(long pid, String context) throws Exception {
    long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
    while (System.nanoTime() < deadline) {
      if (ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false) == false) {
        return;
      }
      Thread.sleep(50);
    }
    ProcessHandle.of(pid).ifPresent(ProcessHandle::destroyForcibly); // do not leave it running after the failure
    throw new AssertionError("process " + pid + " is still alive" + context);
  }

  // ---- a process that ends by itself

  @Test
  void aProcessThatEndsIsNormalAndItsOutputIsInTheLog() throws Exception {
    ProcessSupervisor.Outcome o = run("echo hello; echo oops >&2", Duration.ofSeconds(60));
    assertThat(o.exitCode()).isZero();
    assertThat(o.termination()).isEqualTo(Termination.NORMAL);
    assertThat(Files.readString(dir.resolve("out.log"))).contains("hello").contains("oops");
  }

  @Test
  void theExitCodeOfAFailingProcessIsPassedThroughAndIsNotATimeout() throws Exception {
    ProcessSupervisor.Outcome o = run("exit 7", Duration.ofSeconds(60));
    assertThat(o.exitCode()).isEqualTo(7);
    assertThat(o.termination().normal()).isTrue();
  }

  @Test
  void aProcessThatTakesLongerThanOneTickButWithinTheLimitIsNotStopped() throws Exception {
    ProcessSupervisor.Outcome o = run("sleep 1; echo done", Duration.ofSeconds(60));
    assertThat(o.termination().normal()).isTrue();
    assertThat(o.exitCode()).isZero();
    assertThat(o.elapsed()).isGreaterThanOrEqualTo(Duration.ofMillis(900));
  }

  // ---- a process that never ends

  @Test
  void aProcessThatNeverEndsIsStoppedAndSaidToHaveTimedOut() throws Exception {
    Path pidFile = dir.resolve("pid");
    ProcessSupervisor.Outcome o = run("echo $$ > pid; echo started; sleep 600", SHORT);
    assertThat(o.termination().kind()).isEqualTo(Termination.Kind.TIMED_OUT);
    assertThat(o.termination().detail()).contains("1 s");
    assertThat(o.elapsed()).isLessThan(SANE);
    assertDead(waitForPid(pidFile));
    assertThat(Files.readString(dir.resolve("out.log"))).contains("started");
  }

  @Test
  void aProcessThatHonoursTheTerminateSignalIsNotMadeToWaitForTheGrace() throws Exception {
    Duration longGrace = Duration.ofSeconds(120);
    ProcessSupervisor.Outcome o = ProcessSupervisor.run(List.of("sh", "-c", "sleep 600"), dir, dir.resolve("out.log"), SHORT, longGrace);
    assertThat(o.termination().kind()).isEqualTo(Termination.Kind.TIMED_OUT);
    assertThat(o.elapsed()).as("a polite stop returns as soon as the process is gone").isLessThan(longGrace.dividedBy(2));
  }

  @Test
  void aProcessThatIgnoresTheTerminateSignalIsKilledAfterTheGrace() throws Exception {
    Path pidFile = dir.resolve("pid");
    ProcessSupervisor.Outcome o = run("trap '' TERM; echo $$ > pid; while :; do sleep 1; done", SHORT);
    assertThat(o.termination().kind()).isEqualTo(Termination.Kind.TIMED_OUT);
    assertThat(o.elapsed()).isGreaterThanOrEqualTo(Duration.ofMillis(900));
    assertDead(waitForPid(pidFile));
  }

  @Test
  void aProcessThatHandlesTheTerminateSignalIsGivenTheGraceToCleanUp() throws Exception {
    // SIGTERM first and SIGKILL only after the grace: a process that cleans up on SIGTERM gets to do it.
    // The clean-up takes half a second (well within the 2 s grace), so it can only finish if the
    // supervisor really waits; an immediate kill lands a few milliseconds after SIGTERM.
    ProcessSupervisor.Outcome o =
        run("trap 'sleep 0.5; echo cleaned > cleaned; exit 0' TERM; while :; do sleep 0.1; done", Duration.ofSeconds(3));
    assertThat(o.termination().kind()).isEqualTo(Termination.Kind.TIMED_OUT);
    assertThat(dir.resolve("cleaned")).as("the process was asked to terminate and given time before being killed").exists();
  }

  @Test
  void everyProcessItStartedIsStoppedToo_evenOnesThatIgnoreTerminate() throws Exception {
    Path child = dir.resolve("child");
    Path grandchild = dir.resolve("grandchild");
    String script =
        "trap '' TERM; (trap '' TERM; sleep 600 & echo $! > grandchild; wait) & echo $! > child; wait";
    ProcessSupervisor.Outcome o = run(script, SHORT);
    assertThat(o.termination().kind()).isEqualTo(Termination.Kind.TIMED_OUT);
    assertDead(waitForPid(child));
    assertDead(waitForPid(grandchild));
  }

  @Test
  void aTimeoutLeavesNoRunningProcessEvenForAFastExitingParent() throws Exception {
    // The parent ends on TERM at once; the orphan it leaves must still be found through the earlier snapshot.
    Path orphan = dir.resolve("orphan");
    ProcessSupervisor.Outcome o = run("(trap '' TERM; sleep 600 & echo $! > orphan; wait) & wait", SHORT);
    assertThat(o.termination().kind()).isEqualTo(Termination.Kind.TIMED_OUT);
    assertDead(waitForPid(orphan));
  }

  // ---- cancellation

  @Test
  void interruptingTheWaitingThreadCancelsAndCleansUpAndKeepsTheInterruptFlag() throws Exception {
    Path pidFile = dir.resolve("pid");
    AtomicReference<ProcessSupervisor.Outcome> outcome = new AtomicReference<>();
    AtomicReference<Boolean> flag = new AtomicReference<>();
    Thread worker =
        new Thread(
            () -> {
              try {
                outcome.set(ProcessSupervisor.run(
                    List.of("sh", "-c", "trap '' TERM; echo $$ > pid; while :; do sleep 1; done"),
                    dir, dir.resolve("out.log"), Duration.ofMinutes(30), GRACE));
              } catch (IOException e) {
                throw new AssertionError(e);
              }
              flag.set(Thread.currentThread().isInterrupted());
            });
    worker.start();
    long pid = waitForPid(pidFile);
    worker.interrupt();
    worker.join(SANE.toMillis());
    assertThat(worker.isAlive()).isFalse();
    assertThat(outcome.get().termination().kind()).isEqualTo(Termination.Kind.CANCELLED);
    assertThat(flag.get()).as("the interrupt is not swallowed").isTrue();
    assertDead(pid);
  }

  @Test
  void aThreadInterruptedBeforeItStartsCancelsWithoutLeavingAProcess() throws Exception {
    Thread.currentThread().interrupt();
    try {
      ProcessSupervisor.Outcome o = run("echo $$ > pid; sleep 600", Duration.ofSeconds(60));
      assertThat(o.termination().kind()).isEqualTo(Termination.Kind.CANCELLED);
      assertThat(Thread.currentThread().isInterrupted()).isTrue();
    } finally {
      Thread.interrupted();
    }
    assertThat(dir.resolve("out.log")).as("an interrupted thread starts no build at all").doesNotExist();
    Path pidFile = dir.resolve("pid");
    if (Files.exists(pidFile) && !Files.readString(pidFile).isBlank()) {
      assertDead(Long.parseLong(Files.readString(pidFile).strip()));
    }
  }

  @Test
  void killingTheCliItselfStopsTheProcessesItSupervises() throws Exception {
    Path pidFile = dir.resolve("pid");
    Path log = dir.resolve("main.log");
    String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    Process cli =
        new ProcessBuilder(javaBin, "-cp", System.getProperty("java.class.path"), SupervisorMain.class.getName(), log.toString(),
            "trap '' TERM; echo $$ > pid; while :; do sleep 1; done")
            .directory(dir.toFile())
            .redirectErrorStream(true)
            .redirectOutput(dir.resolve("cli.out").toFile())
            .start();
    try {
      long pid = waitForPid(pidFile);
      cli.destroy(); // SIGTERM, like Ctrl-C or a closed terminal: the shutdown hook must clean up
      long signalled = System.nanoTime();
      assertThat(cli.waitFor(SANE.toSeconds(), java.util.concurrent.TimeUnit.SECONDS)).isTrue();
      // Seen once (2026-12-29, not reproduced since): the CLI exited at once and the child survived.
      // The temporary directory is deleted afterwards, so the failure message carries the evidence.
      Path cliOut = dir.resolve("cli.out");
      String context =
          "; the CLI exited with " + cli.exitValue() + " " + Duration.ofNanos(System.nanoTime() - signalled).toMillis()
              + " ms after SIGTERM (its grace is 5000 ms); its output: [" + (Files.exists(cliOut) ? Files.readString(cliOut).strip() : "none") + "]";
      assertDead(pid, context);
    } finally {
      cli.destroyForcibly();
    }
  }

  @Test
  void aTerminationThatArrivesWhileTheBuildIsStillStartingStillStopsIt() throws Exception {
    // The child signals the CLI as its very first action, so SIGTERM lands while the CLI may still be
    // inside Process.start() (seen in CI: the CLI exited in about 0.3 s and the child survived).
    Path pidFile = dir.resolve("pid");
    String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    Process cli =
        new ProcessBuilder(javaBin, "-cp", System.getProperty("java.class.path"), SupervisorMain.class.getName(),
            dir.resolve("main.log").toString(), "echo $$ > pid; kill -TERM $PPID; trap '' TERM; while :; do sleep 1; done")
            .directory(dir.toFile())
            .redirectErrorStream(true)
            .redirectOutput(dir.resolve("cli.out").toFile())
            .start();
    try {
      long pid = waitForPid(pidFile);
      assertThat(cli.waitFor(SANE.toSeconds(), java.util.concurrent.TimeUnit.SECONDS)).isTrue();
      Path cliOut = dir.resolve("cli.out");
      assertDead(pid, "; the CLI exited with " + cli.exitValue() + "; its output: [" + (Files.exists(cliOut) ? Files.readString(cliOut).strip() : "none") + "]");
    } finally {
      cli.destroyForcibly();
    }
  }

  // ---- invalid use and failures to start

  @Test
  void aLimitOfZeroOrLessIsRefused() {
    assertThatThrownBy(() -> run("true", Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> run("true", Duration.ofSeconds(-1))).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> ProcessSupervisor.run(List.of(), dir, dir.resolve("x.log"), SHORT, GRACE)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aProgramThatCannotBeStartedIsAnIoErrorNotATimeout() {
    assertThatThrownBy(() -> ProcessSupervisor.run(List.of(dir.resolve("no-such-program").toString()), dir, dir.resolve("x.log"), SHORT, GRACE))
        .isInstanceOf(IOException.class);
  }

  @Test
  void theLogDirectoryIsCreated() throws Exception {
    Path log = dir.resolve("deep/er/out.log");
    ProcessSupervisor.Outcome o = ProcessSupervisor.run(List.of("sh", "-c", "echo hi"), dir, log, Duration.ofSeconds(60), GRACE);
    assertThat(o.exitCode()).isZero();
    assertThat(Files.readString(log)).contains("hi");
  }
}

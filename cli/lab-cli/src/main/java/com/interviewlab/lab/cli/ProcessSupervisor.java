package com.interviewlab.lab.cli;

import com.interviewlab.lab.verify.Termination;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Runs a child process with a time limit and makes sure that nothing it started outlives the call
 * (Independent Review 005, F-020).
 *
 * <p>A build tool starts further processes (Maven starts the test JVM), and a learner's code can
 * make any of them hang, so stopping only the direct child is not enough. When the limit passes, the
 * thread is interrupted, or the CLI itself is terminated, the supervisor takes a snapshot of the
 * child and all its descendants <em>before</em> stopping anything (a descendant is no longer
 * reachable from its parent once the parent has died), asks them all to terminate, waits {@code
 * grace}, and then kills whichever is still alive, including processes that ignore the polite
 * request. The outcome says whether the process ended by itself, ran out of time, or was cancelled;
 * it never says anything about the code being tested.
 */
final class ProcessSupervisor {

  /** What happened: Maven's (or the killed process's) exit code, how it ended, and how long it took. */
  record Outcome(int exitCode, Termination termination, Duration elapsed) {}

  private static final Duration KILL_WAIT = Duration.ofSeconds(10);

  private ProcessSupervisor() {}

  /**
   * Runs {@code command} in {@code directory}, with standard output and error written to {@code log}.
   *
   * @throws IOException if the program cannot be started or the log cannot be written
   * @throws IllegalArgumentException for an empty command or a limit that is not positive
   */
  static Outcome run(List<String> command, Path directory, Path log, Duration timeout, Duration grace) throws IOException {
    if (command.isEmpty() || timeout.isNegative() || timeout.isZero() || grace.isNegative() || grace.isZero()) {
      throw new IllegalArgumentException("a command and positive timeout and grace are required");
    }
    long started = System.nanoTime();
    if (Thread.currentThread().isInterrupted()) {
      return new Outcome(-1, Termination.cancelled("interrupted before the build started"), Duration.ZERO);
    }
    if (log.getParent() != null) {
      Files.createDirectories(log.getParent());
    }
    ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).redirectOutput(log.toFile());
    // The hook exists before the child does. A termination of the CLI that arrived after the child had
    // started but before the hook was registered used to leave the build running (seen in CI: SIGTERM
    // while Process.start() was still completing). Now it either prevents the start or stops the child.
    StartGuard guard = new StartGuard();
    Thread hook = new Thread(() -> guard.stopAfterShutdownBegan(grace), "lab-stop-build-processes");
    try {
      Runtime.getRuntime().addShutdownHook(hook);
    } catch (IllegalStateException shuttingDown) {
      return new Outcome(-1, Termination.cancelled("the command line is shutting down"), since(started));
    }
    try {
      Process process = guard.start(builder);
      if (process == null) {
        return new Outcome(-1, Termination.cancelled("the command line is shutting down"), since(started));
      }
      boolean ended = process.waitFor(timeout.toNanos(), TimeUnit.NANOSECONDS);
      if (ended) {
        return new Outcome(process.exitValue(), Termination.NORMAL, since(started));
      }
      stopTree(process.toHandle(), grace);
      return new Outcome(exitValueOrUnknown(process), Termination.timedOut("stopped after " + display(timeout)), since(started));
    } catch (InterruptedException e) {
      Process process = guard.started();
      stopTree(process.toHandle(), grace);
      Thread.currentThread().interrupt();
      return new Outcome(exitValueOrUnknown(process), Termination.cancelled("interrupted"), since(started));
    } finally {
      try {
        Runtime.getRuntime().removeShutdownHook(hook);
      } catch (IllegalStateException shuttingDown) {
        // the JVM is already running the hook, which is exactly what it was for
      }
    }
  }

  /**
   * Makes starting the child and the CLI's shutdown mutually exclusive: once shutdown has begun no
   * child is started, and a shutdown that begins while the child is being started waits for the
   * start to finish and then stops it.
   */
  private static final class StartGuard {
    private Process process;
    private boolean shuttingDown;

    /** Starts the child, or returns null if the CLI is already shutting down. */
    synchronized Process start(ProcessBuilder builder) throws IOException {
      if (shuttingDown) {
        return null;
      }
      process = builder.start();
      return process;
    }

    synchronized Process started() {
      return process;
    }

    void stopAfterShutdownBegan(Duration grace) {
      Process p;
      synchronized (this) {
        shuttingDown = true;
        p = process;
      }
      if (p != null) {
        stopTree(p.toHandle(), grace);
      }
    }
  }

  private static Duration since(long startedNanos) {
    return Duration.ofNanos(System.nanoTime() - startedNanos);
  }

  private static int exitValueOrUnknown(Process process) {
    return process.isAlive() ? -1 : process.exitValue();
  }

  static String display(Duration d) {
    return d.toSeconds() >= 1 ? d.toSeconds() + " s" : d.toMillis() + " ms";
  }

  /**
   * Stops {@code root} and every descendant: terminate all, wait up to {@code grace}, then kill the
   * survivors (and anything they started in the meantime). Returns when nothing is alive or after a
   * bounded wait, and keeps any interrupt of the calling thread for its caller.
   */
  static void stopTree(ProcessHandle root, Duration grace) {
    boolean interrupted = false;
    List<ProcessHandle> all = snapshot(root);
    all.forEach(ProcessHandle::destroy);
    interrupted |= waitUntilAllDead(all, grace);
    Set<ProcessHandle> remaining = new LinkedHashSet<>();
    for (ProcessHandle handle : all) {
      if (handle.isAlive()) {
        remaining.add(handle);
        handle.descendants().forEach(remaining::add);
      }
    }
    if (!remaining.isEmpty()) {
      remaining.forEach(ProcessHandle::destroyForcibly);
      interrupted |= waitUntilAllDead(new ArrayList<>(remaining), KILL_WAIT);
    }
    if (interrupted) {
      Thread.currentThread().interrupt();
    }
  }

  private static List<ProcessHandle> snapshot(ProcessHandle root) {
    Set<ProcessHandle> all = new LinkedHashSet<>();
    root.descendants().forEach(all::add);
    all.add(root);
    return new ArrayList<>(all);
  }

  /** Waits until none of {@code handles} is alive or {@code limit} passes; true if the wait was interrupted. */
  private static boolean waitUntilAllDead(List<ProcessHandle> handles, Duration limit) {
    boolean interrupted = false;
    long deadline = System.nanoTime() + limit.toNanos();
    while (handles.stream().anyMatch(ProcessHandle::isAlive) && System.nanoTime() < deadline) {
      try {
        Thread.sleep(25);
      } catch (InterruptedException e) {
        interrupted = true;
      }
    }
    return interrupted;
  }
}

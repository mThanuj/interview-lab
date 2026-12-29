package com.interviewlab.lab.cli;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/** A separate JVM for {@link ProcessSupervisorTest}: supervises {@code sh -c <script>} until killed. */
public final class SupervisorMain {

  private SupervisorMain() {}

  public static void main(String[] args) throws Exception {
    Path log = Path.of(args[0]);
    String script = args[1];
    ProcessSupervisor.run(List.of("sh", "-c", script), log.getParent(), log, Duration.ofMinutes(10), Duration.ofSeconds(5));
  }
}

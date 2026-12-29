package com.interviewlab.lab.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.progress.Attempt;
import com.interviewlab.lab.progress.MasteryRules;
import com.interviewlab.lab.progress.Outcome;
import com.interviewlab.lab.progress.Profile;
import com.interviewlab.lab.progress.ProgressFile;
import com.interviewlab.lab.progress.ProgressStore;
import com.interviewlab.lab.progress.UnitStatus;
import com.interviewlab.lab.verify.ExpectedTest;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * End-to-end tests of the learner commands against a copy of the real curriculum and the real test
 * sources, with a fake Maven that writes the reports. They are the Independent Review 003, F-013
 * integration tests: whatever a verification produced, progress records it only as the unit, tier,
 * and run it was for.
 */
abstract class CliTestBase {

  static final String A = "DS-ARRAY-001";
  static final String B = "DS-ARRAY-002";
  static final Instant NOW = Instant.parse("2026-12-29T12:00:00Z");

  @TempDir Path repo;

  /** The {@code LAB_*} settings the commands see; tests put their own here. */
  final java.util.Map<String, String> variables = new java.util.HashMap<>();

  ByteArrayOutputStream out;
  ByteArrayOutputStream err;
  private final AtomicInteger runCounter = new AtomicInteger();

  @BeforeEach
  void copyTheRealRepositoryParts() throws IOException {
    Path real = realRepoRoot();
    for (String part : List.of("curriculum", "modules/020-data-structures/src", "reference-solutions")) {
      copy(real.resolve(part), repo.resolve(part));
    }
    Files.writeString(repo.resolve("mvnw"), "#!/bin/sh\n");
  }

  static Path realRepoRoot() {
    Path p = Path.of("").toAbsolutePath();
    while (p != null && !Files.isDirectory(p.resolve("curriculum"))) {
      p = p.getParent();
    }
    if (p == null) {
      throw new IllegalStateException("cannot find the repository root from " + Path.of("").toAbsolutePath());
    }
    return p;
  }

  static void copy(Path from, Path to) throws IOException {
    try (Stream<Path> files = Files.walk(from)) {
      for (Path f : files.toList()) {
        Path target = to.resolve(from.relativize(f).toString());
        if (Files.isDirectory(f)) {
          Files.createDirectories(target);
        } else {
          Files.createDirectories(target.getParent());
          Files.copy(f, target);
        }
      }
    }
  }

  int lab(FakeMaven maven, String stdin, String... args) {
    out = new ByteArrayOutputStream();
    err = new ByteArrayOutputStream();
    Environment env =
        new Environment(
            repo,
            repo.resolve(".lab/progress.json"),
            Clock.fixed(NOW, ZoneOffset.UTC),
            new PrintStream(out, true, StandardCharsets.UTF_8),
            new PrintStream(err, true, StandardCharsets.UTF_8),
            new BufferedReader(new StringReader(stdin)),
            maven,
            () -> "run-" + runCounter.incrementAndGet(),
            java.util.Map.copyOf(variables));
    return Lab.execute(args, env);
  }

  int lab(String... args) {
    return lab(maven(inv -> null), "", args);
  }

  String stdout() {
    return out.toString(StandardCharsets.UTF_8);
  }

  String stderr() {
    return err.toString(StandardCharsets.UTF_8);
  }

  UnitMetadata unit(String id) throws IOException {
    return UnitLoader.load(repo.resolve("curriculum")).units().stream()
        .map(UnitLoader.LoadedUnit::metadata)
        .filter(m -> m.id().equals(id))
        .findFirst()
        .orElseThrow();
  }

  FakeMaven maven(Function<MavenRunner.Invocation, FakeMaven.Run> behaviour) {
    return new FakeMaven(repo, behaviour);
  }

  /** A well-behaved Maven: runs the unit's tests for the requested tier with this outcome. */
  FakeMaven honest(String unitId, String outcome, int mavenExit) {
    return maven(
        inv -> {
          try {
            return new FakeMaven.Run(inv.mode(), inv.runId(), FakeMaven.planOf(unit(unitId), repo, inv.mode()), outcome, mavenExit);
          } catch (IOException e) {
            throw new IllegalStateException(e);
          }
        });
  }

  ProgressFile progress() {
    return new ProgressStore(repo.resolve(".lab/progress.json"), Clock.fixed(NOW, ZoneOffset.UTC)).load();
  }

}

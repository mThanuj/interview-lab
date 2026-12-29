package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Independent Review 007, F-022: two builds of the same output never run at once. */
class OutputLockTest {

  @TempDir Path tmp;
  Path repo;
  Path out;

  @BeforeEach
  void setUp() throws IOException {
    repo = RepoFixture.create(tmp.resolve("repo")).root();
    out = tmp.resolve("site");
  }

  private OutputDirectory.Target target(Path output) throws IOException {
    return OutputDirectory.resolve(repo, output);
  }

  private static List<String> leftovers(Path parent) throws IOException {
    return TestTrees.names(parent).stream().filter(n -> n.contains(".build-") || n.contains(".old-")).toList();
  }

  @Test
  void aBuildIsRefusedWhileAnotherHoldsTheOutputAndNothingIsTouched() throws Exception {
    OutputDirectory.replace(target(out), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "v1"));
    List<String> before = TestTrees.describe(tmp);
    try (OutputLock held = OutputLock.acquire(target(out))) {
      assertThat(held).isNotNull();
      assertThatThrownBy(() -> OutputDirectory.replace(target(out), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "v2")))
          .isInstanceOf(OutputBusyException.class)
          .hasMessageContaining("another build")
          .hasMessageContaining(out.getFileName().toString());
      assertThat(TestTrees.describe(tmp)).as("a refused build writes nothing, not even a stage").isEqualTo(before);
    }
  }

  @Test
  void theLockIsReleasedWhenTheBuildSucceedsAndWhenItFails() throws Exception {
    OutputDirectory.replace(target(out), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "v1"));
    assertThatThrownBy(() -> OutputDirectory.replace(target(out), NioFileOps.INSTANCE, stage -> { throw new IOException("boom"); }))
        .hasMessage("boom");
    OutputDirectory.replace(target(out), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "v3"));
    assertThat(out.resolve("index.html")).hasContent("index v3");
    assertThatThrownBy(() -> OutputDirectory.replace(target(out), NioFileOps.INSTANCE, stage -> { throw new IllegalStateException("bug"); }))
        .isInstanceOf(IllegalStateException.class);
    try (OutputLock again = OutputLock.acquire(target(out))) {
      assertThat(again).as("the lock is free after a build that threw a runtime exception").isNotNull();
    }
  }

  @Test
  void theLockFileIsKeptBetweenBuildsBecauseDeletingItWouldRaceWithTheNextBuild() throws Exception {
    OutputDirectory.replace(target(out), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "v1"));
    assertThat(TestTrees.names(tmp)).containsExactlyInAnyOrder("repo", "site", ".site.lock");
    OutputDirectory.replace(target(out), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "v2"));
    assertThat(TestTrees.names(tmp)).containsExactlyInAnyOrder("repo", "site", ".site.lock");
  }

  @Test
  void differentOutputsDoNotBlockEachOther() throws Exception {
    try (OutputLock held = OutputLock.acquire(target(tmp.resolve("one")))) {
      assertThat(held).isNotNull();
      OutputDirectory.replace(target(tmp.resolve("two")), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "v1"));
      assertThat(tmp.resolve("two/index.html")).hasContent("index v1");
    }
  }

  @Test
  void spellingVariantsOfAnOutputNameShareOneLockSoTheyCannotBeBuiltAtOnce() throws Exception {
    try (OutputLock held = OutputLock.acquire(target(tmp.resolve("site")))) {
      assertThat(held).isNotNull();
      assertThatThrownBy(() -> OutputLock.acquire(target(tmp.resolve("SITE")))).isInstanceOf(OutputBusyException.class);
    }
    assertThat(TestTrees.names(tmp)).contains(".site.lock").doesNotContain(".SITE.lock");
  }

  @Test
  void aSymbolicLinkAliasOfTheParentSharesTheLockOfTheRealOne() throws Exception {
    Path real = Files.createDirectories(tmp.resolve("real"));
    Path alias = tmp.resolve("alias");
    try {
      Files.createSymbolicLink(alias, real);
    } catch (UnsupportedOperationException | IOException e) {
      org.junit.jupiter.api.Assumptions.abort("symbolic links are not available here");
    }
    try (OutputLock held = OutputLock.acquire(target(real.resolve("site")))) {
      assertThat(held).isNotNull();
      assertThatThrownBy(() -> OutputLock.acquire(target(alias.resolve("site")))).isInstanceOf(OutputBusyException.class);
    }
  }

  @Test
  void whileOneBuildIsRunningEveryOtherBuildOfTheSameOutputIsRefusedAndTheRunningOneCompletes() throws Exception {
    OutputDirectory.replace(target(out), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "v1"));
    CountDownLatch inside = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    ExecutorService pool = Executors.newSingleThreadExecutor();
    try {
      Future<List<String>> running =
          pool.submit(
              () ->
                  OutputDirectory.replace(
                      target(out),
                      NioFileOps.INSTANCE,
                      stage -> {
                        OutputReplacementTest.site(NioFileOps.INSTANCE, "v2").into(stage);
                        inside.countDown();
                        try {
                          assertThat(release.await(30, TimeUnit.SECONDS)).isTrue();
                        } catch (InterruptedException e) {
                          Thread.currentThread().interrupt();
                          throw new IOException(e);
                        }
                      }));
      assertThat(inside.await(30, TimeUnit.SECONDS)).isTrue();
      for (int i = 0; i < 7; i++) {
        assertThatThrownBy(() -> OutputDirectory.replace(target(out), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "other")))
            .isInstanceOf(OutputBusyException.class);
      }
      assertThat(out.resolve("index.html")).as("the old site is still served while the new one is built").hasContent("index v1");
      release.countDown();
      running.get(30, TimeUnit.SECONDS);
    } finally {
      release.countDown();
      pool.shutdownNow();
    }
    assertThat(out.resolve("index.html")).hasContent("index v2");
    assertThat(leftovers(tmp)).isEmpty();
  }

  @Test
  void manyThreadsBuildingTheSameOutputAtOnceLeaveOneCompleteSiteAndNothingElse() throws Exception {
    int threads = 8;
    int rounds = 6;
    OutputDirectory.replace(target(out), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "start"));
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    CountDownLatch go = new CountDownLatch(1);
    List<Future<Integer>> results = new ArrayList<>();
    try {
      for (int t = 0; t < threads; t++) {
        String version = "t" + t;
        results.add(
            pool.submit(
                () -> {
                  assertThat(go.await(30, TimeUnit.SECONDS)).isTrue();
                  int built = 0;
                  for (int r = 0; r < rounds; r++) {
                    try {
                      OutputDirectory.replace(target(out), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, version));
                      built++;
                    } catch (OutputBusyException busy) {
                      // allowed: someone else is building
                    }
                  }
                  return built;
                }));
      }
      go.countDown();
      int totalBuilt = 0;
      for (Future<Integer> result : results) {
        totalBuilt += result.get(60, TimeUnit.SECONDS);
      }
      assertThat(totalBuilt).as("at least one build succeeded").isGreaterThan(0);
    } finally {
      pool.shutdownNow();
    }
    List<String> tree = TestTrees.describe(out);
    List<String> candidates = new ArrayList<>();
    for (int t = 0; t < threads; t++) {
      Path clean = tmp.resolve("clean-t" + t);
      OutputDirectory.replace(target(clean), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "t" + t));
      candidates.addAll(List.of(String.join("\n", TestTrees.describe(clean))));
    }
    assertThat(candidates).as("the output is exactly one build's site, never a mixture").contains(String.join("\n", tree));
    assertThat(leftovers(tmp)).isEmpty();
  }

  /**
   * Resolution happens before the lock, so it can run while another build swaps the output (the output
   * is missing for the span of two renames). It must answer, never fail, because of that.
   */
  @Test
  void resolvingWhileAnotherBuildMovesTheOutputAwayAndBackNeverFails() throws Exception {
    Path site = Files.createDirectories(tmp.resolve("site"));
    Files.writeString(site.resolve(OutputDirectory.MARKER), "");
    Path aside = tmp.resolve(".site.old-aaaaaaaaaaaa");
    Path expected = tmp.toRealPath().resolve("site");
    java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean();
    ExecutorService pool = Executors.newSingleThreadExecutor();
    Future<?> mover =
        pool.submit(
            () -> {
              while (!stop.get()) {
                Files.move(site, aside, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                Files.move(aside, site, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
              }
              return null;
            });
    try {
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
      int resolved = 0;
      while (System.nanoTime() < deadline) {
        assertThat(OutputDirectory.resolve(repo, site).canonicalOut()).isEqualTo(expected);
        resolved++;
      }
      assertThat(resolved).as("the loop really ran").isGreaterThan(100);
    } finally {
      stop.set(true);
      mover.get(30, TimeUnit.SECONDS);
      pool.shutdownNow();
    }
  }

  /** The check just before the swap, not only the one before the lock: building takes time. */
  @Test
  void aParentThatBecomesASymbolicLinkWhileTheSiteIsBeingBuiltIsRefusedBeforeTheSwap() throws Exception {
    Path parent = Files.createDirectories(tmp.resolve("real"));
    Path elsewhere = Files.createDirectories(tmp.resolve("elsewhere"));
    OutputDirectory.Target resolved = target(parent.resolve("site"));
    Path moved = tmp.resolve("moved");
    assertThatThrownBy(
            () ->
                OutputDirectory.replace(
                    resolved,
                    NioFileOps.INSTANCE,
                    stage -> {
                      Files.move(parent, moved);
                      try {
                        Files.createSymbolicLink(parent, elsewhere);
                      } catch (UnsupportedOperationException e) {
                        org.junit.jupiter.api.Assumptions.abort("symbolic links are not available here");
                      }
                    }))
        .isInstanceOf(UnsafeOutputException.class)
        .hasMessageContaining("changed");
    assertThat(elsewhere).as("nothing was swapped in through the link").isEmptyDirectory();
    assertThat(moved.resolve("site")).doesNotExist();
  }

  @Test
  void aParentThatBecameASymbolicLinkAfterResolutionIsRefusedAndNothingIsWrittenThroughIt() throws Exception {
    Path parent = Files.createDirectories(tmp.resolve("real"));
    Path elsewhere = Files.createDirectories(tmp.resolve("elsewhere"));
    OutputDirectory.Target resolved = target(parent.resolve("site"));
    Path moved = Files.move(parent, tmp.resolve("moved"));
    try {
      Files.createSymbolicLink(parent, elsewhere);
    } catch (UnsupportedOperationException | IOException e) {
      org.junit.jupiter.api.Assumptions.abort("symbolic links are not available here");
    }
    assertThatThrownBy(() -> OutputDirectory.replace(resolved, NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "v1")))
        .isInstanceOf(UnsafeOutputException.class)
        .hasMessageContaining("changed");
    assertThat(elsewhere).as("nothing was written through the link").isEmptyDirectory();
    assertThat(moved).isEmptyDirectory();
  }
}

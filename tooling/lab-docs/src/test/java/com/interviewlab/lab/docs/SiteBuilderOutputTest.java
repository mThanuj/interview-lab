package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Phase 5, Task 6: what the pipeline does to the output directory. The replacement protocol itself is
 * tested with {@link OutputDirectory}; here the pipeline must use it, and must write only after every
 * check has passed.
 */
class SiteBuilderOutputTest {

  @TempDir Path tmp;
  private BuildFixture fixture;
  private Path out;

  @BeforeEach
  void setUp() throws Exception {
    fixture = BuildFixture.create(tmp.resolve("repo"));
    out = tmp.resolve("site");
  }

  /** Copies a directory tree, leaving out {@code .git}, so a second checkout can be made at another path. */
  static void copyRepository(Path from, Path to) throws IOException {
    try (Stream<Path> walk = Files.walk(from)) {
      for (Path source : walk.toList()) {
        Path relative = from.relativize(source);
        if (relative.toString().equals(".git") || relative.startsWith(".git")) {
          continue;
        }
        Path target = to.resolve(relative.toString());
        if (Files.isDirectory(source)) {
          Files.createDirectories(target);
        } else {
          Files.createDirectories(target.getParent());
          Files.copy(source, target);
        }
      }
    }
  }

  private static List<String> leftovers(Path parent) throws IOException {
    try (Stream<Path> entries = Files.list(parent)) {
      return entries.map(p -> p.getFileName().toString()).filter(n -> n.startsWith(".")).sorted().toList();
    }
  }

  // ---- fail closed

  @Test
  void aBuildThatFailsItsChecksLeavesThePreviousPortalByteForByteAndNothingBesideIt() throws Exception {
    fixture.build(out);
    List<String> before = TestTrees.describe(out);
    List<String> beside = TestTrees.names(tmp);
    fixture.write("docs/a.md", "# A\n\n[x](missing.md)\n");
    BuildReport report = fixture.build(out);
    assertThat(report.violations()).extracting(Violation::code).contains("BROKEN_LINK");
    assertThat(report.out()).isNull();
    assertThat(TestTrees.describe(out)).isEqualTo(before);
    assertThat(TestTrees.names(tmp)).isEqualTo(beside);
    assertThat(leftovers(tmp)).containsExactly(".site.lock");
  }

  @Test
  void aSuccessfulSecondBuildReplacesThePortalAndLeavesNothingBesideIt() throws Exception {
    fixture.build(out);
    fixture.write("docs/new-page.md", "# New page\n\nzanzibarnew\n");
    BuildReport report = fixture.build(out);
    assertThat(report.violations()).isEmpty();
    assertThat(out.resolve("docs/new-page.html")).isRegularFile();
    assertThat(BuildFixture.read(out.resolve("assets/search-index.js"))).contains("zanzibarnew");
    assertThat(leftovers(tmp)).containsExactly(".site.lock");
  }

  @Test
  void aBuildIsRefusedIntoADirectoryThePortalDidNotWrite() throws Exception {
    Files.createDirectories(out);
    Files.writeString(out.resolve("mine.txt"), "mine");
    List<String> before = TestTrees.describe(out);
    assertThatThrownBy(() -> fixture.build(out)).isInstanceOf(UnsafeOutputException.class).hasMessageContaining("not written by the portal");
    assertThat(TestTrees.describe(out)).isEqualTo(before);
  }

  // ---- failures while writing

  @Test
  void aWriteFailureKeepsThePreviousPortalAndSaysSo() throws Exception {
    fixture.build(out);
    List<String> before = TestTrees.describe(out);
    fixture.write("docs/new-page.md", "# New page\n");
    FaultOps failing = FaultOps.failing(op -> op.kind() == FaultOps.Kind.WRITE && op.path().endsWith("new-page.html"));
    assertThatThrownBy(() -> SiteBuilder.build(fixture.root, out, BuildFixture.COMMANDS, BuildOptions.DEFAULT, failing)).isInstanceOf(IOException.class).hasMessageContaining("injected fault");
    assertThat(TestTrees.describe(out)).isEqualTo(before);
    assertThat(leftovers(tmp)).containsExactly(".site.lock");
  }

  @Test
  void aFailureToPutTheNewSiteInPlaceWithTheOldOneRestoredStillMeansTheOldOneIsWhereItWas() throws Exception {
    fixture.build(out);
    List<String> before = TestTrees.describe(out);
    FaultOps failing = FaultOps.failing(op -> op.kind() == FaultOps.Kind.RENAME && op.path().getFileName().toString().contains(".build-"));
    assertThatThrownBy(() -> SiteBuilder.build(fixture.root, out, BuildFixture.COMMANDS, BuildOptions.DEFAULT, failing)).isInstanceOf(IOException.class);
    assertThat(TestTrees.describe(out)).isEqualTo(before);
  }

  @Test
  void aLeftoverThatCannotBeDeletedIsAWarningInTheReport() throws Exception {
    fixture.build(out);
    FaultOps failing = FaultOps.failing(op -> op.kind() == FaultOps.Kind.DELETE_TREE && op.path().getFileName().toString().contains(".old-"));
    BuildReport report = SiteBuilder.build(fixture.root, out, BuildFixture.COMMANDS, BuildOptions.DEFAULT, failing);
    assertThat(report.violations()).isEmpty();
    assertThat(report.out()).isEqualTo(out.toRealPath());
    assertThat(report.warnings()).singleElement().satisfies(w -> assertThat(w).contains("could not be deleted").contains(".old-"));
    assertThat(out.resolve("index.html")).isRegularFile();
  }

  @Test
  void theBuildGoesThroughTheFileOpsItIsGiven() throws Exception {
    FaultOps counting = FaultOps.never();
    SiteBuilder.build(fixture.root, out, BuildFixture.COMMANDS, BuildOptions.DEFAULT, counting);
    assertThat(counting.operations()).isGreaterThan(20);
    assertThat(counting.seen()).filteredOn(op -> op.kind() == FaultOps.Kind.WRITE).extracting(op -> op.path().getFileName().toString()).contains("index.html", "provenance.json", "style.css", "search.js", "search-index.js", OutputDirectory.MARKER);
  }

  // ---- two builds at once

  /** Blocks inside the first write until released, so another build can try to take the lock. */
  private static final class BlockingOps implements FileOps {
    final CountDownLatch inside = new CountDownLatch(1);
    final CountDownLatch release = new CountDownLatch(1);
    private boolean first = true;

    @Override
    public void createDirectories(Path directory) throws IOException {
      NioFileOps.INSTANCE.createDirectories(directory);
    }

    @Override
    public synchronized void write(Path file, byte[] bytes) throws IOException {
      if (first && !file.getFileName().toString().equals(OutputDirectory.MARKER)) {
        first = false;
        inside.countDown();
        try {
          if (!release.await(30, TimeUnit.SECONDS)) {
            throw new IOException("the test never released the build");
          }
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          throw new IOException(e);
        }
      }
      NioFileOps.INSTANCE.write(file, bytes);
    }

    @Override
    public void rename(Path from, Path to) throws IOException {
      NioFileOps.INSTANCE.rename(from, to);
    }

    @Override
    public void deleteTree(Path path) throws IOException {
      NioFileOps.INSTANCE.deleteTree(path);
    }

    @Override
    public boolean exists(Path path) {
      return NioFileOps.INSTANCE.exists(path);
    }
  }

  @RepeatedTest(20)
  void aSecondBuildForTheSameOutputIsRefusedWhileOneIsWritingAndTheFirstStillCompletes() throws Exception {
    BlockingOps blocking = new BlockingOps();
    ExecutorService pool = Executors.newSingleThreadExecutor();
    try {
      Future<BuildReport> first = pool.submit(() -> SiteBuilder.build(fixture.root, out, BuildFixture.COMMANDS, BuildOptions.DEFAULT, blocking));
      assertThat(blocking.inside.await(30, TimeUnit.SECONDS)).as("the first build is writing").isTrue();
      assertThatThrownBy(() -> fixture.build(out)).isInstanceOf(OutputBusyException.class);
      assertThat(out).as("the second build touched nothing").doesNotExist();
      blocking.release.countDown();
      BuildReport report = first.get(60, TimeUnit.SECONDS);
      assertThat(report.violations()).isEmpty();
    } finally {
      blocking.release.countDown();
      pool.shutdownNow();
    }
    assertThat(out.resolve("index.html")).isRegularFile();
    assertThat(leftovers(tmp)).containsExactly(".site.lock");
    assertThat(fixture.build(out).violations()).isEmpty();
  }

  @RepeatedTest(20)
  void buildsForDifferentOutputsDoNotBlockEachOther() throws Exception {
    BlockingOps blocking = new BlockingOps();
    ExecutorService pool = Executors.newSingleThreadExecutor();
    try {
      Future<BuildReport> first = pool.submit(() -> SiteBuilder.build(fixture.root, out, BuildFixture.COMMANDS, BuildOptions.DEFAULT, blocking));
      assertThat(blocking.inside.await(30, TimeUnit.SECONDS)).isTrue();
      assertThat(fixture.build(tmp.resolve("other-site")).violations()).isEmpty();
      blocking.release.countDown();
      assertThat(first.get(60, TimeUnit.SECONDS).violations()).isEmpty();
    } finally {
      blocking.release.countDown();
      pool.shutdownNow();
    }
  }

  // ---- the same bytes anywhere

  @Test
  void twoBuildsOfOneRepositoryAreByteIdentical() throws Exception {
    fixture.build(tmp.resolve("one"));
    fixture.build(tmp.resolve("two"));
    assertThat(TestTrees.describe(tmp.resolve("two"))).isEqualTo(TestTrees.describe(tmp.resolve("one")));
  }

  @Test
  void aCloneAtAnotherPathGivesTheSameSiteByteForByte() throws Exception {
    fixture.write("docs/pic.png", "PNG-BYTES");
    fixture.write("docs/b.md", "# B\n\n![a picture](pic.png)\n\n[home](../README.md)\n");
    Path copy = tmp.resolve("far/away/and/deeper/clone");
    copyRepository(fixture.root, copy);
    GitRepos.init(copy);
    GitRepos.addAll(copy);
    fixture.build(tmp.resolve("here"));
    SiteBuilder.build(copy, tmp.resolve("there"), BuildFixture.COMMANDS);
    assertThat(TestTrees.describe(tmp.resolve("there"))).isEqualTo(TestTrees.describe(tmp.resolve("here")));
  }

  @Test
  void theWorkingTreeBuildOfAFullyTrackedRepositoryEqualsTheDefaultBuild() throws Exception {
    fixture.build(tmp.resolve("tracked"));
    SiteBuilder.build(fixture.root, tmp.resolve("tree"), BuildFixture.COMMANDS, new BuildOptions(true));
    List<String> tracked = TestTrees.describe(tmp.resolve("tracked"));
    List<String> tree = TestTrees.describe(tmp.resolve("tree"));
    assertThat(tree).isEqualTo(tracked);
  }
}

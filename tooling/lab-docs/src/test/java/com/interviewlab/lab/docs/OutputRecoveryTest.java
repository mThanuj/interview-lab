package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Independent Review 007, F-022: what the next build does about what a crashed build left behind. */
class OutputRecoveryTest {

  @TempDir Path tmp;
  Path repo;
  Path out;

  @BeforeEach
  void setUp() throws IOException {
    repo = RepoFixture.create(tmp.resolve("repo")).root();
    out = tmp.resolve("site");
  }

  private OutputDirectory.Target target() throws IOException {
    return OutputDirectory.resolve(repo, out);
  }

  private List<String> writeSite(Path directory, String version) throws Exception {
    OutputDirectory.replace(OutputDirectory.resolve(repo, directory), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, version));
    return TestTrees.describe(directory);
  }

  @Test
  void anOutputThatWasMovedAsideIsMovedBack() throws Exception {
    List<String> v1 = writeSite(out, "v1");
    Path aside = tmp.resolve(".site.old-aaaaaaaaaaaa");
    Files.move(out, aside);
    List<String> warnings = OutputDirectory.recover(target(), NioFileOps.INSTANCE);
    assertThat(TestTrees.describe(out)).isEqualTo(v1);
    assertThat(aside).doesNotExist();
    assertThat(warnings).isEmpty();
  }

  @Test
  void anOldSiteBesideACompleteNewOneIsDeleted() throws Exception {
    writeSite(out, "v2");
    Path other = tmp.resolve("scratch");
    writeSite(other, "v1");
    Files.move(other, tmp.resolve(".site.old-aaaaaaaaaaaa"));
    OutputDirectory.recover(target(), NioFileOps.INSTANCE);
    assertThat(out.resolve("index.html")).hasContent("index v2");
    assertThat(TestTrees.names(tmp)).noneMatch(n -> n.contains(".old-"));
  }

  @Test
  void staleStagesAreDeletedWhetherTheyAreMarkedOrStillEmpty() throws Exception {
    Path half = Files.createDirectories(tmp.resolve(".site.build-aaaaaaaaaaaa"));
    Files.writeString(half.resolve(OutputDirectory.MARKER), "");
    Files.writeString(half.resolve("half.html"), "half");
    Path empty = Files.createDirectories(tmp.resolve(".site.build-cccccccccccc")); // created, then the build crashed
    assertThat(empty).isEmptyDirectory();
    OutputDirectory.recover(target(), NioFileOps.INSTANCE);
    assertThat(TestTrees.names(tmp)).noneMatch(n -> n.contains(".build-"));
  }

  @Test
  void aDirectoryWithOurNameButNoMarkerAndSomeContentIsNeverDeleted() throws Exception {
    Path unmarked = Files.createDirectories(tmp.resolve(".site.build-dddddddddddd"));
    Files.writeString(unmarked.resolve("precious.txt"), "mine");
    Path notOurs = Files.createDirectories(tmp.resolve(".site.build-keep"));
    Files.writeString(notOurs.resolve("x.txt"), "x");
    Path unmarkedOld = Files.createDirectories(tmp.resolve(".site.old-eeeeeeeeeeee"));
    Files.writeString(unmarkedOld.resolve("y.txt"), "y");
    List<String> warnings = OutputDirectory.recover(target(), NioFileOps.INSTANCE);
    assertThat(unmarked.resolve("precious.txt")).hasContent("mine");
    assertThat(notOurs.resolve("x.txt")).hasContent("x");
    assertThat(unmarkedOld.resolve("y.txt")).hasContent("y");
    assertThat(out).doesNotExist();
    assertThat(warnings).anyMatch(w -> w.contains(".site.build-dddddddddddd"));
  }

  @Test
  void directoriesOfAnotherOutputAreNotTouched() throws Exception {
    Path other = Files.createDirectories(tmp.resolve(".other.build-aaaaaaaaaaaa"));
    Files.writeString(other.resolve(OutputDirectory.MARKER), "");
    OutputDirectory.recover(target(), NioFileOps.INSTANCE);
    assertThat(other).isDirectory();
  }

  @Test
  void ifSeveralOldSitesRemainTheNewestIsRestoredAndTheOthersAreKeptAndReported() throws Exception {
    writeSite(tmp.resolve("one"), "v1");
    writeSite(tmp.resolve("two"), "v2");
    Path older = Files.move(tmp.resolve("one"), tmp.resolve(".site.old-111111111111"));
    Path newer = Files.move(tmp.resolve("two"), tmp.resolve(".site.old-222222222222"));
    Files.setLastModifiedTime(older, FileTime.from(Instant.parse("2026-01-01T00:00:00Z")));
    Files.setLastModifiedTime(newer, FileTime.from(Instant.parse("2026-06-01T00:00:00Z")));
    List<String> warnings = OutputDirectory.recover(target(), NioFileOps.INSTANCE);
    assertThat(out.resolve("index.html")).hasContent("index v2");
    assertThat(older).isDirectory();
    assertThat(warnings).anyMatch(w -> w.contains(".site.old-111111111111"));
  }

  @Test
  void namesThatMerelyStartLikeOursButAreNotOursAreNotTouched() throws Exception {
    Path longer = Files.createDirectories(tmp.resolve(".site.build-aaaaaaaaaaaa.build-bbbbbbbbbbbb"));
    Files.writeString(longer.resolve(OutputDirectory.MARKER), "");
    Path word = Files.createDirectories(tmp.resolve(".site.build-keep"));
    Files.writeString(word.resolve(OutputDirectory.MARKER), "");
    OutputDirectory.recover(target(), NioFileOps.INSTANCE);
    assertThat(longer).isDirectory();
    assertThat(word).isDirectory();
  }

  @Test
  void aSymbolicLinkWithOurNameIsNeverFollowedOrDeleted() throws Exception {
    Path precious = Files.createDirectories(tmp.resolve("precious"));
    Files.writeString(precious.resolve("x.txt"), "x");
    Path link = tmp.resolve(".site.build-aaaaaaaaaaaa");
    try {
      Files.createSymbolicLink(link, precious);
    } catch (UnsupportedOperationException | IOException e) {
      org.junit.jupiter.api.Assumptions.abort("symbolic links are not available here");
    }
    List<String> warnings = OutputDirectory.recover(target(), NioFileOps.INSTANCE);
    assertThat(precious.resolve("x.txt")).hasContent("x");
    assertThat(Files.isSymbolicLink(link)).isTrue();
    assertThat(warnings).anyMatch(w -> w.contains(".site.build-aaaaaaaaaaaa"));
  }

  @Test
  void ifThePreviousPortalCannotBeMovedBackTheBuildStopsAndSaysWhereItIs() throws Exception {
    writeSite(out, "v1");
    Path aside = tmp.resolve(".site.old-aaaaaaaaaaaa");
    Files.move(out, aside);
    FaultOps broken = FaultOps.failing(op -> op.kind() == FaultOps.Kind.RENAME);
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> OutputDirectory.replace(target(), broken, OutputReplacementTest.site(broken, "v2")))
        .isInstanceOf(PreviousPortalPreservedException.class)
        .satisfies(e -> assertThat(((PreviousPortalPreservedException) e).preservedAt()).isEqualTo(aside.toRealPath()));
    assertThat(aside.resolve("index.html")).hasContent("index v1");
    assertThat(TestTrees.names(tmp)).noneMatch(n -> n.contains(".build-"));
  }

  @Test
  void aBuildRunsRecoveryFirst() throws Exception {
    writeSite(out, "v1");
    Files.move(out, tmp.resolve(".site.old-aaaaaaaaaaaa"));
    OutputDirectory.replace(target(), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "v3"));
    assertThat(out.resolve("index.html")).hasContent("index v3");
    assertThat(TestTrees.names(tmp)).noneMatch(n -> n.contains(".old-") || n.contains(".build-"));
  }
}

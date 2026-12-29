package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Independent Review 007, F-022: replacing a portal, on the real file system. */
class OutputReplacementTest {

  @TempDir Path tmp;
  Path repo;
  Path out;

  @BeforeEach
  void setUp() throws IOException {
    repo = RepoFixture.create(tmp.resolve("repo")).root();
    out = tmp.resolve("site");
  }

  /** The site a build writes: {@code version} appears in every file so two builds differ in every file. */
  static OutputDirectory.Populate site(FileOps ops, String version) {
    return stage -> {
      ops.write(stage.resolve("index.html"), ("index " + version).getBytes(StandardCharsets.UTF_8));
      ops.write(stage.resolve("docs/a.html"), ("a " + version).getBytes(StandardCharsets.UTF_8));
      ops.write(stage.resolve("assets/style.css"), ("css " + version).getBytes(StandardCharsets.UTF_8));
    };
  }

  private OutputDirectory.Target target() throws IOException {
    return OutputDirectory.resolve(repo, out);
  }

  @Test
  void aNewOutputIsCreatedWithTheMarkerAndNothingElseBesideIt() throws Exception {
    OutputDirectory.replace(target(), NioFileOps.INSTANCE, site(NioFileOps.INSTANCE, "v1"));
    assertThat(out.resolve("index.html")).hasContent("index v1");
    assertThat(out.resolve(OutputDirectory.MARKER)).isRegularFile();
    assertThat(TestTrees.names(tmp)).containsExactlyInAnyOrder("repo", "site", ".site.lock");
  }

  @Test
  void anExistingPortalIsReplacedCompletelyAndTheOldFilesAreGone() throws Exception {
    OutputDirectory.replace(target(), NioFileOps.INSTANCE, site(NioFileOps.INSTANCE, "v1"));
    Files.writeString(out.resolve("only-in-old.html"), "old");
    OutputDirectory.replace(target(), NioFileOps.INSTANCE, site(NioFileOps.INSTANCE, "v2"));
    assertThat(out.resolve("index.html")).hasContent("index v2");
    assertThat(out.resolve("only-in-old.html")).doesNotExist();
    assertThat(out.resolve(OutputDirectory.MARKER)).isRegularFile();
    assertThat(TestTrees.names(tmp)).containsExactlyInAnyOrder("repo", "site", ".site.lock");
  }

  @Test
  void anEmptyExistingDirectoryIsFilled() throws Exception {
    Files.createDirectories(out);
    OutputDirectory.replace(target(), NioFileOps.INSTANCE, site(NioFileOps.INSTANCE, "v1"));
    assertThat(out.resolve("index.html")).hasContent("index v1");
  }

  @Test
  void theSameInputGivesTheSameTree() throws Exception {
    OutputDirectory.replace(target(), NioFileOps.INSTANCE, site(NioFileOps.INSTANCE, "v1"));
    List<String> first = TestTrees.describe(out);
    OutputDirectory.replace(target(), NioFileOps.INSTANCE, site(NioFileOps.INSTANCE, "v1"));
    assertThat(TestTrees.describe(out)).isEqualTo(first);
  }

  @Test
  void aSymbolicLinkInsideTheOldSiteIsDeletedNotFollowed() throws Exception {
    assumeTrue(!System.getProperty("os.name", "").toLowerCase().contains("win"), "needs symbolic links");
    OutputDirectory.replace(target(), NioFileOps.INSTANCE, site(NioFileOps.INSTANCE, "v1"));
    Path precious = Files.createDirectories(tmp.resolve("precious"));
    Files.writeString(precious.resolve("keep.txt"), "keep");
    Files.createSymbolicLink(out.resolve("link-to-precious"), precious);
    OutputDirectory.replace(target(), NioFileOps.INSTANCE, site(NioFileOps.INSTANCE, "v2"));
    assertThat(precious.resolve("keep.txt")).hasContent("keep");
    assertThat(out.resolve("link-to-precious")).doesNotExist();
  }

  @Test
  void parentDirectoriesThatDoNotExistAreCreated() throws Exception {
    Path deep = tmp.resolve("a/b/site");
    OutputDirectory.replace(OutputDirectory.resolve(repo, deep), NioFileOps.INSTANCE, site(NioFileOps.INSTANCE, "v1"));
    assertThat(deep.resolve("index.html")).hasContent("index v1");
  }

  @Test
  void characterisation_aDirectoryCannotBeRenamedAtomicallyOntoANonEmptyOne() throws Exception {
    assumeTrue(!System.getProperty("os.name", "").toLowerCase().contains("win"), "POSIX rename semantics");
    Path from = Files.createDirectories(tmp.resolve("from"));
    Files.writeString(from.resolve("new.txt"), "new");
    Path onto = Files.createDirectories(tmp.resolve("onto"));
    Files.writeString(onto.resolve("old.txt"), "old");
    assertThatThrownBy(() -> Files.move(from, onto, StandardCopyOption.ATOMIC_MOVE)).isInstanceOf(IOException.class);
    assertThat(onto.resolve("old.txt")).hasContent("old");
    assertThat(from.resolve("new.txt")).exists();
  }
}

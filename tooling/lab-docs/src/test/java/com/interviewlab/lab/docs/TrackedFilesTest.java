package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TrackedFilesTest {

  @TempDir Path tmp;

  private void write(String repoPath, String content) throws IOException {
    Path file = tmp.resolve(repoPath);
    Files.createDirectories(file.getParent());
    Files.writeString(file, content, StandardCharsets.UTF_8);
  }

  private void git(Path dir, String... args) throws Exception {
    List<String> command = new java.util.ArrayList<>(List.of("git", "-C", dir.toString()));
    command.addAll(List.of(args));
    Process p = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
    assertThat(p.waitFor(60, TimeUnit.SECONDS)).isTrue();
    assertThat(p.exitValue()).as("git " + String.join(" ", args)).isZero();
  }

  @Test
  void aFixedSetIsSortedAndKnowsItsDirectories() {
    TrackedFiles t = TrackedFiles.of(List.of("docs/b.md", "README.md", "docs/a/x.md"));
    assertThat(t.files()).containsExactly("README.md", "docs/a/x.md", "docs/b.md");
    assertThat(t.contains("docs/b.md")).isTrue();
    assertThat(t.contains("docs")).isFalse();
    assertThat(t.hasDirectory("docs")).isTrue();
    assertThat(t.hasDirectory("docs/a")).isTrue();
    assertThat(t.hasDirectory("doc")).isFalse();
    assertThat(t.hasDirectory("docs/b.md")).isFalse();
    assertThat(t.workingTreeMode()).isFalse();
  }

  @Test
  void theWorkingTreeListsRegularFilesAndSkipsGeneratedAndHiddenDirectories() throws Exception {
    write("docs/a.md", "a");
    write("target/t.md", "t");
    write(".lab/progress.json", "{}");
    write(".git/config", "c");
    write("node_modules/x/y.md", "y");
    write("docs/target/z.md", "z");
    TrackedFiles t = TrackedFiles.ofWorkingTree(tmp);
    assertThat(t.files()).containsExactly("docs/a.md");
    assertThat(t.workingTreeMode()).isTrue();
  }

  @Test
  void theWorkingTreeListsASymbolicLinkAsAnEntryAndDoesNotDescendIntoIt() throws Exception {
    assumeTrue(!System.getProperty("os.name", "").toLowerCase().contains("win"));
    write("outside/y.md", "y");
    Files.createDirectories(tmp.resolve("docs"));
    Files.createSymbolicLink(tmp.resolve("docs/alias"), tmp.resolve("outside"));
    TrackedFiles t = TrackedFiles.ofWorkingTree(tmp);
    assertThat(t.files()).contains("docs/alias").doesNotContain("docs/alias/y.md");
  }

  @Test
  void gitListsOnlyWhatIsInTheIndex() throws Exception {
    git(tmp, "init", "-q");
    write("a.md", "a");
    write("b.md", "b");
    git(tmp, "add", "a.md");
    TrackedFiles t = TrackedFiles.ofGit(tmp);
    assertThat(t.files()).containsExactly("a.md");
    assertThat(t.workingTreeMode()).isFalse();
  }

  @Test
  void aStagedFileWhoseContentWasEditedAfterwardsIsStillListed() throws Exception {
    git(tmp, "init", "-q");
    write("a.md", "one");
    git(tmp, "add", "a.md");
    write("a.md", "two");
    assertThat(TrackedFiles.ofGit(tmp).contains("a.md")).isTrue();
  }

  @Test
  void pathsWithUnusualCharactersSurviveExactly() throws Exception {
    git(tmp, "init", "-q");
    write("docs/ü x.md", "u");
    git(tmp, "add", "-A");
    assertThat(TrackedFiles.ofGit(tmp).files()).containsExactly("docs/ü x.md");
  }

  @Test
  void gitInAPlainDirectoryExplainsTheWorkingTreeOption() {
    assertThatThrownBy(() -> TrackedFiles.ofGit(tmp)).isInstanceOf(IOException.class).hasMessageContaining("--working-tree");
  }

  @Test
  void gitInASubdirectoryOfARepositoryIsRefusedBecauseItWouldListTheWrongTree() throws Exception {
    git(tmp, "init", "-q");
    Path sub = Files.createDirectories(tmp.resolve("sub"));
    assertThatThrownBy(() -> TrackedFiles.ofGit(sub))
        .isInstanceOf(IOException.class)
        .hasMessageContaining("top level")
        .hasMessageContaining("--working-tree");
  }
}

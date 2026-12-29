package com.interviewlab.lab.curriculum.integrity;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.integrity.NonPublicHostScanner.Finding;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NonPublicHostScannerTest {

  // Test-only denylist, so these tests never need to name a real non-public host.
  private static final Pattern TEST_DENY =
      Pattern.compile("\\bcorp-internal\\.example\\b", Pattern.CASE_INSENSITIVE);

  private static final Set<String> EXCLUDED = Set.of(".git", "target");

  @TempDir Path root;

  private NonPublicHostScanner testScanner(Set<String> allowedPrefixes) {
    return new NonPublicHostScanner(List.of(TEST_DENY), EXCLUDED, allowedPrefixes);
  }

  private Path write(String relative, String content) throws IOException {
    Path file = root.resolve(relative);
    Files.createDirectories(file.getParent());
    Files.writeString(file, content, StandardCharsets.UTF_8);
    return file;
  }

  @Test
  void reportsDenylistedHostWithFileAndLineNumber() throws IOException {
    Path file = write("docs/a.md", "line one\nsee corp-internal.example here\n");

    List<Finding> findings = testScanner(Set.of()).scan(root);

    assertThat(findings).hasSize(1);
    assertThat(findings.get(0).file()).isEqualTo(file);
    assertThat(findings.get(0).lineNumber()).isEqualTo(2);
  }

  @Test
  void returnsNoFindingsForCleanFiles() throws IOException {
    write("docs/clean.md", "see https://example.com for details\n");

    assertThat(testScanner(Set.of()).scan(root)).isEmpty();
  }

  @Test
  void matchesCaseInsensitively() throws IOException {
    write("notes.txt", "Host: CORP-INTERNAL.EXAMPLE\n");

    assertThat(testScanner(Set.of()).scan(root)).hasSize(1);
  }

  @Test
  void skipsExcludedDirectories() throws IOException {
    write("target/generated.txt", "corp-internal.example\n");

    assertThat(testScanner(Set.of()).scan(root)).isEmpty();
  }

  @Test
  void skipsBinaryFiles() throws IOException {
    Path file = root.resolve("blob.bin");
    byte[] bytes = "corp-internal.example".getBytes(StandardCharsets.UTF_8);
    byte[] withNul = new byte[bytes.length + 1];
    System.arraycopy(bytes, 0, withNul, 0, bytes.length);
    Files.write(file, withNul);

    assertThat(testScanner(Set.of()).scan(root)).isEmpty();
  }

  @Test
  void ignoresFilesUnderAllowedPrefix() throws IOException {
    write("tooling/lab-curriculum/src/Scanner.java", "corp-internal.example\n");

    assertThat(testScanner(Set.of("tooling/lab-curriculum/src/")).scan(root)).isEmpty();
  }

  @Test
  void stillReportsFilesOutsideAllowedPrefix() throws IOException {
    write("tooling/lab-progress/pom.xml", "corp-internal.example\n");

    assertThat(testScanner(Set.of("tooling/lab-curriculum/src/")).scan(root)).hasSize(1);
  }

  @Test
  void defaultScannerFlagsAWorkHostAndAllowsPublicHosts() throws IOException {
    // The literal below is a test input in an allowlisted module; the file is written to a temp dir.
    write("a.md", "fetch https://host.apple.com/simple\n");
    write("b.md", "fetch https://repo.maven.apache.org/maven2\n");

    List<Finding> findings = NonPublicHostScanner.defaults().scan(root);

    assertThat(findings).hasSize(1);
    assertThat(findings.get(0).file().getFileName().toString()).isEqualTo("a.md");
  }

  // The literals below are test inputs in an allowlisted module; the files are written to a temp dir.

  @Test
  void defaultScannerDoesNotScanAgentWorktreesWhichAreCopiesOfOtherBranches() throws IOException {
    write(".claude/worktrees/agent-1/tooling/lab-curriculum/src/test/X.java", "fetch https://host.apple.com/x\n");
    write("a.md", "fetch https://host.apple.com/simple\n");

    List<Finding> findings = NonPublicHostScanner.defaults().scan(root);

    assertThat(findings).extracting(f -> root.relativize(f.file()).toString().replace('\\', '/')).containsExactly("a.md");
  }

  @Test
  void theWorktreeExemptionIsExactlyThatDirectoryAndNothingBroader() throws IOException {
    write(".claude/settings/notes.md", "fetch https://host.apple.com/a\n");
    write(".claude/worktreesx/notes.md", "fetch https://host.apple.com/b\n");
    write("worktrees/notes.md", "fetch https://host.apple.com/c\n");
    write("docs/.claude/worktrees/notes.md", "fetch https://host.apple.com/d\n");

    List<Finding> findings = NonPublicHostScanner.defaults().scan(root);

    assertThat(findings)
        .extracting(f -> root.relativize(f.file()).toString().replace('\\', '/'))
        .containsExactlyInAnyOrder(".claude/settings/notes.md", ".claude/worktreesx/notes.md", "worktrees/notes.md", "docs/.claude/worktrees/notes.md");
  }
}

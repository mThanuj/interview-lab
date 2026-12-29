package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What counts as a secret, a published source, and a path the site may show (F-023, item 8). */
class SpoilerAuditSecretsTest {

  private static final String UNIT = "curriculum/010-d/010-foundation/010-t/010-s/010-u";
  private static final String STARTER = "modules/m/src/main/java/fixture/pkg/X.java";
  private static final String OVERLAY = "reference-solutions/m/src/main/java/fixture/pkg/X.java";

  @TempDir Path tmp;

  private RepoFixture repo(String hintsDir) throws IOException {
    return RepoFixture.create(tmp.resolve("repo")).unit("U-1", "010-d/010-foundation/010-t/010-s/010-u", hintsDir);
  }

  private static SpoilerAuditSecrets.Collected collect(RepoFixture repo) throws IOException {
    return SpoilerAuditSecrets.collect(repo.root(), repo.tracked(), repo.load().units());
  }

  private static SpoilerAudit.Secret secret(String text, String origin) {
    return new SpoilerAudit.Secret(text, origin);
  }

  @Test
  void everyNonBlankLineOfEveryHintFileIsASecretWithItsFileAndLine() throws IOException {
    RepoFixture repo = repo("hints/");
    repo.write(UNIT + "/hints/1.md", "Hint 1: first line of one\n\n  second line of one  \n");
    repo.write(UNIT + "/hints/2.md", "Hint 2: only line\n");
    assertThat(collect(repo).secrets())
        .containsExactlyInAnyOrder(
            secret("Hint 1: first line of one", UNIT + "/hints/1.md:1"),
            secret("second line of one", UNIT + "/hints/1.md:3"),
            secret("Hint 2: only line", UNIT + "/hints/2.md:1"));
  }

  @Test
  void hintsAreFoundAtAnyDepthUnderAnyDeclaredNameAndUnderAnyDirectoryCalledHints() throws IOException {
    RepoFixture repo = repo("help/");
    repo.write(UNIT + "/help/sub/3.md", "declared hint line");
    repo.write("docs/topic/hints/9.md", "conventional hint line");
    repo.write("docs/topic/HINTS/8.md", "upper case hint line");
    repo.write(UNIT + "/notes.md", "# not a hint\n\nordinary page line\n");
    assertThat(collect(repo).secrets())
        .containsExactlyInAnyOrder(
            secret("declared hint line", UNIT + "/help/sub/3.md:1"),
            secret("conventional hint line", "docs/topic/hints/9.md:1"),
            secret("upper case hint line", "docs/topic/HINTS/8.md:1"));
  }

  @Test
  void aTemplateHintIsNotASecret() throws IOException {
    RepoFixture repo = repo("hints/");
    repo.write("curriculum/_templates/unit/hints/1.md", "template hint placeholder text");
    assertThat(collect(repo).secrets()).isEmpty();
  }

  @Test
  void aBinaryFileInAHintsDirectoryIsSkipped() throws IOException {
    RepoFixture repo = repo("hints/");
    repo.write(UNIT + "/hints/img.bin", "text before\0binary after");
    repo.write(UNIT + "/hints/1.md", "real hint line");
    assertThat(collect(repo).secrets()).containsExactly(secret("real hint line", UNIT + "/hints/1.md:1"));
  }

  @Test
  void aReferenceOnlyLineIsAnOverlayLineThatTheStarterAtTheSamePathLacks() throws IOException {
    RepoFixture repo = repo("hints/");
    repo.write(STARTER, "package fixture.pkg;\npublic final class X {\n  public static int sum(int[] values) {\n    throw new NotImplementedYet();\n  }\n}\n");
    repo.write(OVERLAY, "package fixture.pkg;\npublic final class X {\n  public static int sum(int[] values) {\n    return java.util.Arrays.stream(values).sum();\n  }\n}\n");
    assertThat(collect(repo).secrets()).containsExactly(secret("return java.util.Arrays.stream(values).sum();", OVERLAY + ":4"));
  }

  @Test
  void starterLinesAreComparedByNormalisedTextSoIndentationDoesNotMakeALineReferenceOnly() throws IOException {
    RepoFixture repo = repo("hints/");
    repo.write(STARTER, "public static int sum(int[] values) {\n");
    repo.write(OVERLAY, "      public   static int sum(int[] values) {\n    return a + b;\n");
    assertThat(collect(repo).secrets()).containsExactly(secret("return a + b;", OVERLAY + ":2"));
  }

  @Test
  void aStarterAtAnotherPathDoesNotCountAndAnOverlayWithoutAStarterContributesEveryLine() throws IOException {
    RepoFixture repo = repo("hints/");
    repo.write("modules/m/src/main/java/fixture/pkg/Other.java", "shared line in another starter file\n");
    repo.write("reference-solutions/m/src/main/java/fixture/pkg/Y.java", "shared line in another starter file\nsecond line of only the reference\n");
    assertThat(collect(repo).secrets())
        .containsExactlyInAnyOrder(
            secret("shared line in another starter file", "reference-solutions/m/src/main/java/fixture/pkg/Y.java:1"),
            secret("second line of only the reference", "reference-solutions/m/src/main/java/fixture/pkg/Y.java:2"));
  }

  @Test
  void twoUnitsThatShareAnOverlayRootCountItsLinesOnce() throws IOException {
    RepoFixture repo = repo("hints/").unit("U-2", "010-d/010-foundation/010-t/010-s/020-u2", "hints/");
    repo.write(OVERLAY, "unique reference line\n");
    assertThat(collect(repo).secrets()).containsExactly(secret("unique reference line", OVERLAY + ":1"));
  }

  @Test
  void aTrackedFileThatIsMissingFromTheWorkingTreeIsSkipped() throws IOException {
    RepoFixture repo = repo("hints/");
    repo.write(UNIT + "/hints/1.md", "will be deleted");
    repo.write(UNIT + "/hints/2.md", "stays");
    Files.delete(repo.root().resolve(UNIT + "/hints/1.md"));
    assertThat(collect(repo).secrets()).containsExactly(secret("stays", UNIT + "/hints/2.md:1"));
  }

  @Test
  void thePublishedSourcesArePagesAndUnitMetadataAndNothingElse() throws IOException {
    RepoFixture repo = repo("hints/");
    repo.write("docs/a.md", "# A\n\nPublished page text.\n");
    repo.write(UNIT + "/hints/1.md", "hint text that is not published");
    repo.write(OVERLAY, "reference text that is not published\n");
    repo.write("curriculum/_templates/unit/README.md", "# Template text that is not published\n");
    repo.untracked("docs/note.md", "# Note\n\nuntracked text that is not published\n");
    repo.write("modules/m/README.md", "# Module readme that is not under a root\n");
    List<String> published = collect(repo).publishedSourceTexts();
    String all = String.join("\n", published);
    assertThat(all).contains("Published page text.").contains("Body of U-1.").contains("schemaVersion: 1").contains("Explain something about U-1");
    assertThat(all).doesNotContain("hint text that is not published").doesNotContain("reference text that is not published").doesNotContain("Template text").doesNotContain("untracked text").doesNotContain("Module readme");
  }

  @Test
  void theVisiblePathsAreEveryTrackedFile() throws IOException {
    RepoFixture repo = repo("hints/");
    repo.write(UNIT + "/hints/1.md", "x");
    repo.untracked("docs/note.md", "untracked");
    List<String> paths = collect(repo).visiblePaths();
    assertThat(paths).contains(UNIT + "/hints/1.md", UNIT + "/README.md", "README.md").doesNotContain("docs/note.md");
  }

  @Test
  void aWorkingTreeSelectionIsReadFromDisk() throws IOException {
    RepoFixture repo = repo("hints/");
    repo.untracked("docs/note.md", "# Note\n\nworking tree page text\n");
    TrackedFiles workingTree = TrackedFiles.ofWorkingTree(repo.root());
    SpoilerAuditSecrets.Collected collected = SpoilerAuditSecrets.collect(repo.root(), workingTree, repo.load().units());
    assertThat(String.join("\n", collected.publishedSourceTexts())).contains("working tree page text");
    assertThat(Files.readString(repo.root().resolve("docs/note.md"), StandardCharsets.UTF_8)).contains("working tree");
  }
}

package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;
import java.util.HexFormat;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Independent Review 007, F-022: where the portal may be written, decided on canonical paths. */
class OutputDirectoryTest {

  @TempDir Path tmp;
  Path repo;

  @BeforeEach
  void repository() throws IOException {
    repo = RepoFixture.create(tmp.resolve("repo")).write("docs/a.md", "# A\n").write("curriculum/c.md", "# C\n").write("modules/m/A.java", "class A {}").root();
    Files.createDirectories(repo.resolve(".git"));
    Files.createDirectories(repo.resolve(".lab/logs"));
    Files.writeString(repo.resolve(".lab/progress.json"), "{\"units\":{}}");
    Files.writeString(repo.resolve(".lab/logs/x.log"), "log");
  }

  private static void posixOnly() {
    assumeTrue(!System.getProperty("os.name", "").toLowerCase().contains("win"), "needs symbolic links");
  }

  private static String sha(Path file) throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
  }

  private void refused(Path out) {
    assertThatThrownBy(() -> OutputDirectory.resolve(repo, out)).isInstanceOf(UnsafeOutputException.class);
  }

  @ParameterizedTest
  @ValueSource(strings = {".", "curriculum", "docs", "modules", "modules/m", ".git", "new-dir-inside-the-repository", "docs/portal", ".lab", ".lab/logs", ".lab/progress.json"})
  void anythingInsideTheRepositoryExceptThePortalHomeIsRefused(String relative) {
    refused(repo.resolve(relative));
  }

  /** Protection is decided on spelling-independent comparison, so it holds on a case-insensitive file system and on a case-sensitive one alike. */
  @ParameterizedTest
  @ValueSource(strings = {".LAB", ".Lab/logs", ".LAB/PROGRESS.JSON", ".GIT", ".Git", "DOCS", "Modules/m", ".lab/PORTAL", ".LAB/Portal/sub"})
  void spellingVariantsOfProtectedPathsAreRefused(String relative) {
    refused(repo.resolve(relative));
  }

  @Test
  void aSpellingVariantOfTheRepositoryItselfIsRefused() {
    refused(tmp.resolve("REPO"));
    refused(tmp.resolve("Repo/docs"));
  }

  @Test
  void theLeafIsTakenAsTypedNotLookedUpInTheFileSystem() throws Exception {
    Files.createDirectories(tmp.resolve("site"));
    OutputDirectory.Target target = OutputDirectory.resolve(repo, tmp.resolve("SITE"));
    assertThat(target.name()).isEqualTo("SITE");
    assertThat(target.canonicalOut()).isEqualTo(tmp.toRealPath().resolve("SITE"));
  }

  @Test
  void dotDotSegmentsAreRefusedBeforeAnythingIsResolved() {
    refused(repo.resolve(".lab/portal/../x"));
    refused(repo.resolve(".."));
    refused(tmp.resolve("elsewhere/../repo/docs"));
  }

  @Test
  void theRepositorysParentsAreRefused() throws Exception {
    Path real = repo.toRealPath();
    refused(real.getParent());
    refused(real.getParent().getParent());
    refused(Path.of("/"));
  }

  @Test
  void learnerProgressAndLogsAreNeverReachable() throws Exception {
    String before = sha(repo.resolve(".lab/progress.json"));
    refused(repo.resolve(".lab"));
    refused(repo.resolve(".lab/logs"));
    refused(repo.resolve(".lab/progress.json"));
    assertThat(sha(repo.resolve(".lab/progress.json"))).isEqualTo(before);
    assertThat(repo.resolve(".lab/logs/x.log")).exists();
  }

  @Test
  void thePortalHomeInsideDotLabIsAllowedWhetherOrNotItExists() throws Exception {
    assertThat(OutputDirectory.resolve(repo, repo.resolve(".lab/portal")).canonicalOut()).isEqualTo(repo.toRealPath().resolve(".lab/portal"));
    assertThat(OutputDirectory.resolve(repo, repo.resolve(".lab/portal/sub")).name()).isEqualTo("sub");
    Files.createDirectories(repo.resolve(".lab/portal"));
    assertThat(OutputDirectory.resolve(repo, repo.resolve(".lab/portal")).name()).isEqualTo("portal");
  }

  @Test
  void aFreshDirectoryOutsideTheRepositoryIsAccepted() throws Exception {
    OutputDirectory.Target target = OutputDirectory.resolve(repo, tmp.resolve("site"));
    assertThat(target.canonicalOut()).isEqualTo(tmp.toRealPath().resolve("site"));
    assertThat(target.parent()).isEqualTo(tmp.toRealPath());
    assertThat(target.name()).isEqualTo("site");
  }

  @Test
  void aSymbolicLinkAliasOfTheRepositoryIsRefusedExceptForThePortalHome() throws Exception {
    posixOnly();
    Path alias = Files.createSymbolicLink(tmp.resolve("alias"), repo);
    refused(alias);
    refused(alias.resolve("docs"));
    refused(alias.resolve(".lab"));
    refused(alias.resolve("docs/portal"));
    assertThat(OutputDirectory.resolve(repo, alias.resolve(".lab/portal")).canonicalOut()).isEqualTo(repo.toRealPath().resolve(".lab/portal"));
  }

  @Test
  void aSymbolicLinkInAParentDirectoryIsFollowedBeforeTheRulesApply() throws Exception {
    posixOnly();
    Path link = Files.createSymbolicLink(tmp.resolve("link"), repo.resolve("docs"));
    refused(link.resolve("portal"));
    refused(link.resolve("a/b/c"));
  }

  @Test
  void aSymbolicLinkAsTheOutputItselfIsRefusedEvenWhenItPointsAtAnEmptyDirectory() throws Exception {
    posixOnly();
    Path emptyTarget = Files.createDirectories(tmp.resolve("empty"));
    Path link = Files.createSymbolicLink(tmp.resolve("out"), emptyTarget);
    refused(link);
    assertThatThrownBy(() -> OutputDirectory.resolve(repo, link)).hasMessageContaining("symbolic link");
  }

  @Test
  void aDotLabThatIsALinkToElsewhereKeepsItsProgressSafe() throws Exception {
    posixOnly();
    Path data = Files.createDirectories(tmp.resolve("data"));
    Files.writeString(data.resolve("progress.json"), "{}");
    Files.move(repo.resolve(".lab"), tmp.resolve("old-lab"));
    Files.createSymbolicLink(repo.resolve(".lab"), data);
    refused(repo.resolve(".lab"));
    refused(data);
    assertThat(OutputDirectory.resolve(repo, repo.resolve(".lab/portal")).canonicalOut()).isEqualTo(data.toRealPath().resolve("portal"));
    assertThat(data.resolve("progress.json")).exists();
  }

  /** Resolves (which accepts any canonical path outside the protected places), then tries to build into it. */
  private void buildRefusedAndNothingChanged(Path out) throws Exception {
    OutputDirectory.Target target = OutputDirectory.resolve(repo, out);
    List<String> before = TestTrees.describe(out);
    assertThatThrownBy(() -> OutputDirectory.replace(target, NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "v1")))
        .isInstanceOf(UnsafeOutputException.class)
        .hasMessageContaining(MARKER_NAME);
    assertThat(TestTrees.describe(out)).as("the directory is exactly as it was").isEqualTo(before);
    assertThat(TestTrees.names(out.getParent())).noneMatch(n -> n.contains(".build-") || n.contains(".old-"));
  }

  private static final String MARKER_NAME = OutputDirectory.MARKER;

  @Test
  void aNonEmptyDirectoryWithoutTheMarkerIsRefusedAndLeftUntouched() throws Exception {
    Path out = Files.createDirectories(tmp.resolve("site"));
    Files.writeString(out.resolve("mine.txt"), "mine");
    buildRefusedAndNothingChanged(out);
    assertThat(out.resolve("mine.txt")).hasContent("mine");
  }

  @Test
  void aNonEmptyDirectoryWithTheMarkerIsReplaced() throws Exception {
    Path out = Files.createDirectories(tmp.resolve("site"));
    Files.writeString(out.resolve(OutputDirectory.MARKER), "");
    Files.writeString(out.resolve("index.html"), "x");
    OutputDirectory.replace(OutputDirectory.resolve(repo, out), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "v1"));
    assertThat(out.resolve("index.html")).hasContent("index v1");
  }

  @Test
  void theMarkerMustBeARegularFile() throws Exception {
    Path out = Files.createDirectories(tmp.resolve("site"));
    Files.createDirectories(out.resolve(OutputDirectory.MARKER));
    Files.writeString(out.resolve("x.txt"), "x");
    buildRefusedAndNothingChanged(out);
  }

  @Test
  void aMarkerThatIsASymbolicLinkIsNotAMarker() throws Exception {
    posixOnly();
    Path out = Files.createDirectories(tmp.resolve("site"));
    Path real = Files.writeString(tmp.resolve("real-marker"), "");
    Files.createSymbolicLink(out.resolve(OutputDirectory.MARKER), real);
    Files.writeString(out.resolve("x.txt"), "x");
    buildRefusedAndNothingChanged(out);
  }

  @Test
  void anEmptyExistingDirectoryIsAccepted() throws Exception {
    assertThat(OutputDirectory.resolve(repo, Files.createDirectories(tmp.resolve("empty-site"))).name()).isEqualTo("empty-site");
  }

  @Test
  void aFileIsRefused() throws Exception {
    Path file = Files.writeString(tmp.resolve("a-file"), "x");
    refused(file);
  }
}

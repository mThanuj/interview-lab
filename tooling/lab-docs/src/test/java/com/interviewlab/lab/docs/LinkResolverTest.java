package com.interviewlab.lab.docs;

import static com.interviewlab.lab.docs.Rendering.codes;
import static com.interviewlab.lab.docs.Rendering.page;
import static com.interviewlab.lab.docs.Rendering.render;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Independent Review 007, F-022 and F-023: what a link or an image may reach. Nothing outside the
 * publication roots, nothing excluded, and nothing through a symbolic link is read or copied.
 */
class LinkResolverTest {

  @TempDir Path tmp;

  private RepoFixture repo() throws IOException {
    return RepoFixture.create(tmp.resolve("r"));
  }

  private static void posixOnly() {
    assumeFalse(System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win"), "needs symbolic links");
  }

  @Test
  void aRemoteImageIsRejected() throws Exception {
    SiteRenderer.Result result = render(repo().write("docs/a.md", "# T\n\n![x](https://example.org/a.png)\n"));
    assertThat(codes(result)).containsExactly("REMOTE_RESOURCE");
    assertThat(page(result, "docs/a.md").html()).doesNotContain("<img");
  }

  @Test
  void aProtocolRelativeImageIsRejected() throws Exception {
    SiteRenderer.Result result = render(repo().write("docs/a.md", "# T\n\n![x](//cdn.example.org/a.png)\n"));
    assertThat(codes(result)).containsExactly("REMOTE_RESOURCE");
  }

  @Test
  void aDataImageIsRejected() throws Exception {
    SiteRenderer.Result result = render(repo().write("docs/a.md", "# T\n\n![x](data:image/png;base64,AAAA)\n"));
    assertThat(codes(result)).containsExactly("UNSAFE_URL");
    assertThat(page(result, "docs/a.md").html()).doesNotContain("data:").doesNotContain("<img");
  }

  @Test
  void anImageOutsideThePublicationRootsIsNotCopied() throws Exception {
    SiteRenderer.Result result = render(repo().write("modules/m/d.png", "png").write("docs/a.md", "# T\n\n![x](../modules/m/d.png)\n"));
    assertThat(codes(result)).containsExactly("ASSET_OUTSIDE_PUBLICATION_ROOT");
    assertThat(page(result, "docs/a.md").images()).isEmpty();
  }

  @Test
  void anImageInAHintsDirectoryIsNotCopied() throws Exception {
    SiteRenderer.Result result =
        render(repo().write("curriculum/x/hints/d.png", "png").write("docs/a.md", "# T\n\n![x](../curriculum/x/hints/d.png)\n"));
    assertThat(codes(result)).containsExactly("ASSET_EXCLUDED");
    assertThat(page(result, "docs/a.md").images()).isEmpty();
  }

  @Test
  void aSymlinkedImageIsNotCopied() throws Exception {
    posixOnly();
    RepoFixture repo = repo().write("reference-solutions/x.png", "png").write("docs/a.md", "# T\n\n![a](img/a.png)\n");
    Files.createDirectories(repo.root().resolve("docs/img"));
    Files.createSymbolicLink(repo.root().resolve("docs/img/a.png"), repo.root().resolve("reference-solutions/x.png"));
    SiteRenderer.Result result = render(repo);
    assertThat(codes(result)).containsExactly("SYMLINK_NOT_PUBLISHED");
    assertThat(page(result, "docs/a.md").images()).isEmpty();
  }

  @Test
  void anUntrackedImageIsABrokenImageNotAFile() throws Exception {
    SiteRenderer.Result result = render(repo().untracked("docs/img/u.png", "png").write("docs/a.md", "# T\n\n![u](img/u.png)\n"));
    assertThat(codes(result)).containsExactly("IMAGE_MISSING");
    assertThat(page(result, "docs/a.md").images()).isEmpty();
  }

  @Test
  void aLinkThroughASymlinkedDirectoryIsRejectedAndTheHintIsNeverRead() throws Exception {
    posixOnly();
    RepoFixture repo = repo().write("hints/1.md", "SENTINEL-HINT-TEXT").write("docs/a.md", "# T\n\n[x](alias/1.md)\n");
    Files.createSymbolicLink(repo.root().resolve("docs/alias"), repo.root().resolve("hints"));
    SiteRenderer.Result result = render(repo);
    assertThat(codes(result)).containsExactly("SYMLINK_NOT_PUBLISHED");
    assertThat(page(result, "docs/a.md").html()).doesNotContain("SENTINEL");
    assertThat(page(result, "docs/a.md").text()).doesNotContain("SENTINEL");
  }

  @Test
  void aCaseVariantOfAHintPathIsStillExcluded() throws Exception {
    RepoFixture repo = repo().write("curriculum/x/hints/1.md", "SENTINEL-HINT-TEXT").write("docs/a.md", "# T\n\n[h](../curriculum/x/HINTS/1.md)\n");
    SiteRenderer.Result result = render(repo);
    SiteRenderer.RenderedPage p = page(result, "docs/a.md");
    if (Files.exists(repo.root().resolve("curriculum/x/HINTS/1.md"))) {
      // A case-insensitive file system (macOS by default): the same file, so it is shown as its published path.
      assertThat(result.violations()).isEmpty();
      assertThat(p.html()).contains("<code>curriculum/x/hints/1.md</code>");
    } else {
      // A case-sensitive file system: there is no such file, so the link is broken.
      assertThat(codes(result)).containsExactly("BROKEN_LINK");
    }
    assertThat(p.html()).doesNotContain("SENTINEL");
    assertThat(p.text()).doesNotContain("SENTINEL");
  }

  @Test
  void aLinkThatLeavesTheRepositoryIsRejectedEvenWhenTheTargetExists() throws Exception {
    Files.writeString(tmp.resolve("outside.md"), "# O\n");
    SiteRenderer.Result result = render(repo().write("docs/a.md", "# T\n\n[x](../../outside.md)\n"));
    assertThat(codes(result)).containsExactly("LINK_ESCAPES_REPOSITORY");
  }

  @Test
  void aLinkToAnExistingFileThatIsNotAPageIsShownAsItsRepositoryPath() throws Exception {
    SiteRenderer.Result result = render(repo().write("modules/m/A.java", "class A {}").write("docs/a.md", "# T\n\nSee [A](../modules/m/A.java).\n"));
    assertThat(result.violations()).isEmpty();
    assertThat(page(result, "docs/a.md").html()).contains("A <code>modules/m/A.java</code>").doesNotContain("<a href=\"../modules");
  }
}

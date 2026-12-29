package com.interviewlab.lab.docs;

import static com.interviewlab.lab.docs.Rendering.codes;
import static com.interviewlab.lab.docs.Rendering.page;
import static com.interviewlab.lab.docs.Rendering.render;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Independent Review 007, F-023, and Phase 5 Task 2: heading slugs and the safe Markdown renderer. */
class SlugAndRenderTest {

  @TempDir Path tmp;

  private RepoFixture repo() throws IOException {
    return RepoFixture.create(tmp.resolve("r"));
  }

  @Test
  void slugRulesMatchGitHub() {
    assertThat(Slugger.slug("Hello, World!")).isEqualTo("hello-world");
    assertThat(Slugger.slug("Step 1: Do it")).isEqualTo("step-1-do-it");
    assertThat(Slugger.slug("`code` heading")).isEqualTo("code-heading");
    assertThat(Slugger.slug("Überblick")).isEqualTo("überblick");
    assertThat(Slugger.slug("  padded  ")).isEqualTo("padded");
  }

  @Test
  void aHeadingWithNoLettersOrDigitsStillGetsAnId() {
    assertThat(Slugger.slug("!!!")).isEqualTo("section");
  }

  @Test
  void duplicateHeadingsGetNumberedIds() throws Exception {
    SiteRenderer.Result result = render(repo().write("docs/a.md", "# T\n\n## Same\n\n## Same\n\n## Same\n"));
    assertThat(page(result, "docs/a.md").headings()).extracting(SiteRenderer.Heading::id).containsExactly("t", "same", "same-1", "same-2");
  }

  @Test
  void relativeMarkdownLinkBecomesHtml() throws Exception {
    SiteRenderer.Result result = render(repo().write("docs/x/y.md", "# Y\n\n[z](../z.md)\n").write("docs/z.md", "# Z\n"));
    assertThat(result.violations()).isEmpty();
    assertThat(page(result, "docs/x/y.md").html()).contains("href=\"../z.html\"");
  }

  @Test
  void linkToADirectoryWithAReadmeGoesToItsIndex() throws Exception {
    SiteRenderer.Result result = render(repo().write("docs/p.md", "# P\n\n[d](../curriculum/a/)\n").write("curriculum/a/README.md", "# A\n"));
    assertThat(result.violations()).isEmpty();
    assertThat(page(result, "docs/p.md").html()).contains("href=\"../curriculum/a/index.html\"");
  }

  @Test
  void sameDocumentAnchorAndCrossPageAnchorResolve() throws Exception {
    SiteRenderer.Result result =
        render(repo().write("docs/a.md", "# T\n\n## S\n\n[a](#s) and [b](z.md#t)\n").write("docs/z.md", "# Z\n\n## T\n"));
    assertThat(result.violations()).isEmpty();
    assertThat(page(result, "docs/a.md").html()).contains("href=\"#s\"").contains("href=\"z.html#t\"");
  }

  @Test
  void anchorToAMissingHeadingIsABrokenAnchor() throws Exception {
    SiteRenderer.Result result = render(repo().write("docs/a.md", "# T\n\n[b](z.md#nope)\n").write("docs/z.md", "# Z\n"));
    assertThat(codes(result)).containsExactly("BROKEN_ANCHOR");
  }

  @Test
  void linkToAMissingFileIsBrokenLink() throws Exception {
    SiteRenderer.Result result = render(repo().write("docs/a.md", "# T\n\n[x](nope.md)\n"));
    assertThat(codes(result)).containsExactly("BROKEN_LINK");
  }

  @Test
  void linkToAHintFileIsPlainPathAndItsContentIsNeverRead() throws Exception {
    SiteRenderer.Result result = render(repo().write("curriculum/x/hints/1.md", "SENTINEL-HINT-TEXT").write("docs/a.md", "# T\n\n[h](../curriculum/x/hints/1.md)\n"));
    SiteRenderer.RenderedPage p = page(result, "docs/a.md");
    assertThat(result.violations()).isEmpty();
    assertThat(p.html()).contains("<code>curriculum/x/hints/1.md</code>").doesNotContain("<a ");
    assertThat(p.html()).doesNotContain("SENTINEL");
    assertThat(p.text()).doesNotContain("SENTINEL");
  }

  @Test
  void externalLinksKeepTheirHrefWithNoopener() throws Exception {
    SiteRenderer.Result result = render(repo().write("docs/a.md", "# T\n\n[e](https://example.org/p)\n"));
    assertThat(result.violations()).isEmpty();
    assertThat(page(result, "docs/a.md").html()).contains("href=\"https://example.org/p\"").contains("rel=\"noopener noreferrer\"");
  }

  @Test
  void localImageIsRecordedAndRelative() throws Exception {
    SiteRenderer.Result result = render(repo().write("docs/img/a.png", "png").write("docs/a.md", "# T\n\n![d](img/a.png)\n"));
    SiteRenderer.RenderedPage p = page(result, "docs/a.md");
    assertThat(result.violations()).isEmpty();
    assertThat(p.images()).containsExactly("docs/img/a.png");
    assertThat(p.html()).contains("src=\"img/a.png\"");
  }

  @Test
  void imageProblemsAreReportedAndNothingIsCopied() throws Exception {
    String big = "x".repeat(3 * 1024 * 1024);
    SiteRenderer.Result result =
        render(
            repo()
                .write("docs/img/big.png", big)
                .write("docs/img/x.exe", "x")
                .write("docs/a.md", "# T\n\n![m](img/missing.png)\n\n![e](img/x.exe)\n\n![b](img/big.png)\n"));
    assertThat(codes(result)).containsExactlyInAnyOrder("IMAGE_MISSING", "IMAGE_TYPE", "IMAGE_TOO_LARGE");
    assertThat(page(result, "docs/a.md").images()).isEmpty();
  }

  @Test
  void tablesRender() throws Exception {
    SiteRenderer.Result result = render(repo().write("docs/a.md", "# T\n\n| a | b |\n|---|---|\n| 1 | 2 |\n"));
    assertThat(result.violations()).isEmpty();
    assertThat(page(result, "docs/a.md").html()).contains("<table>");
  }

  @Test
  void titleIsTheFirstH1AndAPageWithoutOneIsAViolation() throws Exception {
    SiteRenderer.Result result = render(repo().write("docs/a.md", "# First\n\n# Second\n").write("docs/b.md", "Just text.\n"));
    assertThat(page(result, "docs/a.md").title()).isEqualTo("First");
    assertThat(result.violations()).extracting(v -> v.code() + " " + v.file().getFileName()).containsExactly("MISSING_TITLE b.md");
  }

  @Test
  void plainTextHasNoMarkup() throws Exception {
    SiteRenderer.Result result = render(repo().write("docs/a.md", "# T\n\n**bold** and `code`\n"));
    assertThat(page(result, "docs/a.md").text()).isEqualTo("T bold and code");
  }

  @Test
  void rawHtmlAndScriptsAreEscapedNeverEmitted() throws Exception {
    SiteRenderer.Result result = render(repo().write("docs/a.md", "# T\n\n<script>alert(1)</script>\n\ntext <b onclick=x>b</b>\n"));
    String html = page(result, "docs/a.md").html();
    assertThat(html).doesNotContain("<script").doesNotContain("<b onclick").contains("&lt;script&gt;");
  }

  @Test
  void aJavascriptLinkIsAViolationAndIsNotEmitted() throws Exception {
    SiteRenderer.Result result = render(repo().write("docs/a.md", "# T\n\n[x](javascript:alert(1))\n"));
    assertThat(codes(result)).containsExactly("UNSAFE_URL");
    assertThat(page(result, "docs/a.md").html()).doesNotContain("javascript:").doesNotContain("<a ");
  }
}

package com.interviewlab.lab.docs;

import static com.interviewlab.lab.docs.Rendering.codes;
import static com.interviewlab.lab.docs.Rendering.page;
import static com.interviewlab.lab.docs.Rendering.render;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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

  // ---- Gap 1: respelled publication roots. Each test says which branch ran on this file system.

  private static boolean sameFile(RepoFixture repo, String respelled) {
    return Files.exists(repo.root().resolve(respelled));
  }

  @Test
  void aLinkWithARespelledRootLinksToThePageUnderItsCanonicalSpelling() throws Exception {
    RepoFixture repo = repo().write("docs/b.md", "# B\n\n## Sec\n").write("docs/a.md", "# T\n\n[x](../DOCS/B.md#sec) and [y](../Docs/b.md)\n");
    SiteRenderer.Result result = render(repo);
    String html = page(result, "docs/a.md").html();
    if (sameFile(repo, "DOCS/B.md")) {
      // Case-insensitive file system: the real file is the page docs/b.md, so the link goes to it, anchor checked against it.
      assertThat(result.violations()).isEmpty();
      assertThat(html).contains("href=\"b.html#sec\"").contains("href=\"b.html\"");
    } else {
      // Case-sensitive file system: neither spelling names a file.
      assertThat(codes(result)).containsExactly("BROKEN_LINK", "BROKEN_LINK");
    }
  }

  @Test
  void aRespelledAnchorIsStillCheckedAgainstTheRealPage() throws Exception {
    RepoFixture repo = repo().write("docs/b.md", "# B\n").write("docs/a.md", "# T\n\n[x](../DOCS/B.md#nope)\n");
    SiteRenderer.Result result = render(repo);
    if (sameFile(repo, "DOCS/B.md")) {
      assertThat(codes(result)).containsExactly("BROKEN_ANCHOR");
    } else {
      assertThat(codes(result)).containsExactly("BROKEN_LINK");
    }
  }

  @Test
  void aRespelledDirectoryLinkGoesToTheCanonicalReadmePage() throws Exception {
    RepoFixture repo = repo().write("curriculum/c/README.md", "# C\n").write("docs/a.md", "# T\n\n[d](../CURRICULUM/c/)\n");
    SiteRenderer.Result result = render(repo);
    if (sameFile(repo, "CURRICULUM/c/README.md")) {
      assertThat(result.violations()).isEmpty();
      assertThat(page(result, "docs/a.md").html()).contains("href=\"../curriculum/c/index.html\"");
    } else {
      assertThat(codes(result)).containsExactly("BROKEN_LINK");
    }
  }

  @Test
  void aRespelledLinkToAHintIsShownByItsCanonicalPathAndNeverRead() throws Exception {
    RepoFixture repo = repo().write("curriculum/x/hints/1.md", "SENTINEL-HINT-TEXT").write("docs/a.md", "# T\n\n[h](../CURRICULUM/X/HINTS/1.md)\n");
    SiteRenderer.Result result = render(repo);
    SiteRenderer.RenderedPage p = page(result, "docs/a.md");
    if (sameFile(repo, "CURRICULUM/X/HINTS/1.md")) {
      assertThat(result.violations()).isEmpty();
      assertThat(p.html()).contains("<code>curriculum/x/hints/1.md</code>").doesNotContain("<a ");
    } else {
      assertThat(codes(result)).containsExactly("BROKEN_LINK");
    }
    assertThat(p.html()).doesNotContain("SENTINEL");
    assertThat(p.text()).doesNotContain("SENTINEL");
  }

  @Test
  void aRespelledLinkToAFileOutsideTheRootsIsShownByItsCanonicalPath() throws Exception {
    RepoFixture repo = repo().write("modules/m/A.java", "class A {}").write("docs/a.md", "# T\n\n[A](../MODULES/m/A.JAVA)\n");
    SiteRenderer.Result result = render(repo);
    if (sameFile(repo, "MODULES/m/A.JAVA")) {
      assertThat(result.violations()).isEmpty();
      assertThat(page(result, "docs/a.md").html()).contains("A <code>modules/m/A.java</code>");
    } else {
      assertThat(codes(result)).containsExactly("BROKEN_LINK");
    }
  }

  @Test
  void aRespelledImageIsCopiedUnderItsCanonicalPath() throws Exception {
    RepoFixture repo = repo().write("docs/img/a.png", "png").write("docs/a.md", "# T\n\n![d](../DOCS/IMG/A.PNG)\n");
    SiteRenderer.Result result = render(repo);
    SiteRenderer.RenderedPage p = page(result, "docs/a.md");
    if (sameFile(repo, "DOCS/IMG/A.PNG")) {
      // The copy is keyed by the tracked spelling, so the site has one file, not two.
      assertThat(result.violations()).isEmpty();
      assertThat(p.images()).containsExactly("docs/img/a.png");
      assertThat(p.html()).contains("src=\"img/a.png\"");
    } else {
      assertThat(codes(result)).containsExactly("IMAGE_MISSING");
      assertThat(p.images()).isEmpty();
    }
  }

  @Test
  void aRespelledImageInAnExcludedOrForeignPlaceIsNotCopied() throws Exception {
    RepoFixture repo = repo().write("curriculum/x/hints/d.png", "png").write("modules/m/d.png", "png")
        .write("docs/a.md", "# T\n\n![h](../CURRICULUM/x/HINTS/d.png)\n\n![m](../MODULES/m/d.png)\n");
    SiteRenderer.Result result = render(repo);
    assertThat(page(result, "docs/a.md").images()).isEmpty();
    if (sameFile(repo, "CURRICULUM/x/HINTS/d.png")) {
      assertThat(codes(result)).containsExactly("ASSET_EXCLUDED", "ASSET_OUTSIDE_PUBLICATION_ROOT");
    } else {
      assertThat(codes(result)).containsExactly("IMAGE_MISSING", "IMAGE_MISSING");
    }
  }

  @Test
  void aRespelledLinkThroughASymlinkIsStillRejected() throws Exception {
    posixOnly();
    RepoFixture repo = repo().write("hints/1.md", "SENTINEL-HINT-TEXT").write("docs/a.md", "# T\n\n[x](ALIAS/1.md)\n");
    Files.createSymbolicLink(repo.root().resolve("docs/alias"), repo.root().resolve("hints"));
    SiteRenderer.Result result = render(repo);
    assertThat(page(result, "docs/a.md").html()).doesNotContain("SENTINEL").doesNotContain("<a ");
    assertThat(codes(result)).hasSize(1);
    if (sameFile(repo, "docs/ALIAS/1.md")) {
      assertThat(codes(result)).containsExactly("SYMLINK_NOT_PUBLISHED");
    } else {
      assertThat(codes(result)).containsExactly("BROKEN_LINK");
    }
  }

  // ---- Gap 3: a percent-encoded path is decoded once (UTF-8) and then judged like any other path.

  private int fixtures;

  /** A repository with a few files of every kind, and a page docs/a.md that holds {@code markdown}. */
  private SiteRenderer.Result renderWith(String markdown) throws IOException {
    Files.writeString(tmp.resolve("outside.md"), "# O\n");
    RepoFixture repo = RepoFixture.create(tmp.resolve("e" + fixtures++))
        .write("docs/z.md", "# Z\n\n## \u00dcberblick\n")
        .write("docs/img/my pic.png", "png")
        .write("docs/img/p.png", "png")
        .write("docs/img/\u00fcber~1.png", "png")
        .write("curriculum/x/hints/1.md", "SENTINEL-HINT-TEXT")
        .write("curriculum/x/hints/d.png", "png")
        .write("modules/m/My File.java", "class A {}")
        .write("modules/m/%2e.txt", "literal name")
        .write("modules/m/a+b.txt", "plus")
        .write("docs/a.md", "# T\n\n## \u00dcberblick\n\n" + markdown + "\n");
    return render(repo);
  }

  @Test
  void anEncodedSpaceIsDecodedBeforeTheFileIsLookedUp() throws Exception {
    SiteRenderer.Result result = renderWith("[A](../modules/m/My%20File.java)");
    assertThat(result.violations()).isEmpty();
    assertThat(page(result, "docs/a.md").html()).contains("A <code>modules/m/My File.java</code>");
  }

  @Test
  void anEncodedPageNameIsTheSamePageAsTheUnencodedOne() throws Exception {
    SiteRenderer.Result result = renderWith("[z](z%2Emd) and [z2](%7Ez.md)");
    assertThat(codes(result)).containsExactly("BROKEN_LINK"); // ~z.md is no page; z%2Emd is
    assertThat(page(result, "docs/a.md").html()).contains("href=\"z.html\"");
  }

  @Test
  void aPlusSignIsALiteralPlus() throws Exception {
    SiteRenderer.Result result = renderWith("[p](../modules/m/a+b.txt)");
    assertThat(result.violations()).isEmpty();
    assertThat(page(result, "docs/a.md").html()).contains("<code>modules/m/a+b.txt</code>");
  }

  @Test
  void anEncodedPathIsJudgedExactlyLikeItsDecodedForm() throws Exception {
    List<String[]> pairs = List.of(
        new String[] {"%2e%2e/%2e%2e/outside.md", "../../outside.md"},
        new String[] {"%2E%2E/%2E%2E/outside.md", "../../outside.md"},
        new String[] {"..%2F..%2Foutside.md", "../../outside.md"},
        new String[] {"%2e%2e/curriculum/x/hints/1.md", "../curriculum/x/hints/1.md"},
        new String[] {"../curriculum/x/hint%73/1.md", "../curriculum/x/hints/1.md"},
        new String[] {"../curriculum/x/%48INTS/1.md", "../curriculum/x/HINTS/1.md"},
        new String[] {"../curriculum/x/hints%2F1.md", "../curriculum/x/hints/1.md"},
        new String[] {"%2e%2e/%2e%2e/curriculum/x/hints/1.md", "../../curriculum/x/hints/1.md"},
        new String[] {"nope%2Emd", "nope.md"},
        new String[] {"%2e%2e/modules/m/My%20File.java", "../modules/m/My File.java"},
        new String[] {"%2e%2e/nope%2ejava", "../nope.java"});
    for (String[] pair : pairs) {
      SiteRenderer.Result encoded = renderWith("[x](" + pair[0] + ")");
      SiteRenderer.Result plain = renderWith("[x](<" + pair[1] + ">)");
      assertThat(codes(encoded)).as(pair[0]).isEqualTo(codes(plain));
      assertThat(page(encoded, "docs/a.md").html()).as(pair[0]).isEqualTo(page(plain, "docs/a.md").html());
      assertThat(page(encoded, "docs/a.md").html()).as(pair[0]).doesNotContain("SENTINEL");
      assertThat(page(encoded, "docs/a.md").text()).as(pair[0]).doesNotContain("SENTINEL");
    }
  }

  @Test
  void anEncodedDotDotThatLeavesTheRepositoryIsAnEscape() throws Exception {
    SiteRenderer.Result result = renderWith("[x](%2e%2e/%2e%2e/outside.md)");
    assertThat(codes(result)).containsExactly("LINK_ESCAPES_REPOSITORY");
    assertThat(page(result, "docs/a.md").html()).doesNotContain("<a ").doesNotContain("outside");
  }

  @Test
  void anEncodedPathToAHintIsShownAsAPlainPathAndNeverRead() throws Exception {
    SiteRenderer.Result result = renderWith("[h](%2e%2e/curriculum/x/hints/1.md)");
    assertThat(result.violations()).isEmpty();
    SiteRenderer.RenderedPage p = page(result, "docs/a.md");
    assertThat(p.html()).contains("<code>curriculum/x/hints/1.md</code>").doesNotContain("<a ").doesNotContain("SENTINEL");
    assertThat(p.text()).doesNotContain("SENTINEL");
  }

  @Test
  void aDoubleEncodedPathIsDecodedOnceSoItIsALiteralName() throws Exception {
    SiteRenderer.Result literal = renderWith("[t](../modules/m/%252e.txt)");
    assertThat(literal.violations()).isEmpty();
    assertThat(page(literal, "docs/a.md").html()).contains("<code>modules/m/%2e.txt</code>");
    // %252e%252e is the name "%2e%2e", not "..": it names no file, and it is no escape.
    SiteRenderer.Result notDotDot = renderWith("[x](%252e%252e/outside.md)");
    assertThat(codes(notDotDot)).containsExactly("BROKEN_LINK");
  }

  @Test
  void malformedEncodingsAreRejectedAndTheTextIsKept() throws Exception {
    for (String bad : List.of("%", "a%", "%4", "%zz", "%G1", "%ff", "%C3", "%C3%28", "%E2%82", "x%2")) {
      SiteRenderer.Result result = renderWith("[keep](" + bad + ".md)");
      assertThat(codes(result)).as(bad).containsExactly("UNSAFE_URL");
      assertThat(result.violations().get(0).message()).as(bad).contains("percent");
      assertThat(page(result, "docs/a.md").html()).as(bad).contains("keep").doesNotContain("<a ");
    }
  }

  @Test
  void anEncodedNulControlCharacterOrBackslashIsRejected() throws Exception {
    for (String bad : List.of("a%00b.md", "a%0Ab.md", "a%0db.md", "a%09b.md", "a%1Fb.md", "a%7Fb.md", "..%5C..%5Coutside.md", "a%5cb.md", "%c2%80x.md")) {
      SiteRenderer.Result result = renderWith("[keep](" + bad + ")");
      assertThat(codes(result)).as(bad).containsExactly("UNSAFE_URL");
      assertThat(page(result, "docs/a.md").html()).as(bad).contains("keep").doesNotContain("<a ");
    }
  }

  @Test
  void aPathThatDecodesToAnAddressWithASchemeIsRejected() throws Exception {
    for (String bad : List.of("javascript%3Aalert(1)", "%6Aavascript:alert(1)", "%68ttp%3A%2F%2Fexample.org%2Fx", "mailto%3Ax%40example.org", "%2F%2Fcdn.example.org%2Fx.md")) {
      SiteRenderer.Result result = renderWith("[keep](" + bad + ")");
      assertThat(codes(result)).as(bad).containsExactly("UNSAFE_URL");
      assertThat(page(result, "docs/a.md").html()).as(bad).doesNotContain("<a ").doesNotContain("javascript").doesNotContain("href=");
    }
  }

  @Test
  void anEncodedFragmentMatchesTheHeadingIdItNames() throws Exception {
    SiteRenderer.Result result = renderWith("[same](#%C3%BCberblick) and [other](z.md#%c3%bcberblick) and [raw](#\u00fcberblick)");
    assertThat(result.violations()).isEmpty();
    String html = page(result, "docs/a.md").html();
    assertThat(html).contains("href=\"#\u00fcberblick\"").contains("href=\"z.html#\u00fcberblick\"");
  }

  @Test
  void aFragmentIsDecodedOnceAndAMalformedOneIsRejected() throws Exception {
    assertThat(codes(renderWith("[x](#%25C3%25BCberblick)"))).containsExactly("BROKEN_ANCHOR");
    for (String bad : List.of("#%", "#%zz", "#%C3", "z.md#%ff", "#a%00b", "#a%0Ab")) {
      SiteRenderer.Result result = renderWith("[keep](" + bad + ")");
      assertThat(codes(result)).as(bad).containsExactly("UNSAFE_URL");
      assertThat(page(result, "docs/a.md").html()).as(bad).contains("keep").doesNotContain("<a ");
    }
  }

  @Test
  void anEncodedImagePathIsDecodedAndJudgedLikeAnyOther() throws Exception {
    SiteRenderer.Result ok = renderWith("![d](img/my%20pic.png)");
    assertThat(ok.violations()).isEmpty();
    assertThat(page(ok, "docs/a.md").images()).containsExactly("docs/img/my pic.png");
    assertThat(page(ok, "docs/a.md").html()).contains("src=\"img/my%20pic.png\"");

    SiteRenderer.Result hint = renderWith("![h](%2e%2e/curriculum/x/%68ints/d.png)");
    assertThat(codes(hint)).containsExactly("ASSET_EXCLUDED");
    assertThat(page(hint, "docs/a.md").images()).isEmpty();

    SiteRenderer.Result escape = renderWith("![e](%2e%2e/%2e%2e/outside.png)");
    assertThat(codes(escape)).containsExactly("LINK_ESCAPES_REPOSITORY");

    SiteRenderer.Result foreign = renderWith("![o](%2e%2e/modules/m/d%2Epng)");
    assertThat(codes(foreign)).containsExactly("IMAGE_MISSING");

    for (String bad : List.of("img/%zz.png", "img/%.png", "img/a%00.png", "img/a%5Cb.png", "img/%ff.png")) {
      SiteRenderer.Result result = renderWith("![keep](" + bad + ")");
      assertThat(codes(result)).as(bad).containsExactly("UNSAFE_URL");
      assertThat(page(result, "docs/a.md").images()).as(bad).isEmpty();
    }
    assertThat(codes(renderWith("![x](%2F%2Fcdn.example.org%2Fa.png)"))).containsExactly("REMOTE_RESOURCE");
    assertThat(codes(renderWith("![x](data%3Aimage%2Fpng%3Bbase64%2CAAAA)"))).containsExactly("UNSAFE_URL");
  }

  @Test
  void aDoubleEncodedImagePathIsALiteralName() throws Exception {
    // %252e%252e is the name "%2e%2e", so the image is not found; it is not a way to reach the parent directory.
    SiteRenderer.Result result = renderWith("![x](%252e%252e/modules/m/d.png)");
    assertThat(codes(result)).containsExactly("IMAGE_MISSING");
  }

  @Test
  void anImageWithUnusualCharactersIsLinkedWithAnEncodedAddress() throws Exception {
    SiteRenderer.Result result = renderWith("![u](img/%C3%BCber%7E1.png)");
    assertThat(result.violations()).isEmpty();
    assertThat(page(result, "docs/a.md").images()).containsExactly("docs/img/\u00fcber~1.png");
    assertThat(page(result, "docs/a.md").html()).contains("src=\"img/%C3%BCber~1.png\"");
  }

  @Test
  void theDecoderTable() {
    assertThat(LinkResolver.decode("plain/path.md")).isEqualTo(new LinkResolver.Decoded("plain/path.md", null));
    assertThat(LinkResolver.decode("a%20b%2Fc%2e").value()).isEqualTo("a b/c.");
    assertThat(LinkResolver.decode("%C3%BC%e2%82%AC%F0%9F%98%80").value()).isEqualTo("\u00fc\u20ac\ud83d\ude00");
    assertThat(LinkResolver.decode("\u00fc%41").value()).isEqualTo("\u00fcA");
    assertThat(LinkResolver.decode("%252e").value()).isEqualTo("%2e");
    assertThat(LinkResolver.decode("a+b").value()).isEqualTo("a+b");
    assertThat(LinkResolver.decode("%\u0663\u0663").problem()).isNotNull(); // an Arabic-Indic digit is no hex digit
    assertThat(LinkResolver.decode("%0\uff11").problem()).isNotNull();
    assertThat(LinkResolver.decode("%4").problem()).isNotNull();
    assertThat(LinkResolver.decode("%41%").problem()).isNotNull();
    assertThat(LinkResolver.decode("%ed%a0%80").problem()).isNotNull(); // a surrogate half is not UTF-8
    assertThat(LinkResolver.decode("%c0%af").problem()).isNotNull(); // an overlong "/"
    assertThat(LinkResolver.decode("%00").problem()).isNotNull();
    assertThat(LinkResolver.decode("%7f").problem()).isNotNull();
    assertThat(LinkResolver.decode("%c2%9f").problem()).isNotNull();
    assertThat(LinkResolver.decode("%5C").problem()).isNotNull();
    assertThat(LinkResolver.decode("%20").problem()).isNull();
  }
}

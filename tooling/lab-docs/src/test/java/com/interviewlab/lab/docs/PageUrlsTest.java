package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PageUrlsTest {

  @Test
  void theRootReadmeIsTheIndex() {
    assertThat(PageUrls.of("README.md")).isEqualTo("index.html");
  }

  @Test
  void aDirectoryReadmeIsThatDirectorysIndex() {
    assertThat(PageUrls.of("curriculum/020-data-structures/README.md")).isEqualTo("curriculum/020-data-structures/index.html");
  }

  @Test
  void anyOtherMarkdownFileKeepsItsNameWithAHtmlExtension() {
    assertThat(PageUrls.of("docs/testing/TEST_STRATEGY.md")).isEqualTo("docs/testing/TEST_STRATEGY.html");
    assertThat(PageUrls.of("CONTRIBUTING.md")).isEqualTo("CONTRIBUTING.html");
  }

  @Test
  void aFileNamedLikeAReadmeButNotExactlyIsNotAnIndex() {
    assertThat(PageUrls.of("docs/README-old.md")).isEqualTo("docs/README-old.html");
    assertThat(PageUrls.of("docs/readme.md")).isEqualTo("docs/readme.html");
  }

  @Test
  void relativeLinksBetweenUrls() {
    assertThat(PageUrls.relative("docs/a.html", "docs/b.html")).isEqualTo("b.html");
    assertThat(PageUrls.relative("docs/x/y.html", "docs/z.html")).isEqualTo("../z.html");
    assertThat(PageUrls.relative("index.html", "docs/a.html")).isEqualTo("docs/a.html");
    assertThat(PageUrls.relative("a/b.html", "c/d.html")).isEqualTo("../c/d.html");
    assertThat(PageUrls.relative("a/b.html", "a/b.html")).isEqualTo("b.html");
    assertThat(PageUrls.relative("docs/a/index.html", "docs/a/index.html")).isEqualTo("index.html");
    assertThat(PageUrls.relative("a/b/c/d.html", "index.html")).isEqualTo("../../../index.html");
  }

  @ParameterizedTest
  @ValueSource(strings = {"docs/a b.md", "docs/a#b.md", "docs/a?.md", "docs/a%20b.md", "/abs.md", "../x.md", "docs/../x.md", "docs\\x.md", "notes.txt", "docs/x.MD", ""})
  void aPathThatCannotBeASafeUrlIsRejected(String path) {
    assertThatThrownBy(() -> PageUrls.of(path)).isInstanceOf(IllegalArgumentException.class);
  }
}

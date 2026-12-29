package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.docs.SiteTree.Entry;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The page hierarchy that the sitemap, the listings, and the page template all read. */
class SiteTreeTest {

  private static Entry page(String url) {
    return new Entry(url, url, -1);
  }

  private static Entry unit(String url, int rank) {
    return new Entry(url, "t" + rank, rank);
  }

  private static List<String> urls(List<Entry> entries) {
    return entries.stream().map(Entry::url).toList();
  }

  @Test
  void theParentOfAnIndexPageIsTheIndexOfTheParentDirectory() {
    SiteTree tree = new SiteTree(List.of(page("index.html"), page("docs/index.html"), page("docs/testing/index.html")));
    assertThat(tree.parentUrl("docs/testing/index.html")).isEqualTo("docs/index.html");
    assertThat(tree.parentUrl("docs/index.html")).isEqualTo("index.html");
    assertThat(tree.parentUrl("index.html")).isNull();
  }

  @Test
  void theParentOfAFileIsTheIndexOfItsDirectory() {
    SiteTree tree = new SiteTree(List.of(page("index.html"), page("CONTRIBUTING.html"), page("docs/index.html"), page("docs/a.html")));
    assertThat(tree.parentUrl("CONTRIBUTING.html")).isEqualTo("index.html");
    assertThat(tree.parentUrl("docs/a.html")).isEqualTo("docs/index.html");
  }

  @Test
  void aMissingIndexIsSkippedOnTheWayUp() {
    SiteTree tree = new SiteTree(List.of(page("index.html"), page("docs/index.html"), page("docs/x/y/z.html")));
    assertThat(tree.parentUrl("docs/x/y/z.html")).isEqualTo("docs/index.html");
  }

  @Test
  void theChainRunsFromTheRootToThePage() {
    SiteTree tree = new SiteTree(List.of(page("index.html"), page("docs/index.html"), page("docs/a/index.html"), page("docs/a/b.html")));
    assertThat(urls(tree.chain("docs/a/b.html"))).containsExactly("index.html", "docs/index.html", "docs/a/index.html", "docs/a/b.html");
    assertThat(urls(tree.chain("index.html"))).containsExactly("index.html");
  }

  @Test
  void unitsComeInCurriculumRankNotInNameOrder() {
    SiteTree tree = new SiteTree(List.of(page("c/index.html"), unit("c/a/index.html", 1), unit("c/b/index.html", 0)));
    assertThat(urls(tree.children("c/index.html"))).containsExactly("c/b/index.html", "c/a/index.html");
  }

  @Test
  void unitsComeBeforeOtherChildren() {
    SiteTree tree = new SiteTree(List.of(page("c/index.html"), page("c/0-first.html"), unit("c/z/index.html", 0)));
    assertThat(urls(tree.children("c/index.html"))).containsExactly("c/z/index.html", "c/0-first.html");
  }

  @Test
  void numbersCompareAsNumbersThenNamesIgnoringCase() {
    SiteTree tree = new SiteTree(List.of(page("d/index.html"), page("d/10-b.html"), page("d/9-a.html"), page("d/Beta.html"), page("d/alpha.html"), page("d/Alpha.html")));
    assertThat(urls(tree.children("d/index.html"))).containsExactly("d/9-a.html", "d/10-b.html", "d/Alpha.html", "d/alpha.html", "d/Beta.html");
  }

  @Test
  void aNumberlessNameSortsAfterEveryNumberedOne() {
    SiteTree tree = new SiteTree(List.of(page("d/index.html"), page("d/aaa.html"), page("d/999-z.html")));
    assertThat(urls(tree.children("d/index.html"))).containsExactly("d/999-z.html", "d/aaa.html");
  }

  @Test
  void theTopOfDocsHasAFixedOrderThenEverythingElseAlphabetically() {
    SiteTree tree = new SiteTree(List.of(
        page("docs/index.html"), page("docs/zzz/index.html"), page("docs/reviews/index.html"), page("docs/aaa/index.html"), page("docs/planning/index.html"),
        page("docs/architecture/index.html"), page("docs/testing/index.html"), page("docs/curriculum/index.html")));
    assertThat(urls(tree.children("docs/index.html"))).containsExactly(
        "docs/testing/index.html", "docs/architecture/index.html", "docs/planning/index.html", "docs/reviews/index.html",
        "docs/aaa/index.html", "docs/curriculum/index.html", "docs/zzz/index.html");
  }

  @Test
  void theFixedDocsOrderAppliesOnlyDirectlyUnderDocs() {
    SiteTree tree = new SiteTree(List.of(page("docs/x/index.html"), page("docs/x/testing/index.html"), page("docs/x/aaa/index.html")));
    assertThat(urls(tree.children("docs/x/index.html"))).containsExactly("docs/x/aaa/index.html", "docs/x/testing/index.html");
  }

  @Test
  void siblingsAreTheOtherChildrenOfTheParent() {
    SiteTree tree = new SiteTree(List.of(page("index.html"), page("docs/index.html"), page("docs/a.html"), page("docs/b.html"), page("docs/c.html")));
    assertThat(urls(tree.siblings("docs/b.html"))).containsExactly("docs/a.html", "docs/c.html");
    assertThat(tree.siblings("index.html")).isEmpty();
  }

  @Test
  void aPageThatHasNoChildrenHasAnEmptyList() {
    SiteTree tree = new SiteTree(List.of(page("index.html"), page("a.html")));
    assertThat(tree.children("a.html")).isEmpty();
  }

  @Test
  void sectionsComeFromTheAddress() {
    assertThat(SiteTree.sectionOf("index.html")).isEqualTo(Section.START);
    assertThat(SiteTree.sectionOf("sitemap.html")).isEqualTo(Section.START);
    assertThat(SiteTree.sectionOf("curriculum/index.html")).isEqualTo(Section.LEARN);
    assertThat(SiteTree.sectionOf("curriculum/x/y.html")).isEqualTo(Section.LEARN);
    assertThat(SiteTree.sectionOf("docs/index.html")).isEqualTo(Section.PROJECT);
    assertThat(SiteTree.sectionOf("docs/curriculum/index.html")).isEqualTo(Section.REFERENCE);
    assertThat(SiteTree.sectionOf("docs/curriculum/x.html")).isEqualTo(Section.REFERENCE);
    assertThat(SiteTree.sectionOf("docs/curriculumx/x.html")).isEqualTo(Section.PROJECT);
    assertThat(SiteTree.sectionOf("curriculumx/x.html")).isEqualTo(Section.START);
  }

  @Test
  void aSectionStartsWhereItsParentIsInAnotherSection() {
    SiteTree tree = new SiteTree(List.of(
        page("index.html"), page("CONTRIBUTING.html"), page("curriculum/index.html"), page("curriculum/u.html"), page("docs/index.html"),
        page("docs/curriculum/index.html"), page("docs/curriculum/r.html"), page("docs/p.html")));
    assertThat(urls(tree.sectionRoots(Section.START))).containsExactly("index.html");
    assertThat(urls(tree.sectionRoots(Section.LEARN))).containsExactly("curriculum/index.html");
    assertThat(urls(tree.sectionRoots(Section.REFERENCE))).containsExactly("docs/curriculum/index.html");
    assertThat(urls(tree.sectionRoots(Section.PROJECT))).containsExactly("docs/index.html");
    assertThat(urls(tree.sectionChildren("docs/index.html"))).containsExactly("docs/p.html");
    assertThat(urls(tree.children("docs/index.html"))).containsExactly("docs/curriculum/index.html", "docs/p.html");
  }
}

package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Phase 5, Task 6 (Task 5 as amended by Independent Review 007): the search index is built from the
 * pages the site publishes, in navigation order, and from nothing else.
 */
class SearchDocumentsTest {

  private static final String U1 = "curriculum/010-d/010-foundation/010-a/010-s/010-u/";

  @Test
  void everyRealPageIsADocumentAndNoGeneratedPageIs(@TempDir Path tmp) throws Exception {
    Site site = Assembling.assemble(NavigationTest.fullFixture(tmp));
    List<SearchDocument> documents = SearchDocuments.of(site);
    List<String> real = site.pages().stream().filter(p -> !Site.isGenerated(p)).map(SitePage::url).sorted().toList();
    List<String> generated = site.pages().stream().filter(Site::isGenerated).map(SitePage::url).sorted().toList();
    assertThat(generated).contains("sitemap.html", "curriculum/index.html", "docs/index.html");
    assertThat(documents).extracting(SearchDocument::url).containsExactlyInAnyOrderElementsOf(real).doesNotContainAnyElementsOf(generated).doesNotHaveDuplicates();
  }

  @Test
  void aDocumentCarriesTheTitleTheHeadingsAndThePlainTextOfItsPage(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp).write("docs/a.md", "# Arrays\n\nThe **sumRange** method.\n\n## Half-open ranges\n\nText `x`.\n");
    SearchDocument document = SearchDocuments.of(Assembling.assemble(repo)).stream().filter(d -> d.url().equals("docs/a.html")).findFirst().orElseThrow();
    assertThat(document.title()).isEqualTo("Arrays");
    assertThat(document.headings()).containsExactly("Arrays", "Half-open ranges");
    assertThat(document.text()).isEqualTo("Arrays The sumRange method. Half-open ranges Text x.");
  }

  @Test
  void theBreadcrumbIsTheTitlesAboveThePageJoinedWithArrows(@TempDir Path tmp) throws Exception {
    Site site = Assembling.assemble(NavigationTest.fullFixture(tmp));
    List<SearchDocument> documents = SearchDocuments.of(site);
    assertThat(documents).filteredOn(d -> d.url().equals("docs/planning/note.html")).singleElement().satisfies(d -> assertThat(d.breadcrumb()).isEqualTo("Home > Docs > Planning"));
    assertThat(documents).filteredOn(d -> d.url().equals("index.html")).singleElement().satisfies(d -> assertThat(d.breadcrumb()).isEmpty());
    assertThat(documents).filteredOn(d -> d.url().equals("CONTRIBUTING.html")).singleElement().satisfies(d -> assertThat(d.breadcrumb()).isEqualTo("Home"));
  }

  @Test
  void documentsAreInNavigationOrderNotAddressOrder(@TempDir Path tmp) throws Exception {
    Site site = Assembling.assemble(NavigationTest.fullFixture(tmp));
    assertThat(SearchDocuments.of(site))
        .extracting(SearchDocument::url)
        .containsExactly(
            "index.html",
            "CONTRIBUTING.html",
            "curriculum/010-d/010-foundation/010-a/010-s/010-u/index.html",
            "curriculum/010-d/010-foundation/010-a/010-s/010-u/assessment.html",
            "curriculum/010-d/010-foundation/010-a/010-s/020-u/index.html",
            "curriculum/010-d/010-foundation/010-a/010-s/020-u/assessment.html",
            "docs/curriculum/ROADMAP.html",
            "docs/planning/note.html");
  }

  @Test
  void unitsAreInCurriculumOrderWhateverTheirIds(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp);
    UnitYaml.of("ZZZ-1").title("Zed").into(repo, "010-d/010-foundation/010-a/010-s/010-first");
    UnitYaml.of("AAA-1").title("Aye").into(repo, "010-d/010-foundation/010-a/010-s/020-second");
    List<String> titles = SearchDocuments.of(Assembling.assemble(repo)).stream().map(SearchDocument::title).collect(Collectors.toList());
    assertThat(titles.indexOf("Unit ZZZ-1")).isGreaterThanOrEqualTo(0).isLessThan(titles.indexOf("Unit AAA-1"));
  }

  @Test
  void aPageWithoutAProvenanceEntryCannotBeIndexed(@TempDir Path tmp) throws Exception {
    Site site = Assembling.assemble(NavigationTest.fullFixture(tmp));
    List<Provenance> without = site.manifest().stream().filter(p -> !p.outputPath().equals("docs/planning/note.html")).toList();
    Site broken = new Site(site.pages(), site.units(), without, site.violations(), site.warnings());
    assertThatThrownBy(() -> SearchDocuments.of(broken)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("docs/planning/note.html").hasMessageContaining("provenance");
  }

  @Test
  void aPageWhoseEntryIsNotAPageEntryCannotBeIndexed(@TempDir Path tmp) throws Exception {
    Site site = Assembling.assemble(NavigationTest.fullFixture(tmp));
    List<Provenance> changed =
        site.manifest().stream().map(p -> p.outputPath().equals("docs/planning/note.html") ? new Provenance(p.outputPath(), Provenance.Kind.GENERATED, p.sources()) : p).toList();
    Site broken = new Site(site.pages(), site.units(), changed, site.violations(), site.warnings());
    assertThatThrownBy(() -> SearchDocuments.of(broken)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("docs/planning/note.html");
  }

  @Test
  void hintTextIsInNoDocumentAndNoTerm(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp).unit("U-1", "010-d/010-foundation/010-a/010-s/010-u", "hints/");
    repo.write(U1 + "hints/1.md", "# zanzibarquux\n\nhintOnlyHelper is the trick.\n");
    repo.write("docs/a.md", "# A\n\nSee [the hint](../" + U1 + "hints/1.md).\n");
    List<SearchDocument> documents = SearchDocuments.of(Assembling.assemble(repo));
    String everything = documents.stream().map(d -> d.title() + " " + String.join(" ", d.headings()) + " " + d.text() + " " + d.breadcrumb()).collect(Collectors.joining("\n"));
    assertThat(everything).doesNotContain("zanzibarquux").doesNotContain("hintOnlyHelper");
    String script = SearchIndex.build(documents).toScript();
    assertThat(script).doesNotContain("zanzibarquux").doesNotContain("hintonlyhelper").doesNotContain("zanzibar");
  }

  @Test
  void theDocumentsBuildAnIndexThatFindsAUnitByAMethodNamePart(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp).unit("U-1", "010-d/010-foundation/010-a/010-s/010-u", "hints/");
    repo.write(U1 + "README.md", "# Unit U-1\n\nImplement sumRange over a half-open range.\n");
    SearchIndex index = SearchIndex.build(SearchDocuments.of(Assembling.assemble(repo)));
    assertThat(index.query("range", 5)).extracting(SearchIndex.Hit::title).first().isEqualTo("Unit U-1");
    assertThat(index.query("sumrange", 5)).hasSize(1);
  }
}

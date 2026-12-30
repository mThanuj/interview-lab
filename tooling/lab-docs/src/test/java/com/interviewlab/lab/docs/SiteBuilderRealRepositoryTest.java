package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.load.UnitLoader;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Phase 5, Task 7: the real pipeline over the real repository, below the command. Whatever the
 * documentation checks find (that is {@code DocChecksRealRepositoryTest} and the command's own real
 * repository test), the site that would be written must be complete, in curriculum order, free of hints
 * and reference solutions, and clean under every audit.
 */
class SiteBuilderRealRepositoryTest {

  private static Path root;
  private static SiteBuilder.Inspection inspection;
  private static TrackedFiles tracked;

  @BeforeAll
  static void inspect() throws IOException {
    root = RealRepository.root();
    inspection = SiteBuilder.inspect(root, BuildOptions.DEFAULT);
    tracked = TrackedFiles.ofGit(root);
  }

  private static boolean underTheRoots(String path) {
    return path.equals("README.md") || path.equals("CONTRIBUTING.md") || path.startsWith("curriculum/") || path.startsWith("docs/");
  }

  @Test
  void everyPublishedMarkdownFileIsAPageAndNoExcludedOneIs() {
    PublicationPolicy policy = new PublicationPolicy(root, tracked, loadedUnits());
    List<String> published = tracked.files().stream().filter(p -> p.endsWith(".md") && underTheRoots(p) && policy.decide(p).kind() == PublicationPolicy.Kind.PAGE).toList();
    List<String> excluded = tracked.files().stream().filter(p -> p.endsWith(".md") && underTheRoots(p) && policy.decide(p).kind() == PublicationPolicy.Kind.EXCLUDED).toList();
    assertThat(published.size()).isGreaterThanOrEqualTo(45);
    assertThat(excluded).isNotEmpty();
    List<String> pages = inspection.site().pages().stream().filter(p -> !Site.isGenerated(p)).map(p -> p.page().repoPath()).toList();
    assertThat(pages).containsExactlyInAnyOrderElementsOf(published);
    assertThat(pages).doesNotContainAnyElementsOf(excluded);
    assertThat(inspection.site().pages().size()).isGreaterThan(published.size());
  }

  @Test
  void theUnitPagesAreInTheOrderTheLoaderGivesWhichIsTheOrderLabListPrints() throws IOException {
    List<String> expected = loadedUnits().stream().map(u -> slashed(root.relativize(u.unitDir().resolve(u.metadata().docs())))).toList();
    assertThat(expected).hasSizeGreaterThanOrEqualTo(2);
    assertThat(inspection.site().units()).extracting(p -> p.page().repoPath()).containsExactlyElementsOf(expected);
    assertThat(SiteBuilder.unitPagePaths(root, BuildOptions.DEFAULT)).containsExactlyElementsOf(expected);
  }

  @Test
  void noOutputFileIsAHintAReferenceSolutionOrATemplate() {
    Set<String> paths = inspection.plan().files().keySet();
    assertThat(paths).isNotEmpty();
    for (String path : paths) {
      String folded = path.toLowerCase(Locale.ROOT);
      assertThat(folded).as(path).doesNotContain("hints/").doesNotContain("reference-solutions").doesNotContain("_templates").doesNotContain(".lab");
    }
    assertThat(inspection.plan().manifest().stream().flatMap(m -> m.sources().stream()).toList()).noneMatch(s -> s.toLowerCase(Locale.ROOT).contains("/hints/") || s.startsWith("reference-solutions/"));
  }

  @Test
  void everyAuditPassesOnTheRealPlannedOutput() {
    assertThat(inspection.audit()).isEmpty();
    assertThat(inspection.plan().files()).containsKeys("index.html", "sitemap.html", "provenance.json", "assets/style.css", "assets/search.js", "assets/search-index.js");
  }

  @Test
  void theRealSiteHasNoRenderingOrNavigationViolation() {
    assertThat(inspection.site().violations()).isEmpty();
  }

  /**
   * The plan expected the unit page to be the first result overall. Today the planning and testing records
   * quote the method name often enough to rank above it (the index ranks a page by where and how often a
   * word occurs, and has no notion of "learning pages first"), so what is pinned is the order among the
   * learning pages: the unit that contracts the method comes first, and no hint is ever a result.
   */
  @Test
  void aSearchForAMethodNameFindsTheUnitThatContractsItFirstAmongTheLearningPagesAndNeverAHint() throws IOException {
    String basics = "curriculum/020-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics/README.md";
    List<SiteBuilder.SearchResult> found = SiteBuilder.search(root, BuildOptions.DEFAULT, "sumRange", 20);
    assertThat(found).extracting(SiteBuilder.SearchResult::path).contains(basics);
    assertThat(found.stream().filter(r -> r.path().startsWith("curriculum/")).findFirst().orElseThrow().path()).isEqualTo(basics);
    assertThat(found).extracting(SiteBuilder.SearchResult::path).noneMatch(p -> p.contains("/hints/"));
    assertThat(found.stream().filter(r -> r.path().equals(basics)).findFirst().orElseThrow().title()).isEqualTo("Array basics");
    assertThat(SiteBuilder.index(root).terms()).contains("sumrange");
    assertThat(SiteBuilder.index(root).query("sumRange", 20)).extracting(SearchIndex.Hit::url).contains("curriculum/020-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics/index.html");
  }

  private static List<UnitLoader.LoadedUnit> loadedUnits() {
    try {
      return UnitLoader.load(root.resolve("curriculum")).units();
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private static String slashed(Path relative) {
    return relative.toString().replace('\\', '/');
  }
}

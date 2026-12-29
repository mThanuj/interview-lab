package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Phase 5, Task 6: {@link SpoilerAudit} over the real repository's hints and reference solutions. There is
 * no assembled site yet (that is the integrator's), so the output audited here is a stand-in made from the
 * real renderer and the real search index: every published page as HTML, and {@code search-index.js}.
 */
class SpoilerAuditRealRepositoryTest {

  private static Path root;
  private static TrackedFiles tracked;
  private static List<LoadedUnit> units;
  private static SpoilerAuditSecrets.Collected collected;

  @TempDir Path tmp;

  @BeforeAll
  static void load() throws IOException {
    root = RealRepository.root();
    tracked = TrackedFiles.ofGit(root);
    units = SourceSelector.trackedUnits(root, tracked, UnitLoader.load(root.resolve("curriculum")).units()).units();
    collected = SpoilerAuditSecrets.collect(root, tracked, units);
    render();
  }

  /** Every published page as an HTML file, rendered once; and the documents the search index is built from. */
  private static Map<String, byte[]> pageFiles;

  private static List<SearchDocument> documents;

  private static void render() throws IOException {
    SourceSelector.Selection selection = SourceSelector.select(root, tracked, units);
    SiteRenderer.Result rendered = SiteRenderer.render(root, tracked, units, selection);
    assertThat(rendered.violations()).isEmpty();
    pageFiles = new TreeMap<>();
    documents = new ArrayList<>();
    for (SiteRenderer.RenderedPage page : rendered.pages()) {
      String url = PageUrls.of(page.repoPath());
      String html = "<!doctype html><html><head><title>" + page.title() + "</title></head><body>" + page.html() + "</body></html>";
      pageFiles.put(url, html.getBytes(StandardCharsets.UTF_8));
      documents.add(new SearchDocument(url, page.title(), "", page.headings().stream().map(SiteRenderer.Heading::text).toList(), page.text()));
    }
  }

  /** A fresh copy of the stand-in output: the pages, and the real index built from them plus any extra index text. */
  private static Map<String, byte[]> standInOutput(String extraIndexText) {
    Map<String, byte[]> files = new TreeMap<>(pageFiles);
    List<SearchDocument> all = new ArrayList<>(documents);
    if (!extraIndexText.isEmpty()) {
      all.add(new SearchDocument("extra.html", "Extra", "", List.of(), extraIndexText));
    }
    files.put("search-index.js", SearchIndex.build(all).toScript().getBytes(StandardCharsets.UTF_8));
    return files;
  }

  private static List<Violation> audit(Map<String, byte[]> files) {
    return SpoilerAudit.audit(files, collected.secrets(), collected.publishedSourceTexts(), collected.visiblePaths());
  }

  private static String originFile(SpoilerAudit.Secret secret) {
    return secret.origin().substring(0, secret.origin().lastIndexOf(':'));
  }

  @Test
  void everyRealHintFileAndEveryRealReferenceOverlayFileContributesSecrets() {
    // the hint files, found here by their path alone, independently of the collector's rule
    Set<String> hintFiles = tracked.files().stream().filter(p -> p.startsWith("curriculum/") && p.contains("/hints/") && !p.startsWith("curriculum/_templates/")).collect(Collectors.toCollection(TreeSet::new));
    assertThat(hintFiles).hasSizeGreaterThanOrEqualTo(10);
    Set<String> overlayFiles =
        tracked.files().stream().filter(p -> p.startsWith("reference-solutions/") && p.contains("/src/main/java/")).collect(Collectors.toCollection(TreeSet::new));
    assertThat(overlayFiles).hasSizeGreaterThanOrEqualTo(2);

    Set<String> origins = collected.secrets().stream().map(SpoilerAuditRealRepositoryTest::originFile).collect(Collectors.toCollection(TreeSet::new));
    assertThat(origins).containsAll(hintFiles).containsAll(overlayFiles);
    assertThat(origins).noneMatch(o -> o.contains("_templates") || o.contains("negative-controls"));
    assertThat(origins).allMatch(o -> hintFiles.contains(o) || overlayFiles.contains(o));
  }

  @Test
  void realSecretsAreActiveAndTheRealPublishedSourcesAreThePagesAndTheUnitFiles() {
    Map<String, String> active = SpoilerAudit.activeSecrets(collected.secrets(), collected.publishedSourceTexts());
    assertThat(active.size()).isGreaterThanOrEqualTo(20);
    assertThat(collected.publishedSourceTexts().size()).isGreaterThanOrEqualTo(45);
    String hint = collected.secrets().stream().filter(s -> s.origin().endsWith("010-array-basics/hints/1.md:1")).findFirst().orElseThrow().text();
    assertThat(active).containsKey(SpoilerAudit.normalise(hint));
  }

  @Test
  void theRenderedRealRepositoryHasNoSecretInAnyFormAndNoDistinctiveIndexTerm() {
    Map<String, byte[]> files = standInOutput("");
    assertThat(files).containsKey("search-index.js").containsKey("index.html");
    assertThat(audit(files)).isEmpty();
  }

  @Test
  void theSameAuditOverTheWrittenDirectoryFindsNothingEither() throws IOException {
    Path out = tmp.resolve("site");
    for (Map.Entry<String, byte[]> file : standInOutput("").entrySet()) {
      Files.createDirectories(out.resolve(file.getKey()).getParent());
      Files.write(out.resolve(file.getKey()), file.getValue());
    }
    assertThat(SpoilerAudit.auditDirectory(out, root, tracked, units)).isEmpty();
  }

  @Test
  void aRealHintLineSeededIntoARealPageInAnyFormIsFound() {
    String hint = collected.secrets().stream().filter(s -> s.origin().endsWith("010-array-basics/hints/1.md:1")).findFirst().orElseThrow().text();
    String entities = hint.replace("&", "&amp;").replace("<", "&lt;").replace("`", "&#96;").replace(",", "&#x2c;");
    for (String form : List.of(hint, entities, hint.toUpperCase(), java.net.URLEncoder.encode(hint, StandardCharsets.UTF_8))) {
      Map<String, byte[]> files = standInOutput("");
      files.put("index.html", ("<p>" + form + "</p>").getBytes(StandardCharsets.UTF_8));
      List<Violation> found = audit(files);
      assertThat(found).as(form).extracting(Violation::code).containsExactly("SPOILER_IN_OUTPUT");
      assertThat(found.get(0).file()).isEqualTo(Path.of("index.html"));
      assertThat(found.get(0).message()).contains("010-array-basics/hints/1.md:1").doesNotContain(hint);
    }
  }

  @Test
  void aRealReferenceOnlyLineSeededIntoARealPageIsFound() {
    SpoilerAudit.Secret line =
        collected.secrets().stream()
            .filter(s -> s.origin().contains("reference-solutions/") && SpoilerAudit.normalise(s.text()).length() >= 30)
            .findFirst()
            .orElseThrow();
    Map<String, byte[]> files = standInOutput("");
    files.put("docs/x.html", ("<pre>" + line.text().replace("<", "&lt;").replace(">", "&gt;") + "</pre>").getBytes(StandardCharsets.UTF_8));
    List<Violation> found = audit(files);
    assertThat(found).extracting(Violation::code).containsExactly("SPOILER_IN_OUTPUT");
    assertThat(found.get(0).message()).contains(originFile(line));
  }

  @Test
  void aRealDistinctiveWordThatReachesTheIndexIsFound() {
    Map<String, String> distinctive = SpoilerAudit.distinctiveWords(collected.secrets(), collected.publishedSourceTexts(), collected.visiblePaths());
    assertThat(distinctive).isNotEmpty();
    String word = distinctive.keySet().stream().filter(w -> w.length() >= 6).findFirst().orElseThrow();
    List<Violation> found = audit(standInOutput("a page that mentions " + word + " by mistake"));
    assertThat(found).extracting(Violation::code).containsExactly("SPOILER_INDEX_TERM");
    assertThat(found.get(0).file()).isEqualTo(Path.of("search-index.js"));
  }
}

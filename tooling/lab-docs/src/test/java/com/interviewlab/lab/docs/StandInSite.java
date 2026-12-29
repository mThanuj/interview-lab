package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Test helper: the output of the real repository as far as it can be made without the assembled site,
 * which is the integrator's. Every published page rendered by the real renderer and wrapped in a minimal
 * HTML document, and {@code search-index.js} built by the real index from the same pages. The audits are
 * run over it so that they meet real documents, not only fixtures.
 */
final class StandInSite {

  final Path root;
  final TrackedFiles tracked;
  final List<LoadedUnit> units;
  private final Map<String, byte[]> pages = new TreeMap<>();
  private final List<SearchDocument> documents = new ArrayList<>();

  private StandInSite(Path root, TrackedFiles tracked, List<LoadedUnit> units) {
    this.root = root;
    this.tracked = tracked;
    this.units = units;
  }

  /** Reads and renders the checkout the tests run in. */
  static StandInSite ofRealRepository() throws IOException {
    Path root = RealRepository.root();
    TrackedFiles tracked = TrackedFiles.ofGit(root);
    List<LoadedUnit> units = SourceSelector.trackedUnits(root, tracked, UnitLoader.load(root.resolve("curriculum")).units()).units();
    StandInSite site = new StandInSite(root, tracked, units);
    SourceSelector.Selection selection = SourceSelector.select(root, tracked, units);
    SiteRenderer.Result rendered = SiteRenderer.render(root, tracked, units, selection);
    assertThat(rendered.violations()).isEmpty();
    for (SiteRenderer.RenderedPage page : rendered.pages()) {
      String url = PageUrls.of(page.repoPath());
      String html = "<!doctype html><html><head><title>" + page.title() + "</title></head><body>" + page.html() + "</body></html>";
      site.pages.put(url, html.getBytes(StandardCharsets.UTF_8));
      site.documents.add(new SearchDocument(url, page.title(), "", page.headings().stream().map(SiteRenderer.Heading::text).toList(), page.text()));
    }
    return site;
  }

  /** A fresh copy of the output: the pages, and the index built from them plus any extra index text. */
  Map<String, byte[]> output(String extraIndexText) {
    Map<String, byte[]> files = new TreeMap<>(pages);
    List<SearchDocument> all = new ArrayList<>(documents);
    if (!extraIndexText.isEmpty()) {
      all.add(new SearchDocument("extra.html", "Extra", "", List.of(), extraIndexText));
    }
    files.put("search-index.js", SearchIndex.build(all).toScript().getBytes(StandardCharsets.UTF_8));
    return files;
  }
}

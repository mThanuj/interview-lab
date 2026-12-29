package com.interviewlab.lab.docs;

import com.interviewlab.lab.docs.SiteTree.Entry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the search index is built from (Phase 5, Task 6; Task 5 as amended by Independent Review 007): one
 * {@link SearchDocument} for each page of the site that was rendered from a published Markdown file, in
 * navigation order, which is the order the sitemap shows and the order equal scores are ranked in.
 *
 * <p>A generated page (a directory listing or the sitemap) is not indexed: it holds nothing a reader
 * searches for, only links to pages that are. A page must have a provenance entry of its own, so a page
 * that the manifest does not vouch for cannot reach the index even if one is passed in by mistake.
 */
final class SearchDocuments {

  private static final String CRUMB_SEPARATOR = " > ";

  private SearchDocuments() {}

  /** @throws IllegalArgumentException if a page that is not generated has no provenance entry of kind PAGE */
  static List<SearchDocument> of(Site site) {
    Map<String, SitePage> byUrl = new HashMap<>();
    for (SitePage page : site.pages()) {
      byUrl.put(page.url(), page);
      if (!Site.isGenerated(page) && site.manifest().stream().noneMatch(e -> e.outputPath().equals(page.url()) && e.kind() == Provenance.Kind.PAGE)) {
        throw new IllegalArgumentException("the page " + page.url() + " has no provenance entry of its own, so it cannot be indexed");
      }
    }
    SiteTree tree = PageTemplate.tree(site);
    List<String> order = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    for (Section section : Section.values()) {
      for (Entry root : tree.sectionRoots(section)) {
        walk(tree, root, order, seen);
      }
    }
    List<SearchDocument> documents = new ArrayList<>();
    for (String url : order) {
      SitePage page = byUrl.get(url);
      if (!Site.isGenerated(page)) {
        documents.add(document(page));
      }
    }
    return List.copyOf(documents);
  }

  /** Depth first, as the sitemap lists the pages. */
  private static void walk(SiteTree tree, Entry entry, List<String> order, Set<String> seen) {
    if (seen.add(entry.url())) {
      order.add(entry.url());
      for (Entry child : tree.sectionChildren(entry.url())) {
        walk(tree, child, order, seen);
      }
    }
  }

  private static SearchDocument document(SitePage page) {
    List<String> above = new ArrayList<>();
    for (Crumb crumb : page.breadcrumb().subList(0, page.breadcrumb().size() - 1)) {
      above.add(crumb.title());
    }
    return new SearchDocument(
        page.url(),
        page.page().title(),
        String.join(CRUMB_SEPARATOR, above),
        page.page().headings().stream().map(SiteRenderer.Heading::text).toList(),
        page.page().text());
  }
}

package com.interviewlab.lab.docs;

import com.interviewlab.lab.docs.SiteTree.Entry;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The HTML around a page. It authors no content: every word that is not interface chrome ("Skip to
 * main content", "Sitemap", "Previous") comes from a page, a title, or the unit's metadata. Pages
 * are well-formed XML as well as HTML, work with scripts off (the search box is the one element that
 * needs a script, and it stays hidden until the script shows it), carry no inline script, style, or
 * event handler, and refer to nothing but their own site, by relative address, so they open from a
 * local file.
 *
 * <p>The contract with {@code search.js} (its header states it; {@code SearchWiringTest} reads it from
 * the script and checks every page): the form {@code labSearch} starts hidden and the script shows it;
 * {@code labSearchInput} and {@code labSearchResults} (visible, empty until a query); the script's own
 * element carries {@code data-index} (the address of {@code search-index.js}, which the script loads
 * the first time the box gets focus, never the page) and {@code data-root} (the address of the site
 * root from this page). The ids contain a capital letter, which the heading slugger never produces,
 * so no heading can take one.
 */
final class PageTemplate {

  /** The colours of one palette, by the name of the custom property that carries each in the stylesheet. */
  record Palette(String scheme, Map<String, String> colours) {}

  /** A foreground and a background that appear together, and the contrast ratio WCAG 2.2 AA asks of them. */
  record Pair(String foreground, String background, double minimum) {}

  /** The two palettes. {@code style.css} declares the same values; {@code ContrastTest} checks that it does and that every pair passes. */
  static final List<Palette> PALETTE = List.of(
      new Palette("light", colours(
          "bg", "#ffffff", "fg", "#1b1f24", "muted", "#4b5563", "link", "#0b57d0", "visited", "#6a2c91", "panel", "#f4f6f8",
          "code-bg", "#eef1f4", "border-ui", "#6b7280", "rule", "#d0d7de", "focus", "#0b57d0", "skip-fg", "#ffffff", "skip-bg", "#1b1f24")),
      new Palette("dark", colours(
          "bg", "#0f141a", "fg", "#e6eaee", "muted", "#aab4bf", "link", "#7db4ff", "visited", "#c9a7ee", "panel", "#161d25",
          "code-bg", "#1b232c", "border-ui", "#8793a0", "rule", "#2b343e", "focus", "#ffc247", "skip-fg", "#0f141a", "skip-bg", "#e6eaee")));

  /** 4.5 for text, 3.0 for the focus ring and the border of the search box (WCAG 1.4.3 and 1.4.11). */
  static final List<Pair> PAIRS = List.of(
      new Pair("fg", "bg", 4.5),
      new Pair("muted", "bg", 4.5),
      new Pair("link", "bg", 4.5),
      new Pair("visited", "bg", 4.5),
      new Pair("fg", "panel", 4.5),
      new Pair("muted", "panel", 4.5),
      new Pair("link", "panel", 4.5),
      new Pair("visited", "panel", 4.5),
      new Pair("fg", "code-bg", 4.5),
      new Pair("link", "code-bg", 4.5),
      new Pair("skip-fg", "skip-bg", 4.5),
      new Pair("focus", "bg", 3.0),
      new Pair("focus", "panel", 3.0),
      new Pair("border-ui", "bg", 3.0));

  static final String SITE_NAME = "Interview Lab";

  private PageTemplate() {}

  private static Map<String, String> colours(String... pairs) {
    Map<String, String> sorted = new TreeMap<>();
    for (int i = 0; i < pairs.length; i += 2) {
      sorted.put(pairs[i], pairs[i + 1]);
    }
    return java.util.Collections.unmodifiableMap(sorted);
  }

  /** The address of the site root from the page at {@code url}: one {@code ../} for each directory the page is in. */
  static String rootPrefix(String url) {
    return "../".repeat((int) url.chars().filter(c -> c == '/').count());
  }

  /** @param assetsPrefix the address of the site root, as seen from this page (see {@link #rootPrefix}) */
  static String html(SitePage page, Site site, String assetsPrefix) {
    return html(page, site, assetsPrefix, tree(site));
  }

  /** The hierarchy the template reads; build it once and pass it to every page of a site. */
  static SiteTree tree(Site site) {
    Map<String, Integer> rank = new TreeMap<>();
    for (int i = 0; i < site.units().size(); i++) {
      rank.put(site.units().get(i).url(), i);
    }
    return new SiteTree(site.pages().stream().map(p -> new Entry(p.url(), p.page().title(), rank.getOrDefault(p.url(), -1))).toList());
  }

  static String html(SitePage page, Site site, String assetsPrefix, SiteTree tree) {
    String title = page.page().title();
    String documentTitle = title.equals(SITE_NAME) ? SITE_NAME : title + " - " + SITE_NAME;
    boolean generated = Site.isGenerated(page);
    boolean sitemap = page.url().equals("sitemap.html");
    String prefix = HtmlText.escape(assetsPrefix);

    StringBuilder b = new StringBuilder(4096);
    b.append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n");
    b.append("<meta charset=\"utf-8\" />\n");
    b.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\" />\n");
    b.append("<title>").append(HtmlText.escape(documentTitle)).append("</title>\n");
    b.append("<link rel=\"stylesheet\" href=\"").append(prefix).append("assets/style.css\" />\n");
    b.append("</head>\n<body>\n");
    b.append("<a class=\"skip-link\" href=\"#labMain\">Skip to main content</a>\n");

    b.append("<header class=\"site-header\">\n");
    b.append("<p class=\"site-name\"><a href=\"").append(prefix).append("index.html\">").append(SITE_NAME).append("</a></p>\n");
    sections(b, page, tree, prefix);
    b.append("<form id=\"labSearch\" class=\"search\" role=\"search\" hidden=\"hidden\">\n");
    b.append("<label for=\"labSearchInput\">Search</label>\n");
    b.append("<input id=\"labSearchInput\" type=\"search\" name=\"q\" autocomplete=\"off\" />\n");
    b.append("</form>\n</header>\n");
    b.append("<div id=\"labSearchResults\" class=\"search-results\" aria-live=\"polite\"></div>\n");

    b.append("<nav class=\"breadcrumb\" aria-label=\"Breadcrumb\">\n<ol>\n");
    List<Crumb> crumbs = page.breadcrumb();
    for (int i = 0; i < crumbs.size(); i++) {
      Crumb crumb = crumbs.get(i);
      if (i == crumbs.size() - 1) {
        b.append("<li aria-current=\"page\">").append(HtmlText.escape(crumb.title())).append("</li>\n");
      } else {
        b.append("<li><a href=\"").append(HtmlText.escape(PageUrls.relative(page.url(), crumb.url()))).append("\">").append(HtmlText.escape(crumb.title())).append("</a></li>\n");
      }
    }
    b.append("</ol>\n</nav>\n");

    b.append("<main id=\"labMain\" tabindex=\"-1\">\n<article>\n");
    b.append(withPanel(page.page().html(), page.panelHtml()));
    b.append("</article>\n");
    if (!generated) {
      related(b, "In this section", tree.children(page.url()), page.url());
    }
    if (!sitemap) {
      related(b, "Beside this page", tree.siblings(page.url()), page.url());
    }
    pager(b, page, tree);
    b.append("</main>\n");

    b.append("<footer class=\"site-footer\">\n<p>");
    if (generated) {
      b.append("Generated listing");
    } else {
      b.append("Source: <code>").append(HtmlText.escape(page.page().repoPath())).append("</code>");
    }
    b.append("</p>\n</footer>\n");
    b.append("<script src=\"").append(prefix).append("assets/search.js\" data-index=\"").append(prefix).append("assets/search-index.js\" data-root=\"")
        .append(prefix).append("\" defer=\"defer\"></script>\n");
    b.append("</body>\n</html>\n");
    return b.toString();
  }

  /** The unit panel goes right after the page's title, so the title is read first and the body after the panel. */
  private static String withPanel(String body, String panel) {
    if (panel.isEmpty()) {
      return body;
    }
    int heading = body.indexOf("</h1>");
    if (heading < 0) {
      return panel + body;
    }
    int end = heading + "</h1>".length();
    if (end < body.length() && body.charAt(end) == '\n') {
      end++;
    }
    return body.substring(0, end) + panel + body.substring(end);
  }

  private static void sections(StringBuilder b, SitePage page, SiteTree tree, String prefix) {
    b.append("<nav aria-label=\"Sections\">\n<ul>\n");
    link(b, page, prefix, "index.html", "Home", Section.START);
    for (Section section : List.of(Section.LEARN, Section.REFERENCE, Section.PROJECT)) {
      List<Entry> roots = tree.sectionRoots(section);
      if (!roots.isEmpty()) {
        link(b, page, prefix, roots.get(0).url(), Navigation.sectionTitle(section), section);
      }
    }
    if (tree.entry("sitemap.html") != null) {
      link(b, page, prefix, "sitemap.html", "Sitemap", Section.START);
    }
    b.append("</ul>\n</nav>\n");
  }

  private static void link(StringBuilder b, SitePage page, String prefix, String url, String label, Section section) {
    String current = "";
    if (page.url().equals(url)) {
      current = " aria-current=\"page\"";
    } else if (page.section() == section && !label.equals("Home") && !label.equals("Sitemap")) {
      current = " aria-current=\"true\"";
    }
    b.append("<li><a href=\"").append(prefix).append(HtmlText.escape(url)).append('"').append(current).append('>').append(label).append("</a></li>\n");
  }

  private static void related(StringBuilder b, String label, List<Entry> entries, String from) {
    if (entries.isEmpty()) {
      return;
    }
    b.append("<nav class=\"related\" aria-label=\"").append(label).append("\">\n<p class=\"related-label\">").append(label).append("</p>\n<ul>\n");
    for (Entry entry : entries) {
      b.append("<li><a href=\"").append(HtmlText.escape(PageUrls.relative(from, entry.url()))).append("\">").append(HtmlText.escape(entry.title())).append("</a></li>\n");
    }
    b.append("</ul>\n</nav>\n");
  }

  private static void pager(StringBuilder b, SitePage page, SiteTree tree) {
    if (page.prevUrl() == null && page.nextUrl() == null) {
      return;
    }
    b.append("<nav class=\"pager\" aria-label=\"Previous and next unit\">\n<ul>\n");
    if (page.prevUrl() != null) {
      b.append("<li><a rel=\"prev\" href=\"").append(HtmlText.escape(PageUrls.relative(page.url(), page.prevUrl()))).append("\">Previous: ").append(HtmlText.escape(tree.entry(page.prevUrl()).title())).append("</a></li>\n");
    }
    if (page.nextUrl() != null) {
      b.append("<li><a rel=\"next\" href=\"").append(HtmlText.escape(PageUrls.relative(page.url(), page.nextUrl()))).append("\">Next: ").append(HtmlText.escape(tree.entry(page.nextUrl()).title())).append("</a></li>\n");
    }
    b.append("</ul>\n</nav>\n");
  }
}

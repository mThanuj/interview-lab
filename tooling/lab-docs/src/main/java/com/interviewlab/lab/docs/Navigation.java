package com.interviewlab.lab.docs;

import com.interviewlab.lab.curriculum.load.CurriculumOrder;
import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.model.Violation;
import com.interviewlab.lab.docs.SiteRenderer.RenderedPage;
import com.interviewlab.lab.docs.SiteTree.Entry;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Puts the rendered pages in their places (Phase 5, Task 3). The site's shape is derived, never
 * authored: units are ordered by {@link CurriculumOrder} and by nothing else (D-054), a directory with
 * no README gets a listing of its children, the sitemap lists every page once, and every page,
 * listing, sitemap, and image gets a provenance entry that names only published files (F-023).
 *
 * <p>Navigation is contextual: each page carries its breadcrumb and, for a unit, its neighbours in
 * curriculum order; the template adds the page's children and siblings from the same
 * {@link SiteTree}. A global tree on every page would grow with the square of the number of units.
 */
final class Navigation {

  private static final String SITEMAP = "sitemap.html";

  /** A heading that announces the answers to an exercise, which a published page may never contain. */
  private static final Pattern ANSWER_KEY =
      Pattern.compile("\\b(reference (explanation|solution|answer)s?|answer keys?|model (answer|solution)s?|solutions? (key|guide))\\b");

  /** A unit that has a published page. */
  private record UnitPage(LoadedUnit unit, String docsPath, String url, String assessmentPath) {}

  private Navigation() {}

  /**
   * @param tracked the files git tracks, to leave out a unit whose {@code unit.yaml} is not among them
   * @param rendered the published pages and the violations found while rendering them
   * @param curriculum every unit that loaded; it is ordered here (again) by {@link CurriculumOrder}
   */
  static Site assemble(Path repoRoot, TrackedFiles tracked, SiteRenderer.Result rendered, UnitLoader.Loaded curriculum) {
    Path root = repoRoot.toAbsolutePath().normalize();
    List<Violation> violations = new ArrayList<>(rendered.violations());
    List<String> warnings = new ArrayList<>();

    Map<String, RenderedPage> real = new LinkedHashMap<>();
    Map<String, String> urlOf = new HashMap<>();
    for (RenderedPage page : rendered.pages()) {
      try {
        urlOf.put(page.repoPath(), PageUrls.of(page.repoPath()));
        real.put(page.repoPath(), page);
      } catch (IllegalArgumentException e) {
        violations.add(new Violation("UNSAFE_PAGE_PATH", root.resolve(page.repoPath()), "this file name cannot be a page address: use letters, digits, '.', '_' and '-' only"));
      }
    }

    // ---- units: only tracked ones, in curriculum order and in no other
    SourceSelector.TrackedUnits kept = SourceSelector.trackedUnits(root, tracked, curriculum.units());
    Set<LoadedUnit> keptSet = new HashSet<>(kept.units());
    for (LoadedUnit unit : curriculum.units()) {
      if (!keptSet.contains(unit)) {
        warnings.add("UNTRACKED_UNIT: unit " + unit.metadata().id() + " is left out: its unit.yaml is not tracked by git (git add it to publish the unit)");
      }
    }
    List<LoadedUnit> ordered = CurriculumOrder.sort(kept.units(), root.resolve("curriculum"));

    List<UnitPage> unitPages = new ArrayList<>();
    Map<String, String> claimedBy = new HashMap<>();
    for (LoadedUnit unit : ordered) {
      UnitMetadata metadata = unit.metadata();
      String docsPath = repoPath(root, unit.unitDir(), metadata.docs());
      if (docsPath == null || !real.containsKey(docsPath)) {
        violations.add(new Violation("UNIT_DOC_MISSING", unit.unitFile(), "unit " + metadata.id() + ": its docs file '" + metadata.docs() + "' is not a published page"));
        continue;
      }
      String other = claimedBy.putIfAbsent(docsPath, metadata.id());
      if (other != null) {
        violations.add(new Violation("UNIT_DOC_SHARED", unit.unitFile(), "unit " + metadata.id() + " and unit " + other + " name the same docs file " + docsPath + ", which can be the page of only one"));
        continue;
      }
      String assessment = repoPath(root, unit.unitDir(), metadata.assessment());
      if (assessment != null && (!real.containsKey(assessment) || assessment.equals(docsPath))) {
        assessment = null;
      }
      unitPages.add(new UnitPage(unit, docsPath, urlOf.get(docsPath), assessment));
      checkAnswerKeys(root, metadata.id(), real.get(docsPath), violations);
      if (assessment != null) {
        checkAnswerKeys(root, metadata.id(), real.get(assessment), violations);
      }
    }
    Map<String, UnitPage> unitById = new HashMap<>();
    Map<String, Integer> rankByUrl = new HashMap<>();
    for (int rank = 0; rank < unitPages.size(); rank++) {
      unitById.putIfAbsent(unitPages.get(rank).unit().metadata().id(), unitPages.get(rank));
      rankByUrl.put(unitPages.get(rank).url(), rank);
    }
    Map<String, LoadedUnit> keptById = new HashMap<>();
    for (LoadedUnit unit : ordered) {
      keptById.putIfAbsent(unit.metadata().id(), unit);
    }

    // ---- the hierarchy: real pages, a listing for every directory without a README, the sitemap
    Map<String, Entry> entries = new TreeMap<>();
    for (RenderedPage page : real.values()) {
      String url = urlOf.get(page.repoPath());
      entries.put(url, new Entry(url, page.title(), rankByUrl.getOrDefault(url, -1)));
    }
    Set<String> directories = new TreeSet<>();
    directories.add("");
    for (String url : List.copyOf(entries.keySet())) {
      for (int slash = url.indexOf('/'); slash >= 0; slash = url.indexOf('/', slash + 1)) {
        directories.add(url.substring(0, slash));
      }
    }
    Set<String> listingUrls = new TreeSet<>();
    for (String directory : directories) {
      String url = directory.isEmpty() ? "index.html" : directory + "/index.html";
      if (!entries.containsKey(url)) {
        String title = directory.isEmpty() ? "Home" : HtmlText.humanise(directory.substring(directory.lastIndexOf('/') + 1));
        entries.put(url, new Entry(url, title, -1));
        listingUrls.add(url);
      }
    }
    boolean sitemap = !entries.containsKey(SITEMAP);
    if (sitemap) {
      entries.put(SITEMAP, new Entry(SITEMAP, "Sitemap", -1));
    } else {
      violations.add(new Violation("DUPLICATE_PAGE_URL", root, "a page already has the address " + SITEMAP + ", which the generated sitemap needs"));
    }
    SiteTree tree = new SiteTree(entries.values());

    // ---- unit panels and their sources
    Map<String, UnitPanel.Panel> panels = new HashMap<>();
    for (UnitPage unitPage : unitPages) {
      UnitMetadata metadata = unitPage.unit().metadata();
      UnitPanel.Ref assessment = unitPage.assessmentPath() == null ? null : new UnitPanel.Ref(urlOf.get(unitPage.assessmentPath()), unitPage.assessmentPath());
      List<UnitPanel.Related> prerequisites = new ArrayList<>();
      for (String id : metadata.prerequisites()) {
        LoadedUnit found = keptById.get(id);
        UnitPage page = unitById.get(id);
        prerequisites.add(new UnitPanel.Related(id, found == null ? null : found.metadata().title(), page == null ? null : new UnitPanel.Ref(page.url(), page.docsPath())));
      }
      List<UnitPanel.Related> unlocks = new ArrayList<>();
      for (LoadedUnit other : ordered) {
        if (other.metadata().prerequisites().contains(metadata.id())) {
          UnitPage page = unitById.get(other.metadata().id());
          unlocks.add(new UnitPanel.Related(other.metadata().id(), other.metadata().title(), page == null || page.unit() != other ? null : new UnitPanel.Ref(page.url(), page.docsPath())));
        }
      }
      panels.put(unitPage.url(), UnitPanel.build(metadata, unitPage.url(), assessment, prerequisites, unlocks));
    }

    // ---- generated pages
    Map<String, String> repoPathOfUrl = new HashMap<>();
    urlOf.forEach((path, url) -> repoPathOfUrl.put(url, path));
    Map<String, RenderedPage> generated = new LinkedHashMap<>();
    Map<String, List<String>> generatedSources = new HashMap<>();
    // deepest first, so a listing can name the sources of the listings below it
    List<String> deepestFirst = new ArrayList<>(listingUrls);
    deepestFirst.sort(Comparator.comparingLong((String u) -> u.chars().filter(c -> c == '/').count()).reversed().thenComparing(Comparator.naturalOrder()));
    for (String url : deepestFirst) {
      generated.put(url, listing(tree, url, generatedSources, repoPathOfUrl));
    }
    List<String> everyRealSource = real.keySet().stream().sorted().toList();
    if (sitemap) {
      generated.put(SITEMAP, sitemap(tree));
      generatedSources.put(SITEMAP, everyRealSource);
    }

    // ---- pages
    List<SitePage> pages = new ArrayList<>();
    for (Entry entry : entries.values()) {
      RenderedPage page = generated.containsKey(entry.url()) ? generated.get(entry.url()) : real.get(repoPathOfUrl.get(entry.url()));
      List<Crumb> crumbs = new ArrayList<>();
      for (Entry step : tree.chain(entry.url())) {
        crumbs.add(new Crumb(crumbs.isEmpty() ? "Home" : step.title(), step.url()));
      }
      String previous = null;
      String next = null;
      String panel = "";
      Integer rank = rankByUrl.get(entry.url());
      if (rank != null) {
        previous = rank > 0 ? unitPages.get(rank - 1).url() : null;
        next = rank + 1 < unitPages.size() ? unitPages.get(rank + 1).url() : null;
        panel = panels.get(entry.url()).html();
      }
      pages.add(new SitePage(page, entry.url(), SiteTree.sectionOf(entry.url()), crumbs, previous, next, panel));
    }
    pages.sort(Comparator.comparing(SitePage::url));
    List<SitePage> units = new ArrayList<>();
    for (UnitPage unitPage : unitPages) {
      units.add(pages.stream().filter(p -> p.url().equals(unitPage.url())).findFirst().orElseThrow());
    }

    // ---- provenance: one entry for every file the site will hold because of a page or an image
    TreeMap<String, Provenance> manifest = new TreeMap<>();
    for (SitePage page : pages) {
      if (Site.isGenerated(page)) {
        manifest.put(page.url(), new Provenance(page.url(), Provenance.Kind.GENERATED, generatedSources.getOrDefault(page.url(), List.of())));
      } else {
        TreeSet<String> sources = new TreeSet<>();
        sources.add(page.page().repoPath());
        UnitPanel.Panel panel = panels.get(page.url());
        if (panel != null) {
          sources.addAll(panel.sources());
        }
        manifest.put(page.url(), new Provenance(page.url(), Provenance.Kind.PAGE, List.copyOf(sources)));
      }
    }
    Set<String> images = new LinkedHashSet<>();
    for (RenderedPage page : real.values()) {
      for (String image : page.images()) {
        if (!OutputPaths.isSafe(image)) {
          violations.add(new Violation("UNSAFE_ASSET_PATH", root.resolve(page.repoPath()), "the image '" + image + "' cannot be copied: use letters, digits, '.', '_' and '-' only in its path"));
        } else {
          images.add(image);
        }
      }
    }
    for (String image : images) {
      manifest.put(image, new Provenance(image, Provenance.Kind.ASSET, List.of(image)));
    }
    return new Site(pages, units, List.copyOf(manifest.values()), violations, warnings);
  }

  private static void checkAnswerKeys(Path root, String unitId, RenderedPage page, List<Violation> violations) {
    for (SiteRenderer.Heading heading : page.headings()) {
      String words = heading.text().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
      if (ANSWER_KEY.matcher(words).find()) {
        violations.add(new Violation("ANSWER_KEY_HEADING", root.resolve(page.repoPath()), "unit " + unitId + ": the heading '" + heading.text() + "' announces an answer, and a published page may not hold one (put it under reference-solutions/)"));
      }
    }
  }

  /** The repository path of {@code relative} (a path written in a unit's {@code unit.yaml}), or {@code null} if there is none or it leaves the repository. */
  private static String repoPath(Path root, Path unitDirectory, String relative) {
    if (relative == null || relative.isBlank()) {
      return null;
    }
    Path resolved = unitDirectory.toAbsolutePath().normalize().resolve(relative).normalize();
    if (!resolved.startsWith(root) || resolved.equals(root)) {
      return null;
    }
    StringBuilder b = new StringBuilder();
    for (Path part : root.relativize(resolved)) {
      if (b.length() > 0) {
        b.append('/');
      }
      b.append(part);
    }
    return b.toString();
  }

  /** A directory with no README: its title and the links to its children, in order. */
  private static RenderedPage listing(SiteTree tree, String url, Map<String, List<String>> sources, Map<String, String> repoPathOfUrl) {
    Entry self = tree.entry(url);
    StringBuilder html = new StringBuilder("<h1>").append(HtmlText.escape(self.title())).append("</h1>\n<ul>\n");
    StringBuilder text = new StringBuilder(self.title());
    TreeSet<String> derivedFrom = new TreeSet<>();
    for (Entry child : tree.children(url)) {
      html.append("<li><a href=\"").append(HtmlText.escape(PageUrls.relative(url, child.url()))).append("\">").append(HtmlText.escape(child.title())).append("</a></li>\n");
      text.append(' ').append(child.title());
      String repoPath = repoPathOfUrl.get(child.url());
      if (repoPath != null) {
        derivedFrom.add(repoPath);
      } else if (sources.containsKey(child.url())) {
        derivedFrom.addAll(sources.get(child.url()));
      }
    }
    sources.put(url, List.copyOf(derivedFrom));
    html.append("</ul>\n");
    return new RenderedPage(Site.GENERATED_PREFIX + url, self.title(), html.toString(), List.of(), text.toString(), List.of());
  }

  /** Every page once, under its section, nested the way the pages are. */
  private static RenderedPage sitemap(SiteTree tree) {
    StringBuilder html = new StringBuilder("<h1>Sitemap</h1>\n");
    StringBuilder text = new StringBuilder("Sitemap");
    for (Section section : Section.values()) {
      List<Entry> roots = tree.sectionRoots(section);
      if (roots.isEmpty()) {
        continue;
      }
      html.append("<h2>").append(sectionTitle(section)).append("</h2>\n");
      nest(tree, roots, SITEMAP, html, text);
    }
    return new RenderedPage(Site.GENERATED_PREFIX + SITEMAP, "Sitemap", html.toString(), List.of(), text.toString(), List.of());
  }

  private static void nest(SiteTree tree, List<Entry> level, String from, StringBuilder html, StringBuilder text) {
    html.append("<ul>\n");
    for (Entry entry : level) {
      html.append("<li><a href=\"").append(HtmlText.escape(PageUrls.relative(from, entry.url()))).append("\">").append(HtmlText.escape(entry.title())).append("</a>");
      text.append(' ').append(entry.title());
      List<Entry> below = tree.sectionChildren(entry.url());
      if (!below.isEmpty()) {
        html.append('\n');
        nest(tree, below, from, html, text);
      }
      html.append("</li>\n");
    }
    html.append("</ul>\n");
  }

  static String sectionTitle(Section section) {
    return switch (section) {
      case START -> "Start";
      case LEARN -> "Learn";
      case REFERENCE -> "Reference";
      case PROJECT -> "Project";
    };
  }
}

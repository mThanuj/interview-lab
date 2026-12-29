package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/** Task 4, part 2: the HTML around a page. */
class PageTemplateTest {

  private static String render(Site site, SitePage page) {
    return PageTemplate.html(page, site, PageTemplate.rootPrefix(page.url()));
  }

  private static Site siteWithEverything(Path tmp) throws Exception {
    RepoFixture repo = NavigationTest.fullFixture(tmp);
    repo.write("docs/planning/pic.png", "x");
    repo.write("docs/planning/with-image.md", "# With image\n\n![a picture](pic.png)\n\n## Second\n\n### Third\n\nSome `code` and a [link](note.md).\n");
    return Assembling.assemble(repo);
  }

  @Test
  void everyPageIsWellFormedWithOneH1LandmarksAndASkipLink(@TempDir Path tmp) throws Exception {
    Site site = siteWithEverything(tmp);
    assertThat(site.violations()).isEmpty();
    for (SitePage page : site.pages()) {
      String html = render(site, page);
      assertThat(html).startsWith("<!DOCTYPE html>\n<html lang=\"en\">");
      Document doc = Xhtml.parse(html);
      assertThat(doc.getDocumentElement().getAttribute("lang")).as(page.url()).isEqualTo("en");
      assertThat(Xhtml.byTag(doc, "title")).as(page.url()).hasSize(1);
      assertThat(Xhtml.byTag(doc, "title").get(0).getTextContent()).contains(page.page().title());
      assertThat(Xhtml.byTag(doc, "h1")).as(page.url()).hasSize(1);
      assertThat(Xhtml.byTag(doc, "header")).as(page.url()).hasSize(1);
      assertThat(Xhtml.byTag(doc, "main")).as(page.url()).hasSize(1);
      assertThat(Xhtml.byTag(doc, "nav")).as(page.url()).isNotEmpty();
      assertThat(Xhtml.byTag(doc, "footer")).as(page.url()).hasSize(1);

      // the skip link is the first focusable element, and it leads to the main landmark
      Element firstLink = Xhtml.elements(doc).stream().filter(e -> (e.getTagName().equals("a") && e.hasAttribute("href")) || List.of("input", "button", "select", "textarea").contains(e.getTagName()) || (e.hasAttribute("tabindex") && !e.getAttribute("tabindex").startsWith("-"))).findFirst().orElseThrow();
      assertThat(firstLink.getTagName()).isEqualTo("a");
      assertThat(firstLink.getAttribute("class")).contains("skip-link");
      String target = firstLink.getAttribute("href");
      assertThat(target).startsWith("#");
      Element main = Xhtml.byTag(doc, "main").get(0);
      assertThat(main.getAttribute("id")).isEqualTo(target.substring(1));
    }
  }

  @Test
  void headingLevelsNeverSkipAndIdsAreUnique(@TempDir Path tmp) throws Exception {
    Site site = siteWithEverything(tmp);
    for (SitePage page : site.pages()) {
      Document doc = Xhtml.parse(render(site, page));
      int previous = 0;
      for (Element e : Xhtml.elements(doc)) {
        if (e.getTagName().matches("h[1-6]")) {
          int level = e.getTagName().charAt(1) - '0';
          assertThat(level).as(page.url() + " heading " + e.getTextContent()).isLessThanOrEqualTo(previous + 1);
          previous = level;
        }
      }
      assertThat(previous).as(page.url() + " has a heading").isGreaterThan(0);
      List<String> ids = new ArrayList<>();
      Xhtml.elements(doc).stream().filter(e -> e.hasAttribute("id")).forEach(e -> ids.add(e.getAttribute("id")));
      assertThat(ids).as(page.url()).doesNotHaveDuplicates();
    }
  }

  @Test
  void theTemplatesOwnIdsCannotBeMadeByAHeading() {
    // headings get lower-case ids from the slugger; the template's ids contain a capital letter
    for (String id : List.of("labMain", "labSearch", "labSearchInput", "labSearchResults")) {
      assertThat(id).isNotEqualTo(Slugger.slug(id)).isNotEqualTo(id.toLowerCase(java.util.Locale.ROOT));
    }
  }

  @Test
  void everyAddressTheTemplateEmitsIsRelativeAndLeadsToAFile(@TempDir Path tmp) throws Exception {
    Site site = siteWithEverything(tmp);
    List<String> files = new ArrayList<>(site.pages().stream().map(SitePage::url).toList());
    files.addAll(List.of("assets/style.css", "assets/search.js", "assets/search-index.js"));
    files.addAll(site.manifest().stream().filter(m -> m.kind() == Provenance.Kind.ASSET).map(Provenance::outputPath).toList());
    for (SitePage page : site.pages()) {
      String html = render(site, page);
      assertThat(html).as(page.url()).doesNotContain("http://").doesNotContain("https://").doesNotContain("//cdn");
      Document doc = Xhtml.parse(html);
      for (String address : Xhtml.addresses(doc)) {
        assertThat(address).as(page.url()).doesNotStartWith("/").doesNotContain("://").doesNotStartWith("//").doesNotStartWith("javascript:").doesNotStartWith("data:");
        String path = address.contains("#") ? address.substring(0, address.indexOf('#')) : address;
        if (!path.isEmpty()) {
          assertThat(files).as(page.url() + " -> " + address).contains(NavigationTest.resolve(page.url(), path));
        }
      }
    }
  }

  @Test
  void noInlineScriptNoInlineStyleNoEventHandlerAndNoRemoteResource(@TempDir Path tmp) throws Exception {
    Site site = siteWithEverything(tmp);
    for (SitePage page : site.pages()) {
      Document doc = Xhtml.parse(render(site, page));
      for (Element e : Xhtml.elements(doc)) {
        assertThat(Xhtml.attributeNames(e)).as(page.url() + " <" + e.getTagName() + ">").noneMatch(n -> n.startsWith("on")).doesNotContain("style");
        assertThat(e.getTagName()).isNotIn("iframe", "object", "embed", "style", "base");
        if (e.getTagName().equals("script")) {
          assertThat(e.hasAttribute("src")).isTrue();
          assertThat(e.getTextContent()).isEmpty();
        }
        if (e.getTagName().equals("meta")) {
          assertThat(e.getAttribute("http-equiv")).isEmpty();
        }
      }
    }
  }

  @Test
  void thePagesReferenceTheStylesheetAndTheSearchScriptsByRelativePathAtEveryDepth(@TempDir Path tmp) throws Exception {
    Site site = siteWithEverything(tmp);
    for (SitePage page : site.pages()) {
      String prefix = "../".repeat((int) page.url().chars().filter(c -> c == '/').count());
      String html = render(site, page);
      assertThat(html).contains("<link rel=\"stylesheet\" href=\"" + prefix + "assets/style.css\" />");
      // One script: search.js loads the index itself, lazily, from the address in data-index (SearchWiringTest).
      assertThat(html).contains("<script src=\"" + prefix + "assets/search.js\" data-index=\"" + prefix + "assets/search-index.js\" data-root=\"" + prefix + "\" defer=\"defer\"></script>");
      assertThat(html).doesNotContain("<script src=\"" + prefix + "assets/search-index.js\"");
    }
  }

  @Test
  void theAssetsPrefixTheCallerGivesIsTheOneUsed(@TempDir Path tmp) throws Exception {
    Site site = siteWithEverything(tmp);
    SitePage page = Assembling.page(site, "index.html");
    String html = PageTemplate.html(page, site, "../../elsewhere/");
    assertThat(html).contains("href=\"../../elsewhere/assets/style.css\"").contains("src=\"../../elsewhere/assets/search.js\"");
  }

  @Test
  void theSearchBoxIsHiddenUntilTheScriptRuns(@TempDir Path tmp) throws Exception {
    Site site = siteWithEverything(tmp);
    for (SitePage page : site.pages()) {
      Document doc = Xhtml.parse(render(site, page));
      Element form = Xhtml.byTag(doc, "form").get(0);
      assertThat(form.hasAttribute("hidden")).as(page.url()).isTrue();
      assertThat(form.getAttribute("role")).isEqualTo("search");
      assertThat(form.getAttribute("id")).isEqualTo("labSearch");
      Element input = Xhtml.byTag(doc, "input").get(0);
      assertThat(input.getAttribute("id")).isEqualTo("labSearchInput");
      Element label = Xhtml.byTag(doc, "label").get(0);
      assertThat(label.getAttribute("for")).isEqualTo("labSearchInput");
      // The script shows only the form; a hidden results region could never be seen (SearchWiringTest).
      Element results = Xhtml.elements(doc).stream().filter(e -> "labSearchResults".equals(e.getAttribute("id"))).findFirst().orElseThrow();
      assertThat(results.hasAttribute("hidden")).isFalse();
      assertThat(results.getAttribute("aria-live")).isEqualTo("polite");
    }
  }

  @Test
  void theMainNavigationLinksTheSectionsThatExistAndMarksTheCurrentOne(@TempDir Path tmp) throws Exception {
    Site site = siteWithEverything(tmp);
    SitePage unit = site.units().get(0);
    Document doc = Xhtml.parse(render(site, unit));
    Element nav = Xhtml.byTag(doc, "nav").stream().filter(e -> "Sections".equals(e.getAttribute("aria-label"))).findFirst().orElseThrow();
    List<Element> links = Xhtml.elements(doc).stream().filter(e -> e.getTagName().equals("a") && isInside(e, nav)).toList();
    assertThat(links).extracting(Element::getTextContent).containsExactly("Home", "Learn", "Reference", "Project", "Sitemap");
    assertThat(links).extracting(e -> NavigationTest.resolve(unit.url(), e.getAttribute("href")))
        .containsExactly("index.html", "curriculum/index.html", "docs/curriculum/index.html", "docs/index.html", "sitemap.html");
    assertThat(links.get(1).getAttribute("aria-current")).isEqualTo("true");
    assertThat(links.get(0).hasAttribute("aria-current")).isFalse();
    Element home = Xhtml.byTag(Xhtml.parse(render(site, Assembling.page(site, "index.html"))), "nav").stream().filter(e -> "Sections".equals(e.getAttribute("aria-label"))).findFirst().orElseThrow();
    assertThat(home.getElementsByTagName("a").item(0).getAttributes().getNamedItem("aria-current").getNodeValue()).isEqualTo("page");
  }

  @Test
  void aSectionThatHasNoPagesIsNotLinked(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp);
    Site site = Assembling.assemble(repo);
    Document doc = Xhtml.parse(render(site, Assembling.page(site, "index.html")));
    Element nav = Xhtml.byTag(doc, "nav").stream().filter(e -> "Sections".equals(e.getAttribute("aria-label"))).findFirst().orElseThrow();
    assertThat(nav.getTextContent().replaceAll("\\s+", " ").trim()).isEqualTo("Home Sitemap");
  }

  private static boolean isInside(Element element, Element ancestor) {
    for (org.w3c.dom.Node n = element.getParentNode(); n != null; n = n.getParentNode()) {
      if (n == ancestor) {
        return true;
      }
    }
    return false;
  }

  @Test
  void theBreadcrumbEndsAtThePageWhichIsNotALink(@TempDir Path tmp) throws Exception {
    Site site = siteWithEverything(tmp);
    SitePage page = Assembling.page(site, "docs/planning/with-image.html");
    Document doc = Xhtml.parse(render(site, page));
    Element nav = Xhtml.byTag(doc, "nav").stream().filter(e -> "Breadcrumb".equals(e.getAttribute("aria-label"))).findFirst().orElseThrow();
    List<Element> items = Xhtml.elements(doc).stream().filter(e -> e.getTagName().equals("li") && isInside(e, nav)).toList();
    assertThat(items).extracting(e -> e.getTextContent().trim()).containsExactly("Home", "Docs", "Planning", "With image");
    assertThat(items.get(3).getAttribute("aria-current")).isEqualTo("page");
    assertThat(items.get(3).getElementsByTagName("a").getLength()).isZero();
    assertThat(items.get(0).getElementsByTagName("a").item(0).getAttributes().getNamedItem("href").getNodeValue()).isEqualTo("../../index.html");
    assertThat(items.get(2).getElementsByTagName("a").item(0).getAttributes().getNamedItem("href").getNodeValue()).isEqualTo("index.html");
  }

  @Test
  void aUnitPageShowsItsPanelAfterTheTitleAndBeforeTheBody(@TempDir Path tmp) throws Exception {
    Site site = siteWithEverything(tmp);
    SitePage unit = site.units().get(1);
    String html = render(site, unit);
    int title = html.indexOf("</h1>");
    int panel = html.indexOf("class=\"unit-panel\"");
    int body = html.indexOf("Body of U-2");
    assertThat(title).isPositive();
    assertThat(panel).isGreaterThan(title);
    assertThat(body).isGreaterThan(panel);
    assertThat(html).contains(unit.panelHtml().trim());
    SitePage plain = Assembling.page(site, "docs/planning/note.html");
    assertThat(render(site, plain)).doesNotContain("unit-panel");
  }

  @Test
  void aUnitPageLinksThePreviousAndNextUnit(@TempDir Path tmp) throws Exception {
    Site site = siteWithEverything(tmp);
    SitePage first = site.units().get(0);
    SitePage second = site.units().get(1);
    String firstHtml = render(site, first);
    String secondHtml = render(site, second);
    assertThat(firstHtml).contains("rel=\"next\" href=\"" + PageUrls.relative(first.url(), second.url()) + "\"").doesNotContain("rel=\"prev\"");
    assertThat(secondHtml).contains("rel=\"prev\" href=\"" + PageUrls.relative(second.url(), first.url()) + "\"").doesNotContain("rel=\"next\"");
    assertThat(firstHtml).contains("aria-label=\"Previous and next unit\"");
    assertThat(render(site, Assembling.page(site, "docs/planning/note.html"))).doesNotContain("Previous and next unit");
  }

  @Test
  void aPageListsItsChildrenAndItsSiblings(@TempDir Path tmp) throws Exception {
    Site site = siteWithEverything(tmp);
    SitePage unitDirPage = site.units().get(0);
    String html = render(site, unitDirPage);
    // the first unit's children: its assessment; its siblings: the second unit
    Document doc = Xhtml.parse(html);
    Element children = Xhtml.byTag(doc, "nav").stream().filter(e -> "In this section".equals(e.getAttribute("aria-label"))).findFirst().orElseThrow();
    assertThat(children.getTextContent()).contains("Assessment U-1");
    Element siblings = Xhtml.byTag(doc, "nav").stream().filter(e -> "Beside this page".equals(e.getAttribute("aria-label"))).findFirst().orElseThrow();
    assertThat(siblings.getTextContent()).contains("Unit U-2").doesNotContain("Unit U-1");
  }

  @Test
  void aGeneratedListingDoesNotRepeatItsChildrenAndTheSitemapHasNoRelatedNavigation(@TempDir Path tmp) throws Exception {
    Site site = siteWithEverything(tmp);
    Document listing = Xhtml.parse(render(site, Assembling.page(site, "docs/index.html")));
    assertThat(Xhtml.byTag(listing, "nav").stream().map(e -> e.getAttribute("aria-label"))).doesNotContain("In this section");
    Document sitemap = Xhtml.parse(render(site, Assembling.page(site, "sitemap.html")));
    assertThat(Xhtml.byTag(sitemap, "nav").stream().map(e -> e.getAttribute("aria-label"))).doesNotContain("In this section", "Beside this page");
  }

  @Test
  void theTitleIsEscapedAndNamesThePageThenTheSite(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp).write("docs/a.md", "# Fish & \"chips\" a<b\n");
    Site site = Assembling.assemble(repo);
    SitePage page = Assembling.page(site, "docs/a.html");
    Document doc = Xhtml.parse(render(site, page));
    assertThat(Xhtml.byTag(doc, "title").get(0).getTextContent()).isEqualTo("Fish & \"chips\" a<b - Interview Lab");
    assertThat(render(site, Assembling.page(site, "index.html"))).contains("<title>Fixture - Interview Lab</title>");
  }

  @Test
  void theHomePageTitleIsNotRepeated(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp).write("README.md", "# Interview Lab\n");
    Site site = Assembling.assemble(repo);
    assertThat(render(site, Assembling.page(site, "index.html"))).contains("<title>Interview Lab</title>");
  }

  @Test
  void theFooterNamesTheSourceFileOfARealPageAndNothingElse(@TempDir Path tmp) throws Exception {
    Site site = siteWithEverything(tmp);
    assertThat(render(site, Assembling.page(site, "docs/planning/note.html"))).contains("<code>docs/planning/note.md</code>");
    String listing = render(site, Assembling.page(site, "docs/index.html"));
    assertThat(listing).doesNotContain("<code>docs/").doesNotContain("generated:");
  }

  @Test
  void theBodyOfAPageIsPlacedUnchanged(@TempDir Path tmp) throws Exception {
    Site site = siteWithEverything(tmp);
    SitePage page = Assembling.page(site, "docs/planning/with-image.html");
    String html = render(site, page);
    assertThat(html).contains(page.page().html());
    assertThat(html).contains("<img src=\"pic.png\" alt=\"a picture\" />");
  }

  @Test
  void theTemplateIsTheSameForTheSameSite(@TempDir Path tmp) throws Exception {
    Site site = siteWithEverything(tmp);
    SitePage page = site.units().get(1);
    assertThat(render(site, page)).isEqualTo(render(site, page));
    assertThat(render(site, page)).doesNotContain("\r");
  }
}

package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * The page template and the search script were built separately; this pins them together. What the
 * script needs is read from the script itself, so neither side can drift without this failing.
 */
class SearchWiringTest {

  @TempDir Path tmp;
  private Site site;
  private String script;

  @BeforeEach
  void setUp() throws Exception {
    site = Assembling.assemble(NavigationTest.fullFixture(tmp));
    try (InputStream in = SearchWiringTest.class.getResourceAsStream("/portal/search.js")) {
      script = new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  private static List<String> all(Pattern pattern, String text) {
    List<String> found = new ArrayList<>();
    Matcher m = pattern.matcher(text);
    while (m.find()) {
      found.add(m.group(1));
    }
    return found;
  }

  private List<String> idsTheScriptLooksUp() {
    return all(Pattern.compile("getElementById\\('([^']+)'\\)"), script);
  }

  private List<String> attributesTheScriptReadsFromItsOwnTag() {
    return all(Pattern.compile("me\\.getAttribute\\('([^']+)'\\)"), script);
  }

  private static Document page(Site site, SitePage page) throws Exception {
    return Xhtml.parse(PageTemplate.html(page, site, PageTemplate.rootPrefix(page.url())));
  }

  private static List<Element> withId(Document doc, String id) {
    return Xhtml.elements(doc).stream().filter(e -> id.equals(e.getAttribute("id"))).toList();
  }

  private static Element searchScript(Document doc) {
    List<Element> scripts = Xhtml.byTag(doc, "script").stream().filter(e -> e.getAttribute("src").endsWith("assets/search.js")).toList();
    assertThat(scripts).as("exactly one search script").hasSize(1);
    return scripts.get(0);
  }

  @Test
  void theScriptsContractIsReadForRealNotVacuously() {
    assertThat(idsTheScriptLooksUp()).containsExactlyInAnyOrder("labSearch", "labSearchInput", "labSearchResults");
    assertThat(attributesTheScriptReadsFromItsOwnTag()).containsExactlyInAnyOrder("data-index", "data-root");
  }

  @Test
  void noHeadingCanTakeAnIdTheSearchScriptLooksUp() {
    // Heading ids come from Slugger, which only ever produces lower case; a capital letter keeps them apart.
    for (String id : idsTheScriptLooksUp()) {
      assertThat(id).as(id + " must contain a capital letter").isNotEqualTo(id.toLowerCase(java.util.Locale.ROOT));
      assertThat(Slugger.slug(id)).isNotEqualTo(id);
    }
  }

  @Test
  void everyElementTheSearchScriptLooksUpIsOnEveryPageExactlyOnce() throws Exception {
    for (SitePage p : site.pages()) {
      Document doc = page(site, p);
      for (String id : idsTheScriptLooksUp()) {
        assertThat(withId(doc, id)).as(p.url() + " has #" + id).hasSize(1);
      }
    }
  }

  @Test
  void theSearchScriptTagCarriesTheIndexAndRootAddressesForThePagesDepth() throws Exception {
    for (SitePage p : site.pages()) {
      String prefix = PageTemplate.rootPrefix(p.url());
      Element tag = searchScript(page(site, p));
      for (String attribute : attributesTheScriptReadsFromItsOwnTag()) {
        assertThat(tag.hasAttribute(attribute)).as(p.url() + " search script has " + attribute).isTrue();
      }
      assertThat(tag.getAttribute("data-index")).as(p.url()).isEqualTo(prefix + "assets/search-index.js");
      assertThat(tag.getAttribute("data-root")).as(p.url()).isEqualTo(prefix);
      assertThat(tag.getAttribute("src")).as(p.url()).isEqualTo(prefix + "assets/search.js");
    }
  }

  @Test
  void theIndexIsLoadedLazilyByTheScriptNeverByThePage() throws Exception {
    assertThat(script).as("the script adds the index itself").contains("createElement('script')");
    for (SitePage p : site.pages()) {
      for (Element s : Xhtml.byTag(page(site, p), "script")) {
        assertThat(s.getAttribute("src")).as(p.url()).doesNotEndWith("search-index.js");
      }
    }
  }

  @Test
  void theFormStartsHiddenAndTheResultsRegionIsVisibleBecauseTheScriptRevealsOnlyTheForm() throws Exception {
    assertThat(script).contains("form.removeAttribute('hidden')").doesNotContain("results.removeAttribute('hidden')");
    for (SitePage p : site.pages()) {
      Document doc = page(site, p);
      Element form = withId(doc, "labSearch").get(0);
      assertThat(form.getTagName()).isEqualTo("form");
      assertThat(form.getAttribute("role")).isEqualTo("search");
      assertThat(form.hasAttribute("hidden")).as(p.url() + ": without scripts there is no dead search box").isTrue();
      assertThat(withId(doc, "labSearchResults").get(0).hasAttribute("hidden")).as(p.url() + ": results could never be shown").isFalse();
      assertThat(withId(doc, "labSearchInput").get(0).getAttribute("type")).isEqualTo("search");
    }
  }

  @Test
  void theSearchFieldHasAVisibleLabel() throws Exception {
    for (SitePage p : site.pages()) {
      Document doc = page(site, p);
      List<Element> labels = Xhtml.byTag(doc, "label").stream().filter(l -> "labSearchInput".equals(l.getAttribute("for"))).toList();
      assertThat(labels).as(p.url()).hasSize(1);
    }
  }
}

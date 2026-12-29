package com.interviewlab.lab.docs;

import static com.interviewlab.lab.docs.Rendering.page;
import static com.interviewlab.lab.docs.Rendering.render;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Phase 5, Task 5: the reference semantics of search. The JavaScript in {@code search.js} mirrors this
 * class and {@link SearchScriptContractTest} compares the two.
 */
class SearchIndexTest {

  private static final ObjectMapper JSON = new ObjectMapper();
  private static final String PREFIX = "window.LAB_SEARCH=";

  @TempDir Path tmp;

  private static SearchDocument doc(String url, String title, String text) {
    return new SearchDocument(url, title, "Docs > " + title, List.of(), text);
  }

  private static SearchDocument doc(String url, String title, List<String> headings, String text) {
    return new SearchDocument(url, title, "Docs > " + title, headings, text);
  }

  private static List<String> urls(List<SearchIndex.Hit> hits) {
    return hits.stream().map(SearchIndex.Hit::url).toList();
  }

  // ---- tokens

  @Test
  void tokenizerTable() {
    assertThat(SearchIndex.tokens("sumRange")).containsExactly("sumrange", "sum", "range");
    assertThat(SearchIndex.tokens("DS-ARRAY-001")).containsExactly("ds", "array", "001");
    assertThat(SearchIndex.tokens("O(1)")).isEmpty();
    assertThat(SearchIndex.tokens("\u00dcberblick")).containsExactly("\u00fcberblick");
    assertThat(SearchIndex.tokens("!!! ... ---")).isEmpty();
    assertThat(SearchIndex.tokens("")).isEmpty();
    assertThat(SearchIndex.tokens("array2d")).containsExactly("array2d", "array");
    assertThat(SearchIndex.tokens("ABC123def")).containsExactly("abc123def", "abc", "123", "def");
    assertThat(SearchIndex.tokens("HTTPServer")).containsExactly("httpserver");
    assertThat(SearchIndex.tokens("parseXMLFile")).containsExactly("parsexmlfile", "parse", "xmlfile");
    assertThat(SearchIndex.tokens("snake_case_name")).containsExactly("snake", "case", "name");
    assertThat(SearchIndex.tokens("a b c x1")).containsExactly("x1");
    assertThat(SearchIndex.tokens("\u65e5\u672c\u8a9e")).containsExactly("\u65e5\u672c\u8a9e");
    assertThat(SearchIndex.tokens("a\ud83d\ude00bc")).containsExactly("bc"); // an emoji separates; a lone "a" is too short
    assertThat(SearchIndex.tokens("List<Integer> xs")).containsExactly("list", "integer", "xs");
    assertThat(SearchIndex.tokens("one one")).containsExactly("one", "one");
  }

  @Test
  void aComposedAndADecomposedLetterGiveTheSameTokens() {
    assertThat(SearchIndex.tokens("u\u0308berblick")).isEqualTo(SearchIndex.tokens("\u00fcberblick")).containsExactly("\u00fcberblick");
  }

  // ---- query semantics

  @Test
  void camelCaseIdentifiersAreFoundByTheirParts() {
    SearchIndex idx = SearchIndex.build(List.of(doc("docs/a.html", "Arrays", "The sumRange method adds a half-open range.")));
    assertThat(urls(idx.query("range", 10))).containsExactly("docs/a.html");
    assertThat(idx.query("sumrange", 10)).hasSize(1);
    assertThat(idx.query("sumRange", 10)).hasSize(1);
    assertThat(idx.query("sum rang", 10)).hasSize(1); // AND of two prefixes
    assertThat(idx.query("sum banana", 10)).isEmpty(); // AND: one token has no match
  }

  @Test
  void aTitleMatchOutranksABodyMatchAndTiesFollowNavigationOrder() {
    SearchIndex idx = SearchIndex.build(List.of(doc("a.html", "Other", "arrays arrays arrays"), doc("b.html", "Arrays", "x"), doc("c.html", "Third", "arrays")));
    assertThat(urls(idx.query("arrays", 10))).containsExactly("b.html", "a.html", "c.html");
  }

  @Test
  void tiesFollowNavigationOrderWhateverTheOrderOfTheContent() {
    SearchIndex idx = SearchIndex.build(List.of(doc("z.html", "One", "same"), doc("y.html", "Two", "same"), doc("x.html", "Three", "same")));
    assertThat(urls(idx.query("same", 10))).containsExactly("z.html", "y.html", "x.html");
  }

  @Test
  void theScoreOfATermIsTitleHeadingAndCappedBodyCount() {
    // Exactly "alpha" (exact match doubles the term score).
    SearchIndex idx = SearchIndex.build(List.of(
        doc("title-only.html", "Alpha", ""),
        doc("heading-only.html", "x", List.of("Alpha"), ""),
        doc("body-3.html", "x", "alpha alpha alpha"),
        doc("body-9.html", "x", "alpha alpha alpha alpha alpha alpha alpha alpha alpha"),
        doc("all.html", "Alpha", List.of("Alpha beta"), "alpha alpha alpha alpha alpha alpha alpha")));
    List<SearchIndex.Hit> hits = idx.query("alpha", 10);
    assertThat(hits).extracting(SearchIndex.Hit::url, SearchIndex.Hit::score).containsExactly(
        org.assertj.core.groups.Tuple.tuple("all.html", 2 * (8 + 4 + 5)),
        org.assertj.core.groups.Tuple.tuple("title-only.html", 2 * 8),
        org.assertj.core.groups.Tuple.tuple("body-9.html", 2 * 5),
        org.assertj.core.groups.Tuple.tuple("heading-only.html", 2 * 4),
        org.assertj.core.groups.Tuple.tuple("body-3.html", 2 * 3));
  }

  @Test
  void prefixAndExactScoring() {
    SearchIndex idx = SearchIndex.build(List.of(doc("prefix.html", "x", "arraylist"), doc("exact.html", "x", "array")));
    List<SearchIndex.Hit> hits = idx.query("array", 10);
    // An exact term scores double a prefix match of the same weight, so the later page wins.
    assertThat(hits).extracting(SearchIndex.Hit::url, SearchIndex.Hit::score).containsExactly(
        org.assertj.core.groups.Tuple.tuple("exact.html", 2), org.assertj.core.groups.Tuple.tuple("prefix.html", 1));
  }

  @Test
  void aTokenScoresItsBestMatchingTermNotTheSum() {
    // "ar" is a prefix of array (count 1) and arrays (count 5): the page scores 5, not 6.
    SearchIndex idx = SearchIndex.build(List.of(doc("a.html", "x", "array arrays arrays arrays arrays arrays")));
    assertThat(idx.query("ar", 10)).extracting(SearchIndex.Hit::score).containsExactly(5);
  }

  @Test
  void aQueryScoreIsTheSumOverItsTokens() {
    SearchIndex idx = SearchIndex.build(List.of(doc("a.html", "Alpha Beta", "x")));
    assertThat(idx.query("alpha beta", 10)).extracting(SearchIndex.Hit::score).containsExactly(2 * 8 + 2 * 8);
    assertThat(idx.query("alp bet", 10)).extracting(SearchIndex.Hit::score).containsExactly(8 + 8);
    assertThat(idx.query("alpha bet", 10)).extracting(SearchIndex.Hit::score).containsExactly(2 * 8 + 8);
  }

  @Test
  void everyTokenMustMatchTheSamePage() {
    SearchIndex idx = SearchIndex.build(List.of(doc("a.html", "x", "apple"), doc("b.html", "x", "banana"), doc("c.html", "x", "apple banana")));
    assertThat(urls(idx.query("apple banana", 10))).containsExactly("c.html");
    assertThat(urls(idx.query("app ban", 10))).containsExactly("c.html");
  }

  @Test
  void aQueryIsTokenisedLikeTheText() {
    SearchIndex idx = SearchIndex.build(List.of(doc("a.html", "Hash Map", "put(key, value)")));
    assertThat(idx.query("HASH-map", 10)).hasSize(1);
    assertThat(idx.query("  put   KEY  ", 10)).hasSize(1);
    assertThat(idx.query("\u00dcBERBLICK", 10)).isEmpty();
  }

  @Test
  void emptyAndWhitespaceQueriesReturnNothing() {
    SearchIndex idx = SearchIndex.build(List.of(doc("a.html", "Arrays", "arrays")));
    assertThat(idx.query("", 10)).isEmpty();
    assertThat(idx.query("  ", 10)).isEmpty();
    assertThat(idx.query("!!", 10)).isEmpty();
    assertThat(idx.query("a", 10)).isEmpty(); // a one-character token is not a token
    assertThat(SearchIndex.build(List.of()).query("anything", 10)).isEmpty();
  }

  @Test
  void limitIsHonoured() {
    List<SearchDocument> docs = new ArrayList<>();
    for (int i = 0; i < 30; i++) {
      docs.add(doc("p" + i + ".html", "Page " + i, "shared"));
    }
    SearchIndex idx = SearchIndex.build(docs);
    assertThat(idx.query("shared", 20)).hasSize(20);
    assertThat(urls(idx.query("shared", 3))).containsExactly("p0.html", "p1.html", "p2.html");
    assertThat(idx.query("shared", 0)).isEmpty();
    assertThat(idx.query("shared", -1)).isEmpty();
    assertThat(idx.query("shared", 100)).hasSize(30);
  }

  @Test
  void aHitCarriesTheTitleAndBreadcrumbOfItsPage() {
    SearchIndex idx = SearchIndex.build(List.of(new SearchDocument("a/b.html", "Title B", "Home > A", List.of(), "needle")));
    assertThat(idx.query("needle", 5)).containsExactly(new SearchIndex.Hit("a/b.html", "Title B", "Home > A", 2));
  }

  @Test
  void theBreadcrumbIsShownButNotSearched() {
    SearchIndex idx = SearchIndex.build(List.of(new SearchDocument("a.html", "T", "Zebra Section", List.of(), "text")));
    assertThat(idx.query("zebra", 5)).isEmpty();
  }

  @Test
  void documentsAreValidated() {
    assertThatThrownBy(() -> SearchIndex.build(List.of(doc("a.html", "x", "y"), doc("a.html", "z", "w")))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("a.html");
    assertThatThrownBy(() -> new SearchDocument("", "t", "b", List.of(), "x")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new SearchDocument(null, "t", "b", List.of(), "x")).isInstanceOf(NullPointerException.class);
  }

  // ---- the script

  private static String strip(String script) {
    assertThat(script).startsWith(PREFIX).endsWith(";\n");
    return script.substring(PREFIX.length(), script.length() - 2);
  }

  @Test
  void scriptRoundTrips() throws Exception {
    SearchIndex idx = SearchIndex.build(List.of(
        new SearchDocument("docs/a.html", "A \"quoted\" <title>", "Home > A", List.of("H one", "H two"), "sumRange adds \u00fcber 42"),
        new SearchDocument("b.html", "B", "Home", List.of(), "other words here sum")));
    JsonNode root = JSON.readTree(strip(idx.toScript()));
    assertThat(root.get("v").asInt()).isEqualTo(SearchIndex.VERSION);
    assertThat(root.get("pages")).hasSize(2);
    assertThat(root.get("pages").get(0).get("u").asText()).isEqualTo("docs/a.html");
    assertThat(root.get("pages").get(0).get("t").asText()).isEqualTo("A \"quoted\" <title>");
    assertThat(root.get("pages").get(0).get("b").asText()).isEqualTo("Home > A");
    assertThat(root.get("pages").get(1).get("u").asText()).isEqualTo("b.html");
    List<String> terms = new ArrayList<>();
    root.get("terms").forEach(t -> terms.add(t.asText()));
    assertThat(terms).isEqualTo(idx.terms());
    List<int[]> postings = new ArrayList<>();
    for (JsonNode list : root.get("postings")) {
      int[] values = new int[list.size()];
      for (int i = 0; i < values.length; i++) {
        assertThat(list.get(i).isIntegralNumber()).isTrue();
        values[i] = list.get(i).asInt();
      }
      postings.add(values);
    }
    assertThat(postings).hasSameSizeAs(idx.postings());
    for (int i = 0; i < postings.size(); i++) {
      assertThat(postings.get(i)).as(terms.get(i)).isEqualTo(idx.postings().get(i));
    }
    assertThat(terms).hasSameSizeAs(postings);
  }

  @Test
  void termsAreSortedAndPostingsArePairsOfPageAndScoreInPageOrder() {
    SearchIndex idx = SearchIndex.build(List.of(doc("a.html", "Zed", "mid"), doc("b.html", "Alpha", "mid mid")));
    assertThat(idx.terms()).containsExactly("alpha", "mid", "zed");
    assertThat(idx.postings().get(0)).containsExactly(1, 8);
    assertThat(idx.postings().get(1)).containsExactly(0, 1, 1, 2);
    assertThat(idx.postings().get(2)).containsExactly(0, 8);
  }

  @Test
  void scriptIsDeterministicAndPureAscii() {
    List<SearchDocument> docs = List.of(
        new SearchDocument("a.html", "\u00dcber \u65e5\u672c\u8a9e", "H > \u00fc", List.of("\ud83d\ude00 emoji heading"), "text with \u2028 separators and \ud83d\ude00"),
        doc("b.html", "B", "more words and more"));
    String first = SearchIndex.build(docs).toScript();
    String second = SearchIndex.build(docs).toScript();
    assertThat(first).isEqualTo(second);
    assertThat(first.chars().allMatch(c -> c < 128)).as("only ASCII, so no encoding can change it").isTrue();
    assertThat(first).doesNotContain("\r").doesNotContain("</");
  }

  @Test
  void aSizeWarningIsGivenAboveTheLimitAndNotBelow() {
    SearchIndex idx = SearchIndex.build(List.of(doc("a.html", "A", "words words")));
    assertThat(SearchIndex.WARN_BYTES).isEqualTo(5L * 1024 * 1024);
    assertThat(idx.sizeWarning()).isNull();
    int size = idx.toScript().getBytes(StandardCharsets.UTF_8).length;
    assertThat(idx.sizeWarning(size)).isNull();
    assertThat(idx.sizeWarning(size - 1)).contains("search index").contains("sharding");
  }

  // ---- what may and may not be a search term (Review 007; the Gap 2 decision)

  private RepoFixtureWithPages hintFixture() throws IOException {
    RepoFixture repo = RepoFixture.create(tmp.resolve("r"))
        .write("curriculum/x/hints/1.md", "# Hint\n\nTry zanzibarquux and call hintOnlyHelper first.\n")
        .write("docs/a.md", "# Arrays\n\n## Overview\n\nSee [the hint](../curriculum/x/hints/1.md) after trying sumRange.\n")
        .write("docs/b.md", "# Other\n\nUnrelated text about hashing.\n");
    return new RepoFixtureWithPages(render(repo));
  }

  private record RepoFixtureWithPages(SiteRenderer.Result result) {
    List<SearchDocument> documents() {
      return result.pages().stream()
          .map(p -> new SearchDocument(PageUrls.of(p.repoPath()), p.title(), "", p.headings().stream().map(SiteRenderer.Heading::text).toList(), p.text()))
          .toList();
    }
  }

  @Test
  void aDistinctiveHintWordIsNeverAnIndexTerm() throws Exception {
    RepoFixtureWithPages fixture = hintFixture();
    assertThat(fixture.result().violations()).isEmpty();
    SearchIndex idx = SearchIndex.build(fixture.documents());
    // The sentinel words exist only inside the hint file. "only" and "helper" are parts of hintOnlyHelper.
    assertThat(idx.terms()).doesNotContain("zanzibarquux", "hintonlyhelper", "helper", "only", "try", "call", "first");
    assertThat(idx.terms()).noneMatch(t -> t.contains("zanzibar") || t.contains("quux") || t.contains("helper"));
    assertThat(idx.query("zanzibarquux", 10)).isEmpty();
    assertThat(idx.query("hintOnlyHelper", 10)).isEmpty();
    assertThat(idx.query("helper", 10)).isEmpty();
    String script = idx.toScript().toLowerCase(java.util.Locale.ROOT);
    assertThat(script).doesNotContain("zanzibar").doesNotContain("quux").doesNotContain("hintonlyhelper").doesNotContain("helper");
    assertThat(new String(SearchIndex.clientScript(), StandardCharsets.UTF_8).toLowerCase(java.util.Locale.ROOT)).doesNotContain("zanzibar").doesNotContain("hintonlyhelper");
  }

  @Test
  void theIndexJsonParsedAsStringsHasNoSpoiler() throws Exception {
    SearchIndex idx = SearchIndex.build(hintFixture().documents());
    List<String> strings = new ArrayList<>();
    collectStrings(JSON.readTree(strip(idx.toScript())), strings);
    assertThat(strings).isNotEmpty();
    assertThat(strings).noneMatch(s -> s.toLowerCase(java.util.Locale.ROOT).contains("zanzibarquux")).noneMatch(s -> s.toLowerCase(java.util.Locale.ROOT).contains("hintonlyhelper"));
  }

  @Test
  void aSentinelThatOnlyAHintContainsIsNotInTheIndexOfThePageThatLinksToIt() throws Exception {
    // Gap 2, part (c): the page shows the hint's PATH; the hint's CONTENT must never be an index term.
    RepoFixture repo = RepoFixture.create(tmp.resolve("g"))
        .write("curriculum/x/hints/1.md", "Remember the quuxsentinelword before anything else.\n")
        .write("docs/a.md", "# Arrays\n\nA hint is at [h](../curriculum/x/hints/1.md).\n");
    SiteRenderer.Result result = render(repo);
    SiteRenderer.RenderedPage p = page(result, "docs/a.md");
    assertThat(p.text()).contains("curriculum/x/hints/1.md");
    SearchIndex idx = SearchIndex.build(new RepoFixtureWithPages(result).documents());
    assertThat(idx.terms()).doesNotContain("quuxsentinelword", "remember", "anything", "else", "before");
    assertThat(idx.query("quuxsentinelword", 10)).isEmpty();
    assertThat(idx.toScript()).doesNotContain("quuxsentinelword");
  }

  @Test
  void theDecisionAboutThePathShownForALinkToAnExcludedFile() throws Exception {
    // Gap 2, part (a): the visible path is page text, so its tokens MAY be (and are) index terms. They name
    // a location, not a hint's content. SpoilerAudit must therefore never treat path tokens as a leak.
    RepoFixture repo = RepoFixture.create(tmp.resolve("g"))
        .write("curriculum/x/hints/1.md", "secret words\n")
        .write("docs/a.md", "# Arrays\n\nA hint is at [h](../curriculum/x/hints/1.md).\n");
    SearchIndex idx = SearchIndex.build(new RepoFixtureWithPages(render(repo)).documents());
    assertThat(idx.terms()).contains("curriculum", "hints");
    assertThat(idx.terms()).doesNotContain("secret", "words");
  }

  private static void collectStrings(JsonNode node, List<String> out) {
    if (node.isTextual()) {
      out.add(node.asText());
    }
    node.forEach(child -> collectStrings(child, out));
    node.fieldNames().forEachRemaining(out::add);
  }
}

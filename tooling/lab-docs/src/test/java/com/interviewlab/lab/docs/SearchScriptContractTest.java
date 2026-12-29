package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The browser script {@code search.js} must do what {@link SearchIndex} does.
 *
 * <p>Three kinds of evidence, and what each is worth:
 *
 * <ul>
 *   <li>text checks on the script (no network, no dynamic code, the version constant): always run;
 *   <li>a comparison of the script's tokenizer and query against the Java reference on a fixed and a seeded
 *       random corpus, and a run of the script's page wiring against a minimal stand-in for the DOM, both
 *       executed by {@code node} when it is installed;
 *   <li>a real browser: not run here. It is a manual step (the "browser check" in the plan).
 * </ul>
 *
 * Where {@code node} is missing the node tests are skipped locally with a stated reason, and fail when the
 * {@code CI} environment variable is set, so CI can never pass without them.
 */
class SearchScriptContractTest {

  private static final ObjectMapper JSON = new ObjectMapper();

  @TempDir Path tmp;

  private static String script() {
    return new String(SearchIndex.clientScript(), StandardCharsets.UTF_8);
  }

  // ---- text checks

  @Test
  void scriptHasNoNetworkOrDynamicCodeFeatures() {
    String text = script();
    for (String banned : List.of("fetch(", "XMLHttpRequest", "import(", "eval(", "new Function", "document.write", "http:", "https:", "WebSocket", "innerHTML", "outerHTML",
        "insertAdjacentHTML", "sendBeacon", "localStorage", "sessionStorage", "document.cookie", "@import", "EventSource", "importScripts", "Worker(")) {
      assertThat(text).as(banned).doesNotContain(banned);
    }
  }

  @Test
  void scriptVersionMatchesTheIndexVersion() {
    Matcher m = Pattern.compile("var VERSION = (\\d+);").matcher(script());
    assertThat(m.find()).as("search.js declares 'var VERSION = n;'").isTrue();
    assertThat(Integer.parseInt(m.group(1))).isEqualTo(SearchIndex.VERSION);
  }

  @Test
  void theDomContractIsStatedInTheScript() {
    String text = script();
    assertThat(text).contains("lab-search").contains("lab-search-input").contains("lab-search-results").contains("data-index").contains("data-root").contains("aria-live");
  }

  // ---- node

  private static boolean nodeAvailable() {
    try {
      Process p = new ProcessBuilder("node", "--version").redirectErrorStream(true).start();
      p.getInputStream().readAllBytes();
      return p.waitFor(20, TimeUnit.SECONDS) && p.exitValue() == 0;
    } catch (IOException | InterruptedException e) {
      return false;
    }
  }

  private static void needNode() {
    boolean available = nodeAvailable();
    if (!available && System.getenv("CI") != null) {
      fail("node is required in CI to compare search.js with the Java reference");
    }
    assumeTrue(available, "node is not installed: the script is not run here (CI runs it)");
  }

  private JsonNode runNode(String driver, JsonNode input, String indexScript) throws IOException, InterruptedException {
    Path dir = Files.createDirectories(tmp.resolve("node" + System.nanoTime()));
    Files.writeString(dir.resolve("search.js"), script());
    Files.writeString(dir.resolve("search-index.js"), indexScript);
    Files.writeString(dir.resolve("driver.js"), driver);
    Files.writeString(dir.resolve("input.json"), JSON.writeValueAsString(input));
    Path out = dir.resolve("out.json");
    Process p = new ProcessBuilder("node", dir.resolve("driver.js").toString(), dir.resolve("search.js").toString(), dir.resolve("search-index.js").toString(), dir.resolve("input.json").toString())
        .directory(dir.toFile())
        .redirectOutput(out.toFile())
        .redirectErrorStream(false)
        .redirectError(dir.resolve("err.txt").toFile())
        .start();
    assertThat(p.waitFor(60, TimeUnit.SECONDS)).as("node finished").isTrue();
    assertThat(p.exitValue()).as("node exit; stderr: " + Files.readString(dir.resolve("err.txt"))).isZero();
    return JSON.readTree(Files.readString(out));
  }

  private static final String PARITY_DRIVER = """
      const fs = require('fs'), vm = require('vm');
      const [searchJs, indexJs, inputJson] = process.argv.slice(2);
      const ctx = vm.createContext({ window: {} });
      vm.runInContext(fs.readFileSync(searchJs, 'utf8'), ctx);
      vm.runInContext(fs.readFileSync(indexJs, 'utf8'), ctx);
      const core = ctx.window.LabSearchCore, index = ctx.window.LAB_SEARCH;
      const input = JSON.parse(fs.readFileSync(inputJson, 'utf8'));
      process.stdout.write(JSON.stringify({
        version: core.VERSION,
        tokens: input.texts.map(t => Array.from(core.tokens(t))),
        queries: input.queries.map(q => Array.from(core.query(index, q, input.limit), h => [h.url, h.title, h.breadcrumb, h.score]))
      }));
      """;

  private static final List<String> TEXTS = List.of("sumRange", "DS-ARRAY-001", "O(1)", "\u00dcberblick", "u\u0308berblick", "array2d", "HTTPServer", "parseXMLFile", "\u65e5\u672c\u8a9e",
      "a\ud83d\ude00bc", "\u039f\u0394\u039f\u03a3 \u03a3\u03af\u03c3\u03c5\u03c6\u03bf\u03c2", "\u0130stanbul", "stra\u00dfe", "\ufb01nal", "snake_case_name", "a b c x1", "ABC123def",
      "\u0663\u0663 \u0661\u0662\u0663", "x\u00b2 y\u2167 z\u0bf2", "List<Integer> xs", "", "   ", "\ud835\udc00bc\ud835\udc1ade", "caf\u00e9Au\u0308Lait", "\u01c5ungla", "one one", "1st2nd3rd");

  private static List<SearchDocument> fixedCorpus() {
    return List.of(
        new SearchDocument("docs/a.html", "Arrays", "Docs > Arrays", List.of("Overview", "sumRange"), "The sumRange method adds a half-open range. DS-ARRAY-001 and array2d."),
        new SearchDocument("docs/b.html", "\u00dcberblick", "Docs > \u00dcberblick", List.of("\u00dcberblick"), "Ein \u00dcberblick der Daten. u\u0308berblick again."),
        new SearchDocument("curriculum/c/index.html", "Hash maps", "Curriculum > Hash maps", List.of("HashMap", "parseXMLFile"), "HTTPServer parseXMLFile hashmap hash map map map map map map map"),
        new SearchDocument("d.html", "\u65e5\u672c\u8a9e", "", List.of(), "\u65e5\u672c\u8a9e \ud83d\ude00 emoji and stra\u00dfe, \u0130stanbul"));
  }

  private static List<String> fixedQueries() {
    return List.of("sumrange", "sum rang", "sum banana", "range", "ARRAY", "array2d", "ds array 001", "\u00fcberblick", "UBERBLICK", "u\u0308berblick", "hash", "hash map", "map", "ma", "parse xml", "httpserver",
        "\u65e5\u672c\u8a9e", "stra\u00dfe", "emoji", "stanbul", "", "  ", "a", "!!", "sum sum", "range range", "o(1)", "1st");
  }

  @Test
  void scriptAgreesWithTheJavaReferenceOnAFixedCorpus() throws Exception {
    needNode();
    compare(fixedCorpus(), fixedQueries());
  }

  @Test
  void scriptAgreesWithTheJavaReferenceOnARandomCorpus() throws Exception {
    needNode();
    Random random = new Random(20261229L);
    String[] vocabulary = {"array", "Array", "sumRange", "sum", "range", "hashMap", "HashMap", "linked", "list", "LinkedList", "ds", "001", "x1", "ABC12", "de\u00fc", "caf\u00e9", "\u00dcber", "tree", "binaryTree",
        "node", "Node", "O(n)", "log", "2d", "arr2d", "parseXML", "http", "HTTPServer", "stack", "queue", "heap", "graph", "dfs", "bfs", "\u65e5\u672c", "stra\u00dfe", "sort", "merge", "mergeSort", "quick"};
    List<SearchDocument> docs = new ArrayList<>();
    for (int i = 0; i < 60; i++) {
      docs.add(new SearchDocument("p" + i + "/index.html", words(random, vocabulary, 1 + random.nextInt(3)), "B" + i, List.of(words(random, vocabulary, 2), words(random, vocabulary, 1)), words(random, vocabulary, random.nextInt(40))));
    }
    List<String> queries = new ArrayList<>();
    for (int i = 0; i < 300; i++) {
      List<String> parts = new ArrayList<>();
      for (int t = 0, n = 1 + random.nextInt(3); t < n; t++) {
        String word = vocabulary[random.nextInt(vocabulary.length)];
        parts.add(random.nextBoolean() ? word : word.substring(0, Math.max(1, random.nextInt(word.length() + 1))));
      }
      queries.add(String.join(" ", parts));
    }
    compare(docs, queries);
  }

  private static String words(Random random, String[] vocabulary, int count) {
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < count; i++) {
      b.append(vocabulary[random.nextInt(vocabulary.length)]).append(random.nextBoolean() ? " " : ", ");
    }
    return b.toString();
  }

  private void compare(List<SearchDocument> docs, List<String> queries) throws Exception {
    SearchIndex idx = SearchIndex.build(docs);
    ObjectNode input = JSON.createObjectNode();
    ArrayNode texts = input.putArray("texts");
    TEXTS.forEach(texts::add);
    ArrayNode qs = input.putArray("queries");
    queries.forEach(qs::add);
    input.put("limit", 20);
    JsonNode result = runNode(PARITY_DRIVER, input, idx.toScript());
    assertThat(result.get("version").asInt()).isEqualTo(SearchIndex.VERSION);
    for (int i = 0; i < TEXTS.size(); i++) {
      List<String> actual = new ArrayList<>();
      result.get("tokens").get(i).forEach(t -> actual.add(t.asText()));
      assertThat(actual).as("tokens of %s", TEXTS.get(i)).isEqualTo(SearchIndex.tokens(TEXTS.get(i)));
    }
    int nonEmpty = 0;
    for (int i = 0; i < queries.size(); i++) {
      List<List<Object>> actual = new ArrayList<>();
      result.get("queries").get(i).forEach(h -> actual.add(List.of(h.get(0).asText(), h.get(1).asText(), h.get(2).asText(), h.get(3).asInt())));
      List<List<Object>> expected = idx.query(queries.get(i), 20).stream().map(h -> List.<Object>of(h.url(), h.title(), h.breadcrumb(), h.score())).toList();
      assertThat(actual).as("query '%s'", queries.get(i)).isEqualTo(expected);
      if (!expected.isEmpty()) {
        nonEmpty++;
      }
    }
    assertThat(nonEmpty).as("the comparison must include queries that find something").isGreaterThan(queries.size() / 4);
  }

  // ---- the page wiring, against a minimal stand-in for the DOM

  private static final String WIRING_DRIVER = """
      const fs = require('fs'), vm = require('vm');
      const [searchJs, indexJs, inputJson] = process.argv.slice(2);
      const input = JSON.parse(fs.readFileSync(inputJson, 'utf8'));
      const log = [];
      class El {
        constructor(tag) { this.tag = tag; this.children = []; this.attrs = {}; this.listeners = {}; this._text = ''; this.value = ''; }
        setAttribute(k, v) { this.attrs[k] = String(v); }
        getAttribute(k) { return Object.prototype.hasOwnProperty.call(this.attrs, k) ? this.attrs[k] : null; }
        removeAttribute(k) { delete this.attrs[k]; }
        hasAttribute(k) { return Object.prototype.hasOwnProperty.call(this.attrs, k); }
        get hidden() { return this.hasAttribute('hidden'); }
        set hidden(v) { if (v) this.attrs.hidden = ''; else delete this.attrs.hidden; }
        get textContent() { return this._text + this.children.map(c => c.textContent).join(''); }
        set textContent(v) { this.children = []; this._text = String(v); }
        get href() { return this.getAttribute('href'); }
        set href(v) { this.setAttribute('href', v); }
        get firstChild() { return this.children[0] || null; }
        removeChild(c) { this.children = this.children.filter(x => x !== c); return c; }
        appendChild(c) { this.children.push(c); if (c.tag === 'script') { document.load(c); } return c; }
        addEventListener(type, fn, opts) { (this.listeners[type] = this.listeners[type] || []).push({ fn, once: !!(opts && opts.once) }); }
        dispatch(type) {
          const event = { type, defaultPrevented: false, preventDefault() { this.defaultPrevented = true; }, key: type };
          for (const l of (this.listeners[type] || []).slice()) { if (l.once) this.listeners[type] = this.listeners[type].filter(x => x !== l); l.fn(event); }
          return event;
        }
        find(tag) { return this.children.flatMap(c => (c.tag === tag ? [c] : []).concat(c.find(tag))); }
      }
      const byId = {};
      const form = new El('form'); form.hidden = true;
      const field = new El('input'); const results = new El('div');
      byId['lab-search'] = form; byId['lab-search-input'] = field; byId['lab-search-results'] = results;
      const me = new El('script'); me.src = 'file:///site/assets/search.js';
      if (input.dataIndex) me.setAttribute('data-index', input.dataIndex);
      if (input.dataRoot !== undefined && input.dataRoot !== null) me.setAttribute('data-root', input.dataRoot);
      const ctx = vm.createContext({});
      const document = {
        getElementById: id => byId[id] || null,
        createElement: tag => new El(tag),
        currentScript: me,
        head: new El('head'),
        load(script) {
          log.push(['load', script.src]);
          setImmediate(() => {
            if (input.failIndex) { if (script.onerror) script.onerror(); return; }
            vm.runInContext(fs.readFileSync(input.indexFile || indexJs, 'utf8'), ctx);
            if (script.onload) script.onload();
          });
        }
      };
      const window = { location: { href: 'file:///site/docs/a.html' } };
      ctx.window = window; ctx.document = document;
      vm.runInContext(fs.readFileSync(searchJs, 'utf8'), ctx);
      const snapshot = () => ({
        formHidden: form.hidden,
        live: results.getAttribute('aria-live'),
        items: results.find('li').map(li => li.textContent),
        links: results.find('a').map(a => a.href),
        text: results.textContent
      });
      const wait = () => new Promise(r => setTimeout(r, 30));
      (async () => {
        const out = { initial: snapshot(), loadsBeforeFocus: log.length };
        field.dispatch('focus'); field.dispatch('focus');
        await wait();
        out.loads = log.slice();
        for (const [name, text] of Object.entries(input.typing || {})) {
          field.value = text; field.dispatch('input'); await wait();
          out[name] = snapshot();
        }
        if (input.submit !== undefined) {
          field.value = input.submit; field.dispatch('input'); await wait();
          const ev = form.dispatch('submit');
          out.submitPrevented = ev.defaultPrevented; out.navigatedTo = window.location.href;
        }
        process.stdout.write(JSON.stringify(out));
      })();
      """;

  private JsonNode wiring(String dataIndex, String dataRoot, boolean failIndex, String indexScript, java.util.Map<String, String> typing, String submit) throws Exception {
    ObjectNode input = JSON.createObjectNode();
    if (dataIndex != null) {
      input.put("dataIndex", dataIndex);
    }
    if (dataRoot != null) {
      input.put("dataRoot", dataRoot);
    }
    input.put("failIndex", failIndex);
    ObjectNode typed = input.putObject("typing");
    typing.forEach(typed::put);
    if (submit != null) {
      input.put("submit", submit);
    }
    return runNode(WIRING_DRIVER, input, indexScript);
  }

  private static String sampleIndex() {
    return SearchIndex.build(List.of(
        new SearchDocument("docs/a.html", "Arrays", "Docs > Arrays", List.of(), "The sumRange method adds a range."),
        new SearchDocument("curriculum/u/index.html", "A <b>unit</b>", "Curriculum", List.of(), "sumRange again and again"))).toScript();
  }

  @Test
  void theFormAppearsOnlyWhenTheScriptRunsAndTheIndexIsLoadedOnFirstFocusOnly() throws Exception {
    needNode();
    JsonNode out = wiring("../assets/search-index.js", "../", false, sampleIndex(), java.util.Map.of(), null);
    assertThat(out.get("initial").get("formHidden").asBoolean()).isFalse();
    assertThat(out.get("loadsBeforeFocus").asInt()).isZero();
    assertThat(out.get("loads")).hasSize(1);
    assertThat(out.get("loads").get(0).get(1).asText()).isEqualTo("../assets/search-index.js");
    assertThat(out.get("initial").get("live").asText()).isEqualTo("polite");
  }

  @Test
  void theIndexAddressDefaultsToTheDirectoryOfTheScript() throws Exception {
    needNode();
    JsonNode out = wiring(null, null, false, sampleIndex(), java.util.Map.of("q", "sumrange"), null);
    assertThat(out.get("loads").get(0).get(1).asText()).isEqualTo("file:///site/assets/search-index.js");
    // With no data-root either, a result is addressed from the directory of the script.
    assertThat(out.get("q").get("links").get(0).asText()).isEqualTo("file:///site/assets/docs/a.html");
  }

  @Test
  void onlyTheFirstTwentyResultsAreShown() throws Exception {
    needNode();
    List<SearchDocument> many = new ArrayList<>();
    for (int i = 0; i < 25; i++) {
      many.add(new SearchDocument("p" + i + ".html", "Page " + i, "", List.of(), "shared"));
    }
    JsonNode out = wiring("../assets/search-index.js", "../", false, SearchIndex.build(many).toScript(), java.util.Map.of("q", "shared"), null);
    assertThat(out.get("q").get("links")).hasSize(20);
    assertThat(out.get("q").get("links").get(19).asText()).isEqualTo("../p19.html");
  }

  @Test
  void resultsAreLinksRelativeToTheSiteRootAndAreShownAsTextNotMarkup() throws Exception {
    needNode();
    JsonNode out = wiring("../assets/search-index.js", "../", false, sampleIndex(), java.util.Map.of("sum", "sumrange", "none", "zzzzzz", "empty", "  "), null);
    JsonNode found = out.get("sum");
    assertThat(found.get("links")).hasSize(2);
    assertThat(found.get("links").get(0).asText()).isEqualTo("../docs/a.html");
    assertThat(found.get("links").get(1).asText()).isEqualTo("../curriculum/u/index.html");
    assertThat(found.get("items").get(1).asText()).contains("A <b>unit</b>").contains("Curriculum");
    assertThat(out.get("none").get("links")).isEmpty();
    assertThat(out.get("none").get("text").asText()).isEqualTo("No results");
    assertThat(out.get("empty").get("items")).isEmpty();
    assertThat(out.get("empty").get("text").asText()).isEmpty();
  }

  @Test
  void enterOpensTheFirstResultAndOtherwiseDoesNothing() throws Exception {
    needNode();
    JsonNode out = wiring("../assets/search-index.js", "../", false, sampleIndex(), java.util.Map.of(), "sumrange");
    assertThat(out.get("submitPrevented").asBoolean()).isTrue();
    assertThat(out.get("navigatedTo").asText()).isEqualTo("../docs/a.html");
    JsonNode none = wiring("../assets/search-index.js", "../", false, sampleIndex(), java.util.Map.of(), "zzzzzz");
    assertThat(none.get("submitPrevented").asBoolean()).isTrue();
    assertThat(none.get("navigatedTo").asText()).isEqualTo("file:///site/docs/a.html");
  }

  @Test
  void anIndexOfAnotherVersionIsReportedNotUsed() throws Exception {
    needNode();
    String stale = sampleIndex().replace("{\"v\":" + SearchIndex.VERSION + ",", "{\"v\":" + (SearchIndex.VERSION + 1) + ",");
    assertThat(stale).isNotEqualTo(sampleIndex());
    JsonNode out = wiring("../assets/search-index.js", "../", false, stale, java.util.Map.of("q", "sumrange"), null);
    assertThat(out.get("q").get("links")).isEmpty();
    assertThat(out.get("q").get("text").asText()).contains("out of date");
  }

  @Test
  void aFailedIndexLoadIsReported() throws Exception {
    needNode();
    JsonNode out = wiring("../assets/search-index.js", "../", true, sampleIndex(), java.util.Map.of("q", "sumrange"), null);
    assertThat(out.get("q").get("links")).isEmpty();
    assertThat(out.get("q").get("text").asText()).contains("could not be loaded");
  }

  @Test
  void aResultAddressThatIsNotASafeRelativePathIsNeverLinked() throws Exception {
    needNode();
    String hostile = SearchIndex.build(List.of(new SearchDocument("javascript:alert(1)", "Bad", "", List.of(), "needle"), new SearchDocument("ok.html", "Good", "", List.of(), "needle"))).toScript();
    JsonNode out = wiring("../assets/search-index.js", "../", false, hostile, java.util.Map.of("q", "needle"), null);
    assertThat(out.get("q").get("links")).hasSize(1);
    assertThat(out.get("q").get("links").get(0).asText()).isEqualTo("../ok.html");
  }
}

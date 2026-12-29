package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Phase 5, Task 6 (F-023, items 5 and 7): what the generated site must not contain. The remote-resource
 * scan reads markup the way a browser does; an ordinary link to another site is not a loaded resource.
 */
class OutputAuditTest {

  @TempDir Path tmp;

  // ---- helpers

  private static Map<String, byte[]> files(String name, String content) {
    return Map.of(name, content.getBytes(StandardCharsets.UTF_8));
  }

  private static List<Violation> remote(String name, String content) {
    return OutputAudit.remoteResources(files(name, content));
  }

  private static List<String> codes(List<Violation> violations) {
    return violations.stream().map(Violation::code).toList();
  }

  /** Home directory forms are built from parts, so that no source here contains one. */
  private static String unixHome(String root, String name) {
    return String.join("/", "", root, name);
  }

  // ---- remote resources

  static Stream<Arguments> remoteForms() {
    return Stream.of(
        Arguments.of("img src", "page.html", "<img src=\"https://x/y\">"),
        Arguments.of("a protocol-relative script", "page.html", "<script src=\"//x/y\"></script>"),
        Arguments.of("a stylesheet link", "page.html", "<link rel=stylesheet href=\"https://x/y\">"),
        Arguments.of("an iframe", "page.html", "<iframe src=\"https://x\"></iframe>"),
        Arguments.of("an object", "page.html", "<object data=\"https://x\"></object>"),
        Arguments.of("an embed", "page.html", "<embed src=\"https://x\">"),
        Arguments.of("a srcset candidate", "page.html", "<img srcset=\"a.png 1x, https://x/b.png 2x\">"),
        Arguments.of("a refresh with url=", "page.html", "<meta http-equiv=refresh content=\"0;url=https://x\">"),
        Arguments.of("a refresh without url=", "page.html", "<meta http-equiv=\"REFRESH\" content=\"5; https://x/\">"),
        Arguments.of("a quoted refresh target", "page.html", "<meta http-equiv=\"refresh\" content=\"0; URL='//x/y'\">"),
        Arguments.of("a form action", "page.html", "<form action=\"https://x\"></form>"),
        Arguments.of("a poster", "page.html", "<video poster=\"https://x/p.png\"></video>"),
        Arguments.of("a ping", "page.html", "<a href=\"a.html\" ping=\"https://x/t\">t</a>"),
        Arguments.of("a base", "page.html", "<base href=\"https://x/\">"),
        Arguments.of("an svg image", "page.html", "<svg><image href=\"https://x/a.png\"/></svg>"),
        Arguments.of("an svg use", "page.html", "<svg><use xlink:href=\"https://x/s.svg#a\"/></svg>"),
        Arguments.of("a formaction", "page.html", "<button formaction=\"https://x\">b</button>"),
        Arguments.of("a body background", "page.html", "<body background=\"https://x/b.png\">"),
        Arguments.of("a style attribute", "page.html", "<div style=\"background:url(https://x/y.png)\">d</div>"),
        Arguments.of("a style element import", "page.html", "<style>@import \"https://x/a.css\";</style>"),
        Arguments.of("a style element url", "page.html", "<style>a{background:url(//x/y)}</style>"),
        Arguments.of("a script element", "page.html", "<script>fetch(\"a\")</script>"),
        Arguments.of("an event handler", "page.html", "<button onclick=\"fetch('a')\">b</button>"),
        Arguments.of("a character reference in the scheme", "page.html", "<img src=\"&#104;ttps://x/y\">"),
        Arguments.of("a reference to a tab in the scheme", "page.html", "<img src=\"ht&#9;tps://x\">"),
        Arguments.of("a tab in the scheme", "page.html", "<img src=\"ht\ttps://x\">"),
        Arguments.of("leading whitespace", "page.html", "<img src=\"  https://x/y\">"),
        Arguments.of("an unquoted value", "page.html", "<img src=https://x/y>"),
        Arguments.of("upper-case names", "page.html", "<IMG SRC=\"https://x/y\">"),
        Arguments.of("single quotes", "page.html", "<img src='https://x/y'>"),
        Arguments.of("backslashes as slashes", "page.html", "<img src=\"\\\\x/y\">"),
        Arguments.of("an ftp address", "page.html", "<img src=\"ftp://x/y\">"),
        Arguments.of("a data URL", "page.html", "<img src=\"data:image/png;base64,AAAA\">"),
        Arguments.of("a javascript URL", "page.html", "<iframe src=\"javascript:alert(1)\"></iframe>"),
        Arguments.of("attributes on separate lines", "page.html", "<img\n  alt=\"x\"\n  src=\"https://x/y\">"),
        Arguments.of("a repeated attribute", "page.html", "<img src=\"a.png\" src=\"https://x/y\">"),
        Arguments.of("an icon link", "page.html", "<link rel=\"icon\" href=\"https://x/favicon.ico\">"),
        Arguments.of("an unusual scheme", "page.html", "<img src=\"web+x://y\">"),
        Arguments.of("a css import", "style.css", "@import \"https://x/a.css\";"),
        Arguments.of("a css import of a url", "style.css", "@import url(https://x/a.css);"),
        Arguments.of("a css import of a quoted protocol-relative url", "style.css", "@import url(\"//x/a.css\");"),
        Arguments.of("a font", "style.css", "@font-face{src:url(https://x/f.woff)}"),
        Arguments.of("a css url in capitals with spaces", "style.css", "a{background:URL( 'https://x/y' )}"),
        Arguments.of("a css escape in the scheme", "style.css", "a{background:url(h\\74tps://x/y)}"),
        Arguments.of("a comment inside an import", "style.css", "@import/**/\"https://x/a.css\";"),
        Arguments.of("script fetch", "app.js", "fetch(\"a.json\")"),
        Arguments.of("script XMLHttpRequest", "app.js", "var x = new XMLHttpRequest();"),
        Arguments.of("script WebSocket", "app.js", "var s = new WebSocket(address);"),
        Arguments.of("script EventSource", "app.js", "var s = new EventSource(\"s\");"),
        Arguments.of("script sendBeacon", "app.js", "navigator.sendBeacon(\"t\");"),
        Arguments.of("script importScripts", "app.js", "importScripts(\"w.js\");"),
        Arguments.of("script dynamic import", "app.js", "import(\"m.js\");"),
        Arguments.of("script URL string", "app.js", "var u = \"https://x/y\";"),
        Arguments.of("script protocol-relative string", "app.js", "var u = '//x/y';"),
        Arguments.of("script escaped scheme", "app.js", "var u = \"h\\x74tps://x\";"),
        Arguments.of("script template string", "app.js", "var u = `https://x/${a}`;"),
        Arguments.of("an svg file", "img/i.svg", "<svg><image href=\"https://x/a.png\"/></svg>"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("remoteForms")
  void aResourceFetchedFromElsewhereIsReported(String form, String file, String content) {
    List<Violation> found = remote(file, content);
    assertThat(codes(found)).as(form).containsExactly("OUTPUT_REMOTE_RESOURCE");
    assertThat(found.get(0).file()).isEqualTo(Path.of(file));
    assertThat(found.get(0).message()).contains("line ").contains("nothing from elsewhere");
  }

  static Stream<Arguments> allowedForms() {
    return Stream.of(
        Arguments.of("an external link", "page.html", "<a href=\"https://example.org/p\">e</a>"),
        Arguments.of("an area link", "page.html", "<map name=\"m\"><area href=\"https://x\"></map>"),
        Arguments.of("an upper-case link", "page.html", "<A HREF=\"https://example.org\">e</A>"),
        Arguments.of("a relative image", "page.html", "<img src=\"img/a.png\">"),
        Arguments.of("a relative stylesheet", "page.html", "<link rel=\"stylesheet\" href=\"assets/style.css\">"),
        Arguments.of("a local script", "page.html", "<script src=\"assets/search.js\"></script>"),
        Arguments.of("a local srcset", "page.html", "<img srcset=\"a.png 1x, b.png 2x\" src=\"a.png\">"),
        Arguments.of("a local form", "page.html", "<form action=\"search.html\"></form>"),
        Arguments.of("a reload", "page.html", "<meta http-equiv=\"refresh\" content=\"5\">"),
        Arguments.of("a local refresh", "page.html", "<meta http-equiv=\"refresh\" content=\"0; url=index.html\">"),
        Arguments.of("another meta", "page.html", "<meta http-equiv=\"content-type\" content=\"text/html; url=https://x\">"),
        Arguments.of("a charset", "page.html", "<meta charset=\"utf-8\">"),
        Arguments.of("escaped markup shown as text", "page.html", "<p>&lt;img src=&quot;https://x/y&quot;&gt;</p><pre><code>&lt;script src=&quot;//x&quot;&gt;</code></pre>"),
        Arguments.of("a comment", "page.html", "<!-- <img src=\"https://x/y\"> -->"),
        Arguments.of("a mention in text", "page.html", "<p>Visit https://example.org and use fetch( for things</p>"),
        Arguments.of("a fragment link", "page.html", "<a href=\"#top\">top</a>"),
        Arguments.of("a colon after the first segment", "page.html", "<img src=\"a/b:c.png\">"),
        Arguments.of("a json data block", "page.html", "<script type=\"application/json\">{\"a\":\"b\"}</script>"),
        Arguments.of("a local style element", "page.html", "<style>a{color:red;background:url(a.png)}</style>"),
        Arguments.of("a local css file", "style.css", "a{background:url(img/a.png)} @import \"base.css\"; /* url(https://x/y) */"),
        Arguments.of("a css comment", "style.css", "/* @import \"https://x/y\"; */ a{}"),
        Arguments.of("a script with only local strings", "app.js", "var u = \"assets/data.js\"; var s = \"see https://example.org for docs\"; var re = /https?:/;"),
        Arguments.of("the search index data", "search-index.js", "window.LAB_SEARCH={\"v\":1,\"pages\":[{\"u\":\"docs/a.html\",\"t\":\"See https://example.org docs\",\"b\":\"x\"}],\"terms\":[\"a\"],\"postings\":[]};"),
        Arguments.of("an svg with a link", "i.svg", "<svg><image href=\"a.png\"/><a href=\"https://x\"><text>t</text></a></svg>"),
        Arguments.of("a text file", "notes.txt", "<img src=\"https://x/y\"> fetch(\"x\")"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("allowedForms")
  void navigationAndLocalResourcesAreAllowed(String form, String file, String content) {
    assertThat(remote(file, content)).as(form).isEmpty();
  }

  @Test
  void aBinaryFileIsNotScannedForResources() {
    assertThat(OutputAudit.remoteResources(Map.of("logo.png", "\u0089PNG<img src=\"https://x\">".getBytes(StandardCharsets.ISO_8859_1)))).isEmpty();
  }

  @Test
  void eachFindingNamesItsLineEvenInsideAScriptOrStyleElement() {
    String html = "<p>a</p>\n<img src=\"https://x/one\">\n\n<style>\na {\n  background: url(//x/two);\n}\n</style>\n<script>\nvar a = 1;\nfetch(\"x\");\n</script>\n";
    List<Violation> found = remote("page.html", html);
    assertThat(found).hasSize(3);
    assertThat(found.get(0).message()).startsWith("line 2:").contains("https://x/one");
    assertThat(found.get(1).message()).startsWith("line 6:").contains("//x/two");
    assertThat(found.get(2).message()).startsWith("line 11:").contains("fetch(");
  }

  @Test
  void findingsOfOneFileComeInLineOrderWhateverOrderTheyWereFoundIn() {
    List<Violation> found = remote("style.css", "@import \"https://x/a.css\";\na{background:url(https://x/b.png)}\n@import url(//x/c.css);\n");
    assertThat(found).extracting(v -> v.message().substring(0, 7)).containsExactly("line 1:", "line 2:", "line 3:");
  }

  @Test
  void theSameFindingTwiceOnOneLineIsOneViolationAndOnTwoLinesIsTwo() {
    assertThat(remote("page.html", "<img src=\"https://x\"><img src=\"https://x\">")).hasSize(1);
    assertThat(remote("page.html", "<img src=\"https://x\">\n<img src=\"https://x\">")).hasSize(2);
    assertThat(remote("page.html", "<img src=\"https://x\"><img src=\"https://y\">")).hasSize(2);
  }

  @Test
  void everyDistinctResourceIsReportedAndTheListIsSortedByFile() {
    Map<String, byte[]> site = new LinkedHashMap<>();
    site.put("z.html", "<img src=\"https://x\">".getBytes(StandardCharsets.UTF_8));
    site.put("docs/a.html", "<img src=\"https://x\"><script src=\"//y\"></script>".getBytes(StandardCharsets.UTF_8));
    site.put("a.css", "a{background:url(https://x)}".getBytes(StandardCharsets.UTF_8));
    List<Violation> found = OutputAudit.remoteResources(site);
    assertThat(found).extracting(v -> v.file().toString()).containsExactly("a.css", "docs/a.html", "docs/a.html", "z.html");
  }

  @Test
  void anUnclosedTagAndOddAttributesDoNotHangOrFail() {
    assertThat(remote("page.html", "<img src=\"https://x")).hasSize(1);
    assertThat(remote("page.html", "<a =foo><img = src=\"a.png\"><p <b>")).isEmpty();
    assertThat(remote("page.html", "<script>var a = 1;")).isEmpty();
    assertThat(remote("page.html", "<style>a{")).isEmpty();
    assertThat(remote("page.html", "<<<>>> < <3 </p> <!doctype html>")).isEmpty();
  }

  // ---- developer paths

  private static Map<String, byte[]> one(String name, String content) {
    return files(name, content);
  }

  private List<Violation> paths(Map<String, byte[]> files, Path repoRoot, Path home) {
    return OutputAudit.developerPaths(files, repoRoot, home);
  }

  @Test
  void aSiteWithoutAPathHasNoViolation() {
    Path repo = tmp.resolve("repo");
    Path home = Path.of(unixHome("home", "tester"));
    assertThat(paths(one("index.html", "<p>A page with `modules/m/A.java` and $REPO/docs.</p>"), repo, home)).isEmpty();
    assertThat(OutputAudit.audit(one("index.html", "<h1>Hello</h1><a href=\"https://example.org\">e</a>"), repo, home)).isEmpty();
  }

  @Test
  void theRepositoryPathIsFoundInEveryFormAndFileType() {
    Path repo = tmp.resolve("repo");
    String path = repo.toString();
    String slashEntity = path.replace("/", "&#x2F;");
    String percent = path.replace("/", "%2F");
    String escaped = path.replace("/", "\\/");
    String doubleBackslash = path.replace("/", "\\\\");
    for (String form : List.of(path, slashEntity, percent, escaped, doubleBackslash, "<p>" + path + "</p>", "&amp;" + path.replace("/", "&#47;"))) {
      List<Violation> found = paths(one("docs/a.html", form), repo, Path.of(unixHome("home", "tester")));
      assertThat(codes(found)).as(form).containsExactly("OUTPUT_DEVELOPER_PATH");
      assertThat(found.get(0).message()).contains("repository's absolute path");
    }
    assertThat(codes(paths(one("app.js", "var p = \"" + path + "\";"), repo, Path.of(unixHome("home", "tester"))))).containsExactly("OUTPUT_DEVELOPER_PATH");
    assertThat(codes(paths(one("logo.png", "\u0089PNG\0\0" + path + "\0"), repo, Path.of(unixHome("home", "tester"))))).containsExactly("OUTPUT_DEVELOPER_PATH");
  }

  @Test
  void theHomeDirectoryIsFoundAndSaysSo() {
    Path repo = tmp.resolve("repo");
    Path home = Path.of(unixHome("home", "tester"));
    List<Violation> found = paths(one("index.html", "<p>built in " + home + "/notes</p>"), repo, home);
    assertThat(codes(found)).containsExactly("OUTPUT_DEVELOPER_PATH");
    assertThat(found.get(0).message()).contains("home directory");
  }

  @Test
  void aRealPathThatTheRepositoryAlsoGoesByIsFoundToo() throws IOException {
    Path real = Files.createDirectories(tmp.resolve("real-repo"));
    Path alias = tmp.resolve("alias");
    try {
      Files.createSymbolicLink(alias, real);
    } catch (UnsupportedOperationException | IOException e) {
      Assumptions.abort("symbolic links are not available here");
    }
    assertThat(codes(paths(one("index.html", real.toRealPath().toString()), alias, Path.of(unixHome("home", "tester"))))).containsExactly("OUTPUT_DEVELOPER_PATH");
    assertThat(codes(paths(one("index.html", alias.toString()), alias, Path.of(unixHome("home", "tester"))))).containsExactly("OUTPUT_DEVELOPER_PATH");
  }

  @Test
  void aDeveloperPathIsFoundEvenWhenItIsNeitherTheRepositoryNorTheHome() {
    Path repo = tmp.resolve("repo");
    Path home = Path.of(unixHome("home", "tester"));
    String mac = unixHome("Users", "alice") + "/work";
    String linux = unixHome("home", "bob") + "/lab";
    String windows = String.join("\\", "C:", "Users", "carol", "lab");
    for (String found : List.of(mac, linux, windows, "file://" + mac)) {
      List<Violation> violations = paths(one("index.html", "<code>" + found + "</code>"), repo, home);
      assertThat(codes(violations)).as(found).containsExactly("OUTPUT_DEVELOPER_PATH");
      assertThat(violations.get(0).message()).contains("developer-specific path");
    }
    assertThat(paths(one("index.html", "<code>$REPO/docs, /Users/&lt;name&gt;/, and ~/work</code>"), repo, home)).isEmpty();
  }

  @Test
  void aPathHiddenInAnEntityOrAnEscapeIsFoundToo() {
    Path repo = tmp.resolve("repo");
    Path home = Path.of(unixHome("home", "tester"));
    String hidden = unixHome("Users", "dave").replace("/", "&#x2f;");
    assertThat(codes(paths(one("index.html", hidden), repo, home))).containsExactly("OUTPUT_DEVELOPER_PATH");
    assertThat(codes(paths(one("app.js", "var p = \"" + unixHome("Users", "dave").replace("/", "\\u002f") + "\";"), repo, home))).containsExactly("OUTPUT_DEVELOPER_PATH");
  }

  @Test
  void aHomeOrRepositoryPathTooShortToBeDistinctiveNamesNothing() {
    Path repo = tmp.resolve("repo");
    String anyText = "<p>/ and // and C:\\ and . and /x and /a/b</p>";
    for (Path home : new Path[] {Path.of("/"), Path.of(""), null, Path.of("/x"), Path.of("C:\\")}) {
      assertThat(paths(one("index.html", anyText), repo, home)).as(String.valueOf(home)).isEmpty();
    }
    assertThat(paths(one("index.html", anyText), Path.of("/"), Path.of(unixHome("home", "tester")))).isEmpty();
    // an empty path is not "here": the working directory is not the home directory
    assertThat(OutputAudit.variants(Path.of(""))).isEmpty();
    assertThat(OutputAudit.variants(null)).isEmpty();
    assertThat(OutputAudit.variants(Path.of("/x"))).isEmpty();
    assertThat(OutputAudit.variants(Path.of("/abcd"))).containsExactly("/abcd");
  }

  @Test
  void oneViolationPerFileAndReasonHoweverOftenItIsRepeated() {
    Path repo = tmp.resolve("repo");
    String twice = repo + " and again " + repo + " and " + repo.toString().replace("/", "&#x2F;");
    assertThat(paths(one("index.html", twice), repo, Path.of(unixHome("home", "tester")))).hasSize(1);
  }

  @Test
  void bothChecksRunTogetherAndAreSortedByFile() {
    Path repo = tmp.resolve("repo");
    Map<String, byte[]> site = new LinkedHashMap<>();
    site.put("z.html", ("<img src=\"https://x\">" + repo).getBytes(StandardCharsets.UTF_8));
    site.put("a.html", ("<img src=\"https://x\">").getBytes(StandardCharsets.UTF_8));
    List<Violation> found = OutputAudit.audit(site, repo, Path.of(unixHome("home", "tester")));
    assertThat(found).extracting(v -> v.file() + " " + v.code()).containsExactly("a.html OUTPUT_REMOTE_RESOURCE", "z.html OUTPUT_DEVELOPER_PATH", "z.html OUTPUT_REMOTE_RESOURCE");
  }

  @Test
  void aWrittenDirectoryIsAuditedFromDisk() throws IOException {
    Path repo = tmp.resolve("repo");
    Path out = tmp.resolve("site");
    Files.createDirectories(out.resolve("docs"));
    Files.writeString(out.resolve("index.html"), "<h1>Fine</h1>", StandardCharsets.UTF_8);
    assertThat(OutputAudit.auditDirectory(out, repo, Path.of(unixHome("home", "tester")))).isEmpty();
    Files.writeString(out.resolve("docs/a.html"), "<img src=\"https://x\"> " + repo, StandardCharsets.UTF_8);
    assertThat(OutputAudit.auditDirectory(out, repo, Path.of(unixHome("home", "tester")))).extracting(v -> v.file() + " " + v.code()).containsExactly("docs/a.html OUTPUT_DEVELOPER_PATH", "docs/a.html OUTPUT_REMOTE_RESOURCE");
  }
}

package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Phase 5, Task 6 (F-023, item 8): spoiler absence is proved on every form of the output. A secret is a
 * line of a hint or a reference-only line; it must not be in any output file after the escapes and
 * encodings that an accident could produce are undone.
 */
class SpoilerAuditTest {

  /** At least 20 normalised characters, with markup characters, quotes, a non-ASCII letter, and a camel-case word. */
  private static final String SECRET = "if (a < b && \"x\u00e9\") { return 'quux'; }";

  private static final String UNIT = "curriculum/010-d/010-foundation/010-t/010-s/010-u";

  @TempDir Path tmp;

  // ---- helpers

  private static Map<String, byte[]> files(String name, String content) {
    return Map.of(name, content.getBytes(StandardCharsets.UTF_8));
  }

  private static List<Violation> audit(String name, String content) {
    return SpoilerAudit.audit(files(name, content), List.of(SECRET), List.of());
  }

  private static List<String> codes(List<Violation> violations) {
    return violations.stream().map(Violation::code).toList();
  }

  private static String percentEncode(String text) {
    StringBuilder b = new StringBuilder();
    for (byte value : text.getBytes(StandardCharsets.UTF_8)) {
      int v = value & 0xff;
      if ((v >= 'a' && v <= 'z') || (v >= 'A' && v <= 'Z') || (v >= '0' && v <= '9')) {
        b.append((char) v);
      } else {
        b.append(String.format("%%%02X", v));
      }
    }
    return b.toString();
  }

  private static String unicodeEscapes(String text) {
    StringBuilder b = new StringBuilder();
    for (char c : text.toCharArray()) {
      b.append(String.format("\\u%04x", (int) c));
    }
    return b.toString();
  }

  private static String hexEscapes(String text) {
    StringBuilder b = new StringBuilder();
    for (char c : text.toCharArray()) {
      b.append(c < 256 ? String.format("\\x%02x", (int) c) : String.format("\\u%04x", (int) c));
    }
    return b.toString();
  }

  private static String fullWidth(String text) {
    StringBuilder b = new StringBuilder();
    for (char c : text.toCharArray()) {
      b.append(c == ' ' ? '\u3000' : (c > 0x20 && c < 0x7f) ? (char) (c + 0xfee0) : c);
    }
    return b.toString();
  }

  /** HTML-escapes the characters the renderer escapes, {@code layers} times over. */
  private static String layered(String text, int layers) {
    String out = text;
    for (int i = 0; i < layers; i++) {
      out = out.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
    return out;
  }

  private static String entityEncode(String text, String style) {
    StringBuilder b = new StringBuilder();
    for (char c : text.toCharArray()) {
      if (c < 128 && !Character.isLetterOrDigit(c) && c != ' ') {
        b.append(style.equals("dec") ? "&#" + (int) c + ";" : "&#x" + Integer.toHexString(c) + ";");
      } else {
        b.append(c);
      }
    }
    return b.toString();
  }

  // ---- every form of the output

  static Stream<Arguments> hiddenForms() {
    return Stream.of(
        Arguments.of("verbatim", "page.html", "<p>" + SECRET + "</p>"),
        Arguments.of("named entities", "page.html", "<p>if (a &lt; b &amp;&amp; &quot;x&eacute;&quot;) { return &apos;quux&apos;; }</p>"),
        Arguments.of("the renderer's escapes", "page.html", "<p>if (a &lt; b &amp;&amp; &quot;x\u00e9&quot;) { return 'quux'; }</p>"),
        Arguments.of("decimal entities", "page.html", "<p>" + entityEncode(SECRET, "dec") + "</p>"),
        Arguments.of("hexadecimal entities", "page.html", "<p>" + entityEncode(SECRET, "hex") + "</p>"),
        Arguments.of("upper-case hexadecimal entity marker", "page.html", "<p>if (a &#X3c; b &&  \"x\u00e9\") { return 'quux'; }</p>"),
        Arguments.of("entities twice over", "page.html", "<p>" + layered(SECRET, 2) + "</p>"),
        Arguments.of("four layers of entities", "page.html", "<p>" + layered(SECRET, 4) + "</p>"),
        Arguments.of("percent encoding in a link", "page.html", "<a href=\"/s?q=" + percentEncode(SECRET) + "\">x</a>"),
        Arguments.of("percent encoding twice", "page.html", "<a href=\"/s?q=" + percentEncode(percentEncode(SECRET)) + "\">x</a>"),
        Arguments.of("script unicode escapes", "app.js", "var s = \"" + unicodeEscapes(SECRET) + "\";"),
        Arguments.of("script hex escapes", "app.js", "var s = '" + hexEscapes(SECRET) + "';"),
        Arguments.of("script escapes twice", "app.js", "var s = \"" + unicodeEscapes(unicodeEscapes(SECRET)) + "\";"),
        Arguments.of("a JSON string", "data.json", "{\"t\":\"if (a < b && \\\"x\u00e9\\\") {\\n return 'quux'; }\"}"),
        Arguments.of("a JSON string with unicode escapes", "data.json", "{\"t\":\"if (a \\u003c b \\u0026\\u0026 \\\"x\\u00e9\\\") { return 'quux'; }\"}"),
        Arguments.of("NFD accents", "page.html", Normalizer.normalize(SECRET, Normalizer.Form.NFD)),
        Arguments.of("upper case", "page.html", SECRET.toUpperCase()),
        Arguments.of("title case words", "page.html", "If (A < B && \"X\u00c9\") { Return 'Quux'; }"),
        Arguments.of("extra whitespace and line breaks", "page.html", SECRET.replace(" ", " \n\t  ")),
        Arguments.of("full-width letters", "page.html", fullWidth(SECRET)),
        Arguments.of("split by markup", "page.html", "<p>if (a &lt; b &amp;&amp; <span class=\"s\">&quot;x\u00e9&quot;</span>) { <b>return</b> &#39;quux&#39;; }</p>"),
        Arguments.of("in a comment", "page.html", "<!-- " + SECRET + " -->"),
        Arguments.of("in an attribute", "page.html", "<img alt=\"if (a &lt; b &amp;&amp; &quot;x\u00e9&quot;) { return 'quux'; }\">"),
        Arguments.of("in a style rule", "style.css", "a::after { content: \"if (a < b && \\\"x\u00e9\\\") { return 'quux'; }\"; }"),
        Arguments.of("in a file of any name", "notes.txt", SECRET));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("hiddenForms")
  void aHintLineIsFoundInEveryFormOfTheOutput(String form, String file, String content) {
    assertThat(SpoilerAudit.normalise(SECRET).length()).isGreaterThanOrEqualTo(20);
    List<Violation> found = audit(file, content);
    assertThat(codes(found)).as(form).containsExactly("SPOILER_IN_OUTPUT");
    assertThat(found.get(0).file()).isEqualTo(Path.of(file));
  }

  @Test
  void aSecretInABinaryFileIsFoundToo() {
    byte[] header = {(byte) 0x89, 'P', 'N', 'G', 0, 0, (byte) 0xff, (byte) 0xfe};
    byte[] text = SECRET.getBytes(StandardCharsets.UTF_8);
    byte[] png = new byte[header.length + text.length];
    System.arraycopy(header, 0, png, 0, header.length);
    System.arraycopy(text, 0, png, header.length, text.length);
    assertThat(codes(SpoilerAudit.audit(Map.of("img/logo.png", png), List.of(SECRET), List.of()))).containsExactly("SPOILER_IN_OUTPUT");
  }

  @Test
  void textThatIsNotTheSecretIsNotReported() {
    String half = "if (a < b && \"x\u00e9\")";
    assertThat(audit("page.html", "<p>" + half + "</p>")).isEmpty();
    assertThat(audit("page.html", "<p>if (a &lt; b &amp;&amp; &quot;x\u00e9&quot;) { return 'quuz'; }</p>")).isEmpty();
    assertThat(audit("page.html", "<p>An ordinary page about arrays, with a < sign and 100% fine text.</p>")).isEmpty();
    assertThat(audit("page.html", "")).isEmpty();
  }

  @Test
  void aSecretSplitByATagWithNoWhitespaceIsFoundWhetherTheTagIsInvisibleOrALineBreak() {
    List<String> secrets = List.of("alpha beta gamma delta epsilon");
    assertThat(codes(SpoilerAudit.audit(files("p.html", "<p>al<wbr>pha beta gamma delta epsilon</p>"), secrets, List.of()))).containsExactly("SPOILER_IN_OUTPUT");
    assertThat(codes(SpoilerAudit.audit(files("p.html", "<p>alpha<br>beta<br/>gamma<br>delta<br>epsilon</p>"), secrets, List.of()))).containsExactly("SPOILER_IN_OUTPUT");
    assertThat(codes(SpoilerAudit.audit(files("p.html", "<p>alpha</p><p>beta</p><p>gamma</p><p>delta</p><p>epsilon</p>"), secrets, List.of()))).containsExactly("SPOILER_IN_OUTPUT");
  }

  @Test
  void aSecretThatTalksAboutEscapesIsFoundAsTheOutputEscapesIt() {
    // the hint line is about entities, so the right view is one layer of decoding, not all of them
    String aboutEntities = "Write &lt; and &amp; for the markup characters";
    assertThat(codes(SpoilerAudit.audit(files("p.html", "<p>" + layered(aboutEntities, 1) + "</p>"), List.of(aboutEntities), List.of()))).containsExactly("SPOILER_IN_OUTPUT");
    String aboutPercent = "Encode a space as %20 and a plus as %2B in the query";
    assertThat(codes(SpoilerAudit.audit(files("p.html", "<a href=\"/s?q=" + percentEncode(aboutPercent) + "\">x</a>"), List.of(aboutPercent), List.of()))).containsExactly("SPOILER_IN_OUTPUT");
    String aboutEscapes = "Type a backslash and u003c to write less-than in a string";
    assertThat(codes(SpoilerAudit.audit(files("p.js", "var s = \"" + unicodeEscapes("Type a backslash and u003c to write less-than in a string") + "\";"), List.of(aboutEscapes), List.of()))).containsExactly("SPOILER_IN_OUTPUT");
  }

  @Test
  void aLongEntityChainIsBoundedAndDoesNotHang() {
    String chain = "&" + "amp;".repeat(400) + "lt;";
    assertThat(audit("page.html", "<p>" + chain + " nothing to see</p>")).isEmpty();
  }

  // ---- what is a secret

  @Test
  void aLineThatAlsoAppearsInAPublishedSourceIsNotASecret() {
    List<String> sources = List.of("# README\n\nThe README says: " + SECRET + " and more.\n");
    assertThat(SpoilerAudit.audit(files("page.html", "<p>" + SECRET + "</p>"), List.of(SECRET), sources)).isEmpty();
  }

  @Test
  void aLineIsPublishedEvenIfTheSourceSpellsItWithEntitiesCaseOrOtherPunctuation() {
    for (String source :
        List.of(
            "text if (a &lt; b &amp;&amp; &quot;x&eacute;&quot;) { return &#39;quux&#39;; } text",
            "IF A B X\u00c9 RETURN QUUX",
            "if a, b; x\u00e9... return: quux",
            "%69f (a %3C b %26%26 %22x%C3%A9%22) { return %27quux%27; }")) {
      assertThat(SpoilerAudit.audit(files("page.html", "<p>" + SECRET + "</p>"), List.of(SECRET), List.of(source))).as(source).isEmpty();
    }
  }

  @Test
  void onlyAWholeLineIsSubtractedNotAPartOfIt() {
    List<String> sources = List.of("if (a < b && \"x\u00e9\") { return");
    assertThat(codes(SpoilerAudit.audit(files("page.html", "<p>" + SECRET + "</p>"), List.of(SECRET), sources))).containsExactly("SPOILER_IN_OUTPUT");
  }

  @Test
  void shortCommonLinesAreIgnoredAndTwentyNormalisedCharactersAreNot() {
    assertThat(SpoilerAudit.audit(files("p.html", "<p>Hint 1: use a loop</p>"), List.of("Hint 1:", "use a loop"), List.of())).isEmpty();
    String nineteen = "abcdefghi abcdefghi";
    String twenty = "abcdefghij abcdefghi";
    assertThat(SpoilerAudit.normalise(nineteen)).hasSize(19);
    assertThat(SpoilerAudit.normalise(twenty)).hasSize(20);
    assertThat(SpoilerAudit.audit(files("p.html", nineteen), List.of(nineteen), List.of())).isEmpty();
    assertThat(codes(SpoilerAudit.audit(files("p.html", twenty), List.of(twenty), List.of()))).containsExactly("SPOILER_IN_OUTPUT");
  }

  @Test
  void blankSecretsAndNoSecretsAndNoFilesAreFine() {
    assertThat(SpoilerAudit.audit(files("p.html", "anything at all"), List.of("", "   ", "---"), List.of())).isEmpty();
    assertThat(SpoilerAudit.audit(files("p.html", "anything at all"), List.of(), List.of())).isEmpty();
    assertThat(SpoilerAudit.audit(Map.of(), List.of(SECRET), List.of())).isEmpty();
  }

  // ---- how it is reported

  @Test
  void aViolationNamesTheOutputFileAndWhereTheSecretCameFromAndNeverQuotesIt() {
    List<SpoilerAudit.Secret> secrets = List.of(new SpoilerAudit.Secret(SECRET, UNIT + "/hints/1.md:3"));
    List<Violation> found = SpoilerAudit.audit(files("docs/a.html", "<p>" + SECRET + "</p>"), secrets, List.of(), List.of());
    assertThat(found).hasSize(1);
    Violation v = found.get(0);
    assertThat(v.code()).isEqualTo("SPOILER_IN_OUTPUT");
    assertThat(v.file()).isEqualTo(Path.of("docs/a.html"));
    assertThat(v.message()).contains(UNIT + "/hints/1.md:3").contains("hint or reference-solution");
    assertThat(v.message()).doesNotContain("quux").doesNotContain(SECRET);
  }

  @Test
  void oneViolationPerFileAndSecretWhateverTheNumberOfFormsAndPlaces() {
    String twice = "<p>" + SECRET + "</p><p>" + SECRET.toUpperCase() + "</p><!-- " + SECRET + " -->";
    assertThat(audit("page.html", twice)).hasSize(1);
    Map<String, byte[]> two = new LinkedHashMap<>();
    two.put("b.html", twice.getBytes(StandardCharsets.UTF_8));
    two.put("a.html", twice.getBytes(StandardCharsets.UTF_8));
    assertThat(SpoilerAudit.audit(two, List.of(SECRET), List.of())).extracting(v -> v.file().toString()).containsExactly("a.html", "b.html");
    String other = "Walk the array from the end towards the start";
    List<Violation> both = SpoilerAudit.audit(files("c.html", "<p>" + SECRET + " " + other + "</p>"), List.of(SECRET, other), List.of());
    assertThat(both).hasSize(2);
  }

  @Test
  void theReportIsSortedAndDoesNotDependOnTheOrderOfTheInput() {
    Map<String, byte[]> files = new LinkedHashMap<>();
    for (String name : List.of("z.html", "docs/m.html", "a.js", "docs/a.html")) {
      files.put(name, SECRET.getBytes(StandardCharsets.UTF_8));
    }
    List<Violation> found = SpoilerAudit.audit(files, List.of(SECRET), List.of());
    assertThat(found).extracting(v -> v.file().toString()).containsExactly("a.js", "docs/a.html", "docs/m.html", "z.html");
    List<String> reversed = new ArrayList<>(files.keySet());
    java.util.Collections.reverse(reversed);
    Map<String, byte[]> again = new LinkedHashMap<>();
    reversed.forEach(k -> again.put(k, files.get(k)));
    assertThat(SpoilerAudit.audit(again, List.of(SECRET), List.of())).isEqualTo(found);
  }

  @Test
  void theViolationsOfOneFileAreSortedByCodeThenMessageNotByTheOrderOfTheSecrets() {
    List<SpoilerAudit.Secret> secrets =
        List.of(new SpoilerAudit.Secret("second secret line of the repository", "b.md:1"), new SpoilerAudit.Secret("first secret line of the repository", "a.md:1"), new SpoilerAudit.Secret("zanzibarquux", "c.md:1"));
    String page = "second secret line of the repository / first secret line of the repository";
    List<Violation> found = SpoilerAudit.audit(files("search-index.js", index(page, "zanzibarquux")), secrets, List.of(), List.of());
    assertThat(found).extracting(Violation::code).containsExactly("SPOILER_INDEX_TERM", "SPOILER_IN_OUTPUT", "SPOILER_IN_OUTPUT");
    assertThat(found.get(1).message()).contains("a.md:1");
    assertThat(found.get(2).message()).contains("b.md:1");
  }

  // ---- the search index

  private static String index(String titleJson, String... terms) {
    String quoted = String.join(",", Stream.of(terms).map(t -> "\"" + t + "\"").toList());
    return "window.LAB_SEARCH={\"v\":1,\"pages\":[{\"u\":\"docs/a.html\",\"t\":\"" + titleJson + "\",\"b\":\"Docs\"}],\"terms\":[" + quoted + "],\"postings\":[]};\n";
  }

  @Test
  void aSecretInAnIndexTitleIsFoundEvenWhenTheScriptHidesItBehindJsonEscapes() {
    String escaped = unicodeEscapes(SECRET);
    List<Violation> found = audit("search-index.js", index(escaped, "array"));
    assertThat(codes(found)).containsExactly("SPOILER_IN_OUTPUT");
    assertThat(codes(audit("search-index.js", index(SECRET.replace("\"", "\\\"").replace("'", "'"), "array")))).containsExactly("SPOILER_IN_OUTPUT");
  }

  @Test
  void anIndexIsRecognisedByItsContentWhateverItsNameIs() {
    assertThat(codes(audit("assets/idx.js", index(unicodeEscapes(SECRET), "array")))).containsExactly("SPOILER_IN_OUTPUT");
  }

  @Test
  void anIndexUnderAnotherNameGetsTheTermCheckAndTheReadabilityCheckToo() {
    List<SpoilerAudit.Secret> secrets = List.of(new SpoilerAudit.Secret("Use zanzibarquux here.", "hints/1.md:1"));
    List<Violation> found = SpoilerAudit.audit(files("assets/idx.js", index("Arrays", "zanzibarquux")), secrets, List.of("# Arrays"), List.of());
    assertThat(codes(found)).containsExactly("SPOILER_INDEX_TERM");
    assertThat(codes(audit("assets/idx.js", "window.LAB_SEARCH={\"v\":1,"))).containsExactly("SPOILER_INDEX_UNREADABLE");
  }

  @Test
  void aCleanIndexHasNoViolation() {
    assertThat(audit("search-index.js", index("Arrays", "array", "arrays", "sum"))).isEmpty();
  }

  @Test
  void aFileCalledSearchIndexInAnyDirectoryIsTheIndex() {
    assertThat(codes(audit("assets/search-index.js", "not an index"))).containsExactly("SPOILER_INDEX_UNREADABLE");
    assertThat(codes(audit("my-search-index.js", "not an index"))).isEmpty();
  }

  @Test
  void anIndexThatCannotBeReadIsAViolationBecauseItCannotBeChecked() {
    for (String broken : List.of("window.LAB_SEARCH={\"v\":1,\"pages\":[", "var x = 1;", "window.LAB_SEARCH={\"v\":1};alert(1);", "window.LAB_SEARCH=;")) {
      List<Violation> found = audit("search-index.js", broken);
      assertThat(codes(found)).as(broken).containsExactly("SPOILER_INDEX_UNREADABLE");
      assertThat(found.get(0).file()).isEqualTo(Path.of("search-index.js"));
    }
  }

  private static List<Violation> terms(List<String> secretLines, List<String> sources, List<String> paths, String... terms) {
    List<SpoilerAudit.Secret> secrets = new ArrayList<>();
    for (int i = 0; i < secretLines.size(); i++) {
      secrets.add(new SpoilerAudit.Secret(secretLines.get(i), "hints/" + (i + 1) + ".md:1"));
    }
    return SpoilerAudit.audit(files("search-index.js", index("Arrays", terms)), secrets, sources, paths);
  }

  @Test
  void aDistinctiveHintWordIsNeverAnIndexTerm() {
    List<Violation> found = terms(List.of("Use zanzibarquux here."), List.of("# Arrays\n\nThe sum of an array."), List.of(), "array", "zanzibarquux");
    assertThat(codes(found)).containsExactly("SPOILER_INDEX_TERM");
    assertThat(found.get(0).file()).isEqualTo(Path.of("search-index.js"));
    assertThat(found.get(0).message()).contains("hints/1.md:1").doesNotContain("zanzibarquux");
  }

  @Test
  void theCamelCaseWholeIsDistinctiveButItsPublishedPartsAreNot() {
    List<String> hint = List.of("Call hintOnlyHelper() before the loop.");
    List<String> sources = List.of("# Arrays\n\nA helper that is used only when needed, called before the loop.");
    assertThat(codes(terms(hint, sources, List.of(), "hintonlyhelper"))).containsExactly("SPOILER_INDEX_TERM");
    // the parts "only" and "helper" occur in the published text, so they are not distinctive
    assertThat(terms(hint, sources, List.of(), "helper", "only", "before", "loop")).isEmpty();
  }

  @Test
  void aWordOfAPublishedSourceIsNotDistinctive() {
    assertThat(terms(List.of("Use zanzibarquux here."), List.of("# Notes\n\nThe zanzibarquux is a public word."), List.of(), "zanzibarquux")).isEmpty();
  }

  @Test
  void aWordInAPathThatCanBeShownIsNotALeakButAWordOfTheContentIs() {
    List<String> hint = List.of("Walk the traversal order and use zanzibarquux.");
    List<String> sources = List.of("# Arrays\n\nWalk the order.");
    List<String> paths = List.of("curriculum/020-data/010-foundation/020-traversal/hints/1.md");
    assertThat(terms(hint, sources, List.of(), "traversal")).extracting(Violation::code).containsExactly("SPOILER_INDEX_TERM");
    assertThat(terms(hint, sources, paths, "traversal", "hints")).isEmpty();
    // the exemption is for path tokens only: a word of the content stays a leak
    assertThat(terms(hint, sources, paths, "zanzibarquux")).extracting(Violation::code).containsExactly("SPOILER_INDEX_TERM");
  }

  @Test
  void aShortHintLineStillContributesItsWords() {
    assertThat(terms(List.of("Sentinel."), List.of("# Arrays"), List.of(), "sentinel")).extracting(Violation::code).containsExactly("SPOILER_INDEX_TERM");
  }

  @Test
  void aTermMustEqualTheWordNotMerelyStartWithIt() {
    assertThat(terms(List.of("Use zanzibarquux here."), List.of("# Arrays"), List.of(), "zanzibar", "zanzibarquuxes")).isEmpty();
  }

  @Test
  void oneViolationPerOriginNoMatterHowManyOfItsWordsAreTerms() {
    List<Violation> found = terms(List.of("alphaquux betaquux", "gammaquux"), List.of("# Arrays"), List.of(), "alphaquux", "betaquux", "gammaquux");
    assertThat(found).hasSize(2);
    assertThat(found).extracting(Violation::message).anySatisfy(m -> assertThat(m).contains("hints/1.md:1").contains("2 terms"));
    assertThat(found).extracting(Violation::message).anySatisfy(m -> assertThat(m).contains("hints/2.md:1").contains("1 term"));
  }

  @Test
  void theTermCheckLooksAtTheTermsOnlyNotAtTheTitles() {
    String idx = index("zanzibarquux title", "array");
    List<SpoilerAudit.Secret> secrets = List.of(new SpoilerAudit.Secret("Use zanzibarquux here.", "hints/1.md:1"));
    assertThat(SpoilerAudit.audit(files("search-index.js", idx), secrets, List.of("# Arrays"), List.of())).isEmpty();
  }

  @Test
  void termsOfAnotherScriptAreNotTheIndex() {
    String script = "var terms = [\"zanzibarquux\"];";
    List<SpoilerAudit.Secret> secrets = List.of(new SpoilerAudit.Secret("Use zanzibarquux here.", "hints/1.md:1"));
    assertThat(SpoilerAudit.audit(files("app.js", script), secrets, List.of("# Arrays"), List.of())).isEmpty();
  }

  // ---- size

  @Test
  @Timeout(120)
  void manySecretsAndALargeOutputAreScannedInOneLinearPass() {
    Random random = new Random(42);
    String[] lexicon = new String[600];
    for (int i = 0; i < lexicon.length; i++) {
      lexicon[i] = "w" + Integer.toString(i * 7919 + 13, 36);
    }
    List<String> secrets = new ArrayList<>();
    for (int i = 0; i < 3000; i++) {
      StringBuilder line = new StringBuilder();
      for (int w = 0; w < 7; w++) {
        line.append(lexicon[random.nextInt(lexicon.length)]).append(' ');
      }
      secrets.add(line.toString() + "secret" + i);
    }
    StringBuilder page = new StringBuilder("<html><body>");
    while (page.length() < 8_000_000) {
      page.append("<p>").append(lexicon[random.nextInt(lexicon.length)]).append(' ').append(lexicon[random.nextInt(lexicon.length)]).append("</p>\n");
    }
    page.append("<p>").append(secrets.get(1234)).append("</p></body></html>");
    List<Violation> found = SpoilerAudit.audit(files("big.html", page.toString()), secrets, List.of());
    assertThat(found).hasSize(1);
  }

  // ---- a repository on disk

  private RepoFixture repoWithHintsAndOverlay() throws IOException {
    RepoFixture repo = RepoFixture.create(tmp.resolve("repo")).unit("U-1", "010-d/010-foundation/010-t/010-s/010-u", "hints/");
    repo.write(UNIT + "/hints/1.md", "Hint 1: Walk the array from the end towards the start while swapping pairs.\n");
    repo.write("modules/m/src/main/java/fixture/pkg/X.java", "package fixture.pkg;\npublic final class X {\n  public static int sum(int[] values) {\n    throw new NotImplementedYet();\n  }\n}\n");
    repo.write(
        "reference-solutions/m/src/main/java/fixture/pkg/X.java",
        "package fixture.pkg;\npublic final class X {\n  public static int sum(int[] values) {\n    return java.util.Arrays.stream(values).sum();\n  }\n}\n");
    return repo;
  }

  private Path output(String name, String content) throws IOException {
    Path out = tmp.resolve("out");
    Path file = out.resolve(name);
    Files.createDirectories(file.getParent());
    Files.writeString(file, content, StandardCharsets.UTF_8);
    return out;
  }

  @Test
  void aHintLineInAnOutputDirectoryIsFoundAndAttributedToItsFileAndLine() throws IOException {
    RepoFixture repo = repoWithHintsAndOverlay();
    Path out = output("docs/a.html", "<p>Hint 1: Walk the array from the end towards the start while swapping pairs.</p>".replace("Hint 1:", "Hint&nbsp;1:").replace("Walk", "WALK"));
    List<Violation> found = SpoilerAudit.auditDirectory(out, repo.root(), repo.tracked(), repo.load().units());
    assertThat(codes(found)).containsExactly("SPOILER_IN_OUTPUT");
    assertThat(found.get(0).file()).isEqualTo(Path.of("docs/a.html"));
    assertThat(found.get(0).message()).contains(UNIT + "/hints/1.md:1");
  }

  @Test
  void aReferenceOnlyLineIsFoundAndTheSharedSignatureIsNot() throws IOException {
    RepoFixture repo = repoWithHintsAndOverlay();
    Path signatureOnly = output("docs/a.html", "<pre>public static int sum(int[] values) {</pre><pre>package fixture.pkg;</pre>");
    assertThat(SpoilerAudit.auditDirectory(signatureOnly, repo.root(), repo.tracked(), repo.load().units())).isEmpty();
    Files.writeString(signatureOnly.resolve("docs/b.html"), "<pre>return java.util.Arrays.stream(values).sum();</pre>");
    List<Violation> found = SpoilerAudit.auditDirectory(signatureOnly, repo.root(), repo.tracked(), repo.load().units());
    assertThat(codes(found)).containsExactly("SPOILER_IN_OUTPUT");
    assertThat(found.get(0).file()).isEqualTo(Path.of("docs/b.html"));
    assertThat(found.get(0).message()).contains("reference-solutions/m/src/main/java/fixture/pkg/X.java:4");
  }

  @Test
  void aHintLineQuotedInAPublishedReadmeIsNotALeak() throws IOException {
    RepoFixture repo = repoWithHintsAndOverlay();
    repo.write("docs/quote.md", "# Quote\n\nA teacher once said: Walk the array from the end towards the start while swapping pairs.\n");
    Path out = output("docs/quote.html", "<p>A teacher once said: Walk the array from the end towards the start while swapping pairs.</p>");
    assertThat(SpoilerAudit.auditDirectory(out, repo.root(), repo.tracked(), repo.load().units())).isEmpty();
  }

  @Test
  void aCleanOutputDirectoryHasNoViolations() throws IOException {
    RepoFixture repo = repoWithHintsAndOverlay();
    Path out = output("index.html", "<h1>Fixture</h1><p>The start page.</p>");
    Files.createDirectories(out.resolve("empty-dir"));
    assertThat(SpoilerAudit.auditDirectory(out, repo.root(), repo.tracked(), repo.load().units())).isEmpty();
  }
}

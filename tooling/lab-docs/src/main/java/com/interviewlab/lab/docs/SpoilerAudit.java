package com.interviewlab.lab.docs;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Proves that no hint and no reference solution is in the generated site, in any form (Phase 5, Task 6,
 * F-023 item 8). The audit works on a set of output files and on the secrets taken from the repository, so
 * it does not depend on how the site was built.
 *
 * <h2>Secrets</h2>
 *
 * A secret is a line of a hint file, or a line of a reference overlay file that is not in the starter at
 * the same path ({@link SpoilerAuditSecrets}). A line is compared in its normalised form ({@link
 * #normalise}) and counts only if that form has at least {@value #MIN_SECRET_LENGTH} characters, so
 * "Hint 1:" is ignored. A line whose normalised form also occurs in a published source is dropped: a hint
 * that quotes a README sentence is not a leak, because the sentence is published anyway.
 *
 * <h2>What is searched</h2>
 *
 * Each output file (whatever its type: an image can carry text too) is turned into several <em>views</em>,
 * and each view is normalised and searched for every secret at once. The views are the combinations of:
 * the text as it is, with each tag removed, and with each tag replaced by a space (so a secret split by
 * markup is whole again, whether or not the tag stood for a space); and of every subset of the three
 * decodings, HTML character references (named, decimal, hexadecimal), percent encoding, and script and
 * JSON string escapes, each repeated until nothing changes (at most {@value #MAX_DECODE_LAYERS} layers).
 * Normalising is Unicode NFKC, case folding, and collapsing every run of characters that are not letters
 * or digits to one space, so case, accents, full-width letters, and whitespace cannot hide a line. Base64,
 * compression, and ciphers are not undone: an accident cannot produce them.
 *
 * <h2>The search index</h2>
 *
 * The index ({@code window.LAB_SEARCH=<json>;}) is checked twice more. Its strings are read by a JSON
 * parser, which is exact where guessing at escapes is not, and searched as another view (for this file the
 * script-escape decoding is left to the parser; a file that is not exactly that shape is a violation,
 * because it cannot be checked). And its terms are compared with the <em>distinctive words</em> of the
 * secrets: every word of a hint line or a reference-only line (of any length) that is in no published
 * source and in no path the site may show. A distinctive word must not be an index term. Words in a path
 * are exempt, as the decision in {@link SearchIndex} says: a page that links to {@code
 * curriculum/x/hints/1.md} shows that path, and its tokens are not hint content.
 *
 * <p>Violations never quote a secret: the audit's output may reach a learner's terminal, so it names the
 * output file and the file and line the secret came from.
 */
final class SpoilerAudit {

  /** A secret line and where it came from, such as {@code curriculum/x/hints/1.md:3}. */
  record Secret(String text, String origin) {}

  /** A secret must be at least this many characters long once normalised. */
  static final int MIN_SECRET_LENGTH = 20;

  /** How many layers of one kind of encoding are undone. */
  static final int MAX_DECODE_LAYERS = 5;

  private static final String INDEX_PREFIX = "window.LAB_SEARCH=";
  private static final int HTML = 1;
  private static final int PERCENT = 2;
  private static final int SCRIPT = 4;
  private static final ObjectMapper JSON = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

  private SpoilerAudit() {}

  /**
   * The comparison form of a text: NFKC, case folded, and every run of non-letters and non-digits turned into
   * one space, with no space at either end. Case folding is upper-casing then lower-casing, which maps
   * sharp s to "ss" and every sigma to one form (a mutant that replaced final sigma by hand survived,
   * because the round trip already does it).
   */
  static String normalise(String text) {
    String folded = Normalizer.normalize(text, Normalizer.Form.NFKC).toUpperCase(Locale.ROOT).toLowerCase(Locale.ROOT);
    StringBuilder out = new StringBuilder(folded.length());
    boolean separator = false;
    for (int i = 0; i < folded.length(); ) {
      int cp = folded.codePointAt(i);
      i += Character.charCount(cp);
      if (Character.isLetterOrDigit(cp)) {
        if (separator && out.length() > 0) {
          out.append(' ');
        }
        separator = false;
        out.appendCodePoint(cp);
      } else {
        separator = true;
      }
    }
    return out.toString();
  }

  /** As {@link #audit(Map, List, Collection, Collection)} with the secret lines as plain text and no paths to exempt. */
  static List<Violation> audit(Map<String, byte[]> outputFiles, Collection<String> secretLines, Collection<String> publishedSourceTexts) {
    List<Secret> secrets = new ArrayList<>();
    for (String line : secretLines) {
      secrets.add(new Secret(line, "secret line " + (secrets.size() + 1)));
    }
    return audit(outputFiles, secrets, publishedSourceTexts, List.of());
  }

  /**
   * Checks the output files for the secrets.
   *
   * @param outputFiles the bytes of each output file, by path relative to the site root
   * @param secrets every hint line and reference-only line, with where each came from
   * @param publishedSourceTexts the text of every published source, which a secret may not be part of
   * @param visiblePaths repository paths the site may show as text; their words are not index leaks
   * @return violations sorted by file, code, then message; each file path is relative to the site root
   */
  static List<Violation> audit(Map<String, byte[]> outputFiles, List<Secret> secrets, Collection<String> publishedSourceTexts, Collection<String> visiblePaths) {
    Map<String, String> originByLine = activeSecrets(secrets, publishedSourceTexts);
    List<String> lines = new ArrayList<>(originByLine.keySet());
    SpoilerAuditMatcher matcher = new SpoilerAuditMatcher(lines);
    Map<String, String> distinctive = distinctiveWords(secrets, publishedSourceTexts, visiblePaths);

    List<Violation> violations = new ArrayList<>();
    for (Map.Entry<String, byte[]> entry : new TreeMap<>(outputFiles).entrySet()) {
      String name = entry.getKey();
      Path file = Path.of(name);
      String text = new String(entry.getValue(), StandardCharsets.UTF_8);

      ParsedIndex index = null;
      if (looksLikeIndex(name, text)) {
        index = parseIndex(text);
        if (index == null) {
          violations.add(new Violation("SPOILER_INDEX_UNREADABLE", file, "this file is the search index but is not exactly `window.LAB_SEARCH=<json>;`, so its strings and terms could not be checked for spoilers: fix the generator that writes it"));
        }
      }

      SortedSet<Integer> hits = new TreeSet<>();
      for (String view : views(text, index == null)) {
        hits.addAll(matcher.findAll(normalise(view)));
      }
      if (index != null) {
        for (String view : views(String.join("\n", index.strings()), true)) {
          hits.addAll(matcher.findAll(normalise(view)));
        }
        violations.addAll(termViolations(file, index.terms(), distinctive));
      }
      for (int hit : hits) {
        violations.add(
            new Violation(
                "SPOILER_IN_OUTPUT",
                file,
                "the output contains the text of "
                    + originByLine.get(lines.get(hit))
                    + " (after decoding and normalising it), which is hint or reference-solution text: find which page or generator step publishes it and stop it (a line that is also published text in a source page is not treated as a secret)"));
      }
    }
    violations.sort(Comparator.comparing((Violation v) -> v.file().toString()).thenComparing(Violation::code).thenComparing(Violation::message));
    return List.copyOf(violations);
  }

  /** Reads every file under {@code outputDir} (symbolic links and directories are not read) and audits it against the repository. */
  static List<Violation> auditDirectory(Path outputDir, Path repoRoot, TrackedFiles tracked, List<LoadedUnit> units) throws IOException {
    SpoilerAuditSecrets.Collected collected = SpoilerAuditSecrets.collect(repoRoot, tracked, units);
    return audit(readOutput(outputDir), collected.secrets(), collected.publishedSourceTexts(), collected.visiblePaths());
  }

  /** The bytes of every regular file under {@code dir}, by {@code /}-separated path relative to it. */
  static Map<String, byte[]> readOutput(Path dir) throws IOException {
    Map<String, byte[]> files = new TreeMap<>();
    Files.walkFileTree(
        dir,
        new SimpleFileVisitor<>() {
          @Override
          public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
            if (attrs.isRegularFile() && !Files.isSymbolicLink(file)) {
              files.put(slashed(dir.relativize(file)), Files.readAllBytes(file));
            }
            return FileVisitResult.CONTINUE;
          }
        });
    return files;
  }

  private static String slashed(Path relative) {
    StringBuilder b = new StringBuilder();
    for (Path part : relative) {
      if (b.length() > 0) {
        b.append('/');
      }
      b.append(part);
    }
    return b.toString();
  }

  // ---- secrets

  /**
   * The normalised secret lines that count, each with the origin of the first secret that has it: long
   * enough, and not also in a published source.
   */
  static Map<String, String> activeSecrets(List<Secret> secrets, Collection<String> publishedSourceTexts) {
    Map<String, String> byLine = new LinkedHashMap<>();
    for (Secret secret : secrets) {
      String line = normalise(secret.text());
      if (line.codePointCount(0, line.length()) >= MIN_SECRET_LENGTH) {
        byLine.putIfAbsent(line, secret.origin());
      }
    }
    if (byLine.isEmpty() || publishedSourceTexts.isEmpty()) {
      return byLine;
    }
    List<String> lines = new ArrayList<>(byLine.keySet());
    SpoilerAuditMatcher matcher = new SpoilerAuditMatcher(lines);
    Set<Integer> published = new HashSet<>();
    for (String source : publishedSourceTexts) {
      for (String view : views(source, true)) {
        published.addAll(matcher.findAll(normalise(view)));
      }
    }
    for (int index : published) {
      byLine.remove(lines.get(index));
    }
    return byLine;
  }

  /** Words (as the search index tokenises them) of the secrets that are in no published source and no visible path, with their origin. */
  static Map<String, String> distinctiveWords(List<Secret> secrets, Collection<String> publishedSourceTexts, Collection<String> visiblePaths) {
    Set<String> known = new HashSet<>();
    for (String source : publishedSourceTexts) {
      known.addAll(SearchIndex.tokens(source));
    }
    for (String path : visiblePaths) {
      known.addAll(SearchIndex.tokens(path));
    }
    Map<String, String> distinctive = new TreeMap<>();
    for (Secret secret : secrets) {
      for (String word : SearchIndex.tokens(secret.text())) {
        if (!known.contains(word)) {
          distinctive.putIfAbsent(word, secret.origin());
        }
      }
    }
    return distinctive;
  }

  // ---- views

  /**
   * The texts a file is searched as: the text, with tags removed, and with tags turned into spaces, each
   * with every subset of the decodings applied, one layer at a time until nothing changes. Every layer is
   * a view of its own, because a secret that itself talks about escapes (a hint about {@code &lt;}) is
   * matched by the layer that undoes exactly the escaping the output added, not by a deeper one. Equal
   * views are kept once.
   */
  static Set<String> views(String text, boolean decodeScriptEscapes) {
    Set<String> bases = new LinkedHashSet<>();
    bases.add(text);
    bases.add(SpoilerAuditDecoding.stripTags(text, ""));
    bases.add(SpoilerAuditDecoding.stripTags(text, " "));
    Set<String> views = new LinkedHashSet<>();
    for (String base : bases) {
      for (int decodings = 0; decodings < 8; decodings++) {
        if (decodeScriptEscapes || (decodings & SCRIPT) == 0) {
          decodeLayers(base, decodings, views);
        }
      }
    }
    return views;
  }

  /** Adds {@code text} and each further layer of decoding with the given set of decoders, until a layer changes nothing. */
  private static void decodeLayers(String text, int decodings, Set<String> views) {
    String current = text;
    views.add(current);
    for (int layer = 0; layer < MAX_DECODE_LAYERS; layer++) {
      String next = current;
      if ((decodings & HTML) != 0) {
        next = SpoilerAuditDecoding.htmlEntities(next);
      }
      if ((decodings & PERCENT) != 0) {
        next = SpoilerAuditDecoding.percent(next);
      }
      if ((decodings & SCRIPT) != 0) {
        next = SpoilerAuditDecoding.scriptEscapes(next);
      }
      if (next.equals(current)) {
        break;
      }
      current = next;
      views.add(current);
    }
  }

  // ---- the search index

  /** The index as a JSON parser reads it: every string value, and the terms. */
  private record ParsedIndex(List<String> strings, List<String> terms) {}

  private static boolean looksLikeIndex(String name, String text) {
    return name.equals("search-index.js") || name.endsWith("/search-index.js") || text.startsWith(INDEX_PREFIX);
  }

  /** The strings and terms of the index, or {@code null} if the file is not exactly {@code window.LAB_SEARCH=<json object>;}. */
  private static ParsedIndex parseIndex(String text) {
    if (!text.startsWith(INDEX_PREFIX)) {
      return null;
    }
    String body = text.substring(INDEX_PREFIX.length()).stripTrailing();
    if (!body.endsWith(";")) {
      return null;
    }
    try {
      JsonNode root = JSON.readTree(body.substring(0, body.length() - 1));
      if (root == null || !root.isObject()) {
        return null;
      }
      List<String> strings = new ArrayList<>();
      collectStrings(root, strings);
      List<String> terms = new ArrayList<>();
      JsonNode termNodes = root.get("terms");
      if (termNodes != null && termNodes.isArray()) {
        for (JsonNode term : termNodes) {
          if (term.isTextual()) {
            terms.add(term.asText());
          }
        }
      }
      return new ParsedIndex(strings, terms);
    } catch (IOException e) {
      return null;
    }
  }

  private static void collectStrings(JsonNode node, List<String> out) {
    if (node.isTextual()) {
      out.add(node.asText());
    }
    for (JsonNode child : node) {
      collectStrings(child, out);
    }
  }

  /** One violation per origin that has words among the index terms. */
  private static List<Violation> termViolations(Path file, List<String> terms, Map<String, String> distinctive) {
    Map<String, Integer> byOrigin = new TreeMap<>();
    for (String term : new TreeSet<>(terms)) {
      String origin = distinctive.get(term);
      if (origin != null) {
        byOrigin.merge(origin, 1, Integer::sum);
      }
    }
    List<Violation> violations = new ArrayList<>();
    for (Map.Entry<String, Integer> entry : byOrigin.entrySet()) {
      int count = entry.getValue();
      violations.add(
          new Violation(
              "SPOILER_INDEX_TERM",
              file,
              "the search index has " + count + " term" + (count == 1 ? "" : "s") + " that occur only in " + entry.getKey()
                  + ", which is hint or reference-solution text: a hint word must not be searchable, so find which page or generator step indexes it"));
    }
    return violations;
  }
}

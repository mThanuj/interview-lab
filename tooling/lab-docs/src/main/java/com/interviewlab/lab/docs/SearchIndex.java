package com.interviewlab.lab.docs;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The search index of the portal and the reference for how it is queried (Phase 5, Task 5, amended by
 * Independent Review 007). {@code search.js} mirrors this class, and {@code SearchScriptContractTest}
 * compares the two.
 *
 * <h2>What is indexed</h2>
 *
 * The index is built from {@link SearchDocument}s only: the title, the headings, and the plain text of
 * each published page. Hints, templates, and reference solutions are not pages, so they are never passed
 * in, and nothing here reads a file.
 *
 * <p><b>Decision on the path shown for a link to an excluded file (Gap 2).</b> A page that links to
 * {@code curriculum/x/hints/1.md} shows that path as a code span, so its tokens ({@code curriculum},
 * {@code hints}, {@code md}) are part of the page's text and are index terms. That is allowed: a path
 * names a location, it is not hint content. What must never happen is that a token that comes only from
 * the content of an excluded file becomes a term, and {@code SearchIndexTest} proves it with a word that
 * exists only inside a hint that a page links to. {@code SpoilerAudit} must treat path tokens the same
 * way: a term that is a token of a path shown on a page is not a leak.
 *
 * <h2>Tokens</h2>
 *
 * The text is put in Unicode NFC form and split on every character that is not a Unicode letter or
 * digit. A piece of two or more characters is a token, lower-cased. A piece with a lower-case to
 * upper-case or a letter to digit boundary also yields its parts, so {@code sumRange} gives
 * {@code sumrange}, {@code sum}, {@code range}, and {@code DS-ARRAY-001} gives {@code ds}, {@code array},
 * {@code 001}.
 *
 * <h2>Scoring</h2>
 *
 * A term's score on a page is 8 if it is in the title, plus 4 if it is in a heading, plus the number of
 * times it is in the text (at most 5). A query is tokenised the same way. Each query token matches every
 * term it is a prefix of; its score for a page is the best score of those terms on the page, doubled if
 * the term equals the token. A page matches when every token scores; its score is the sum. Hits are ordered
 * by score, highest first, then by navigation order.
 */
final class SearchIndex {

  /** The version of the index format; {@code search.js} refuses an index of another version. */
  static final int VERSION = 1;

  /** Above this many bytes the index is a candidate for sharding, and the build warns. */
  static final long WARN_BYTES = 5L * 1024 * 1024;

  private static final int TITLE = 8;
  private static final int HEADING = 4;
  private static final int BODY_CAP = 5;
  private static final String SCRIPT_PREFIX = "window.LAB_SEARCH=";

  /** One result: where, what it is called, where it sits, and how well it matched. */
  record Hit(String url, String title, String breadcrumb, int score) {}

  private final List<SearchDocument> documents;
  private final List<String> terms;
  /** For each term, the pairs (page index, score) in page order, flattened. */
  private final List<int[]> postings;

  private SearchIndex(List<SearchDocument> documents, List<String> terms, List<int[]> postings) {
    this.documents = documents;
    this.terms = terms;
    this.postings = postings;
  }

  /** Builds the index; the documents are in navigation order, which is the order of equal scores. */
  static SearchIndex build(List<SearchDocument> documentsInNavigationOrder) {
    List<SearchDocument> documents = List.copyOf(documentsInNavigationOrder);
    Set<String> seen = new HashSet<>();
    for (SearchDocument document : documents) {
      if (!seen.add(document.url())) {
        throw new IllegalArgumentException("two search documents have the same url: " + document.url());
      }
    }
    // term -> (page -> score); both sorted, so the output is deterministic.
    Map<String, Map<Integer, Integer>> byTerm = new TreeMap<>();
    for (int page = 0; page < documents.size(); page++) {
      SearchDocument document = documents.get(page);
      Set<String> inTitle = new HashSet<>(tokens(document.title()));
      Set<String> inHeadings = new HashSet<>();
      for (String heading : document.headings()) {
        inHeadings.addAll(tokens(heading));
      }
      Map<String, Integer> inBody = new HashMap<>();
      for (String token : tokens(document.text())) {
        inBody.merge(token, 1, Integer::sum);
      }
      Set<String> all = new HashSet<>(inTitle);
      all.addAll(inHeadings);
      all.addAll(inBody.keySet());
      for (String term : all) {
        int score = (inTitle.contains(term) ? TITLE : 0) + (inHeadings.contains(term) ? HEADING : 0) + Math.min(inBody.getOrDefault(term, 0), BODY_CAP);
        byTerm.computeIfAbsent(term, t -> new TreeMap<>()).put(page, score);
      }
    }
    List<String> terms = new ArrayList<>(byTerm.keySet());
    List<int[]> postings = new ArrayList<>();
    for (Map<Integer, Integer> pages : byTerm.values()) {
      int[] flat = new int[pages.size() * 2];
      int at = 0;
      for (Map.Entry<Integer, Integer> entry : pages.entrySet()) {
        flat[at++] = entry.getKey();
        flat[at++] = entry.getValue();
      }
      postings.add(flat);
    }
    return new SearchIndex(documents, Collections.unmodifiableList(terms), Collections.unmodifiableList(postings));
  }

  /**
   * The tokens of a text, in order, with repeats. See the class description for the rules; this is the
   * reference that {@code search.js} must reproduce.
   */
  static List<String> tokens(String text) {
    String normalised = Normalizer.normalize(text, Normalizer.Form.NFC);
    List<String> out = new ArrayList<>();
    StringBuilder piece = new StringBuilder();
    for (int i = 0; i < normalised.length(); ) {
      int cp = normalised.codePointAt(i);
      i += Character.charCount(cp);
      if (isLetter(cp) || isDigit(cp)) {
        piece.appendCodePoint(cp);
      } else {
        flush(piece, out);
      }
    }
    flush(piece, out);
    return out;
  }

  private static void flush(StringBuilder piece, List<String> out) {
    if (piece.isEmpty()) {
      return;
    }
    String word = piece.toString();
    piece.setLength(0);
    addIfLongEnough(word, out);
    List<String> parts = new ArrayList<>();
    int start = 0;
    int previous = -1;
    for (int i = 0; i < word.length(); ) {
      int cp = word.codePointAt(i);
      if (previous >= 0 && boundary(previous, cp)) {
        parts.add(word.substring(start, i));
        start = i;
      }
      previous = cp;
      i += Character.charCount(cp);
    }
    parts.add(word.substring(start));
    if (parts.size() > 1) {
      for (String part : parts) {
        addIfLongEnough(part, out);
      }
    }
  }

  private static void addIfLongEnough(String word, List<String> out) {
    if (word.codePointCount(0, word.length()) >= 2) {
      out.add(word.toLowerCase(Locale.ROOT));
    }
  }

  private static boolean boundary(int previous, int current) {
    return (Character.getType(previous) == Character.LOWERCASE_LETTER && Character.getType(current) == Character.UPPERCASE_LETTER)
        || (isLetter(previous) && isDigit(current))
        || (isDigit(previous) && isLetter(current));
  }

  private static boolean isLetter(int cp) {
    return Character.isLetter(cp);
  }

  private static boolean isDigit(int cp) {
    return Character.getType(cp) == Character.DECIMAL_DIGIT_NUMBER;
  }

  /** The pages that match {@code query}, best first, at most {@code limit}. */
  List<Hit> query(String query, int limit) {
    List<String> tokens = tokens(query);
    if (tokens.isEmpty() || limit <= 0) {
      return List.of();
    }
    Map<Integer, Integer> total = null;
    for (String token : tokens) {
      Map<Integer, Integer> best = new HashMap<>();
      for (int i = firstAtLeast(token); i < terms.size() && terms.get(i).startsWith(token); i++) {
        int factor = terms.get(i).equals(token) ? 2 : 1;
        int[] posting = postings.get(i);
        for (int p = 0; p < posting.length; p += 2) {
          best.merge(posting[p], posting[p + 1] * factor, Math::max);
        }
      }
      if (total == null) {
        total = best;
      } else {
        Map<Integer, Integer> sum = new HashMap<>();
        for (Map.Entry<Integer, Integer> entry : total.entrySet()) {
          Integer score = best.get(entry.getKey());
          if (score != null) {
            sum.put(entry.getKey(), entry.getValue() + score);
          }
        }
        total = sum;
      }
      if (total.isEmpty()) {
        return List.of();
      }
    }
    List<Map.Entry<Integer, Integer>> ranked = new ArrayList<>(total.entrySet());
    ranked.sort((a, b) -> a.getValue().equals(b.getValue()) ? Integer.compare(a.getKey(), b.getKey()) : Integer.compare(b.getValue(), a.getValue()));
    List<Hit> hits = new ArrayList<>();
    for (Map.Entry<Integer, Integer> entry : ranked.subList(0, Math.min(limit, ranked.size()))) {
      SearchDocument document = documents.get(entry.getKey());
      hits.add(new Hit(document.url(), document.title(), document.breadcrumb(), entry.getValue()));
    }
    return hits;
  }

  /** The index of the first term that is not less than {@code token}. */
  private int firstAtLeast(String token) {
    int low = 0;
    int high = terms.size();
    while (low < high) {
      int middle = (low + high) >>> 1;
      if (terms.get(middle).compareTo(token) < 0) {
        low = middle + 1;
      } else {
        high = middle;
      }
    }
    return low;
  }

  /** The terms, sorted by code unit. */
  List<String> terms() {
    return terms;
  }

  /** For each term (same order as {@link #terms}), the pairs page index, score. */
  List<int[]> postings() {
    return postings;
  }

  /**
   * The file {@code search-index.js}: one assignment of the index to {@code window.LAB_SEARCH}, in ASCII
   * (every other character is a JSON escape), with sorted terms and integer numbers, so the same pages
   * always give the same bytes. It is a script, not a JSON file, so the site works from {@code file://}.
   */
  String toScript() {
    try {
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      JsonFactory factory = new JsonFactory();
      try (JsonGenerator json = factory.createGenerator(bytes)) {
        json.enable(JsonGenerator.Feature.ESCAPE_NON_ASCII);
        json.writeStartObject();
        json.writeNumberField("v", VERSION);
        json.writeArrayFieldStart("pages");
        for (SearchDocument document : documents) {
          json.writeStartObject();
          json.writeStringField("u", document.url());
          json.writeStringField("t", document.title());
          json.writeStringField("b", document.breadcrumb());
          json.writeEndObject();
        }
        json.writeEndArray();
        json.writeArrayFieldStart("terms");
        for (String term : terms) {
          json.writeString(term);
        }
        json.writeEndArray();
        json.writeArrayFieldStart("postings");
        for (int[] posting : postings) {
          json.writeStartArray();
          for (int value : posting) {
            json.writeNumber(value);
          }
          json.writeEndArray();
        }
        json.writeEndArray();
        json.writeEndObject();
      }
      return SCRIPT_PREFIX + bytes.toString(StandardCharsets.US_ASCII) + ";\n";
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** A warning if the index file is larger than {@link #WARN_BYTES}, else {@code null}. */
  String sizeWarning() {
    return sizeWarning(WARN_BYTES);
  }

  String sizeWarning(long limitBytes) {
    long size = toScript().getBytes(StandardCharsets.UTF_8).length;
    return size > limitBytes
        ? "the search index is " + size + " bytes, above " + limitBytes + "; sharding the index is now a decision to make (see the known limitations)"
        : null;
  }

  /** The browser script {@code search.js}, as it is copied to the site. */
  static byte[] clientScript() {
    try (InputStream in = SearchIndex.class.getResourceAsStream("/portal/search.js")) {
      if (in == null) {
        throw new IllegalStateException("search.js is missing from the lab-docs resources");
      }
      return in.readAllBytes();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}

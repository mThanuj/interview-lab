package com.interviewlab.lab.docs;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Heading ids, as GitHub makes them: lower case, letters and digits kept (in any script), spaces
 * become hyphens, other punctuation is dropped, and a repeated id gets {@code -1}, {@code -2}, and so
 * on in document order. A heading with nothing left becomes {@code section}.
 */
final class Slugger {

  private final Set<String> used = new HashSet<>();

  /** The id a heading's plain text starts from, before numbering. */
  static String slug(String text) {
    StringBuilder b = new StringBuilder();
    text.trim().toLowerCase(Locale.ROOT).codePoints().forEach(cp -> {
      if (Character.isLetterOrDigit(cp) || cp == '-' || cp == '_') {
        b.appendCodePoint(cp);
      } else if (Character.isWhitespace(cp)) {
        b.append('-');
      }
    });
    return b.isEmpty() ? "section" : b.toString();
  }

  /** The id for the next heading of the page, unique among the ids this page has already given out. */
  String unique(String text) {
    String base = slug(text);
    String candidate = base;
    for (int n = 1; !used.add(candidate); n++) {
      candidate = base + "-" + n;
    }
    return candidate;
  }
}

package com.interviewlab.lab.docs;

import java.util.Locale;

/** Text that goes into generated HTML: escaped for text and for attribute values, and humanised directory names. */
final class HtmlText {

  private HtmlText() {}

  /** Escapes the five characters that matter in text and in a double- or single-quoted attribute value. */
  static String escape(String text) {
    StringBuilder b = new StringBuilder(text.length() + 16);
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      switch (c) {
        case '&' -> b.append("&amp;");
        case '<' -> b.append("&lt;");
        case '>' -> b.append("&gt;");
        case '"' -> b.append("&quot;");
        case '\'' -> b.append("&#39;");
        default -> b.append(c);
      }
    }
    return b.toString();
  }

  /**
   * A directory name as a title: the ordering prefix is dropped, hyphens and underscores become
   * spaces, and the first letter is a capital ({@code 020-data-structures} is "Data structures").
   * Independent of the default locale, so a build gives the same site everywhere.
   */
  static String humanise(String directoryName) {
    String stripped = directoryName.replaceFirst("^\\d+-", "").replaceAll("[-_]+", " ").trim();
    if (stripped.isEmpty()) {
      return directoryName;
    }
    int first = stripped.codePointAt(0);
    return new String(Character.toChars(Character.toUpperCase(first))) + stripped.substring(Character.charCount(first));
  }
}

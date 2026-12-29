package com.interviewlab.lab.docs;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.commonmark.node.Node;
import org.commonmark.node.Paragraph;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;

/**
 * The decoding steps the spoiler audit applies to an output file before comparing it with a secret: HTML
 * character references, percent encoding, script and JSON string escapes, and removal of markup. Each
 * method undoes one layer, returns its argument unchanged when there is nothing to undo, and never fails:
 * text that only looks like an escape is left as it is. The caller applies them repeatedly, so an
 * encoding applied twice is undone too.
 *
 * <p>Named HTML entities are resolved by the Markdown parser the portal already depends on: an entity
 * written alone is a paragraph whose text is its value, so the full HTML5 table needs no copy here. A
 * test pins {@code &hellip;} and a two-character entity, so a change in that behaviour is noticed.
 */
final class SpoilerAuditDecoding {

  private static final Parser ENTITY_PARSER = Parser.builder().build();
  private static final int MAX_ENTITY_NAME = 32;

  private SpoilerAuditDecoding() {}

  /** Replaces named, decimal, and hexadecimal character references (one layer). */
  static String htmlEntities(String s) {
    if (s.indexOf('&') < 0) {
      return s;
    }
    StringBuilder out = new StringBuilder(s.length());
    Map<String, String> named = new HashMap<>();
    int i = 0;
    while (i < s.length()) {
      char c = s.charAt(i);
      int consumed = c == '&' ? entityAt(s, i, out, named) : 0;
      if (consumed == 0) {
        out.append(c);
        i++;
      } else {
        i += consumed;
      }
    }
    return out.toString();
  }

  /** Appends the character a reference at {@code at} stands for and returns its length, or returns 0 if there is none. */
  private static int entityAt(String s, int at, StringBuilder out, Map<String, String> named) {
    int n = s.length();
    int j = at + 1;
    if (j < n && s.charAt(j) == '#') {
      j++;
      boolean hex = j < n && (s.charAt(j) == 'x' || s.charAt(j) == 'X');
      if (hex) {
        j++;
      }
      int digitsStart = j;
      long value = 0;
      while (j < n && Character.digit(s.charAt(j), hex ? 16 : 10) >= 0 && s.charAt(j) < 128) {
        value = Math.min(value * (hex ? 16 : 10) + Character.digit(s.charAt(j), hex ? 16 : 10), 0x110000L);
        j++;
      }
      if (j == digitsStart) {
        return 0;
      }
      if (j < n && s.charAt(j) == ';') {
        j++;
      }
      boolean valid = value != 0 && value <= Character.MAX_CODE_POINT && !(value >= 0xD800 && value <= 0xDFFF);
      out.appendCodePoint(valid ? (int) value : 0xFFFD);
      return j - at;
    }
    int nameStart = j;
    while (j < n && j - nameStart < MAX_ENTITY_NAME && isAsciiLetterOrDigit(s.charAt(j))) {
      j++;
    }
    if (j == nameStart || !Character.isLetter(s.charAt(nameStart)) || j >= n || s.charAt(j) != ';') {
      return 0;
    }
    String token = s.substring(at, j + 1);
    String value = named.computeIfAbsent(token, SpoilerAuditDecoding::namedEntity);
    if (value.equals(token)) {
      return 0;
    }
    out.append(value);
    return j + 1 - at;
  }

  /** The value of {@code &name;} as the Markdown parser reads it, or the token itself if it names nothing. */
  private static String namedEntity(String token) {
    Node paragraph = ENTITY_PARSER.parse(token).getFirstChild();
    if (paragraph instanceof Paragraph && paragraph.getFirstChild() instanceof Text text && text.getNext() == null) {
      return text.getLiteral();
    }
    return token;
  }

  private static boolean isAsciiLetterOrDigit(char c) {
    return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
  }

  /** Replaces percent escapes, reading a run of them as UTF-8 (one layer). A malformed sequence becomes the replacement character. */
  static String percent(String s) {
    if (s.indexOf('%') < 0) {
      return s;
    }
    StringBuilder out = new StringBuilder(s.length());
    int i = 0;
    while (i < s.length()) {
      if (!isPercentEscape(s, i)) {
        out.append(s.charAt(i));
        i++;
        continue;
      }
      ByteBuffer bytes = ByteBuffer.allocate((s.length() - i) / 3 + 1);
      while (isPercentEscape(s, i)) {
        bytes.put((byte) Integer.parseInt(s.substring(i + 1, i + 3), 16));
        i += 3;
      }
      out.append(new String(bytes.array(), 0, bytes.position(), StandardCharsets.UTF_8));
    }
    return out.toString();
  }

  private static boolean isPercentEscape(String s, int at) {
    return at + 2 < s.length() && s.charAt(at) == '%' && Character.digit(s.charAt(at + 1), 16) >= 0 && Character.digit(s.charAt(at + 2), 16) >= 0 && s.charAt(at + 1) < 128 && s.charAt(at + 2) < 128;
  }

  /**
   * Replaces script and JSON string escapes (one layer): the backslash-u escape with four hex digits or in
   * braces, the backslash-x escape with two, the single-character escapes (n, r, t, b, f, v, 0), a
   * backslash before a line break (a line continuation), and any other escaped character as itself. A
   * malformed escape is left alone.
   */
  static String scriptEscapes(String s) {
    if (s.indexOf('\\') < 0) {
      return s;
    }
    StringBuilder out = new StringBuilder(s.length());
    int n = s.length();
    int i = 0;
    while (i < n) {
      char c = s.charAt(i);
      if (c != '\\' || i + 1 >= n) {
        out.append(c);
        i++;
        continue;
      }
      char e = s.charAt(i + 1);
      int consumed;
      switch (e) {
        case 'u' -> consumed = unicodeEscape(s, i, out);
        case 'x' -> consumed = hexEscape(s, i, out);
        case 'n' -> consumed = single(out, '\n');
        case 'r' -> consumed = single(out, '\r');
        case 't' -> consumed = single(out, '\t');
        case 'b' -> consumed = single(out, '\b');
        case 'f' -> consumed = single(out, '\f');
        case 'v' -> consumed = single(out, (char) 0x0b);
        case '0' -> consumed = single(out, (char) 0);
        case '\r' -> consumed = i + 2 < n && s.charAt(i + 2) == '\n' ? 3 : 2;
        case '\n', (char) 0x2028, (char) 0x2029 -> consumed = 2;
        default -> {
          out.append(e);
          consumed = 2;
        }
      }
      if (consumed == 0) {
        out.append(c);
        i++;
      } else {
        i += consumed;
      }
    }
    return out.toString();
  }

  private static int single(StringBuilder out, char value) {
    out.append(value);
    return 2;
  }

  private static int hexEscape(String s, int at, StringBuilder out) {
    if (at + 3 < s.length() && isHex(s.charAt(at + 2)) && isHex(s.charAt(at + 3))) {
      out.append((char) Integer.parseInt(s.substring(at + 2, at + 4), 16));
      return 4;
    }
    return 0;
  }

  private static int unicodeEscape(String s, int at, StringBuilder out) {
    int n = s.length();
    if (at + 2 < n && s.charAt(at + 2) == '{') {
      int close = s.indexOf('}', at + 3);
      if (close < 0 || close == at + 3 || close - (at + 3) > 8) {
        return 0;
      }
      String digits = s.substring(at + 3, close);
      if (!digits.chars().allMatch(ch -> isHex((char) ch))) {
        return 0;
      }
      long value = Long.parseLong(digits, 16);
      if (value > Character.MAX_CODE_POINT) {
        return 0;
      }
      out.appendCodePoint((int) value);
      return close + 1 - at;
    }
    if (at + 5 < n && isHex(s.charAt(at + 2)) && isHex(s.charAt(at + 3)) && isHex(s.charAt(at + 4)) && isHex(s.charAt(at + 5))) {
      out.append((char) Integer.parseInt(s.substring(at + 2, at + 6), 16));
      return 6;
    }
    return 0;
  }

  private static boolean isHex(char c) {
    return c < 128 && Character.digit(c, 16) >= 0;
  }

  /**
   * Replaces every tag, comment, doctype, and processing instruction with {@code replacement}. A less-than
   * sign that does not begin one (followed by a space, a digit, or another sign) is text. A tag that is
   * never closed runs to the end. Text inside {@code script} and {@code style} stays, as text.
   */
  static String stripTags(String s, String replacement) {
    if (s.indexOf('<') < 0) {
      return s;
    }
    StringBuilder out = new StringBuilder(s.length());
    int n = s.length();
    int i = 0;
    while (i < n) {
      char c = s.charAt(i);
      if (c == '<' && i + 1 < n && isTagStart(s.charAt(i + 1))) {
        out.append(replacement);
        i = tagEnd(s, i);
      } else {
        out.append(c);
        i++;
      }
    }
    return out.toString();
  }

  private static boolean isTagStart(char c) {
    return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '/' || c == '!' || c == '?';
  }

  /** The index just after the tag that begins at {@code start}. */
  private static int tagEnd(String s, int start) {
    int n = s.length();
    if (s.startsWith("<!--", start)) {
      int close = s.indexOf("-->", start + 4);
      return close < 0 ? n : close + 3;
    }
    char quote = 0;
    for (int j = start + 1; j < n; j++) {
      char c = s.charAt(j);
      if (quote != 0) {
        quote = c == quote ? 0 : quote;
      } else if (c == '"' || c == '\'') {
        quote = c;
      } else if (c == '>') {
        return j + 1;
      }
    }
    return n;
  }
}

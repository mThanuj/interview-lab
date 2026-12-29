package com.interviewlab.lab.docs;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds what a generated file would fetch from elsewhere (Phase 5, Task 6, F-023 item 5). The site must
 * work offline from {@code file://}, so nothing in it may load a resource from another origin. The
 * scanners are tolerant on purpose: they read markup the way a browser does (any case, quoted or bare
 * values, character references in values, a tab or line break inside a scheme) so that an accident or a
 * template change cannot slip past by spelling.
 *
 * <ul>
 *   <li><b>Markup</b> ({@code .html}, {@code .htm}, {@code .xhtml}, {@code .svg}): the attributes {@code
 *       src}, {@code srcset}, {@code poster}, {@code data}, {@code action}, {@code formaction}, {@code
 *       background}, {@code ping}, and {@code href} on every element except {@code a} and {@code area}
 *       (so {@code link} and {@code base}), and {@code xlink:href}; a refreshing {@code meta}; a
 *       {@code style} attribute and a {@code style} element as CSS; an event attribute and a {@code script}
 *       element as script. Comments are inert and skipped. Text that shows markup (escaped) is text.
 *   <li><b>CSS</b> ({@code .css}): {@code url()} and {@code @import}, after comments are removed and
 *       escapes undone.
 *   <li><b>Script</b> ({@code .js}, {@code .mjs}): the network APIs ({@code fetch}, {@code XMLHttpRequest},
 *       {@code WebSocket}, {@code EventSource}, {@code sendBeacon}, {@code importScripts}, dynamic
 *       {@code import}), and a string that begins like a URL with a scheme or {@code //}.
 * </ul>
 *
 * A value is remote if, with the characters a browser ignores removed, it starts with {@code //} (or a
 * backslash form of it) or with a scheme such as {@code https:}. {@code data:} and {@code javascript:}
 * have a scheme and are reported too: the portal has no use for either. An ordinary link ({@code <a
 * href>}) to another site is navigation, not loading, and is allowed.
 */
final class OutputAuditRemote {

  /** One thing the file fetches from elsewhere: the line it is on and a description. */
  record Finding(int line, String what) {}

  private static final Set<String> URL_ATTRIBUTES = Set.of("src", "poster", "data", "action", "formaction", "background", "xlink:href");
  private static final Pattern SCHEME = Pattern.compile("^[A-Za-z][A-Za-z0-9+.\\-]*:");
  private static final Pattern CSS_URL = Pattern.compile("(?i)url\\(\\s*[\"']?([^\"')]*)");
  private static final Pattern CSS_IMPORT = Pattern.compile("(?i)@import\\s*([\"'])(.*?)\\1");
  private static final Pattern SCRIPT_API = Pattern.compile("\\b(fetch\\s*\\(|XMLHttpRequest\\b|WebSocket\\b|EventSource\\b|sendBeacon\\b|importScripts\\b|import\\s*\\()");
  private static final Pattern SCRIPT_URL_LITERAL = Pattern.compile("[\"'`]\\s*((?i:https?|wss?|ftp):|//[A-Za-z0-9])");

  private OutputAuditRemote() {}

  /** What the file, chosen by its extension, would fetch. Other file types are not scanned. */
  static List<Finding> scan(String fileName, String text) {
    String name = fileName.toLowerCase(Locale.ROOT);
    List<Finding> found;
    if (name.endsWith(".html") || name.endsWith(".htm") || name.endsWith(".xhtml") || name.endsWith(".svg")) {
      found = scanMarkup(text, 1);
    } else if (name.endsWith(".css")) {
      found = scanCss(text, 1);
    } else if (name.endsWith(".js") || name.endsWith(".mjs")) {
      found = scanScript(text, 1);
    } else {
      return List.of();
    }
    found.sort(Comparator.comparingInt(Finding::line));
    return List.copyOf(new LinkedHashSet<>(found));
  }

  /** Whether a URL is absolute with a scheme, or protocol-relative: it names another place. */
  static boolean isRemote(String url) {
    StringBuilder b = new StringBuilder(url.length());
    boolean leading = true;
    for (char c : url.toCharArray()) {
      if (c == '\t' || c == '\n' || c == '\r' || (leading && c <= ' ')) {
        continue;
      }
      leading = false;
      b.append(c);
    }
    String u = b.toString();
    return (u.length() >= 2 && isSlash(u.charAt(0)) && isSlash(u.charAt(1))) || SCHEME.matcher(u).find();
  }

  private static boolean isSlash(char c) {
    return c == '/' || c == '\\';
  }

  // ---- markup

  static List<Finding> scanMarkup(String html, int firstLine) {
    List<Finding> found = new ArrayList<>();
    int n = html.length();
    int i = 0;
    while (i < n) {
      int lt = html.indexOf('<', i);
      if (lt < 0) {
        break;
      }
      if (html.startsWith("<!--", lt)) {
        int close = html.indexOf("-->", lt + 4);
        i = close < 0 ? n : close + 3;
        continue;
      }
      if (lt + 1 >= n || !isAsciiLetter(html.charAt(lt + 1))) {
        i = lt + 1;
        continue;
      }
      int nameEnd = lt + 1;
      while (nameEnd < n && (isAsciiLetter(html.charAt(nameEnd)) || Character.isDigit(html.charAt(nameEnd)) || html.charAt(nameEnd) == '-' || html.charAt(nameEnd) == ':')) {
        nameEnd++;
      }
      String tag = html.substring(lt + 1, nameEnd).toLowerCase(Locale.ROOT);
      List<String[]> attributes = new ArrayList<>();
      int bodyStart = parseAttributes(html, nameEnd, attributes);
      checkTag(tag, attributes, firstLine + newlines(html, lt), found);
      i = bodyStart;
      if (tag.equals("script") || tag.equals("style")) {
        int close = indexOfIgnoreCase(html, "</" + tag, bodyStart);
        int end = close < 0 ? n : close;
        int bodyLine = firstLine + newlines(html, bodyStart);
        String body = html.substring(bodyStart, end);
        found.addAll(tag.equals("script") ? scanScript(body, bodyLine) : scanCss(body, bodyLine));
        i = end;
      }
    }
    return found;
  }

  private static void checkTag(String tag, List<String[]> attributes, int line, List<Finding> found) {
    for (String[] attribute : attributes) {
      String name = attribute[0];
      String value = SpoilerAuditDecoding.htmlEntities(attribute[1]);
      if (name.equals("srcset") || name.equals("imagesrcset")) {
        for (String candidate : value.split("[\\s,]+")) {
          if (!candidate.isEmpty() && isRemote(candidate)) {
            found.add(loads(tag, name, candidate, line));
          }
        }
      } else if (name.equals("ping")) {
        for (String target : value.split("\\s+")) {
          if (!target.isEmpty() && isRemote(target)) {
            found.add(loads(tag, name, target, line));
          }
        }
      } else if (URL_ATTRIBUTES.contains(name) || (name.equals("href") && !tag.equals("a") && !tag.equals("area"))) {
        if (isRemote(value)) {
          found.add(loads(tag, name, value, line));
        }
      } else if (name.equals("style")) {
        found.addAll(scanCss(value, line));
      } else if (name.startsWith("on")) {
        found.addAll(scanScript(value, line));
      }
    }
    if (tag.equals("meta") && attributes.stream().anyMatch(a -> a[0].equals("http-equiv") && SpoilerAuditDecoding.htmlEntities(a[1]).strip().equalsIgnoreCase("refresh"))) {
      for (String[] attribute : attributes) {
        String target = attribute[0].equals("content") ? refreshTarget(SpoilerAuditDecoding.htmlEntities(attribute[1])) : null;
        if (target != null && isRemote(target)) {
          found.add(new Finding(line, "`meta refresh` sends the reader to `" + target + "`"));
        }
      }
    }
  }

  /** The address in the {@code content} of a refresh ({@code 0; url=...}), or {@code null} if it only reloads. */
  private static String refreshTarget(String content) {
    int separator = -1;
    for (int k = 0; k < content.length(); k++) {
      if (content.charAt(k) == ';' || content.charAt(k) == ',') {
        separator = k;
        break;
      }
    }
    if (separator < 0) {
      return null;
    }
    String rest = content.substring(separator + 1).strip();
    if (rest.regionMatches(true, 0, "url", 0, 3)) {
      String afterUrl = rest.substring(3).stripLeading();
      if (afterUrl.startsWith("=")) {
        rest = afterUrl.substring(1).stripLeading();
      }
    }
    if (!rest.isEmpty() && (rest.charAt(0) == '"' || rest.charAt(0) == '\'')) {
      rest = rest.substring(1);
    }
    if (!rest.isEmpty() && (rest.charAt(rest.length() - 1) == '"' || rest.charAt(rest.length() - 1) == '\'')) {
      rest = rest.substring(0, rest.length() - 1);
    }
    return rest.isEmpty() ? null : rest;
  }

  private static Finding loads(String tag, String attribute, String url, int line) {
    return new Finding(line, "`" + tag + " " + attribute + "` loads `" + url.strip() + "`");
  }

  /** Reads attributes from {@code from} to the end of the tag; returns the index just after the closing bracket. */
  private static int parseAttributes(String s, int from, List<String[]> out) {
    int n = s.length();
    int i = from;
    while (i < n) {
      char c = s.charAt(i);
      if (c == '>') {
        return i + 1;
      }
      if (isSpace(c) || c == '/') {
        i++;
        continue;
      }
      int nameStart = i;
      while (i < n && !isSpace(s.charAt(i)) && s.charAt(i) != '=' && s.charAt(i) != '>' && s.charAt(i) != '/') {
        i++;
      }
      if (i == nameStart) {
        i++;
        continue;
      }
      String name = s.substring(nameStart, i).toLowerCase(Locale.ROOT);
      int k = i;
      while (k < n && isSpace(s.charAt(k))) {
        k++;
      }
      String value = "";
      if (k < n && s.charAt(k) == '=') {
        k++;
        while (k < n && isSpace(s.charAt(k))) {
          k++;
        }
        if (k < n && (s.charAt(k) == '"' || s.charAt(k) == '\'')) {
          char quote = s.charAt(k);
          int end = s.indexOf(quote, k + 1);
          if (end < 0) {
            end = n;
          }
          value = s.substring(k + 1, end);
          i = Math.min(end + 1, n);
        } else {
          int valueStart = k;
          while (k < n && !isSpace(s.charAt(k)) && s.charAt(k) != '>') {
            k++;
          }
          value = s.substring(valueStart, k);
          i = k;
        }
      }
      out.add(new String[] {name, value});
    }
    return n;
  }

  private static boolean isSpace(char c) {
    return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f';
  }

  private static boolean isAsciiLetter(char c) {
    return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
  }

  private static int indexOfIgnoreCase(String s, String needle, int from) {
    for (int i = from; i + needle.length() <= s.length(); i++) {
      if (s.regionMatches(true, i, needle, 0, needle.length())) {
        return i;
      }
    }
    return -1;
  }

  private static int newlines(String s, int upTo) {
    int count = 0;
    for (int i = 0; i < upTo; i++) {
      if (s.charAt(i) == '\n') {
        count++;
      }
    }
    return count;
  }

  // ---- CSS

  static List<Finding> scanCss(String css, int firstLine) {
    String text = cssUnescape(stripCssComments(css));
    List<Finding> found = new ArrayList<>();
    Matcher url = CSS_URL.matcher(text);
    while (url.find()) {
      String value = url.group(1).strip();
      if (isRemote(value)) {
        found.add(new Finding(firstLine + newlines(text, url.start()), "css `url()` loads `" + value + "`"));
      }
    }
    Matcher imported = CSS_IMPORT.matcher(text);
    while (imported.find()) {
      String value = imported.group(2).strip();
      if (isRemote(value)) {
        found.add(new Finding(firstLine + newlines(text, imported.start()), "css `@import` loads `" + value + "`"));
      }
    }
    return found;
  }

  /** Comments become spaces (their line breaks stay) so that nothing can hide, or be split, by one. */
  private static String stripCssComments(String css) {
    StringBuilder out = new StringBuilder(css.length());
    int i = 0;
    while (i < css.length()) {
      if (css.startsWith("/*", i)) {
        int close = css.indexOf("*/", i + 2);
        int end = close < 0 ? css.length() : close + 2;
        for (int k = i; k < end; k++) {
          out.append(css.charAt(k) == '\n' ? '\n' : ' ');
        }
        i = end;
      } else {
        out.append(css.charAt(i));
        i++;
      }
    }
    return out.toString();
  }

  /** Undoes CSS escapes: a backslash and up to six hex digits (and one space), or a backslash and one character. */
  private static String cssUnescape(String css) {
    if (css.indexOf('\\') < 0) {
      return css;
    }
    StringBuilder out = new StringBuilder(css.length());
    int i = 0;
    while (i < css.length()) {
      char c = css.charAt(i);
      if (c != '\\' || i + 1 >= css.length()) {
        out.append(c);
        i++;
        continue;
      }
      int j = i + 1;
      int digits = 0;
      int value = 0;
      while (j < css.length() && digits < 6 && Character.digit(css.charAt(j), 16) >= 0 && css.charAt(j) < 128) {
        value = value * 16 + Character.digit(css.charAt(j), 16);
        digits++;
        j++;
      }
      if (digits > 0) {
        out.appendCodePoint(value == 0 || value > Character.MAX_CODE_POINT || (value >= 0xD800 && value <= 0xDFFF) ? 0xFFFD : value);
        if (j < css.length() && (css.charAt(j) == ' ' || css.charAt(j) == '\t' || css.charAt(j) == '\n')) {
          j++;
        }
        i = j;
      } else if (css.charAt(i + 1) == '\n') {
        i += 2;
      } else {
        out.append(css.charAt(i + 1));
        i += 2;
      }
    }
    return out.toString();
  }

  // ---- script

  static List<Finding> scanScript(String js, int firstLine) {
    List<Finding> found = new ArrayList<>();
    Set<String> texts = new LinkedHashSet<>();
    texts.add(js);
    texts.add(SpoilerAuditDecoding.scriptEscapes(js));
    for (String text : texts) {
      Matcher api = SCRIPT_API.matcher(text);
      while (api.find()) {
        found.add(new Finding(firstLine + newlines(text, api.start()), "script uses `" + api.group(1).replaceAll("\\s*\\($", "(") + "`, which fetches from elsewhere"));
      }
      Matcher literal = SCRIPT_URL_LITERAL.matcher(text);
      while (literal.find()) {
        found.add(new Finding(firstLine + newlines(text, literal.start()), "script has a string that starts like a remote URL (`" + literal.group(1) + "`)"));
      }
    }
    return found;
  }
}

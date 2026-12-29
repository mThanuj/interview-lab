package com.interviewlab.lab.curriculum.integrity;

import java.util.ArrayList;
import java.util.List;

/**
 * The fenced code blocks of one Markdown file. A fence opens with three or more backticks or tildes
 * and closes with at least as many of the same character and nothing else on the line (CommonMark).
 * Any indentation, and any block-quote markers before the fence, are allowed and removed from the
 * content, so a fence inside a list item or a quote is found as well: a sample that is not found is
 * a sample that is not checked. A fence that never closes runs to the end of the file, as it does
 * in a renderer.
 */
final class MarkdownFences {

  private MarkdownFences() {}

  /**
   * One fence.
   *
   * @param openLine the 1-based line of the opening fence
   * @param info the text after the opening fence, stripped
   * @param content the lines between the fences, with the fence's indentation removed
   * @param closed whether a closing fence was found
   */
  record Fence(int openLine, String info, List<String> content, boolean closed) {

    /** The 1-based line of the first content line. */
    int firstContentLine() {
      return openLine + 1;
    }

    /** The first word of the info string, such as {@code java}. */
    String language() {
      int end = 0;
      while (end < info.length() && !Character.isWhitespace(info.charAt(end)) && info.charAt(end) != '{' && info.charAt(end) != ',') {
        end++;
      }
      return info.substring(0, end);
    }
  }

  static List<Fence> parse(List<String> lines) {
    List<Fence> fences = new ArrayList<>();
    int i = 0;
    while (i < lines.size()) {
      String line = lines.get(i);
      int prefix = prefixLength(line);
      String rest = line.substring(prefix);
      char marker = rest.isEmpty() ? 0 : rest.charAt(0);
      int run = run(rest, marker);
      if ((marker != '`' && marker != '~') || run < 3 || (marker == '`' && rest.indexOf('`', run) >= 0)) {
        i++;
        continue;
      }
      String info = rest.substring(run).strip();
      List<String> content = new ArrayList<>();
      int j = i + 1;
      boolean closed = false;
      while (j < lines.size()) {
        String candidate = lines.get(j);
        String stripped = candidate.substring(prefixLength(candidate));
        if (stripped.length() >= run && run(stripped, marker) >= run && stripped.strip().chars().allMatch(c -> c == marker)) {
          closed = true;
          break;
        }
        content.add(candidate.substring(Math.min(prefix, prefixLength(candidate))));
        j++;
      }
      fences.add(new Fence(i + 1, info, content, closed));
      i = closed ? j + 1 : lines.size();
    }
    return fences;
  }

  /** Leading spaces, tabs, and block-quote markers. */
  private static int prefixLength(String line) {
    int n = 0;
    while (n < line.length() && (line.charAt(n) == ' ' || line.charAt(n) == '\t' || line.charAt(n) == '>')) {
      n++;
    }
    return n;
  }

  private static int run(String text, char marker) {
    int n = 0;
    while (marker != 0 && n < text.length() && text.charAt(n) == marker) {
      n++;
    }
    return n;
  }
}

package com.interviewlab.lab.docs;

import java.util.regex.Pattern;

/** What a path inside the generated site may look like. One rule, used by the navigation and by the writer. */
final class OutputPaths {

  private static final Pattern SAFE = Pattern.compile("[A-Za-z0-9._/-]+");

  private OutputPaths() {}

  /**
   * Whether {@code path} is a relative, {@code /}-separated path of plain characters with no empty,
   * {@code .}, or {@code ..} segment, and is not the portal's own marker file. Such a path can be
   * written under the output directory and cannot leave it.
   */
  static boolean isSafe(String path) {
    if (path.isEmpty() || !SAFE.matcher(path).matches() || path.equals(OutputDirectory.MARKER)) {
      return false;
    }
    for (String segment : path.split("/", -1)) {
      if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) {
        return false;
      }
    }
    return true;
  }
}

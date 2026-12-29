package com.interviewlab.lab.docs;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Maps a repository path to the URL of its page on the site, and builds relative links between
 * URLs. Every URL is relative, so the site opens from {@code file://} and from any directory.
 */
final class PageUrls {

  private static final Pattern SAFE_PATH = Pattern.compile("[A-Za-z0-9._/-]+");

  private PageUrls() {}

  /** {@code README.md} becomes {@code index.html}, {@code a/README.md} becomes {@code a/index.html}, {@code a/b.md} becomes {@code a/b.html}. */
  static String of(String repoPath) {
    if (!SAFE_PATH.matcher(repoPath).matches() || !repoPath.endsWith(".md") || repoPath.startsWith("/")) {
      throw new IllegalArgumentException("not a Markdown path that can be a page URL: " + repoPath);
    }
    for (String segment : repoPath.split("/", -1)) {
      if (segment.isEmpty() || segment.equals("..") || segment.equals(".")) {
        throw new IllegalArgumentException("not a Markdown path that can be a page URL: " + repoPath);
      }
    }
    int slash = repoPath.lastIndexOf('/');
    String directory = slash < 0 ? "" : repoPath.substring(0, slash + 1);
    String name = repoPath.substring(slash + 1);
    return directory + (name.equals("README.md") ? "index" : name.substring(0, name.length() - ".md".length())) + ".html";
  }

  /** The link that leads from the page at {@code fromUrl} to the page at {@code toUrl}. */
  static String relative(String fromUrl, String toUrl) {
    List<String> from = segments(fromUrl);
    from.remove(from.size() - 1); // the directory of the page that holds the link
    List<String> to = segments(toUrl);
    int common = 0;
    while (common < from.size() && common < to.size() - 1 && from.get(common).equals(to.get(common))) {
      common++;
    }
    return "../".repeat(from.size() - common) + String.join("/", to.subList(common, to.size()));
  }

  private static List<String> segments(String url) {
    return new ArrayList<>(List.of(url.split("/")));
  }
}

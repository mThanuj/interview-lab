package com.interviewlab.lab.docs;

import java.util.List;
import java.util.Objects;

/**
 * What the search index knows about one published page: where it is, what it is called, where it sits
 * in the navigation, its headings, and the plain text a reader sees (Phase 5, Task 5, amended by
 * Independent Review 007).
 *
 * <p>The index is built from these and from nothing else, so it cannot see a file the site did not
 * publish. The caller is responsible for passing only pages that came from the publication manifest.
 *
 * @param url the page's address relative to the site root, such as {@code docs/a.html}
 * @param title the page title
 * @param breadcrumb where the page sits, for display in a result (it is not searched)
 * @param headings the text of each heading
 * @param text the plain text of the page
 */
record SearchDocument(String url, String title, String breadcrumb, List<String> headings, String text) {

  SearchDocument {
    Objects.requireNonNull(url, "url");
    Objects.requireNonNull(title, "title");
    Objects.requireNonNull(breadcrumb, "breadcrumb");
    Objects.requireNonNull(text, "text");
    if (url.isEmpty()) {
      throw new IllegalArgumentException("a search document needs a url");
    }
    headings = List.copyOf(Objects.requireNonNull(headings, "headings"));
  }
}

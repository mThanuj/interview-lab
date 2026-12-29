package com.interviewlab.lab.docs;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The hierarchy of the site's pages, derived from their addresses alone: the page of a directory is
 * its {@code index.html}, and a page's parent is the index of the nearest directory that has one.
 * The sitemap, the generated listings, and the page template all read this one structure, so they
 * cannot disagree about what is above, beside, or below a page.
 *
 * <p>Order within a parent is, in this sequence: units first, in <em>curriculum order</em> (the rank
 * the caller took from {@code CurriculumOrder}; no other rule ever orders units, D-054); then every
 * other page by a leading number compared as a number (so {@code 9-x} comes before {@code 10-x}),
 * then name without regard to case, then exact name. Directly under {@code docs/} the project's own
 * directories come first in a fixed order, and any other directory follows alphabetically, so a
 * directory added later is published and never dropped.
 */
final class SiteTree {

  /** A page as the tree sees it: its address, title, and rank among the units ({@code -1} if it is not a unit). */
  record Entry(String url, String title, int unitRank) {}

  /** The directories of {@code docs/} that come first, in this order. */
  private static final List<String> DOCS_ORDER = List.of("testing", "architecture", "planning", "reviews");

  private static final Pattern LEADING_NUMBER = Pattern.compile("^(\\d{1,18})");

  private final Map<String, Entry> byUrl = new LinkedHashMap<>();
  private final Map<String, String> parents = new HashMap<>();
  private final Map<String, List<Entry>> children = new HashMap<>();

  SiteTree(Collection<Entry> entries) {
    for (Entry entry : entries) {
      byUrl.put(entry.url(), entry);
    }
    for (Entry entry : byUrl.values()) {
      String parent = computeParent(entry.url());
      if (parent != null) {
        parents.put(entry.url(), parent);
        children.computeIfAbsent(parent, k -> new ArrayList<>()).add(entry);
      }
    }
    for (List<Entry> list : children.values()) {
      list.sort(order());
    }
  }

  /** Which part of the portal an address belongs to. */
  static Section sectionOf(String url) {
    if (url.startsWith("docs/curriculum/")) {
      return Section.REFERENCE;
    }
    if (url.startsWith("docs/")) {
      return Section.PROJECT;
    }
    if (url.startsWith("curriculum/")) {
      return Section.LEARN;
    }
    return Section.START;
  }

  Entry entry(String url) {
    return byUrl.get(url);
  }

  /** The address of the page above this one, or {@code null} for the home page. */
  String parentUrl(String url) {
    return parents.get(url);
  }

  /** Every page, home first, down to this one. */
  List<Entry> chain(String url) {
    List<Entry> chain = new ArrayList<>();
    for (String at = url; at != null; at = parents.get(at)) {
      chain.add(0, byUrl.get(at));
    }
    return chain;
  }

  /** The pages directly below this one, in order. */
  List<Entry> children(String url) {
    return List.copyOf(children.getOrDefault(url, List.of()));
  }

  /** The children that are in the same section as the page itself. */
  List<Entry> sectionChildren(String url) {
    Section section = sectionOf(url);
    return children(url).stream().filter(e -> sectionOf(e.url()) == section).toList();
  }

  /** The other pages directly below this page's parent, in order. */
  List<Entry> siblings(String url) {
    String parent = parents.get(url);
    if (parent == null) {
      return List.of();
    }
    return children(parent).stream().filter(e -> !e.url().equals(url)).toList();
  }

  /** The pages of a section whose parent is in another section (or that have none): where the section starts. */
  List<Entry> sectionRoots(Section section) {
    List<Entry> roots = new ArrayList<>();
    for (Entry entry : byUrl.values()) {
      String parent = parents.get(entry.url());
      if (sectionOf(entry.url()) == section && (parent == null || sectionOf(parent) != section)) {
        roots.add(entry);
      }
    }
    roots.sort(order());
    return roots;
  }

  private String computeParent(String url) {
    int slash = url.lastIndexOf('/');
    String directory = slash < 0 ? "" : url.substring(0, slash);
    if (url.substring(slash + 1).equals("index.html")) {
      if (directory.isEmpty()) {
        return null;
      }
      directory = parentDirectory(directory);
    }
    while (true) {
      String candidate = directory.isEmpty() ? "index.html" : directory + "/index.html";
      if (byUrl.containsKey(candidate)) {
        return candidate;
      }
      if (directory.isEmpty()) {
        return null;
      }
      directory = parentDirectory(directory);
    }
  }

  private String parentDirectory(String directory) {
    int slash = directory.lastIndexOf('/');
    return slash < 0 ? "" : directory.substring(0, slash);
  }

  private Comparator<Entry> order() {
    return Comparator.<Entry>comparingInt(e -> e.unitRank() >= 0 ? 0 : 1)
        .thenComparingInt(e -> e.unitRank() >= 0 ? e.unitRank() : 0)
        .thenComparingInt(this::docsRank)
        .thenComparingLong(e -> number(name(e.url())))
        .thenComparing(e -> name(e.url()).toLowerCase(Locale.ROOT))
        .thenComparing(e -> name(e.url()))
        .thenComparing(Entry::url);
  }

  private int docsRank(Entry entry) {
    if (entry.unitRank() >= 0 || !"docs/index.html".equals(parents.get(entry.url()))) {
      return 0;
    }
    int known = DOCS_ORDER.indexOf(name(entry.url()));
    return known >= 0 ? known : DOCS_ORDER.size();
  }

  /** The name a page is ordered by: its directory for an index page, its file name without {@code .html} otherwise. */
  static String name(String url) {
    int slash = url.lastIndexOf('/');
    String file = url.substring(slash + 1);
    if (file.equals("index.html")) {
      if (slash < 0) {
        return "";
      }
      int before = url.lastIndexOf('/', slash - 1);
      return url.substring(before + 1, slash);
    }
    return file.endsWith(".html") ? file.substring(0, file.length() - ".html".length()) : file;
  }

  private static long number(String name) {
    Matcher m = LEADING_NUMBER.matcher(name);
    return m.find() ? Long.parseLong(m.group(1)) : Long.MAX_VALUE;
  }
}

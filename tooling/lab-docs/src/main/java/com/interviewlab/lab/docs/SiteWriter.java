package com.interviewlab.lab.docs;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Writes the site: the files the provenance manifest lists, and nothing else (Phase 5, Task 4, part 2;
 * Independent Review 007, F-022 and F-023).
 *
 * <p>The whole site is worked out in memory first, and every rule is checked before the output is
 * touched: every path is a plain relative path that cannot leave the output, no two paths differ only in
 * case, every page has a provenance entry and every entry has a page, and every image is a regular
 * file (never a symbolic link, never reached through one) of an image type, inside the publication
 * roots, within the size limit. Only then is the output replaced, through
 * {@link OutputDirectory#replace}, which stages the site beside the output and swaps it in; this class
 * never writes anywhere else. Bytes depend on the repository alone: files are written in path order, as
 * UTF-8 with line feeds, with no time, no absolute path, and nothing that depends on the locale.
 *
 * <p>Besides the pages and images, the site holds the stylesheet (a portal asset, the only file with
 * no source), the extra generated assets the caller supplies (the search files, derived from every
 * published page), and {@code provenance.json}, which lists all of these but not itself. The marker
 * file {@code .lab-portal} is written by {@code OutputDirectory}.
 */
final class SiteWriter {

  /** The stylesheet's path in the site. */
  static final String STYLESHEET = "assets/style.css";

  /** The manifest, as written into the site. It lists every other file but itself and the marker. */
  static final String PROVENANCE = "provenance.json";

  private static final String STYLESHEET_RESOURCE = "/portal/style.css";
  private static final String ASSETS = "assets/";

  /**
   * The whole site, worked out in memory and checked, before anything is written.
   *
   * @param files every file, by output path, in path order; {@code provenance.json} is among them, the
   *     marker {@code .lab-portal} is not (the output directory writes that)
   * @param manifest what {@code provenance.json} lists: every file but itself and the marker
   */
  record Plan(Map<String, byte[]> files, List<Provenance> manifest) {
    Plan {
      files = java.util.Collections.unmodifiableSortedMap(new TreeMap<>(files));
      manifest = List.copyOf(manifest);
    }
  }

  private SiteWriter() {}

  /**
   * @param extras generated files to add, keyed by output path; each must be under {@code assets/}
   *     (the search script and the search index are supplied this way)
   * @return warnings from the replacement (a leftover that could not be deleted)
   * @throws IOException if the site is inconsistent or unsafe (nothing has been written), or if writing
   *     fails (the previous site is intact)
   */
  static List<String> write(Site site, Path repoRoot, OutputDirectory.Target target, FileOps ops, Map<String, byte[]> extras) throws IOException {
    return write(plan(site, repoRoot, extras), target, ops);
  }

  /** Writes exactly the files of {@code plan}, through the safe replacement; nothing else is added. */
  static List<String> write(Plan plan, OutputDirectory.Target target, FileOps ops) throws IOException {
    return OutputDirectory.replace(
        target,
        ops,
        stage -> {
          for (Map.Entry<String, byte[]> file : plan.files().entrySet()) {
            ops.write(stage.resolve(file.getKey()), file.getValue());
          }
        });
  }

  /** Every file of the site, by output path, in path order, after every check, and the manifest it records. Touches no file system but the repository's (read-only). */
  static Plan plan(Site site, Path repoRoot, Map<String, byte[]> extras) throws IOException {
    Map<String, byte[]> files = new TreeMap<>();
    Set<String> claimed = new HashSet<>();

    Map<String, Provenance> manifest = new LinkedHashMap<>();
    for (Provenance entry : site.manifest()) {
      claim(claimed, entry.outputPath(), "the provenance manifest");
      manifest.put(entry.outputPath(), entry);
    }
    Set<String> pageUrls = new HashSet<>();
    for (SitePage page : site.pages()) {
      if (!pageUrls.add(page.url())) {
        throw new IOException("two pages have the address " + page.url());
      }
      if (!manifest.containsKey(page.url())) {
        claim(claimed, page.url(), "a page");
      }
    }
    claim(claimed, STYLESHEET, "the stylesheet");
    claim(claimed, PROVENANCE, "the provenance manifest file");
    for (String key : extras.keySet()) {
      if (!key.startsWith(ASSETS) || key.length() == ASSETS.length()) {
        throw new IOException("a generated asset must be under " + ASSETS + ": " + key);
      }
      claim(claimed, key, "a generated asset");
    }

    // pages and the manifest must describe the same files
    SiteTree tree = PageTemplate.tree(site);
    for (SitePage page : site.pages()) {
      Provenance entry = manifest.get(page.url());
      if (entry == null || (entry.kind() != Provenance.Kind.PAGE && entry.kind() != Provenance.Kind.GENERATED)) {
        throw new IOException("the page " + page.url() + " has no provenance entry, so it cannot be written");
      }
      if ((entry.kind() == Provenance.Kind.GENERATED) != Site.isGenerated(page)) {
        throw new IOException("the provenance entry of " + page.url() + " says " + entry.kind() + ", which does not match the page");
      }
      files.put(page.url(), PageTemplate.html(page, site, PageTemplate.rootPrefix(page.url()), tree).getBytes(StandardCharsets.UTF_8));
    }
    for (Provenance entry : manifest.values()) {
      switch (entry.kind()) {
        case PAGE, GENERATED -> {
          if (!pageUrls.contains(entry.outputPath())) {
            throw new IOException("the provenance entry " + entry.outputPath() + " names a page that does not exist, so nothing can be written for it");
          }
        }
        case ASSET -> files.put(entry.outputPath(), readImage(repoRoot, entry));
        case PORTAL_ASSET -> throw new IOException("the provenance entry " + entry.outputPath() + " is a portal asset, which only the writer adds");
      }
    }

    files.put(STYLESHEET, stylesheet());
    List<String> everySource = site.pages().stream().filter(p -> !Site.isGenerated(p)).map(p -> p.page().repoPath()).distinct().sorted().toList();
    List<Provenance> recorded = new ArrayList<>(site.manifest());
    recorded.add(new Provenance(STYLESHEET, Provenance.Kind.PORTAL_ASSET, List.of()));
    for (Map.Entry<String, byte[]> extra : extras.entrySet()) {
      files.put(extra.getKey(), extra.getValue());
      recorded.add(new Provenance(extra.getKey(), Provenance.Kind.GENERATED, everySource));
    }
    files.put(PROVENANCE, provenanceJson(recorded).getBytes(StandardCharsets.UTF_8));
    return new Plan(files, recorded);
  }

  /** Reserves an output path: it must be safe and may not equal another, ignoring case (a case-insensitive file system would merge them). */
  private static void claim(Set<String> claimed, String path, String what) throws IOException {
    if (!OutputPaths.isSafe(path)) {
      throw new IOException("the output path '" + path + "' (" + what + ") is not a plain relative path inside the site");
    }
    if (!claimed.add(path.toLowerCase(Locale.ROOT))) {
      throw new IOException("two files of the site would have the same name, ignoring case: " + path);
    }
  }

  private static byte[] readImage(Path repoRoot, Provenance entry) throws IOException {
    String source = entry.outputPath();
    if (entry.sources().size() != 1 || !entry.sources().get(0).equals(source)) {
      throw new IOException("the image " + source + " must have exactly one source, its own repository path: " + entry.sources());
    }
    if (!(source.startsWith("curriculum/") || source.startsWith("docs/"))) {
      throw new IOException("the image " + source + " is outside the publication roots, so it is not copied");
    }
    String extension = source.substring(source.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    if (source.lastIndexOf('.') < source.lastIndexOf('/') || !PublicationPolicy.IMAGE_EXTENSIONS.contains(extension)) {
      throw new IOException("the file " + source + " is not an image type, so it is not copied");
    }
    Path walk = repoRoot;
    for (String segment : source.split("/")) {
      walk = walk.resolve(segment);
      if (Files.isSymbolicLink(walk)) {
        throw new IOException("the image " + source + " is, or is reached through, a symbolic link, which is never followed");
      }
    }
    BasicFileAttributes attributes;
    try {
      attributes = Files.readAttributes(walk, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    } catch (NoSuchFileException e) {
      throw new IOException("the image " + source + " does not exist", e);
    }
    if (!attributes.isRegularFile()) {
      throw new IOException("the image " + source + " is not a regular file");
    }
    if (attributes.size() > LinkResolver.MAX_IMAGE_BYTES) {
      throw new IOException("the image " + source + " is larger than " + LinkResolver.MAX_IMAGE_BYTES + " bytes");
    }
    return Files.readAllBytes(walk);
  }

  private static byte[] stylesheet() throws IOException {
    try (InputStream in = SiteWriter.class.getResourceAsStream(STYLESHEET_RESOURCE)) {
      if (in == null) {
        throw new IOException("the portal's stylesheet is missing from the program (" + STYLESHEET_RESOURCE + ")");
      }
      return in.readAllBytes();
    }
  }

  /** One entry per line, sorted by path, line feeds only, and a final line feed. */
  private static String provenanceJson(List<Provenance> entries) {
    List<Provenance> sorted = new ArrayList<>(entries);
    sorted.sort(Comparator.comparing(Provenance::outputPath));
    StringBuilder b = new StringBuilder("{\n  \"files\": [\n");
    for (int i = 0; i < sorted.size(); i++) {
      Provenance entry = sorted.get(i);
      b.append("    {\"path\": ").append(json(entry.outputPath())).append(", \"kind\": \"").append(entry.kind()).append("\", \"sources\": [");
      List<String> sources = new ArrayList<>(new TreeSet<>(entry.sources()));
      for (int s = 0; s < sources.size(); s++) {
        b.append(s == 0 ? "" : ", ").append(json(sources.get(s)));
      }
      b.append("]}").append(i + 1 < sorted.size() ? ",\n" : "\n");
    }
    return b.append("  ]\n}\n").toString();
  }

  private static String json(String text) {
    StringBuilder b = new StringBuilder("\"");
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      switch (c) {
        case '"' -> b.append("\\\"");
        case '\\' -> b.append("\\\\");
        default -> {
          if (c < 0x20) {
            b.append(String.format("\\u%04x", (int) c));
          } else {
            b.append(c);
          }
        }
      }
    }
    return b.append('"').toString();
  }
}

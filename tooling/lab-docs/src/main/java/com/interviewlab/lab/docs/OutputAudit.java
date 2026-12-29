package com.interviewlab.lab.docs;

import com.interviewlab.lab.curriculum.integrity.NonPublicHostScanner;
import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Checks on the generated site itself (Phase 5, Task 6, F-023 items 1, 5 and 7). The first two checks
 * below read only the output files, so they run on a staged tree, in memory, or on a finished directory.
 * The provenance check also needs the site's manifest and the publication policy, so the pipeline runs it.
 *
 * <ul>
 *   <li>{@code OUTPUT_REMOTE_RESOURCE}: a generated page, stylesheet, script, or image of type SVG would
 *       fetch something from elsewhere; see {@link OutputAuditRemote} for exactly what is looked for. A
 *       link to another site is navigation and is allowed.
 *   <li>{@code OUTPUT_DEVELOPER_PATH}: a file contains the repository's absolute path, the user's home
 *       directory, or a developer-specific path such as {@code /Users/<name>/} (the same rule as
 *       {@code DEVELOPER_PATH} for documents, {@link DocChecks#developerPaths}). Every output file is
 *       searched, whatever its type, because an image can carry a path in its metadata, and each file is
 *       searched in the views {@link SpoilerAudit#views} makes, so a path hidden in an entity, a percent
 *       escape, or a script escape is found too.
 *   <li>{@code OUTPUT_NON_PUBLIC_HOST}: a file contains a host the repository's own scanner ({@link
 *       NonPublicHostScanner}) denies; the site may refer to public hosts only ({@link #nonPublicHosts}).
 *   <li>{@code OUTPUT_WITHOUT_PROVENANCE}, {@code PROVENANCE_WITHOUT_OUTPUT}, {@code
 *       OUTPUT_SOURCE_NOT_PUBLISHABLE}, {@code DUPLICATE_PROVENANCE}: the manifest and the output file
 *       list describe the same files, and every source a file names is a page or an image that {@link
 *       PublicationPolicy} publishes ({@link #provenance}).
 * </ul>
 *
 * Violations are sorted by file, code, then message; each file path is relative to the site root.
 */
final class OutputAudit {

  /** A path shorter than this (once trailing separators are dropped) would match unrelated text, so it names nothing. */
  static final int MIN_DISTINCTIVE_LENGTH = 4;

  private OutputAudit() {}

  /** Both checks. {@code userHome} is the user's home directory, for example {@code Path.of(System.getProperty("user.home"))}. */
  static List<Violation> audit(Map<String, byte[]> files, Path repoRoot, Path userHome) {
    List<Violation> violations = new ArrayList<>(remoteResources(files));
    violations.addAll(developerPaths(files, repoRoot, userHome));
    // a stable sort: within one file and code the order stays the line order of the findings
    violations.sort(Comparator.comparing((Violation v) -> v.file().toString()).thenComparing(Violation::code));
    return List.copyOf(violations);
  }

  /** Reads every regular file under {@code outputDir} and runs both checks. */
  static List<Violation> auditDirectory(Path outputDir, Path repoRoot, Path userHome) throws IOException {
    return audit(SpoilerAudit.readOutput(outputDir), repoRoot, userHome);
  }

  /**
   * The provenance check (F-023 item 1): the output files and the manifest describe the same files, and
   * every source is published. {@link OutputDirectory#MARKER} and {@link SiteWriter#PROVENANCE} at the top
   * level are the two files the manifest does not list; the same names anywhere else are ordinary files.
   *
   * <ul>
   *   <li>{@code OUTPUT_WITHOUT_PROVENANCE}: an output file no entry lists, or an entry (other than a
   *       portal asset) that names no source.
   *   <li>{@code PROVENANCE_WITHOUT_OUTPUT}: an entry whose file is not in the output.
   *   <li>{@code OUTPUT_SOURCE_NOT_PUBLISHABLE}: a source that {@link PublicationPolicy#decide} does not
   *       publish (a hint, an untracked file, a link, a file outside the roots, a file that does not exist).
   *   <li>{@code DUPLICATE_PROVENANCE}: two entries for one file, or for files that a case-insensitive file
   *       system would make one.
   * </ul>
   *
   * Each violation names the output file it is about; violations are sorted by file, code, then message.
   */
  static List<Violation> provenance(Set<String> outputFiles, List<Provenance> manifest, PublicationPolicy policy) {
    Set<Violation> violations = new LinkedHashSet<>();
    Map<String, Integer> entriesByPath = new TreeMap<>();
    Map<String, Set<String>> pathsByFoldedName = new TreeMap<>();
    for (Provenance entry : manifest) {
      entriesByPath.merge(entry.outputPath(), 1, Integer::sum);
      pathsByFoldedName.computeIfAbsent(entry.outputPath().toLowerCase(java.util.Locale.ROOT), k -> new TreeSet<>()).add(entry.outputPath());
    }
    for (Map.Entry<String, Integer> entry : entriesByPath.entrySet()) {
      if (entry.getValue() > 1) {
        violations.add(new Violation("DUPLICATE_PROVENANCE", Path.of(entry.getKey()), "the provenance manifest has " + entry.getValue() + " entries for " + entry.getKey() + ": a file has exactly one entry, so it is not clear which sources it came from"));
      }
    }
    for (Set<String> paths : pathsByFoldedName.values()) {
      if (paths.size() > 1) {
        for (String path : paths) {
          violations.add(new Violation("DUPLICATE_PROVENANCE", Path.of(path), "the provenance manifest has entries for " + paths + ", which differ only in case: a case-insensitive file system makes them one file"));
        }
      }
    }
    for (String file : outputFiles) {
      if (!exemptFromProvenance(file) && !entriesByPath.containsKey(file)) {
        violations.add(new Violation("OUTPUT_WITHOUT_PROVENANCE", Path.of(file), "the output file " + file + " has no entry in the provenance manifest, so nothing says which published source it came from: find the generator step that writes it and record its sources, or stop writing it"));
      }
    }
    for (String path : entriesByPath.keySet()) {
      if (!outputFiles.contains(path)) {
        violations.add(new Violation("PROVENANCE_WITHOUT_OUTPUT", Path.of(path), "the provenance manifest lists " + path + ", but there is no such file in the output: the manifest and the site have drifted apart"));
      }
    }
    for (Provenance entry : manifest) {
      if (entry.kind() != Provenance.Kind.PORTAL_ASSET && entry.sources().isEmpty()) {
        violations.add(new Violation("OUTPUT_WITHOUT_PROVENANCE", Path.of(entry.outputPath()), "the provenance entry of " + entry.outputPath() + " (" + entry.kind() + ") names no source: only the portal's own assets have none"));
      }
      for (String source : entry.sources()) {
        PublicationPolicy.Decision decision = policy.decide(source);
        if (!decision.published()) {
          violations.add(
              new Violation(
                  "OUTPUT_SOURCE_NOT_PUBLISHABLE",
                  Path.of(entry.outputPath()),
                  "the output file " + entry.outputPath() + " was derived from '" + source + "', which the publication policy does not publish (" + decision.kind() + (decision.reason().isEmpty() ? "" : ": " + decision.reason()) + "): a page may be built only from published sources"));
        }
      }
    }
    List<Violation> sorted = new ArrayList<>(violations);
    sort(sorted);
    return List.copyOf(sorted);
  }

  private static boolean exemptFromProvenance(String file) {
    return file.equals(OutputDirectory.MARKER) || file.equals(SiteWriter.PROVENANCE);
  }

  /**
   * Runs the repository's {@link NonPublicHostScanner} over the output (ADR-0006: public hosts only, in
   * the sources and in the generated site). The scanner reads a directory, so the files are written to a
   * scratch directory first, one flat file each: the scanner skips directories by name ({@code out},
   * {@code dist}, {@code target}, ...), and a page's path must not decide whether it is scanned. The
   * scratch directory is removed. The message names the file and line, never the host.
   */
  static List<Violation> nonPublicHosts(Map<String, byte[]> files) throws IOException {
    Path scratch = Files.createTempDirectory("lab-docs-hosts");
    try {
      Map<Path, String> nameOf = new LinkedHashMap<>();
      int number = 0;
      for (Map.Entry<String, byte[]> file : new TreeMap<>(files).entrySet()) {
        Path flat = scratch.resolve("f" + number++);
        Files.write(flat, file.getValue());
        nameOf.put(flat, file.getKey());
      }
      List<Violation> violations = new ArrayList<>();
      for (NonPublicHostScanner.Finding finding : NonPublicHostScanner.defaults().scan(scratch)) {
        violations.add(
            new Violation(
                "OUTPUT_NON_PUBLIC_HOST",
                Path.of(nameOf.get(finding.file())),
                "line " + finding.lineNumber() + " refers to a non-public host (the repository's host scanner objects): the site may refer to public hosts only, so remove the reference or find the generator step that writes it"));
      }
      sort(violations);
      return List.copyOf(violations);
    } finally {
      deleteTree(scratch);
    }
  }

  private static void deleteTree(Path directory) throws IOException {
    try (java.util.stream.Stream<Path> walk = Files.walk(directory)) {
      for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
        Files.delete(path);
      }
    }
  }

  /** Everything in the markup, CSS, and script files that would be fetched from elsewhere. */
  static List<Violation> remoteResources(Map<String, byte[]> files) {
    List<Violation> violations = new ArrayList<>();
    for (Map.Entry<String, byte[]> file : new TreeMap<>(files).entrySet()) {
      String text = new String(file.getValue(), StandardCharsets.UTF_8);
      for (OutputAuditRemote.Finding finding : OutputAuditRemote.scan(file.getKey(), text)) {
        violations.add(
            new Violation(
                "OUTPUT_REMOTE_RESOURCE",
                Path.of(file.getKey()),
                "line " + finding.line() + ": " + finding.what() + ". The site must load nothing from elsewhere, so that it works offline from file://: serve the resource from the site itself (an ordinary link to another site is allowed, a loaded resource is not)"));
      }
    }
    return List.copyOf(violations);
  }

  /** Files that contain the repository's path, the user's home directory, or any developer-specific path. */
  static List<Violation> developerPaths(Map<String, byte[]> files, Path repoRoot, Path userHome) {
    Map<String, Set<String>> needles = new LinkedHashMap<>();
    needles.put("the repository's absolute path", variants(repoRoot));
    needles.put("the user's home directory", variants(userHome));
    Set<String> known = new LinkedHashSet<>();
    needles.values().forEach(known::addAll);
    List<Violation> violations = new ArrayList<>();
    for (Map.Entry<String, byte[]> file : new TreeMap<>(files).entrySet()) {
      String text = new String(file.getValue(), StandardCharsets.UTF_8);
      Set<String> reasons = new LinkedHashSet<>();
      for (String view : SpoilerAudit.views(text, true)) {
        String slashes = view.replace('\\', '/');
        for (Map.Entry<String, Set<String>> needle : needles.entrySet()) {
          for (String variant : needle.getValue()) {
            if (view.contains(variant) || slashes.contains(variant)) {
              reasons.add(needle.getKey());
            }
          }
        }
        for (DocChecks.DeveloperPath path : DocChecks.developerPaths(view)) {
          String shown = path.path().replace('\\', '/');
          // the repository's own path and the home directory are reported as such, not a second time as a pattern
          if (known.stream().noneMatch(k -> k.startsWith(shown) || shown.startsWith(k))) {
            reasons.add("a developer-specific path (" + path.path() + ")");
          }
        }
      }
      for (String reason : reasons) {
        violations.add(
            new Violation(
                "OUTPUT_DEVELOPER_PATH",
                Path.of(file.getKey()),
                "the output contains " + reason + ": the site must be the same on every machine and must not reveal where it was built; find which page or generator step writes it and use a relative path or a placeholder"));
      }
    }
    sort(violations);
    return List.copyOf(violations);
  }

  /**
   * The strings that name {@code path} in output: as given, as its real path when it exists, each with
   * {@code /} separators. A path too short to be distinctive ({@value #MIN_DISTINCTIVE_LENGTH} characters) names nothing.
   */
  static Set<String> variants(Path path) {
    Set<String> spellings = new LinkedHashSet<>();
    if (path == null || path.toString().isBlank()) {
      return spellings;
    }
    List<Path> forms = new ArrayList<>();
    forms.add(path.toAbsolutePath().normalize());
    try {
      forms.add(path.toRealPath());
    } catch (IOException | RuntimeException e) {
      // a path that does not exist has only the spelling it was given
    }
    for (Path form : forms) {
      String text = form.toString().replace('\\', '/').replaceAll("/+$", "");
      if (text.length() >= MIN_DISTINCTIVE_LENGTH) {
        spellings.add(text);
      }
    }
    return spellings;
  }

  private static void sort(List<Violation> violations) {
    violations.sort(Comparator.comparing((Violation v) -> v.file().toString()).thenComparing(Violation::code).thenComparing(Violation::message));
  }
}

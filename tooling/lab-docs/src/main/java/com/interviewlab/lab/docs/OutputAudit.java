package com.interviewlab.lab.docs;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Checks on the generated site itself (Phase 5, Task 6, F-023 items 5 and 7). These two checks read only
 * the output files, so they run on a staged tree, in memory, or on a finished directory. (The provenance
 * check, that every output file came from a published source, needs the site's manifest and is the
 * pipeline's.)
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

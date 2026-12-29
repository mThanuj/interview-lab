package com.interviewlab.lab.docs;

import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Decides which Markdown files become pages, and why the others do not. It keeps no rule of its own:
 * every decision comes from {@link PublicationPolicy}, so a page, a copied asset, and a search
 * entry can never disagree about what is published.
 */
final class SourceSelector {

  /** At most this many untracked files are named in a warning; the rest are counted. */
  static final int MAX_NAMED = 10;

  private static final Set<String> SKIPPED_DIRECTORIES = Set.of(".git", "target", ".lab", "node_modules");

  /**
   * @param pages repository-relative paths, {@code /}-separated and sorted
   * @param excluded Markdown files inside the publication roots that policy keeps out, with the reason
   */
  record Selection(List<String> pages, Map<String, String> excluded, List<Violation> violations, List<String> warnings) {}

  /** The units whose {@code unit.yaml} is tracked, and a warning for each other one. */
  record TrackedUnits(List<LoadedUnit> units, List<String> warnings) {}

  private SourceSelector() {}

  static TrackedUnits trackedUnits(Path repoRoot, TrackedFiles tracked, List<LoadedUnit> units) {
    List<LoadedUnit> kept = new ArrayList<>();
    List<String> warnings = new ArrayList<>();
    for (LoadedUnit unit : units) {
      if (tracked.contains(slashed(repoRoot.relativize(unit.unitFile())))) {
        kept.add(unit);
      } else {
        warnings.add("unit " + unit.metadata().id() + " is left out: its unit.yaml is not tracked by git (git add it to publish the unit)");
      }
    }
    return new TrackedUnits(kept, warnings);
  }

  static Selection select(Path repoRoot, TrackedFiles tracked, List<LoadedUnit> units) throws IOException {
    PublicationPolicy policy = new PublicationPolicy(repoRoot, tracked, units);
    List<String> pages = new ArrayList<>();
    Map<String, String> excluded = new TreeMap<>();
    List<Violation> violations = new ArrayList<>();
    List<String> warnings = new ArrayList<>();
    Map<String, String> urls = new HashMap<>();

    for (String path : tracked.files()) {
      if (!path.endsWith(".md")) {
        continue;
      }
      PublicationPolicy.Decision decision = policy.decide(path);
      switch (decision.kind()) {
        case PAGE -> {
          if (!Files.exists(repoRoot.resolve(path), LinkOption.NOFOLLOW_LINKS)) {
            warnings.add(path + " is tracked but missing from the working tree, so it is not published");
            continue;
          }
          String url;
          try {
            url = PageUrls.of(path);
          } catch (IllegalArgumentException e) {
            violations.add(new Violation("UNSAFE_PAGE_PATH", repoRoot.resolve(path), "this file name cannot be a page address: use letters, digits, '.', '_' and '-' only"));
            continue;
          }
          String previous = urls.put(url.toLowerCase(Locale.ROOT), path);
          if (previous != null) {
            violations.add(new Violation("DUPLICATE_PAGE_URL", repoRoot.resolve(path), previous + " and " + path + " would be the same page (addresses are compared without regard to case)"));
          }
          pages.add(path);
        }
        case EXCLUDED -> excluded.put(path, decision.reason());
        case SYMLINK -> warnings.add(path + " is a symbolic link (or is reached through one), so it is not published");
        default -> {
          // outside the roots, untracked, or an escape: not a page, and nothing to report for a tracked file
        }
      }
    }

    if (!tracked.workingTreeMode()) {
      warnings.addAll(untrackedWarnings(repoRoot, policy));
    }
    return new Selection(List.copyOf(pages), Map.copyOf(excluded), List.copyOf(violations), List.copyOf(warnings));
  }

  /** Untracked Markdown under the publication roots that would otherwise have been pages. */
  private static List<String> untrackedWarnings(Path repoRoot, PublicationPolicy policy) throws IOException {
    TreeSet<String> found = new TreeSet<>();
    for (String root : List.of("README.md", "CONTRIBUTING.md", "curriculum", "docs")) {
      Path start = repoRoot.resolve(root);
      if (!Files.exists(start, LinkOption.NOFOLLOW_LINKS)) {
        continue;
      }
      Files.walkFileTree(
          start,
          new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
              return SKIPPED_DIRECTORIES.contains(dir.getFileName().toString()) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
              String relative = slashed(repoRoot.relativize(file));
              if (attrs.isRegularFile() && relative.endsWith(".md") && policy.decide(relative).kind() == PublicationPolicy.Kind.UNTRACKED) {
                found.add(relative);
              }
              return FileVisitResult.CONTINUE;
            }
          });
    }
    List<String> warnings = new ArrayList<>();
    int named = 0;
    for (String path : found) {
      if (named++ < MAX_NAMED) {
        warnings.add(path + " is not tracked by git, so it is not published (git add it to publish it)");
      }
    }
    if (found.size() > MAX_NAMED) {
      warnings.add((found.size() - MAX_NAMED) + " more untracked Markdown files are not published");
    }
    return warnings;
  }

  private static String slashed(Path relative) {
    StringBuilder b = new StringBuilder();
    for (Path part : relative) {
      if (b.length() > 0) {
        b.append('/');
      }
      b.append(part);
    }
    return b.toString();
  }
}

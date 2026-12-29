package com.interviewlab.lab.docs;

import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The one decision about what may be published (Independent Review 007, F-023, D-070). Every page,
 * every copied asset, every search entry, and every generated page is derived from a path that this
 * policy has approved.
 *
 * <p>It works on repository-relative paths and answers from the path itself, the files git tracks,
 * and the file system: a symbolic link anywhere on the way makes a path unpublishable, because it
 * can lead outside the roots or into an excluded directory. Exclusion names are matched in lower
 * case on every segment, because on a case-insensitive file system {@code HINTS} reaches {@code hints}.
 */
final class PublicationPolicy {

  enum Kind {
    PAGE,
    ASSET,
    EXCLUDED,
    OUTSIDE_ROOTS,
    UNTRACKED,
    SYMLINK,
    ESCAPES
  }

  record Decision(Kind kind, String reason) {
    boolean published() {
      return kind == Kind.PAGE || kind == Kind.ASSET;
    }
  }

  /** The image types a page may show (the only files besides Markdown that are ever copied). */
  static final Set<String> IMAGE_EXTENSIONS = Set.of("png", "jpg", "jpeg", "gif", "svg", "webp");

  private final Path repoRoot;
  private final TrackedFiles tracked;
  /** Lower-case, slash-terminated repository paths of every unit's declared hints directory. */
  private final List<String> hintDirectories = new ArrayList<>();

  PublicationPolicy(Path repoRoot, TrackedFiles tracked, List<LoadedUnit> units) {
    this.repoRoot = repoRoot;
    this.tracked = tracked;
    for (LoadedUnit unit : units) {
      String declared = unit.metadata().hints();
      if (declared == null || declared.isBlank()) {
        continue;
      }
      Path unitDirectory = unit.unitDir().normalize();
      Path hints = unitDirectory.resolve(declared).normalize();
      if (hints.startsWith(repoRoot) && !hints.equals(unitDirectory) && hints.startsWith(unitDirectory)) {
        hintDirectories.add(slashed(repoRoot.relativize(hints)).toLowerCase(Locale.ROOT) + "/");
      }
    }
  }

  Decision decide(String repoPath) {
    if (repoPath.isEmpty() || repoPath.startsWith("/") || repoPath.contains("\\")) {
      return new Decision(Kind.ESCAPES, "not a path inside the repository");
    }
    List<String> segments = new ArrayList<>();
    for (String part : repoPath.split("/")) {
      if (part.isEmpty() || part.equals(".")) {
        continue;
      }
      if (part.equals("..")) {
        if (segments.isEmpty()) {
          return new Decision(Kind.ESCAPES, "leaves the repository");
        }
        segments.remove(segments.size() - 1);
      } else {
        segments.add(part);
      }
    }
    if (segments.isEmpty()) {
      return new Decision(Kind.OUTSIDE_ROOTS, "the repository root is not a file");
    }
    String path = String.join("/", segments);

    boolean rootFile = segments.size() == 1 && (path.equals("README.md") || path.equals("CONTRIBUTING.md"));
    boolean inRoots = rootFile || (segments.size() > 1 && (segments.get(0).equals("curriculum") || segments.get(0).equals("docs")));
    if (!inRoots) {
      return new Decision(Kind.OUTSIDE_ROOTS, "not under a publication root");
    }

    Path walk = repoRoot;
    for (String segment : segments) {
      walk = walk.resolve(segment);
      if (Files.isSymbolicLink(walk)) {
        return new Decision(Kind.SYMLINK, "a symbolic link is never published");
      }
      if (!Files.exists(walk, LinkOption.NOFOLLOW_LINKS)) {
        break;
      }
    }

    String excluded = excludedReason(segments, path);
    if (excluded != null) {
      return new Decision(Kind.EXCLUDED, excluded);
    }
    if (!tracked.contains(path)) {
      return new Decision(Kind.UNTRACKED, "not tracked by git");
    }
    String extension = path.substring(path.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    if (path.lastIndexOf('.') > path.lastIndexOf('/')) {
      if (extension.equals("md")) {
        return new Decision(Kind.PAGE, "");
      }
      if (IMAGE_EXTENSIONS.contains(extension)) {
        return new Decision(Kind.ASSET, "");
      }
    }
    return new Decision(Kind.EXCLUDED, "not a publishable file type");
  }

  private String excludedReason(List<String> segments, String path) {
    for (String segment : segments) {
      switch (segment.toLowerCase(Locale.ROOT)) {
        case "hints" -> {
          return "hint";
        }
        case "_templates" -> {
          return "template";
        }
        case "reference-solutions" -> {
          return "reference solution";
        }
        case ".lab", ".git", "target", "node_modules" -> {
          return "generated or private";
        }
        default -> {
          // not an excluded name
        }
      }
    }
    String withSlash = path.toLowerCase(Locale.ROOT) + "/";
    for (String hints : hintDirectories) {
      if (withSlash.startsWith(hints)) {
        return "hint";
      }
    }
    return null;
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

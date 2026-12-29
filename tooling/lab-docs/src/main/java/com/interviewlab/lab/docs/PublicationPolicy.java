package com.interviewlab.lab.docs;

import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.text.Normalizer;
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
  private final Path realRoot;
  private final TrackedFiles tracked;
  /** Folded (see {@code fold}), slash-terminated repository paths of every unit's declared hints directory. */
  private final List<String> hintDirectories = new ArrayList<>();

  PublicationPolicy(Path repoRoot, TrackedFiles tracked, List<LoadedUnit> units) {
    this.repoRoot = repoRoot;
    this.tracked = tracked;
    Path real;
    try {
      real = repoRoot.toRealPath();
    } catch (IOException e) {
      real = repoRoot.toAbsolutePath().normalize();
    }
    this.realRoot = real;
    for (LoadedUnit unit : units) {
      String declared = unit.metadata().hints();
      if (declared == null || declared.isBlank()) {
        continue;
      }
      Path unitDirectory = unit.unitDir().normalize();
      Path hints = unitDirectory.resolve(declared).normalize();
      if (hints.startsWith(repoRoot) && !hints.equals(unitDirectory) && hints.startsWith(unitDirectory)) {
        hintDirectories.add(fold(slashed(repoRoot.relativize(hints))) + "/");
      }
    }
  }

  /**
   * The spelling of {@code repoPath} that the file system and git know it by, or {@code null} if the
   * path names no existing file, goes through a symbolic link, or leaves the repository. On a
   * case-insensitive file system {@code DOCS/A.MD} and {@code docs/a.md} are the same file; this is how
   * both come to the one spelling that is tracked, whichever way a link wrote it. It is a spelling
   * only: it does not say whether the file may be published, {@link #decide} does.
   */
  String canonicalPath(String repoPath) {
    List<String> written = normalise(repoPath);
    if (written == null || written.isEmpty()) {
      return null;
    }
    Walk walk = walk(written);
    // A symbolic link stops the walk before it is counted as existing, so it also gives null here.
    return walk.escapes || walk.existing != written.size() ? null : String.join("/", walk.segments);
  }

  Decision decide(String repoPath) {
    List<String> written = normalise(repoPath);
    if (written == null) {
      return new Decision(Kind.ESCAPES, repoPath.isEmpty() || repoPath.startsWith("/") || repoPath.contains("\\") ? "not a path inside the repository" : "leaves the repository");
    }
    if (written.isEmpty()) {
      return new Decision(Kind.OUTSIDE_ROOTS, "the repository root is not a file");
    }
    Walk walk = walk(written);
    if (walk.escapes) {
      return new Decision(Kind.ESCAPES, "leaves the repository");
    }
    // Every decision below is about the real spelling of the path where the file exists, so a link
    // that writes DOCS for docs is judged as the file it reaches. A file that does not exist can only be
    // judged as written, and is then never published, because nothing tracked has that spelling.
    List<String> segments = walk.segments;
    String path = String.join("/", segments);

    boolean rootFile = segments.size() == 1 && (path.equals("README.md") || path.equals("CONTRIBUTING.md"));
    boolean inRoots = rootFile || (segments.size() > 1 && (segments.get(0).equals("curriculum") || segments.get(0).equals("docs")));
    if (!inRoots) {
      return new Decision(Kind.OUTSIDE_ROOTS, "not under a publication root");
    }
    if (walk.symlink) {
      return new Decision(Kind.SYMLINK, "a symbolic link is never published");
    }

    // An exclusion applies to the spelling written and to the real spelling: either one is enough.
    String excluded = excludedReason(written, String.join("/", written));
    if (excluded == null) {
      excluded = excludedReason(segments, path);
    }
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

  /** The path split into segments with {@code .} and {@code ..} applied, or {@code null} if it is not a path inside the repository. */
  private static List<String> normalise(String repoPath) {
    if (repoPath.isEmpty() || repoPath.startsWith("/") || repoPath.contains("\\")) {
      return null;
    }
    List<String> segments = new ArrayList<>();
    for (String part : repoPath.split("/")) {
      if (part.isEmpty() || part.equals(".")) {
        continue;
      }
      if (part.equals("..")) {
        if (segments.isEmpty()) {
          return null;
        }
        segments.remove(segments.size() - 1);
      } else {
        segments.add(part);
      }
    }
    return segments;
  }

  /**
   * What the file system says about a written path.
   *
   * @param segments the path with the part that exists spelled as the file system spells it
   * @param existing how many leading segments exist
   * @param symlink whether a symbolic link is on the way (the walk stops there)
   * @param escapes whether the real file is outside the repository
   */
  private record Walk(List<String> segments, int existing, boolean symlink, boolean escapes) {}

  private Walk walk(List<String> written) {
    Path walk = repoRoot;
    int existing = 0;
    boolean symlink = false;
    for (String segment : written) {
      walk = walk.resolve(segment);
      if (Files.isSymbolicLink(walk)) {
        symlink = true;
        break;
      }
      if (!Files.exists(walk, LinkOption.NOFOLLOW_LINKS)) {
        break;
      }
      existing++;
    }
    List<String> segments = new ArrayList<>();
    if (existing > 0) {
      try {
        // No symbolic link is among the first `existing` segments, so this is the real spelling of that part.
        Path real = repoRoot.resolve(String.join("/", written.subList(0, existing))).toRealPath();
        if (!real.startsWith(realRoot)) {
          return new Walk(written, existing, symlink, true);
        }
        for (Path part : realRoot.relativize(real)) {
          segments.add(part.toString());
        }
      } catch (IOException e) {
        // Unreadable now: judge it as written, which is never published as another spelling's file.
        segments.addAll(written.subList(0, existing));
      }
    }
    segments.addAll(written.subList(existing, written.size()));
    return new Walk(segments, existing, symlink, false);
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
    String withSlash = fold(path) + "/";
    for (String hints : hintDirectories) {
      if (withSlash.startsWith(hints)) {
        return "hint";
      }
    }
    return null;
  }

  /** A name as it is compared with a declared hints directory: in one Unicode form and one case. */
  private static String fold(String name) {
    return Normalizer.normalize(name, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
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

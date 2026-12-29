package com.interviewlab.lab.docs;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Where the portal may be written, and how an existing portal is replaced (Independent Review 007,
 * F-022, D-069). Nothing here assumes a directory can be replaced atomically: it cannot.
 *
 * <p>{@link #resolve} decides on canonical paths, so a symbolic link in the path, or an alias of the
 * repository, cannot get around a rule, and it touches nothing.
 */
final class OutputDirectory {

  /** Present in every directory the portal has written; the portal empties only a directory that holds it. */
  static final String MARKER = ".lab-portal";

  /** Where a canonical output is, split into the parent that holds it and its own name. */
  record Target(Path canonicalOut, Path parent, String name) {}

  private OutputDirectory() {}

  /**
   * Resolves {@code requested} to a canonical target, or throws {@link UnsafeOutputException}. Nothing
   * is created or changed.
   *
   * <ol>
   *   <li>No {@code ..} segment (lexical normalisation is unsound once symbolic links are involved).
   *   <li>The <em>parent</em> of the output is made canonical: its deepest existing ancestor is resolved
   *       with {@code toRealPath()}, which follows every link (including links in parent directories)
   *       and returns the true spelling on a case-insensitive file system; the rest is appended.
   *   <li>The <em>leaf</em> is never resolved through the file system. It is taken as typed and looked
   *       at once, without following links: a link is refused, and an existing leaf must be a
   *       directory. This is deliberate. Another build may be renaming the output at this moment (it is
   *       missing for the span of two renames), and on macOS {@code toRealPath()} of a directory that is
   *       being renamed can return the name it has just been given, so a second build would take the
   *       first build's old copy for the output.
   *   <li>The output may not be, contain, or lie inside the repository, its {@code .lab/} (progress and
   *       logs), or its {@code .git/}, compared segment by segment and ignoring case, so that no
   *       spelling gets around it on either kind of file system; the one exception is
   *       {@code .lab/portal}, spelled exactly.
   * </ol>
   *
   * <p>Whether a non-empty directory is one the portal wrote (it holds the marker as a regular file) is
   * decided by {@link #replace}, under the output's lock. It cannot be decided here: this runs before
   * the lock, so it could observe another build between its two renames and refuse a portal that is
   * perfectly good.
   */
  static Target resolve(Path repoRoot, Path requested) throws IOException {
    Path absolute = requested.toAbsolutePath();
    for (Path part : absolute) {
      if (part.toString().equals("..")) {
        throw new UnsafeOutputException("the output path may not contain '..': " + requested);
      }
    }
    absolute = absolute.normalize();
    Path leaf = absolute.getFileName();
    Path requestedParent = absolute.getParent();
    if (leaf == null || requestedParent == null) {
      throw new UnsafeOutputException("the filesystem root cannot be an output");
    }

    Deque<Path> remaining = new ArrayDeque<>();
    Path existing = requestedParent;
    while (existing != null && !Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
      remaining.addFirst(existing.getFileName());
      existing = existing.getParent();
    }
    if (existing == null) {
      throw new UnsafeOutputException("no part of the output path exists: " + requested);
    }
    Path canonicalParent;
    try {
      canonicalParent = existing.toRealPath();
    } catch (IOException e) {
      throw new UnsafeOutputException("the output path cannot be resolved (a dangling link?): " + requested);
    }
    for (Path part : remaining) {
      canonicalParent = canonicalParent.resolve(part);
    }
    Path canonical = canonicalParent.resolve(leaf.toString());

    try {
      BasicFileAttributes attributes = Files.readAttributes(canonical, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
      if (attributes.isSymbolicLink()) {
        throw new UnsafeOutputException("the output is a symbolic link, which is never followed: " + requested);
      }
      if (!attributes.isDirectory()) {
        throw new UnsafeOutputException("the output exists and is not a directory: " + canonical);
      }
    } catch (NoSuchFileException absent) {
      // nothing there yet, or another build has it moved aside for a moment: either way, it is fine
    }

    Path repo = repoRoot.toRealPath();
    Path lab = realOrLexical(repo.resolve(".lab"));
    Path portalHome = lab.resolve("portal");
    if (!canonical.startsWith(portalHome)) {
      for (Path guarded : List.of(repo, lab, realOrLexical(repo.resolve(".git")))) {
        if (startsWithIgnoringCase(canonical, guarded) || startsWithIgnoringCase(guarded, canonical)) {
          throw new UnsafeOutputException(
              "the output " + canonical + " is, contains, or lies inside " + guarded + ", which holds the repository, learner progress, or git data;"
                  + " the portal may be written outside the repository or to " + portalHome);
        }
      }
    }
    return new Target(canonical, canonicalParent, leaf.toString());
  }

  /** Path.startsWith, segment by segment, ignoring case: a protected place may not be reached by respelling it. */
  private static boolean startsWithIgnoringCase(Path path, Path prefix) {
    if (!java.util.Objects.equals(path.getRoot(), prefix.getRoot()) || prefix.getNameCount() > path.getNameCount()) {
      return false;
    }
    for (int i = 0; i < prefix.getNameCount(); i++) {
      if (!path.getName(i).toString().equalsIgnoreCase(prefix.getName(i).toString())) {
        return false;
      }
    }
    return true;
  }

  /** What a build writes into the stage directory it is given. */
  @FunctionalInterface
  interface Populate {
    void into(Path stage) throws IOException;
  }

  /**
   * Replaces the output with whatever {@code populate} writes. Recovery of an earlier crashed build
   * runs first. The new site is staged next to the output (marked from its first operation), the old
   * one is renamed aside, the stage is renamed in, and the old one is deleted last. The output path
   * therefore only ever names a complete site, or nothing at all for the span of two renames. If
   * putting the stage in place fails, the old site is renamed back; if that fails too, nothing is
   * deleted and {@link PreviousPortalPreservedException} says where the old site is.
   *
   * @return warnings (leftovers that were kept, an old site that could not be deleted)
   */
  static List<String> replace(Target target, FileOps ops, Populate populate) throws IOException {
    ops.createDirectories(target.parent());
    recheck(target);
    try (OutputLock ignored = OutputLock.acquire(target)) {
      return replaceLocked(target, ops, populate);
    }
  }

  private static List<String> replaceLocked(Target target, FileOps ops, Populate populate) throws IOException {
    List<String> warnings = new ArrayList<>(recover(target, ops));
    requireOurs(target);
    Path stage = target.parent().resolve("." + target.name() + ".build-" + token());
    try {
      ops.createDirectories(stage);
      ops.write(stage.resolve(MARKER), new byte[0]);
      populate.into(stage);
      recheck(target);
      Path old = null;
      if (ops.exists(target.canonicalOut())) {
        old = target.parent().resolve("." + target.name() + ".old-" + token());
        ops.rename(target.canonicalOut(), old);
      }
      try {
        ops.rename(stage, target.canonicalOut());
      } catch (IOException | RuntimeException failure) {
        if (old != null) {
          try {
            ops.rename(old, target.canonicalOut());
          } catch (IOException | RuntimeException restoreFailure) {
            failure.addSuppressed(restoreFailure);
            throw new PreviousPortalPreservedException(old, failure);
          }
        }
        throw failure;
      }
      if (old != null) {
        try {
          ops.deleteTree(old);
        } catch (IOException e) {
          warnings.add(old + " could not be deleted (" + e.getMessage() + "); the next build removes it");
        }
      }
      return warnings;
    } finally {
      if (ops.exists(stage)) {
        try {
          ops.deleteTree(stage);
        } catch (IOException ignored) {
          // best effort: a stale stage is marked, and the next build removes it
        }
      }
    }
  }

  /** A non-empty output is replaced only if the portal wrote it, which the marker (a regular file, never a link) shows. */
  private static void requireOurs(Target target) throws IOException {
    Path out = target.canonicalOut();
    if (Files.isDirectory(out, LinkOption.NOFOLLOW_LINKS) && !isEmpty(out) && !Files.isRegularFile(out.resolve(MARKER), LinkOption.NOFOLLOW_LINKS)) {
      throw new UnsafeOutputException("the output directory is not empty and was not written by the portal (it has no " + MARKER + " file), so it is left alone: " + out);
    }
  }

  /**
   * Fails if the directory that holds the output is no longer the canonical directory
   * {@link #resolve} saw, for example because a path component has since become a symbolic link.
   * This narrows, and cannot close, the window between deciding and writing: a process with write
   * access to the parent can still race it, which is outside what the portal defends against.
   */
  private static void recheck(Target target) throws IOException {
    Path now;
    try {
      now = target.parent().toRealPath();
    } catch (IOException e) {
      throw new UnsafeOutputException("the directory that holds the output changed after it was checked and can no longer be resolved: " + target.parent());
    }
    if (!now.equals(target.parent())) {
      throw new UnsafeOutputException("the directory that holds the output changed after it was checked (" + target.parent() + " now resolves to " + now + "), so nothing was written");
    }
  }

  /**
   * Cleans up after a build that was killed. Only directories that are ours are touched: a real
   * directory (never a link) named {@code .<name>.build-<12 hex>} or {@code .<name>.old-<12 hex>}
   * that holds the marker (or, for a stage, is still empty). Anything else with such a name is left
   * and reported. The caller holds the output's {@link OutputLock}, so no other build is running.
   *
   * <ul>
   *   <li>Stale stages are deleted.
   *   <li>If the output is missing, the newest previous portal that was moved aside is moved back (the
   *       build died between its two renames); any older ones are kept and reported.
   *   <li>If the output is present and complete, previous portals moved aside are deleted (the build
   *       died after its second rename).
   * </ul>
   *
   * @throws PreviousPortalPreservedException if a previous portal has to be moved back and cannot be
   *     (nothing is built or deleted in that case)
   */
  static List<String> recover(Target target, FileOps ops) throws IOException {
    List<String> warnings = new ArrayList<>();
    if (!Files.isDirectory(target.parent(), LinkOption.NOFOLLOW_LINKS)) {
      return warnings;
    }
    java.util.regex.Pattern ours = java.util.regex.Pattern.compile("\\." + java.util.regex.Pattern.quote(target.name()) + "\\.(build|old)-[0-9a-f]{12}");
    List<Path> stages = new ArrayList<>();
    List<Path> olds = new ArrayList<>();
    for (Path entry : list(target.parent())) {
      java.util.regex.Matcher match = ours.matcher(entry.getFileName().toString());
      if (!match.matches()) {
        continue;
      }
      boolean stage = match.group(1).equals("build");
      if (!Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) {
        warnings.add(entry + " is not a directory the portal made, so it is left alone");
      } else if (Files.isRegularFile(entry.resolve(MARKER), LinkOption.NOFOLLOW_LINKS) || (stage && isEmpty(entry))) {
        (stage ? stages : olds).add(entry);
      } else {
        warnings.add(entry + " looks like portal build output but has no " + MARKER + " file, so it is left alone");
      }
    }

    for (Path stage : stages) {
      try {
        ops.deleteTree(stage);
      } catch (IOException e) {
        warnings.add(stage + " is a stale build directory that could not be deleted (" + e.getMessage() + ")");
      }
    }

    if (olds.isEmpty()) {
      return warnings;
    }
    boolean outputIsComplete = Files.isDirectory(target.canonicalOut(), LinkOption.NOFOLLOW_LINKS) && Files.isRegularFile(target.canonicalOut().resolve(MARKER), LinkOption.NOFOLLOW_LINKS);
    if (outputIsComplete) {
      for (Path old : olds) {
        try {
          ops.deleteTree(old);
        } catch (IOException e) {
          warnings.add(old + " is a previous portal that could not be deleted (" + e.getMessage() + ")");
        }
      }
    } else if (!ops.exists(target.canonicalOut())) {
      olds.sort(java.util.Comparator.comparing((Path p) -> modified(p)).thenComparing(p -> p.getFileName().toString()));
      Path newest = olds.remove(olds.size() - 1);
      try {
        ops.rename(newest, target.canonicalOut());
      } catch (IOException | RuntimeException e) {
        throw new PreviousPortalPreservedException(newest, e);
      }
      for (Path other : olds) {
        warnings.add(other + " is an older previous portal; it was kept, and may be deleted by hand");
      }
    } else {
      for (Path old : olds) {
        warnings.add(old + " is a previous portal, kept because the output exists but is not a complete portal");
      }
    }
    return warnings;
  }

  private static java.nio.file.attribute.FileTime modified(Path directory) {
    try {
      return Files.getLastModifiedTime(directory, LinkOption.NOFOLLOW_LINKS);
    } catch (IOException e) {
      return java.nio.file.attribute.FileTime.fromMillis(0);
    }
  }

  private static String token() {
    return java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 12);
  }

  private static Path realOrLexical(Path path) throws IOException {
    return Files.exists(path, LinkOption.NOFOLLOW_LINKS) ? path.toRealPath() : path;
  }

  private static boolean isEmpty(Path directory) throws IOException {
    try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
      return !entries.iterator().hasNext();
    }
  }

  static List<Path> list(Path directory) throws IOException {
    List<Path> found = new ArrayList<>();
    try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
      entries.forEach(found::add);
    }
    return found;
  }
}

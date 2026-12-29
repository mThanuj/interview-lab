package com.interviewlab.lab.curriculum.integrity;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Finds references to non-public hosts in tracked text files.
 *
 * <p>Files under an allowed relative prefix are skipped; the scanner's own source is the only
 * such prefix, because the denylist has to be written down somewhere. Binary files (any NUL byte)
 * and excluded directories are skipped.
 */
public final class NonPublicHostScanner {

  /** A single denylist match. {@code lineNumber} is 1-based. */
  public record Finding(Path file, int lineNumber, String pattern) {}

  private static final Set<String> DEFAULT_EXCLUDED_DIRS =
      Set.of(".git", "target", ".idea", ".lab", "node_modules", "out", "dist");

  private static final Set<String> DEFAULT_ALLOWED_PREFIXES = Set.of("tooling/lab-curriculum/src/");

  /**
   * Directories skipped by their exact path from the scanned root. Agent worktrees live here: each
   * is a checkout of some other branch, not content of this tree, and its copy of this scanner's own
   * test would be reported at a path the allowlist does not cover. Their files are scanned in the
   * tree they are merged into.
   */
  private static final Set<String> DEFAULT_EXCLUDED_PATHS = Set.of(".claude/worktrees");

  private static final List<Pattern> DEFAULT_DENYLIST =
      List.of(Pattern.compile("\\bapple\\.com\\b", Pattern.CASE_INSENSITIVE));

  private final List<Pattern> denylist;
  private final Set<String> excludedDirNames;
  private final Set<String> allowedPrefixes;
  private final Set<String> excludedPaths;

  public NonPublicHostScanner(
      List<Pattern> denylist, Set<String> excludedDirNames, Set<String> allowedPrefixes) {
    this(denylist, excludedDirNames, allowedPrefixes, Set.of());
  }

  /** As above, and {@code excludedPaths} are directories skipped by exact {@code /}-separated path from the root. */
  public NonPublicHostScanner(
      List<Pattern> denylist,
      Set<String> excludedDirNames,
      Set<String> allowedPrefixes,
      Set<String> excludedPaths) {
    this.denylist = List.copyOf(denylist);
    this.excludedDirNames = Set.copyOf(excludedDirNames);
    this.allowedPrefixes = Set.copyOf(allowedPrefixes);
    this.excludedPaths = Set.copyOf(excludedPaths);
  }

  /** The scanner the repository uses: the built-in denylist, excluded build and IDE dirs. */
  public static NonPublicHostScanner defaults() {
    return new NonPublicHostScanner(DEFAULT_DENYLIST, DEFAULT_EXCLUDED_DIRS, DEFAULT_ALLOWED_PREFIXES, DEFAULT_EXCLUDED_PATHS);
  }

  /** Scans every non-excluded text file under {@code root}. */
  public List<Finding> scan(Path root) throws IOException {
    List<Finding> findings = new ArrayList<>();
    Files.walkFileTree(
        root,
        new SimpleFileVisitor<>() {
          @Override
          public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
            if (dir.equals(root)) {
              return FileVisitResult.CONTINUE;
            }
            String relative = root.relativize(dir).toString().replace(File.separatorChar, '/');
            if (excludedDirNames.contains(dir.getFileName().toString()) || excludedPaths.contains(relative)) {
              return FileVisitResult.SKIP_SUBTREE;
            }
            return FileVisitResult.CONTINUE;
          }

          @Override
          public FileVisitResult visitFile(Path file, BasicFileAttributes attrs)
              throws IOException {
            if (!isAllowed(root, file)) {
              findings.addAll(scanFile(file));
            }
            return FileVisitResult.CONTINUE;
          }
        });
    return List.copyOf(findings);
  }

  private boolean isAllowed(Path root, Path file) {
    String relative = root.relativize(file).toString().replace(File.separatorChar, '/');
    return allowedPrefixes.stream().anyMatch(relative::startsWith);
  }

  private List<Finding> scanFile(Path file) throws IOException {
    byte[] bytes = Files.readAllBytes(file);
    if (containsNul(bytes)) {
      return List.of();
    }
    String[] lines = new String(bytes, StandardCharsets.UTF_8).split("\\R", -1);
    List<Finding> findings = new ArrayList<>();
    for (int i = 0; i < lines.length; i++) {
      for (Pattern pattern : denylist) {
        if (pattern.matcher(lines[i]).find()) {
          findings.add(new Finding(file, i + 1, pattern.pattern()));
        }
      }
    }
    return findings;
  }

  private static boolean containsNul(byte[] bytes) {
    for (byte b : bytes) {
      if (b == 0) {
        return true;
      }
    }
    return false;
  }
}

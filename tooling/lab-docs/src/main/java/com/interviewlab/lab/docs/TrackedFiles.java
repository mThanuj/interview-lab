package com.interviewlab.lab.docs;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;

/**
 * The files the portal may publish from: the files git tracks (the index), or, when asked for
 * explicitly, every regular file in the working tree (Independent Review 007, F-023, D-068).
 * Untracked files, such as personal notes, are therefore never published by accident. Content is
 * always read from the working tree, so an uncommitted edit to a tracked document is published.
 */
final class TrackedFiles {

  private static final Set<String> SKIPPED_DIRECTORIES = Set.of(".git", "target", ".lab", "node_modules");
  private static final String HINT = "; use --working-tree to publish the files in the directory instead";

  private final SortedSet<String> files;
  private final Set<String> directories = new TreeSet<>();
  private final boolean workingTree;

  private TrackedFiles(Collection<String> repoPaths, boolean workingTree) {
    this.files = new TreeSet<>(repoPaths);
    this.workingTree = workingTree;
    for (String file : files) {
      for (int slash = file.indexOf('/'); slash >= 0; slash = file.indexOf('/', slash + 1)) {
        directories.add(file.substring(0, slash));
      }
    }
  }

  static TrackedFiles of(Collection<String> repoPaths) {
    return new TrackedFiles(repoPaths, false);
  }

  /** Every regular file under {@code repoRoot}, symbolic links as entries (not followed). */
  static TrackedFiles ofWorkingTree(Path repoRoot) throws IOException {
    List<String> found = new ArrayList<>();
    Files.walkFileTree(
        repoRoot,
        new SimpleFileVisitor<>() {
          @Override
          public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
            return !dir.equals(repoRoot) && SKIPPED_DIRECTORIES.contains(dir.getFileName().toString())
                ? FileVisitResult.SKIP_SUBTREE
                : FileVisitResult.CONTINUE;
          }

          @Override
          public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
            found.add(slashed(repoRoot.relativize(file)));
            return FileVisitResult.CONTINUE;
          }
        });
    return new TrackedFiles(found, true);
  }

  /** The files in git's index. Refuses anything but the top level of a git repository. */
  static TrackedFiles ofGit(Path repoRoot) throws IOException {
    Path root = repoRoot.toRealPath();
    String top = new String(git(root, "rev-parse", "--show-toplevel"), StandardCharsets.UTF_8).strip();
    if (!Path.of(top).toRealPath().equals(root)) {
      throw new IOException(root + " is not the top level of its git repository (that is " + top + ")" + HINT);
    }
    byte[] listing = git(root, "ls-files", "-z", "--cached");
    List<String> names = new ArrayList<>();
    int start = 0;
    for (int i = 0; i < listing.length; i++) {
      if (listing[i] == 0) {
        names.add(new String(listing, start, i - start, StandardCharsets.UTF_8));
        start = i + 1;
      }
    }
    return new TrackedFiles(names, false);
  }

  boolean contains(String repoPath) {
    return files.contains(repoPath);
  }

  boolean hasDirectory(String repoDir) {
    return directories.contains(repoDir);
  }

  SortedSet<String> files() {
    return java.util.Collections.unmodifiableSortedSet(files);
  }

  boolean workingTreeMode() {
    return workingTree;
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

  private static byte[] git(Path root, String... args) throws IOException {
    List<String> command = new ArrayList<>(List.of("git", "-C", root.toString()));
    command.addAll(List.of(args));
    Path out = Files.createTempFile("lab-docs-git", ".out");
    try {
      ProcessBuilder builder = new ProcessBuilder(command).redirectOutput(out.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD);
      // The variables git hooks set must not redirect this call to another repository or index.
      builder.environment().keySet().removeAll(Set.of("GIT_DIR", "GIT_WORK_TREE", "GIT_INDEX_FILE", "GIT_OBJECT_DIRECTORY"));
      builder.environment().put("GIT_OPTIONAL_LOCKS", "0");
      Process process;
      try {
        process = builder.start();
      } catch (IOException e) {
        throw new IOException("cannot run git (" + e.getMessage() + ")" + HINT, e);
      }
      try {
        if (!process.waitFor(60, TimeUnit.SECONDS)) {
          process.destroyForcibly();
          throw new IOException("git did not answer within 60 seconds" + HINT);
        }
      } catch (InterruptedException e) {
        process.destroyForcibly();
        Thread.currentThread().interrupt();
        throw new IOException("interrupted while running git", e);
      }
      if (process.exitValue() != 0) {
        throw new IOException(root + " is not a git repository, or git failed (exit " + process.exitValue() + ")" + HINT);
      }
      return Files.readAllBytes(out);
    } finally {
      Files.deleteIfExists(out);
    }
  }
}

package com.interviewlab.lab.docs;

import java.io.IOException;
import java.nio.file.Path;

/** Every file operation the portal's output code performs, so a test can make any one of them fail. */
public interface FileOps {

  void createDirectories(Path directory) throws IOException;

  void write(Path file, byte[] bytes) throws IOException;

  /** Renames {@code from} to {@code to} in one step; fails rather than copying. */
  void rename(Path from, Path to) throws IOException;

  /** Deletes a file or a directory with everything in it. Symbolic links are deleted, never followed. */
  void deleteTree(Path path) throws IOException;

  /** Whether the path exists, without following a final symbolic link. */
  boolean exists(Path path);
}

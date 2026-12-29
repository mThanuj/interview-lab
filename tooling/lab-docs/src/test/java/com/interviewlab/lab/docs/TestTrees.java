package com.interviewlab.lab.docs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;

/** Test helper: a directory tree as comparable text, symbolic links as links, never followed. */
final class TestTrees {

  private TestTrees() {}

  /** One line per entry, sorted: {@code relative/path <sha-256 of the content>}, or {@code <dir>}, or {@code <link>}. */
  static List<String> describe(Path root) throws Exception {
    List<String> lines = new ArrayList<>();
    try (Stream<Path> walk = Files.walk(root)) {
      for (Path path : walk.sorted().toList()) {
        String relative = root.relativize(path).toString();
        if (Files.isSymbolicLink(path)) {
          lines.add(relative + " <link>");
        } else if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
          lines.add(relative + " <dir>");
        } else {
          lines.add(relative + " " + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))));
        }
      }
    }
    return lines;
  }

  /** The names directly inside {@code directory}, sorted. */
  static List<String> names(Path directory) throws IOException {
    try (Stream<Path> entries = Files.list(directory)) {
      return entries.map(p -> p.getFileName().toString()).sorted().toList();
    }
  }
}

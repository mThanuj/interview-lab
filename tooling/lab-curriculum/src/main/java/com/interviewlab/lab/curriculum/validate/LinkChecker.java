package com.interviewlab.lab.curriculum.validate;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Checks relative Markdown links in curriculum documents. External links and anchors are ignored. */
final class LinkChecker {

  private static final Pattern LINK = Pattern.compile("\\]\\(([^)\\s]+)\\)");

  private LinkChecker() {}

  static List<Violation> check(Path curriculum) throws IOException {
    if (!Files.isDirectory(curriculum)) {
      return List.of();
    }
    List<Path> documents;
    try (Stream<Path> walk = Files.walk(curriculum)) {
      documents =
          walk.filter(p -> p.toString().endsWith(".md") && Files.isRegularFile(p)).sorted().toList();
    }
    List<Violation> out = new ArrayList<>();
    for (Path document : documents) {
      Matcher matcher = LINK.matcher(Files.readString(document));
      while (matcher.find()) {
        String target = matcher.group(1);
        if (isExternalOrAnchor(target)) {
          continue;
        }
        int hash = target.indexOf('#');
        String pathPart = hash >= 0 ? target.substring(0, hash) : target;
        if (pathPart.isEmpty()) {
          continue;
        }
        if (!Files.exists(document.getParent().resolve(pathPart))) {
          out.add(new Violation("BROKEN_LINK", document, "broken link: " + target));
        }
      }
    }
    return out;
  }

  private static boolean isExternalOrAnchor(String target) {
    return target.startsWith("#")
        || target.startsWith("/")
        || target.contains("://")
        || target.startsWith("mailto:");
  }
}

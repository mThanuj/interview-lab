package com.interviewlab.lab.docs;

import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Collects, from the repository, what {@link SpoilerAudit} needs (Phase 5, Task 6, F-023 item 8):
 *
 * <ul>
 *   <li>the secrets: every non-blank line of every hint file (what {@link PublicationPolicy} excludes as a
 *       hint, under any declared name and any directory called {@code hints}; template hints are
 *       placeholders and are not secrets), and every line of a reference overlay file whose normalised text
 *       is not a line of the starter at the same path;
 *   <li>the assessment answer keys (D-064): every non-blank line of every tracked file under {@code
 *       reference-solutions/<module>/assessments/}, at any depth ({@link #ANSWER_KEYS}, the extension point
 *       for answer keys: another place that holds answers is one more pattern there);
 *   <li>the published sources: the pages the policy publishes, and the {@code unit.yaml} of each tracked
 *       unit, because the unit panel is built from it;
 *   <li>the paths the site may show: every tracked file.
 * </ul>
 *
 * Binary files (any NUL byte), symbolic links, and tracked files that are missing from the working tree
 * are skipped. Each secret carries its file and 1-based line as its origin.
 */
final class SpoilerAuditSecrets {

  /** What the audit needs from the repository. */
  record Collected(List<SpoilerAudit.Secret> secrets, List<String> publishedSourceTexts, List<String> visiblePaths) {}

  /**
   * Where answer keys live: a tracked file whose path matches one of these is entirely secret. The
   * assessment's reference explanation moves out of {@code assessment.md} into {@code
   * reference-solutions/<module>/assessments/<unit-id>.md} (D-064); no such file exists yet, and the day
   * one does it is covered. Matched without regard to case, like the policy's exclusion names.
   */
  static final List<Pattern> ANSWER_KEYS = List.of(Pattern.compile("(?i)reference-solutions/[^/]+/assessments/.+"));

  private SpoilerAuditSecrets() {}

  static Collected collect(Path repoRoot, TrackedFiles tracked, List<LoadedUnit> units) throws IOException {
    PublicationPolicy policy = new PublicationPolicy(repoRoot, tracked, units);
    List<SpoilerAudit.Secret> secrets = new ArrayList<>();
    List<String> published = new ArrayList<>();

    for (String path : tracked.files()) {
      if (!isUnderPublicationRoots(path)) {
        continue;
      }
      PublicationPolicy.Decision decision = policy.decide(path);
      if (decision.kind() == PublicationPolicy.Kind.PAGE) {
        String text = read(repoRoot, path);
        if (text != null) {
          published.add(text);
        }
      } else if (decision.kind() == PublicationPolicy.Kind.EXCLUDED && decision.reason().equals("hint")) {
        addLines(secrets, path, read(repoRoot, path), null);
      }
    }

    for (String path : tracked.files()) {
      if (ANSWER_KEYS.stream().anyMatch(key -> key.matcher(path).matches())) {
        addLines(secrets, path, read(repoRoot, path), null);
      }
    }

    for (LoadedUnit unit : SourceSelector.trackedUnits(repoRoot, tracked, units).units()) {
      String text = read(repoRoot, slashed(repoRoot.relativize(unit.unitFile())));
      if (text != null) {
        published.add(text);
      }
    }

    Set<String> seenRoots = new HashSet<>();
    for (LoadedUnit unit : units) {
      UnitMetadata metadata = unit.metadata();
      if (metadata.reference() == null || metadata.reference().overlay() == null || metadata.starter() == null || metadata.starter().mainRoot() == null) {
        continue;
      }
      String overlay = trimSlashes(metadata.reference().overlay());
      String starter = trimSlashes(metadata.starter().mainRoot());
      if (overlay.isEmpty() || starter.isEmpty() || !seenRoots.add(overlay + "\n" + starter)) {
        continue;
      }
      String prefix = overlay + "/";
      for (String path : tracked.files().tailSet(prefix)) {
        if (!path.startsWith(prefix)) {
          break;
        }
        String text = read(repoRoot, path);
        if (text == null) {
          continue;
        }
        String starterPath = starter + "/" + path.substring(prefix.length());
        Set<String> starterLines = new HashSet<>();
        String starterText = tracked.contains(starterPath) ? read(repoRoot, starterPath) : null;
        if (starterText != null) {
          for (String line : starterText.split("\r\n|\r|\n", -1)) {
            starterLines.add(SpoilerAudit.normalise(line));
          }
        }
        addLines(secrets, path, text, starterLines);
      }
    }
    return new Collected(List.copyOf(secrets), List.copyOf(published), List.copyOf(tracked.files()));
  }

  private static boolean isUnderPublicationRoots(String path) {
    return path.equals("README.md") || path.equals("CONTRIBUTING.md") || path.startsWith("curriculum/") || path.startsWith("docs/");
  }

  /** Adds each non-blank line of {@code text} that is not in {@code excluded} (normalised); {@code text} may be null. */
  private static void addLines(List<SpoilerAudit.Secret> secrets, String path, String text, Set<String> excluded) {
    if (text == null) {
      return;
    }
    String[] lines = text.split("\r\n|\r|\n", -1);
    for (int i = 0; i < lines.length; i++) {
      String line = lines[i].strip();
      String normalised = SpoilerAudit.normalise(line);
      if (normalised.isEmpty() || (excluded != null && excluded.contains(normalised))) {
        continue;
      }
      secrets.add(new SpoilerAudit.Secret(line, path + ":" + (i + 1)));
    }
  }

  /** The text of a regular, non-binary file, or {@code null} if it is missing, a link, or binary. */
  private static String read(Path repoRoot, String repoPath) throws IOException {
    Path file = repoRoot.resolve(repoPath);
    if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
      return null;
    }
    byte[] bytes;
    try {
      bytes = Files.readAllBytes(file);
    } catch (NoSuchFileException e) {
      return null;
    }
    for (byte b : bytes) {
      if (b == 0) {
        return null;
      }
    }
    return new String(bytes, StandardCharsets.UTF_8);
  }

  private static String trimSlashes(String path) {
    return path.replaceAll("^/+|/+$", "");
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

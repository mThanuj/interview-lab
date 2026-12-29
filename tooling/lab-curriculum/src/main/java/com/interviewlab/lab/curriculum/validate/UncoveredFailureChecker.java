package com.interviewlab.lab.curriculum.validate;

import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * {@code UNCOVERED_FAILURE} (ADR-0014, {@code TEST_STRATEGY.md}): an exception message that a starter's
 * Javadoc promises must be named by a {@code failureScenarios} entry of the unit's {@code
 * verification.yaml}, so a failure the contract documents is never left without a claim and a test.
 *
 * <p>A <em>documented message</em> is a double-quoted string in {@code {@code "..."}} that follows the
 * word "message" (any case, singular or plural) within 80 characters and no braces, in a Javadoc
 * comment of a source file in the unit's starter package or below it. Line breaks and the leading
 * asterisks of the comment are read as single spaces. The entry <em>names</em> it when the message,
 * with every run of white space read as one space, appears verbatim in any text of a {@code
 * failureScenarios} entry (its statement, or a {@code message} field), with its white space read the
 * same way. A message in another section does not count: only a failure scenario is a claim about a
 * failure. Units with no starter, no {@code verification.yaml}, or one that cannot be read are the
 * business of the other checks ({@code MISSING_VERIFICATION}, {@code INVALID_VERIFICATION}).
 */
final class UncoveredFailureChecker {

  private static final ObjectMapper YAML = YAMLMapper.builder().build();
  private static final Pattern JAVADOC = Pattern.compile("/\\*\\*(.*?)\\*/", Pattern.DOTALL);
  private static final Pattern MESSAGE =
      Pattern.compile("(?i)\\bmessages?\\b[^{}]{0,80}?\\{@code\\s+\"((?:[^\"\\\\]|\\\\.)*)\"\\s*\\}");
  private static final Pattern LINE_MARKER = Pattern.compile("(?m)^\\s*\\*+");

  private UncoveredFailureChecker() {}

  static List<Violation> check(List<LoadedUnit> units, Path repoRoot) throws IOException {
    List<Violation> out = new ArrayList<>();
    for (LoadedUnit unit : units) {
      UnitMetadata m = unit.metadata();
      if (m.starter() == null || m.starter().mainRoot() == null || m.starter().packageName() == null) {
        continue;
      }
      List<String> scenarios = scenarioTexts(unit.unitDir().resolve("verification.yaml"));
      if (scenarios == null) {
        continue;
      }
      Path packageDir = repoRoot.resolve(m.starter().mainRoot()).resolve(m.starter().packageName().replace('.', '/'));
      if (!Files.isDirectory(packageDir)) {
        continue;
      }
      List<Path> sources;
      try (Stream<Path> walk = Files.walk(packageDir)) {
        sources = walk.filter(p -> p.getFileName().toString().endsWith(".java")).sorted().toList();
      }
      for (Path source : sources) {
        for (String message : new LinkedHashSet<>(documentedMessages(Files.readString(source, StandardCharsets.UTF_8)))) {
          if (scenarios.stream().noneMatch(text -> text.contains(message))) {
            out.add(
                new Violation(
                    "UNCOVERED_FAILURE",
                    source,
                    m.id() + ": " + source.getFileName() + " documents the exception message \"" + message
                        + "\" but no failureScenarios entry in verification.yaml names it; add a failure scenario whose statement includes that exact text"));
          }
        }
      }
    }
    return out;
  }

  /** The messages written in the Javadoc of one source, with white space normalised, in source order. */
  static List<String> documentedMessages(String source) {
    List<String> messages = new ArrayList<>();
    Matcher comments = JAVADOC.matcher(source);
    while (comments.find()) {
      String text = normalise(LINE_MARKER.matcher(comments.group(1)).replaceAll(" "));
      Matcher message = MESSAGE.matcher(text);
      while (message.find()) {
        messages.add(normalise(unescape(message.group(1))));
      }
    }
    return messages;
  }

  /** Every text in each {@code failureScenarios} entry, normalised; null if the file is absent or unreadable. */
  private static List<String> scenarioTexts(Path file) throws IOException {
    if (!Files.isRegularFile(file)) {
      return null;
    }
    JsonNode root;
    try {
      root = YAML.readTree(file.toFile());
    } catch (JacksonException e) {
      return null;
    }
    List<String> texts = new ArrayList<>();
    JsonNode scenarios = root == null ? null : root.get("failureScenarios");
    if (scenarios != null && scenarios.isArray()) {
      for (JsonNode entry : scenarios) {
        StringBuilder all = new StringBuilder();
        collectText(entry, all);
        texts.add(normalise(all.toString()));
      }
    }
    return texts;
  }

  private static void collectText(JsonNode node, StringBuilder into) {
    if (node.isTextual()) {
      into.append(' ').append(node.asText());
    } else if (node.isContainerNode()) {
      node.forEach(child -> collectText(child, into));
    }
  }

  private static String normalise(String text) {
    return text.replaceAll("\\s+", " ").strip();
  }

  private static String unescape(String literal) {
    return literal.replace("\\\"", "\"").replace("\\\\", "\\");
  }
}

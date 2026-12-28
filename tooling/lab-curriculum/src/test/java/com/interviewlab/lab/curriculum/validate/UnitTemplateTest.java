package com.interviewlab.lab.curriculum.validate;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Checks that the shipped unit template fills in to a valid unit. */
class UnitTemplateTest {

  @TempDir Path repo;

  @Test
  void filledTemplateValidatesWithNoViolations() throws IOException {
    Path template = RepositoryRoot.find().resolve("curriculum/_templates/unit");
    Path unit =
        repo.resolve(
            "curriculum/010-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics");
    Map<String, String> tokens =
        Map.of(
            "__ID__", "DS-ARRAY-001",
            "__TITLE__", "Array basics",
            "__DOMAIN__", "data-structures",
            "__LEVEL__", "foundation",
            "__TOPIC__", "arrays",
            "__SUBTOPIC__", "fundamentals",
            "__ORDER__", "10",
            "__OBJECTIVE__", "Explain array indexing",
            "__DATE__", "2026-12-28");

    try (Stream<Path> files = Files.walk(template)) {
      for (Path src : files.filter(Files::isRegularFile).toList()) {
        Path dst = unit.resolve(template.relativize(src).toString());
        Files.createDirectories(dst.getParent());
        String text = Files.readString(src);
        for (Map.Entry<String, String> token : tokens.entrySet()) {
          text = text.replace(token.getKey(), token.getValue());
        }
        Files.writeString(dst, text);
      }
    }

    assertThat(CurriculumValidator.validate(repo)).isEmpty();
  }
}

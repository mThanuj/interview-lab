package com.interviewlab.lab.progress;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class UnitIdsTest {

  @Test
  void acceptsTheShapesTheCurriculumUses() {
    for (String id : List.of("DS-ARRAY-001", "AL-SORT-QUICK-012", "LLD-PARKING-LOT-001", "HLD-URL-SHORTENER-100")) {
      assertThat(UnitIds.isValid(id)).as(id).isTrue();
    }
  }

  @Test
  void rejectsEverythingElse() {
    for (String id : List.of("", " ", "A-1", "ds-array-001", "DS-ARRAY-1", "DS-ARRAY-0001", "XX-ARRAY-001", "DS--001", "DS-ARRAY-001 ", "DS-ARRAY-001\n")) {
      assertThat(UnitIds.isValid(id)).as("'%s'", id).isFalse();
    }
    assertThat(UnitIds.isValid(null)).isFalse();
  }

  /** The pattern here is a copy of the curriculum validator's; real units keep the two honest. */
  @Test
  void everyUnitIdInTheRepositoryCurriculumIsValid() throws IOException {
    Path root = Path.of("").toAbsolutePath();
    while (root != null && !Files.isDirectory(root.resolve("curriculum"))) {
      root = root.getParent();
    }
    assertThat(root).as("repository root with a curriculum directory").isNotNull();
    Pattern idLine = Pattern.compile("(?m)^id:\\s*(\\S+)\\s*$");
    int seen = 0;
    try (Stream<Path> files = Files.walk(root.resolve("curriculum"))) {
      for (Path unit : files.filter(p -> p.getFileName().toString().equals("unit.yaml"))
                .filter(p -> !p.toString().contains("/_templates/"))
                .toList()) {
        Matcher m = idLine.matcher(Files.readString(unit));
        assertThat(m.find()).as("id in %s", unit).isTrue();
        assertThat(UnitIds.isValid(m.group(1))).as("%s in %s", m.group(1), unit).isTrue();
        seen++;
      }
    }
    assertThat(seen).as("at least the two published units").isGreaterThanOrEqualTo(2);
  }
}

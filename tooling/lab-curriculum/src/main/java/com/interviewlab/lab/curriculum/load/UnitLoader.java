package com.interviewlab.lab.curriculum.load;

import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Reads every {@code unit.yaml} under the curriculum root. Directories starting with {@code _} are skipped. */
public final class UnitLoader {

  /** A unit whose metadata parsed. */
  public record LoadedUnit(Path unitDir, Path unitFile, UnitMetadata metadata) {}

  /** Units that parsed, plus a violation for each file that did not. */
  public record Loaded(List<LoadedUnit> units, List<Violation> violations) {}

  private static final ObjectMapper YAML =
      YAMLMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

  private UnitLoader() {}

  public static Loaded load(Path curriculum) throws IOException {
    if (!Files.isDirectory(curriculum)) {
      return new Loaded(List.of(), List.of());
    }
    List<Path> files;
    try (Stream<Path> walk = Files.walk(curriculum)) {
      files =
          walk.filter(p -> p.getFileName().toString().equals("unit.yaml"))
              .filter(p -> !isTemplate(curriculum, p))
              .sorted()
              .toList();
    }

    List<LoadedUnit> units = new ArrayList<>();
    List<Violation> violations = new ArrayList<>();
    for (Path file : files) {
      try {
        UnitMetadata metadata = YAML.readValue(file.toFile(), UnitMetadata.class);
        if (metadata == null) {
          violations.add(new Violation("INVALID_META", file, "unit.yaml is empty"));
        } else {
          units.add(new LoadedUnit(file.getParent(), file, metadata));
        }
      } catch (JacksonException e) {
        violations.add(new Violation("INVALID_META", file, e.getOriginalMessage()));
      }
    }
    return new Loaded(CurriculumOrder.sort(units, curriculum), violations);
  }

  private static boolean isTemplate(Path curriculum, Path file) {
    return curriculum.relativize(file).getName(0).toString().startsWith("_");
  }
}

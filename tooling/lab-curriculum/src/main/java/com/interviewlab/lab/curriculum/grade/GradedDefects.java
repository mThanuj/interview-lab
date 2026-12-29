package com.interviewlab.lab.curriculum.grade;

import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.interviewlab.lab.verify.GradedTests.Defect;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The hidden defective variants a unit's learner tests are graded against (ADR-0014). They live under
 * {@code reference-solutions/<module>/graded-defects/<unit id>/}, next to the reference solution and the
 * negative controls, so they sit outside every learner compile path and are never published (D-064):
 *
 * <pre>
 * graded-defects/DS-ARRAY-001/defects.yaml            schemaVersion, unit, defects: [{id, breaks}]
 * graded-defects/DS-ARRAY-001/GD-DS-ARRAY-001-01/...  the Java files that replace reference classes
 * </pre>
 *
 * {@code breaks} is what the learner is told about a defect their tests missed, in words. Each variant
 * directory holds only files that replace a class of the reference overlay, starts with the header
 * {@code // GRADED DEFECT <id>:}, and is listed; a directory nobody lists, a listed defect with no
 * directory, or an id that does not start with {@code GD-<unit id>-} is a problem.
 */
public final class GradedDefects {

  private static final ObjectMapper YAML = YAMLMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
  public static final String HEADER = "// GRADED DEFECT ";

  private GradedDefects() {}

  /** The YAML file's shape. */
  record Spec(int schemaVersion, String unit, List<Entry> defects) {
    Spec {
      defects = defects == null ? List.of() : defects;
    }
  }

  record Entry(String id, String breaks) {}

  /** A defect and the directory whose files replace the reference classes to make it. */
  public record Variant(Defect defect, Path directory) {}

  /** The validated variants, or why they cannot be used. Problems never name a variant's code. */
  public record Loaded(List<Variant> variants, List<String> problems) {
    public Loaded {
      variants = List.copyOf(variants);
      problems = List.copyOf(problems);
    }
  }

  public static Path root(Path repoRoot, String module, String unitId) {
    return repoRoot.resolve("reference-solutions").resolve(module).resolve("graded-defects").resolve(unitId);
  }

  public static Loaded load(Path repoRoot, String module, String unitId) throws IOException {
    Path root = root(repoRoot, module, unitId);
    Path file = root.resolve("defects.yaml");
    List<String> problems = new ArrayList<>();
    if (!Files.isRegularFile(file)) {
      return new Loaded(List.of(), List.of("there is no " + repoRoot.relativize(file) + ": no graded defects are defined for " + unitId));
    }
    Spec spec;
    try {
      spec = YAML.readValue(file.toFile(), Spec.class);
    } catch (JacksonException e) {
      return new Loaded(List.of(), List.of(file.getFileName() + ": " + e.getOriginalMessage()));
    }
    if (spec == null) {
      return new Loaded(List.of(), List.of(file.getFileName() + " is empty"));
    }
    if (spec.schemaVersion() != 1) {
      problems.add("schemaVersion must be 1");
    }
    if (!unitId.equals(spec.unit())) {
      problems.add("unit is " + spec.unit() + " but the directory is for " + unitId);
    }
    if (spec.defects().isEmpty()) {
      problems.add("defects must list at least one defect");
    }
    Path overlay = repoRoot.resolve("reference-solutions").resolve(module).resolve("src/main/java");
    List<Variant> variants = new ArrayList<>();
    Set<String> listed = new HashSet<>();
    String prefix = "GD-" + unitId + "-";
    for (Entry entry : spec.defects()) {
      String id = entry.id() == null ? "" : entry.id();
      if (!id.startsWith(prefix)) {
        problems.add("defect id " + (id.isEmpty() ? "(missing)" : id) + " must start with " + prefix);
        continue;
      }
      if (!listed.add(id)) {
        problems.add("duplicate defect id " + id);
        continue;
      }
      Defect defect;
      try {
        defect = new Defect(id, entry.breaks());
      } catch (IllegalArgumentException e) {
        problems.add(e.getMessage());
        continue;
      }
      Path directory = root.resolve(id);
      if (!Files.isDirectory(directory)) {
        problems.add("defect " + id + " has no directory " + root.relativize(directory));
        continue;
      }
      checkVariantFiles(id, directory, overlay, problems);
      variants.add(new Variant(defect, directory));
    }
    try (Stream<Path> children = Files.list(root)) {
      for (Path child : children.sorted().toList()) {
        if (Files.isDirectory(child) && !listed.contains(child.getFileName().toString())) {
          problems.add("directory " + child.getFileName() + " is not a listed defect");
        }
      }
    }
    return new Loaded(variants, problems);
  }

  /** Each variant file replaces a reference class and carries the header with its own id. */
  private static void checkVariantFiles(String id, Path directory, Path overlay, List<String> problems) throws IOException {
    List<Path> sources;
    try (Stream<Path> files = Files.walk(directory)) {
      sources = files.filter(p -> p.getFileName().toString().endsWith(".java")).sorted().toList();
    }
    if (sources.isEmpty()) {
      problems.add("defect " + id + " has no Java source to swap in");
    }
    for (Path source : sources) {
      Path relative = directory.relativize(source);
      if (!Files.isRegularFile(overlay.resolve(relative))) {
        problems.add("defect " + id + ": " + relative + " does not replace a class of the reference overlay");
      }
      String first = Files.readString(source, StandardCharsets.UTF_8).lines().findFirst().orElse("");
      if (!first.startsWith(HEADER + id + ":")) {
        problems.add("defect " + id + ": " + relative + " must start with the header '" + HEADER + id + ": <what is wrong>'");
      }
    }
  }
}

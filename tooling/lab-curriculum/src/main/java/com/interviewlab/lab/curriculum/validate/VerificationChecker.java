package com.interviewlab.lab.curriculum.validate;

import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.model.VerificationSpec;
import com.interviewlab.lab.curriculum.model.VerificationSpec.Item;
import com.interviewlab.lab.curriculum.model.VerificationSpec.NegativeControl;
import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Checks {@code verification.yaml} for every unit that has starter code. It enforces that the
 * verification claims are well formed and that what they reference exists. It does not run any
 * test: whether the tests pass, and whether they kill the negative controls, is established by the
 * Maven profiles.
 */
final class VerificationChecker {

  private static final ObjectMapper YAML =
      YAMLMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
  private static final String MAIN_SUFFIX = "/src/main/java";

  private VerificationChecker() {}

  static List<Violation> check(List<LoadedUnit> units, Path repoRoot) throws IOException {
    List<Violation> out = new ArrayList<>();
    Map<Path, Set<String>> listedControls = new HashMap<>();

    for (LoadedUnit unit : units) {
      UnitMetadata m = unit.metadata();
      if (m.starter() == null) {
        continue;
      }
      Path file = unit.unitDir().resolve("verification.yaml");
      if (!Files.exists(file)) {
        out.add(new Violation("MISSING_VERIFICATION", unit.unitFile(), "unit has starter code but no verification.yaml"));
        continue;
      }
      VerificationSpec spec;
      try {
        spec = YAML.readValue(file.toFile(), VerificationSpec.class);
      } catch (JacksonException e) {
        out.add(new Violation("INVALID_VERIFICATION", file, e.getOriginalMessage()));
        continue;
      }
      if (spec == null) {
        out.add(new Violation("INVALID_VERIFICATION", file, "verification.yaml is empty"));
        continue;
      }
      checkSpec(spec, m, file, out);
      checkTestRefs(spec, m, file, repoRoot, out);
      checkControls(spec, m, file, repoRoot, listedControls, out);
    }
    checkOrphanControls(listedControls, out);
    return out;
  }

  private static void checkSpec(VerificationSpec spec, UnitMetadata m, Path file, List<Violation> out) {
    if (spec.schemaVersion() != 1) {
      out.add(invalid(file, "schemaVersion must be 1"));
    }
    if (!m.id().equals(spec.unit())) {
      out.add(invalid(file, "unit is " + spec.unit() + " but the unit's id is " + m.id()));
    }
    if (spec.inputDomain().isEmpty()) {
      out.add(invalid(file, "inputDomain must describe at least one method"));
    }
    if (spec.contracts().isEmpty()) {
      out.add(invalid(file, "contracts must list at least one verified behaviour"));
    }
    if (spec.mutation() == null) {
      out.add(invalid(file, "mutation must record the tool and status (use status: not-run if not run)"));
    }
    Set<String> ids = new HashSet<>();
    for (Item item : allItems(spec)) {
      if (item.id() == null || item.id().isBlank()) {
        out.add(invalid(file, "every item needs an id"));
        continue;
      }
      if (!ids.add(item.id())) {
        out.add(invalid(file, "duplicate item id: " + item.id()));
      }
      if (item.status() == null || !VerificationSpec.STATUSES.contains(item.status())) {
        out.add(invalid(file, item.id() + ": status must be one of " + new TreeSet<>(VerificationSpec.STATUSES)));
      } else if (item.status().equals("exhaustive")
          && (item.bounds() == null || item.bounds().isBlank())) {
        out.add(invalid(file, item.id() + ": an exhaustive claim must state its bounds"));
      } else if (item.status().equals("exhaustive") && item.tests().isEmpty()) {
        out.add(invalid(file, item.id() + ": an exhaustive claim must name the tests that check it"));
      }
    }
  }

  private static List<Item> allItems(VerificationSpec spec) {
    return Stream.of(
            spec.contracts(),
            spec.partitions(),
            spec.boundaries(),
            spec.properties(),
            spec.oracles(),
            spec.failureScenarios(),
            spec.stress())
        .flatMap(List::stream)
        .toList();
  }

  /** Every {@code Class#method} must exist in the module's test sources. */
  private static void checkTestRefs(
      VerificationSpec spec, UnitMetadata m, Path file, Path repoRoot, List<Violation> out)
      throws IOException {
    Path moduleRoot = moduleRoot(m.starter().mainRoot(), repoRoot);
    if (moduleRoot == null) {
      return;
    }
    List<Path> testRoots =
        List.of(moduleRoot.resolve("src/test/java"), moduleRoot.resolve("src/test/learner/java"));
    for (Item item : allItems(spec)) {
      for (String ref : item.tests()) {
        int hash = ref.indexOf('#');
        if (hash <= 0 || hash == ref.length() - 1) {
          out.add(new Violation("MISSING_TEST_REF", file, item.id() + ": test reference must look like Class#method, got: " + ref));
          continue;
        }
        String className = ref.substring(0, hash);
        String method = ref.substring(hash + 1);
        if (!testMethodExists(testRoots, className, method)) {
          out.add(new Violation("MISSING_TEST_REF", file, item.id() + ": no test method " + ref + " in " + moduleRoot.getFileName()));
        }
      }
    }
  }

  private static boolean testMethodExists(List<Path> roots, String className, String method)
      throws IOException {
    for (Path root : roots) {
      if (!Files.isDirectory(root)) {
        continue;
      }
      List<Path> sources;
      try (Stream<Path> walk = Files.walk(root)) {
        sources = walk.filter(p -> p.getFileName().toString().equals(className + ".java")).toList();
      }
      for (Path source : sources) {
        if (Files.readString(source).contains("void " + method + "(")) {
          return true;
        }
      }
    }
    return false;
  }

  /** Every control a unit lists must have a directory under the overlay's negative-controls folder. */
  private static void checkControls(
      VerificationSpec spec,
      UnitMetadata m,
      Path file,
      Path repoRoot,
      Map<Path, Set<String>> listedControls,
      List<Violation> out) {
    if (m.reference() == null || m.reference().overlay() == null) {
      return;
    }
    String overlay = m.reference().overlay();
    if (!overlay.endsWith(MAIN_SUFFIX)) {
      return;
    }
    Path controls =
        repoRoot.resolve(overlay.substring(0, overlay.length() - MAIN_SUFFIX.length())).resolve("negative-controls");
    Set<String> listed = listedControls.computeIfAbsent(controls, k -> new HashSet<>());
    for (NegativeControl control : spec.negativeControls()) {
      if (control.id() == null || control.id().isBlank()) {
        out.add(invalid(file, "every negative control needs an id"));
        continue;
      }
      listed.add(control.id());
      if (!Files.isDirectory(controls.resolve(control.id()))) {
        out.add(new Violation("MISSING_NEGATIVE_CONTROL", file, "listed control has no directory: " + control.id()));
      }
    }
  }

  /** A control directory that no unit lists is a defect the metadata does not know about. */
  private static void checkOrphanControls(Map<Path, Set<String>> listedControls, List<Violation> out)
      throws IOException {
    for (Map.Entry<Path, Set<String>> entry : listedControls.entrySet()) {
      if (!Files.isDirectory(entry.getKey())) {
        continue;
      }
      try (Stream<Path> dirs = Files.list(entry.getKey())) {
        for (Path dir : dirs.filter(Files::isDirectory).sorted().collect(Collectors.toList())) {
          if (!entry.getValue().contains(dir.getFileName().toString())) {
            out.add(new Violation("MISSING_NEGATIVE_CONTROL", dir, "control directory is not listed in any verification.yaml: " + dir.getFileName()));
          }
        }
      }
    }
  }

  private static Path moduleRoot(String mainRoot, Path repoRoot) {
    if (mainRoot == null || !mainRoot.endsWith(MAIN_SUFFIX)) {
      return null;
    }
    return repoRoot.resolve(mainRoot.substring(0, mainRoot.length() - MAIN_SUFFIX.length()));
  }

  private static Violation invalid(Path file, String message) {
    return new Violation("INVALID_VERIFICATION", file, message);
  }
}

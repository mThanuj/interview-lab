package com.interviewlab.lab.curriculum.validate;

import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.model.VerificationSpec;
import com.interviewlab.lab.curriculum.model.VerificationSpec.InputDomain;
import com.interviewlab.lab.curriculum.model.VerificationSpec.Item;
import com.interviewlab.lab.curriculum.model.VerificationSpec.Mutation;
import com.interviewlab.lab.curriculum.model.VerificationSpec.NegativeControl;
import com.interviewlab.lab.curriculum.model.Violation;
import com.interviewlab.lab.curriculum.validate.TestSourceInspector.Inspected;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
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
 * Checks {@code verification.yaml} for every unit that has starter code. It rejects claims the
 * repository cannot back up: a test reference must name a real, executable, enabled, tagged JUnit
 * test (found by parsing the source, not by matching text); every status carries what it needs
 * (tests, bounds, seed and trials); claims agree with the unit's {@code tests.selectors}; negative
 * controls and mutation results are well formed. It does not run any test: whether the tests pass,
 * and whether they kill the negative controls, is established by the Maven profiles.
 */
final class VerificationChecker {

  private static final ObjectMapper YAML =
      YAMLMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
  private static final String MAIN_SUFFIX = "/src/main/java";
  private static final String CONTROL_HEADER = "// NEGATIVE CONTROL ";

  private VerificationChecker() {}

  /** A claim item together with the section it was written in. */
  private record Claim(String section, Item item) {}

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
      Path moduleRoot = moduleRoot(m.starter().mainRoot(), repoRoot);
      if (moduleRoot != null) {
        TestIndex tests = new TestIndex(moduleRoot);
        checkSelectors(m, unit, tests, out);
        checkTestRefs(spec, m, file, tests, out);
      }
      checkControls(spec, m, file, repoRoot, listedControls, out);
    }
    checkOrphanControls(listedControls, out);
    return out;
  }

  // ---- the shape of the file

  private static void checkSpec(VerificationSpec spec, UnitMetadata m, Path file, List<Violation> out) {
    if (spec.schemaVersion() != 1) {
      out.add(invalid(file, "schemaVersion must be 1"));
    }
    if (!m.id().equals(spec.unit())) {
      out.add(invalid(file, "unit is " + spec.unit() + " but the unit's id is " + m.id()));
    }
    checkInputDomain(spec, file, out);
    if (spec.contracts().isEmpty()) {
      out.add(invalid(file, "contracts must list at least one verified behaviour"));
    }
    checkMutation(spec.mutation(), file, out);
    MutationThresholds.check(spec.mutation(), file, out);

    Set<String> ids = new HashSet<>();
    for (Claim claim : claims(spec)) {
      Item item = claim.item();
      if (item.id() == null || item.id().isBlank()) {
        out.add(invalid(file, "every item needs an id"));
        continue;
      }
      if (!ids.add(item.id())) {
        out.add(invalid(file, "duplicate item id: " + item.id()));
      }
      if (item.statement() == null || item.statement().isBlank()) {
        out.add(invalid(file, item.id() + ": every item needs a statement"));
      }
      checkStatus(item, file, out);
      Set<String> seen = new HashSet<>();
      for (String ref : item.tests()) {
        if (!seen.add(ref)) {
          out.add(invalid(file, item.id() + ": test " + ref + " is listed twice"));
        }
      }
    }
  }

  private static void checkInputDomain(VerificationSpec spec, Path file, List<Violation> out) {
    if (spec.inputDomain().isEmpty()) {
      out.add(invalid(file, "inputDomain must describe at least one method"));
    }
    Set<String> methods = new HashSet<>();
    for (InputDomain d : spec.inputDomain()) {
      if (blank(d.method()) || blank(d.valid()) || blank(d.invalid()) || blank(d.limits())) {
        out.add(invalid(file, "inputDomain entry " + d.method() + " needs method, valid, invalid, and limits"));
      } else if (!methods.add(d.method())) {
        out.add(invalid(file, "duplicate inputDomain method: " + d.method()));
      }
    }
  }

  private static void checkStatus(Item item, Path file, List<Violation> out) {
    String status = item.status();
    if (status == null || !VerificationSpec.STATUSES.contains(status)) {
      out.add(invalid(file, item.id() + ": status must be one of " + new TreeSet<>(VerificationSpec.STATUSES)));
      return;
    }
    boolean needsTests = status.equals("exhaustive") || status.equals("tested") || status.equals("sampled");
    if (needsTests && item.tests().isEmpty()) {
      out.add(invalid(file, item.id() + ": a " + status + " claim must name the tests that check it"));
    }
    if (status.equals("exhaustive") && blank(item.bounds())) {
      out.add(invalid(file, item.id() + ": an exhaustive claim must state its bounds"));
    }
    if (status.equals("sampled")) {
      if (item.seed() == null) {
        out.add(invalid(file, item.id() + ": a sampled claim must record its seed"));
      }
      if (item.trials() == null || item.trials() <= 0) {
        out.add(invalid(file, item.id() + ": a sampled claim must record a positive number of trials"));
      }
    }
  }

  private static void checkMutation(Mutation mutation, Path file, List<Violation> out) {
    if (mutation == null) {
      out.add(invalid(file, "mutation must record the tool and status (use status: not-run if not run)"));
      return;
    }
    if (blank(mutation.tool())) {
      out.add(invalid(file, "mutation tool must be named"));
    }
    String status = mutation.status();
    if (status == null || !VerificationSpec.MUTATION_STATUSES.contains(status)) {
      out.add(invalid(file, "mutation status must be one of " + new TreeSet<>(VerificationSpec.MUTATION_STATUSES)));
      return;
    }
    boolean hasResults =
        mutation.total() != null
            || mutation.killed() != null
            || mutation.score() != null
            || mutation.runAt() != null;
    if (status.equals("not-run")) {
      if (hasResults) {
        out.add(invalid(file, "mutation status is not-run, so it must not record results"));
      }
      return;
    }
    if (mutation.total() == null || mutation.killed() == null || mutation.score() == null || blank(mutation.runAt())) {
      out.add(invalid(file, "mutation status run needs total, killed, score, and runAt"));
      return;
    }
    if (mutation.total() <= 0) {
      out.add(invalid(file, "mutation total must be positive"));
    } else if (mutation.killed() < 0 || mutation.killed() > mutation.total()) {
      out.add(invalid(file, "mutation killed must be between 0 and total"));
    } else if (Math.abs(mutation.score() - 100.0 * mutation.killed() / mutation.total()) > 0.1) {
      out.add(invalid(file, "mutation score " + mutation.score() + " does not match killed/total"));
    }
    try {
      LocalDate.parse(mutation.runAt());
    } catch (DateTimeParseException e) {
      out.add(invalid(file, "mutation runAt must be an ISO date, got: " + mutation.runAt()));
    }
  }

  private static List<Claim> claims(VerificationSpec spec) {
    List<Claim> out = new ArrayList<>();
    add(out, "contracts", spec.contracts());
    add(out, "partitions", spec.partitions());
    add(out, "boundaries", spec.boundaries());
    add(out, "properties", spec.properties());
    add(out, "oracles", spec.oracles());
    add(out, "failureScenarios", spec.failureScenarios());
    add(out, "stress", spec.stress());
    return out;
  }

  private static void add(List<Claim> out, String section, List<Item> items) {
    items.forEach(i -> out.add(new Claim(section, i)));
  }

  // ---- test references and selectors, resolved by parsing the sources

  /** The module's published test sources, parsed on demand and cached. */
  private static final class TestIndex {
    private final Path moduleRoot;
    private final Path publishedRoot;
    private final Path learnerRoot;
    private final Map<Path, Object> cache = new HashMap<>();

    TestIndex(Path moduleRoot) {
      this.moduleRoot = moduleRoot;
      this.publishedRoot = moduleRoot.resolve("src/test/java");
      this.learnerRoot = moduleRoot.resolve("src/test/learner/java");
    }

    String moduleName() {
      return String.valueOf(moduleRoot.getFileName());
    }

    List<Path> publishedFiles(String simpleName) throws IOException {
      return find(publishedRoot, simpleName);
    }

    boolean existsOnlyAsLearnerTest(String simpleName) throws IOException {
      return find(publishedRoot, simpleName).isEmpty() && !find(learnerRoot, simpleName).isEmpty();
    }

    Path publishedFile(String qualifiedName) {
      return publishedRoot.resolve(qualifiedName.replace('.', '/') + ".java");
    }

    private static List<Path> find(Path root, String simpleName) throws IOException {
      if (!Files.isDirectory(root)) {
        return List.of();
      }
      try (Stream<Path> walk = Files.walk(root)) {
        return walk.filter(p -> p.getFileName().toString().equals(simpleName + ".java")).sorted().toList();
      }
    }

    /** The parsed class, or the parse problem as a message. */
    Object inspect(Path file) {
      return cache.computeIfAbsent(
          file,
          f -> {
            try {
              return TestSourceInspector.inspect(f);
            } catch (IOException e) {
              return e.getMessage();
            }
          });
    }
  }

  /** Every selector is a fully qualified class that exists, is tagged, and has an executable test. */
  private static void checkSelectors(UnitMetadata m, LoadedUnit unit, TestIndex tests, List<Violation> out)
      throws IOException {
    List<String> selectors = m.tests() == null ? List.of() : m.tests().selectors();
    if (selectors.isEmpty()) {
      out.add(new Violation("INVALID_VERIFICATION", unit.unitFile(), "tests.selectors must list the unit's test classes; a verdict is computed from them"));
      return;
    }
    Set<String> seen = new HashSet<>();
    for (String selector : selectors) {
      if (selector.contains("*")) {
        out.add(new Violation("INVALID_VERIFICATION", unit.unitFile(), "wildcard selector " + selector + " is not allowed; list each test class by its full name"));
        continue;
      }
      if (!seen.add(selector)) {
        out.add(new Violation("INVALID_VERIFICATION", unit.unitFile(), "duplicate selector " + selector));
        continue;
      }
      Path source = tests.publishedFile(selector);
      if (!Files.isRegularFile(source)) {
        out.add(new Violation("MISSING_TEST_REF", unit.unitFile(), "selector " + selector + " names no test class under src/test/java of " + tests.moduleName()));
        continue;
      }
      Object inspected = tests.inspect(source);
      if (inspected instanceof String problem) {
        out.add(new Violation("MISSING_TEST_REF", unit.unitFile(), "selector " + selector + ": " + problem));
      } else if (inspected instanceof Inspected i) {
        if (!i.qualifiedName().equals(selector)) {
          out.add(new Violation("MISSING_TEST_REF", unit.unitFile(), "selector " + selector + " is declared as " + i.qualifiedName()));
        } else if (i.tests().isEmpty()) {
          out.add(new Violation("MISSING_TEST_REF", unit.unitFile(), "selector " + selector + " has no executable test method"));
        }
      }
    }
  }

  private static void checkTestRefs(
      VerificationSpec spec, UnitMetadata m, Path file, TestIndex tests, List<Violation> out)
      throws IOException {
    Set<String> selectors = m.tests() == null ? Set.of() : new HashSet<>(m.tests().selectors());
    for (Claim claim : claims(spec)) {
      Item item = claim.item();
      boolean anyFull = false;
      boolean anyStress = false;
      boolean anySeed = false;
      for (String ref : item.tests()) {
        int hash = ref.indexOf('#');
        if (hash <= 0 || hash == ref.length() - 1) {
          out.add(new Violation("MISSING_TEST_REF", file, item.id() + ": test reference must look like Class#method, got: " + ref));
          continue;
        }
        String className = ref.substring(0, hash);
        String method = ref.substring(hash + 1);
        List<Path> files = tests.publishedFiles(className);
        if (files.isEmpty()) {
          String where = tests.existsOnlyAsLearnerTest(className)
              ? className + " is a learner-authored test, which cannot support a published claim"
              : "no test class " + className + " under src/test/java of " + tests.moduleName();
          out.add(new Violation("MISSING_TEST_REF", file, item.id() + ": " + ref + ": " + where));
          continue;
        }
        if (files.size() > 1) {
          out.add(new Violation("MISSING_TEST_REF", file, item.id() + ": " + className + " is ambiguous: " + files.size() + " files have that name"));
          continue;
        }
        Object inspected = tests.inspect(files.get(0));
        if (inspected instanceof String problem) {
          out.add(new Violation("MISSING_TEST_REF", file, item.id() + ": " + ref + ": " + problem));
          continue;
        }
        Inspected cls = (Inspected) inspected;
        if (cls.disabled()) {
          out.add(new Violation("MISSING_TEST_REF", file, item.id() + ": " + className + " is disabled"));
        } else if (!cls.tags().contains("exercise")) {
          out.add(new Violation("MISSING_TEST_REF", file, item.id() + ": " + className + " is not tagged exercise, so it never runs in verification"));
        } else if (!cls.tests().containsKey(method)) {
          out.add(new Violation("MISSING_TEST_REF", file, item.id() + ": no executable test method " + ref + " (it must be an enabled, non-private, non-static JUnit test)"));
        } else {
          if (!selectors.contains(cls.qualifiedName())) {
            out.add(invalid(file, item.id() + ": " + cls.qualifiedName() + " is not in tests.selectors, so a verdict would not require it"));
          }
          anyFull |= cls.tags().contains("full");
          anyStress |= cls.tags().contains("stress");
          anySeed |= item.seed() != null && Files.readString(files.get(0)).contains(Long.toString(item.seed()));
        }
      }
      checkItemEvidence(claim, anyFull, anyStress, anySeed, file, out);
    }
  }

  /**
   * An exhaustive or sampled claim needs at least one cited test in a class tagged full (the quick
   * tier is not evidence of exhaustiveness); a stress claim needs one in a class tagged stress; a
   * sampled claim's seed must appear in a cited test class. Other cited tests may be supplementary.
   */
  private static void checkItemEvidence(
      Claim claim, boolean anyFull, boolean anyStress, boolean anySeed, Path file, List<Violation> out) {
    Item item = claim.item();
    if (item.tests().isEmpty()) {
      return;
    }
    String status = item.status();
    if (("exhaustive".equals(status) || "sampled".equals(status)) && !anyFull) {
      out.add(invalid(file, item.id() + ": an " + status + " claim must rest on at least one test in a class tagged full"));
    }
    if (claim.section().equals("stress") && !anyStress) {
      out.add(invalid(file, item.id() + ": a stress claim must rest on at least one test in a class tagged stress"));
    }
    if ("sampled".equals(status) && item.seed() != null && !anySeed) {
      out.add(invalid(file, item.id() + ": seed " + item.seed() + " does not appear in any cited test class, so the claim is not reproducible from the source"));
    }
  }

  // ---- negative controls

  /** Every control a unit lists must be well formed and have a directory under the overlay's controls folder. */
  private static void checkControls(
      VerificationSpec spec,
      UnitMetadata m,
      Path file,
      Path repoRoot,
      Map<Path, Set<String>> listedControls,
      List<Violation> out)
      throws IOException {
    if (spec.negativeControls().isEmpty()) {
      out.add(invalid(file, "negativeControls must list at least one deliberately defective implementation"));
    }
    if (m.reference() == null || m.reference().overlay() == null) {
      return;
    }
    String overlay = m.reference().overlay();
    if (!overlay.endsWith(MAIN_SUFFIX)) {
      return;
    }
    Path overlayMain = repoRoot.resolve(overlay);
    Path controls =
        repoRoot.resolve(overlay.substring(0, overlay.length() - MAIN_SUFFIX.length())).resolve("negative-controls");
    Set<String> listed = listedControls.computeIfAbsent(controls, k -> new HashSet<>());
    Set<String> ids = new HashSet<>();
    String prefix = "NC-" + m.id() + "-";
    for (NegativeControl control : spec.negativeControls()) {
      if (blank(control.id())) {
        out.add(invalid(file, "every negative control needs an id"));
        continue;
      }
      if (!ids.add(control.id())) {
        out.add(invalid(file, "duplicate negative control id: " + control.id()));
        continue;
      }
      listed.add(control.id());
      if (!control.id().startsWith(prefix)) {
        out.add(invalid(file, "negative control " + control.id() + " must start with " + prefix));
      }
      if (blank(control.defect())) {
        out.add(invalid(file, "negative control " + control.id() + " needs a defect description"));
      }
      Path directory = controls.resolve(control.id());
      if (!Files.isDirectory(directory)) {
        out.add(new Violation("MISSING_NEGATIVE_CONTROL", file, "listed control has no directory: " + control.id()));
        continue;
      }
      checkControlSources(control.id(), directory, overlayMain, file, out);
    }
  }

  private static void checkControlSources(
      String id, Path directory, Path overlayMain, Path file, List<Violation> out) throws IOException {
    List<Path> sources;
    try (Stream<Path> walk = Files.walk(directory)) {
      sources = walk.filter(p -> p.getFileName().toString().endsWith(".java")).sorted().toList();
    }
    if (sources.isEmpty()) {
      out.add(new Violation("MISSING_NEGATIVE_CONTROL", file, "control " + id + " has no Java source"));
      return;
    }
    for (Path source : sources) {
      String first =
          Files.readAllLines(source).stream().filter(l -> !l.isBlank()).findFirst().orElse("");
      if (!first.startsWith(CONTROL_HEADER + id + ":")) {
        out.add(new Violation("MISSING_NEGATIVE_CONTROL", source, "control source must start with the header \"" + CONTROL_HEADER + id + ": <defect>\""));
      }
      Path relative = directory.relativize(source);
      if (!Files.isRegularFile(overlayMain.resolve(relative))) {
        out.add(new Violation("MISSING_NEGATIVE_CONTROL", source, "control " + id + " does not replace a class in the reference overlay: " + relative));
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

  private static boolean blank(String value) {
    return value == null || value.isBlank();
  }

  private static Violation invalid(Path file, String message) {
    return new Violation("INVALID_VERIFICATION", file, message);
  }
}

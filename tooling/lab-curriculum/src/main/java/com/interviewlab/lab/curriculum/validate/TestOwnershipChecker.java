package com.interviewlab.lab.curriculum.validate;

import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.model.Violation;
import com.interviewlab.lab.curriculum.validate.TestSourceInspector.Inspected;
import com.interviewlab.lab.curriculum.validate.TestSourceInspector.PlannedClass;
import com.interviewlab.lab.verify.ExpectedTest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Who owns each published exercise test (Independent Review 003, F-015 and F-016).
 *
 * <p>A learner verdict is computed from the classes a unit selects, so a published test class that
 * no unit selects is never run for any learner and nothing says so. This check closes that gap. For
 * every test class under {@code src/test/java} of a module that has units (or any module under
 * {@code modules/}), it reports:
 *
 * <ul>
 *   <li>{@code UNSELECTED_TEST_CLASS}: no unit selects it and it is not declared shared;
 *   <li>{@code TEST_SELECTED_BY_MULTIPLE_UNITS}: more than one unit selects it;
 *   <li>{@code TEST_OUTSIDE_UNIT_PACKAGE}: a unit selects a class outside its {@code starter.package};
 *   <li>{@code INVALID_TEST_OWNERSHIP}: a bad {@code shared-tests.yaml}, a shared class that does not
 *       exist or is also selected, or a test source that cannot be read;
 *   <li>{@code OVERLAPPING_UNIT_PACKAGE}: two units of one module have equal or nested starter
 *       packages, so a test's owner would be ambiguous (Review 004, F-017);
 *   <li>{@code SELECTED_TEST_NOT_EXERCISE}: a selected test that learner verification runs but the
 *       reference verification (tests tagged {@code exercise}) does not, so the reference would
 *       never prove it can pass;
 *   <li>{@code UNVERIFIABLE_COMPLETION_TEST}: a test in a unit's full plan whose invocations are
 *       generated at run time, so its coverage cannot be established and it cannot count towards
 *       mastery (ADR-0010).
 * </ul>
 *
 * A class that is shared module-level is declared in {@code modules/<module>/shared-tests.yaml}
 * with a reason. It is verified by the reference run and never counts for any unit's mastery.
 * Helper classes (no test methods) need no owner. Learner-written tests under {@code
 * src/test/learner/java} are not published exercise tests and are not scanned.
 */
final class TestOwnershipChecker {

  private static final ObjectMapper YAML =
      YAMLMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
  private static final String MAIN_SUFFIX = "/src/main/java";
  static final String SHARED_FILE = "shared-tests.yaml";

  private TestOwnershipChecker() {}

  static List<Violation> check(List<LoadedUnit> units, Path repoRoot) throws IOException {
    List<Violation> out = new ArrayList<>();
    Map<Path, List<LoadedUnit>> byModule = new LinkedHashMap<>();
    for (LoadedUnit unit : units) {
      Path module = moduleRoot(unit.metadata(), repoRoot);
      if (module != null) {
        byModule.computeIfAbsent(module, k -> new ArrayList<>()).add(unit);
      }
    }
    Path modules = repoRoot.resolve("modules");
    if (Files.isDirectory(modules)) {
      try (Stream<Path> dirs = Files.list(modules)) {
        for (Path dir : dirs.sorted().toList()) {
          if (Files.isDirectory(dir.resolve("src/test/java"))) {
            byModule.putIfAbsent(dir, List.of());
          }
        }
      }
    }
    for (Map.Entry<Path, List<LoadedUnit>> entry : byModule.entrySet()) {
      checkModule(entry.getKey(), entry.getValue(), repoRoot, out);
    }
    return out;
  }

  private static void checkModule(Path module, List<LoadedUnit> units, Path repoRoot, List<Violation> out)
      throws IOException {
    Path testRoot = module.resolve("src/test/java");
    String moduleName = module.getFileName().toString();

    Set<String> shared = readShared(module, out);

    // Every top-level test class (one with at least one test method) and every test method it declares.
    Map<String, Path> testClasses = new LinkedHashMap<>();
    List<ExpectedTest> referencePlan = new ArrayList<>();
    if (Files.isDirectory(testRoot)) {
      List<Path> sources;
      try (Stream<Path> files = Files.walk(testRoot)) {
        sources = files.filter(p -> p.getFileName().toString().endsWith(".java")).sorted().toList();
      }
      for (Path source : sources) {
        Inspected inspected;
        try {
          inspected = TestSourceInspector.inspect(source, false);
        } catch (IOException e) {
          out.add(new Violation("INVALID_TEST_OWNERSHIP", source, "cannot read the test source: " + e.getMessage()));
          continue;
        }
        for (PlannedClass cls : inspected.classes()) {
          testClasses.putIfAbsent(topLevel(cls.binaryName()), source);
        }
        referencePlan.addAll(ModuleTestPlan.forSource(inspected, VerificationMode.REFERENCE_VERIFY));
      }
    }

    for (String sharedClass : shared) {
      if (!testClasses.containsKey(sharedClass)) {
        out.add(
            new Violation(
                "INVALID_TEST_OWNERSHIP",
                module.resolve(SHARED_FILE),
                "shared class " + sharedClass + " is not a test class under " + moduleName + "/src/test/java"));
      }
    }

    // Who selects what.
    Map<String, List<String>> selectedBy = new HashMap<>();
    for (LoadedUnit unit : units) {
      for (String selector : selectors(unit.metadata())) {
        selectedBy.computeIfAbsent(selector, k -> new ArrayList<>()).add(unit.metadata().id());
      }
    }

    for (Map.Entry<String, Path> entry : testClasses.entrySet()) {
      String cls = entry.getKey();
      List<String> owners = selectedBy.getOrDefault(cls, List.of());
      boolean isShared = shared.contains(cls);
      if (isShared && !owners.isEmpty()) {
        out.add(
            new Violation(
                "INVALID_TEST_OWNERSHIP",
                entry.getValue(),
                cls + " is declared shared but " + String.join(", ", new TreeSet<>(owners)) + " also select(s) it; it must have one owner"));
      } else if (!isShared && owners.isEmpty()) {
        out.add(
            new Violation(
                "UNSELECTED_TEST_CLASS",
                entry.getValue(),
                cls + " is a published test class that no unit selects, so no learner verdict ever runs it;"
                    + " add it to a unit's tests.selectors or declare it in " + moduleName + "/" + SHARED_FILE));
      } else if (!isShared && new HashSet<>(owners).size() > 1) {
        out.add(
            new Violation(
                "TEST_SELECTED_BY_MULTIPLE_UNITS",
                entry.getValue(),
                cls + " is selected by " + String.join(", ", new TreeSet<>(owners)) + "; a test class must have one owner"));
      }
    }

    checkPackages(units, out);

    Set<String> referenceIds = new HashSet<>();
    referencePlan.forEach(t -> referenceIds.add(t.id()));

    for (LoadedUnit unit : units) {
      UnitMetadata m = unit.metadata();
      String pkg = m.starter() == null ? null : m.starter().packageName();
      for (String selector : selectors(m)) {
        if (testClasses.containsKey(selector)
            && !shared.contains(selector)
            && pkg != null
            && !selector.startsWith(pkg + ".")) {
          out.add(
              new Violation(
                  "TEST_OUTSIDE_UNIT_PACKAGE",
                  unit.unitFile(),
                  m.id() + " selects " + selector + ", which is not under its starter package " + pkg));
        }
      }
      UnitTestPlan plan;
      try {
        plan = UnitTestPlan.of(m, repoRoot);
      } catch (IOException e) {
        // A missing or unreadable selected class is reported by the verification check and by the
        // source scan above; there is no plan to compare here.
        continue;
      }
      for (ExpectedTest test : plan.full()) {
        if (!referenceIds.contains(test.id())) {
          out.add(
              new Violation(
                  "SELECTED_TEST_NOT_EXERCISE",
                  unit.unitFile(),
                  m.id() + ": " + test.id() + " runs in learner verification but not in reference verification"
                      + " (tag its class or method @Tag(\"exercise\")), so the reference never proves it passable"));
        }
        if (test.kind() == ExpectedTest.Kind.DYNAMIC) {
          out.add(
              new Violation(
                  "UNVERIFIABLE_COMPLETION_TEST",
                  unit.unitFile(),
                  m.id() + ": " + test.id() + " generates its invocations at run time, so its coverage cannot be established"
                      + " and it cannot count towards mastery; write literal @ValueSource/@CsvSource arguments or separate"
                      + " @Test methods, or tag it stress. A jqwik @Property must state tries (at least 1), a seed, and generation ="
                      + " GenerationMode.RANDOMIZED as literals and take a @ForAll parameter"));
        }
      }
    }
  }

  /** Units of one module must have disjoint starter packages, so a test's owner is never ambiguous (F-017). */
  private static void checkPackages(List<LoadedUnit> units, List<Violation> out) {
    for (int i = 0; i < units.size(); i++) {
      for (int j = i + 1; j < units.size(); j++) {
        UnitMetadata a = units.get(i).metadata();
        UnitMetadata b = units.get(j).metadata();
        if (a.starter() == null || b.starter() == null || a.starter().packageName() == null || b.starter().packageName() == null) {
          continue;
        }
        String pa = a.starter().packageName();
        String pb = b.starter().packageName();
        if (pa.equals(pb) || pa.startsWith(pb + ".") || pb.startsWith(pa + ".")) {
          for (LoadedUnit unit : List.of(units.get(i), units.get(j))) {
            out.add(
                new Violation(
                    "OVERLAPPING_UNIT_PACKAGE",
                    unit.unitFile(),
                    a.id() + " (" + pa + ") and " + b.id() + " (" + pb + ") share or nest starter packages in one module;"
                        + " each unit needs its own package so that tests and learner tests have one owner"));
          }
        }
      }
    }
  }

  /** The declared shared classes, or an empty set (with violations) for a missing or bad file. */
  private static Set<String> readShared(Path module, List<Violation> out) {
    Path file = module.resolve(SHARED_FILE);
    if (!Files.exists(file)) {
      return Set.of();
    }
    SharedFile parsed;
    try {
      parsed = YAML.readValue(file.toFile(), SharedFile.class);
    } catch (IOException e) {
      out.add(new Violation("INVALID_TEST_OWNERSHIP", file, SHARED_FILE + " is not valid: " + describe(e)));
      return Set.of();
    }
    if (parsed == null || parsed.schemaVersion() != 1) {
      out.add(new Violation("INVALID_TEST_OWNERSHIP", file, SHARED_FILE + " must declare schemaVersion: 1"));
      return Set.of();
    }
    Set<String> classes = new HashSet<>();
    for (SharedEntry entry : parsed.shared() == null ? List.<SharedEntry>of() : parsed.shared()) {
      if (entry == null || entry.className() == null || entry.className().isBlank()) {
        out.add(new Violation("INVALID_TEST_OWNERSHIP", file, "a shared entry has no class"));
      } else if (entry.reason() == null || entry.reason().isBlank()) {
        out.add(new Violation("INVALID_TEST_OWNERSHIP", file, entry.className() + " is shared without a reason; say why no single unit owns it"));
        classes.add(entry.className());
      } else if (!classes.add(entry.className())) {
        out.add(new Violation("INVALID_TEST_OWNERSHIP", file, entry.className() + " is declared shared twice"));
      }
    }
    return classes;
  }

  /** The shape of {@code shared-tests.yaml}. */
  record SharedFile(int schemaVersion, List<SharedEntry> shared) {}

  record SharedEntry(@com.fasterxml.jackson.annotation.JsonProperty("class") String className, String reason) {}

  private static String describe(Exception e) {
    return e instanceof JacksonException j ? j.getOriginalMessage() : e.getMessage();
  }

  private static List<String> selectors(UnitMetadata m) {
    return m.tests() == null || m.tests().selectors() == null ? List.of() : m.tests().selectors();
  }

  private static String topLevel(String binaryName) {
    int nested = binaryName.indexOf('$');
    return nested < 0 ? binaryName : binaryName.substring(0, nested);
  }

  private static Path moduleRoot(UnitMetadata m, Path repoRoot) {
    if (m.starter() == null || m.starter().mainRoot() == null || !m.starter().mainRoot().endsWith(MAIN_SUFFIX)) {
      return null;
    }
    String root = m.starter().mainRoot();
    return repoRoot.resolve(root.substring(0, root.length() - MAIN_SUFFIX.length()));
  }
}

package com.interviewlab.lab.curriculum.validate;

import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.validate.TestSourceInspector.Inspected;
import com.interviewlab.lab.curriculum.validate.TestSourceInspector.PlannedClass;
import com.interviewlab.lab.verify.ExpectedTest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Who owns an assessment test, and which tests an assessment must run (OD-005, G3).
 *
 * <p>Assessment tests are independent interview-style checks of a unit, run unaided against the
 * learner's own code by the {@code assessment} profile. They are kept apart from every learning
 * tier by construction: they live in a module's {@link #ROOT} ({@code src/test/assessment/java}),
 * which only the {@code assessment} profile adds to the build, so {@code learner-quick}, {@code
 * learner-verify}, {@code learner-stress}, {@code reference-verify}, and the default build never
 * compile them. The directory is the same shape as the learner-test root: a test belongs to the unit
 * whose {@code starter.package} contains it, by directory and by declared package, and the
 * curriculum validator's rule that unit packages never overlap keeps the owner unambiguous.
 *
 * <p>A test class in a unit's directory that declares tests none of which carries the {@code
 * assessment} tag would never run, and silently so; that is reported as a problem, and the CLI
 * refuses to run an assessment it cannot trust to be complete, as it does for learner tests.
 */
public final class AssessmentTests {

  /** The test source root of assessment tests, relative to a module directory. */
  public static final String ROOT = "src/test/assessment/java";

  private static final String MAIN_SUFFIX = "/src/main/java";

  private AssessmentTests() {}

  /**
   * What a unit owns.
   *
   * @param classes the top-level test classes that carry assessment tests (sorted)
   * @param tests every assessment test method, as the plan a verdict must show was run
   * @param problems reasons the unit's assessment cannot be trusted to be complete
   */
  public record Owned(List<String> classes, List<ExpectedTest> tests, List<String> problems) {
    public Owned {
      classes = List.copyOf(classes);
      tests = List.copyOf(tests);
      problems = List.copyOf(problems);
    }

    /** True when the unit has at least one automated assessment test. */
    public boolean hasTests() {
      return !tests.isEmpty();
    }
  }

  /** An assessment test file that no unit owns. */
  public record Unowned(Path file, String message) {}

  public static Owned forUnit(UnitMetadata unit, Path repoRoot) throws IOException {
    Path unitDir = root(unit, repoRoot).resolve(unit.starter().packageName().replace('.', '/'));
    if (!Files.isDirectory(unitDir)) {
      return new Owned(List.of(), List.of(), List.of());
    }
    String pkg = unit.starter().packageName();
    TreeSet<String> classes = new TreeSet<>();
    List<ExpectedTest> tests = new ArrayList<>();
    List<String> problems = new ArrayList<>();
    for (Path file : javaFiles(unitDir)) {
      Inspected inspected;
      try {
        inspected = TestSourceInspector.inspect(file, false);
      } catch (IOException e) {
        problems.add(file.getFileName() + ": cannot read this assessment test (" + e.getMessage() + ")");
        continue;
      }
      List<ExpectedTest> selected = ModuleTestPlan.forSource(inspected, VerificationMode.ASSESSMENT);
      int declared = inspected.classes().stream().mapToInt(c -> c.methods().size()).sum();
      if (declared > selected.size()) {
        problems.add(
            file.getFileName() + " declares " + (declared - selected.size()) + " test(s) that do not carry the "
                + "assessment tag, so the assessment profile would never run them; tag them or move them");
      }
      for (ExpectedTest test : selected) {
        String top = topLevel(test.className());
        if (inPackage(top, pkg)) {
          classes.add(top);
          tests.add(test);
        } else {
          problems.add(
              file.getFileName() + " sits in the directory of " + unit.id() + " (" + pkg + ") but declares " + top
                  + "; move it or fix its package so that its owner is unambiguous");
        }
      }
    }
    return new Owned(List.copyOf(classes), tests, problems);
  }

  /** Assessment test files, in the modules of {@code units}, that are in no unit's package. */
  public static List<Unowned> unowned(List<UnitMetadata> units, Path repoRoot) throws IOException {
    List<Unowned> out = new ArrayList<>();
    List<Path> roots = units.stream().filter(u -> u.starter() != null).map(u -> root(u, repoRoot)).distinct().sorted().toList();
    for (Path root : roots) {
      if (!Files.isDirectory(root)) {
        continue;
      }
      List<Path> owners =
          units.stream()
              .filter(u -> u.starter() != null && root(u, repoRoot).equals(root))
              .map(u -> root.resolve(u.starter().packageName().replace('.', '/')))
              .toList();
      for (Path file : javaFiles(root)) {
        if (owners.stream().anyMatch(file::startsWith)) {
          continue;
        }
        try {
          Inspected inspected = TestSourceInspector.inspect(file, false);
          if (!inspected.classes().isEmpty()) {
            out.add(new Unowned(file, root.relativize(file) + " is in no unit's package, so no unit owns it and the assessment ignores it"));
          }
        } catch (IOException e) {
          out.add(new Unowned(file, root.relativize(file) + " is in no unit's package and cannot be read (" + e.getMessage() + ")"));
        }
      }
    }
    return out;
  }

  private static boolean inPackage(String topLevelClass, String pkg) {
    int dot = topLevelClass.lastIndexOf('.');
    String classPackage = dot < 0 ? "" : topLevelClass.substring(0, dot);
    return classPackage.equals(pkg) || classPackage.startsWith(pkg + ".");
  }

  private static String topLevel(String binaryName) {
    int nested = binaryName.indexOf('$');
    return nested < 0 ? binaryName : binaryName.substring(0, nested);
  }

  private static Path root(UnitMetadata unit, Path repoRoot) {
    String main = unit.starter().mainRoot();
    if (main == null || !main.endsWith(MAIN_SUFFIX)) {
      throw new IllegalArgumentException(unit.id() + ": starter.mainRoot must end with " + MAIN_SUFFIX);
    }
    return repoRoot.resolve(main.substring(0, main.length() - MAIN_SUFFIX.length())).resolve(ROOT);
  }

  private static List<Path> javaFiles(Path root) throws IOException {
    try (Stream<Path> files = Files.walk(root)) {
      return files.filter(p -> p.getFileName().toString().endsWith(".java")).sorted().toList();
    }
  }
}

package com.interviewlab.lab.curriculum.validate;

import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.verify.ExpectedTest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Who owns a learner-written test (Independent Review 004, F-017). Learner tests live under a
 * module's {@code src/test/learner/java}. One belongs to the unit whose {@code starter.package}
 * contains it, by directory and by declared package, and counts only in that unit's full
 * verification. A learner test in no unit's package belongs to nobody: it is reported ({@code lab
 * doctor}) and never affects any unit's verdict. The validator keeps ownership unambiguous by
 * rejecting units of one module whose starter packages are equal or nested
 * ({@code OVERLAPPING_UNIT_PACKAGE}).
 */
public final class LearnerTestOwnership {

  private static final String MAIN_SUFFIX = "/src/main/java";

  private LearnerTestOwnership() {}

  /**
   * The learner test classes a unit owns (top-level class names, sorted) and the problems found
   * reading its learner tests. A problem means the unit's learner tests cannot be trusted to be
   * complete, so the CLI refuses to verify rather than guess.
   */
  public record Owned(List<String> classes, List<String> problems) {}

  /** A learner test file that no unit owns. */
  public record Unowned(Path file, String message) {}

  public static Owned forUnit(UnitMetadata unit, Path repoRoot) throws IOException {
    Path unitDir = learnerRoot(unit, repoRoot).resolve(unit.starter().packageName().replace('.', '/'));
    TreeSet<String> classes = new TreeSet<>();
    List<String> problems = new ArrayList<>();
    if (!Files.isDirectory(unitDir)) {
      return new Owned(List.of(), List.of());
    }
    String pkg = unit.starter().packageName();
    for (Path file : javaFiles(unitDir)) {
      List<ExpectedTest> tests;
      try {
        tests = ModuleTestPlan.discoverFile(file, VerificationMode.LEARNER_VERIFY);
      } catch (IOException e) {
        problems.add(file.getFileName() + ": cannot read this learner test (" + e.getMessage() + ")");
        continue;
      }
      for (ExpectedTest test : tests) {
        String top = topLevel(test.className());
        if (inPackage(top, pkg)) {
          classes.add(top);
        } else {
          problems.add(
              file.getFileName() + " sits in the directory of " + unit.id() + " (" + pkg + ") but declares " + top
                  + "; move it or fix its package so that its owner is unambiguous");
        }
      }
    }
    return new Owned(List.copyOf(classes), List.copyOf(problems));
  }

  /** Learner test files, in the modules of {@code units}, that are in no unit's package. */
  public static List<Unowned> unowned(List<UnitMetadata> units, Path repoRoot) throws IOException {
    List<Unowned> out = new ArrayList<>();
    List<Path> roots = units.stream().filter(u -> u.starter() != null).map(u -> learnerRoot(u, repoRoot)).distinct().sorted().toList();
    for (Path root : roots) {
      if (!Files.isDirectory(root)) {
        continue;
      }
      List<Path> owners =
          units.stream()
              .filter(u -> u.starter() != null && learnerRoot(u, repoRoot).equals(root))
              .map(u -> root.resolve(u.starter().packageName().replace('.', '/')))
              .toList();
      for (Path file : javaFiles(root)) {
        if (owners.stream().anyMatch(file::startsWith)) {
          continue;
        }
        try {
          if (!ModuleTestPlan.discoverFile(file, VerificationMode.LEARNER_VERIFY).isEmpty()) {
            out.add(new Unowned(file, root.relativize(file) + " is in no unit's package, so no unit owns it and verification ignores it"));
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

  private static Path learnerRoot(UnitMetadata unit, Path repoRoot) {
    String main = unit.starter().mainRoot();
    if (main == null || !main.endsWith(MAIN_SUFFIX)) {
      throw new IllegalArgumentException(unit.id() + ": starter.mainRoot must end with " + MAIN_SUFFIX);
    }
    return repoRoot.resolve(main.substring(0, main.length() - MAIN_SUFFIX.length())).resolve("src/test/learner/java");
  }

  private static List<Path> javaFiles(Path root) throws IOException {
    try (Stream<Path> files = Files.walk(root)) {
      return files.filter(p -> p.getFileName().toString().endsWith(".java")).sorted().toList();
    }
  }
}

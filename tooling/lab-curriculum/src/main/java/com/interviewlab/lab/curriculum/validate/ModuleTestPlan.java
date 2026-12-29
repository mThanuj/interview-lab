package com.interviewlab.lab.curriculum.validate;

import com.interviewlab.lab.curriculum.validate.TestSourceInspector.Inspected;
import com.interviewlab.lab.curriculum.validate.TestSourceInspector.PlannedClass;
import com.interviewlab.lab.curriculum.validate.TestSourceInspector.PlannedMethod;
import com.interviewlab.lab.verify.ExpectedTest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The tests a verification run must execute, discovered from test sources (Independent Review 002,
 * F-007 and F-011). A source file counts only through the tests it declares: a reusable helper,
 * generator, fixture, or oracle class has no test methods, so it is compiled by Maven like any
 * other source but never required to produce a report. The plan is derived from the sources, never
 * from the reports it will be compared with.
 */
public final class ModuleTestPlan {

  private ModuleTestPlan() {}

  /** Every test method under {@code testRoot} that {@code mode} runs, in a stable order. */
  public static List<ExpectedTest> discover(Path testRoot, VerificationMode mode) throws IOException {
    List<Path> sources;
    try (Stream<Path> files = Files.walk(testRoot)) {
      sources = files.filter(p -> p.getFileName().toString().endsWith(".java")).sorted().toList();
    }
    List<ExpectedTest> plan = new ArrayList<>();
    for (Path source : sources) {
      plan.addAll(forSource(TestSourceInspector.inspect(source, false), mode));
    }
    return rejectDuplicates(plan);
  }

  /** The tests {@code mode} runs in one source file (empty for a file with no test methods). */
  public static List<ExpectedTest> discoverFile(Path source, VerificationMode mode) throws IOException {
    return forSource(TestSourceInspector.inspect(source, false), mode);
  }

  /** The tests of the given test classes (by fully qualified top-level name) that {@code mode} runs. */
  static List<ExpectedTest> forClasses(Path testRoot, List<String> topLevelClasses, VerificationMode mode)
      throws IOException {
    List<ExpectedTest> plan = new ArrayList<>();
    for (String cls : topLevelClasses) {
      Path source = testRoot.resolve(cls.replace('.', '/') + ".java");
      if (!Files.isRegularFile(source)) {
        throw new IOException("test class " + cls + " has no source at " + source);
      }
      plan.addAll(forSource(TestSourceInspector.inspect(source), mode));
    }
    return rejectDuplicates(plan);
  }

  static List<ExpectedTest> forSource(Inspected inspected, VerificationMode mode) {
    List<ExpectedTest> plan = new ArrayList<>();
    for (PlannedClass cls : inspected.classes()) {
      for (PlannedMethod method : cls.methods()) {
        Set<String> tags = new HashSet<>(cls.tags());
        tags.addAll(method.tags());
        if (mode.selects(tags)) {
          plan.add(
              new ExpectedTest(
                  cls.binaryName(),
                  method.name(),
                  method.kind(),
                  method.kind() == ExpectedTest.Kind.REPEATED || method.kind() == ExpectedTest.Kind.PROPERTY
                      ? method.repetitions()
                      : 0));
        }
      }
    }
    return plan;
  }

  private static List<ExpectedTest> rejectDuplicates(List<ExpectedTest> plan) throws IOException {
    Set<String> seen = new HashSet<>();
    for (ExpectedTest test : plan) {
      if (!seen.add(test.id())) {
        throw new IOException("test " + test.id() + " is declared twice");
      }
    }
    return List.copyOf(plan);
  }

  /** The distinct class names of a plan, in plan order. */
  public static List<String> classesOf(List<ExpectedTest> plan) {
    return plan.stream().map(ExpectedTest::className).distinct().toList();
  }
}

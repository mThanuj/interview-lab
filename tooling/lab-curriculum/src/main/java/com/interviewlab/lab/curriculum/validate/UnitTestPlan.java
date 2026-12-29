package com.interviewlab.lab.curriculum.validate;

import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.verify.ExpectedTest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Which tests of a unit each verification profile must run. A verdict is {@code COMPLETE} only when
 * every required test method ran in that run and passed (Independent Review 001 F-001, 002 F-007),
 * so the CLI takes its required-test list from here, never from the reports it is reading.
 *
 * <p>The sets mirror the Maven profiles in the domain module, test method by test method, using
 * the tags of the method and of its enclosing classes ({@link VerificationMode}):
 *
 * <ul>
 *   <li>{@link #quick()}: tests tagged {@code exercise} but neither {@code full} nor {@code stress}
 *       (profile {@code learner-quick}).
 *   <li>{@link #full()}: every test that is not tagged {@code stress} (profile {@code
 *       learner-verify}); this is the completion check.
 *   <li>{@link #stress()}: tests tagged {@code exercise} and {@code stress} (profile {@code
 *       learner-stress}).
 * </ul>
 *
 * Learner-authored tests are not part of the plan: the learner decides what they are, and their
 * results count when they run (see {@code VerificationRequest#additionalClasses}).
 */
public record UnitTestPlan(List<ExpectedTest> quick, List<ExpectedTest> full, List<ExpectedTest> stress) {

  public UnitTestPlan {
    quick = List.copyOf(quick);
    full = List.copyOf(full);
    stress = List.copyOf(stress);
  }

  /** The distinct test classes of a plan, nested classes included, in plan order. */
  public static List<String> classes(List<ExpectedTest> plan) {
    return ModuleTestPlan.classesOf(plan);
  }

  /** Builds the plan from the unit's selectors, reading each class's tags from its source. */
  public static UnitTestPlan of(UnitMetadata unit, Path repoRoot) throws IOException {
    if (unit.starter() == null || unit.tests() == null || unit.tests().selectors().isEmpty()) {
      throw new IOException(unit.id() + " has no starter code or no tests.selectors");
    }
    String mainRoot = unit.starter().mainRoot();
    if (mainRoot == null || !mainRoot.endsWith("/src/main/java")) {
      throw new IOException(unit.id() + ": starter.mainRoot must end with /src/main/java");
    }
    Path testRoot =
        repoRoot.resolve(mainRoot.substring(0, mainRoot.length() - "/src/main/java".length())).resolve("src/test/java");
    List<String> selectors = unit.tests().selectors();
    return new UnitTestPlan(
        ModuleTestPlan.forClasses(testRoot, selectors, VerificationMode.LEARNER_QUICK),
        ModuleTestPlan.forClasses(testRoot, selectors, VerificationMode.LEARNER_VERIFY),
        ModuleTestPlan.forClasses(testRoot, selectors, VerificationMode.LEARNER_STRESS));
  }
}

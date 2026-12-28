package com.interviewlab.lab.curriculum.validate;

import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.validate.TestSourceInspector.Inspected;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Which of a unit's test classes each verification profile must run. A verdict is {@code COMPLETE}
 * only when every class the profile requires ran in that run and passed (Independent Review 001,
 * F-001), so the CLI takes its required-class list from here, never from the reports it is reading.
 *
 * <p>The sets mirror the Maven profiles in the domain module:
 *
 * <ul>
 *   <li>{@link #quick()}: classes tagged {@code exercise} but neither {@code full} nor {@code
 *       stress} (profile {@code learner-quick}).
 *   <li>{@link #full()}: every selector class that is not tagged {@code stress} (profile {@code
 *       learner-verify}); this is the completion check.
 *   <li>{@link #stress()}: classes tagged {@code stress} (profile {@code learner-stress}).
 * </ul>
 */
public record UnitTestPlan(List<String> quick, List<String> full, List<String> stress) {

  public UnitTestPlan {
    quick = List.copyOf(quick);
    full = List.copyOf(full);
    stress = List.copyOf(stress);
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
    List<String> quick = new ArrayList<>();
    List<String> full = new ArrayList<>();
    List<String> stress = new ArrayList<>();
    for (String selector : unit.tests().selectors()) {
      Path source = testRoot.resolve(selector.replace('.', '/') + ".java");
      if (!Files.isRegularFile(source)) {
        throw new IOException(unit.id() + ": selector " + selector + " has no source at " + source);
      }
      Inspected inspected = TestSourceInspector.inspect(source);
      if (inspected.tags().contains("stress")) {
        stress.add(selector);
      } else {
        full.add(selector);
        if (inspected.tags().contains("exercise") && !inspected.tags().contains("full")) {
          quick.add(selector);
        }
      }
    }
    return new UnitTestPlan(quick, full, stress);
  }
}

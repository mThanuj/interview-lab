package com.interviewlab.lab.cli;

import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.validate.UnitTestPlan;
import com.interviewlab.lab.verify.ExpectedTest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * A stand-in for Maven that writes Surefire-style reports instead of running anything. What it
 * writes is decided per call by {@code behaviour}, so each test can describe a real or a hostile
 * run: reports for the wrong tier, the wrong unit, a run that wrote nothing, and so on.
 */
class FakeMaven implements MavenRunner {

  /** What one fake run writes. */
  record Run(String mode, String runId, List<ExpectedTest> tests, String outcome, int mavenExit) {}

  private final Path repoRoot;
  private final Function<Invocation, Run> behaviour;
  final List<Invocation> invocations = new ArrayList<>();

  FakeMaven(Path repoRoot, Function<Invocation, Run> behaviour) {
    this.repoRoot = repoRoot;
    this.behaviour = behaviour;
  }

  @Override
  public int run(Invocation invocation) throws IOException {
    invocations.add(invocation);
    Run run = behaviour.apply(invocation);
    if (run == null) {
      return 1; // Maven died before writing any report
    }
    Path reports = repoRoot.resolve("modules").resolve(invocation.moduleDir()).resolve("target").resolve(invocation.mode()).resolve("surefire-reports");
    Files.createDirectories(reports);
    String sources = repoRoot.resolve("modules").resolve(invocation.moduleDir()).resolve("src/main/java").toString();
    Map<String, List<String>> byClass = new LinkedHashMap<>();
    for (ExpectedTest test : run.tests()) {
      String top = test.className().contains("$") ? test.className().substring(0, test.className().indexOf('$')) : test.className();
      List<String> cases = byClass.computeIfAbsent(top, k -> new ArrayList<>());
      int n = test.kind() == ExpectedTest.Kind.SINGLE ? 1 : Math.max(1, test.invocations());
      for (int i = 1; i <= n; i++) {
        String name = test.kind() == ExpectedTest.Kind.SINGLE ? test.method() : test.method() + "(int)[" + i + "]";
        cases.add(testcase(test.className(), name, run.outcome()));
      }
    }
    for (Map.Entry<String, List<String>> entry : byClass.entrySet()) {
      Files.writeString(
          reports.resolve("TEST-" + entry.getKey() + ".xml"),
          "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<testsuite name=\"" + entry.getKey() + "\" tests=\"" + entry.getValue().size() + "\">"
              + "<properties><property name=\"lab.run.id\" value=\"" + run.runId() + "\"/>"
              + "<property name=\"lab.verification.mode\" value=\"" + run.mode() + "\"/>"
              + "<property name=\"lab.main.source.directory\" value=\"" + sources + "\"/></properties>"
              + String.join("", entry.getValue()) + "</testsuite>\n");
    }
    return run.mavenExit();
  }

  private static String testcase(String cls, String name, String outcome) {
    String head = "<testcase name=\"" + name + "\" classname=\"" + cls + "\"";
    return switch (outcome) {
      case "pass" -> head + "/>";
      case "wrong" -> head + "><failure type=\"org.opentest4j.AssertionFailedError\" message=\"expected 3\"/></testcase>";
      case "stub" -> head + "><error type=\"com.interviewlab.lab.support.NotImplementedYet\" message=\"Not implemented yet\"/></testcase>";
      default -> throw new IllegalArgumentException(outcome);
    };
  }

  /** All tests of {@code unit} in the tier a mode names, from the real curriculum and test sources. */
  static List<ExpectedTest> planOf(UnitMetadata unit, Path repoRoot, String mode) throws IOException {
    UnitTestPlan plan = UnitTestPlan.of(unit, repoRoot);
    return switch (mode) {
      case "learner-quick" -> plan.quick();
      case "learner-verify", "reference-verify" -> plan.full();
      case "learner-stress" -> plan.stress();
      default -> throw new IllegalArgumentException(mode);
    };
  }
}

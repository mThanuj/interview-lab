package com.interviewlab.lab.cli;

import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.validate.UnitTestPlan;
import com.interviewlab.lab.verify.ExpectedTest;
import com.interviewlab.lab.verify.Termination;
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

  /**
   * What one fake run writes: every test passes, fails, or is a stub according to {@code outcome},
   * except tests in {@code failingClasses} (which fail) and tests named in {@code perTest}
   * (class#case, with its own outcome: pass, wrong, stub, or skip).
   */
  record Run(
      String mode,
      String runId,
      List<ExpectedTest> tests,
      String outcome,
      int mavenExit,
      java.util.Set<String> failingClasses,
      Map<String, String> perTest,
      Termination termination) {
    Run(String mode, String runId, List<ExpectedTest> tests, String outcome, int mavenExit) {
      this(mode, runId, tests, outcome, mavenExit, java.util.Set.of(), Map.of(), Termination.NORMAL);
    }

    Run(
        String mode,
        String runId,
        List<ExpectedTest> tests,
        String outcome,
        int mavenExit,
        java.util.Set<String> failingClasses,
        Map<String, String> perTest) {
      this(mode, runId, tests, outcome, mavenExit, failingClasses, perTest, Termination.NORMAL);
    }

    /** The same run, but the build was stopped for running out of time (Maven's exit code is then a kill's). */
    Run stopped(String detail) {
      return new Run(mode, runId, tests, outcome, 143, failingClasses, perTest, Termination.timedOut(detail));
    }

    /** The same run, but the learner cancelled it. */
    Run cancelled(String detail) {
      return new Run(mode, runId, tests, outcome, 143, failingClasses, perTest, Termination.cancelled(detail));
    }

    /** The same run, except that only these tests got as far as writing a report. */
    Run reporting(List<ExpectedTest> only) {
      return new Run(mode, runId, only, outcome, mavenExit, failingClasses, perTest, termination);
    }

    /** The same run, except that every test of {@code className} fails. */
    Run failing(String className) {
      java.util.Set<String> more = new java.util.HashSet<>(failingClasses);
      more.add(className);
      return new Run(mode, runId, tests, outcome, mavenExit, more, perTest, termination);
    }

    /** The same run, except that one case has its own outcome. */
    Run with(String testCase, String caseOutcome) {
      Map<String, String> more = new java.util.HashMap<>(perTest);
      more.put(testCase, caseOutcome);
      return new Run(mode, runId, tests, outcome, mavenExit, failingClasses, more, termination);
    }
  }

  /** Text Maven "printed" into the log of every run, or null. */
  String logText;

  private final Path repoRoot;
  private final Function<Invocation, Run> behaviour;
  final List<Invocation> invocations = new ArrayList<>();

  FakeMaven(Path repoRoot, Function<Invocation, Run> behaviour) {
    this.repoRoot = repoRoot;
    this.behaviour = behaviour;
  }

  @Override
  public RunResult run(Invocation invocation) throws IOException {
    invocations.add(invocation);
    Run run = behaviour.apply(invocation);
    if (logText != null) {
      Files.createDirectories(invocation.log().getParent());
      Files.writeString(invocation.log(), logText);
    }
    if (run == null) {
      return new RunResult(1, Termination.NORMAL); // Maven died before writing any report
    }
    Path reports = repoRoot.resolve("modules").resolve(invocation.moduleDir()).resolve("target").resolve(invocation.mode()).resolve("surefire-reports");
    Files.createDirectories(reports);
    String sources = repoRoot.resolve("modules").resolve(invocation.moduleDir()).resolve("src/main/java").toString();
    Map<String, List<String>> byClass = new LinkedHashMap<>();
    for (ExpectedTest test : run.tests()) {
      String top = test.className().contains("$") ? test.className().substring(0, test.className().indexOf('$')) : test.className();
      List<String> cases = byClass.computeIfAbsent(top, k -> new ArrayList<>());
      // A jqwik property is one case, like a plain test; its summary says how many tries it ran.
      boolean property = test.kind() == ExpectedTest.Kind.PROPERTY;
      boolean plain = test.kind() == ExpectedTest.Kind.SINGLE || property;
      int n = plain ? 1 : Math.max(1, test.invocations());
      for (int i = 1; i <= n; i++) {
        String name = plain ? test.method() : test.method() + "(int)[" + i + "]";
        String outcome = run.perTest().getOrDefault(test.className() + "#" + name, run.failingClasses().contains(test.className()) ? "wrong" : run.outcome());
        cases.add(testcase(test.className(), name, outcome, property ? test.invocations() : 0));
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
    return new RunResult(run.mavenExit(), run.termination());
  }

  /** What jqwik prints for a property that passed: the summary block the classifier reads. */
  private static String jqwikSummary(int tries) {
    return "<system-out><![CDATA[                              |-------------------jqwik-------------------\n"
        + "tries = " + tries + "                  | # of calls to property\n"
        + "checks = " + tries + "                 | # of not rejected calls\n"
        + "generation = RANDOMIZED       | parameters are randomly generated\n"
        + "seed = 20261229               | random seed to reproduce generated values\n]]></system-out>";
  }

  private static String testcase(String cls, String name, String outcome, int propertyTries) {
    String simple = cls.substring(cls.lastIndexOf('.') + 1);
    String head = "<testcase name=\"" + name + "\" classname=\"" + cls + "\"";
    String method = name.contains("(") ? name.substring(0, name.indexOf('(')) : name;
    return switch (outcome) {
      case "pass" -> propertyTries > 0 ? head + ">" + jqwikSummary(propertyTries) + "</testcase>" : head + "/>";
      case "wrong" ->
          head + "><failure type=\"org.opentest4j.AssertionFailedError\" message=\"expected: &lt;3&gt; but was: &lt;4&gt;\">"
              + "org.opentest4j.AssertionFailedError: expected: &lt;3&gt; but was: &lt;4&gt;\n"
              + "\tat org.junit.jupiter.api.AssertEquals.assertEquals(AssertEquals.java:145)\n"
              + "\tat com.interviewlab.datastructures.ArrayBasics.something(ArrayBasics.java:23)\n"
              + "\tat " + cls + "." + method + "(" + simple + ".java:42)\n</failure></testcase>";
      case "stub" -> head + "><error type=\"com.interviewlab.lab.support.NotImplementedYet\" message=\"Not implemented yet\"/></testcase>";
      case "skip" -> head + "><skipped message=\"disabled for now\"/></testcase>";
      case "timeout" ->
          head + "><error type=\"java.util.concurrent.TimeoutException\" message=\"" + method + "() timed out after 10 seconds\">"
              + "java.util.concurrent.TimeoutException: " + method + "() timed out after 10 seconds\n</error></testcase>";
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

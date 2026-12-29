package com.interviewlab.lab.curriculum.grade;

import com.interviewlab.lab.curriculum.grade.GradedDefects.Variant;
import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.validate.LearnerTestOwnership;
import com.interviewlab.lab.curriculum.validate.ModuleTestPlan;
import com.interviewlab.lab.curriculum.validate.VerificationMode;
import com.interviewlab.lab.verify.ExpectedTest;
import com.interviewlab.lab.verify.GradedTests;
import com.interviewlab.lab.verify.TestPlanFile;
import com.interviewlab.lab.verify.VerdictReport;
import com.interviewlab.lab.verify.VerificationRequest;
import com.interviewlab.lab.verify.SurefireVerdicts;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

/**
 * The command-line side of graded learner tests (ADR-0014), for {@code tooling/scripts/graded-tests.sh},
 * which runs Maven and cannot link to this library. Exit codes follow ADR-0005: 0 passed, 2 more to do
 * (no learner tests yet, or defects missed), 3 the learner tests are wrong, 4 unverified, 1 usage.
 *
 * <pre>
 * GradedCheck plan    &lt;repoRoot&gt; &lt;unitId&gt; &lt;planFile&gt;
 *     writes the plan of the unit's own learner test methods and prints their top-level classes
 * GradedCheck defects &lt;repoRoot&gt; &lt;module&gt; &lt;unitId&gt;
 *     prints "id TAB directory" for each hidden defect, after validating them
 * GradedCheck grade   &lt;manifest&gt; &lt;planFile&gt; &lt;repoRoot&gt; &lt;module&gt; &lt;unitId&gt;
 *     classifies the runs listed in the manifest and prints the graded verdict
 * </pre>
 *
 * A manifest line is tab separated: {@code correct, reportsDir, runId, sourceTree, mavenExit}, or {@code
 * variant, defectId, reportsDir, runId, sourceTree, mavenExit}. Lines starting with {@code #} are comments.
 * Standard output carries only what the learner may see: defect ids and their descriptions in words.
 */
public final class GradedCheck {

  private static final String MODE = "learner-verify";

  private GradedCheck() {}

  public static void main(String[] args) {
    System.exit(run(args, System.out, System.err));
  }

  static int run(String[] args, PrintStream out, PrintStream err) {
    try {
      if (args.length == 4 && args[0].equals("plan")) {
        return plan(Path.of(args[1]), args[2], Path.of(args[3]), out, err);
      }
      if (args.length == 4 && args[0].equals("defects")) {
        return defects(Path.of(args[1]), args[2], args[3], out, err);
      }
      if (args.length == 6 && args[0].equals("grade")) {
        return grade(Path.of(args[1]), Path.of(args[2]), Path.of(args[3]), args[4], args[5], out, err);
      }
    } catch (IOException | IllegalArgumentException e) {
      err.println("cannot grade: " + e.getMessage());
      return 4;
    }
    err.println("usage: GradedCheck plan <repoRoot> <unitId> <planFile>");
    err.println("       GradedCheck defects <repoRoot> <module> <unitId>");
    err.println("       GradedCheck grade <manifest> <planFile> <repoRoot> <module> <unitId>");
    return 1;
  }

  private static int plan(Path repoRoot, String unitId, Path planFile, PrintStream out, PrintStream err) throws IOException {
    UnitMetadata unit = unit(repoRoot, unitId);
    LearnerTestOwnership.Owned owned = LearnerTestOwnership.forUnit(unit, repoRoot);
    if (!owned.problems().isEmpty()) {
      owned.problems().forEach(p -> err.println("problem: " + p));
      return 4;
    }
    String main = unit.starter().mainRoot();
    Path learnerRoot = repoRoot.resolve(main.substring(0, main.length() - "/src/main/java".length())).resolve("src/test/learner/java");
    List<ExpectedTest> plan = new ArrayList<>();
    for (String cls : owned.classes()) {
      plan.addAll(ModuleTestPlan.discoverFile(learnerRoot.resolve(cls.replace('.', '/') + ".java"), VerificationMode.LEARNER_VERIFY));
    }
    if (plan.isEmpty()) {
      err.println("you have not written any tests for " + unitId + " yet, so there is nothing to grade");
      return 2;
    }
    TestPlanFile.write(planFile, plan);
    ModuleTestPlan.classesOf(plan).stream().map(GradedCheck::topLevel).distinct().forEach(out::println);
    return 0;
  }

  private static int defects(Path repoRoot, String module, String unitId, PrintStream out, PrintStream err) throws IOException {
    GradedDefects.Loaded loaded = GradedDefects.load(repoRoot, module, unitId);
    if (!loaded.problems().isEmpty()) {
      loaded.problems().forEach(p -> err.println("problem: " + p));
      return 4;
    }
    for (Variant v : loaded.variants()) {
      out.println(v.defect().id() + "\t" + v.directory());
    }
    return 0;
  }

  private static int grade(Path manifest, Path planFile, Path repoRoot, String module, String unitId, PrintStream out, PrintStream err)
      throws IOException {
    List<ExpectedTest> plan = TestPlanFile.read(planFile);
    GradedDefects.Loaded loaded = GradedDefects.load(repoRoot, module, unitId);
    if (!loaded.problems().isEmpty()) {
      GradedTests.Report invalid = new GradedTests.Report(GradedTests.Result.UNVERIFIED, List.of(), List.of(), loaded.problems());
      out.print(invalid.render());
      return invalid.exitCode();
    }
    VerdictReport correct = null;
    Map<String, VerdictReport> variants = new LinkedHashMap<>();
    int lineNo = 0;
    for (String line : Files.readAllLines(manifest, StandardCharsets.UTF_8)) {
      lineNo++;
      if (line.isBlank() || line.startsWith("#")) {
        continue;
      }
      String[] f = line.split("\t", -1);
      if (f[0].equals("correct") && f.length == 5) {
        correct = classify(f[1], f[2], f[3], f[4], unitId, plan);
      } else if (f[0].equals("variant") && f.length == 6) {
        variants.put(f[1], classify(f[2], f[3], f[4], f[5], unitId, plan));
      } else {
        throw new IOException(manifest + ":" + lineNo + ": expected 'correct' with 5 fields or 'variant' with 6");
      }
    }
    if (correct == null) {
      throw new IOException(manifest + " has no 'correct' run");
    }
    GradedTests.Report report = GradedTests.grade(correct, loaded.variants().stream().map(Variant::defect).toList(), variants);
    out.print(report.render());
    return report.exitCode();
  }

  private static VerdictReport classify(String reportsDir, String runId, String tree, String mavenExit, String unitId, List<ExpectedTest> plan)
      throws IOException {
    int exit;
    try {
      exit = Integer.parseInt(mavenExit);
    } catch (NumberFormatException e) {
      throw new IOException("the Maven exit code must be a number, got: " + mavenExit);
    }
    return SurefireVerdicts.classify(new VerificationRequest(Path.of(reportsDir), MODE, runId, tree, unitId, plan, List.of(), OptionalInt.of(exit)));
  }

  private static Path unitDirectory(Path repoRoot) {
    return repoRoot.resolve("curriculum");
  }

  private static UnitMetadata unit(Path repoRoot, String unitId) throws IOException {
    return UnitLoader.load(unitDirectory(repoRoot)).units().stream()
        .map(UnitLoader.LoadedUnit::metadata)
        .filter(u -> u.id().equals(unitId))
        .findFirst()
        .orElseThrow(() -> new IOException("no unit " + unitId + " in the curriculum"));
  }

  private static String topLevel(String binaryName) {
    int nested = binaryName.indexOf('$');
    return nested < 0 ? binaryName : binaryName.substring(0, nested);
  }
}

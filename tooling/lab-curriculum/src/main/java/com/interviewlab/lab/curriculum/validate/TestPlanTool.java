package com.interviewlab.lab.curriculum.validate;

import com.interviewlab.lab.verify.TestPlanFile;
import java.io.IOException;
import java.nio.file.Path;

/**
 * Prints the plan of tests a verification run must execute, for scripts that cannot link to this
 * library (such as {@code tooling/scripts/reference-verify.sh}).
 *
 * <pre>
 * TestPlanTool &lt;testRoot&gt; &lt;mode&gt;
 * </pre>
 *
 * {@code mode} is a Maven profile id: learner-quick, learner-verify, learner-stress, or
 * reference-verify. The plan is read from the test sources only. Exit 0 with the plan on standard
 * output; exit 1 on a usage error, an unparsable source, or an empty plan.
 */
public final class TestPlanTool {

  private TestPlanTool() {}

  public static void main(String[] args) {
    if (args.length != 2) {
      System.err.println("usage: TestPlanTool <testRoot> <mode>");
      System.exit(1);
    }
    try {
      var plan = ModuleTestPlan.discover(Path.of(args[0]), VerificationMode.of(args[1]));
      if (plan.isEmpty()) {
        System.err.println("no tests are planned for mode " + args[1] + " under " + args[0]);
        System.exit(1);
      }
      System.out.print(TestPlanFile.format(plan));
    } catch (IOException | IllegalArgumentException e) {
      System.err.println("cannot plan tests: " + e.getMessage());
      System.exit(1);
    }
  }
}

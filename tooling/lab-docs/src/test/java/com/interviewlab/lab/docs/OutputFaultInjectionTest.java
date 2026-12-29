package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Independent Review 007, F-022: replacement is not assumed atomic, so it is verified. For every
 * operation of a build, once as a failure (the code can clean up) and once as a crash (nothing can),
 * the previous portal must survive, the next build must recover, and no garbage may remain.
 */
class OutputFaultInjectionTest {

  @TempDir Path tmp;
  Path repo;

  private List<String> cleanSite(String name, String version) throws Exception {
    Path directory = tmp.resolve("clean-" + name);
    OutputDirectory.replace(OutputDirectory.resolve(repo, directory), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, version));
    return TestTrees.describe(directory);
  }

  private static List<String> garbage(Path parent) throws IOException {
    if (!java.nio.file.Files.exists(parent)) {
      return List.of();
    }
    return TestTrees.names(parent).stream().filter(n -> n.contains(".build-") || n.contains(".old-")).toList();
  }

  /** Runs one build of {@code v2} over an existing {@code v1} (or over nothing) with the given faults. */
  private void run(String label, boolean existing, java.util.function.Function<Integer, FaultOps> faults, int index, List<String> v1, List<String> v2) throws Exception {
    Path parent = tmp.resolve(label);
    Path out = parent.resolve("site");
    if (existing) {
      OutputDirectory.replace(OutputDirectory.resolve(repo, out), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "v1"));
    }
    FaultOps ops = faults.apply(index);
    boolean threw = false;
    try {
      OutputDirectory.replace(OutputDirectory.resolve(repo, out), ops, OutputReplacementTest.site(ops, "v2"));
    } catch (IOException expected) {
      threw = true;
    }
    String where = label + ", operation " + index + (threw ? " (the build failed)" : " (the build reported success)");

    // The next build, whatever it is, first recovers what this one left behind.
    OutputDirectory.recover(OutputDirectory.resolve(repo, out), NioFileOps.INSTANCE);
    if (java.nio.file.Files.exists(out)) {
      List<String> now = TestTrees.describe(out);
      assertThat(now).as("the output is the old site or the new site, complete: " + where).isIn(v1, v2);
    } else {
      assertThat(existing).as("a previous portal must never be lost: " + where).isFalse();
    }
    assertThat(garbage(parent)).as("nothing is left behind after recovery: " + where).isEmpty();

    // And the build after that works.
    OutputDirectory.replace(OutputDirectory.resolve(repo, out), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "v3"));
    assertThat(out.resolve("index.html")).hasContent("index v3");
  }

  private int operationsOfABuild(boolean existing) throws Exception {
    Path parent = tmp.resolve("count-" + existing);
    Path out = parent.resolve("site");
    if (existing) {
      OutputDirectory.replace(OutputDirectory.resolve(repo, out), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "v1"));
    }
    FaultOps counting = FaultOps.never();
    OutputDirectory.replace(OutputDirectory.resolve(repo, out), counting, OutputReplacementTest.site(counting, "v2"));
    return counting.operations();
  }

  @Test
  void aBuildOverAnExistingPortalSurvivesAFailureAtEveryOperation() throws Exception {
    repo = RepoFixture.create(tmp.resolve("repo")).root();
    List<String> v1 = cleanSite("v1", "v1");
    List<String> v2 = cleanSite("v2", "v2");
    int operations = operationsOfABuild(true);
    assertThat(operations).as("a build is more than a handful of operations").isGreaterThan(8);
    for (int i = 1; i <= operations; i++) {
      run("failure-" + i, true, FaultOps::failingAt, i, v1, v2);
    }
  }

  @Test
  void aBuildOverAnExistingPortalIsRecoverableAfterACrashAtEveryOperation() throws Exception {
    repo = RepoFixture.create(tmp.resolve("repo")).root();
    List<String> v1 = cleanSite("v1", "v1");
    List<String> v2 = cleanSite("v2", "v2");
    int operations = operationsOfABuild(true);
    for (int i = 1; i <= operations; i++) {
      run("crash-" + i, true, FaultOps::crashingAt, i, v1, v2);
    }
  }

  @Test
  void aFirstBuildLeavesNothingBrokenAfterAFailureOrACrashAtEveryOperation() throws Exception {
    repo = RepoFixture.create(tmp.resolve("repo")).root();
    List<String> v2 = cleanSite("v2", "v2");
    int operations = operationsOfABuild(false);
    for (int i = 1; i <= operations; i++) {
      run("first-failure-" + i, false, FaultOps::failingAt, i, new ArrayList<>(), v2);
      run("first-crash-" + i, false, FaultOps::crashingAt, i, new ArrayList<>(), v2);
    }
  }
}

package com.interviewlab.lab.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.Violation;
import com.interviewlab.lab.docs.BuildOptions;
import com.interviewlab.lab.docs.BuildReport;
import com.interviewlab.lab.docs.SiteBuilder;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

/**
 * Phase 5, Task 7: the documentation checks and the portal over the real repository, with the real
 * command registry. It lives in the CLI module because the registry does: {@code lab-docs} cannot depend
 * on the CLI, so its own copy of this test keeps a list of command names that a test keeps honest.
 *
 * <p>Every finding below has a reason and a way out. A finding that stops occurring fails the test
 * until its entry is removed, and a new finding fails it until it is fixed or, with a written reason,
 * pinned. No rule is loosened and no document is exempt.
 */
class PortalRealRepositoryTest {

  private static final String BLUEPRINT = "docs/curriculum/blueprint/BLUEPRINT.md";

  /**
   * What the checks find in the real repository today. {@code BLUEPRINT.md} (the curriculum blueprint,
   * for the owner's approval at milestone M1) names the 13 domain module directories it plans, in code
   * spans, and the command {@code lab topics}. The directories are created by the module skeletons right
   * after M1 (BLUEPRINT section 4.4), and {@code lab topics} lands on Day 2 (D-066); the spans become
   * true then and these entries go. The same list is in {@code DocChecksRealRepositoryTest}.
   */
  private static List<String> pinned() {
    List<String> pinned = new ArrayList<>();
    for (int i = 0; i < 13; i++) {
      pinned.add("MISSING_REPO_PATH " + BLUEPRINT);
    }
    pinned.add("UNKNOWN_COMMAND " + BLUEPRINT);
    return pinned;
  }

  private static Path root;
  private static Set<String> registry;

  @BeforeAll
  static void locate() {
    root = CliTestBase.realRepoRoot();
    registry = new TreeSet<>(new CommandLine(new Lab(null)).getSubcommands().keySet());
  }

  private static List<String> shown(BuildReport report) {
    return report.violations().stream().map(v -> v.code() + " " + root.relativize(v.file()).toString().replace('\\', '/')).toList();
  }

  @Test
  void theRealRepositoryHasExactlyThePinnedFindingsAndNoOther() throws IOException {
    BuildReport report = SiteBuilder.check(root, registry);
    assertThat(shown(report)).containsExactlyElementsOf(pinned());
    assertThat(report.violations()).extracting(Violation::code).doesNotContain("OBSOLETE_LEARNER_COMMAND", "DEVELOPER_PATH", "BROKEN_LINK", "SPOILER_IN_OUTPUT", "OUTPUT_DEVELOPER_PATH");
    assertThat(report.out()).isNull();
  }

  @Test
  void theCommandSetGivenToTheChecksIsTheLiveRegistryAndIncludesDocs() {
    assertThat(registry).contains("list", "status", "due", "doctor", "start", "hint", "solution", "test", "verify", "assess", "docs");
    assertThat(registry).isEqualTo(new TreeSet<>(new CommandLine(new Lab(null)).getSubcommands().keySet()));
  }

  @Test
  void thePageCountCoversEveryPublishedMarkdownFile() throws Exception {
    List<String> tracked = trackedFiles();
    long markdownUnderTheRoots =
        tracked.stream().filter(p -> p.endsWith(".md")).filter(p -> p.equals("README.md") || p.equals("CONTRIBUTING.md") || p.startsWith("curriculum/") || p.startsWith("docs/")).filter(PortalRealRepositoryTest::publishable).count();
    BuildReport report = SiteBuilder.check(root, registry);
    assertThat(markdownUnderTheRoots).isGreaterThanOrEqualTo(45);
    assertThat(report.pages()).isGreaterThanOrEqualTo((int) markdownUnderTheRoots);
    assertThat(report.units()).isEqualTo(Catalog.load(root).units().size()).isGreaterThanOrEqualTo(2);
  }

  /** Not a hint, a template, or a reference solution: the three kinds of Markdown the portal never publishes. */
  private static boolean publishable(String path) {
    for (String segment : path.split("/")) {
      String folded = segment.toLowerCase(java.util.Locale.ROOT);
      if (folded.equals("hints") || folded.equals("_templates") || folded.equals("reference-solutions")) {
        return false;
      }
    }
    return true;
  }

  @Test
  void theUnitPagesAreInTheOrderLabListPrints() throws Exception {
    List<String> expected = new ArrayList<>();
    for (LoadedUnit unit : Catalog.load(root).units()) {
      expected.add(root.relativize(unit.unitDir().resolve(unit.metadata().docs())).toString().replace('\\', '/'));
    }
    assertThat(SiteBuilder.unitPagePaths(root, BuildOptions.DEFAULT)).containsExactlyElementsOf(expected);
  }

  @Test
  void aSearchForAMethodNameFindsItsUnitFirstAmongTheLearningPagesAndNoHint() throws Exception {
    String basics = "curriculum/020-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics/README.md";
    List<SiteBuilder.SearchResult> found = SiteBuilder.search(root, BuildOptions.DEFAULT, "sumRange", 20);
    assertThat(found.stream().filter(r -> r.path().startsWith("curriculum/")).findFirst().orElseThrow().path()).isEqualTo(basics);
    assertThat(found).extracting(SiteBuilder.SearchResult::path).noneMatch(p -> p.contains("/hints/"));
  }

  @Test
  void theRealCommandChecksTheRealRepositoryAndExitsWith4ListingOnlyThePinnedFindings() throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ByteArrayOutputStream err = new ByteArrayOutputStream();
    Environment env =
        new Environment(root, root.resolve(".lab/progress.json"), Clock.systemUTC(), new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(err, true, StandardCharsets.UTF_8), null, null, () -> "run", Map.of());
    int exit = Lab.execute(new String[] {"docs", "check"}, env);
    String errors = err.toString(StandardCharsets.UTF_8);
    assertThat(exit).as(errors + out.toString(StandardCharsets.UTF_8)).isEqualTo(4);
    // 14 findings, sorted by file and code: the ten listed are the 13 missing paths' first ten, and four are counted
    assertThat(errors).contains("14 problems").contains("MISSING_REPO_PATH").contains(BLUEPRINT).contains("... and 4 more").doesNotContain("OBSOLETE_LEARNER_COMMAND");
    assertThat(errors.lines().filter(l -> l.startsWith("  MISSING_REPO_PATH ")).count()).isEqualTo(10);
    assertThat(out.toString(StandardCharsets.UTF_8)).doesNotContain("the documentation checks pass");
  }

  private static List<String> trackedFiles() throws Exception {
    Process process = new ProcessBuilder("git", "-C", root.toString(), "ls-files", "-z", "--cached").redirectError(ProcessBuilder.Redirect.DISCARD).start();
    byte[] listing = process.getInputStream().readAllBytes();
    assertThat(process.waitFor(60, TimeUnit.SECONDS)).isTrue();
    assertThat(process.exitValue()).isZero();
    List<String> names = new ArrayList<>();
    int start = 0;
    for (int i = 0; i < listing.length; i++) {
      if (listing[i] == 0) {
        names.add(new String(listing, start, i - start, StandardCharsets.UTF_8));
        start = i + 1;
      }
    }
    return names;
  }
}

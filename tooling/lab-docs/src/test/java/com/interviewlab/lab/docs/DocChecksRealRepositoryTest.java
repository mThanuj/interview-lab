package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Phase 5, Task 6 and Task 7: {@link DocChecks} over the real repository, with the exact list of what it
 * still finds. Task 7 fixed what could be fixed (the ROADMAP sentence about a {@code next} command that
 * does not exist, the audit directory that {@code VERIFICATION_POLICY.md} names, and the learner-facing
 * files that told a learner to run a module-wide profile, F-021). What is left cannot be fixed yet, and
 * each entry below says why and what removes it. The rule is never loosened, no document is exempt, and a
 * finding that stops occurring fails the test until its entry is removed. The CLI module's {@code
 * PortalRealRepositoryTest} asserts the same list with the live command registry.
 */
class DocChecksRealRepositoryTest {

  private static final String BASICS = "curriculum/020-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics/";
  private static final String TRAVERSAL = "curriculum/020-data-structures/010-foundation/010-arrays/020-traversal/010-array-traversal/";

  /**
   * The CLI's commands, as the repository registers them today. {@code lab-docs} cannot depend on the CLI,
   * so {@link #theCommandListCoversEveryCommandDeclaredInLabJava} keeps this list honest; the CLI module's
   * {@code PortalRealRepositoryTest} uses the live registry instead.
   */
  private static final Set<String> COMMANDS = Set.of("list", "status", "due", "doctor", "start", "hint", "solution", "test", "verify", "assess", "docs");

  /**
   * What the checks find in the repository today (sorted by page, then line). The two groups are
   * blueprint findings that cannot be fixed before their reasons come true.
   */
  private static final List<String> CURRENT_FINDINGS = findings();

  private static List<String> findings() {
    List<String> all = new java.util.ArrayList<>();
    // The blueprint (WS-3) names the 13 domain module directories it plans (BLUEPRINT.md lines 92 to 105) in code
    // spans. They become real when the module skeletons are created right after milestone M1 (BLUEPRINT section 4.4),
    // and the 13 entries go then.
    for (int i = 0; i < 13; i++) {
      all.add("MISSING_REPO_PATH docs/curriculum/blueprint/BLUEPRINT.md");
    }
    // The blueprint names `lab topics <domain>`, a command that lands on Day 2 (D-066); the entry goes then.
    all.add("UNKNOWN_COMMAND docs/curriculum/blueprint/BLUEPRINT.md");
    return List.copyOf(all);
  }

  @Test
  void theRealRepositoryHasExactlyTheKnownFindings() throws IOException {
    Path root = RealRepository.root();
    TrackedFiles tracked = TrackedFiles.ofGit(root);
    UnitLoader.Loaded loaded = UnitLoader.load(root.resolve("curriculum"));
    SourceSelector.Selection selection = SourceSelector.select(root, tracked, SourceSelector.trackedUnits(root, tracked, loaded.units()).units());

    // not vacuous: the published pages include the ones the findings are in, and the planning records
    assertThat(selection.pages()).contains("README.md", "docs/curriculum/ROADMAP.md", "docs/testing/VERIFICATION_POLICY.md", "docs/testing/audits/README.md", "docs/curriculum/blueprint/BLUEPRINT.md", "docs/planning/PHASE_5_PLAN.md", BASICS + "README.md", BASICS + "assessment.md", TRAVERSAL + "README.md", TRAVERSAL + "assessment.md");
    assertThat(selection.pages().size()).isGreaterThanOrEqualTo(45);

    List<Violation> found = DocChecks.check(root, tracked, selection.pages(), COMMANDS);

    List<String> shown = found.stream().map(v -> v.code() + " " + root.relativize(v.file()).toString().replace('\\', '/')).toList();
    assertThat(shown).containsExactlyElementsOf(CURRENT_FINDINGS);
    assertThat(found).extracting(Violation::code).doesNotContain("DEVELOPER_PATH");
  }

  @Test
  void theCommandListCoversEveryCommandDeclaredInLabJava() throws IOException {
    Path lab = RealRepository.root().resolve("cli/lab-cli/src/main/java/com/interviewlab/lab/cli/Lab.java");
    String source = Files.readString(lab, StandardCharsets.UTF_8);
    Set<String> declared = new TreeSet<>();
    Matcher matcher = Pattern.compile("@Command\\(\\s*name\\s*=\\s*\"([a-z-]+)\"").matcher(source);
    while (matcher.find()) {
      declared.add(matcher.group(1));
    }
    declared.remove("lab");
    assertThat(declared).as("the subcommands declared in Lab.java").isNotEmpty();
    assertThat(COMMANDS).containsAll(declared);
    // `docs` is declared in DocsCommand.java and registered by one line of Lab.java
    assertThat(source).contains("DocsCommand.class");
    assertThat(COMMANDS).contains("docs");
  }
}

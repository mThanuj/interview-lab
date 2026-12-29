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
 * Phase 5, Task 6: {@link DocChecks} over the real repository, with the exact list of what it finds today.
 *
 * <p><b>Task 7 must reduce {@link #CURRENT_FINDINGS} to empty by fixing the documents</b>, never by
 * weakening a rule or loosening this assertion: the ROADMAP sentence about a {@code next} command that
 * does not exist, the audit directory that {@code VERIFICATION_POLICY.md} names (add
 * {@code docs/testing/audits/README.md}), and the learner-facing files that still tell a learner to run a
 * module-wide profile (F-021; the {@code assessment.md} files are frozen except under decision D-067).
 * Each entry is the finding's code and page, repeated once per occurrence.
 */
class DocChecksRealRepositoryTest {

  /**
   * The CLI's commands, as the repository registers them today. {@code lab-docs} cannot depend on the CLI,
   * so {@link #theCommandListCoversEveryCommandDeclaredInLabJava} keeps this list honest; the integrator's
   * real-repository test uses the live registry instead.
   */
  private static final Set<String> COMMANDS = Set.of("list", "status", "due", "doctor", "start", "hint", "solution", "test", "verify", "assess");

  private static final String BASICS = "curriculum/020-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics/";
  private static final String TRAVERSAL = "curriculum/020-data-structures/010-foundation/010-arrays/020-traversal/010-array-traversal/";

  /**
   * What the checks find in the repository today (sorted by page, then line). Each group says what removes
   * it; the rule is never loosened to make one go away, and a finding that stops occurring fails the test
   * until its line here is removed.
   */
  private static final List<String> CURRENT_FINDINGS = findings();

  private static List<String> findings() {
    List<String> all = new java.util.ArrayList<>();
    // F-021 (Task 7): the learner-facing units still tell the learner to run the module-wide verification.
    for (String f : List.of(BASICS + "README.md", BASICS + "README.md", BASICS + "README.md", BASICS + "assessment.md", TRAVERSAL + "README.md", TRAVERSAL + "README.md", TRAVERSAL + "assessment.md")) {
      all.add("OBSOLETE_LEARNER_COMMAND " + f);
    }
    // Task 7: ROADMAP.md names the CLI's `next` command, which does not exist yet (it lands with Phase 6 commands).
    all.add("UNKNOWN_COMMAND docs/curriculum/ROADMAP.md");
    // The blueprint (WS-3) names the 13 domain modules it plans (BLUEPRINT.md lines 92 to 105). They become real
    // when the module skeletons are created right after milestone M1 (BLUEPRINT section 4.4).
    for (int i = 0; i < 13; i++) {
      all.add("MISSING_REPO_PATH docs/curriculum/blueprint/BLUEPRINT.md");
    }
    // The blueprint names `lab topics <domain>`, a command that lands on Day 2 (D-066).
    all.add("UNKNOWN_COMMAND docs/curriculum/blueprint/BLUEPRINT.md");
    // Task 7: VERIFICATION_POLICY.md names docs/testing/audits/, which does not exist.
    all.add("MISSING_REPO_PATH docs/testing/VERIFICATION_POLICY.md");
    return List.copyOf(all);
  }

  @Test
  void theRealRepositoryHasExactlyTheKnownFindings() throws IOException {
    Path root = RealRepository.root();
    TrackedFiles tracked = TrackedFiles.ofGit(root);
    UnitLoader.Loaded loaded = UnitLoader.load(root.resolve("curriculum"));
    SourceSelector.Selection selection = SourceSelector.select(root, tracked, SourceSelector.trackedUnits(root, tracked, loaded.units()).units());

    // not vacuous: the published pages include the ones the findings are in, and the planning records
    assertThat(selection.pages()).contains("README.md", "docs/curriculum/ROADMAP.md", "docs/testing/VERIFICATION_POLICY.md", "docs/planning/PHASE_5_PLAN.md", BASICS + "README.md", TRAVERSAL + "assessment.md");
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
  }
}

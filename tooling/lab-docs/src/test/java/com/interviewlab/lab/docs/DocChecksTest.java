package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Phase 5, Task 6: the documentation checks over the published Markdown sources. Every case is an
 * in-memory page, so no file system is involved except in the one test that reads pages from disk.
 */
class DocChecksTest {

  private static final Path ROOT = Path.of("fixture-root");
  private static final Set<String> COMMANDS = Set.of("list", "verify", "test", "docs");
  private static final Set<String> TRACKED =
      Set.of("modules/m/A.java", "modules/m/b/B.java", "curriculum/c/README.md", "docs/testing/T.md", "tooling/scripts/x.sh", "cli/lab-cli/pom.xml");

  @TempDir Path tmp;

  // ---- helpers

  private static List<Violation> check(String page, String markdown) {
    return check(Map.of(page, markdown));
  }

  private static List<Violation> check(Map<String, String> pages) {
    return DocChecks.check(ROOT, TrackedFiles.of(TRACKED), pages, COMMANDS);
  }

  private static List<String> codes(List<Violation> violations) {
    return violations.stream().map(Violation::code).toList();
  }

  private static List<Violation> only(List<Violation> violations, String code) {
    return violations.stream().filter(v -> v.code().equals(code)).toList();
  }

  /** A page body whose line 3 is {@code line}. */
  private static String body(String line) {
    return "# Title\n\n" + line + "\n";
  }

  /** The developer path forms are built from parts, so that no document or source here contains one. */
  private static String mac(String name) {
    return String.join("/", "", "Users", name, "work", "lab");
  }

  private static String linux(String name) {
    return String.join("/", "", "home", name, "lab");
  }

  private static String windows(String name, String slash) {
    return String.join(slash, "C:", "Users", name, "lab");
  }

  // ---- MISSING_REPO_PATH

  @Test
  void anExistingFileInACodeSpanIsFine() {
    assertThat(check("docs/a.md", body("See `modules/m/A.java` and `tooling/scripts/x.sh`."))).isEmpty();
  }

  @Test
  void aMissingFileIsReportedWithItsLineAndWhatToDo() {
    List<Violation> found = check("docs/a.md", body("See `modules/m/Nope.java`."));
    assertThat(found).hasSize(1);
    Violation v = found.get(0);
    assertThat(v.code()).isEqualTo("MISSING_REPO_PATH");
    assertThat(v.file()).isEqualTo(ROOT.resolve("docs/a.md"));
    assertThat(v.message()).contains("line 3").contains("modules/m/Nope.java").contains("remove the code formatting");
  }

  @Test
  void aDirectoryIsAPathWhenATrackedFileIsInsideIt() {
    assertThat(check("docs/a.md", body("`curriculum/` `modules/m` `modules/m/` `modules/m/b/`"))).isEmpty();
    List<Violation> found = check("docs/a.md", body("The audits live in `docs/testing/audits/`."));
    assertThat(codes(found)).containsExactly("MISSING_REPO_PATH");
  }

  @ParameterizedTest
  @ValueSource(strings = {"modules/", "curriculum/", "reference-solutions/", "docs/", "tooling/", "cli/", "assessments/", "infrastructure/"})
  void everyListedPrefixIsChecked(String prefix) {
    assertThat(codes(check("docs/a.md", body("`" + prefix + "nothing/here.md`")))).containsExactly("MISSING_REPO_PATH");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "modules/<module>/A.java",
        "modules/*/A.java",
        "modules/{a,b}/A.java",
        "modules/m/.../A.java",
        "modules/m/target/classes",
        "modules/m/.lab/x",
        "docs/target/x.md",
        ".lab/progress.json",
        "src/main/java/X.java",
        "Modules/m/Nope.java",
        "modules/m/A.java -am verify",
        "docs/a.md and more",
        "e.g.",
        "x"
      })
  void spansThatAreNotRepositoryPathsAreNotChecked(String span) {
    assertThat(check("docs/a.md", body("`" + span + "`"))).isEmpty();
  }

  @Test
  void spansInHeadingsTablesAndListsAreChecked() {
    String md = "# Title with `docs/missing-heading.md`\n\n- item `docs/missing-item.md`\n\n| a | b |\n|---|---|\n| `docs/missing-cell.md` | x |\n";
    List<Violation> found = check("docs/a.md", md);
    assertThat(found).extracting(Violation::code).containsOnly("MISSING_REPO_PATH");
    assertThat(found).hasSize(3);
    assertThat(found).anySatisfy(v -> assertThat(v.message()).contains("docs/missing-cell.md").contains("line 7"));
  }

  @Test
  void aPipeSplitsATableCellEvenInsideBackticksSoThereIsNoCodeSpan() {
    // with the GFM table rules, as the renderer reads it, this row has three cells and no code span
    String table = "| a | b |\n|---|---|\n| `docs/missing.md|y` | z |\n";
    assertThat(check("docs/a.md", "# T\n\n" + table)).isEmpty();
    // the same text outside a table is one code span, which is a missing path
    assertThat(codes(check("docs/a.md", "# T\n\n`docs/missing.md|y`\n"))).containsExactly("MISSING_REPO_PATH");
  }

  @Test
  void aPathInAFencedBlockIsNotChecked() {
    assertThat(check("docs/a.md", "# T\n\n```text\nmodules/m/Nope.java\n```\n")).isEmpty();
  }

  @Test
  void planningAndReviewRecordsAreExemptFromPathAndCommandChecks() {
    String md = body("`modules/m/Nope.java` and `lab frobnicate` and the CLI's `next` command.");
    assertThat(check("docs/planning/p.md", md)).isEmpty();
    assertThat(check("docs/reviews/r.md", md)).isEmpty();
    assertThat(check("docs/planning/deep/q.md", md)).isEmpty();
    // near misses are not exempt
    assertThat(codes(check("docs/planning-notes/p.md", md))).containsExactly("MISSING_REPO_PATH", "UNKNOWN_COMMAND", "UNKNOWN_COMMAND");
    assertThat(only(check("docs/reviewsx/r.md", md), "MISSING_REPO_PATH")).hasSize(1);
    assertThat(only(check("curriculum/planning/r.md", md), "MISSING_REPO_PATH")).hasSize(1);
  }

  // ---- UNKNOWN_COMMAND

  @Test
  void knownCommandsInSpansAndFencesPass() {
    String md = "# T\n\nRun `lab verify <id>` or `./lab list` or `./lab test DS-1`.\n\n```bash\n./lab verify DS-1\nlab list\n```\n";
    assertThat(check("docs/a.md", md)).isEmpty();
  }

  @Test
  void anUnknownCommandIsReportedInASpanAndInAFence() {
    String md = "# T\n\nRun `lab frobnicate`.\n\n```bash\n./lab list\n./lab zap DS-1\n```\n";
    List<Violation> found = check("docs/a.md", md);
    assertThat(codes(found)).containsExactly("UNKNOWN_COMMAND", "UNKNOWN_COMMAND");
    assertThat(found.get(0).message()).contains("line 3").contains("frobnicate").contains("lab --help");
    assertThat(found.get(1).message()).contains("line 7").contains("zap");
  }

  @ParameterizedTest
  @ValueSource(strings = {"./lab --help", "./lab --version", "lab -h", "lab -V"})
  void helpAndVersionOptionsAreAllowed(String command) {
    assertThat(check("docs/a.md", body("`" + command + "`"))).isEmpty();
  }

  @Test
  void anUnknownOptionIsNotACommand() {
    assertThat(codes(check("docs/a.md", body("`./lab --bogus`")))).containsExactly("UNKNOWN_COMMAND");
  }

  @ParameterizedTest
  @ValueSource(strings = {"./lab <command>", "lab [options]", "lab $CMD", "lab ...", "lab", "./lab", "lab.cmd frobnicate", "labels frobnicate", "elab frobnicate", "./lab/frobnicate"})
  void placeholdersAndLookalikesAreNotCommands(String span) {
    assertThat(check("docs/a.md", body("`" + span + "`"))).isEmpty();
  }

  @Test
  void theCliPhraseNamesACommandToo() {
    assertThat(codes(check("docs/a.md", body("The CLI's `next` command derives the recommendation.")))).containsExactly("UNKNOWN_COMMAND");
    assertThat(check("docs/a.md", body("The CLI's `verify` command is the full check."))).isEmpty();
    assertThat(codes(check("docs/a.md", body("the cli's `next` command")))).containsExactly("UNKNOWN_COMMAND");
    assertThat(codes(check("docs/a.md", body("The CLI\u2019s `next` command.")))).containsExactly("UNKNOWN_COMMAND");
    // the phrase across a line break
    assertThat(codes(check("docs/a.md", "# T\n\nThe CLI's\n`next`\ncommand does it.\n"))).containsExactly("UNKNOWN_COMMAND");
    // other sentences that mention a word in code are not command claims
    assertThat(check("docs/a.md", body("The CLI's `next` step. A `next` command elsewhere. The tool's `next` command."))).isEmpty();
    assertThat(check("docs/a.md", body("The CLI's `<name>` command."))).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"bash", "sh", "shell", "zsh", "console", "BASH", "bash title=x"})
  void shellFencesAreChecked(String info) {
    assertThat(codes(check("docs/a.md", "# T\n\n```" + info + "\n./lab zap\n```\n"))).containsExactly("UNKNOWN_COMMAND");
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "text", "java", "yaml", "bashful"})
  void otherFencesAreNotChecked(String info) {
    assertThat(check("docs/a.md", "# T\n\n```" + info + "\n./lab zap\n```\n")).isEmpty();
  }

  @Test
  void promptsChainsAndTheRepositoryPlaceholderAreRecognised() {
    String fence = String.join("\n", "```bash", "$ ./lab zap1", "cd \"$REPO\" && ./lab zap2", "ls ; lab zap3", "\"$REPO/lab\" zap4 --x", "$REPO/lab list", "```");
    List<Violation> found = check("docs/a.md", "# T\n\n" + fence + "\n");
    assertThat(found).hasSize(4);
    assertThat(found).extracting(v -> v.message().replaceAll(".*(zap\\d).*", "$1")).containsExactly("zap1", "zap2", "zap3", "zap4");
  }

  @Test
  void commentsAndProseInAFenceAreNotCommands() {
    String fence = String.join("\n", "```bash", "# Interview lab setup", "./lab list   # lab nonsense here", "./lab list   # ok && lab nonsense", "echo the lab directory", "```");
    assertThat(check("docs/a.md", "# T\n\n" + fence + "\n")).isEmpty();
  }

  @Test
  void withNoKnownCommandsEveryCommandIsUnknown() {
    assertThat(codes(DocChecks.check(ROOT, TrackedFiles.of(TRACKED), Map.of("docs/a.md", body("`lab list`")), Set.of()))).containsExactly("UNKNOWN_COMMAND");
  }

  // ---- DEVELOPER_PATH

  static Stream<Arguments> developerPaths() {
    return Stream.of(
        Arguments.of("macOS", mac("alice")),
        Arguments.of("Linux", linux("alice")),
        Arguments.of("Windows backslashes", windows("alice", "\\")),
        Arguments.of("Windows slashes", windows("alice", "/")),
        Arguments.of("Windows escaped backslashes", windows("alice", "\\\\")),
        Arguments.of("Windows lower-case drive", windows("alice", "\\").replace("C:", "d:")),
        Arguments.of("a file URL", "file://" + mac("alice")),
        Arguments.of("a WSL path", "/mnt/c" + mac("alice").replace("/work/lab", "")),
        Arguments.of("no trailing part", String.join("/", "", "Users", "alice")),
        Arguments.of("a dotted name", linux("first.last")),
        Arguments.of("a hyphenated name", linux("first-last")));
  }

  static Stream<String> publishedPages() {
    return Stream.of("docs/a.md", "docs/planning/p.md", "docs/reviews/r.md", "README.md", "curriculum/c/README.md", "docs/architecture/adr/0001.md");
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("developerPaths")
  void aDeveloperPathIsReportedOnEveryPublishedPage(String form, String path) {
    publishedPages()
        .forEach(
            page -> {
              List<Violation> found = check(page, body("Run it in " + path + " first."));
              assertThat(codes(found)).as(form + " in " + page).containsExactly("DEVELOPER_PATH");
              assertThat(found.get(0).message()).contains("line 3").contains("$REPO");
              assertThat(found.get(0).file()).isEqualTo(ROOT.resolve(page));
            });
  }

  @Test
  void aDeveloperPathInACodeSpanOrAFenceIsReportedToo() {
    String md = "# T\n\n`" + mac("alice") + "`\n\n```bash\ncd " + linux("bob") + "\n```\n";
    assertThat(check("docs/a.md", md)).extracting(Violation::code).containsExactly("DEVELOPER_PATH", "DEVELOPER_PATH");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "$REPO/docs/a.md",
        "\"$REPO\"/lab",
        "/Users/<name>/work",
        "/home/<name>/lab",
        "C:\\Users\\<name>\\lab",
        "/Users/$USER/work",
        "/home/${USER}/work",
        "C:\\Users\\%USERNAME%\\lab",
        "~/work/lab",
        "/Users/you/work",
        "/home/username/work",
        "/home/YOUR-NAME/work",
        "C:\\Users\\Name\\lab",
        "/Users/../x",
        "/Users/",
        "/home/",
        "docs/users/alice/notes",
        "src/home/alice/x",
        "https://example.org/home/alice/page",
        "https://example.org/Users/alice/page",
        "modules/home/alice/x"
      })
  void placeholdersAndRelativeLookalikesAreAccepted(String text) {
    assertThat(check("docs/planning/p.md", body("Path: " + text))).isEmpty();
  }

  @Test
  void thePlansOwnDescriptionOfTheRuleIsNotAViolation() {
    String sentence =
        "7. **No developer-specific absolute path** in any published page: `/Users/<name>/`, `/home/<name>/`, `C:\\Users\\<name>\\` is `DEVELOPER_PATH`, for every published page (including planning and review records, which are published too). Placeholders replace them.";
    assertThat(check("docs/planning/PHASE_5_PLAN.md", body(sentence))).isEmpty();
  }

  @Test
  void aNameThatOnlyContainsAPlaceholderWordIsStillAPath() {
    assertThat(codes(check("docs/a.md", body("in " + linux("username123"))))).containsExactly("DEVELOPER_PATH");
    assertThat(codes(check("docs/a.md", body("in " + linux("yourself"))))).containsExactly("DEVELOPER_PATH");
  }

  @Test
  void theSamePathTwiceOnOneLineIsOneFinding() {
    String line = "cd " + mac("alice") + " && ls " + mac("alice") + " && cd " + linux("bob");
    List<Violation> found = check("docs/a.md", body(line));
    assertThat(found).hasSize(2);
    assertThat(found).allSatisfy(v -> assertThat(v.message()).contains("line 3"));
  }

  @Test
  void eachOccurrenceIsReportedWithItsLine() {
    String md = "# T\n\n" + mac("alice") + "\n\nfine\n\n" + linux("bob") + "\n";
    List<Violation> found = check("docs/a.md", md);
    assertThat(found).hasSize(2);
    assertThat(found.get(0).message()).contains("line 3");
    assertThat(found.get(1).message()).contains("line 7");
  }

  // ---- OBSOLETE_LEARNER_COMMAND

  private static final String OBSOLETE = "./mvnw -P learner-verify -pl modules/020-data-structures -am verify";

  @Test
  void aModuleWideLearnerCommandInASpanOrAFenceUnderCurriculumIsReported() {
    String md = "# T\n\nRun `" + OBSOLETE + "`.\n\n```bash\n" + OBSOLETE + "\n```\n";
    List<Violation> found = check("curriculum/d/u/README.md", md);
    assertThat(codes(found)).containsExactly("OBSOLETE_LEARNER_COMMAND", "OBSOLETE_LEARNER_COMMAND");
    assertThat(found.get(0).message()).contains("line 3").contains("./lab verify");
    assertThat(found.get(1).message()).contains("line 6");
  }

  @Test
  void theSameCommandOutsideCurriculumIsAMaintainerCommand() {
    String md = "# T\n\nRun `" + OBSOLETE + "`.\n\n```bash\n" + OBSOLETE + "\n```\n";
    assertThat(check("docs/testing/x.md", md)).isEmpty();
    assertThat(check("README.md", md)).isEmpty();
    assertThat(check("docs/planning/p.md", md)).isEmpty();
    assertThat(check("curricula/x.md", md)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "./lab verify DS-X-001",
        "./mvnw -P learner-verify verify",
        "./mvnw -P reference-verify -pl modules/m -am verify",
        "./mvnw -pl modules/m -am verify",
        "./mvnw -P learner-quick",
        "-P learner- and -pl modules/ as a sentence"
      })
  void commandsThatLackOneHalfAreNotReported(String command) {
    String text = command.startsWith("-P learner-") ? "Text: " + command : "`" + command + "`";
    assertThat(check("curriculum/d/u/README.md", body(text))).isEmpty();
  }

  @Test
  void proseThatNamesBothFlagsIsNotACommand() {
    assertThat(check("curriculum/d/u/README.md", body("Do not use -P learner-verify together with -pl modules/x."))).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "./mvnw -P learner-verify -pl modules/m -am verify",
        "./mvnw -pl modules/m -P learner-verify -am verify",
        "./mvnw -Plearner-verify -pl modules/m verify",
        "./mvnw -P learner-verify -plmodules/m verify",
        "./mvnw --activate-profiles learner-verify --projects modules/m verify",
        "./mvnw -P learner-full -pl ./modules/m verify",
        "mvn -P learner-stress -pl \"modules/m\" verify"
      })
  void everySpellingOfTheModuleWideLearnerCommandIsReported(String command) {
    assertThat(codes(check("curriculum/d/u/README.md", body("`" + command + "`")))).containsExactly("OBSOLETE_LEARNER_COMMAND");
  }

  @Test
  void aCommandContinuedOverLinesIsOneCommand() {
    String fence = "```bash\n./mvnw -P learner-verify \\\n  -pl modules/m \\\n  -am verify\n```\n";
    List<Violation> found = check("curriculum/d/u/README.md", "# T\n\n" + fence);
    assertThat(codes(found)).containsExactly("OBSOLETE_LEARNER_COMMAND");
    assertThat(found.get(0).message()).contains("line 4");
  }

  @Test
  void twoDifferentCommandsOnSeparateLinesAreNotOneCommand() {
    String fence = "```bash\n./mvnw -P learner-verify verify\n./mvnw -pl modules/m verify\n```\n";
    assertThat(check("curriculum/d/u/README.md", "# T\n\n" + fence)).isEmpty();
  }

  @Test
  void anIndentedCodeBlockIsCode() {
    String md = "# T\n\nRun this:\n\n    " + OBSOLETE + "\n";
    assertThat(codes(check("curriculum/d/u/README.md", md))).containsExactly("OBSOLETE_LEARNER_COMMAND");
  }

  @Test
  void anyFenceLanguageCounts() {
    assertThat(codes(check("curriculum/d/u/README.md", "# T\n\n```\n" + OBSOLETE + "\n```\n"))).containsExactly("OBSOLETE_LEARNER_COMMAND");
    assertThat(codes(check("curriculum/d/u/README.md", "# T\n\n```text\n" + OBSOLETE + "\n```\n"))).containsExactly("OBSOLETE_LEARNER_COMMAND");
  }

  // ---- MULTIPLE_TITLES (a page has exactly one level-1 heading: the one h1 of the page)

  @Test
  void aSecondLevelOneHeadingIsReportedAtItsLine() {
    List<Violation> found = check("docs/a.md", "# First\n\ntext\n\n# Second\n\nmore\n");
    assertThat(codes(found)).containsExactly("MULTIPLE_TITLES");
    assertThat(found.get(0).message()).contains("line 5").contains("exactly one").contains("## ");
    assertThat(found.get(0).file()).isEqualTo(ROOT.resolve("docs/a.md"));
  }

  @Test
  void everyLevelOneHeadingAfterTheFirstIsReportedOnce() {
    List<Violation> found = check("docs/a.md", "# One\n\n# Two\n\n# Three\n");
    assertThat(codes(found)).containsExactly("MULTIPLE_TITLES", "MULTIPLE_TITLES");
    assertThat(found.get(0).message()).contains("line 3");
    assertThat(found.get(1).message()).contains("line 5");
  }

  @Test
  void aSetextLevelOneHeadingIsAnH1Too() {
    assertThat(codes(check("docs/a.md", "# ATX\n\ntext\n\nSetext\n======\n"))).containsExactly("MULTIPLE_TITLES");
    assertThat(codes(check("docs/a.md", "First\n=====\n\nSecond\n======\n"))).containsExactly("MULTIPLE_TITLES");
  }

  @Test
  void aLevelOneHeadingInAQuoteOrAListIsStillAnH1() {
    assertThat(codes(check("docs/a.md", "# T\n\n> # Quoted\n"))).containsExactly("MULTIPLE_TITLES");
    assertThat(codes(check("docs/a.md", "# T\n\n- # In a list\n"))).containsExactly("MULTIPLE_TITLES");
  }

  @Test
  void lowerLevelsAndLookalikesAreNotTitles() {
    String md = "# T\n\n## A\n\n### B\n\n#hashtag\n\n####### seven\n\ntext # not at the start\n\n    # indented code\n\n```bash\n# a comment\n```\n\n<h1>raw html is escaped, never an h1</h1>\n";
    assertThat(check("docs/a.md", md)).isEmpty();
  }

  @Test
  void aPageWithNoLevelOneHeadingIsTheRenderersFindingNotThisRules() {
    assertThat(check("docs/a.md", "## Only a second level\n")).isEmpty();
  }

  @Test
  void theRuleAppliesToEveryPublishedPageIncludingRecords() {
    publishedPages()
        .forEach(
            page -> assertThat(codes(check(page, "# A\n\n# B\n"))).as(page).containsExactly("MULTIPLE_TITLES"));
  }

  @Test
  void aCodeSpanInAnExtraTitleIsStillCheckedByTheOtherRules() {
    List<Violation> found = check("docs/a.md", "# A\n\n# B `modules/m/Nope.java`\n");
    assertThat(codes(found)).containsExactly("MISSING_REPO_PATH", "MULTIPLE_TITLES");
  }

  // ---- order, files, and the exact rule list

  @Test
  void violationsAreSortedByFileThenCodeThenLineWhateverTheInputOrder() {
    Map<String, String> pages = new LinkedHashMap<>();
    pages.put("docs/z.md", body("`modules/m/Nope.java`"));
    pages.put("docs/a.md", "# T\n\n`lab zap`\n\n`modules/m/Nope.java`\n\n`modules/m/Nope2.java`\n");
    pages.put("README.md", body(mac("alice")));
    List<Violation> found = check(pages);
    assertThat(found).extracting(v -> ROOT.relativize(v.file()).toString() + " " + v.code()).containsExactly(
        "README.md DEVELOPER_PATH", "docs/a.md MISSING_REPO_PATH", "docs/a.md MISSING_REPO_PATH", "docs/a.md UNKNOWN_COMMAND", "docs/z.md MISSING_REPO_PATH");
    assertThat(found.get(1).message()).contains("Nope.java");
    assertThat(found.get(2).message()).contains("Nope2.java");
    Map<String, String> reversed = new LinkedHashMap<>();
    List<String> keys = List.copyOf(pages.keySet()).reversed();
    keys.forEach(k -> reversed.put(k, pages.get(k)));
    assertThat(check(reversed)).isEqualTo(found);
  }

  @Test
  void thePagesCanBeReadFromTheRepositoryOnDisk() throws IOException {
    Files.createDirectories(tmp.resolve("docs"));
    Files.writeString(tmp.resolve("docs/a.md"), body("`modules/m/Nope.java` and `lab zap`"), StandardCharsets.UTF_8);
    Files.writeString(tmp.resolve("README.md"), body("fine"), StandardCharsets.UTF_8);
    List<Violation> found = DocChecks.check(tmp, TrackedFiles.of(TRACKED), List.of("README.md", "docs/a.md"), COMMANDS);
    assertThat(found).extracting(Violation::code).containsExactly("MISSING_REPO_PATH", "UNKNOWN_COMMAND");
    assertThat(found).allSatisfy(v -> assertThat(v.file()).isEqualTo(tmp.resolve("docs/a.md")));
  }

  @Test
  void aCleanPageHasNoViolations() {
    assertThat(check("docs/a.md", "# Clean\n\nJust prose, `code`, and a [link](b.md).\n")).isEmpty();
  }
}

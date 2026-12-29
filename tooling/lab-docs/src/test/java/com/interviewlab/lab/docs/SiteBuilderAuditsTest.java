package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.model.Violation;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Phase 5, Task 6: the three audits are wired into the build, on the bytes that would be written, and a
 * violation from any of them blocks the write. The audits' own rules are tested with the audits. A real
 * pipeline run cannot produce a leak (that is what the audits guard against), so the tests below hand
 * the pipeline a defective plan through the seam a test may use, between planning and auditing.
 */
class SiteBuilderAuditsTest {

  private static final String UNIT_DIR = "curriculum/010-d/010-foundation/010-a/010-s/010-u/";
  private static final String HINT = "the distinctive hint sentence about halves and remainders";

  @TempDir Path tmp;
  private BuildFixture fixture;
  private Path out;

  @BeforeEach
  void setUp() throws Exception {
    fixture = BuildFixture.create(tmp.resolve("repo"));
    fixture.write(UNIT_DIR + "hints/1.md", HINT + "\n");
    out = tmp.resolve("site");
  }

  // ---- helpers

  private SiteBuilder.Seams seams(UnaryOperator<SiteWriter.Plan> hook) {
    return SiteBuilder.Seams.real().withAfterPlan(hook).withUserHome(tmp.resolve("fakehome"));
  }

  private static UnaryOperator<SiteWriter.Plan> editing(String file, UnaryOperator<String> edit) {
    return plan -> {
      Map<String, byte[]> files = new TreeMap<>(plan.files());
      String text = new String(files.get(file), StandardCharsets.UTF_8);
      files.put(file, edit.apply(text).getBytes(StandardCharsets.UTF_8));
      return new SiteWriter.Plan(files, plan.manifest());
    };
  }

  private static UnaryOperator<SiteWriter.Plan> addingFile(String file, String content) {
    return plan -> {
      Map<String, byte[]> files = new TreeMap<>(plan.files());
      files.put(file, content.getBytes(StandardCharsets.UTF_8));
      return new SiteWriter.Plan(files, plan.manifest());
    };
  }

  private static UnaryOperator<SiteWriter.Plan> removingFile(String file) {
    return plan -> {
      Map<String, byte[]> files = new TreeMap<>(plan.files());
      files.remove(file);
      return new SiteWriter.Plan(files, plan.manifest());
    };
  }

  private static UnaryOperator<SiteWriter.Plan> manifest(UnaryOperator<List<Provenance>> edit) {
    return plan -> new SiteWriter.Plan(plan.files(), edit.apply(new ArrayList<>(plan.manifest())));
  }

  private static UnaryOperator<SiteWriter.Plan> then(UnaryOperator<SiteWriter.Plan> first, UnaryOperator<SiteWriter.Plan> second) {
    return plan -> second.apply(first.apply(plan));
  }

  /** Both the check and the build must refuse, with the same violations, and the build must write nothing. */
  private List<Violation> refused(UnaryOperator<SiteWriter.Plan> hook) throws Exception {
    BuildReport check = SiteBuilder.check(fixture.root, BuildFixture.COMMANDS, BuildOptions.DEFAULT, seams(hook));
    BuildReport build = SiteBuilder.build(fixture.root, out, BuildFixture.COMMANDS, BuildOptions.DEFAULT, seams(hook));
    assertThat(check.violations()).isNotEmpty();
    assertThat(build.violations()).isEqualTo(check.violations());
    assertThat(build.out()).isNull();
    assertThat(out).as("nothing is written").doesNotExist();
    assertThat(TestTrees.names(tmp)).containsExactly("repo");
    return build.violations();
  }

  private static List<String> shown(List<Violation> violations) {
    return violations.stream().map(v -> v.code() + " " + v.file()).toList();
  }

  // ---- a clean pipeline passes the same seams

  @Test
  void anUntouchedPlanPassesEveryAudit() throws Exception {
    BuildReport report = SiteBuilder.build(fixture.root, out, BuildFixture.COMMANDS, BuildOptions.DEFAULT, seams(plan -> plan));
    assertThat(report.violations()).isEmpty();
    assertThat(out.resolve("index.html")).isRegularFile();
  }

  @Test
  void theAuditsRunOnTheBytesThatAreWrittenAndTheWriteIsTheAuditedPlan() throws Exception {
    BuildReport report = SiteBuilder.build(fixture.root, out, BuildFixture.COMMANDS, BuildOptions.DEFAULT, seams(editing("docs/planning/note.html", s -> s + "<!-- harmless marker -->\n")));
    assertThat(report.violations()).isEmpty();
    assertThat(BuildFixture.read(out.resolve("docs/planning/note.html"))).endsWith("<!-- harmless marker -->\n");
  }

  // ---- SpoilerAudit

  @Test
  void aHintLineInAPageBlocksTheBuildAndTheMessageNamesTheHintFileButNeverQuotesIt() throws Exception {
    List<Violation> found = refused(editing("docs/planning/note.html", s -> s + "<p>The distinctive HINT sentence about halves &#97;nd remainders</p>\n"));
    assertThat(shown(found)).containsExactly("SPOILER_IN_OUTPUT docs/planning/note.html");
    assertThat(found.get(0).message()).contains(UNIT_DIR + "hints/1.md:1").doesNotContain("halves");
  }

  @Test
  void aHintWordInTheSearchIndexBlocksTheBuild() throws Exception {
    fixture.write(UNIT_DIR + "hints/2.md", "zanzibarquux\n");
    String index = SearchIndex.build(List.of(new SearchDocument("x.html", "X", "", List.of(), "zanzibarquux"))).toScript();
    List<Violation> found = refused(plan -> {
      Map<String, byte[]> files = new TreeMap<>(plan.files());
      files.put("assets/search-index.js", index.getBytes(StandardCharsets.UTF_8));
      return new SiteWriter.Plan(files, plan.manifest());
    });
    assertThat(shown(found)).containsExactly("SPOILER_INDEX_TERM assets/search-index.js");
  }

  @Test
  void aReferenceOnlyLineIsASecretOfTheBuild() throws Exception {
    fixture.write("modules/m/src/main/java/fixture/pkg/X.java", "package fixture.pkg;\npublic final class X {\n}\n");
    fixture.write("reference-solutions/m/src/main/java/fixture/pkg/X.java", "package fixture.pkg;\npublic final class X {\n  int answer = computeTheReferenceAnswerSomehow();\n}\n");
    List<Violation> found = refused(editing("index.html", s -> s + "<pre>int answer = computeTheReferenceAnswerSomehow();</pre>\n"));
    assertThat(shown(found)).containsExactly("SPOILER_IN_OUTPUT index.html");
    assertThat(found.get(0).message()).contains("reference-solutions/m/src/main/java/fixture/pkg/X.java:3");
  }

  @Test
  void anAssessmentAnswerKeyIsASecretOfTheBuild() throws Exception {
    fixture.write("reference-solutions/m/assessments/U-1.md", "The key explains why the range is half-open at the upper end.\n");
    List<Violation> found = refused(editing("index.html", s -> s + "<p>the key explains why the range is half-open at the upper end</p>\n"));
    assertThat(shown(found)).containsExactly("SPOILER_IN_OUTPUT index.html");
    assertThat(found.get(0).message()).contains("reference-solutions/m/assessments/U-1.md:1");
  }

  @Test
  void aSecretInAnUntrackedHintFileOfTheWorkingTreeIsASecretToo() throws Exception {
    fixture.untracked(UNIT_DIR + "hints/9.md", "an untracked hint line that must never be published\n");
    Path site = tmp.resolve("tree-site");
    BuildReport report = SiteBuilder.build(fixture.root, site, BuildFixture.COMMANDS, new BuildOptions(true), seams(editing("index.html", s -> s + "<p>An untracked hint line that must never be published</p>\n")));
    assertThat(shown(report.violations())).containsExactly("SPOILER_IN_OUTPUT index.html");
    assertThat(site).doesNotExist();
  }

  // ---- OutputAudit: remote resources, developer paths, host names

  @Test
  void aResourceLoadedFromElsewhereBlocksTheBuild() throws Exception {
    List<Violation> found = refused(editing("docs/planning/note.html", s -> s.replace("</body>", "<script src=\"https://cdn.example.org/x.js\"></script></body>")));
    assertThat(shown(found)).containsExactly("OUTPUT_REMOTE_RESOURCE docs/planning/note.html");
  }

  @Test
  void theRepositoryPathInTheOutputBlocksTheBuild() throws Exception {
    String repository = fixture.root.toRealPath().toString();
    List<Violation> found = refused(editing("index.html", s -> s + "<p>" + repository + "</p>\n"));
    assertThat(shown(found)).containsExactly("OUTPUT_DEVELOPER_PATH index.html");
    assertThat(found.get(0).message()).contains("repository's absolute path");
  }

  @Test
  void theHomeDirectoryInTheOutputBlocksTheBuildWhateverHomeTheBuildIsGiven() throws Exception {
    List<Violation> found = refused(editing("index.html", s -> s + "<p>" + tmp.resolve("fakehome") + "/notes</p>\n"));
    assertThat(shown(found)).containsExactly("OUTPUT_DEVELOPER_PATH index.html");
    assertThat(found.get(0).message()).contains("home directory");
  }

  @Test
  void aNonPublicHostInAPublishedPageBlocksTheBuildAndNamesTheOutputFile() throws Exception {
    String host = String.join(".", "www", "apple", "com");
    fixture.write("docs/a.md", "# A\n\nSee the page at https://" + host + "/docs for details.\n\nA second line.\n");
    BuildReport check = fixture.check();
    BuildReport build = fixture.build(out);
    assertThat(shown(check.violations())).containsExactly("OUTPUT_NON_PUBLIC_HOST docs/a.html");
    assertThat(build.violations()).isEqualTo(check.violations());
    assertThat(check.violations().get(0).message()).contains("line ");
    assertThat(out).doesNotExist();
  }

  @Test
  void theHostScanLooksAtEveryFileWhateverItsPathLooksLike() throws Exception {
    String host = String.join(".", "cdn", "apple", "com");
    for (String name : List.of("assets/out/x.txt", "assets/dist/y.js", "assets/target/z.css", "assets/node_modules/w.txt")) {
      List<Violation> found = refused(then(addingFile(name, "const u = 'https://" + host + "/x';\n"), addManifestEntryFor(name)));
      assertThat(found).extracting(Violation::code).contains("OUTPUT_NON_PUBLIC_HOST");
      assertThat(found).filteredOn(v -> v.code().equals("OUTPUT_NON_PUBLIC_HOST")).extracting(v -> v.file().toString()).containsExactly(name);
    }
  }

  private static UnaryOperator<SiteWriter.Plan> addManifestEntryFor(String file) {
    return manifest(list -> {
      list.add(new Provenance(file, Provenance.Kind.GENERATED, List.of("README.md")));
      return list;
    });
  }

  // ---- OutputAudit: provenance

  @Test
  void aFileWithoutProvenanceBlocksTheBuild() throws Exception {
    assertThat(shown(refused(addingFile("docs/stray.html", "<p>stray</p>\n")))).containsExactly("OUTPUT_WITHOUT_PROVENANCE docs/stray.html");
  }

  @Test
  void anEntryWithoutAFileBlocksTheBuild() throws Exception {
    assertThat(shown(refused(removingFile("sitemap.html")))).containsExactly("PROVENANCE_WITHOUT_OUTPUT sitemap.html");
  }

  @Test
  void aSourceThatIsNotPublishedBlocksTheBuild() throws Exception {
    List<Violation> found =
        refused(
            manifest(
                list -> {
                  int at = list.indexOf(list.stream().filter(p -> p.outputPath().equals("index.html")).findFirst().orElseThrow());
                  Provenance page = list.get(at);
                  List<String> sources = new ArrayList<>(page.sources());
                  sources.add(UNIT_DIR + "hints/1.md");
                  list.set(at, new Provenance(page.outputPath(), page.kind(), sources));
                  return list;
                }));
    assertThat(shown(found)).containsExactly("OUTPUT_SOURCE_NOT_PUBLISHABLE index.html");
    assertThat(found.get(0).message()).contains(UNIT_DIR + "hints/1.md");
  }

  @Test
  void aDuplicateEntryBlocksTheBuild() throws Exception {
    List<Violation> found = refused(manifest(list -> {
      list.add(list.stream().filter(p -> p.outputPath().equals("index.html")).findFirst().orElseThrow());
      return list;
    }));
    assertThat(shown(found)).containsExactly("DUPLICATE_PROVENANCE index.html");
  }

  // ---- every audit is asked, and all their findings are reported together

  @Test
  void theFindingsOfEveryAuditAreReportedTogetherInOneSortedList() throws Exception {
    UnaryOperator<SiteWriter.Plan> everything =
        then(
            editing("docs/planning/note.html", s -> s.replace("</body>", "<p>" + HINT + "</p><img src=\"https://x.example.org/p.png\"></body>")),
            addingFile("docs/stray.html", "<p>stray</p>\n"));
    List<Violation> found = refused(everything);
    assertThat(shown(found)).containsExactly("OUTPUT_REMOTE_RESOURCE docs/planning/note.html", "SPOILER_IN_OUTPUT docs/planning/note.html", "OUTPUT_WITHOUT_PROVENANCE docs/stray.html");
  }

  @Test
  void theAuditsAreAskedOnlyWhenTheDocumentsAndNavigationHaveNoViolationYet() throws Exception {
    fixture.write("docs/a.md", "# A\n\n[x](missing.md)\n");
    BuildReport report = SiteBuilder.check(fixture.root, BuildFixture.COMMANDS, BuildOptions.DEFAULT, seams(addingFile("docs/stray.html", "<p>stray</p>\n")));
    assertThat(report.violations()).extracting(Violation::code).containsExactly("BROKEN_LINK");
  }
}

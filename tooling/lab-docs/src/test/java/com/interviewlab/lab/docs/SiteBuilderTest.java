package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Phase 5, Task 6: the pipeline over fixture repositories that are real git repositories, so the
 * default mode (tracked files only) runs for real. The audits' own rules are tested with the audits;
 * here the question is whether the pipeline asks them, with the right inputs, and refuses to write when
 * any of them objects.
 */
class SiteBuilderTest {

  private static final String UNIT_DIR = "curriculum/010-d/010-foundation/010-a/010-s/010-u/";

  @TempDir Path tmp;
  private BuildFixture fixture;
  private Path out;

  @BeforeEach
  void setUp() throws Exception {
    fixture = BuildFixture.create(tmp.resolve("repo"));
    out = tmp.resolve("site");
  }

  private static String mac(String name) {
    return String.join("/", "", "Users", name, "work", "lab");
  }

  // ---- the three contract tests of the plan

  @Test
  void theRoadmapStyleSentenceAboutACommandThatDoesNotExistIsCaught() throws Exception {
    fixture.write("docs/curriculum/ROADMAP.md", "# Roadmap\n\nThe CLI's `next` command derives the real recommendation.\n");
    BuildReport report = SiteBuilder.check(fixture.root, Set.of("list", "verify"));
    assertThat(report.violations()).extracting(Violation::code).containsExactly("UNKNOWN_COMMAND");
    assertThat(report.violations().get(0).file()).isEqualTo(fixture.root.resolve("docs/curriculum/ROADMAP.md"));
  }

  @Test
  void aBuildWithAViolationWritesNothing() throws Exception {
    fixture.write("docs/a.md", "# A\n\n[x](missing.md)\n");
    BuildReport report = SiteBuilder.build(fixture.root, out, Set.of());
    assertThat(report.violations()).extracting(Violation::code).contains("BROKEN_LINK");
    assertThat(report.out()).isNull();
    assertThat(out).doesNotExist();
    assertThat(TestTrees.names(tmp)).containsExactly("repo");
  }

  @Test
  void aProgressFileAnywhereChangesNothingInTheOutput() throws Exception {
    for (BuildOptions options : List.of(BuildOptions.DEFAULT, new BuildOptions(true))) {
      Path a = tmp.resolve("a-" + options.workingTree());
      Path b = tmp.resolve("b-" + options.workingTree());
      SiteBuilder.build(fixture.root, a, BuildFixture.COMMANDS, options);
      Files.createDirectories(fixture.root.resolve(".lab"));
      Files.writeString(fixture.root.resolve(".lab/progress.json"), "{\"schemaVersion\":2,\"units\":{\"U-1\":{\"hintLevel\":5}}}");
      Files.createDirectories(fixture.root.resolve(".lab/logs"));
      Files.writeString(fixture.root.resolve(".lab/logs/run.log"), "SENTINEL-LOG");
      SiteBuilder.build(fixture.root, b, BuildFixture.COMMANDS, options);
      assertThat(TestTrees.describe(b)).as("working tree " + options.workingTree()).isEqualTo(TestTrees.describe(a));
      Files.delete(fixture.root.resolve(".lab/progress.json"));
      Files.delete(fixture.root.resolve(".lab/logs/run.log"));
    }
  }

  // ---- what the report says

  @Test
  void aCleanBuildWritesTheSiteAndReportsItsCountsAndWhereItIs() throws Exception {
    BuildReport report = fixture.build(out);
    assertThat(report.violations()).isEmpty();
    assertThat(report.warnings()).isEmpty();
    Site site = Assembling.assemble(fixture.repo);
    assertThat(report.pages()).isEqualTo(site.pages().size()).isGreaterThan(5);
    assertThat(report.units()).isEqualTo(2);
    assertThat(report.out()).isEqualTo(out.toRealPath());
    assertThat(out.resolve("index.html")).isRegularFile();
    assertThat(out.resolve(OutputDirectory.MARKER)).isRegularFile();
    assertThat(BuildFixture.files(out)).contains("index.html", "sitemap.html", "provenance.json", "assets/style.css", "assets/search.js", "assets/search-index.js");
  }

  @Test
  void aCheckWritesNothingAndHasNoOutput() throws Exception {
    BuildReport report = fixture.check();
    assertThat(report.violations()).isEmpty();
    assertThat(report.out()).isNull();
    assertThat(report.pages()).isGreaterThan(5);
    assertThat(report.units()).isEqualTo(2);
    assertThat(TestTrees.names(tmp)).containsExactly("repo");
    assertThat(TestTrees.names(fixture.root)).doesNotContain(".lab");
  }

  @Test
  void checkAndBuildReportTheSameViolationsAndWarnings() throws Exception {
    fixture.write("docs/a.md", "# A\n\n[x](missing.md)\n\n`modules/m/Nope.java`\n");
    fixture.untracked("docs/note.md", "# Note\n");
    BuildReport check = fixture.check();
    BuildReport build = fixture.build(out);
    assertThat(check.violations()).hasSizeGreaterThanOrEqualTo(2).isEqualTo(build.violations());
    assertThat(check.warnings()).isNotEmpty().isEqualTo(build.warnings());
    assertThat(check.pages()).isEqualTo(build.pages());
    assertThat(check.units()).isEqualTo(build.units());
    BuildReport clean = SiteBuilder.check(fixture.root, BuildFixture.COMMANDS);
    assertThat(clean.violations()).isEqualTo(check.violations());
  }

  @Test
  void theViolationListIsSortedByFileThenCodeThenMessageWhateverTheOrderTheChecksFoundThem() throws Exception {
    fixture.write("docs/z.md", "# Z\n\n[x](missing.md)\n");
    fixture.write("docs/a.md", "# A\n\n`lab zap` and `modules/m/Nope.java` and [y](gone.md)\n");
    fixture.write("README.md", "# Fixture\n\n" + mac("alice") + "\n");
    BuildReport report = fixture.check();
    List<String> shown = report.violations().stream().map(v -> fixture.root.relativize(v.file()) + " " + v.code()).toList();
    assertThat(shown).containsExactly("README.md DEVELOPER_PATH", "docs/a.md BROKEN_LINK", "docs/a.md MISSING_REPO_PATH", "docs/a.md UNKNOWN_COMMAND", "docs/z.md BROKEN_LINK");
    assertThat(fixture.check().violations()).isEqualTo(report.violations());
  }

  @Test
  void aRepositoryFileAndAnOutputFileAreOrderedByThePathTheReaderSeesNotByTheAbsoluteOne() throws Exception {
    // a violation's file is a repository file (absolute) or a file of the site (relative): both are
    // ordered as the paths shown, so the order cannot depend on where the checkout is
    List<Violation> found = new ArrayList<>(List.of(
        new Violation("B_CODE", fixture.root.resolve("docs/z.md"), "m"),
        new Violation("A_CODE", Path.of("assets/a.js"), "m"),
        new Violation("A_CODE", fixture.root.resolve("README.md"), "z-message"),
        new Violation("A_CODE", fixture.root.resolve("README.md"), "a-message")));
    found.sort(SiteBuilder.order(fixture.root));
    assertThat(found).extracting(v -> v.file().isAbsolute() ? fixture.root.relativize(v.file()).toString() : v.file().toString()).containsExactly("README.md", "README.md", "assets/a.js", "docs/z.md");
    assertThat(found).extracting(Violation::message).containsExactly("a-message", "z-message", "m", "m");
  }

  @Test
  void theViolationOrderDoesNotDependOnWhereTheCheckoutIs() throws Exception {
    fixture.write("docs/z.md", "# Z\n\n[x](missing.md)\n");
    fixture.write("docs/a.md", "# A\n\n`lab zap` and [y](gone.md)\n");
    Path copy = tmp.resolve("elsewhere/deeper/repo-copy");
    SiteBuilderOutputTest.copyRepository(fixture.root, copy);
    GitRepos.init(copy);
    GitRepos.addAll(copy);
    List<String> here = SiteBuilder.check(fixture.root, BuildFixture.COMMANDS).violations().stream().map(v -> fixture.root.relativize(v.file()) + " " + v.code() + " " + v.message()).toList();
    List<String> there = SiteBuilder.check(copy, BuildFixture.COMMANDS).violations().stream().map(v -> copy.relativize(v.file()) + " " + v.code() + " " + v.message()).toList();
    assertThat(here).hasSize(3).isEqualTo(there);
  }

  // ---- DocChecks is wired with the pages, the tracked files and the commands

  @Test
  void everyDocumentationCheckRunsOverEveryPublishedPage() throws Exception {
    fixture.write("docs/a.md", "# A\n\n# Second title\n\nSee `modules/m/Nope.java` and `lab zap`, and " + mac("alice") + ".\n");
    fixture.write("docs/planning/p.md", "# P\n\nOnly the developer path is checked in a record: " + mac("bob") + ".\n");
    fixture.write(UNIT_DIR + "README.md", "# Unit U-1\n\n```bash\n./mvnw -P learner-verify -pl modules/m -am verify\n```\n");
    BuildReport report = fixture.check();
    assertThat(report.violations()).extracting(Violation::code).contains("MULTIPLE_TITLES", "MISSING_REPO_PATH", "UNKNOWN_COMMAND", "DEVELOPER_PATH", "OBSOLETE_LEARNER_COMMAND");
    assertThat(report.violations()).filteredOn(v -> v.code().equals("DEVELOPER_PATH")).extracting(v -> fixture.root.relativize(v.file()).toString()).containsExactly("docs/a.md", "docs/planning/p.md");
    assertThat(report.violations()).filteredOn(v -> v.file().endsWith("docs/planning/p.md")).extracting(Violation::code).containsExactly("DEVELOPER_PATH");
  }

  @Test
  void theCommandsTheCallerSuppliesAreTheOnesThatAreAllowedAndExistenceMeansTracked() throws Exception {
    fixture.write("modules/m/A.java", "class A {}");
    fixture.write("docs/a.md", "# A\n\n`lab verify` `lab docs` `modules/m/A.java` `lab frobnicate` `modules/m/Untracked.java`\n");
    fixture.untracked("modules/m/Untracked.java", "class U {}");
    assertThat(fixture.check().violations()).extracting(Violation::code).containsExactly("MISSING_REPO_PATH", "UNKNOWN_COMMAND");
    assertThat(SiteBuilder.check(fixture.root, Set.of("verify", "docs", "frobnicate")).violations()).extracting(Violation::code).containsExactly("MISSING_REPO_PATH");
  }

  @Test
  void theDeveloperPathCheckAlsoCoversWhatTheSiteWouldPublishFromARecord() throws Exception {
    fixture.write("docs/reviews/r.md", "# R\n\n" + mac("carol") + "\n");
    BuildReport report = SiteBuilder.build(fixture.root, out, BuildFixture.COMMANDS);
    assertThat(report.violations()).extracting(Violation::code).containsExactly("DEVELOPER_PATH");
    assertThat(out).doesNotExist();
  }

  @Test
  void aFileNameThatCannotBeAPageAddressIsReportedBySelectionWithTheFileItself() throws Exception {
    fixture.write("docs/has space.md", "# Spaces\n");
    BuildReport report = fixture.check();
    assertThat(report.violations()).extracting(Violation::code).containsExactly("UNSAFE_PAGE_PATH");
    assertThat(report.violations().get(0).file()).isEqualTo(fixture.root.resolve("docs/has space.md"));
    assertThat(fixture.build(out).violations()).isEqualTo(report.violations());
    assertThat(out).doesNotExist();
  }

  // ---- units that do not load

  @Test
  void anUnloadableTrackedUnitIsReportedAndEveryOtherProblemIsListedToo() throws Exception {
    fixture.write("curriculum/010-d/010-foundation/010-a/010-s/030-broken/unit.yaml", "schemaVersion: 1\nid: [unclosed\n");
    fixture.write("docs/a.md", "# A\n\n[x](missing.md)\n");
    BuildReport report = fixture.check();
    assertThat(report.violations()).extracting(Violation::code).contains("INVALID_META", "BROKEN_LINK");
    assertThat(report.violations()).filteredOn(v -> v.code().equals("INVALID_META")).singleElement().satisfies(v -> assertThat(v.file()).isEqualTo(fixture.root.resolve("curriculum/010-d/010-foundation/010-a/010-s/030-broken/unit.yaml")));
    assertThat(report.units()).isEqualTo(2);
    assertThat(fixture.build(out).violations()).isEqualTo(report.violations());
    assertThat(out).doesNotExist();
  }

  @Test
  void anUntrackedUnloadableUnitFileIsOnlyAWarning() throws Exception {
    fixture.untracked("curriculum/010-d/010-foundation/010-a/010-s/030-wip/unit.yaml", "schemaVersion: 1\nid: [unclosed\n");
    BuildReport report = fixture.check();
    assertThat(report.violations()).isEmpty();
    assertThat(report.warnings()).singleElement().satisfies(w -> assertThat(w).contains("030-wip/unit.yaml").contains("not tracked"));
    assertThat(SiteBuilder.check(fixture.root, BuildFixture.COMMANDS, new BuildOptions(true)).violations()).extracting(Violation::code).containsExactly("INVALID_META");
  }

  // ---- tracked files only, and the working tree on request

  @Test
  void anUntrackedNoteIsNeverBuiltAndIsWarnedAbout() throws Exception {
    fixture.untracked("docs/notes.md", "# Notes\n\nSENTINEL-NOTE zanzibarnote\n");
    BuildReport report = fixture.build(out);
    assertThat(report.violations()).isEmpty();
    assertThat(report.warnings()).singleElement().satisfies(w -> assertThat(w).contains("docs/notes.md").contains("not tracked"));
    for (String file : BuildFixture.files(out)) {
      assertThat(BuildFixture.read(out.resolve(file))).as(file).doesNotContain("SENTINEL-NOTE").doesNotContain("zanzibarnote");
    }
    assertThat(SiteBuilder.index(fixture.root).terms()).doesNotContain("zanzibarnote");
  }

  @Test
  void theWorkingTreeOptionPublishesItAndSaysSo() throws Exception {
    fixture.untracked("docs/notes.md", "# Notes\n\nSENTINEL-NOTE zanzibarnote\n");
    BuildReport report = SiteBuilder.build(fixture.root, out, BuildFixture.COMMANDS, new BuildOptions(true));
    assertThat(report.violations()).isEmpty();
    assertThat(report.warnings()).singleElement().satisfies(w -> assertThat(w).contains("working tree").contains("--working-tree").contains("not only"));
    assertThat(BuildFixture.read(out.resolve("docs/notes.html"))).contains("SENTINEL-NOTE");
    assertThat(SiteBuilder.index(fixture.root, new BuildOptions(true)).terms()).contains("zanzibarnote");
    assertThat(SiteBuilder.check(fixture.root, BuildFixture.COMMANDS, new BuildOptions(true)).warnings()).hasSize(1);
  }

  @Test
  void aDefaultBuildSaysNothingAboutTheWorkingTree() throws Exception {
    assertThat(fixture.check().warnings()).isEmpty();
  }

  @Test
  void aUnitWhoseUnitYamlIsUntrackedIsLeftOutWithAWarning() throws Exception {
    fixture.repo.unit("U-3", "010-d/010-foundation/010-a/010-s/030-u", "hints/");
    GitRepos.add(fixture.root, "curriculum/010-d/010-foundation/010-a/010-s/030-u/README.md");
    BuildReport report = fixture.check();
    assertThat(report.violations()).isEmpty();
    assertThat(report.units()).isEqualTo(2);
    assertThat(report.warnings()).anySatisfy(w -> assertThat(w).contains("U-3").contains("not tracked"));
  }

  @Test
  void aHintsDirectoryOfAUnitThatIsLeftOutIsStillNeverPublished() throws Exception {
    // the unit declares `tips/` as its hints; its unit.yaml is not tracked, so the unit is left out,
    // but the declared name still keeps the tracked hint file off the site
    fixture.repo.unit("U-3", "010-d/010-foundation/010-a/010-s/030-u", "tips/");
    fixture.repo.write("curriculum/010-d/010-foundation/010-a/010-s/030-u/tips/1.md", "# Tip\n\nSENTINEL-TIP zanzibartip\n");
    GitRepos.add(fixture.root, "curriculum/010-d/010-foundation/010-a/010-s/030-u/tips/1.md", "curriculum/010-d/010-foundation/010-a/010-s/030-u/README.md");
    BuildReport report = fixture.build(out);
    assertThat(report.violations()).isEmpty();
    for (String file : BuildFixture.files(out)) {
      assertThat(BuildFixture.read(out.resolve(file))).as(file).doesNotContain("SENTINEL-TIP").doesNotContain("zanzibartip");
    }
    assertThat(SiteBuilder.index(fixture.root).terms()).doesNotContain("zanzibartip");
  }

  @Test
  void anImageInTheHintsDirectoryOfAUnitThatIsLeftOutIsNotCopiedAndTheLinkToItIsAProblem() throws Exception {
    // the same rule as for the hint files, applied to the pages' images: the unit.yaml is not tracked,
    // so the unit is left out, but the hints directory it declares is still off limits to every page
    String unit = "curriculum/010-d/010-foundation/010-a/010-s/030-u/";
    fixture.repo.unit("U-3", "010-d/010-foundation/010-a/010-s/030-u", "tips/");
    fixture.repo.write(unit + "tips/pic.png", "PNG-OF-A-TIP");
    GitRepos.add(fixture.root, unit + "README.md", unit + "tips/pic.png");
    fixture.write("docs/a.md", "# A\n\n![a tip](../" + unit + "tips/pic.png)\n");
    BuildReport report = fixture.check();
    assertThat(report.violations()).extracting(Violation::code).containsExactly("ASSET_EXCLUDED");
    assertThat(report.violations().get(0).file()).isEqualTo(fixture.root.resolve("docs/a.md"));
    assertThat(fixture.build(out).violations()).isEqualTo(report.violations());
    assertThat(out).doesNotExist();
  }

  @Test
  void gitInAPlainDirectoryExplainsTheWorkingTreeOptionAndTheWorkingTreeWorks() throws Exception {
    Path plain = tmp.resolve("plain");
    RepoFixture.create(plain);
    assertThatThrownBy(() -> SiteBuilder.check(plain, BuildFixture.COMMANDS)).isInstanceOf(IOException.class).hasMessageContaining("--working-tree");
    assertThatThrownBy(() -> SiteBuilder.build(plain, out, BuildFixture.COMMANDS)).isInstanceOf(IOException.class).hasMessageContaining("--working-tree");
    assertThat(out).doesNotExist();
    assertThat(SiteBuilder.check(plain, BuildFixture.COMMANDS, new BuildOptions(true)).violations()).isEmpty();
  }

  // ---- the output location is decided first

  @Test
  void anUnsafeOutputIsRefusedAndNothingIsTouchedEvenWhenThereAreViolations() throws Exception {
    fixture.write("docs/a.md", "# A\n\n[x](missing.md)\n");
    List<String> before = TestTrees.describe(fixture.root).stream().filter(l -> !l.startsWith(".git")).toList();
    for (Path unsafe : List.of(fixture.root, fixture.root.resolve("docs"), fixture.root.resolve("curriculum"), fixture.root.resolve(".lab"), fixture.root.resolve(".git"))) {
      assertThatThrownBy(() -> SiteBuilder.build(fixture.root, unsafe, BuildFixture.COMMANDS)).as(unsafe.toString()).isInstanceOf(UnsafeOutputException.class);
    }
    assertThat(TestTrees.describe(fixture.root).stream().filter(l -> !l.startsWith(".git")).toList()).isEqualTo(before);
  }

  @Test
  void theOutputIsJudgedBeforeAnythingIsReadSoAnUnsafeOneIsReportedEvenWhereGitCannotBeAsked() throws Exception {
    Path plain = tmp.resolve("plain");
    RepoFixture.create(plain);
    assertThatThrownBy(() -> SiteBuilder.build(plain, plain, BuildFixture.COMMANDS)).isInstanceOf(UnsafeOutputException.class);
    assertThatThrownBy(() -> SiteBuilder.build(plain, plain.resolve("docs"), BuildFixture.COMMANDS)).isInstanceOf(UnsafeOutputException.class);
    assertThat(TestTrees.names(plain)).containsExactly("README.md");
  }

  @Test
  void theDefaultPortalHomeIsAllowedAndTheProgressFileIsUntouched() throws Exception {
    Path progress = fixture.root.resolve(".lab/progress.json");
    Files.createDirectories(progress.getParent());
    Files.writeString(progress, "{\"schemaVersion\":2}");
    String before = Files.readString(progress);
    BuildReport report = SiteBuilder.build(fixture.root, fixture.root.resolve(".lab/portal"), BuildFixture.COMMANDS);
    assertThat(report.violations()).isEmpty();
    assertThat(fixture.root.resolve(".lab/portal/index.html")).isRegularFile();
    assertThat(Files.readString(progress)).isEqualTo(before);
  }

  // ---- no spoilers, whatever form the hint takes

  @Test
  void theRealPipelineOutputHasNoSecretInAnyForm() throws Exception {
    String hintLine = "if (a < b && \"x\u00e9\") { return 'q'; } hintOnlyHelper(zanzibarquux)";
    fixture.write(UNIT_DIR + "hints/1.md", hintLine + "\n");
    fixture.write(UNIT_DIR + "hints/2.md", "Second hint: use the camelCase helperOnlyInHints method\n");
    fixture.write("docs/a.md", "# A\n\nSee [the hints](../" + UNIT_DIR + "hints/1.md).\n");
    BuildReport check = fixture.check();
    BuildReport build = fixture.build(out);
    assertThat(check.violations()).isEmpty();
    assertThat(build.violations()).isEmpty();
    TrackedFiles tracked = TrackedFiles.ofGit(fixture.root);
    assertThat(SpoilerAudit.auditDirectory(out, fixture.root, tracked, fixture.repo.load().units())).isEmpty();
    for (String file : BuildFixture.files(out)) {
      String text = BuildFixture.read(out.resolve(file));
      assertThat(text).as(file).doesNotContain("zanzibarquux").doesNotContain("hintOnlyHelper").doesNotContain("helperOnlyInHints").doesNotContain("hintonlyhelper");
    }
    assertThat(SiteBuilder.index(fixture.root).terms()).doesNotContain("zanzibarquux", "hintonlyhelper", "helperonlyinhints");
  }

  @Test
  void theOutputContainsNeitherTheRepositoryPathNorTheHomeDirectory() throws Exception {
    fixture.build(out);
    String home = System.getProperty("user.home");
    for (String file : BuildFixture.files(out)) {
      String text = BuildFixture.read(out.resolve(file));
      assertThat(text).as(file).doesNotContain(fixture.root.toString()).doesNotContain(fixture.root.toRealPath().toString());
      if (home != null && home.length() > 4) {
        assertThat(text).as(file).doesNotContain(home);
      }
    }
  }

  // ---- the generated site is what the index and the writer say

  @Test
  void theSearchFilesAreTheClientScriptAndTheIndexOfThePublishedPages() throws Exception {
    fixture.write(UNIT_DIR + "README.md", "# Unit U-1\n\nImplement sumRange over a half-open range.\n");
    fixture.build(out);
    assertThat(Files.readAllBytes(out.resolve("assets/search.js"))).isEqualTo(SearchIndex.clientScript());
    assertThat(BuildFixture.read(out.resolve("assets/search-index.js"))).isEqualTo(SiteBuilder.index(fixture.root).toScript());
    assertThat(BuildFixture.read(out.resolve("assets/search-index.js"))).contains("sumrange");
    assertThat(BuildFixture.read(out.resolve("index.html"))).contains("assets/search.js").contains("data-index=\"assets/search-index.js\"");
  }

  @Test
  void theIndexListsOnlyRealPagesInNavigationOrder() throws Exception {
    List<SearchDocument> documents = SearchDocuments.of(Assembling.assemble(fixture.repo));
    String script = SiteBuilder.index(fixture.root).toScript();
    assertThat(script).isEqualTo(SearchIndex.build(documents).toScript());
    assertThat(script).doesNotContain("sitemap.html");
  }

  @Test
  void anOversizedIndexIsAWarningAndNotAnError() throws Exception {
    SiteBuilder.Seams small = new SiteBuilder.Seams(NioFileOps.INSTANCE, plan -> plan, 10, Path.of(System.getProperty("user.home")));
    BuildReport report = SiteBuilder.build(fixture.root, out, BuildFixture.COMMANDS, BuildOptions.DEFAULT, small);
    assertThat(report.violations()).isEmpty();
    assertThat(report.warnings()).singleElement().satisfies(w -> assertThat(w).contains("search index").contains("sharding"));
    assertThat(out.resolve("index.html")).isRegularFile();
    assertThat(SiteBuilder.check(fixture.root, BuildFixture.COMMANDS, BuildOptions.DEFAULT, small).warnings()).hasSize(1);
    assertThat(fixture.check().warnings()).isEmpty();
  }

  // ---- the unit pages, in the order `lab list` prints

  @Test
  void theUnitPagesAreTheUnitDocsInCurriculumOrderWhateverTheIds() throws Exception {
    BuildFixture other = BuildFixture.create(tmp.resolve("ordered"));
    other.unit("ZZZ-9", "020-x/010-foundation/010-a/010-s/010-first", "hints/");
    other.unit("AAA-1", "020-x/010-foundation/010-a/010-s/020-second", "hints/");
    List<String> expected = other.repo.load().units().stream().map(u -> other.root.relativize(u.unitDir().resolve(u.metadata().docs())).toString().replace('\\', '/')).toList();
    assertThat(expected).hasSize(4);
    assertThat(SiteBuilder.unitPagePaths(other.root, BuildOptions.DEFAULT)).isEqualTo(expected);
    assertThat(SiteBuilder.unitPagePaths(other.root, BuildOptions.DEFAULT)).startsWith(UNIT_DIR + "README.md", "curriculum/010-d/010-foundation/010-a/010-s/020-u/README.md");
  }

  @Test
  void aUnitOutsideTheNumberedLayoutComesLastEvenThoughItsPathSortsFirst() throws Exception {
    UnitYaml.of("U-ODD").into(fixture.repo, "-odd");
    GitRepos.addAll(fixture.root);
    assertThat(SiteBuilder.unitPagePaths(fixture.root, BuildOptions.DEFAULT)).containsExactly(UNIT_DIR + "README.md", "curriculum/010-d/010-foundation/010-a/010-s/020-u/README.md", "curriculum/-odd/README.md");
  }

  @Test
  void aUnitThatIsLeftOutHasNoUnitPage() throws Exception {
    fixture.repo.unit("U-3", "010-d/010-foundation/010-a/010-s/030-u", "hints/");
    GitRepos.add(fixture.root, "curriculum/010-d/010-foundation/010-a/010-s/030-u/README.md");
    assertThat(SiteBuilder.unitPagePaths(fixture.root, BuildOptions.DEFAULT)).hasSize(2).doesNotContain("curriculum/010-d/010-foundation/010-a/010-s/030-u/README.md");
    assertThat(SiteBuilder.unitPagePaths(fixture.root, new BuildOptions(true))).hasSize(3).contains("curriculum/010-d/010-foundation/010-a/010-s/030-u/README.md");
  }

  // ---- inspect: the planned site and every audit of it, whatever else is wrong

  @Test
  void inspectGivesTheSiteThePlanAndTheAuditsFindingsOfACleanRepository() throws Exception {
    SiteBuilder.Inspection inspection = SiteBuilder.inspect(fixture.root, BuildOptions.DEFAULT);
    assertThat(inspection.audit()).isEmpty();
    assertThat(inspection.site().pages()).hasSize(fixture.check().pages());
    assertThat(inspection.plan().files()).containsKeys("index.html", "provenance.json", "assets/search-index.js");
  }

  @Test
  void inspectAuditsThePlanEvenWhenTheDocumentsHaveViolations() throws Exception {
    fixture.write("docs/a.md", "# A\n\n[x](missing.md)\n");
    fixture.write(UNIT_DIR + "hints/1.md", "an inspected hint line that must stay out\n");
    SiteBuilder.Inspection inspection = SiteBuilder.inspect(fixture.root, BuildOptions.DEFAULT);
    assertThat(inspection.site().violations()).extracting(Violation::code).contains("BROKEN_LINK");
    assertThat(inspection.audit()).isEmpty();
    assertThat(inspection.plan().files()).containsKey("docs/a.html");
    assertThat(fixture.check().violations()).isNotEmpty();
  }

  // ---- search

  @Test
  void searchFindsAUnitByAPartOfAMethodNameAndNeverReturnsTheTextOfAHint() throws Exception {
    fixture.write(UNIT_DIR + "README.md", "# Unit U-1\n\nImplement sumRange over a half-open range.\n");
    fixture.write(UNIT_DIR + "hints/1.md", "# zanzibarquux\n\nhintOnlyHelper is the trick.\n");
    List<SiteBuilder.SearchResult> found = SiteBuilder.search(fixture.root, BuildOptions.DEFAULT, "sumRange", 10);
    assertThat(found).hasSize(1);
    SiteBuilder.SearchResult hit = found.get(0);
    assertThat(hit.title()).isEqualTo("Unit U-1");
    assertThat(hit.path()).isEqualTo(UNIT_DIR + "README.md");
    assertThat(hit.breadcrumb()).isEqualTo("Home > Curriculum > D > Foundation > A > S");
    assertThat(hit.score()).isPositive();
    assertThat(SiteBuilder.search(fixture.root, BuildOptions.DEFAULT, "range", 10)).extracting(SiteBuilder.SearchResult::path).contains(UNIT_DIR + "README.md");
    assertThat(SiteBuilder.search(fixture.root, BuildOptions.DEFAULT, "zanzibarquux", 10)).isEmpty();
    assertThat(SiteBuilder.search(fixture.root, BuildOptions.DEFAULT, "hintOnlyHelper", 10)).isEmpty();
  }

  @Test
  void searchHonoursTheLimitAndRanksATitleMatchFirst() throws Exception {
    for (int i = 0; i < 30; i++) {
      fixture.write("docs/p" + String.format("%02d", i) + ".md", "# Page " + i + "\n\ncommonword appears here.\n");
    }
    fixture.write("docs/titled.md", "# Commonword in the title\n\nShort.\n");
    List<SiteBuilder.SearchResult> found = SiteBuilder.search(fixture.root, BuildOptions.DEFAULT, "commonword", 20);
    assertThat(found).hasSize(20);
    assertThat(found.get(0).path()).isEqualTo("docs/titled.md");
    assertThat(found).extracting(SiteBuilder.SearchResult::score).isSortedAccordingTo(java.util.Comparator.reverseOrder());
    assertThat(SiteBuilder.search(fixture.root, BuildOptions.DEFAULT, "commonword", 3)).hasSize(3);
  }

  @Test
  void searchForNothingFindsNothingAndSearchSeesWhatTheWorkingTreeOptionAdds() throws Exception {
    assertThat(SiteBuilder.search(fixture.root, BuildOptions.DEFAULT, "   ", 10)).isEmpty();
    assertThat(SiteBuilder.search(fixture.root, BuildOptions.DEFAULT, "qwertyuiop", 10)).isEmpty();
    fixture.untracked("docs/notes.md", "# Notes\n\nzanzibarnote\n");
    assertThat(SiteBuilder.search(fixture.root, BuildOptions.DEFAULT, "zanzibarnote", 10)).isEmpty();
    assertThat(SiteBuilder.search(fixture.root, new BuildOptions(true), "zanzibarnote", 10)).extracting(SiteBuilder.SearchResult::path).containsExactly("docs/notes.md");
  }

  @Test
  void aSearchStillWorksWhenTheDocumentationHasProblems() throws Exception {
    fixture.write("docs/a.md", "# Findable\n\n[x](missing.md)\n");
    assertThat(SiteBuilder.search(fixture.root, BuildOptions.DEFAULT, "findable", 10)).extracting(SiteBuilder.SearchResult::path).containsExactly("docs/a.md");
  }
}

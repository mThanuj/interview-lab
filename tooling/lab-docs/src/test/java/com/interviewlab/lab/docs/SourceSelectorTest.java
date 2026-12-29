package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SourceSelectorTest {

  private static final String UNIT = "010-d/010-foundation/010-t/010-s/010-u";
  private static final String UNIT_DIR = "curriculum/" + UNIT;

  @TempDir Path tmp;

  private SourceSelector.Selection select(RepoFixture repo) throws IOException {
    return SourceSelector.select(repo.root(), repo.tracked(), repo.load().units());
  }

  private RepoFixture repo() throws IOException {
    return RepoFixture.create(tmp.resolve("r"));
  }

  @Test
  void theRootsArePublished() throws Exception {
    RepoFixture repo = repo().write("CONTRIBUTING.md", "# C\n").write("docs/a/b.md", "# B\n").unit("U-1", UNIT, "hints/");
    assertThat(select(repo).pages())
        .containsExactly("CONTRIBUTING.md", "README.md", UNIT_DIR + "/README.md", UNIT_DIR + "/assessment.md", "docs/a/b.md");
  }

  @Test
  void markdownOutsideTheRootsIsNeitherAPageNorReported() throws Exception {
    RepoFixture repo = repo().write("modules/x/README.md", "x").write("reference-solutions/x/README.md", "x").write("tooling/README.md", "x").write(".github/x.md", "x");
    SourceSelector.Selection s = select(repo);
    assertThat(s.pages()).containsExactly("README.md");
    assertThat(s.excluded()).isEmpty();
  }

  @Test
  void aDeclaredHintsDirectoryIsNeverAPageWhateverItIsCalled() throws Exception {
    RepoFixture repo = repo().unit("U-1", UNIT, "help/").write(UNIT_DIR + "/help/1.md", "SENTINEL-HINT-TEXT");
    SourceSelector.Selection s = select(repo);
    assertThat(s.pages()).noneMatch(p -> p.contains("/help/"));
    assertThat(s.excluded()).containsEntry(UNIT_DIR + "/help/1.md", "hint");
  }

  @Test
  void aConventionalHintsDirectoryIsExcludedEvenWhenNoUnitDeclaresIt() throws Exception {
    RepoFixture repo = repo().write("curriculum/x/hints/1.md", "h").write("curriculum/x/hints/sub/2.md", "h");
    SourceSelector.Selection s = select(repo);
    assertThat(s.excluded()).containsEntry("curriculum/x/hints/1.md", "hint").containsEntry("curriculum/x/hints/sub/2.md", "hint");
    assertThat(s.pages()).containsExactly("README.md");
  }

  @Test
  void templatesAreNotPages() throws Exception {
    RepoFixture repo = repo().write("curriculum/_templates/unit/README.md", "# T\n");
    SourceSelector.Selection s = select(repo);
    assertThat(s.excluded()).containsEntry("curriculum/_templates/unit/README.md", "template");
    assertThat(s.pages()).containsExactly("README.md");
  }

  @Test
  void generatedAndHiddenDirectoriesAreNotPages() throws Exception {
    RepoFixture repo = repo().write("docs/target/x.md", "x").write("docs/.lab/y.md", "y").write("docs/node_modules/z.md", "z").write("docs/.git/w.md", "w");
    assertThat(select(repo).pages()).containsExactly("README.md");
  }

  @Test
  void twoPagesWhoseUrlsDifferOnlyByCaseAreAViolation() throws Exception {
    RepoFixture repo = repo().write("docs/A.md", "# A\n").write("docs/a.md", "# a\n");
    assertThat(select(repo).violations())
        .singleElement()
        .satisfies(v -> {
          assertThat(v.code()).isEqualTo("DUPLICATE_PAGE_URL");
          assertThat(v.message()).contains("docs/A.md").contains("docs/a.md");
        });
  }

  @Test
  void aPathThatCannotBeAUrlIsAViolationAndNotAPage() throws Exception {
    RepoFixture repo = repo().write("docs/a b.md", "# A\n");
    SourceSelector.Selection s = select(repo);
    assertThat(s.violations()).extracting(Violation::code).containsExactly("UNSAFE_PAGE_PATH");
    assertThat(s.pages()).doesNotContain("docs/a b.md");
  }

  @Test
  void symbolicLinksAreNotFollowedAndAreReported() throws Exception {
    assumeTrue(!System.getProperty("os.name", "").toLowerCase().contains("win"), "needs symbolic links");
    RepoFixture repo = repo().write("docs/real.md", "# R\n");
    Path outside = Files.createDirectories(tmp.resolve("outside"));
    Files.writeString(outside.resolve("leak.md"), "# Leak\n");
    Files.createSymbolicLink(repo.root().resolve("docs/out"), outside);
    Files.writeString(repo.root().resolve("secret.txt"), "s");
    Files.createSymbolicLink(repo.root().resolve("docs/p.md"), repo.root().resolve("secret.txt"));
    SourceSelector.Selection s = SourceSelector.select(repo.root(), TrackedFiles.ofWorkingTree(repo.root()), repo.load().units());
    assertThat(s.pages()).contains("docs/real.md").doesNotContain("docs/p.md").noneMatch(p -> p.contains("leak"));
    assertThat(s.excluded()).isEmpty();
    assertThat(s.warnings()).anyMatch(w -> w.contains("docs/p.md") && w.contains("symbolic link"));
  }

  @Test
  void pagesAreSortedAndUseForwardSlashes() throws Exception {
    RepoFixture repo = repo().write("docs/z.md", "# z\n").write("docs/b/a.md", "# a\n").write("docs/a.md", "# a\n");
    assertThat(select(repo).pages()).isSorted().noneMatch(p -> p.contains("\\"));
  }

  @Test
  void anUntrackedNoteUnderTheRootsIsNeverAPageAndIsReported() throws Exception {
    RepoFixture repo = repo().untracked("docs/my-notes.md", "# Personal\n");
    SourceSelector.Selection s = select(repo);
    assertThat(s.pages()).doesNotContain("docs/my-notes.md");
    assertThat(s.warnings()).singleElement().asString().contains("docs/my-notes.md").contains("not tracked");
  }

  @Test
  void workingTreeModePublishesTheNoteAndHasNothingToWarnAbout() throws Exception {
    RepoFixture repo = repo().untracked("docs/my-notes.md", "# Personal\n");
    SourceSelector.Selection s = SourceSelector.select(repo.root(), TrackedFiles.ofWorkingTree(repo.root()), repo.load().units());
    assertThat(s.pages()).contains("docs/my-notes.md");
    assertThat(s.warnings()).isEmpty();
  }

  @Test
  void untrackedFilesInExcludedDirectoriesAreNotWarnedAbout() throws Exception {
    RepoFixture repo = repo().untracked("curriculum/x/hints/1.md", "h").untracked("docs/target/y.md", "y");
    assertThat(select(repo).warnings()).isEmpty();
  }

  @Test
  void manyUntrackedNotesAreNamedTenAtATimeAndCounted() throws Exception {
    RepoFixture repo = repo();
    for (int i = 0; i < 13; i++) {
      repo.untracked("docs/note-%02d.md".formatted(i), "# n\n");
    }
    var warnings = select(repo).warnings();
    assertThat(warnings).hasSize(11);
    assertThat(warnings.get(10)).contains("3 more");
  }

  @Test
  void aTrackedFileThatIsMissingFromTheWorkingTreeIsSkippedWithAWarning() throws Exception {
    RepoFixture repo = repo().write("docs/gone.md", "# g\n");
    Files.delete(repo.root().resolve("docs/gone.md"));
    SourceSelector.Selection s = select(repo);
    assertThat(s.pages()).doesNotContain("docs/gone.md");
    assertThat(s.warnings()).singleElement().asString().contains("docs/gone.md").contains("missing");
  }

  @Test
  void aUnitWhoseUnitYamlIsNotTrackedIsLeftOutWithAWarning() throws Exception {
    RepoFixture repo = repo().unit("U-1", UNIT, "hints/");
    var withoutYaml = TrackedFiles.of(repo.tracked().files().stream().filter(f -> !f.endsWith("unit.yaml")).toList());
    SourceSelector.TrackedUnits units = SourceSelector.trackedUnits(repo.root(), withoutYaml, repo.load().units());
    assertThat(units.units()).isEmpty();
    assertThat(units.warnings()).singleElement().asString().contains("U-1").contains("unit.yaml").contains("not tracked");
  }

  @Test
  void aUnitWhoseUnitYamlIsTrackedIsKept() throws Exception {
    RepoFixture repo = repo().unit("U-1", UNIT, "hints/");
    SourceSelector.TrackedUnits units = SourceSelector.trackedUnits(repo.root(), repo.tracked(), repo.load().units());
    assertThat(units.units()).hasSize(1);
    assertThat(units.warnings()).isEmpty();
  }
}

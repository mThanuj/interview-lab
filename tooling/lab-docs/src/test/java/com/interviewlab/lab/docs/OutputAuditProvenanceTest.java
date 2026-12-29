package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Phase 5, Task 6 (F-023 item 1): every file of the generated site has a provenance entry, every entry
 * has a file, and every source an entry names is something {@link PublicationPolicy} publishes.
 */
class OutputAuditProvenanceTest {

  @TempDir Path tmp;
  private RepoFixture repo;
  private PublicationPolicy policy;

  @BeforeEach
  void setUp() throws IOException {
    repo = RepoFixture.create(tmp.resolve("repo"));
    repo.write("docs/a.md", "# A\n");
    repo.write("docs/img/a.png", "png");
    repo.write("curriculum/c/hints/1.md", "hint");
    repo.write("modules/m/A.java", "class A {}");
    repo.untracked("docs/notes.md", "# private\n");
    policy = new PublicationPolicy(repo.root(), repo.tracked(), List.of());
  }

  private static Provenance page(String out, String... sources) {
    return new Provenance(out, Provenance.Kind.PAGE, List.of(sources));
  }

  private static Provenance generated(String out, String... sources) {
    return new Provenance(out, Provenance.Kind.GENERATED, List.of(sources));
  }

  private static Provenance asset(String out, String source) {
    return new Provenance(out, Provenance.Kind.ASSET, List.of(source));
  }

  private static Provenance portal(String out) {
    return new Provenance(out, Provenance.Kind.PORTAL_ASSET, List.of());
  }

  private List<Violation> audit(Set<String> outputFiles, List<Provenance> manifest) {
    return OutputAudit.provenance(outputFiles, manifest, policy);
  }

  private static List<String> shown(List<Violation> violations) {
    return violations.stream().map(v -> v.code() + " " + v.file()).toList();
  }

  private static final List<Provenance> COMPLETE =
      List.of(
          page("index.html", "README.md"),
          page("docs/a.html", "docs/a.md"),
          asset("docs/img/a.png", "docs/img/a.png"),
          generated("sitemap.html", "README.md", "docs/a.md"),
          portal("assets/style.css"),
          generated("assets/search-index.js", "README.md", "docs/a.md"));

  private static final Set<String> COMPLETE_FILES =
      Set.of("index.html", "docs/a.html", "docs/img/a.png", "sitemap.html", "assets/style.css", "assets/search-index.js", "provenance.json", ".lab-portal");

  @Test
  void aSiteWhoseFilesAndManifestMatchAndWhoseSourcesArePublishedHasNoViolation() {
    assertThat(audit(COMPLETE_FILES, COMPLETE)).isEmpty();
  }

  // ---- OUTPUT_WITHOUT_PROVENANCE

  @Test
  void aFileThatNoEntryListsIsReported() {
    Set<String> files = new java.util.TreeSet<>(COMPLETE_FILES);
    files.add("docs/stray.html");
    files.add("assets/stray.js");
    List<Violation> found = audit(files, COMPLETE);
    assertThat(shown(found)).containsExactly("OUTPUT_WITHOUT_PROVENANCE assets/stray.js", "OUTPUT_WITHOUT_PROVENANCE docs/stray.html");
    assertThat(found.get(0).message()).contains("provenance").contains("assets/stray.js");
  }

  @Test
  void onlyTheMarkerAndTheManifestFileAtTheTopLevelAreExempt() {
    // exempt at the top level (both are in COMPLETE_FILES and not in COMPLETE) ...
    assertThat(audit(COMPLETE_FILES, COMPLETE)).isEmpty();
    // ... but a file with the same name anywhere else is not the marker or the manifest
    Set<String> files = new java.util.TreeSet<>(COMPLETE_FILES);
    files.add("docs/provenance.json");
    files.add("docs/.lab-portal");
    assertThat(shown(audit(files, COMPLETE))).containsExactly("OUTPUT_WITHOUT_PROVENANCE docs/.lab-portal", "OUTPUT_WITHOUT_PROVENANCE docs/provenance.json");
  }

  @Test
  void anEntryThatNamesNoSourceIsNotProvenance() {
    List<Provenance> manifest = new java.util.ArrayList<>(COMPLETE);
    manifest.set(1, page("docs/a.html"));
    List<Violation> found = audit(COMPLETE_FILES, manifest);
    assertThat(shown(found)).containsExactly("OUTPUT_WITHOUT_PROVENANCE docs/a.html");
    assertThat(found.get(0).message()).contains("names no source");
  }

  @Test
  void aPortalAssetNeedsNoSource() {
    assertThat(audit(Set.of("assets/style.css"), List.of(portal("assets/style.css")))).isEmpty();
  }

  // ---- PROVENANCE_WITHOUT_OUTPUT

  @Test
  void anEntryWhoseFileIsMissingFromTheOutputIsReported() {
    Set<String> files = new java.util.TreeSet<>(COMPLETE_FILES);
    files.remove("docs/a.html");
    files.remove("assets/style.css");
    List<Violation> found = audit(files, COMPLETE);
    assertThat(shown(found)).containsExactly("PROVENANCE_WITHOUT_OUTPUT assets/style.css", "PROVENANCE_WITHOUT_OUTPUT docs/a.html");
    assertThat(found.get(1).message()).contains("docs/a.html").contains("no such file");
  }

  @Test
  void aDuplicatedMissingEntryIsReportedOnceAsMissing() {
    List<Provenance> manifest = List.of(page("a.html", "docs/a.md"), page("a.html", "docs/a.md"));
    assertThat(shown(audit(Set.of(), manifest))).containsExactly("DUPLICATE_PROVENANCE a.html", "PROVENANCE_WITHOUT_OUTPUT a.html");
  }

  // ---- OUTPUT_SOURCE_NOT_PUBLISHABLE

  @Test
  void aSourceThatIsAHintAnUntrackedNoteOrACodeFileIsNotPublishable() {
    for (String source : List.of("curriculum/c/hints/1.md", "docs/notes.md", "modules/m/A.java", "docs/missing.md", "../outside.md", "/etc/passwd")) {
      List<Violation> found = audit(Set.of("docs/a.html"), List.of(page("docs/a.html", "docs/a.md", source)));
      assertThat(shown(found)).as(source).containsExactly("OUTPUT_SOURCE_NOT_PUBLISHABLE docs/a.html");
      assertThat(found.get(0).message()).as(source).contains("'" + source + "'").contains("docs/a.html");
    }
  }

  @Test
  void theReasonPolicyGivesIsInTheMessage() {
    List<Violation> found = audit(Set.of("docs/a.html"), List.of(page("docs/a.html", "curriculum/c/hints/1.md")));
    assertThat(found).singleElement().satisfies(v -> assertThat(v.message()).contains("EXCLUDED").contains("hint"));
  }

  @Test
  void everyBadSourceIsReportedAndGoodOnesAreNot() {
    List<Violation> found = audit(Set.of("sitemap.html"), List.of(generated("sitemap.html", "README.md", "curriculum/c/hints/1.md", "docs/a.md", "docs/notes.md")));
    assertThat(found).hasSize(2);
    assertThat(found).anySatisfy(v -> assertThat(v.message()).contains("curriculum/c/hints/1.md"));
    assertThat(found).anySatisfy(v -> assertThat(v.message()).contains("docs/notes.md"));
  }

  @Test
  void aSourceThroughASymbolicLinkIsNotPublishable() throws IOException {
    Path link = repo.root().resolve("docs/alias.md");
    try {
      Files.createSymbolicLink(link, repo.root().resolve("modules/m/A.java"));
    } catch (UnsupportedOperationException | IOException e) {
      Assumptions.abort("symbolic links are not available here");
    }
    PublicationPolicy withLink = new PublicationPolicy(repo.root(), TrackedFiles.of(List.of("docs/alias.md", "docs/a.md")), List.of());
    assertThat(OutputAudit.provenance(Set.of("x.html"), List.of(page("x.html", "docs/alias.md")), withLink)).extracting(Violation::code).containsExactly("OUTPUT_SOURCE_NOT_PUBLISHABLE");
  }

  @Test
  void anImageAssetIsPublishableAndAnUntrackedOneIsNot() throws IOException {
    repo.untracked("docs/img/secret.png", "png");
    List<Violation> found = audit(Set.of("docs/img/a.png", "docs/img/secret.png"), List.of(asset("docs/img/a.png", "docs/img/a.png"), asset("docs/img/secret.png", "docs/img/secret.png")));
    assertThat(shown(found)).containsExactly("OUTPUT_SOURCE_NOT_PUBLISHABLE docs/img/secret.png");
  }

  // ---- DUPLICATE_PROVENANCE

  @Test
  void twoEntriesForOneFileAreReportedOnce() {
    List<Provenance> manifest = List.of(page("docs/a.html", "docs/a.md"), page("docs/a.html", "docs/a.md"), page("index.html", "README.md"));
    List<Violation> found = audit(Set.of("docs/a.html", "index.html"), manifest);
    assertThat(shown(found)).containsExactly("DUPLICATE_PROVENANCE docs/a.html");
    assertThat(found.get(0).message()).contains("2 entries");
  }

  @Test
  void threeEntriesAreCounted() {
    List<Provenance> manifest = List.of(page("a.html", "docs/a.md"), page("a.html", "docs/a.md"), page("a.html", "docs/a.md"));
    assertThat(audit(Set.of("a.html"), manifest)).singleElement().satisfies(v -> assertThat(v.message()).contains("3 entries"));
  }

  @Test
  void entriesThatDifferOnlyInCaseAreTheSameFileOnACaseInsensitiveFileSystem() {
    List<Provenance> manifest = List.of(page("docs/A.html", "docs/a.md"), page("docs/a.html", "docs/a.md"));
    List<Violation> found = audit(Set.of("docs/A.html", "docs/a.html"), manifest);
    assertThat(shown(found)).containsExactly("DUPLICATE_PROVENANCE docs/A.html", "DUPLICATE_PROVENANCE docs/a.html");
    assertThat(found.get(0).message()).contains("differ only in case");
  }

  @Test
  void aBadSourceOfADuplicatedEntryIsStillOneViolationPerEntryAndSource() {
    List<Provenance> manifest = List.of(page("a.html", "docs/notes.md"), page("a.html", "docs/notes.md"));
    assertThat(shown(audit(Set.of("a.html"), manifest))).containsExactly("DUPLICATE_PROVENANCE a.html", "OUTPUT_SOURCE_NOT_PUBLISHABLE a.html");
  }

  // ---- order

  @Test
  void violationsAreSortedByFileThenCodeThenMessageWhateverTheInputOrder() {
    List<Provenance> manifest = List.of(page("z.html", "docs/notes.md"), page("m.html", "docs/a.md"), page("b.html", "curriculum/c/hints/1.md"));
    Set<String> files = new java.util.LinkedHashSet<>(List.of("z.html", "stray.html", "b.html"));
    List<Violation> found = audit(files, manifest);
    assertThat(shown(found)).containsExactly("OUTPUT_SOURCE_NOT_PUBLISHABLE b.html", "PROVENANCE_WITHOUT_OUTPUT m.html", "OUTPUT_WITHOUT_PROVENANCE stray.html", "OUTPUT_SOURCE_NOT_PUBLISHABLE z.html");
    List<Provenance> reversed = List.copyOf(manifest).reversed();
    assertThat(audit(new java.util.TreeSet<>(files), reversed)).isEqualTo(found);
  }

  @Test
  void anEmptySiteWithAnEmptyManifestIsClean() {
    assertThat(audit(Set.of(), List.of())).isEmpty();
  }
}

package com.interviewlab.lab.curriculum.grade;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.grade.GradedDefects.Loaded;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The hidden defective variants of a unit (ADR-0014): well formed, outside every learner compile
 * path, each replacing a class of the reference overlay, and described in words.
 */
class GradedDefectsTest {

  private static final String MODULE = "m";
  private static final String UNIT = "DS-ARRAY-001";
  private static final String ID1 = "GD-DS-ARRAY-001-01";
  private static final String ID2 = "GD-DS-ARRAY-001-02";

  @TempDir Path repo;

  private Path overlay() {
    return repo.resolve("reference-solutions/" + MODULE + "/src/main/java");
  }

  private Path root() {
    return repo.resolve("reference-solutions/" + MODULE + "/graded-defects/" + UNIT);
  }

  private void write(Path file, String content) throws IOException {
    Files.createDirectories(file.getParent());
    Files.writeString(file, content);
  }

  private void overlayClass(String name) throws IOException {
    write(overlay().resolve("p/" + name + ".java"), "package p;\nfinal class " + name + " {}\n");
  }

  private void variant(String id, String name, String firstLine) throws IOException {
    write(root().resolve(id + "/p/" + name + ".java"), firstLine + "\npackage p;\nfinal class " + name + " { int hidden = 42; }\n");
  }

  private void spec(String yaml) throws IOException {
    write(root().resolve("defects.yaml"), yaml);
  }

  private static String entry(String id, String breaks) {
    return "  - id: " + id + "\n    breaks: \"" + breaks + "\"\n";
  }

  private static String spec(String unit, String entries) {
    return "schemaVersion: 1\nunit: " + unit + "\ndefects:\n" + entries;
  }

  private Loaded load() throws IOException {
    return GradedDefects.load(repo, MODULE, UNIT);
  }

  private void validSetup() throws IOException {
    overlayClass("Sample");
    spec(spec(UNIT, entry(ID1, "sumRange wraps around on overflow") + entry(ID2, "zero counts as negative")));
    variant(ID1, "Sample", "// GRADED DEFECT " + ID1 + ": wraps");
    variant(ID2, "Sample", "// GRADED DEFECT " + ID2 + ": zero");
  }

  @Test
  void wellFormedDefectsLoadWithTheirIdsDescriptionsAndDirectories() throws IOException {
    validSetup();

    Loaded loaded = load();

    assertThat(loaded.problems()).isEmpty();
    assertThat(loaded.variants()).hasSize(2);
    assertThat(loaded.variants().get(0).defect().id()).isEqualTo(ID1);
    assertThat(loaded.variants().get(0).defect().breaks()).isEqualTo("sumRange wraps around on overflow");
    assertThat(loaded.variants().get(1).directory()).isEqualTo(root().resolve(ID2));
  }

  @Test
  void aUnitWithNoDefectsFileHasNoGradedDefects() throws IOException {
    Loaded loaded = load();

    assertThat(loaded.variants()).isEmpty();
    assertThat(loaded.problems()).singleElement().asString().contains("no graded defects");
  }

  @Test
  void unknownKeysAndABrokenFileAreProblems() throws IOException {
    validSetup();
    spec(spec(UNIT, entry(ID1, "words") + "    secret: x\n"));
    assertThat(load().problems()).isNotEmpty();

    spec("::: not yaml :::\n\t- [");
    assertThat(load().problems()).isNotEmpty();
    assertThat(load().variants()).isEmpty();

    spec("");
    assertThat(load().problems()).isNotEmpty();

    spec("~\n");
    assertThat(load().problems()).singleElement().asString().contains("empty");
  }

  @Test
  void theSchemaTheUnitAndAtLeastOneDefectAreRequired() throws IOException {
    validSetup();
    spec("schemaVersion: 2\nunit: " + UNIT + "\ndefects:\n" + entry(ID1, "words"));
    assertThat(load().problems()).anyMatch(p -> p.contains("schemaVersion"));

    spec(spec("DS-ARRAY-002", entry(ID1, "words")));
    assertThat(load().problems()).anyMatch(p -> p.contains("DS-ARRAY-002") && p.contains(UNIT));

    spec("schemaVersion: 1\nunit: " + UNIT + "\ndefects: []\n");
    assertThat(load().problems()).anyMatch(p -> p.contains("at least one"));
  }

  @Test
  void anIdMustStartWithTheUnitsPrefixAndBeUnique() throws IOException {
    validSetup();
    spec(spec(UNIT, entry("GD-OTHER-01", "words") + entry(ID1, "words") + entry(ID1, "more words")));

    assertThat(load().problems()).anyMatch(p -> p.contains("GD-OTHER-01") && p.contains("GD-" + UNIT + "-")).anyMatch(p -> p.contains("duplicate") && p.contains(ID1));
  }

  @Test
  void aDescriptionMustBeInWordsNotCode() throws IOException {
    validSetup();
    spec(spec(UNIT, entry(ID1, "int x = 1;") + entry(ID2, "")));

    assertThat(load().problems()).hasSize(2).allMatch(p -> p.contains("words"));
    assertThat(load().variants()).isEmpty();
  }

  @Test
  void aListedDefectNeedsItsDirectoryAndAnUnlistedDirectoryIsAProblem() throws IOException {
    validSetup();
    java.nio.file.Files.walk(root().resolve(ID2)).sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
    variant("GD-DS-ARRAY-001-99", "Sample", "// GRADED DEFECT GD-DS-ARRAY-001-99: x");

    assertThat(load().problems())
        .anyMatch(p -> p.contains(ID2) && p.contains("no directory"))
        .anyMatch(p -> p.contains("GD-DS-ARRAY-001-99") && p.contains("not a listed defect"));
  }

  @Test
  void aVariantNeedsJavaSourceThatReplacesAReferenceClassAndStartsWithItsOwnHeader() throws IOException {
    validSetup();
    variant(ID1, "Brandnew", "// GRADED DEFECT " + ID1 + ": adds a class");
    variant(ID2, "Sample", "// GRADED DEFECT " + ID1 + ": wrong id in the header");

    Loaded loaded = load();

    assertThat(loaded.problems())
        .anyMatch(p -> p.contains(ID1) && p.contains("Brandnew.java") && p.contains("does not replace"))
        .anyMatch(p -> p.contains(ID2) && p.contains("header"));
  }

  @Test
  void aDirectoryWithNoJavaIsAProblem() throws IOException {
    validSetup();
    java.nio.file.Files.delete(root().resolve(ID2 + "/p/Sample.java"));

    assertThat(load().problems()).anyMatch(p -> p.contains(ID2) && p.contains("no Java source"));
  }

  @Test
  void aProblemNeverQuotesTheVariantsCode() throws IOException {
    validSetup();
    write(root().resolve(ID1 + "/p/Sample.java"), "// not the header\npackage p;\nfinal class Sample { int LEAK_TOKEN = 1; }\n");

    assertThat(load().problems()).isNotEmpty().noneMatch(p -> p.contains("LEAK_TOKEN") || p.contains("final class"));
  }
}

package com.interviewlab.lab.curriculum.validate;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@code UNCOVERED_FAILURE} (ADR-0014, TEST_STRATEGY): an exception message that a starter's Javadoc
 * promises ({@code message ... {@code "text"}}) must be named by a {@code failureScenarios} entry of
 * the unit's {@code verification.yaml}, so a documented failure is never left without a claim.
 */
class UncoveredFailureCheckTest {

  private static final String MODULE = "modules/m";
  private static final String MSG_A = "invalid range: from=%d, to=%d, length=%d";
  private static final String MSG_B = "matrix is not rectangular: row %d has length %d, expected %d";

  @TempDir Path repo;

  private void write(String path, String content) throws IOException {
    Path file = repo.resolve(path);
    Files.createDirectories(file.getParent());
    Files.writeString(file, content);
  }

  private void unit(String pkg) throws IOException {
    write(
        "curriculum/010-ds/010-foundation/010-arrays/010-fundamentals/010-array-basics/unit.yaml",
        CurriculumValidatorTest.yaml("DS-ARRAY-001", 10, "[]")
            + "starter:\n  mainRoot: " + MODULE + "/src/main/java\n  package: " + pkg + "\n"
            + "tests:\n  selectors:\n    - " + pkg + ".SampleTest\n");
  }

  private void starter(String pkg, String name, String javadoc) throws IOException {
    write(MODULE + "/src/main/java/" + pkg.replace('.', '/') + "/" + name + ".java", "package " + pkg + ";\n\npublic final class " + name + " {\n" + javadoc + "\n  public static int run() { return 0; }\n}\n");
  }

  private static String doc(String body) {
    return "  /**\n   * Does a thing.\n   *\n" + body + "\n   */";
  }

  private void verification(String failureScenarios) throws IOException {
    write(
        "curriculum/010-ds/010-foundation/010-arrays/010-fundamentals/010-array-basics/verification.yaml",
        "schemaVersion: 1\nunit: DS-ARRAY-001\ncontracts:\n  - id: C-01\n    statement: \"x\"\n    status: tested\n    tests: [SampleTest#t]\n"
            + failureScenarios);
  }

  private static String scenario(String id, String statement) {
    return "failureScenarios:\n  - id: " + id + "\n    statement: \"" + statement.replace("\"", "\\\"") + "\"\n    status: tested\n    tests: [SampleTest#t]\n";
  }

  private List<Violation> check() throws IOException {
    return UncoveredFailureChecker.check(UnitLoader.load(repo.resolve("curriculum")).units(), repo);
  }

  // ---- the fixture: an undocumented message fails the check and is named

  @Test
  void aMessageInTheStarterJavadocThatNoFailureScenarioNamesIsReportedAndNamed() throws IOException {
    unit("p");
    starter("p", "Sample", doc("   * <p>Message format for invalid bounds: {@code \"" + MSG_A + "\"}."));
    verification(scenario("F-NULL", "null input throws NullPointerException"));

    List<Violation> found = check();

    assertThat(found).singleElement().satisfies(v -> {
      assertThat(v.code()).isEqualTo("UNCOVERED_FAILURE");
      assertThat(v.message()).contains("DS-ARRAY-001").contains(MSG_A).contains("failureScenarios").contains("Sample.java");
      assertThat(v.file().getFileName().toString()).isEqualTo("Sample.java");
    });
  }

  @Test
  void aScenarioThatNamesTheMessageCoversIt() throws IOException {
    unit("p");
    starter("p", "Sample", doc("   * <p>Message format for invalid bounds: {@code \"" + MSG_A + "\"}."));
    verification(scenario("F-RANGE", "invalid bounds throw IllegalArgumentException with the message \"" + MSG_A + "\" and leave the input unchanged"));

    assertThat(check()).isEmpty();
  }

  @Test
  void aMessageSplitOverTwoJavadocLinesIsReadAsOneAndMatchedIgnoringLineBreaksAndSpacing() throws IOException {
    unit("p");
    starter("p", "Sample", doc("   * <p>Message format for a jagged matrix: {@code \"matrix is not rectangular: row %d has length %d,\n   * expected %d\"}, where the expected length is the length of row 0."));
    verification(scenario("F-JAGGED", "a jagged matrix throws with  \"matrix is not rectangular:   row %d has length %d, expected %d\""));

    assertThat(check()).isEmpty();
    verification(scenario("F-JAGGED", "a jagged matrix throws IllegalArgumentException"));
    assertThat(check()).singleElement().satisfies(v -> assertThat(v.message()).contains(MSG_B));
  }

  @Test
  void onlyTheUncoveredOneOfTwoMessagesIsReported() throws IOException {
    unit("p");
    starter("p", "Sample", doc("   * <p>Message format for invalid bounds: {@code \"" + MSG_A + "\"}.\n   * <p>The error message is {@code \"second: %s\"} when it fails."));
    verification(scenario("F-RANGE", "bounds fail with \"" + MSG_A + "\""));

    assertThat(check()).singleElement().satisfies(v -> assertThat(v.message()).contains("second: %s").doesNotContain(MSG_A));
  }

  // ---- what counts as a message, and what counts as naming it

  @Test
  void aQuotedValueThatIsNotIntroducedAsAMessageIsNotAFailureMessage() throws IOException {
    unit("p");
    starter("p", "Sample", doc("   * <p>For example {@code \"abc\"} reverses to {@code \"cba\"}.\n   * @param text such as {@code \"hello\"}"));
    verification(scenario("F-NULL", "null input throws NullPointerException"));

    assertThat(check()).isEmpty();
  }

  @Test
  void theMessageWordIsMatchedIgnoringCaseAndMayBePluralOrPartOfExceptionMessage() throws IOException {
    unit("p");
    starter("p", "Sample", doc("   * @throws IllegalStateException with the exception MESSAGE {@code \"closed\"}\n   * <p>Messages: {@code \"also closed\"}"));
    verification(scenario("F-NULL", "x"));

    assertThat(check()).extracting(Violation::message).hasSize(2).anyMatch(m -> m.contains("\"closed\"")).anyMatch(m -> m.contains("also closed"));
  }

  @Test
  void aMessageInAnotherSectionOfVerificationYamlDoesNotCountOnlyFailureScenariosDo() throws IOException {
    unit("p");
    starter("p", "Sample", doc("   * <p>Message format: {@code \"" + MSG_A + "\"}."));
    write(
        "curriculum/010-ds/010-foundation/010-arrays/010-fundamentals/010-array-basics/verification.yaml",
        "schemaVersion: 1\nunit: DS-ARRAY-001\ncontracts:\n  - id: C-01\n    statement: \"throws with " + MSG_A + "\"\n    status: tested\n    tests: [SampleTest#t]\n"
            + "properties:\n  - id: P-01\n    statement: \"" + MSG_A + "\"\n    status: tested\n    tests: [SampleTest#t]\n"
            + scenario("F-NULL", "null input throws NullPointerException"));

    assertThat(check()).hasSize(1);
  }

  @Test
  void anyTextOfTheScenarioEntryCountsNotOnlyItsStatement() throws IOException {
    unit("p");
    starter("p", "Sample", doc("   * <p>Message format: {@code \"" + MSG_A + "\"}."));
    write(
        "curriculum/010-ds/010-foundation/010-arrays/010-fundamentals/010-array-basics/verification.yaml",
        "schemaVersion: 1\nunit: DS-ARRAY-001\ncontracts:\n  - id: C-01\n    statement: \"x\"\n    status: tested\n    tests: [SampleTest#t]\n"
            + "failureScenarios:\n  - id: F-RANGE\n    statement: \"invalid bounds\"\n    message: \"" + MSG_A + "\"\n    status: tested\n    tests: [SampleTest#t]\n");

    assertThat(check()).isEmpty();
  }

  @Test
  void aMessageIsMatchedExactlyNotByPrefixOrCase() throws IOException {
    unit("p");
    starter("p", "Sample", doc("   * <p>Message format: {@code \"" + MSG_A + "\"}."));
    verification(scenario("F-RANGE", "invalid range: from=%d, to=%d"));
    assertThat(check()).hasSize(1);
    verification(scenario("F-RANGE", MSG_A.toUpperCase()));
    assertThat(check()).hasSize(1);
  }

  @Test
  void aQuotedValueTooFarAfterTheWordMessageOrAfterAnotherCodeTagIsNotTheMessage() throws IOException {
    unit("p");
    verification(scenario("F-NULL", "x"));

    starter("p", "Sample", doc("   * <p>The message " + "y".repeat(78) + " {@code \"just within reach\"}."));
    assertThat(check()).as("80 characters between the word and the tag").singleElement().satisfies(v -> assertThat(v.message()).contains("just within reach"));

    starter("p", "Sample", doc("   * <p>The message " + "y".repeat(79) + " {@code \"too far away\"}."));
    assertThat(check()).as("81 characters between the word and the tag").isEmpty();

    starter("p", "Sample", doc("   * <p>The message of {@code IllegalStateException} is described elsewhere; see {@code \"other\"}."));
    assertThat(check()).as("another code tag in between").isEmpty();
  }

  @Test
  void anEscapedQuoteOrBackslashInTheLiteralIsReadAsTheCharacterItStands() throws IOException {
    unit("p");
    starter("p", "Sample", doc("   * <p>Message: {@code \"say \\\"hi\\\" to a\\\\b\"}."));
    verification(scenario("F-NULL", "x"));
    assertThat(check()).singleElement().satisfies(v -> assertThat(v.message()).contains("\"say \"hi\" to a\\b\""));

    write(
        "curriculum/010-ds/010-foundation/010-arrays/010-fundamentals/010-array-basics/verification.yaml",
        "schemaVersion: 1\nunit: DS-ARRAY-001\ncontracts:\n  - id: C-01\n    statement: \"x\"\n    status: tested\n    tests: [SampleTest#t]\n"
            + "failureScenarios:\n  - id: F-1\n    statement: 'fails with say \"hi\" to a\\b'\n    status: tested\n    tests: [SampleTest#t]\n");
    assertThat(check()).isEmpty();
  }

  @Test
  void aMessageDocumentedTwiceInOneSourceIsReportedOnce() throws IOException {
    unit("p");
    starter("p", "Sample", doc("   * <p>Message: {@code \"repeated\"}.\n   * <p>Again, the message: {@code \"repeated\"}."));
    verification(scenario("F-NULL", "x"));

    assertThat(check()).singleElement().satisfies(v -> assertThat(v.message()).contains("repeated"));
  }

  @Test
  void aStarterPackageWithNoDirectoryHasNoMessagesToCheck() throws IOException {
    unit("p.not.written.yet");
    verification(scenario("F-NULL", "x"));

    assertThat(check()).isEmpty();
  }

  // ---- which starters, which units

  @Test
  void onlyTheUnitsOwnStarterPackageIsRead() throws IOException {
    unit("p.mine");
    starter("p.mine", "Mine", doc("   * <p>Message: {@code \"covered one\"}."));
    starter("p.theirs", "Theirs", doc("   * <p>Message: {@code \"someone else's\"}."));
    verification(scenario("F-ONE", "fails with \"covered one\""));

    assertThat(check()).isEmpty();
  }

  @Test
  void nestedPackagesAndEveryStarterFileOfTheUnitAreRead() throws IOException {
    unit("p");
    starter("p", "A", doc("   * <p>Message: {@code \"in a\"}."));
    starter("p.sub", "B", doc("   * <p>Message: {@code \"in b\"}."));
    verification(scenario("F-NULL", "x"));

    assertThat(check()).extracting(Violation::message).hasSize(2).anyMatch(m -> m.contains("in a")).anyMatch(m -> m.contains("in b"));
  }

  @Test
  void aUnitWithoutAStarterOrWithoutAVerificationFileOrAnUnreadableOneIsNotThisChecksBusiness() throws IOException {
    unit("p");
    starter("p", "Sample", doc("   * <p>Message: {@code \"x\"}."));

    assertThat(check()).as("no verification.yaml: MISSING_VERIFICATION reports it").isEmpty();

    write("curriculum/010-ds/010-foundation/010-arrays/010-fundamentals/010-array-basics/verification.yaml", "::: not yaml\n\t[");
    assertThat(check()).as("unreadable: INVALID_VERIFICATION reports it").isEmpty();

    write(
        "curriculum/010-ds/010-foundation/010-arrays/010-fundamentals/010-array-basics/unit.yaml",
        CurriculumValidatorTest.yaml("DS-ARRAY-001", 10, "[]"));
    assertThat(check()).as("no starter").isEmpty();
  }

  @Test
  void aStarterWithoutJavadocMessagesNeedsNoScenarios() throws IOException {
    unit("p");
    starter("p", "Sample", doc("   * @throws NullPointerException if the input is null"));
    verification(scenario("F-NULL", "x"));

    assertThat(check()).isEmpty();
  }

  @Test
  void theCheckRunsInTheCurriculumValidatorSoTheDefaultBuildAndLabDoctorSeeIt() throws IOException {
    unit("p");
    starter("p", "Sample", doc("   * <p>Message: {@code \"never covered\"}."));
    verification(scenario("F-NULL", "x"));

    assertThat(CurriculumValidator.validate(repo)).extracting(Violation::code).contains("UNCOVERED_FAILURE");
  }

  // ---- the real units

  private static Path repoRoot() {
    Path dir = Path.of("").toAbsolutePath();
    while (dir != null && !Files.isDirectory(dir.resolve("modules"))) {
      dir = dir.getParent();
    }
    return dir;
  }

  @Test
  void bothRealUnitsDocumentTheirMessagesAndNameThem() throws IOException {
    Path root = repoRoot();

    List<Violation> found = UncoveredFailureChecker.check(UnitLoader.load(root.resolve("curriculum")).units(), root);

    assertThat(found).isEmpty();
  }

  @Test
  void theRealStartersReallyDocumentMessagesSoTheCheckIsNotVacuous() throws IOException {
    Path root = repoRoot();

    List<String> messages = new java.util.ArrayList<>();
    for (String file : List.of("l010_foundation/t010_arrays/s010_fundamentals/ArrayBasics.java", "l010_foundation/t010_arrays/s020_traversal/ArrayTraversal.java")) {
      messages.addAll(UncoveredFailureChecker.documentedMessages(Files.readString(root.resolve("modules/020-data-structures/src/main/java/com/interviewlab/datastructures/" + file))));
    }

    assertThat(messages).containsExactlyInAnyOrder(MSG_A, MSG_B);
  }
}

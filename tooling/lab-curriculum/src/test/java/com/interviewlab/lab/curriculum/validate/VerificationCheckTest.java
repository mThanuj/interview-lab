package com.interviewlab.lab.curriculum.validate;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VerificationCheckTest {

  private static final String MODULE = "modules/020-data-structures";
  private static final String STARTER = MODULE + "/src/main/java";
  private static final String OVERLAY = "reference-solutions/020-data-structures/src/main/java";
  private static final String CONTROLS = "reference-solutions/020-data-structures/negative-controls";

  @TempDir Path repo;

  private static String unitYaml() {
    return CurriculumValidatorTest.yaml("DS-ARRAY-001", 10, "[]")
        + "starter:\n  mainRoot: "
        + STARTER
        + "\n  package: com.x\n"
        + "reference:\n  overlay: "
        + OVERLAY
        + "\n  required: true\n";
  }

  private static String verificationYaml(String contractStatus, String contractBounds, String testRef) {
    return """
        schemaVersion: 1
        unit: DS-ARRAY-001
        inputDomain:
          - method: Sample.run
            valid: "any int"
            invalid: "none"
            limits: "int range"
        contracts:
          - id: C-01
            statement: "run returns its argument"
            status: %s
            bounds: "%s"
            tests: [%s]
        negativeControls:
          - id: NC-DS-ARRAY-001-01
            defect: "returns zero"
        mutation:
          tool: pit
          status: not-run
        limitations: []
        """
        .formatted(contractStatus, contractBounds, testRef);
  }

  private Path writeUnit(String verification) throws IOException {
    Path dir =
        repo.resolve(
            "curriculum/010-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics");
    Files.createDirectories(dir.resolve("hints"));
    Files.writeString(dir.resolve("unit.yaml"), unitYaml());
    Files.writeString(dir.resolve("README.md"), "# A\n");
    Files.writeString(dir.resolve("assessment.md"), "# A\n");
    for (int i = 1; i <= 5; i++) {
      Files.writeString(dir.resolve("hints/" + i + ".md"), "h\n");
    }
    if (verification != null) {
      Files.writeString(dir.resolve("verification.yaml"), verification);
    }
    Files.createDirectories(repo.resolve(STARTER));
    Files.createDirectories(repo.resolve(OVERLAY));
    Files.createDirectories(repo.resolve(CONTROLS + "/NC-DS-ARRAY-001-01"));
    Path tests = repo.resolve(MODULE + "/src/test/java/p");
    Files.createDirectories(tests);
    Files.writeString(tests.resolve("SampleTest.java"), "class SampleTest {\n  @Test\n  void returnsArgument() {}\n}\n");
    return dir;
  }

  private List<String> codes() throws IOException {
    return CurriculumValidator.validate(repo).stream().map(Violation::code).toList();
  }

  @Test
  void validVerificationMetadataHasNoViolations() throws IOException {
    writeUnit(verificationYaml("tested", "", "SampleTest#returnsArgument"));

    assertThat(CurriculumValidator.validate(repo)).isEmpty();
  }

  @Test
  void unitWithStarterNeedsVerificationMetadata() throws IOException {
    writeUnit(null);

    assertThat(codes()).containsExactly("MISSING_VERIFICATION");
  }

  @Test
  void rejectsUnknownStatus() throws IOException {
    writeUnit(verificationYaml("proven", "", "SampleTest#returnsArgument"));

    assertThat(codes()).containsExactly("INVALID_VERIFICATION");
  }

  @Test
  void exhaustiveClaimMustStateItsBounds() throws IOException {
    writeUnit(verificationYaml("exhaustive", "", "SampleTest#returnsArgument"));

    assertThat(codes()).containsExactly("INVALID_VERIFICATION");
  }

  @Test
  void exhaustiveClaimWithBoundsIsAccepted() throws IOException {
    writeUnit(verificationYaml("exhaustive", "all ints from 0 to 10", "SampleTest#returnsArgument"));

    assertThat(CurriculumValidator.validate(repo)).isEmpty();
  }

  @Test
  void rejectsUnknownKeys() throws IOException {
    writeUnit(verificationYaml("tested", "", "SampleTest#returnsArgument") + "extra: 1\n");

    assertThat(codes()).containsExactly("INVALID_VERIFICATION");
  }

  @Test
  void rejectsVerificationForADifferentUnit() throws IOException {
    writeUnit(verificationYaml("tested", "", "SampleTest#returnsArgument").replace("unit: DS-ARRAY-001", "unit: DS-ARRAY-009"));

    assertThat(codes()).containsExactly("INVALID_VERIFICATION");
  }

  @Test
  void rejectsTestReferenceToAMethodThatDoesNotExist() throws IOException {
    writeUnit(verificationYaml("tested", "", "SampleTest#noSuchMethod"));

    assertThat(codes()).containsExactly("MISSING_TEST_REF");
  }

  @Test
  void rejectsTestReferenceToAClassThatDoesNotExist() throws IOException {
    writeUnit(verificationYaml("tested", "", "NoSuchTest#returnsArgument"));

    assertThat(codes()).containsExactly("MISSING_TEST_REF");
  }

  @Test
  void rejectsListedNegativeControlWithNoDirectory() throws IOException {
    writeUnit(verificationYaml("tested", "", "SampleTest#returnsArgument"));
    Files.delete(repo.resolve(CONTROLS + "/NC-DS-ARRAY-001-01"));

    assertThat(codes()).containsExactly("MISSING_NEGATIVE_CONTROL");
  }

  @Test
  void rejectsNegativeControlDirectoryThatNoUnitLists() throws IOException {
    writeUnit(verificationYaml("tested", "", "SampleTest#returnsArgument"));
    Files.createDirectories(repo.resolve(CONTROLS + "/NC-DS-ARRAY-001-99"));

    assertThat(codes()).containsExactly("MISSING_NEGATIVE_CONTROL");
  }
}

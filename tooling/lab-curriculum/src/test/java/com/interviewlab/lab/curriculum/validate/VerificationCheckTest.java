package com.interviewlab.lab.curriculum.validate;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Regression fixtures for Independent Review 001, F-004. Each test below was a configuration the
 * earlier checker accepted, or a rule it did not have; the fixtures prove each is now rejected.
 */
class VerificationCheckTest {

  private static final String MODULE = "modules/020-data-structures";
  private static final String STARTER = MODULE + "/src/main/java";
  private static final String OVERLAY = "reference-solutions/020-data-structures/src/main/java";
  private static final String CONTROLS = "reference-solutions/020-data-structures/negative-controls";
  private static final String TESTS = MODULE + "/src/test/java/p";
  private static final String LEARNER_TESTS = MODULE + "/src/test/learner/java/p";

  private static final String SAMPLE_TEST =
      """
      package p;

      import org.junit.jupiter.api.Tag;
      import org.junit.jupiter.api.Test;

      @Tag("exercise")
      class SampleTest {
        @Test
        void returnsArgument() {}
      }
      """;

  private static final String SAMPLE_FULL_TEST =
      """
      package p;

      import org.junit.jupiter.api.Tag;
      import org.junit.jupiter.api.Test;

      @Tag("exercise")
      @Tag("full")
      class SampleFullTest {
        static final long SEED = 20261228L;

        @Test
        void everyInput() {}
      }
      """;

  private static final String SAMPLE_STRESS_TEST =
      """
      package p;

      import org.junit.jupiter.api.Tag;
      import org.junit.jupiter.api.Test;

      @Tag("exercise")
      @Tag("stress")
      class SampleStressTest {
        @Test
        void largeInput() {}
      }
      """;

  @TempDir Path repo;

  // ---- fixture state; each test overrides only what it is about

  private String selectors = "    - p.SampleTest\n    - p.SampleFullTest\n    - p.SampleStressTest\n";
  private String sampleTest = SAMPLE_TEST;
  private String fullTest = SAMPLE_FULL_TEST;
  private String stressTest = SAMPLE_STRESS_TEST;
  private String contracts =
      """
        contracts:
          - id: C-01
            statement: "run returns its argument"
            status: tested
            tests: [SampleTest#returnsArgument]
      """;
  private String extraSections = "";
  private String inputDomain =
      """
        inputDomain:
          - method: Sample.run
            valid: "any int"
            invalid: "none"
            limits: "int range"
      """;
  private String negativeControls =
      """
        negativeControls:
          - id: NC-DS-ARRAY-001-01
            defect: "returns zero"
      """;
  private String mutation =
      """
        mutation:
          tool: pit
          status: not-run
          threshold: 80
          justification: "all negative controls are killed; PIT has not run yet"
      """;
  private String controlSource =
      "// NEGATIVE CONTROL NC-DS-ARRAY-001-01: returns zero.\npackage p;\n\nclass Sample {}\n";
  private boolean controlHasSource = true;
  private boolean controlHasDirectory = true;
  private boolean writeLearnerOnlyClass = false;
  private String unitIdInVerification = "DS-ARRAY-001";

  private String unitYaml() {
    return CurriculumValidatorTest.yaml("DS-ARRAY-001", 10, "[]")
        + "starter:\n  mainRoot: " + STARTER + "\n  package: p\n"
        + "tests:\n  selectors:\n" + selectors
        + "reference:\n  overlay: " + OVERLAY + "\n  required: true\n";
  }

  private String verificationYaml() {
    // The section strings are written with a two-space margin; remove it.
    String body = inputDomain + contracts + extraSections + negativeControls + mutation;
    String dedented = body.lines().map(l -> l.startsWith("  ") ? l.substring(2) : l).collect(java.util.stream.Collectors.joining("\n", "", "\n"));
    return "schemaVersion: 1\nunit: " + unitIdInVerification + "\n" + dedented + "limitations: []\n";
  }

  private void build() throws IOException {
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
    Files.writeString(dir.resolve("verification.yaml"), verificationYaml());

    Files.createDirectories(repo.resolve(STARTER + "/p"));
    Files.createDirectories(repo.resolve(OVERLAY + "/p"));
    Files.writeString(repo.resolve(STARTER + "/p/Sample.java"), "package p;\n\nclass Sample {}\n");
    Files.writeString(repo.resolve(OVERLAY + "/p/Sample.java"), "package p;\n\nclass Sample {}\n");

    Files.createDirectories(repo.resolve(TESTS));
    if (sampleTest != null) Files.writeString(repo.resolve(TESTS + "/SampleTest.java"), sampleTest);
    if (fullTest != null) Files.writeString(repo.resolve(TESTS + "/SampleFullTest.java"), fullTest);
    if (stressTest != null) Files.writeString(repo.resolve(TESTS + "/SampleStressTest.java"), stressTest);
    if (writeLearnerOnlyClass) {
      Files.createDirectories(repo.resolve(LEARNER_TESTS));
      Files.writeString(repo.resolve(LEARNER_TESTS + "/MyTest.java"), SAMPLE_TEST.replace("SampleTest", "MyTest"));
    }
    if (controlHasDirectory) {
      Path control = repo.resolve(CONTROLS + "/NC-DS-ARRAY-001-01");
      Files.createDirectories(control);
      if (controlHasSource) {
        Files.createDirectories(control.resolve("p"));
        Files.writeString(control.resolve("p/Sample.java"), controlSource);
      }
    }
  }

  private List<Violation> violations() throws IOException {
    build();
    return CurriculumValidator.validate(repo);
  }

  private List<String> codes() throws IOException {
    return violations().stream().map(Violation::code).toList();
  }

  private void assertRejectedWith(String code, String messagePart) throws IOException {
    List<Violation> found = violations();
    assertThat(found).as("violations").isNotEmpty();
    assertThat(found).anySatisfy(v -> {
      assertThat(v.code()).isEqualTo(code);
      assertThat(v.message()).contains(messagePart);
    });
  }

  private static String item(String section, String id, String status, String extra, String tests) {
    return "  " + section + ":\n    - id: " + id + "\n      statement: \"s\"\n      status: " + status + "\n"
        + extra + "      tests: [" + tests + "]\n";
  }

  // ---- baseline

  @Test
  void aWellFormedUnitHasNoViolations() throws IOException {
    assertThat(violations()).isEmpty();
  }

  @Test
  void aWellFormedUnitWithEveryClaimKindHasNoViolations() throws IOException {
    extraSections =
        item("boundaries", "B-01", "exhaustive", "      bounds: \"all ints 0..10\"\n", "SampleFullTest#everyInput")
            + item("oracles", "O-01", "sampled", "      bounds: \"seed 20261228; 100 trials\"\n      seed: 20261228\n      trials: 100\n", "SampleFullTest#everyInput")
            + item("stress", "S-01", "tested", "", "SampleStressTest#largeInput")
            + item("partitions", "P-01", "reasoned", "", "")
            + item("properties", "PR-01", "unverified", "", "");
    mutation =
        "  mutation:\n    tool: pit\n    status: run\n    runAt: 2026-12-28\n    total: 40\n    killed: 38\n    score: 95.0\n    notes: \"2 equivalent\"\n    threshold: 90\n    justification: \"2 documented equivalent mutants of 40\"\n";
    assertThat(violations()).isEmpty();
  }

  @Test
  void unitWithStarterNeedsVerificationMetadata() throws IOException {
    build();
    Files.delete(repo.resolve("curriculum/010-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics/verification.yaml"));
    assertThat(CurriculumValidator.validate(repo).stream().map(Violation::code)).containsExactly("MISSING_VERIFICATION");
  }

  @Test
  void rejectsUnknownKeys() throws IOException {
    build();
    Path file = repo.resolve("curriculum/010-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics/verification.yaml");
    Files.writeString(file, Files.readString(file) + "extra: 1\n");
    assertThat(CurriculumValidator.validate(repo).stream().map(Violation::code)).containsExactly("INVALID_VERIFICATION");
  }

  @Test
  void rejectsVerificationForADifferentUnit() throws IOException {
    unitIdInVerification = "DS-ARRAY-009";
    assertRejectedWith("INVALID_VERIFICATION", "DS-ARRAY-009");
  }

  // ---- F-004: a test reference must be an executable test, not matching text

  @Test
  void rejectsReferenceToAMethodThatDoesNotExist() throws IOException {
    contracts = contracts.replace("returnsArgument", "noSuchMethod");
    assertRejectedWith("MISSING_TEST_REF", "noSuchMethod");
  }

  @Test
  void rejectsReferenceToAClassThatDoesNotExist() throws IOException {
    contracts = contracts.replace("SampleTest#", "NoSuchTest#");
    assertRejectedWith("MISSING_TEST_REF", "NoSuchTest");
  }

  @Test
  void rejectsReferenceThatIsNotClassHashMethod() throws IOException {
    contracts = contracts.replace("SampleTest#returnsArgument", "SampleTest");
    assertRejectedWith("MISSING_TEST_REF", "Class#method");
  }

  @Test
  void aMethodNameThatOnlyAppearsInACommentIsNotATest() throws IOException {
    sampleTest = SAMPLE_TEST.replace("@Test\n  void returnsArgument() {}", "// void returnsArgument() {}");
    assertRejectedWith("MISSING_TEST_REF", "returnsArgument");
  }

  @Test
  void aMethodNameInsideAStringLiteralIsNotATest() throws IOException {
    sampleTest = SAMPLE_TEST.replace("@Test\n  void returnsArgument() {}", "String s = \"void returnsArgument() {}\";");
    assertRejectedWith("MISSING_TEST_REF", "returnsArgument");
  }

  @Test
  void anOrdinaryHelperMethodWithoutATestAnnotationIsNotATest() throws IOException {
    sampleTest = SAMPLE_TEST.replace("@Test\n  void returnsArgument() {}", "void returnsArgument() {}");
    assertRejectedWith("MISSING_TEST_REF", "returnsArgument");
  }

  @Test
  void aDisabledTestMethodIsNotATest() throws IOException {
    sampleTest = SAMPLE_TEST.replace("@Test\n  void returnsArgument() {}", "@Test\n  @org.junit.jupiter.api.Disabled\n  void returnsArgument() {}");
    assertRejectedWith("MISSING_TEST_REF", "returnsArgument");
  }

  @Test
  void aTestInADisabledClassIsNotATest() throws IOException {
    sampleTest = SAMPLE_TEST.replace("@Tag(\"exercise\")", "@Tag(\"exercise\")\n@org.junit.jupiter.api.Disabled");
    assertRejectedWith("MISSING_TEST_REF", "disabled");
  }

  @Test
  void aPrivateTestMethodIsNotATest() throws IOException {
    sampleTest = SAMPLE_TEST.replace("void returnsArgument", "private void returnsArgument");
    assertRejectedWith("MISSING_TEST_REF", "returnsArgument");
  }

  @Test
  void aStaticTestMethodIsNotATest() throws IOException {
    sampleTest = SAMPLE_TEST.replace("void returnsArgument", "static void returnsArgument");
    assertRejectedWith("MISSING_TEST_REF", "returnsArgument");
  }

  @Test
  void aTestMethodThatDoesNotReturnVoidIsNotATest() throws IOException {
    sampleTest = SAMPLE_TEST.replace("void returnsArgument", "int returnsArgument").replace("{}\n}", "{ return 1; }\n}");
    assertRejectedWith("MISSING_TEST_REF", "returnsArgument");
  }

  @Test
  void aTestClassThatIsNotTaggedExerciseNeverRunsInVerification() throws IOException {
    sampleTest = SAMPLE_TEST.replace("@Tag(\"exercise\")\n", "");
    assertRejectedWith("MISSING_TEST_REF", "exercise");
  }

  @Test
  void aSourceFileThatDoesNotParseIsRejected() throws IOException {
    sampleTest = "package p;\nclass SampleTest { @Test void returnsArgument( {} \n";
    assertRejectedWith("MISSING_TEST_REF", "SampleTest");
  }

  @Test
  void learnerAuthoredTestsCannotSupportAPublishedClaim() throws IOException {
    writeLearnerOnlyClass = true;
    contracts = contracts.replace("SampleTest#returnsArgument", "MyTest#returnsArgument");
    assertRejectedWith("MISSING_TEST_REF", "MyTest");
  }

  // ---- F-004: what each status must come with

  @Test
  void aTestedClaimMustNameATest() throws IOException {
    contracts = contracts.replace("tests: [SampleTest#returnsArgument]", "tests: []");
    assertRejectedWith("INVALID_VERIFICATION", "tested");
  }

  @Test
  void aSampledClaimMustNameATest() throws IOException {
    extraSections = item("oracles", "O-01", "sampled", "      seed: 20261228\n      trials: 100\n", "");
    assertRejectedWith("INVALID_VERIFICATION", "sampled");
  }

  @Test
  void anExhaustiveClaimMustStateItsBounds() throws IOException {
    extraSections = item("boundaries", "B-01", "exhaustive", "", "SampleFullTest#everyInput");
    assertRejectedWith("INVALID_VERIFICATION", "bounds");
  }

  @Test
  void anExhaustiveClaimMustNameATest() throws IOException {
    extraSections = item("boundaries", "B-01", "exhaustive", "      bounds: \"all\"\n", "");
    assertRejectedWith("INVALID_VERIFICATION", "exhaustive");
  }

  @Test
  void anExhaustiveClaimCannotRestOnAQuickTestClass() throws IOException {
    extraSections = item("boundaries", "B-01", "exhaustive", "      bounds: \"all\"\n", "SampleTest#returnsArgument");
    assertRejectedWith("INVALID_VERIFICATION", "full");
  }

  @Test
  void anExhaustiveClaimMayCiteSupplementaryQuickTestsAlongsideAFullOne() throws IOException {
    extraSections = item("boundaries", "B-01", "exhaustive", "      bounds: \"all\"\n", "SampleFullTest#everyInput, SampleTest#returnsArgument");
    assertThat(violations()).isEmpty();
  }

  @Test
  void aSampledClaimCannotRestOnAQuickTestClass() throws IOException {
    extraSections = item("oracles", "O-01", "sampled", "      seed: 20261228\n      trials: 10\n", "SampleTest#returnsArgument");
    assertRejectedWith("INVALID_VERIFICATION", "full");
  }

  @Test
  void aSampledClaimMustRecordItsSeed() throws IOException {
    extraSections = item("oracles", "O-01", "sampled", "      trials: 100\n", "SampleFullTest#everyInput");
    assertRejectedWith("INVALID_VERIFICATION", "seed");
  }

  @Test
  void aSampledClaimMustRecordItsTrialCount() throws IOException {
    extraSections = item("oracles", "O-01", "sampled", "      seed: 20261228\n", "SampleFullTest#everyInput");
    assertRejectedWith("INVALID_VERIFICATION", "trials");
  }

  @Test
  void aSampledClaimWithANonPositiveTrialCountIsRejected() throws IOException {
    extraSections = item("oracles", "O-01", "sampled", "      seed: 20261228\n      trials: 0\n", "SampleFullTest#everyInput");
    assertRejectedWith("INVALID_VERIFICATION", "trials");
  }

  @Test
  void aSampledClaimWhoseSeedDoesNotAppearInTheTestIsNotReproducible() throws IOException {
    extraSections = item("oracles", "O-01", "sampled", "      seed: 777\n      trials: 100\n", "SampleFullTest#everyInput");
    assertRejectedWith("INVALID_VERIFICATION", "777");
  }

  @Test
  void aStressClaimMustRestOnAStressTaggedClass() throws IOException {
    extraSections = item("stress", "S-01", "tested", "", "SampleTest#returnsArgument");
    assertRejectedWith("INVALID_VERIFICATION", "stress");
  }

  @Test
  void rejectsUnknownStatus() throws IOException {
    contracts = contracts.replace("status: tested", "status: proven");
    assertRejectedWith("INVALID_VERIFICATION", "status");
  }

  // ---- F-004: consistency with unit.yaml selectors

  @Test
  void aClaimedTestClassMustBeInTheUnitsSelectorsOtherwiseAVerdictWouldNotRequireIt() throws IOException {
    selectors = "    - p.SampleFullTest\n    - p.SampleStressTest\n";
    assertRejectedWith("INVALID_VERIFICATION", "selectors");
  }

  @Test
  void aSelectorForAClassThatDoesNotExistIsRejected() throws IOException {
    selectors += "    - p.GhostTest\n";
    assertRejectedWith("MISSING_TEST_REF", "GhostTest");
  }

  @Test
  void aWildcardSelectorIsRejectedBecauseVerdictsNeedEveryRequiredClassByName() throws IOException {
    selectors += "    - p.*\n";
    assertRejectedWith("INVALID_VERIFICATION", "p.*");
  }

  @Test
  void aSelectorForAClassWithNoExecutableTestIsRejected() throws IOException {
    stressTest = SAMPLE_STRESS_TEST.replace("@Test\n  void largeInput() {}", "");
    assertRejectedWith("MISSING_TEST_REF", "SampleStressTest");
  }

  // ---- F-004: required fields and duplicates

  @Test
  void aClaimNeedsAStatement() throws IOException {
    contracts = contracts.replace("\"run returns its argument\"", "\"\"");
    assertRejectedWith("INVALID_VERIFICATION", "statement");
  }

  @Test
  void duplicateItemIdsAcrossSectionsAreRejected() throws IOException {
    extraSections = item("boundaries", "C-01", "tested", "", "SampleTest#returnsArgument");
    assertRejectedWith("INVALID_VERIFICATION", "duplicate item id: C-01");
  }

  @Test
  void theSameTestListedTwiceInOneItemIsRejected() throws IOException {
    contracts = contracts.replace("[SampleTest#returnsArgument]", "[SampleTest#returnsArgument, SampleTest#returnsArgument]");
    assertRejectedWith("INVALID_VERIFICATION", "listed twice");
  }

  @Test
  void anInputDomainEntryNeedsAllItsFields() throws IOException {
    inputDomain = inputDomain.replace("valid: \"any int\"", "valid: \"\"");
    assertRejectedWith("INVALID_VERIFICATION", "inputDomain");
  }

  @Test
  void duplicateInputDomainMethodsAreRejected() throws IOException {
    inputDomain = inputDomain + "    - method: Sample.run\n      valid: \"x\"\n      invalid: \"x\"\n      limits: \"x\"\n";
    assertRejectedWith("INVALID_VERIFICATION", "duplicate inputDomain method");
  }

  // ---- F-004: negative controls

  @Test
  void rejectsListedNegativeControlWithNoDirectory() throws IOException {
    controlHasDirectory = false;
    assertThat(codes()).containsExactly("MISSING_NEGATIVE_CONTROL");
  }

  @Test
  void rejectsNegativeControlDirectoryThatNoUnitLists() throws IOException {
    build();
    Files.createDirectories(repo.resolve(CONTROLS + "/NC-DS-ARRAY-001-99"));
    assertThat(CurriculumValidator.validate(repo).stream().map(Violation::code)).containsExactly("MISSING_NEGATIVE_CONTROL");
  }

  @Test
  void aControlDirectoryWithoutAnySourceIsRejected() throws IOException {
    controlHasSource = false;
    assertRejectedWith("MISSING_NEGATIVE_CONTROL", "no Java source");
  }

  @Test
  void aControlSourceWithoutItsHeaderIsRejected() throws IOException {
    controlSource = "package p;\n\nclass Sample {}\n";
    assertRejectedWith("MISSING_NEGATIVE_CONTROL", "header");
  }

  @Test
  void aControlSourceWhoseHeaderNamesAnotherControlIsRejected() throws IOException {
    controlSource = controlSource.replace("NC-DS-ARRAY-001-01", "NC-DS-ARRAY-001-02");
    assertRejectedWith("MISSING_NEGATIVE_CONTROL", "header");
  }

  @Test
  void aControlThatDoesNotReplaceAnExistingOverlayClassIsRejected() throws IOException {
    controlSource = controlSource.replace("class Sample", "class Other");
    build();
    Files.move(repo.resolve(CONTROLS + "/NC-DS-ARRAY-001-01/p/Sample.java"), repo.resolve(CONTROLS + "/NC-DS-ARRAY-001-01/p/Other.java"));
    assertThat(CurriculumValidator.validate(repo)).anySatisfy(v -> {
      assertThat(v.code()).isEqualTo("MISSING_NEGATIVE_CONTROL");
      assertThat(v.message()).contains("does not replace");
    });
  }

  @Test
  void aControlIdMustBelongToTheUnit() throws IOException {
    negativeControls = negativeControls.replace("NC-DS-ARRAY-001-01", "NC-DS-ARRAY-002-01");
    assertRejectedWith("INVALID_VERIFICATION", "NC-DS-ARRAY-001");
  }

  @Test
  void duplicateControlIdsAreRejected() throws IOException {
    negativeControls = negativeControls + "    - id: NC-DS-ARRAY-001-01\n      defect: \"again\"\n";
    assertRejectedWith("INVALID_VERIFICATION", "duplicate negative control id");
  }

  @Test
  void aControlNeedsADefectDescription() throws IOException {
    negativeControls = negativeControls.replace("\"returns zero\"", "\"\"");
    assertRejectedWith("INVALID_VERIFICATION", "defect");
  }

  @Test
  void aUnitWithNoNegativeControlsAtAllIsRejected() throws IOException {
    negativeControls = "";
    assertRejectedWith("INVALID_VERIFICATION", "negativeControls");
  }

  // ---- F-004: mutation metadata

  @Test
  void mutationMetadataIsRequired() throws IOException {
    mutation = "";
    assertRejectedWith("INVALID_VERIFICATION", "mutation");
  }

  @Test
  void mutationStatusMustBeKnown() throws IOException {
    mutation = mutation.replace("not-run", "mostly-run");
    assertRejectedWith("INVALID_VERIFICATION", "mutation status");
  }

  @Test
  void mutationNeedsATool() throws IOException {
    mutation = mutation.replace("tool: pit", "tool: \"\"");
    assertRejectedWith("INVALID_VERIFICATION", "mutation tool");
  }

  @Test
  void aNotRunMutationMustNotClaimAScore() throws IOException {
    mutation = mutation + "    score: 90.0\n";
    assertRejectedWith("INVALID_VERIFICATION", "not-run");
  }

  @Test
  void aRunMutationMustRecordItsResults() throws IOException {
    mutation = mutation.replace("not-run", "run");
    assertRejectedWith("INVALID_VERIFICATION", "mutation");
  }

  @Test
  void aRunMutationScoreMustMatchKilledOverTotal() throws IOException {
    mutation = "  mutation:\n    tool: pit\n    status: run\n    runAt: 2026-12-28\n    total: 40\n    killed: 20\n    score: 95.0\n";
    assertRejectedWith("INVALID_VERIFICATION", "score");
  }

  @Test
  void aRunMutationCannotKillMoreThanItGenerated() throws IOException {
    mutation = "  mutation:\n    tool: pit\n    status: run\n    runAt: 2026-12-28\n    total: 10\n    killed: 11\n    score: 110.0\n";
    assertRejectedWith("INVALID_VERIFICATION", "killed");
  }

  @Test
  void aRunMutationNeedsADate() throws IOException {
    mutation = "  mutation:\n    tool: pit\n    status: run\n    total: 40\n    killed: 40\n    score: 100.0\n";
    assertRejectedWith("INVALID_VERIFICATION", "runAt");
  }
}

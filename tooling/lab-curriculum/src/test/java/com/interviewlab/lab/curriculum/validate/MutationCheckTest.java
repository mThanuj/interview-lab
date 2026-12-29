package com.interviewlab.lab.curriculum.validate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.interviewlab.lab.curriculum.validate.MutationCheck.Mutant;
import com.interviewlab.lab.curriculum.validate.MutationCheck.Outcome;
import com.interviewlab.lab.curriculum.validate.MutationCheck.Report;
import com.interviewlab.lab.curriculum.validate.MutationCheck.Status;
import com.interviewlab.lab.curriculum.validate.MutationCheck.UnitResult;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * G2 (OD-005): the CI gate that fails when a unit's PIT score is below the threshold recorded in its
 * verification.yaml. PIT cannot run on every machine, so the gate is tested with hand-written
 * PIT-shaped reports, including ones below the threshold and ones that cannot be trusted.
 */
class MutationCheckTest {

  private static final String MODULE = "020-demo";
  private static final String PKG_A = "p.alpha";
  private static final String PKG_B = "p.beta";

  @TempDir Path repo;

  // ---- a synthetic repository with two units

  private void unit(String dir, String id, int order, String pkg, String mutationBlock, String module) throws IOException {
    Path unitDir = repo.resolve("curriculum/010-demo/010-foundation/010-topic/" + dir);
    Files.createDirectories(unitDir);
    Files.writeString(
        unitDir.resolve("unit.yaml"),
        """
        schemaVersion: 1
        id: %s
        title: A unit
        domain: demo
        level: foundation
        topic: topic
        subtopic: sub
        order: %d
        prerequisites: []
        objectives:
          - Explain something
        competencies:
          - implementation
        effort: 1h
        exercises: []
        patterns: []
        docs: README.md
        hints: hints/
        assessment: assessment.md
        infrastructure: []
        starter:
          mainRoot: modules/%s/src/main/java
          package: %s
        tests:
          selectors:
            - %s.SomeTest
        reference:
          overlay: reference-solutions/%s/src/main/java
          required: true
        revision:
          authoredAt: 2026-12-29
          lastReviewed: 2026-12-29
        curriculumVersion: 1
        """
            .formatted(id, order, module, pkg, pkg, module));
    if (mutationBlock != null) {
      Files.writeString(unitDir.resolve("verification.yaml"), "schemaVersion: 1\nunit: " + id + "\n" + mutationBlock);
    }
  }

  private static String block(String threshold) {
    return "mutation:\n  tool: pit\n  status: not-run\n  threshold: " + threshold + "\n  justification: \"a reason that is long enough\"\n";
  }

  private void overlay(String pkg, String... files) throws IOException {
    Path dir = repo.resolve("reference-solutions/" + MODULE + "/src/main/java/" + pkg.replace('.', '/'));
    for (String file : files) {
      Path target = dir.resolve(file);
      Files.createDirectories(target.getParent());
      Files.writeString(target, "package " + pkg + ";\nclass X {}\n");
    }
  }

  private void twoUnits(String thresholdA, String thresholdB) throws IOException {
    unit("010-a", "DS-ARRAY-001", 10, PKG_A, block(thresholdA), MODULE);
    unit("020-b", "DS-ARRAY-002", 20, PKG_B, block(thresholdB), MODULE);
    overlay(PKG_A, "Alpha.java", "Helper.java", "sub/Deep.java");
    overlay(PKG_B, "Beta.java");
  }

  private static Mutant m(String cls, Status status) {
    return new Mutant(cls, "run", 10, "org.pitest.mutationtest.engine.gregor.mutators.MathMutator", status);
  }

  private static List<Mutant> many(String cls, Status status, int n) {
    List<Mutant> out = new ArrayList<>();
    for (int i = 0; i < n; i++) {
      out.add(m(cls, status));
    }
    return out;
  }

  private static List<Mutant> concat(List<Mutant>... lists) {
    List<Mutant> out = new ArrayList<>();
    for (List<Mutant> l : lists) {
      out.addAll(l);
    }
    return out;
  }

  private Outcome evaluate(List<Mutant> mutants) throws IOException {
    return MutationCheck.evaluate(repo, MODULE, new Report(mutants), Set.of());
  }

  private UnitResult result(Outcome outcome, String id) {
    return outcome.results().stream().filter(r -> r.unitId().equals(id)).findFirst().orElseThrow();
  }

  // ---- scoring

  @Test
  void aUnitAtOrAboveItsThresholdPasses() throws IOException {
    twoUnits("80", "80");
    Outcome outcome = evaluate(concat(many("p.alpha.Alpha", Status.KILLED, 8), many("p.alpha.Alpha", Status.SURVIVED, 2), many("p.beta.Beta", Status.KILLED, 5)));
    assertThat(outcome.problems()).isEmpty();
    assertThat(result(outcome, "DS-ARRAY-001").met()).as("exactly 80 percent meets an 80 percent threshold").isTrue();
    assertThat(result(outcome, "DS-ARRAY-001").score()).isEqualByComparingTo("80.00");
    assertThat(result(outcome, "DS-ARRAY-002").met()).isTrue();
    assertThat(outcome.exitCode()).isZero();
  }

  @Test
  void aUnitBelowItsThresholdFails() throws IOException {
    twoUnits("80", "80");
    Outcome outcome = evaluate(concat(many("p.alpha.Alpha", Status.KILLED, 7), many("p.alpha.Alpha", Status.SURVIVED, 3), many("p.beta.Beta", Status.KILLED, 5)));
    assertThat(result(outcome, "DS-ARRAY-001").met()).isFalse();
    assertThat(result(outcome, "DS-ARRAY-002").met()).as("one failing unit does not fail the other").isTrue();
    assertThat(outcome.problems()).isEmpty();
    assertThat(outcome.exitCode()).isEqualTo(2);
  }

  @Test
  void aScoreAHairUnderTheThresholdFailsBecauseTheComparisonIsExact() throws IOException {
    // 2 of 3 is 66.666... percent. It prints as 66.67, but it is below a threshold of 66.67.
    twoUnits("66.67", "50");
    Outcome outcome = evaluate(concat(many("p.alpha.Alpha", Status.KILLED, 2), many("p.alpha.Alpha", Status.SURVIVED, 1), many("p.beta.Beta", Status.KILLED, 1)));
    assertThat(result(outcome, "DS-ARRAY-001").met()).isFalse();
    assertThat(result(outcome, "DS-ARRAY-001").score()).isEqualByComparingTo("66.67");
    assertThat(outcome.exitCode()).isEqualTo(2);
  }

  @Test
  void aScoreJustAboveTheThresholdPasses() throws IOException {
    twoUnits("66.66", "50");
    Outcome outcome = evaluate(concat(many("p.alpha.Alpha", Status.KILLED, 2), many("p.alpha.Alpha", Status.SURVIVED, 1), many("p.beta.Beta", Status.KILLED, 1)));
    assertThat(result(outcome, "DS-ARRAY-001").met()).isTrue();
    assertThat(outcome.exitCode()).isZero();
  }

  @Test
  void aScoreExactlyOnAThresholdThatBinaryArithmeticCannotWriteStillPasses() throws IOException {
    // 1 detected of 1000 is exactly 0.1 percent. 0.1 is not representable in binary, so a threshold
    // read through its binary expansion would be a hair above the score and fail it wrongly.
    twoUnits("0.1", "100");
    Outcome exactly = evaluate(concat(many("p.alpha.Alpha", Status.KILLED, 1), many("p.alpha.Alpha", Status.SURVIVED, 999), many("p.beta.Beta", Status.KILLED, 1)));
    assertThat(exactly.problems()).isEmpty();
    assertThat(exactly.exitCode()).isZero();
  }

  @Test
  void aUnitWithNothingCountedNeverMeetsAThreshold() {
    UnitResult nothing = new UnitResult("X", java.math.BigDecimal.valueOf(1), 0, 0, 0, 0, 0, List.of());
    assertThat(nothing.met()).isFalse();
    assertThat(nothing.score()).isEqualByComparingTo("0");
  }

  @Test
  void aThresholdOfOneHundredNeedsEveryMutantDetected() throws IOException {
    twoUnits("100", "100");
    Outcome allKilled = evaluate(concat(many("p.alpha.Alpha", Status.KILLED, 99), many("p.beta.Beta", Status.KILLED, 1)));
    assertThat(allKilled.exitCode()).isZero();
    Outcome oneSurvivor = evaluate(concat(many("p.alpha.Alpha", Status.KILLED, 999), many("p.alpha.Alpha", Status.SURVIVED, 1), many("p.beta.Beta", Status.KILLED, 1)));
    assertThat(oneSurvivor.exitCode()).isEqualTo(2);
  }

  @Test
  void timedOutAndMemoryErrorMutantsAreDetectedAsPitCountsThem() throws IOException {
    twoUnits("100", "100");
    Outcome outcome = evaluate(concat(List.of(m("p.alpha.Alpha", Status.KILLED), m("p.alpha.Alpha", Status.TIMED_OUT), m("p.alpha.Alpha", Status.MEMORY_ERROR)), many("p.beta.Beta", Status.KILLED, 1)));
    assertThat(outcome.exitCode()).isZero();
    assertThat(result(outcome, "DS-ARRAY-001").detected()).isEqualTo(3);
  }

  @Test
  void survivingAndUncoveredMutantsAreNotDetected() throws IOException {
    twoUnits("1", "1");
    Outcome outcome = evaluate(concat(List.of(m("p.alpha.Alpha", Status.SURVIVED), m("p.alpha.Alpha", Status.NO_COVERAGE), m("p.alpha.Alpha", Status.KILLED)), many("p.beta.Beta", Status.KILLED, 1)));
    UnitResult a = result(outcome, "DS-ARRAY-001");
    assertThat(a.detected()).isEqualTo(1);
    assertThat(a.counted()).isEqualTo(3);
    assertThat(a.survived()).isEqualTo(1);
    assertThat(a.noCoverage()).isEqualTo(1);
    assertThat(a.undetected()).extracting(Mutant::status).containsExactlyInAnyOrder(Status.SURVIVED, Status.NO_COVERAGE);
  }

  @Test
  void nonViableMutantsAreLeftOutOfBothSides() throws IOException {
    twoUnits("100", "100");
    Outcome outcome = evaluate(concat(many("p.alpha.Alpha", Status.KILLED, 2), many("p.alpha.Alpha", Status.NON_VIABLE, 5), many("p.beta.Beta", Status.KILLED, 1)));
    UnitResult a = result(outcome, "DS-ARRAY-001");
    assertThat(a.counted()).isEqualTo(2);
    assertThat(a.nonViable()).isEqualTo(5);
    assertThat(outcome.exitCode()).isZero();
  }

  // ---- which mutants belong to a unit

  @Test
  void nestedInnerAndAnonymousClassesAndSubPackagesCountForTheirUnit() throws IOException {
    twoUnits("1", "1");
    Outcome outcome =
        evaluate(
            concat(
                List.of(m("p.alpha.Alpha$Inner", Status.KILLED), m("p.alpha.Alpha$1", Status.SURVIVED), m("p.alpha.sub.Deep", Status.KILLED), m("p.alpha.Helper", Status.KILLED)),
                many("p.beta.Beta", Status.KILLED, 1)));
    UnitResult a = result(outcome, "DS-ARRAY-001");
    assertThat(a.counted()).isEqualTo(4);
    assertThat(a.detected()).isEqualTo(3);
  }

  @Test
  void aClassThatIsNotInTheOverlayNeverCountsEvenInTheUnitsPackage() throws IOException {
    twoUnits("100", "100");
    // The unit's own tests and a lookalike share the package but are not reference-overlay classes.
    Outcome outcome =
        evaluate(
            concat(
                many("p.alpha.Alpha", Status.KILLED, 1),
                many("p.alpha.AlphaTest", Status.SURVIVED, 5),
                many("p.alpha.AlphaHelperExtra", Status.SURVIVED, 5),
                many("p.beta.Beta", Status.KILLED, 1)));
    assertThat(result(outcome, "DS-ARRAY-001").counted()).isEqualTo(1);
    assertThat(outcome.exitCode()).isZero();
    assertThat(outcome.ignoredMutants()).isEqualTo(10);
  }

  @Test
  void aUnitsMutantsNeverCountForAnotherUnit() throws IOException {
    twoUnits("100", "100");
    Outcome outcome = evaluate(concat(many("p.alpha.Alpha", Status.KILLED, 3), many("p.beta.Beta", Status.SURVIVED, 2)));
    assertThat(result(outcome, "DS-ARRAY-001").counted()).isEqualTo(3);
    assertThat(result(outcome, "DS-ARRAY-002").counted()).isEqualTo(2);
    assertThat(outcome.exitCode()).isEqualTo(2);
  }

  @Test
  void unitsOfAnotherModuleAreNotChecked() throws IOException {
    twoUnits("80", "80");
    unit("030-c", "DS-ARRAY-003", 30, "p.gamma", block("80"), "030-other");
    Outcome outcome = evaluate(concat(many("p.alpha.Alpha", Status.KILLED, 1), many("p.beta.Beta", Status.KILLED, 1)));
    assertThat(outcome.results()).extracting(UnitResult::unitId).containsExactly("DS-ARRAY-001", "DS-ARRAY-002");
    assertThat(outcome.problems()).isEmpty();
  }

  @Test
  void theUnitsOptionRestrictsTheCheck() throws IOException {
    twoUnits("80", "80");
    Outcome outcome = MutationCheck.evaluate(repo, MODULE, new Report(many("p.alpha.Alpha", Status.KILLED, 1)), Set.of("DS-ARRAY-001"));
    assertThat(outcome.results()).extracting(UnitResult::unitId).containsExactly("DS-ARRAY-001");
    assertThat(outcome.problems()).isEmpty();
    Outcome unknown = MutationCheck.evaluate(repo, MODULE, new Report(many("p.alpha.Alpha", Status.KILLED, 1)), Set.of("DS-NOPE-999"));
    assertThat(unknown.problems()).anySatisfy(p -> assertThat(p).contains("DS-NOPE-999"));
  }

  // ---- no silent pass

  @Test
  void aUnitWithNoMutantInTheReportIsAProblemNotAPass() throws IOException {
    twoUnits("80", "80");
    Outcome outcome = evaluate(many("p.alpha.Alpha", Status.KILLED, 5));
    assertThat(outcome.problems()).singleElement().satisfies(p -> assertThat(p).contains("DS-ARRAY-002").contains("no mutant"));
    assertThat(outcome.exitCode()).isEqualTo(3);
  }

  @Test
  void anEmptyReportIsAProblem() throws IOException {
    twoUnits("80", "80");
    Outcome outcome = evaluate(List.of());
    assertThat(outcome.problems()).anySatisfy(p -> assertThat(p).contains("no mutants at all"));
    assertThat(outcome.exitCode()).isEqualTo(3);
  }

  /**
   * Observed in CI (run 52539907463), not assumed: PIT 1.31.1 writes {@code partial="true"} on a complete
   * run in which every mutant is in the report. Its report writer sets the attribute from a field called
   * {@code partialCoverage}: it describes the line-coverage data, which PIT collects for the mutated
   * classes only. A report that was cut short is missing its closing tag and fails to parse instead.
   */
  @Test
  void aReportWithTheHeaderPitReallyWritesIsDecidedLikeAnyOther() throws IOException {
    twoUnits("80", "80");
    Report report = MutationCheck.readReport(write("mutations.xml", xml(mutation("KILLED", "p.alpha.Alpha", "sum", 12), mutation("KILLED", "p.beta.Beta", "sum", 12))));
    Outcome outcome = MutationCheck.evaluate(repo, MODULE, report, Set.of());
    assertThat(outcome.problems()).isEmpty();
    assertThat(outcome.exitCode()).isZero();
  }

  @Test
  void aMutantPitDidNotFinishIsAProblemWhateverTheScore() throws IOException {
    twoUnits("1", "1");
    for (Status unfinished : List.of(Status.RUN_ERROR, Status.NOT_STARTED, Status.STARTED)) {
      Outcome outcome = evaluate(concat(many("p.alpha.Alpha", Status.KILLED, 9), List.of(m("p.alpha.Alpha", unfinished)), many("p.beta.Beta", Status.KILLED, 1)));
      assertThat(outcome.problems()).as(unfinished.name()).singleElement().satisfies(p -> assertThat(p).contains("DS-ARRAY-001").contains("did not finish"));
      assertThat(outcome.exitCode()).as(unfinished.name()).isEqualTo(3);
    }
  }

  @Test
  void aUnitWithNoThresholdIsAProblem() throws IOException {
    unit("010-a", "DS-ARRAY-001", 10, PKG_A, "mutation:\n  tool: pit\n  status: not-run\n", MODULE);
    overlay(PKG_A, "Alpha.java");
    Outcome outcome = evaluate(many("p.alpha.Alpha", Status.KILLED, 1));
    assertThat(outcome.problems()).anySatisfy(p -> assertThat(p).contains("DS-ARRAY-001").contains("no mutation threshold"));
    assertThat(outcome.exitCode()).isEqualTo(3);
  }

  @Test
  void aUnitWithoutAVerificationFileIsAProblem() throws IOException {
    unit("010-a", "DS-ARRAY-001", 10, PKG_A, null, MODULE);
    overlay(PKG_A, "Alpha.java");
    assertThat(evaluate(many("p.alpha.Alpha", Status.KILLED, 1)).problems()).anySatisfy(p -> assertThat(p).contains("no verification.yaml"));
  }

  @Test
  void anUnreadableOrOutOfRangeThresholdIsAProblem() throws IOException {
    unit("010-a", "DS-ARRAY-001", 10, PKG_A, "mutation:\n  tool: pit\n  status: not-run\n  threshold: 0\n", MODULE);
    unit("020-b", "DS-ARRAY-002", 20, PKG_B, "mutation:\n  tool: pit\n  status: not-run\n  thresholdd: 90\n", MODULE);
    overlay(PKG_A, "Alpha.java");
    overlay(PKG_B, "Beta.java");
    Outcome outcome = evaluate(concat(many("p.alpha.Alpha", Status.KILLED, 1), many("p.beta.Beta", Status.KILLED, 1)));
    assertThat(outcome.problems()).anySatisfy(p -> assertThat(p).contains("DS-ARRAY-001").contains("not above 0"));
    assertThat(outcome.problems()).anySatisfy(p -> assertThat(p).contains("DS-ARRAY-002").contains("cannot be read"));
  }

  @Test
  void aUnitWithNoOverlayClassesIsAProblem() throws IOException {
    unit("010-a", "DS-ARRAY-001", 10, PKG_A, block("80"), MODULE);
    Outcome outcome = evaluate(many("p.alpha.Alpha", Status.KILLED, 1));
    assertThat(outcome.problems()).anySatisfy(p -> assertThat(p).contains("DS-ARRAY-001").contains("no reference-overlay classes"));
  }

  @Test
  void aPackageInfoFileIsNotAClassPitCouldMutate() throws IOException {
    unit("010-a", "DS-ARRAY-001", 10, PKG_A, block("80"), MODULE);
    overlay(PKG_A, "package-info.java");
    Outcome outcome = evaluate(many("p.alpha.Alpha", Status.KILLED, 1));
    assertThat(outcome.problems()).anySatisfy(p -> assertThat(p).contains("DS-ARRAY-001").contains("no reference-overlay classes"));
  }

  @Test
  void aModuleWithNoUnitsToCheckIsAProblem() throws IOException {
    Files.createDirectories(repo.resolve("curriculum"));
    Outcome outcome = evaluate(many("p.alpha.Alpha", Status.KILLED, 1));
    assertThat(outcome.problems()).anySatisfy(p -> assertThat(p).contains("nothing to enforce"));
    assertThat(outcome.exitCode()).isEqualTo(3);
  }

  // ---- reading reports

  private Path write(String name, String content) throws IOException {
    Path file = repo.resolve(name);
    Files.writeString(file, content);
    return file;
  }

  private static String xml(String... mutations) {
    return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<mutations partial=\"true\">\n" + String.join("\n", mutations) + "\n</mutations>\n";
  }

  private static String mutation(String status, String cls, String method, int line) {
    boolean detected = status.equals("KILLED") || status.equals("TIMED_OUT") || status.equals("MEMORY_ERROR");
    return "<mutation detected='" + detected + "' status='" + status + "' numberOfTestsRun='3'><sourceFile>X.java</sourceFile>"
        + "<mutatedClass>" + cls + "</mutatedClass><mutatedMethod>" + method + "</mutatedMethod>"
        + "<methodDescription>([I)I</methodDescription><lineNumber>" + line + "</lineNumber>"
        + "<mutator>org.pitest.mutationtest.engine.gregor.mutators.MathMutator</mutator>"
        + "<indexes><index>3</index></indexes><blocks><block>1</block></blocks>"
        + (detected ? "<killingTest>p.alpha.AlphaTest.[engine:junit-jupiter]/[class:p.alpha.AlphaTest]/[method:t()]</killingTest>" : "<killingTest/>")
        + "<description>Replaced integer addition with subtraction</description></mutation>";
  }

  @Test
  void anXmlReportIsReadWithItsFields() throws IOException {
    Report report = MutationCheck.readReport(write("mutations.xml", xml(mutation("KILLED", "p.alpha.Alpha", "sum", 12), mutation("SURVIVED", "p.alpha.Alpha$1", "run", 40), mutation("NO_COVERAGE", "p.beta.Beta", "x", 7))));
    assertThat(report.mutants())
        .containsExactly(
            new Mutant("p.alpha.Alpha", "sum", 12, "org.pitest.mutationtest.engine.gregor.mutators.MathMutator", Status.KILLED),
            new Mutant("p.alpha.Alpha$1", "run", 40, "org.pitest.mutationtest.engine.gregor.mutators.MathMutator", Status.SURVIVED),
            new Mutant("p.beta.Beta", "x", 7, "org.pitest.mutationtest.engine.gregor.mutators.MathMutator", Status.NO_COVERAGE));
  }

  @Test
  void aStatusWithStraySpacesInAnXmlReportIsStillRecognised() throws IOException {
    Report report = MutationCheck.readReport(write("mutations.xml", xml(mutation("KILLED", "p.alpha.Alpha", "sum", 12).replace("status='KILLED'", "status=' KILLED '"))));
    assertThat(report.mutants()).extracting(Mutant::status).containsExactly(Status.KILLED);
  }

  @Test
  void aCsvReportIsReadFromItsFirstSixColumnsEvenWhenTheKillingTestHasCommasAndQuotes() throws IOException {
    String csv =
        "Alpha.java,p.alpha.Alpha,org.pitest.mutationtest.engine.gregor.mutators.MathMutator,sum,12,KILLED,\"p.alpha.AlphaTest.[engine:junit-jupiter]/[method:t(int[], int)]\"\n"
            + "Alpha.java,p.alpha.Alpha$1,org.pitest.mutationtest.engine.gregor.mutators.ConditionalsBoundaryMutator,run,40,SURVIVED,none\n"
            + "\n"
            + "Beta.java,p.beta.Beta,org.pitest.mutationtest.engine.gregor.mutators.returns.NullReturnValsMutator,x,7,NO_COVERAGE,\"say \"\"hi\"\", then go\"\n";
    Report report = MutationCheck.readReport(write("mutations.csv", csv));
    assertThat(report.mutants()).extracting(Mutant::className, Mutant::method, Mutant::line, Mutant::status)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("p.alpha.Alpha", "sum", 12, Status.KILLED),
            org.assertj.core.groups.Tuple.tuple("p.alpha.Alpha$1", "run", 40, Status.SURVIVED),
            org.assertj.core.groups.Tuple.tuple("p.beta.Beta", "x", 7, Status.NO_COVERAGE));
    assertThat(report.mutants().get(1).mutator()).endsWith("ConditionalsBoundaryMutator");
  }

  @Test
  void aCsvReportWithSpacesAroundItsFieldsIsReadTheSame() throws IOException {
    String csv = "Alpha.java , p.alpha.Alpha , some.Mutator , sum , 12 , KILLED , t\n";
    Report report = MutationCheck.readReport(write("mutations.csv", csv));
    assertThat(report.mutants()).extracting(Mutant::className, Mutant::method, Mutant::mutator, Mutant::line, Mutant::status)
        .containsExactly(org.assertj.core.groups.Tuple.tuple("p.alpha.Alpha", "sum", "some.Mutator", 12, Status.KILLED));
  }

  @Test
  void splittingACsvLineStopsAtTheLimitAndHonoursQuotesAndDoubledQuotes() {
    assertThat(MutationCheck.splitCsv("a,b,c,d,e", 3)).containsExactly("a", "b", "c");
    assertThat(MutationCheck.splitCsv("a,b", 5)).containsExactly("a", "b");
    assertThat(MutationCheck.splitCsv("\"x,y\",z", 2)).containsExactly("x,y", "z");
    assertThat(MutationCheck.splitCsv("\"say \"\"hi\"\"\",z", 2)).containsExactly("say \"hi\"", "z");
    assertThat(MutationCheck.splitCsv("a,b,\"unfinished,quote", 3)).containsExactly("a", "b", "unfinished,quote");
  }

  @Test
  void aMissingReportIsAnErrorNamingThePath() {
    assertThatThrownBy(() -> MutationCheck.readReport(repo.resolve("nope.xml"))).isInstanceOf(IOException.class).hasMessageContaining("no PIT report").hasMessageContaining("nope.xml");
  }

  @Test
  void aReportThatIsNeitherXmlNorCsvIsRefused() throws IOException {
    Path html = write("index.html", "<html/>");
    assertThatThrownBy(() -> MutationCheck.readReport(html)).isInstanceOf(IOException.class).hasMessageContaining("neither .xml nor .csv");
  }

  @Test
  void malformedXmlIsAnErrorNotAnEmptyReport() throws IOException {
    Path file = write("mutations.xml", "<mutations><mutation status='KILLED'>");
    assertThatThrownBy(() -> MutationCheck.readReport(file)).isInstanceOf(IOException.class).hasMessageContaining("not well-formed");
  }

  @Test
  void xmlThatIsNotAPitReportIsRefused() throws IOException {
    Path file = write("mutations.xml", "<report/>");
    assertThatThrownBy(() -> MutationCheck.readReport(file)).isInstanceOf(IOException.class).hasMessageContaining("not a PIT XML report");
  }

  @Test
  void aDocumentTypeDeclarationIsRefusedSoAReportCannotReadFilesOrExpandEntities() throws IOException {
    Path file = write("mutations.xml", "<?xml version=\"1.0\"?>\n<!DOCTYPE mutations [<!ENTITY x SYSTEM \"file:///etc/hostname\">]>\n<mutations>&x;</mutations>\n");
    assertThatThrownBy(() -> MutationCheck.readReport(file)).isInstanceOf(IOException.class).hasMessageContaining("not well-formed");
  }

  @Test
  void anUnknownStatusOrABadLineNumberIsAnError() throws IOException {
    Path unknown = write("a.xml", xml(mutation("SORT_OF_KILLED", "p.alpha.Alpha", "sum", 12)));
    assertThatThrownBy(() -> MutationCheck.readReport(unknown)).isInstanceOf(IOException.class).hasMessageContaining("SORT_OF_KILLED");
    Path badLine = write("b.xml", xml(mutation("KILLED", "p.alpha.Alpha", "sum", 12).replace("<lineNumber>12", "<lineNumber>twelve")));
    assertThatThrownBy(() -> MutationCheck.readReport(badLine)).isInstanceOf(IOException.class).hasMessageContaining("twelve");
    Path csv = write("c.csv", "X.java,p.Alpha,M,sum,12,UNKNOWN,none\n");
    assertThatThrownBy(() -> MutationCheck.readReport(csv)).isInstanceOf(IOException.class).hasMessageContaining("UNKNOWN");
    Path shortCsv = write("d.csv", "X.java,p.Alpha,M\n");
    assertThatThrownBy(() -> MutationCheck.readReport(shortCsv)).isInstanceOf(IOException.class).hasMessageContaining("columns");
  }

  // ---- the command line

  private record Run(int code, String out, String err) {}

  private Run run(String... args) {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ByteArrayOutputStream err = new ByteArrayOutputStream();
    int code = MutationCheck.run(args, new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(err, true, StandardCharsets.UTF_8));
    return new Run(code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
  }

  private String reportOf(int aKilled, int aSurvived, int bKilled) {
    List<String> mutations = new ArrayList<>();
    for (int i = 0; i < aKilled; i++) mutations.add(mutation("KILLED", "p.alpha.Alpha", "sum", 10 + i));
    for (int i = 0; i < aSurvived; i++) mutations.add(mutation("SURVIVED", "p.alpha.Alpha", "sum", 50 + i));
    for (int i = 0; i < bKilled; i++) mutations.add(mutation("KILLED", "p.beta.Beta", "x", 5 + i));
    return xml(mutations.toArray(new String[0]));
  }

  @Test
  void aPassingRunPrintsTheThresholdsAndExitsZero() throws IOException {
    twoUnits("80", "80");
    Path report = write("mutations.xml", reportOf(9, 1, 4));
    Run r = run(repo.toString(), MODULE, report.toString());
    assertThat(r.code()).isZero();
    assertThat(r.out()).contains("mutation gate: module " + MODULE).contains("mutants in the report: 14").contains("DS-ARRAY-001").contains("90.00%").contains("threshold 80%").contains("OK").contains("mutation gate passed");
    assertThat(r.err()).isEmpty();
  }

  @Test
  void aBelowThresholdRunNamesTheUnitTheScoreAndTheSurvivorsAndExitsTwo() throws IOException {
    twoUnits("80", "80");
    Path report = write("mutations.xml", reportOf(5, 5, 4));
    Run r = run(repo.toString(), MODULE, report.toString());
    assertThat(r.code()).isEqualTo(2);
    assertThat(r.out()).contains("DS-ARRAY-001").contains("50.00%").contains("threshold 80%").contains("BELOW THRESHOLD").contains("SURVIVED p.alpha.Alpha.sum:50 MathMutator");
    assertThat(r.err()).contains("FAIL: 1 unit(s) are below their mutation threshold");
    assertThat(r.out()).doesNotContain("mutation gate passed");
  }

  @Test
  void theSurvivorListIsBoundedAndSaysHowManyAreNotShown() throws IOException {
    twoUnits("80", "80");
    Path report = write("mutations.xml", reportOf(1, 30, 4));
    Run r = run(repo.toString(), MODULE, report.toString());
    assertThat(r.out().lines().filter(l -> l.startsWith("    SURVIVED")).count()).isEqualTo(20);
    assertThat(r.out()).contains("... 10 more");
  }

  @Test
  void aProblemExitsThreeAndSaysTheGateCouldNotDecide() throws IOException {
    twoUnits("80", "80");
    Path report = write("mutations.xml", reportOf(9, 1, 0));
    Run r = run(repo.toString(), MODULE, report.toString());
    assertThat(r.code()).isEqualTo(3);
    assertThat(r.err()).contains("PROBLEM:").contains("DS-ARRAY-002").contains("could not decide").contains("not a pass");
  }

  @Test
  void aMissingOrUnreadableReportExitsThree() throws IOException {
    twoUnits("80", "80");
    Run missing = run(repo.toString(), MODULE, repo.resolve("none.xml").toString());
    assertThat(missing.code()).isEqualTo(3);
    assertThat(missing.err()).contains("FAIL:").contains("no PIT report");
    Run malformed = run(repo.toString(), MODULE, write("m.xml", "<mutations>").toString());
    assertThat(malformed.code()).isEqualTo(3);
  }

  @Test
  void usageErrorsExitOne() throws IOException {
    assertThat(run().code()).isEqualTo(1);
    assertThat(run("a", "b").code()).isEqualTo(1);
    assertThat(run("a", "b", "c", "d").code()).isEqualTo(1);
    assertThat(run("a", "b", "c", "--units").code()).isEqualTo(1);
    assertThat(run().err()).contains("usage");
  }

  @Test
  void theUnitsFlagRestrictsTheRun() throws IOException {
    twoUnits("80", "80");
    Path report = write("mutations.xml", reportOf(9, 1, 0));
    assertThat(run(repo.toString(), MODULE, report.toString(), "--units", "DS-ARRAY-001").code()).isZero();
    assertThat(run(repo.toString(), MODULE, report.toString(), "--units", "DS-ARRAY-001,DS-ARRAY-002").code()).isEqualTo(3);
  }

  @Test
  void emptyEntriesInTheUnitsListAreIgnored() throws IOException {
    twoUnits("80", "80");
    Path report = write("mutations.xml", reportOf(9, 1, 0));
    assertThat(run(repo.toString(), MODULE, report.toString(), "--units", "DS-ARRAY-001,").code()).isZero();
    assertThat(run(repo.toString(), MODULE, report.toString(), "--units", " DS-ARRAY-001 , ,").code()).isZero();
  }

  @Test
  void aCsvReportGivesTheSameVerdictAsTheXmlOne() throws IOException {
    twoUnits("80", "80");
    StringBuilder csv = new StringBuilder();
    for (int i = 0; i < 5; i++) csv.append("Alpha.java,p.alpha.Alpha,org.pitest.mutationtest.engine.gregor.mutators.MathMutator,sum,").append(10 + i).append(",KILLED,p.alpha.AlphaTest.t\n");
    for (int i = 0; i < 5; i++) csv.append("Alpha.java,p.alpha.Alpha,org.pitest.mutationtest.engine.gregor.mutators.MathMutator,sum,").append(50 + i).append(",SURVIVED,none\n");
    for (int i = 0; i < 4; i++) csv.append("Beta.java,p.beta.Beta,org.pitest.mutationtest.engine.gregor.mutators.MathMutator,x,").append(5 + i).append(",KILLED,p.beta.BetaTest.t\n");
    Run r = run(repo.toString(), MODULE, write("mutations.csv", csv.toString()).toString());
    assertThat(r.code()).isEqualTo(2);
    assertThat(r.out()).contains("50.00%").contains("BELOW THRESHOLD");
  }
}

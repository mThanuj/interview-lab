package com.interviewlab.lab.curriculum.grade;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.verify.ExpectedTest;
import com.interviewlab.lab.verify.TestPlanFile;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The command-line side of graded learner tests: the plan of the learner's own tests, the hidden
 * defects, and the graded verdict from the Surefire reports of the runs. What it prints is only what
 * the learner may see.
 */
class GradedCheckTest {

  private static final String MODULE = "modules/m";
  private static final String UNIT = "DS-ARRAY-001";
  private static final String ID1 = "GD-DS-ARRAY-001-01";
  private static final String ID2 = "GD-DS-ARRAY-001-02";
  private static final String PKG = "p.a";
  private static final String CLS = "p.a.MyTest";
  private static final String RUN = "r1";
  private static final String MODE = "learner-verify";

  @TempDir Path repo;

  private int exit;
  private String out;
  private String err;

  private void call(String... args) {
    ByteArrayOutputStream o = new ByteArrayOutputStream();
    ByteArrayOutputStream e = new ByteArrayOutputStream();
    exit = GradedCheck.run(args, new PrintStream(o, true, StandardCharsets.UTF_8), new PrintStream(e, true, StandardCharsets.UTF_8));
    out = o.toString(StandardCharsets.UTF_8);
    err = e.toString(StandardCharsets.UTF_8);
  }

  private void write(Path file, String content) throws IOException {
    Files.createDirectories(file.getParent());
    Files.writeString(file, content);
  }

  private void unit() throws IOException {
    write(
        repo.resolve("curriculum/a/010-one/unit.yaml"),
        """
        schemaVersion: 1
        id: DS-ARRAY-001
        title: Array basics
        domain: data-structures
        level: foundation
        topic: arrays
        subtopic: fundamentals
        order: 10
        prerequisites: []
        objectives:
          - Explain array indexing
        competencies:
          - implementation
        effort: 2h
        exercises: []
        patterns: []
        docs: README.md
        hints: hints/
        assessment: assessment.md
        infrastructure: []
        starter:
          mainRoot: modules/m/src/main/java
          package: p.a
        tests:
          selectors:
            - p.a.PublishedTest
        revision:
          authoredAt: 2026-12-28
          lastReviewed: 2026-12-28
        curriculumVersion: 1
        """);
  }

  private void learnerTest(String name, String body) throws IOException {
    write(
        repo.resolve(MODULE + "/src/test/learner/java/p/a/" + name + ".java"),
        "package p.a;\nimport org.junit.jupiter.api.*;\nclass " + name + " {\n" + body + "\n}\n");
  }

  private void defects() throws IOException {
    write(repo.resolve("reference-solutions/m/src/main/java/p/a/Sample.java"), "package p.a;\nfinal class Sample {}\n");
    Path root = repo.resolve("reference-solutions/m/graded-defects/" + UNIT);
    write(
        root.resolve("defects.yaml"),
        "schemaVersion: 1\nunit: " + UNIT + "\ndefects:\n  - id: " + ID1 + "\n    breaks: \"the total wraps around on overflow\"\n"
            + "  - id: " + ID2 + "\n    breaks: \"zero counts as negative\"\n");
    for (String id : List.of(ID1, ID2)) {
      write(root.resolve(id + "/p/a/Sample.java"), "// GRADED DEFECT " + id + ": hidden\npackage p.a;\nfinal class Sample { String LEAK_TOKEN = \"x\"; }\n");
    }
  }

  // ---- plan

  @Test
  void thePlanListsTheLearnersOwnTestMethodsAndTheirTopLevelClasses() throws IOException {
    unit();
    learnerTest("MyTest", "@Test void a() {}\n@Test void b() {}\n@Nested class Inner { @Test void c() {} }");
    Path plan = repo.resolve("plan.txt");

    call("plan", repo.toString(), UNIT, plan.toString());

    assertThat(exit).isZero();
    assertThat(out.lines().toList()).containsExactly(CLS);
    assertThat(TestPlanFile.read(plan))
        .containsExactlyInAnyOrder(ExpectedTest.single(CLS, "a"), ExpectedTest.single(CLS, "b"), ExpectedTest.single(CLS + "$Inner", "c"));
  }

  @Test
  void noLearnerTestsMeansThereIsNothingToGradeYet() throws IOException {
    unit();
    learnerTest("EmptyHelper", "void helper() {}");

    call("plan", repo.toString(), UNIT, repo.resolve("plan.txt").toString());

    assertThat(exit).isEqualTo(2);
    assertThat(err).contains("not written any tests");
    assertThat(repo.resolve("plan.txt")).doesNotExist();
  }

  @Test
  void anUnknownUnitOrAnUnreadableLearnerTestIsUnverified() throws IOException {
    unit();
    call("plan", repo.toString(), "DS-NOPE-001", repo.resolve("plan.txt").toString());
    assertThat(exit).isEqualTo(4);
    assertThat(err).contains("DS-NOPE-001");

    learnerTest("BrokenTest", "@Test void a( {}");
    call("plan", repo.toString(), UNIT, repo.resolve("plan.txt").toString());
    assertThat(exit).isEqualTo(4);
    assertThat(err).contains("BrokenTest");
  }

  // ---- defects

  @Test
  void theDefectsAreListedWithTheirDirectories() throws IOException {
    defects();

    call("defects", repo.toString(), "m", UNIT);

    assertThat(exit).isZero();
    assertThat(out.lines().map(l -> l.split("\t")[0]).toList()).containsExactly(ID1, ID2);
    assertThat(out).contains(repo.resolve("reference-solutions/m/graded-defects/" + UNIT + "/" + ID1).toString());
  }

  @Test
  void invalidDefectsAreUnverifiedAndNothingIsListed() throws IOException {
    defects();
    Files.delete(repo.resolve("reference-solutions/m/graded-defects/" + UNIT + "/" + ID2 + "/p/a/Sample.java"));

    call("defects", repo.toString(), "m", UNIT);

    assertThat(exit).isEqualTo(4);
    assertThat(out).isEmpty();
    assertThat(err).contains(ID2);
  }

  // ---- grade

  private Path reports(String name, String... cases) throws IOException {
    Path dir = repo.resolve("reports/" + name);
    StringBuilder body = new StringBuilder();
    for (String c : cases) {
      body.append(c);
    }
    write(
        dir.resolve("TEST-" + CLS + ".xml"),
        "<testsuite name=\"" + CLS + "\" tests=\"" + cases.length + "\"><properties><property name=\"lab.run.id\" value=\"" + RUN + "\"/>"
            + "<property name=\"lab.verification.mode\" value=\"" + MODE + "\"/>"
            + "<property name=\"lab.main.source.directory\" value=\"/tree/" + name + "\"/></properties>" + body + "</testsuite>");
    return dir;
  }

  private static String passes(String test) {
    return "<testcase name=\"" + test + "\" classname=\"" + CLS + "\"/>";
  }

  private static String fails(String test) {
    return "<testcase name=\"" + test + "\" classname=\"" + CLS + "\"><failure type=\"x\" message=\"expected: 3 but was: 4 LEAK_TOKEN\"/></testcase>";
  }

  private Path manifest(String... lines) throws IOException {
    Path file = repo.resolve("manifest.tsv");
    Files.writeString(file, String.join("\n", lines) + "\n");
    return file;
  }

  private Path plan() throws IOException {
    Path plan = repo.resolve("plan.txt");
    TestPlanFile.write(plan, List.of(ExpectedTest.single(CLS, "a"), ExpectedTest.single(CLS, "b")));
    return plan;
  }

  private String correct(Path dir, int exit) {
    return String.join("\t", "correct", dir.toString(), RUN, "/tree/" + dir.getFileName(), Integer.toString(exit));
  }

  private String variant(String id, Path dir, int exit) {
    return String.join("\t", "variant", id, dir.toString(), RUN, "/tree/" + dir.getFileName(), Integer.toString(exit));
  }

  private void grade(Path manifest) {
    call("grade", manifest.toString(), repo.resolve("plan.txt").toString(), repo.toString(), "m", UNIT);
  }

  @Test
  void aSuiteThatCatchesEveryDefectPasses() throws IOException {
    defects();
    plan();
    grade(manifest(correct(reports("correct", passes("a"), passes("b")), 0), variant(ID1, reports("d1", fails("a"), passes("b")), 1), variant(ID2, reports("d2", passes("a"), fails("b")), 1)));

    assertThat(exit).isZero();
    assertThat(out).startsWith("GRADED PASSED").contains("caught " + ID1).contains("caught " + ID2);
  }

  @Test
  void aSuiteThatMissesADefectIsToldWhichOneAndWhatItBreaksInWords() throws IOException {
    defects();
    plan();
    grade(manifest(correct(reports("correct", passes("a"), passes("b")), 0), variant(ID1, reports("d1", fails("a"), passes("b")), 1), variant(ID2, reports("d2", passes("a"), passes("b")), 0)));

    assertThat(exit).isEqualTo(2);
    assertThat(out).startsWith("GRADED MISSED").contains("missed " + ID2 + ": zero counts as negative").contains("caught " + ID1);
  }

  @Test
  void aSuiteThatFailsTheCorrectImplementationIsWrongNotStrong() throws IOException {
    defects();
    plan();
    grade(manifest(correct(reports("correct", fails("a"), passes("b")), 1), variant(ID1, reports("d1", fails("a"), fails("b")), 1), variant(ID2, reports("d2", fails("a"), fails("b")), 1)));

    assertThat(exit).isEqualTo(3);
    assertThat(out).startsWith("GRADED WRONG").contains(CLS + "#a").doesNotContain("caught");
  }

  @Test
  void aRunThatDidNotExecuteTheWholeSuiteIsUnverifiedNotACatchOrAMiss() throws IOException {
    defects();
    plan();
    grade(manifest(correct(reports("correct", passes("a"), passes("b")), 0), variant(ID1, reports("d1", fails("a")), 1), variant(ID2, reports("d2", passes("a"), fails("b")), 1)));

    assertThat(exit).isEqualTo(4);
    assertThat(out).startsWith("GRADED UNVERIFIED").contains("could not check " + ID1).contains("caught " + ID2);
  }

  @Test
  void nothingFromTheVariantsOrTheirRunsReachesStandardOutput() throws IOException {
    defects();
    plan();
    grade(manifest(correct(reports("correct", passes("a"), passes("b")), 0), variant(ID1, reports("d1", fails("a"), passes("b")), 1), variant(ID2, reports("d2", passes("a"), passes("b")), 0)));

    assertThat(out).doesNotContain("LEAK_TOKEN").doesNotContain("final class").doesNotContain("expected: 3").doesNotContain("Sample.java");
  }

  @Test
  void invalidDefectsMeanNothingIsGradedAndNothingIsPrintedAboutThem() throws IOException {
    defects();
    plan();
    Files.delete(repo.resolve("reference-solutions/m/graded-defects/" + UNIT + "/" + ID1 + "/p/a/Sample.java"));

    // Every run is a clean catch, so grading the defects anyway would pass the suite.
    grade(manifest(correct(reports("correct", passes("a"), passes("b")), 0), variant(ID1, reports("d1", fails("a"), passes("b")), 1), variant(ID2, reports("d2", passes("a"), fails("b")), 1)));

    assertThat(exit).isEqualTo(4);
    assertThat(out).startsWith("GRADED UNVERIFIED").contains("problem: defect " + ID1 + " has no Java source").doesNotContain("caught").doesNotContain("LEAK_TOKEN");
  }

  @Test
  void aMalformedManifestOrUsageIsRejected() throws IOException {
    defects();
    plan();
    grade(manifest("correct\tonly\tthree"));
    assertThat(exit).isEqualTo(4);
    assertThat(err).contains("manifest.tsv:1");

    grade(manifest(variant(ID1, reports("d1", passes("a"), passes("b")), 0)));
    assertThat(exit).isEqualTo(4);
    assertThat(err).contains("no 'correct' run");

    grade(manifest(correct(reports("correct", passes("a"), passes("b")), 0).replace("\t0", "\tzero")));
    assertThat(exit).isEqualTo(4);
    assertThat(err).contains("exit code");

    call("nonsense");
    assertThat(exit).isEqualTo(1);
    assertThat(err).contains("usage");
  }
}

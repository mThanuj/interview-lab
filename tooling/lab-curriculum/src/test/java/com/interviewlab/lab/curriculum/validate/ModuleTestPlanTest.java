package com.interviewlab.lab.curriculum.validate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.interviewlab.lab.verify.ExpectedTest;
import com.interviewlab.lab.verify.ExpectedTest.Kind;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Independent Review 002, F-007 and F-011: the plan of required tests is read from the test
 * sources method by method, and helper classes are never required to produce a report.
 */
class ModuleTestPlanTest {

  @TempDir Path root;

  private void write(String path, String content) throws IOException {
    Path file = root.resolve(path);
    Files.createDirectories(file.getParent());
    Files.writeString(file, content);
  }

  private static final String T = "org.junit.jupiter.api.Test";

  // ---- F-011: a helper is compiled, not required to run

  @Test
  void aHelperClassWithNoTestMethodsIsNeverRequired() throws IOException {
    write("p/OracleHelper.java", "package p;\nfinal class OracleHelper { static int twice(int x) { return 2 * x; } }\n");
    write("p/Generators.java", "package p;\nclass Generators { int[] ints() { return new int[0]; } @Override public String toString() { return \"g\"; } }\n");
    write("p/Fixtures.java", "package p;\nrecord Fixtures(int a) {}\n");
    write("p/Names.java", "package p;\nenum Names { A, B }\n");
    write("p/Shared.java", "package p;\ninterface Shared { int size(); }\n");
    write("p/RealTest.java", "package p;\n@org.junit.jupiter.api.Tag(\"exercise\")\nclass RealTest { @" + T + " void works() {} }\n");

    List<ExpectedTest> plan = ModuleTestPlan.discover(root, VerificationMode.REFERENCE_VERIFY);

    assertThat(plan).containsExactly(ExpectedTest.single("p.RealTest", "works"));
  }

  @Test
  void aHelperThatLooksLikeATestButHasNoTestMethodsIsAlsoNotRequired() throws IOException {
    write("p/TestSupport.java", "package p;\nclass TestSupport { void check() {} }\n");
    write("p/RealTest.java", "package p;\n@org.junit.jupiter.api.Tag(\"exercise\")\nclass RealTest { @" + T + " void works() {} }\n");
    assertThat(ModuleTestPlan.classesOf(ModuleTestPlan.discover(root, VerificationMode.REFERENCE_VERIFY))).containsExactly("p.RealTest");
  }

  @Test
  void aTestsDirectoryWithOnlyHelpersYieldsAnEmptyPlan() throws IOException {
    write("p/Helper.java", "package p;\nclass Helper {}\n");
    assertThat(ModuleTestPlan.discover(root, VerificationMode.REFERENCE_VERIFY)).isEmpty();
  }

  @Test
  void helperMethodsInsideATestClassAreNotTests() throws IOException {
    write(
        "p/MixedTest.java",
        "package p;\n@org.junit.jupiter.api.Tag(\"exercise\")\nclass MixedTest {\n"
            + "  @" + T + " void real() {}\n  void helper() {}\n  private static int oracle(int x) { return x; }\n"
            + "  @" + T + " private void notRunnable() {}\n  @" + T + " static void alsoNot() {}\n}\n");
    assertThat(ModuleTestPlan.discover(root, VerificationMode.REFERENCE_VERIFY)).containsExactly(ExpectedTest.single("p.MixedTest", "real"));
  }

  // ---- test kinds

  @Test
  void eachKindOfTestMethodGetsItsKind() throws IOException {
    write(
        "p/KindsTest.java",
        "package p;\nimport org.junit.jupiter.api.*;\nimport org.junit.jupiter.params.*;\nimport org.junit.jupiter.params.provider.*;\n"
            + "@Tag(\"exercise\")\nclass KindsTest {\n"
            + "  @Test void plain() {}\n"
            + "  @RepeatedTest(4) void four() {}\n"
            + "  @RepeatedTest(value = 3, name = \"x\") void three() {}\n"
            + "  @RepeatedTest(COUNT) void computed() {}\n"
            + "  static final int COUNT = 2;\n"
            + "  @ParameterizedTest @ValueSource(ints = {1, 2}) void param(int x) {}\n"
            + "  @TestFactory java.util.stream.Stream<DynamicTest> factory() { return java.util.stream.Stream.empty(); }\n"
            + "  @TestTemplate void template() {}\n}\n");
    assertThat(ModuleTestPlan.discover(root, VerificationMode.REFERENCE_VERIFY))
        .containsExactlyInAnyOrder(
            ExpectedTest.single("p.KindsTest", "plain"),
            ExpectedTest.repeated("p.KindsTest", "four", 4),
            ExpectedTest.repeated("p.KindsTest", "three", 3),
            ExpectedTest.dynamic("p.KindsTest", "computed"),
            ExpectedTest.repeated("p.KindsTest", "param", 2),
            ExpectedTest.dynamic("p.KindsTest", "factory"),
            ExpectedTest.dynamic("p.KindsTest", "template"));
  }

  // ---- Independent Review 003, F-016: statically countable parameterized tests are exact

  private List<ExpectedTest> plan(String body) throws IOException {
    write(
        "p/ParamsTest.java",
        "package p;\nimport org.junit.jupiter.api.*;\nimport org.junit.jupiter.params.*;\nimport org.junit.jupiter.params.provider.*;\n"
            + "@Tag(\"exercise\")\nclass ParamsTest {\n  static final int[] VALUES = {1, 2};\n" + body + "\n}\n");
    return ModuleTestPlan.discover(root, VerificationMode.REFERENCE_VERIFY);
  }

  @Test
  void aLiteralValueSourceHasExactlyOneInvocationPerElement() throws IOException {
    assertThat(plan("@ParameterizedTest @ValueSource(strings = {\"a\", \"b\", \"c\"}) void s(String x) {}"))
        .containsExactly(ExpectedTest.repeated("p.ParamsTest", "s", 3));
    assertThat(plan("@ParameterizedTest @ValueSource(ints = 7) void one(int x) {}"))
        .containsExactly(ExpectedTest.repeated("p.ParamsTest", "one", 1));
  }

  @Test
  void aLiteralCsvSourceHasExactlyOneInvocationPerRow() throws IOException {
    assertThat(plan("@ParameterizedTest @CsvSource({\"a,1\", \"b,2\"}) void c(String s, int n) {}"))
        .containsExactly(ExpectedTest.repeated("p.ParamsTest", "c", 2));
    assertThat(plan("@ParameterizedTest @CsvSource(value = {\"a,1\"}, delimiter = ',') void c(String s, int n) {}"))
        .containsExactly(ExpectedTest.repeated("p.ParamsTest", "c", 1));
  }

  @Test
  void parameterizedTestsWhoseInvocationCountCannotBeReadFromTheSourceStayDynamic() throws IOException {
    for (String body :
        List.of(
            "@ParameterizedTest @MethodSource(\"src\") void m(int x) {} static java.util.stream.IntStream src() { return java.util.stream.IntStream.of(1); }",
            "@ParameterizedTest @ValueSource(ints = VALUES) void nonLiteral(int x) {}",
            "@ParameterizedTest @ValueSource(ints = {}) void empty(int x) {}",
            "@ParameterizedTest @ValueSource(ints = {1, 2}) @NullSource void extraSource(Integer x) {}",
            "@ParameterizedTest @ValueSource(ints = {1, 2}) @CsvSource({\"a\"}) void twoSources(int x) {}",
            "@ParameterizedTest @CsvSource(textBlock = \"a,1\\nb,2\") void block(String s, int n) {}",
            "@ParameterizedTest @CsvSource({\"\"}) void blankRow(String s) {}",
            "@ParameterizedTest @EnumSource(java.time.DayOfWeek.class) void enums(java.time.DayOfWeek d) {}",
            "@ParameterizedTest void noSource() {}")) {
      assertThat(plan(body)).as(body).hasSize(1).allSatisfy(t -> assertThat(t.kind()).isEqualTo(Kind.DYNAMIC));
      write("p/ParamsTest.java", "package p;\nclass ParamsTest {}\n");
    }
  }

  @Test
  void aDisabledMethodAndADisabledClassAreStillRequiredSoTheySurfaceAsSkipped() throws IOException {
    write(
        "p/OffTest.java",
        "package p;\n@org.junit.jupiter.api.Tag(\"exercise\")\nclass OffTest {\n  @" + T + " @org.junit.jupiter.api.Disabled void off() {}\n  @" + T + " void on() {}\n}\n");
    write(
        "p/WholeTest.java",
        "package p;\n@org.junit.jupiter.api.Disabled\n@org.junit.jupiter.api.Tag(\"exercise\")\nclass WholeTest { @" + T + " void t() {} }\n");
    assertThat(ModuleTestPlan.discover(root, VerificationMode.REFERENCE_VERIFY))
        .containsExactlyInAnyOrder(
            ExpectedTest.single("p.OffTest", "off"),
            ExpectedTest.single("p.OffTest", "on"),
            ExpectedTest.single("p.WholeTest", "t"));
  }

  // ---- nested classes and tags

  @Test
  void nestedClassesUseTheirBinaryNameAndInheritTheEnclosingTags() throws IOException {
    write(
        "p/OuterTest.java",
        "package p;\nimport org.junit.jupiter.api.*;\n@Tag(\"exercise\")\nclass OuterTest {\n"
            + "  @Test void top() {}\n"
            + "  @Nested class Inner { @Test void deep() {}\n    @Nested class Deeper { @Test void deepest() {} } }\n"
            + "  static class NotNested { @Test void ignored() {} }\n}\n");
    assertThat(ModuleTestPlan.discover(root, VerificationMode.REFERENCE_VERIFY))
        .containsExactlyInAnyOrder(
            ExpectedTest.single("p.OuterTest", "top"),
            ExpectedTest.single("p.OuterTest$Inner", "deep"),
            ExpectedTest.single("p.OuterTest$Inner$Deeper", "deepest"));
  }

  @Test
  void tagsOnAMethodSelectItIndependentlyOfItsClass() throws IOException {
    write(
        "p/TierTest.java",
        "package p;\nimport org.junit.jupiter.api.*;\n@Tag(\"exercise\")\nclass TierTest {\n"
            + "  @Test void quick() {}\n"
            + "  @Test @Tag(\"full\") void full() {}\n"
            + "  @Test @Tag(\"stress\") void stress() {}\n}\n");
    assertThat(ModuleTestPlan.discover(root, VerificationMode.LEARNER_QUICK)).containsExactly(ExpectedTest.single("p.TierTest", "quick"));
    assertThat(ModuleTestPlan.discover(root, VerificationMode.LEARNER_VERIFY))
        .containsExactlyInAnyOrder(ExpectedTest.single("p.TierTest", "quick"), ExpectedTest.single("p.TierTest", "full"));
    assertThat(ModuleTestPlan.discover(root, VerificationMode.LEARNER_STRESS)).containsExactly(ExpectedTest.single("p.TierTest", "stress"));
    assertThat(ModuleTestPlan.discover(root, VerificationMode.REFERENCE_VERIFY)).hasSize(3);
  }

  @Test
  void untaggedTestsRunInLearnerVerifyOnly() throws IOException {
    write("p/MineTest.java", "package p;\nclass MineTest { @" + T + " void mine() {} }\n");
    assertThat(ModuleTestPlan.discover(root, VerificationMode.LEARNER_VERIFY)).containsExactly(ExpectedTest.single("p.MineTest", "mine"));
    assertThat(ModuleTestPlan.discover(root, VerificationMode.LEARNER_QUICK)).isEmpty();
    assertThat(ModuleTestPlan.discover(root, VerificationMode.REFERENCE_VERIFY)).isEmpty();
  }

  @Test
  void aSecondTopLevelClassInTheSameFileIsPlannedToo() throws IOException {
    write(
        "p/TwoTest.java",
        "package p;\n@org.junit.jupiter.api.Tag(\"exercise\")\nclass TwoTest { @" + T + " void one() {} }\n"
            + "@org.junit.jupiter.api.Tag(\"exercise\")\nclass SecondTest { @" + T + " void two() {} }\n");
    assertThat(ModuleTestPlan.discover(root, VerificationMode.REFERENCE_VERIFY))
        .containsExactlyInAnyOrder(ExpectedTest.single("p.TwoTest", "one"), ExpectedTest.single("p.SecondTest", "two"));
  }

  // ---- constructs the parser cannot resolve are rejected, not guessed

  @Test
  void anOverloadedTestMethodNameIsRejected() throws IOException {
    write("p/OverTest.java", "package p;\nclass OverTest { @" + T + " void t() {}\n @" + T + " void t(org.junit.jupiter.api.TestInfo i) {} }\n");
    assertThatThrownBy(() -> ModuleTestPlan.discover(root, VerificationMode.REFERENCE_VERIFY))
        .isInstanceOf(IOException.class)
        .hasMessageContaining("overloaded");
  }

  @Test
  void aTestClassThatExtendsAnotherTypeIsRejectedBecauseInheritedTestsAreInvisible() throws IOException {
    write("p/BaseTest.java", "package p;\nabstract class BaseTest { @" + T + " void inherited() {} }\n");
    write("p/ChildTest.java", "package p;\nclass ChildTest extends BaseTest { @" + T + " void own() {} }\n");
    assertThatThrownBy(() -> ModuleTestPlan.discover(root, VerificationMode.REFERENCE_VERIFY))
        .isInstanceOf(IOException.class)
        .hasMessageContaining("ChildTest")
        .hasMessageContaining("inherit");
  }

  @Test
  void aTestNamedClassThatExtendsAnotherTypeIsRejectedEvenWithNoOwnTests() throws IOException {
    write("p/BaseTest.java", "package p;\nabstract class BaseTest { @" + T + " void inherited() {} }\n");
    write("p/EmptyChildTest.java", "package p;\nclass EmptyChildTest extends BaseTest {}\n");
    assertThatThrownBy(() -> ModuleTestPlan.discover(root, VerificationMode.REFERENCE_VERIFY)).isInstanceOf(IOException.class);
  }

  @Test
  void aHelperThatExtendsOrImplementsSomethingIsFine() throws IOException {
    write("p/Gen.java", "package p;\nclass Gen extends java.util.Random implements java.io.Serializable {}\n");
    assertThat(ModuleTestPlan.discover(root, VerificationMode.REFERENCE_VERIFY)).isEmpty();
  }

  @Test
  void theTagsContainerAnnotationIsRejectedSoNoTagIsMissed() throws IOException {
    write("p/TagsTest.java", "package p;\nimport org.junit.jupiter.api.*;\nclass TagsTest { @Test @Tags({@Tag(\"a\"), @Tag(\"b\")}) void t() {} }\n");
    assertThatThrownBy(() -> ModuleTestPlan.discover(root, VerificationMode.REFERENCE_VERIFY)).isInstanceOf(IOException.class);
  }

  @Test
  void aSourceThatDoesNotParseIsAnError() throws IOException {
    write("p/BrokenTest.java", "package p;\nclass BrokenTest { void ( }\n");
    assertThatThrownBy(() -> ModuleTestPlan.discover(root, VerificationMode.REFERENCE_VERIFY)).isInstanceOf(IOException.class);
  }

  // ---- the real module: the plan equals what Maven runs

  private static Path repoRoot() {
    Path dir = Path.of("").toAbsolutePath();
    while (dir != null && !Files.isDirectory(dir.resolve("modules"))) {
      dir = dir.getParent();
    }
    return dir;
  }

  private static Path realTests() {
    return repoRoot().resolve("modules/020-data-structures/src/test/java");
  }

  @Test
  void theRealModulePlansMatchTheCountsMavenReportsForEachProfile() throws IOException {
    // Counts observed from real Maven runs (Review 001 evidence): reference 63, learner-verify 58,
    // learner-quick 46, learner-stress 5. The five jqwik properties (ADR-0014, tagged full) add 5 to
    // reference and learner-verify and nothing to quick or stress: 68, 63, 46, 5. The exhaustive
    // null-and-ragged-row test of DS-ARRAY-002 (gate G6, tagged full) adds one more to each of the
    // first two: 69, 64, 46, 5.
    assertThat(ModuleTestPlan.discover(realTests(), VerificationMode.REFERENCE_VERIFY)).hasSize(69);
    assertThat(ModuleTestPlan.discover(realTests(), VerificationMode.LEARNER_VERIFY)).hasSize(64);
    assertThat(ModuleTestPlan.discover(realTests(), VerificationMode.LEARNER_QUICK)).hasSize(46);
    assertThat(ModuleTestPlan.discover(realTests(), VerificationMode.LEARNER_STRESS)).hasSize(5);
  }

  @Test
  void theRealModuleHelperIsCompiledButNeverRequired() throws IOException {
    Path helper = realTests().resolve("com/interviewlab/datastructures/support/Matrices.java");
    assertThat(helper).as("the regression fixture: a real non-test helper in the test tree").exists();
    List<ExpectedTest> plan = ModuleTestPlan.discover(realTests(), VerificationMode.REFERENCE_VERIFY);
    assertThat(ModuleTestPlan.classesOf(plan)).noneMatch(c -> c.endsWith(".Matrices"));
    assertThat(ModuleTestPlan.classesOf(plan)).hasSize(8);
  }

  @Test
  void everyKindInTheRealModuleIsAPlainTestOrAPropertyWithFixedTries() throws IOException {
    assertThat(ModuleTestPlan.discover(realTests(), VerificationMode.REFERENCE_VERIFY))
        .allMatch(t -> t.kind() == Kind.SINGLE || (t.kind() == Kind.PROPERTY && t.invocations() == 1000));
  }
}

package com.interviewlab.lab.curriculum.integrity;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.integrity.CodeSampleChecker.Diag;
import com.interviewlab.lab.curriculum.integrity.CodeSampleChecker.Mode;
import com.interviewlab.lab.curriculum.integrity.CodeSampleChecker.Tag;
import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * The code samples of the published Markdown compile, or say why they do not (ADR-0014). Fixtures
 * hold a broken sample, and the check must fail naming the file and the line.
 */
@Timeout(value = 120, unit = java.util.concurrent.TimeUnit.SECONDS)
class CodeSampleCheckerTest {

  @TempDir Path repo;

  private Path write(String path, String content) throws IOException {
    Path file = repo.resolve(path);
    Files.createDirectories(file.getParent());
    Files.writeString(file, content);
    return file;
  }

  private List<Violation> check(String markdown) throws IOException {
    return CodeSampleChecker.checkFile(write("docs/page.md", markdown));
  }

  private static String fence(String info, String... lines) {
    return "```" + info + "\n" + String.join("\n", lines) + "\n```\n";
  }

  private static final String UNIT = "public class Hello {\n  public static void main(String[] args) { System.out.println(\"hi\"); }\n}";

  // ---- complete compilation units

  @Test
  void aCompleteUnitThatCompilesIsAccepted() throws IOException {
    assertThat(check("# Doc\n\n" + fence("java", UNIT))).isEmpty();
  }

  @Test
  void aUnitWithAPackageAndImportsAndModernFeaturesCompiles() throws IOException {
    String modern =
        "package demo.shapes;\nimport java.util.*;\n"
            + "sealed interface Shape permits Circle, Square {}\nrecord Circle(double r) implements Shape {}\nrecord Square(double s) implements Shape {}\n"
            + "public final class Areas {\n  static double area(Shape shape) {\n    return switch (shape) {\n      case Circle c -> Math.PI * c.r() * c.r();\n      case Square s -> s.s() * s.s();\n    };\n  }\n}";

    assertThat(check(fence("java", modern))).isEmpty();
  }

  @Test
  void aBrokenUnitFailsNamingTheFileAndTheLineInTheMarkdown() throws IOException {
    Path file = write("docs/page.md", "# Doc\n\ntext\n\n```java\npublic class Hello {\n  void run() { undefinedMethod(); }\n}\n```\n");

    List<Violation> found = CodeSampleChecker.checkFile(file);

    assertThat(found).singleElement().satisfies(v -> {
      assertThat(v.code()).isEqualTo("BROKEN_CODE_SAMPLE");
      assertThat(v.file()).isEqualTo(file);
      assertThat(v.message()).startsWith("line 7:").contains("undefinedMethod");
    });
  }

  @Test
  void aSecondErrorIsReportedAtItsOwnLine() throws IOException {
    List<Violation> found = check("```java\nclass A {\n  int a = \"x\";\n  int b = \"y\";\n}\n```\n");

    assertThat(found).extracting(Violation::message).anyMatch(m -> m.startsWith("line 3:")).anyMatch(m -> m.startsWith("line 4:"));
  }

  @Test
  void aPlainFenceOfStatementsIsNotACompilationUnitSoItMustBeTagged() throws IOException {
    List<Violation> found = check(fence("java", "int x = 1;", "System.out.println(x);"));

    assertThat(found).isNotEmpty().allMatch(v -> v.code().equals("BROKEN_CODE_SAMPLE"));
  }

  @Test
  void aSampleSeesTheJdkAndNothingElseWhateverTheCallersClassPath() throws IOException {
    // JUnit is on this test's class path; the check's class path is empty.
    List<Violation> found = check(fence("java", "import org.junit.jupiter.api.Test;", "class T { @Test void t() {} }"));

    assertThat(found).isNotEmpty().anyMatch(v -> v.message().contains("org.junit"));
  }

  @Test
  void aPublicTypeNamesTheFileSoItDoesNotNeedToBeCalledSample() throws IOException {
    assertThat(check(fence("java", "public interface Greeter { String greet(String name); }"))).isEmpty();
    assertThat(check(fence("java", "public record Point(int x, int y) {}"))).isEmpty();
    assertThat(check(fence("java", "public enum Color { RED }"))).isEmpty();
    assertThat(check(fence("java", "interface NotPublic { }"))).isEmpty();
  }

  // ---- snippets and members

  @Test
  void aSnippetIsWrappedInTheDocumentedHarnessAndCompiled() throws IOException {
    String snippet = fence("java snippet", "List<Integer> numbers = new ArrayList<>(List.of(3, 1, 2));", "Collections.sort(numbers);", "Map<String, Integer> counts = new HashMap<>();", "counts.merge(\"a\", 1, Integer::sum);");

    assertThat(check(snippet)).isEmpty();
  }

  @Test
  void aSnippetMayThrowCheckedExceptionsBecauseTheHarnessMethodDeclaresThrowable() throws IOException {
    assertThat(check(fence("java snippet", "Thread.sleep(1);", "var text = Files.readString(Path.of(\"x\"));"))).isEmpty();
  }

  @Test
  void aBrokenSnippetIsReportedAtItsOwnLineNotTheHarnessLine() throws IOException {
    List<Violation> found = check("intro\n\n" + fence("java snippet", "int ok = 1;", "int bad = \"text\";"));

    assertThat(found).singleElement().satisfies(v -> assertThat(v.message()).startsWith("line 5:"));
  }

  @Test
  void membersAreWrappedInAClassBody() throws IOException {
    String members = fence("java members", "private final Map<String, Integer> counts = new HashMap<>();", "int total() {", "  return counts.values().stream().mapToInt(Integer::intValue).sum();", "}");

    assertThat(check(members)).isEmpty();
  }

  @Test
  void aBrokenMembersBlockIsReportedAtItsOwnLine() throws IOException {
    List<Violation> found = check(fence("java members", "int good() { return 1; }", "int bad() { return missing; }"));

    assertThat(found).singleElement().satisfies(v -> assertThat(v.message()).startsWith("line 3:").contains("missing"));
  }

  @Test
  void statementsAreNotMembersAndMembersAreNotStatements() throws IOException {
    assertThat(check(fence("java members", "int x = 1;", "System.out.println(x);"))).isNotEmpty();
    assertThat(check(fence("java snippet", "int total() { return 1; }", "public static int other() { return 2; }"))).isNotEmpty();
  }

  // ---- no-compile, and the checks on the tag itself

  @Test
  void aDeliberatelyBrokenSampleWithAReasonIsAccepted() throws IOException {
    assertThat(check(fence("java no-compile=\"pseudo-code: the method body is elided\"", "int sum(int[] values) { ... }"))).isEmpty();
    assertThat(check(fence("java snippet no-compile=\"shows the error the compiler reports\"", "int x = \"text\";"))).isEmpty();
  }

  @Test
  void noCompileWithoutAReasonFails() throws IOException {
    for (String info : new String[] {"java no-compile", "java no-compile=\"\"", "java no-compile=\"   \""}) {
      List<Violation> found = check(fence(info, "this is not java"));

      assertThat(found).as(info).singleElement().satisfies(v -> {
        assertThat(v.code()).isEqualTo("INVALID_SAMPLE_TAG");
        assertThat(v.message()).startsWith("line 1:").contains("reason");
      });
    }
  }

  @Test
  void aNoCompileTagOnASampleThatCompilesIsStale() throws IOException {
    List<Violation> found = check(fence("java no-compile=\"was broken once\"", UNIT));

    assertThat(found).singleElement().satisfies(v -> {
      assertThat(v.code()).isEqualTo("STALE_SAMPLE_TAG");
      assertThat(v.message()).contains("was broken once").contains("compiles");
    });
  }

  @Test
  void theNoCompileCheckUsesTheInterpretationTheOtherTagGives() throws IOException {
    // As a unit this statement does not compile, as a snippet it does: with the snippet tag the no-compile tag is stale.
    assertThat(check(fence("java snippet no-compile=\"x\"", "int x = 1;"))).singleElement().satisfies(v -> assertThat(v.code()).isEqualTo("STALE_SAMPLE_TAG"));
    assertThat(check(fence("java no-compile=\"x\"", "int x = 1;"))).isEmpty();
  }

  @Test
  void anUnreadableInfoStringIsAnInvalidTag() throws IOException {
    for (String info : new String[] {"java snipet", "java snippet members", "java snippet snippet", "java snippet=\"yes\"", "java no-compile=\"a\" no-compile=\"b\"", "java =oops", "java snippet !!"}) {
      assertThat(check(fence(info, "int x;"))).as(info).isNotEmpty().allMatch(v -> v.code().equals("INVALID_SAMPLE_TAG"));
    }
  }

  @Test
  void theTagParserReportsTheModeTheReasonAndEveryProblem() {
    Tag tag = CodeSampleChecker.parseTag("java members no-compile=\"a reason, with words\"");

    assertThat(tag.mode()).isEqualTo(Mode.MEMBERS);
    assertThat(tag.noCompileReason()).isEqualTo("a reason, with words");
    assertThat(tag.problems()).isEmpty();
    assertThat(CodeSampleChecker.parseTag("java").mode()).isEqualTo(Mode.UNIT);
    assertThat(CodeSampleChecker.parseTag("java snippet").mode()).isEqualTo(Mode.SNIPPET);
    assertThat(CodeSampleChecker.parseTag("java bogus").problems()).singleElement().asString().contains("unknown attribute bogus");
  }

  // ---- which fences are checked

  @Test
  void onlyJavaFencesAreChecked() throws IOException {
    String other = fence("text", "not java at all {{") + fence("xml", "<a><b></a>") + fence("javascript", "let x = ;") + fence("", "nothing") + fence("jav", "x");

    assertThat(check(other)).isEmpty();
  }

  @Test
  void theLanguageNameIsMatchedIgnoringCaseSoASampleIsNotMissedForItsSpelling() throws IOException {
    assertThat(check(fence("Java", "int x = \"text\";"))).isNotEmpty();
    assertThat(check(fence("JAVA snippet", "int x = \"text\";"))).isNotEmpty();
  }

  @Test
  void tildeIndentedAndQuotedFencesAreChecked() throws IOException {
    assertThat(check("~~~java\nint x = \"t\";\n~~~\n")).isNotEmpty();
    assertThat(check("1. step\n\n    ```java snippet\n    int x = \"t\";\n    ```\n")).isNotEmpty();
    assertThat(check("> ```java snippet\n> int x = \"t\";\n> ```\n")).isNotEmpty();
    assertThat(check("1. step\n\n    ```java snippet\n    int x = 1;\n    ```\n")).isEmpty();
  }

  @Test
  void anUnclosedJavaFenceIsReportedAndNotCompiled() throws IOException {
    List<Violation> found = check("text\n\n```java\nint x = 1;\n");

    assertThat(found).singleElement().satisfies(v -> {
      assertThat(v.code()).isEqualTo("UNCLOSED_FENCE");
      assertThat(v.message()).startsWith("line 3:");
    });
  }

  @Test
  void aSampleOverTheLineLimitIsRefusedNotCompiled() throws IOException {
    String[] lines = new String[CodeSampleChecker.MAX_SAMPLE_LINES + 1];
    java.util.Arrays.fill(lines, "// filler");

    assertThat(check(fence("java", lines))).singleElement().satisfies(v -> assertThat(v.code()).isEqualTo("SAMPLE_TOO_LARGE"));
    assertThat(check(fence("java", java.util.Arrays.copyOf(lines, CodeSampleChecker.MAX_SAMPLE_LINES)))).isEmpty();
  }

  @Test
  void aFileOverTheSizeLimitIsReportedAndItsSamplesAreNotRead() throws IOException {
    Path big = write("docs/big.md", "```java snippet\nthis is not java\n```\n" + "x".repeat(CodeSampleChecker.MAX_FILE_BYTES));

    assertThat(CodeSampleChecker.checkFile(big)).singleElement().satisfies(v -> assertThat(v.code()).isEqualTo("SAMPLE_TOO_LARGE"));
  }

  @Test
  void aBrokenSampleIsReportedWithAtMostThreeErrorsNotAllOfThem() throws IOException {
    String[] statements = new String[8];
    for (int i = 0; i < statements.length; i++) {
      statements[i] = "int a" + i + " = \"text\";";
    }

    assertThat(check(fence("java snippet", statements))).hasSize(3).allSatisfy(v -> assertThat(v.code()).isEqualTo("BROKEN_CODE_SAMPLE"));
  }

  @Test
  void compilerNotesAndWarningsAreNotErrors() throws IOException {
    // Raw types and a deprecated-for-removal constructor draw notes and warnings, not errors.
    assertThat(check(fence("java snippet", "List raw = new ArrayList();", "raw.add(1);", "Integer boxed = new Integer(5);"))).isEmpty();
  }

  @Test
  void aFileThatIsNotUtf8IsReportedNotCrashedOn() throws IOException {
    Path file = repo.resolve("docs/binary.md");
    Files.createDirectories(file.getParent());
    Files.write(file, new byte[] {'`', '`', '`', 'j', (byte) 0xC3, (byte) 0x28, '\n'});

    assertThat(CodeSampleChecker.checkFile(file)).singleElement().satisfies(v -> assertThat(v.message()).contains("UTF-8"));
  }

  @Test
  void windowsLineEndingsAreFine() throws IOException {
    assertThat(check("```java snippet\r\nint x = 1;\r\n```\r\n")).isEmpty();
  }

  // ---- the time bound

  @Test
  void aCompilationThatTakesTooLongIsReportedAsATimeoutNotAHang() throws IOException {
    CodeSampleChecker slow =
        new CodeSampleChecker(
            (name, source) -> {
              try {
                Thread.sleep(30_000);
              } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
              }
              return List.<Diag>of();
            },
            200);
    Path file = write("docs/slow.md", fence("java", UNIT));

    long start = System.nanoTime();
    List<Violation> found = slow.checkMarkdown(file);

    assertThat(found).singleElement().satisfies(v -> assertThat(v.code()).isEqualTo("SAMPLE_CHECK_TIMEOUT"));
    assertThat((System.nanoTime() - start) / 1_000_000).as("returned long before the compiler would have").isLessThan(20_000);
  }

  @Test
  void aCompilerThatFailsOutrightIsReportedWithTheSampleLine() throws IOException {
    CodeSampleChecker broken = new CodeSampleChecker((name, source) -> { throw new IOException("no compiler"); }, 5_000);

    List<Violation> found = broken.checkMarkdown(write("docs/x.md", "a\n\n" + fence("java", UNIT)));

    assertThat(found).singleElement().satisfies(v -> assertThat(v.message()).startsWith("line 3:").contains("no compiler"));
  }

  // ---- which files

  @Test
  void thePublishedMarkdownIsCheckedAndHintsTemplatesAndOtherFilesAreNot() throws IOException {
    String broken = fence("java", "this is broken");
    write("README.md", broken);
    write("CONTRIBUTING.md", broken);
    write("curriculum/README.md", broken);
    write("curriculum/020-ds/010-foundation/010-arrays/010-u/README.md", broken);
    write("curriculum/020-ds/010-foundation/010-arrays/010-u/assessment.md", broken);
    write("docs/guide/deep/page.md", broken);
    write("curriculum/020-ds/010-foundation/010-arrays/010-u/hints/1.md", broken);
    write("curriculum/_templates/unit/README.md", broken);
    write("modules/m/README.md", broken);
    write("reference-solutions/m/NOTES.md", broken);
    write("docs/target/generated.md", broken);
    write("notes.txt", broken);

    List<String> files = CodeSampleChecker.files(repo).stream().map(p -> repo.relativize(p).toString()).toList();

    assertThat(files)
        .containsExactly(
            "CONTRIBUTING.md", "README.md", "curriculum/020-ds/010-foundation/010-arrays/010-u/README.md",
            "curriculum/020-ds/010-foundation/010-arrays/010-u/assessment.md", "curriculum/README.md", "docs/guide/deep/page.md");
    assertThat(CodeSampleChecker.check(repo)).hasSize(6);
  }

  @Test
  void aRepositoryWithNoMarkdownHasNothingToCheck() throws IOException {
    assertThat(CodeSampleChecker.check(repo)).isEmpty();
  }

  // ---- the repository itself

  private static Path repoRoot() {
    Path dir = Path.of("").toAbsolutePath();
    while (dir != null && !(Files.isDirectory(dir.resolve("curriculum")) && Files.isDirectory(dir.resolve("modules")))) {
      dir = dir.getParent();
    }
    return dir;
  }

  @Test
  void everyJavaSampleInThePublishedMarkdownOfThisRepositoryCompilesOrSaysWhyNot() throws IOException {
    assertThat(CodeSampleChecker.check(repoRoot())).as("broken or untagged code samples").isEmpty();
  }
}

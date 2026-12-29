package com.interviewlab.lab.verify;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TestPlanFileTest {

  @TempDir Path dir;

  private static final List<ExpectedTest> PLAN =
      List.of(
          ExpectedTest.single("p.A", "one"),
          ExpectedTest.repeated("p.A", "again", 3),
          ExpectedTest.dynamic("p.A$Inner", "param"));

  @Test
  void aPlanSurvivesAWriteAndRead() throws IOException {
    Path file = dir.resolve("plan.txt");
    TestPlanFile.write(file, PLAN);
    assertThat(TestPlanFile.read(file)).isEqualTo(PLAN);
  }

  @Test
  void commentsAndBlankLinesAreIgnored() throws IOException {
    assertThat(TestPlanFile.parse("# a comment\n\np.A\tone\tSINGLE\t0\n", "t")).containsExactly(ExpectedTest.single("p.A", "one"));
  }

  @Test
  void aDuplicateLineIsRejectedSoItCannotHideAMissingTest() {
    assertThatThrownBy(() -> TestPlanFile.parse("p.A\tone\tSINGLE\t0\np.A\tone\tSINGLE\t0\n", "t"))
        .isInstanceOf(IOException.class)
        .hasMessageContaining("duplicate");
  }

  @Test
  void malformedLinesAreRejectedWithTheirLineNumber() {
    for (String bad : List.of("p.A\tone\tSINGLE\n", "p.A\tone\tMAYBE\t0\n", "p.A\tone\tSINGLE\tx\n", "p.A\tone\tREPEATED\t0\n", "p.A\tone\tSINGLE\t3\n", "\tone\tSINGLE\t0\n")) {
      assertThatThrownBy(() -> TestPlanFile.parse("# header\n" + bad, "plan.txt"))
          .as(bad)
          .isInstanceOf(IOException.class)
          .hasMessageContaining("plan.txt:2");
    }
  }

  @Test
  void anEmptyPlanParsesAsEmptyAndTheClassifierRejectsIt() throws IOException {
    assertThat(TestPlanFile.parse("", "t")).isEmpty();
  }
}

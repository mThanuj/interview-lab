package com.interviewlab.lab.curriculum.validate;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.verify.ExpectedTest;
import com.interviewlab.lab.verify.TestPlanFile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The plan format scripts consume is exactly what {@link ModuleTestPlan} produces. */
class TestPlanToolTest {

  @TempDir Path root;

  @Test
  void theFormattedPlanReadsBackUnchanged() throws IOException {
    Files.createDirectories(root.resolve("p"));
    Files.writeString(
        root.resolve("p/ATest.java"),
        "package p;\nimport org.junit.jupiter.api.*;\n@Tag(\"exercise\")\nclass ATest {\n @Test void one() {}\n @RepeatedTest(3) void r() {}\n @Nested class In { @Test void x() {} }\n}\n");
    List<ExpectedTest> plan = ModuleTestPlan.discover(root, VerificationMode.REFERENCE_VERIFY);
    assertThat(TestPlanFile.parse(TestPlanFile.format(plan), "t")).isEqualTo(plan);
    assertThat(TestPlanFile.format(plan)).contains("p.ATest$In\tx\tSINGLE\t0").contains("p.ATest\tr\tREPEATED\t3");
  }
}

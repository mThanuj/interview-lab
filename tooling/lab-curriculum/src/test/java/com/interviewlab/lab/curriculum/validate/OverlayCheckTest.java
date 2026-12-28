package com.interviewlab.lab.curriculum.validate;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OverlayCheckTest {

  private static final String STARTER = "modules/020-data-structures/src/main/java";
  private static final String OVERLAY = "reference-solutions/020-data-structures/src/main/java";

  @TempDir Path repo;

  private static String unitYaml() {
    return CurriculumValidatorTest.yaml("DS-ARRAY-001", 10, "[]")
        + "starter:\n  mainRoot: "
        + STARTER
        + "\n  package: com.interviewlab.datastructures\n"
        + "reference:\n  overlay: "
        + OVERLAY
        + "\n  required: true\n";
  }

  private void writeUnit() throws IOException {
    Path dir =
        repo.resolve(
            "curriculum/010-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics");
    Files.createDirectories(dir.resolve("hints"));
    Files.writeString(dir.resolve("unit.yaml"), unitYaml());
    Files.writeString(dir.resolve("README.md"), "# Array basics\n");
    Files.writeString(dir.resolve("assessment.md"), "# Assessment\n");
    for (int i = 1; i <= 5; i++) {
      Files.writeString(dir.resolve("hints/" + i + ".md"), "Hint " + i + "\n");
    }
  }

  private void writeJava(String root, String relative) throws IOException {
    Path file = repo.resolve(root).resolve(relative);
    Files.createDirectories(file.getParent());
    Files.writeString(file, "package x;\n");
  }

  private List<Violation> mismatches() throws IOException {
    return CurriculumValidator.validate(repo).stream()
        .filter(v -> v.code().equals("OVERLAY_MISMATCH"))
        .toList();
  }

  @Test
  void matchingOverlayHasNoMismatch() throws IOException {
    writeUnit();
    writeJava(STARTER, "com/interviewlab/ArrayBasics.java");
    writeJava(OVERLAY, "com/interviewlab/ArrayBasics.java");

    assertThat(mismatches()).isEmpty();
  }

  @Test
  void missingOverlayFileIsReported() throws IOException {
    writeUnit();
    writeJava(STARTER, "com/interviewlab/ArrayBasics.java");
    writeJava(STARTER, "com/interviewlab/ArrayTraversal.java");
    writeJava(OVERLAY, "com/interviewlab/ArrayBasics.java");

    assertThat(mismatches()).hasSize(1);
    assertThat(mismatches().get(0).message()).contains("ArrayTraversal.java");
  }

  @Test
  void extraOverlayFileIsReported() throws IOException {
    writeUnit();
    writeJava(STARTER, "com/interviewlab/ArrayBasics.java");
    writeJava(OVERLAY, "com/interviewlab/ArrayBasics.java");
    writeJava(OVERLAY, "com/interviewlab/Helper.java");

    assertThat(mismatches()).hasSize(1);
    assertThat(mismatches().get(0).message()).contains("Helper.java");
  }
}

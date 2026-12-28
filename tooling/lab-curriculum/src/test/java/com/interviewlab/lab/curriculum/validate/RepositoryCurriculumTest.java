package com.interviewlab.lab.curriculum.validate;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Validates the real curriculum in this repository. */
class RepositoryCurriculumTest {

  @Test
  void repositoryCurriculumHasNoViolations() throws IOException {
    assertThat(CurriculumValidator.validate(RepositoryRoot.find()))
        .as("curriculum violations")
        .isEmpty();
  }
}

/** Finds the repository root: the outermost ancestor of the working directory with a pom.xml. */
final class RepositoryRoot {

  private RepositoryRoot() {}

  static Path find() {
    Path root = null;
    for (Path p = Path.of("").toAbsolutePath(); p != null; p = p.getParent()) {
      if (Files.exists(p.resolve("pom.xml"))) {
        root = p;
      }
    }
    assertThat(root).as("repository root (a directory with pom.xml)").isNotNull();
    return root;
  }
}

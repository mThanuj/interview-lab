package com.interviewlab.lab.curriculum.integrity;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.integrity.NonPublicHostScanner.Finding;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Runs the default non-public-host scan over the whole repository. */
class RepositoryIntegrityTest {

  @Test
  void repositoryContainsNoNonPublicHostReferences() throws IOException {
    Path repo = findRepositoryRoot();

    List<Finding> findings = NonPublicHostScanner.defaults().scan(repo);

    assertThat(findings)
        .as("non-public host references found under %s", repo)
        .isEmpty();
  }

  /** The outermost ancestor that contains a pom.xml is the repository root. */
  private static Path findRepositoryRoot() {
    Path dir = Path.of("").toAbsolutePath();
    Path root = null;
    for (Path p = dir; p != null; p = p.getParent()) {
      if (Files.exists(p.resolve("pom.xml"))) {
        root = p;
      }
    }
    assertThat(root).as("repository root (a directory with pom.xml) above %s", dir).isNotNull();
    return root;
  }
}

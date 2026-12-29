package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Finds the checkout the tests run in. It is the nearest ancestor of the working directory that holds
 * both a {@code pom.xml} and a {@code curriculum} directory, so a work tree nested inside another
 * checkout (an agent's, for example) is the repository, not the checkout around it.
 */
final class RealRepository {

  private RealRepository() {}

  static Path root() {
    for (Path p = Path.of("").toAbsolutePath(); p != null; p = p.getParent()) {
      if (Files.exists(p.resolve("pom.xml")) && Files.isDirectory(p.resolve("curriculum"))) {
        return p;
      }
    }
    throw new AssertionError("no repository root (a directory with pom.xml and curriculum/) above " + Path.of("").toAbsolutePath());
  }
}

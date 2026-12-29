package com.interviewlab.lab.docs;

import com.interviewlab.lab.curriculum.load.UnitLoader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

/**
 * A small repository on disk for tests. Everything written through {@link #write} is "tracked";
 * {@link #untracked} writes a file that exists but is not in git's index. Unit metadata is written
 * as a complete, valid {@code unit.yaml}, because {@link UnitLoader} rejects unknown or missing fields.
 */
final class RepoFixture {

  private final Path root;
  private final Set<String> tracked = new TreeSet<>();

  private RepoFixture(Path root) {
    this.root = root;
  }

  static RepoFixture create(Path root) throws IOException {
    RepoFixture fixture = new RepoFixture(root);
    Files.createDirectories(root);
    fixture.write("README.md", "# Fixture\n\nThe start page.\n");
    return fixture;
  }

  Path root() {
    return root;
  }

  RepoFixture write(String repoPath, String content) throws IOException {
    put(repoPath, content);
    tracked.add(repoPath);
    return this;
  }

  RepoFixture untracked(String repoPath, String content) throws IOException {
    put(repoPath, content);
    return this;
  }

  private void put(String repoPath, String content) throws IOException {
    Path file = root.resolve(repoPath);
    Files.createDirectories(file.getParent());
    Files.writeString(file, content, StandardCharsets.UTF_8);
  }

  /** A unit with a README and an assessment; {@code hintsDir} is what {@code unit.yaml} declares, such as {@code hints/}. */
  RepoFixture unit(String id, String dirUnderCurriculum, String hintsDir, String... prerequisites) throws IOException {
    String dir = "curriculum/" + dirUnderCurriculum;
    String prereq = prerequisites.length == 0 ? "[]" : "\n" + String.join("\n", java.util.Arrays.stream(prerequisites).map(p -> "  - " + p).toList());
    write(dir + "/unit.yaml", """
        schemaVersion: 1
        id: %s
        title: Title of %s
        domain: data-structures
        level: foundation
        topic: arrays
        subtopic: fundamentals
        order: 10
        prerequisites: %s
        objectives:
          - Explain something about %s
        competencies:
          - implementation
        effort: 2h
        exercises:
          - %s-E1
        patterns: []
        docs: README.md
        hints: %s
        assessment: assessment.md
        infrastructure: []
        starter:
          mainRoot: modules/m/src/main/java
          package: fixture.pkg
        tests:
          selectors:
            - fixture.pkg.XTest
        reference:
          overlay: reference-solutions/m/src/main/java
          required: true
        revision:
          authoredAt: 2026-12-29
          lastReviewed: 2026-12-29
        curriculumVersion: 1
        """.formatted(id, id, prereq, id, id, hintsDir));
    write(dir + "/README.md", "# Unit " + id + "\n\nBody of " + id + ".\n");
    write(dir + "/assessment.md", "# Assessment " + id + "\n\nTasks.\n");
    return this;
  }

  UnitLoader.Loaded load() throws IOException {
    return UnitLoader.load(root.resolve("curriculum"));
  }

  TrackedFiles tracked() {
    return TrackedFiles.of(tracked);
  }
}

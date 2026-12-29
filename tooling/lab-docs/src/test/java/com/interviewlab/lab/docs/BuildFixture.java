package com.interviewlab.lab.docs;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Test helper: a fixture repository (two units, a few documents) that is a real git repository with
 * everything added, so {@link SiteBuilder} runs in its default mode. {@link #write} adds a file to the
 * index; {@link #untracked} leaves it out, as a forgotten {@code git add} would.
 */
final class BuildFixture {

  static final Set<String> COMMANDS = Set.of("list", "verify", "docs");

  final Path root;
  final RepoFixture repo;

  private BuildFixture(Path root, RepoFixture repo) {
    this.root = root;
    this.repo = repo;
  }

  static BuildFixture create(Path root) throws Exception {
    RepoFixture repo = NavigationTest.fullFixture(root);
    GitRepos.init(root);
    GitRepos.addAll(root);
    return new BuildFixture(root, repo);
  }

  BuildFixture write(String repoPath, String content) throws Exception {
    repo.write(repoPath, content);
    GitRepos.add(root, repoPath);
    return this;
  }

  BuildFixture untracked(String repoPath, String content) throws IOException {
    repo.untracked(repoPath, content);
    return this;
  }

  /** Writes a unit of the fixture (tracked), with a README and an assessment. */
  BuildFixture unit(String id, String dirUnderCurriculum, String hintsDir) throws Exception {
    repo.unit(id, dirUnderCurriculum, hintsDir);
    GitRepos.addAll(root);
    return this;
  }

  BuildReport check() throws IOException {
    return SiteBuilder.check(root, COMMANDS);
  }

  BuildReport build(Path out) throws IOException {
    return SiteBuilder.build(root, out, COMMANDS);
  }

  static List<String> codes(BuildReport report) {
    return report.violations().stream().map(Violation::code).toList();
  }

  /** The relative paths of every regular file under {@code dir}, sorted. */
  static List<String> files(Path dir) throws IOException {
    try (Stream<Path> walk = Files.walk(dir)) {
      return walk.filter(Files::isRegularFile).map(p -> dir.relativize(p).toString().replace('\\', '/')).sorted().toList();
    }
  }

  static String read(Path file) throws IOException {
    return Files.readString(file, java.nio.charset.StandardCharsets.UTF_8);
  }
}

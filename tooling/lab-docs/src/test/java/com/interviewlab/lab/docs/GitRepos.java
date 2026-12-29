package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Test helper: a real git repository in a temporary directory, so that the pipeline's default (tracked files only) mode runs for real. */
final class GitRepos {

  private GitRepos() {}

  static void init(Path root) throws Exception {
    git(root, "init", "-q");
  }

  /** Stages everything that exists now (and is not ignored). */
  static void addAll(Path root) throws Exception {
    git(root, "add", "-A");
  }

  static void add(Path root, String... repoPaths) throws Exception {
    List<String> args = new ArrayList<>(List.of("add", "--"));
    args.addAll(List.of(repoPaths));
    git(root, args.toArray(String[]::new));
  }

  static void git(Path dir, String... args) throws Exception {
    List<String> command = new ArrayList<>(List.of("git", "-C", dir.toString()));
    command.addAll(List.of(args));
    Process p = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
    assertThat(p.waitFor(60, TimeUnit.SECONDS)).isTrue();
    assertThat(p.exitValue()).as("git " + String.join(" ", args)).isZero();
  }
}

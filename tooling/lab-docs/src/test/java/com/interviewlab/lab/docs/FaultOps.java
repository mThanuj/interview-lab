package com.interviewlab.lab.docs;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Test double: the real file system, except that chosen operations fail. Every call except
 * {@code exists} is counted (1-based), so a test can fail "the n-th operation of a build" for every n.
 */
final class FaultOps implements FileOps {

  enum Kind { CREATE_DIRECTORIES, WRITE, RENAME, DELETE_TREE }

  record Op(Kind kind, Path path, Path target) {}

  private final FileOps real = NioFileOps.INSTANCE;
  private final List<Op> seen = new ArrayList<>();
  private final Predicate<Op> fail;
  private final int failAt;
  private final int crashAt;

  private FaultOps(Predicate<Op> fail, int failAt, int crashAt) {
    this.fail = fail;
    this.failAt = failAt;
    this.crashAt = crashAt;
  }

  static FaultOps never() {
    return new FaultOps(op -> false, -1, Integer.MAX_VALUE);
  }

  /** Fails every operation the predicate accepts. */
  static FaultOps failing(Predicate<Op> predicate) {
    return new FaultOps(predicate, -1, Integer.MAX_VALUE);
  }

  /** Fails exactly the {@code index}-th operation (1-based); later operations work, so cleanup runs. */
  static FaultOps failingAt(int index) {
    return new FaultOps(op -> false, index, Integer.MAX_VALUE);
  }

  /** The {@code index}-th operation and every later one fail, so no cleanup can run: a crash. */
  static FaultOps crashingAt(int index) {
    return new FaultOps(op -> false, -1, index);
  }

  int operations() {
    return seen.size();
  }

  List<Op> seen() {
    return seen;
  }

  private void check(Op op) throws IOException {
    seen.add(op);
    int number = seen.size();
    if (number >= crashAt || number == failAt || fail.test(op)) {
      throw new IOException("injected fault at operation " + number + ": " + op.kind() + " " + op.path() + (op.target() == null ? "" : " -> " + op.target()));
    }
  }

  @Override
  public void createDirectories(Path directory) throws IOException {
    check(new Op(Kind.CREATE_DIRECTORIES, directory, null));
    real.createDirectories(directory);
  }

  @Override
  public void write(Path file, byte[] bytes) throws IOException {
    check(new Op(Kind.WRITE, file, null));
    real.write(file, bytes);
  }

  @Override
  public void rename(Path from, Path to) throws IOException {
    check(new Op(Kind.RENAME, from, to));
    real.rename(from, to);
  }

  @Override
  public void deleteTree(Path path) throws IOException {
    check(new Op(Kind.DELETE_TREE, path, null));
    real.deleteTree(path);
  }

  @Override
  public boolean exists(Path path) {
    return real.exists(path);
  }
}

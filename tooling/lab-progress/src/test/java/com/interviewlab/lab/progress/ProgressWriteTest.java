package com.interviewlab.lab.progress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Independent Review 002, F-010: every byte reaches the temporary file, and is forced to disk,
 * before the atomic replace. A channel that accepts only part of a buffer per call reproduces the
 * partial write deterministically.
 */
class ProgressWriteTest {

  private static final Instant NOW = Instant.parse("2026-12-28T12:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

  @TempDir Path dir;
  private Path file;

  @BeforeEach
  void setUp() {
    file = dir.resolve(".lab").resolve("progress.json");
  }

  /** A real file channel that accepts at most {@code limit} bytes per write call and logs everything. */
  private static class ChunkedChannel implements ProgressStore.TempChannel {
    final FileChannel real;
    final int limit;
    final List<String> events;
    int written;

    ChunkedChannel(Path temp, int limit, List<String> events) throws IOException {
      this.real =
          FileChannel.open(
              temp, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
      this.limit = limit;
      this.events = events;
    }

    @Override
    public int write(ByteBuffer src) throws IOException {
      int take = Math.min(limit, src.remaining());
      ByteBuffer slice = src.slice(src.position(), take);
      int n = real.write(slice);
      src.position(src.position() + n);
      written += n;
      events.add("write:" + n);
      return n;
    }

    @Override
    public void force() throws IOException {
      events.add("force:" + written);
      real.force(true);
    }

    @Override
    public boolean isOpen() {
      return real.isOpen();
    }

    @Override
    public void close() throws IOException {
      events.add("close");
      real.close();
    }
  }

  private ProgressStore chunked(int limit, List<String> events) {
    return new ProgressStore(file, CLOCK, Migrations.shipped(), () -> events.add("replace"), temp -> new ChunkedChannel(temp, limit, events));
  }

  private static ProgressFile sample(ProgressFile p) {
    return p.withStarted("DS-ARRAY-001", NOW).withHint("DS-ARRAY-001", 2).withSolutionViewed("DS-ARRAY-002");
  }

  @Test
  void aChannelThatAcceptsThreeBytesAtATimeStillGetsTheWholeDocument() throws IOException {
    List<String> events = new ArrayList<>();
    chunked(3, events).update(ProgressWriteTest::sample);

    ProgressStore plain = new ProgressStore(dir.resolve("expected").resolve("progress.json"), CLOCK);
    plain.update(ProgressWriteTest::sample);
    assertThat(Files.readAllBytes(file))
        .as("every byte of the document reached the file")
        .isEqualTo(Files.readAllBytes(dir.resolve("expected").resolve("progress.json")));
    assertThat(new ProgressStore(file, CLOCK).load()).isEqualTo(plain.load());
    assertThat(events.stream().filter(e -> e.startsWith("write:")).count())
        .as("the writer really was called repeatedly")
        .isGreaterThan(10);
  }

  @Test
  void aChannelThatAcceptsOneByteAtATimeStillWorks() throws IOException {
    chunked(1, new ArrayList<>()).update(ProgressWriteTest::sample);
    assertThat(new ProgressStore(file, CLOCK).load().unit("DS-ARRAY-001").hintLevel()).isEqualTo(2);
  }

  @Test
  void theFileIsForcedOnlyAfterEveryByteWasWrittenAndBeforeTheReplace() throws IOException {
    List<String> events = new ArrayList<>();
    chunked(5, events).update(ProgressWriteTest::sample);
    long total = Files.size(file);

    int force = events.indexOf("force:" + total);
    assertThat(force).as("force was called once, after all %d bytes: %s", total, events).isPositive();
    assertThat(events.stream().filter(e -> e.startsWith("force:")).count()).isEqualTo(1);
    assertThat(events.subList(0, force)).allMatch(e -> e.startsWith("write:"));
    assertThat(events.subList(force + 1, events.size())).containsExactly("close", "replace");
  }

  @Test
  void aChannelThatStopsAcceptingBytesFailsTheWriteAndKeepsTheOriginal() throws IOException {
    new ProgressStore(file, CLOCK).update(p -> p.withStarted("DS-ARRAY-001", NOW));
    byte[] original = Files.readAllBytes(file);
    ProgressStore stalled =
        new ProgressStore(
            file,
            CLOCK,
            Migrations.shipped(),
            () -> {},
            temp -> new ProgressStore.TempChannel() {
              boolean open = true;
              @Override public int write(ByteBuffer src) { return 0; }
              @Override public void force() {}
              @Override public boolean isOpen() { return open; }
              @Override public void close() { open = false; }
            });
    assertThatThrownBy(() -> stalled.update(p -> p.withStarted("DS-ARRAY-002", NOW)))
        .isInstanceOfSatisfying(
            ProgressStoreException.class,
            e -> assertThat(e.kind()).isEqualTo(ProgressStoreException.Kind.IO));
    assertThat(Files.readAllBytes(file)).isEqualTo(original);
    try (Stream<Path> s = Files.list(file.getParent())) {
      assertThat(s.map(p -> p.getFileName().toString())).doesNotContain("progress.json.tmp");
    }
  }

  @Test
  void aWriteThatFailsHalfWayKeepsTheOriginalAndRemovesTheTempFile() throws IOException {
    new ProgressStore(file, CLOCK).update(p -> p.withStarted("DS-ARRAY-001", NOW));
    byte[] original = Files.readAllBytes(file);
    ProgressStore failing =
        new ProgressStore(
            file,
            CLOCK,
            Migrations.shipped(),
            () -> {},
            temp -> new ChunkedChannel(temp, 4, new ArrayList<>()) {
              int calls;
              @Override public int write(ByteBuffer src) throws IOException {
                if (++calls == 3) {
                  throw new IOException("disk full (simulated)");
                }
                return super.write(src);
              }
            });
    assertThatThrownBy(() -> failing.update(p -> p.withStarted("DS-ARRAY-002", NOW)))
        .isInstanceOf(ProgressStoreException.class);
    assertThat(Files.readAllBytes(file)).isEqualTo(original);
    try (Stream<Path> s = Files.list(file.getParent())) {
      assertThat(s.map(p -> p.getFileName().toString())).containsExactlyInAnyOrder("progress.json", "progress.json.lock");
    }
  }

  @Test
  void writeFullyLoopsUntilTheBufferIsEmpty() throws IOException {
    java.io.ByteArrayOutputStream sink = new java.io.ByteArrayOutputStream();
    ProgressStore.writeFully(
        new java.nio.channels.WritableByteChannel() {
          @Override public int write(ByteBuffer src) {
            int n = Math.min(2, src.remaining());
            for (int i = 0; i < n; i++) {
              sink.write(src.get());
            }
            return n;
          }
          @Override public boolean isOpen() { return true; }
          @Override public void close() {}
        },
        ByteBuffer.wrap("hello, progress".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    assertThat(sink.toString(java.nio.charset.StandardCharsets.UTF_8)).isEqualTo("hello, progress");
  }

  @Test
  void aChannelThatReturnsZeroOnlyOccasionallyIsRetriedNotAbandoned() throws IOException {
    java.io.ByteArrayOutputStream sink = new java.io.ByteArrayOutputStream();
    int[] calls = {0};
    ProgressStore.writeFully(
        new java.nio.channels.WritableByteChannel() {
          @Override public int write(ByteBuffer src) {
            if (calls[0]++ % 3 != 2) {
              return 0;
            }
            sink.write(src.get());
            return 1;
          }
          @Override public boolean isOpen() { return true; }
          @Override public void close() {}
        },
        ByteBuffer.wrap("abc".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    assertThat(sink.toString(java.nio.charset.StandardCharsets.UTF_8)).isEqualTo("abc");
  }
}

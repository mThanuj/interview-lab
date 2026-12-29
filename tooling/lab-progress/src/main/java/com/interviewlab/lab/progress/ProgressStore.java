package com.interviewlab.lab.progress;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.ByteBuffer;
import java.nio.channels.FileLock;
import java.nio.channels.WritableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.util.Arrays;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/**
 * Reads and writes the local progress file (ADR-0004).
 *
 * <ul>
 *   <li>A file that is genuinely absent (nothing at the path, not even a dangling link) is an empty
 *       progress record. Anything else that cannot be read, such as a directory, is an I/O error,
 *       never "empty".
 *   <li>The schema is strict: every field is required, there are no silent defaults, duplicate JSON
 *       keys are rejected, unit identifiers must be valid, and an attempt's outcome must agree with
 *       its counts. The only default ever supplied is by a documented migration.
 *   <li>A file that cannot be parsed or fails validation is left in place, a copy is kept next to
 *       it as {@code progress.json.corrupt-<time>}, and every call throws {@link
 *       ProgressStoreException.Kind#CORRUPT}. Nothing is written until the owner fixes or removes
 *       the file.
 *   <li>A file with a newer schema version is never read as older data and never overwritten.
 *   <li>An older file is migrated in memory on load. When it is next written, a backup
 *       {@code progress.json.bak-v<n>} is kept first.
 *   <li>Writes go to a temporary file in the same directory. Every byte is written, then the file
 *       is forced to disk, and only then does it atomically replace the original.
 * </ul>
 */
public final class ProgressStore {

  private static final Object PROCESS_LOCK = new Object();

  private final Path file;
  private final Clock clock;
  private final Migrations migrations;
  private final Runnable beforeReplace;
  private final ChannelOpener opener;
  private final ObjectMapper mapper =
      new ObjectMapper(JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
          .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true)
          .configure(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES, true)
          .configure(DeserializationFeature.ACCEPT_FLOAT_AS_INT, false)
          .configure(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES, true)
          .configure(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, true)
          .configure(MapperFeature.ALLOW_COERCION_OF_SCALARS, false)
          .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
          .configure(SerializationFeature.INDENT_OUTPUT, true);

  public ProgressStore(Path file, Clock clock) {
    this(file, clock, Migrations.shipped(), () -> {});
  }

  /** For tests: a different migration set, and a hook that runs just before the final replace. */
  ProgressStore(Path file, Clock clock, Migrations migrations, Runnable beforeReplace) {
    this(file, clock, migrations, beforeReplace, ProgressStore::openFile);
  }

  /** For tests: also a replacement for how the temporary file is opened, to inject partial writes. */
  ProgressStore(
      Path file, Clock clock, Migrations migrations, Runnable beforeReplace, ChannelOpener opener) {
    this.file = file;
    this.clock = clock;
    this.migrations = migrations;
    this.beforeReplace = beforeReplace;
    this.opener = opener;
  }

  /** A writable channel that can be forced to disk. A seam so tests can reproduce partial writes. */
  interface TempChannel extends WritableByteChannel {
    void force() throws IOException;
  }

  /** Opens the temporary file for writing. */
  interface ChannelOpener {
    TempChannel open(Path temp) throws IOException;
  }

  private static TempChannel openFile(Path temp) throws IOException {
    FileChannel channel =
        FileChannel.open(
            temp,
            StandardOpenOption.CREATE,
            StandardOpenOption.WRITE,
            StandardOpenOption.TRUNCATE_EXISTING);
    return new TempChannel() {
      @Override
      public int write(ByteBuffer src) throws IOException {
        return channel.write(src);
      }

      @Override
      public void force() throws IOException {
        channel.force(true);
      }

      @Override
      public boolean isOpen() {
        return channel.isOpen();
      }

      @Override
      public void close() throws IOException {
        channel.close();
      }
    };
  }

  public Path file() {
    return file;
  }

  /** Reads progress without writing anything, migrating older files in memory. */
  public ProgressFile load() {
    synchronized (PROCESS_LOCK) {
      return read();
    }
  }

  /**
   * Reads, applies {@code change}, and writes, all under a lock. Returns the written progress. If
   * {@code change} throws, nothing is written.
   */
  public ProgressFile update(UnaryOperator<ProgressFile> change) {
    synchronized (PROCESS_LOCK) {
      try {
        Files.createDirectories(file.toAbsolutePath().getParent());
        try (FileChannel channel =
                FileChannel.open(
                    lockFile(), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            FileLock ignored = channel.lock()) {
          ProgressFile before = read();
          ProgressFile after = change.apply(before);
          write(after);
          return after;
        }
      } catch (IOException e) {
        throw new ProgressStoreException(
            ProgressStoreException.Kind.IO, "cannot write progress at " + file + ": " + e, e);
      }
    }
  }

  // ---- reading

  private ProgressFile read() {
    // Absent means nothing at all at the path. A dangling symbolic link is not absent: the owner's
    // file is somewhere we cannot read, and writing would replace the link.
    if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
      return ProgressFile.empty();
    }
    byte[] bytes;
    try {
      bytes = Files.readAllBytes(file);
    } catch (IOException e) {
      throw new ProgressStoreException(
          ProgressStoreException.Kind.IO, "cannot read progress at " + file + ": " + e, e);
    }
    JsonNode tree;
    try {
      tree = mapper.readTree(bytes);
    } catch (IOException e) {
      throw corrupt(bytes, "not valid JSON", e);
    }
    if (tree == null || !tree.isObject()) {
      throw corrupt(bytes, "the top level is not a JSON object", null);
    }
    JsonNode versionNode = tree.get("schemaVersion");
    if (versionNode == null || !versionNode.isInt() || versionNode.asInt() < 1) {
      throw corrupt(bytes, "schemaVersion is missing or not a positive integer", null);
    }
    int version = versionNode.asInt();
    if (version > migrations.current()) {
      throw new ProgressStoreException(
          ProgressStoreException.Kind.NEWER_SCHEMA,
          "progress at "
              + file
              + " has schema version "
              + version
              + " but this build reads up to "
              + migrations.current()
              + ". Update Interview Lab; the file was not changed.");
    }
    ObjectNode document = (ObjectNode) tree;
    try {
      if (version < migrations.current()) {
        document = migrations.upgrade(document, version);
      }
      return mapper.treeToValue(document, ProgressFile.class);
    } catch (IOException | RuntimeException e) {
      throw corrupt(bytes, "failed validation: " + rootMessage(e), e);
    }
  }

  private ProgressStoreException corrupt(byte[] bytes, String why, Throwable cause) {
    Path copy = null;
    try {
      copy = keepCopy(bytes);
    } catch (IOException ignored) {
      // The refusal below still protects the original; the copy is a convenience.
    }
    return new ProgressStoreException(
        ProgressStoreException.Kind.CORRUPT,
        "progress at "
            + file
            + " is unreadable ("
            + why
            + "). It was left in place"
            + (copy != null ? " and a copy was kept at " + copy : "")
            + ". Nothing will be written until you fix or remove it.",
        cause);
  }

  /** Keeps one copy per distinct corrupt content, so repeated loads do not pile up files. */
  private Path keepCopy(byte[] bytes) throws IOException {
    Path dir = file.toAbsolutePath().getParent();
    String prefix = file.getFileName() + ".corrupt-";
    try (Stream<Path> siblings = Files.list(dir)) {
      for (Path sibling : (Iterable<Path>) siblings::iterator) {
        if (sibling.getFileName().toString().startsWith(prefix)
            && Arrays.equals(Files.readAllBytes(sibling), bytes)) {
          return sibling;
        }
      }
    }
    Path copy = dir.resolve(prefix + clock.millis());
    Files.write(copy, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    return copy;
  }

  private static String rootMessage(Throwable t) {
    Throwable root = t;
    while (root.getCause() != null) {
      root = root.getCause();
    }
    return root.getMessage() != null ? root.getMessage() : root.getClass().getSimpleName();
  }

  // ---- writing

  private void write(ProgressFile progress) throws IOException {
    ProgressFile current = new ProgressFile(migrations.current(), progress.units());
    Path dir = file.toAbsolutePath().getParent();
    backUpOlderSchema(dir);
    Path temp = dir.resolve(file.getFileName() + ".tmp");
    try {
      byte[] json = (mapper.writeValueAsString(current) + "\n").getBytes(StandardCharsets.UTF_8);
      try (TempChannel out = opener.open(temp)) {
        writeFully(out, ByteBuffer.wrap(json));
        out.force();
      }
      beforeReplace.run();
      Files.move(
          temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } catch (IOException | RuntimeException e) {
      Files.deleteIfExists(temp);
      throw e;
    }
  }

  /** Consecutive zero-byte writes tolerated before the write is declared stalled. */
  private static final int MAX_STALLED_WRITES = 100;

  /**
   * Writes every remaining byte. {@link WritableByteChannel#write} may accept fewer bytes than are
   * offered, so a single call is not enough (Independent Review 002, F-010). A channel that keeps
   * accepting nothing fails the write instead of looping forever.
   */
  static void writeFully(WritableByteChannel channel, ByteBuffer buffer) throws IOException {
    int stalled = 0;
    while (buffer.hasRemaining()) {
      int written = channel.write(buffer);
      if (written > 0) {
        stalled = 0;
      } else if (++stalled >= MAX_STALLED_WRITES) {
        throw new IOException(
            "the temporary progress file stopped accepting bytes with " + buffer.remaining() + " left to write");
      } else {
        Thread.onSpinWait();
      }
    }
  }

  /** Before an older file is overwritten by a migrated one, keep the original bytes. */
  private void backUpOlderSchema(Path dir) throws IOException {
    if (!Files.exists(file)) {
      return;
    }
    JsonNode tree = mapper.readTree(Files.readAllBytes(file));
    int version = tree.path("schemaVersion").asInt(migrations.current());
    if (version < migrations.current()) {
      Path backup = dir.resolve(file.getFileName() + ".bak-v" + version);
      if (!Files.exists(backup)) {
        Files.copy(file, backup);
      }
    }
  }

  private Path lockFile() {
    return file.toAbsolutePath().resolveSibling(file.getFileName() + ".lock");
  }
}

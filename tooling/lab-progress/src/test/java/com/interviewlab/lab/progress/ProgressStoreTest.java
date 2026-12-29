package com.interviewlab.lab.progress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assumptions.assumeThat;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProgressStoreTest {

  private static final Instant NOW = Instant.parse("2026-12-28T12:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

  @TempDir Path dir;
  private Path file;
  private ProgressStore store;

  @BeforeEach
  void setUp() {
    file = dir.resolve(".lab").resolve("progress.json");
    store = new ProgressStore(file, CLOCK);
  }

  private static Attempt attempt(Profile p, Outcome o) {
    return Attempt.of(NOW, p, o, o == Outcome.COMPLETE ? 3 : 0, o == Outcome.INCOMPLETE ? 3 : 0, o == Outcome.INCORRECT ? 1 : 0, 0, false);
  }

  private static String golden() throws IOException {
    try (InputStream in = ProgressStoreTest.class.getResourceAsStream("/golden/progress-v1.json")) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  private List<String> siblings() throws IOException {
    try (Stream<Path> s = Files.list(file.getParent())) {
      return s.map(p -> p.getFileName().toString()).sorted().toList();
    }
  }

  // ---- missing, round trip, determinism

  @Test
  void aMissingFileIsEmptyProgressAndLoadingDoesNotCreateAnything() {
    ProgressFile p = store.load();
    assertThat(p.schemaVersion()).isEqualTo(ProgressFile.CURRENT_SCHEMA);
    assertThat(p.units()).isEmpty();
    assertThat(Files.exists(file.getParent())).isFalse();
  }

  @Test
  void whatIsWrittenIsWhatIsLoaded() {
    ProgressFile written =
        store.update(
            p ->
                p.withStarted("DS-ARRAY-001", NOW)
                    .withAttempt("DS-ARRAY-001", attempt(Profile.FULL, Outcome.COMPLETE))
                    .withHint("DS-ARRAY-001", 2)
                    .withSolutionViewed("DS-ARRAY-002"));
    assertThat(new ProgressStore(file, CLOCK).load()).isEqualTo(written);
  }

  @Test
  void theFileIsDeterministicAndEndsWithANewline() throws IOException {
    store.update(p -> p.withStarted("DS-ARRAY-004", NOW).withStarted("DS-ARRAY-003", NOW));
    byte[] first = Files.readAllBytes(file);
    store.update(p -> p);
    assertThat(Files.readAllBytes(file)).isEqualTo(first);
    String text = new String(first, StandardCharsets.UTF_8);
    assertThat(text).endsWith("}\n");
    assertThat(text.indexOf("DS-ARRAY-003")).isLessThan(text.indexOf("DS-ARRAY-004"));
  }

  @Test
  void aSuccessfulWriteLeavesOnlyTheProgressAndLockFiles() throws IOException {
    store.update(p -> p.withStarted("DS-ARRAY-003", NOW));
    assertThat(siblings()).containsExactly("progress.json", "progress.json.lock");
  }

  // ---- golden fixture

  @Test
  void theVersionOneGoldenFileLoadsAsExpected() throws IOException {
    Files.createDirectories(file.getParent());
    Files.writeString(file, golden());
    ProgressFile p = store.load();
    UnitProgress a = p.unit("DS-ARRAY-001");
    assertThat(a.startedAt()).isEqualTo("2026-12-28T10:00:00Z");
    assertThat(a.hintLevel()).isEqualTo(2);
    assertThat(a.attempts()).hasSize(2);
    assertThat(a.attempts().get(1).outcome()).isEqualTo(Outcome.COMPLETE);
    assertThat(a.attempts().get(1).assisted()).isTrue();
    UnitProgress b = p.unit("DS-ARRAY-002");
    assertThat(b.startedAt()).isNull();
    assertThat(b.solutionViewed()).isTrue();
  }

  @Test
  void rewritingTheGoldenFileKeepsEveryFact() throws IOException {
    Files.createDirectories(file.getParent());
    Files.writeString(file, golden());
    ProgressFile before = store.load();
    store.update(p -> p);
    assertThat(store.load()).isEqualTo(before);
  }

  // ---- crash safety

  @Test
  void aFailureJustBeforeTheReplaceLeavesTheOriginalAndNoTempFile() throws IOException {
    store.update(p -> p.withStarted("DS-ARRAY-003", NOW));
    byte[] original = Files.readAllBytes(file);
    ProgressStore failing =
        new ProgressStore(
            file,
            CLOCK,
            Migrations.shipped(),
            () -> {
              throw new IllegalStateException("simulated crash");
            });
    assertThatThrownBy(() -> failing.update(p -> p.withStarted("DS-ARRAY-004", NOW)))
        .isInstanceOf(IllegalStateException.class);
    assertThat(Files.readAllBytes(file)).isEqualTo(original);
    assertThat(siblings()).doesNotContain("progress.json.tmp");
  }

  @Test
  void aChangeThatThrowsWritesNothing() throws IOException {
    store.update(p -> p.withStarted("DS-ARRAY-003", NOW));
    byte[] original = Files.readAllBytes(file);
    assertThatThrownBy(
            () ->
                store.update(
                    p -> {
                      throw new IllegalArgumentException("no");
                    }))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(Files.readAllBytes(file)).isEqualTo(original);
  }

  @Test
  void anUnwritableDirectoryIsReportedAndKeepsTheOriginal() throws IOException {
    store.update(p -> p.withStarted("DS-ARRAY-003", NOW));
    byte[] original = Files.readAllBytes(file);
    Path lab = file.getParent();
    assumeThat(lab.getFileSystem().supportedFileAttributeViews()).contains("posix");
    Files.setPosixFilePermissions(lab, PosixFilePermissions.fromString("r-xr-xr-x"));
    try {
      assumeThat(Files.isWritable(lab)).as("running as a user who ignores permissions").isFalse();
      assertThatThrownBy(() -> store.update(p -> p.withStarted("DS-ARRAY-004", NOW)))
          .isInstanceOfSatisfying(
              ProgressStoreException.class,
              e -> assertThat(e.kind()).isEqualTo(ProgressStoreException.Kind.IO));
      assertThat(Files.readAllBytes(file)).isEqualTo(original);
    } finally {
      Files.setPosixFilePermissions(lab, PosixFilePermissions.fromString("rwxr-xr-x"));
    }
  }

  // ---- corrupt files

  private void assertCorruptAndUntouched(String content) throws IOException {
    Files.createDirectories(file.getParent());
    Files.writeString(file, content);
    byte[] original = Files.readAllBytes(file);

    assertThatThrownBy(() -> store.load())
        .isInstanceOfSatisfying(
            ProgressStoreException.class,
            e -> assertThat(e.kind()).isEqualTo(ProgressStoreException.Kind.CORRUPT));
    boolean[] applied = {false};
    assertThatThrownBy(
            () ->
                store.update(
                    p -> {
                      applied[0] = true;
                      return p;
                    }))
        .isInstanceOf(ProgressStoreException.class);
    assertThat(applied[0]).as("the change must not run on a corrupt file").isFalse();
    assertThat(Files.readAllBytes(file)).isEqualTo(original);
    assertThat(siblings().stream().filter(n -> n.contains(".corrupt-")).toList())
        .as("one copy per distinct corrupt content, however often it is loaded")
        .hasSize(1);
  }

  @Test
  void invalidJsonIsCorrupt() throws IOException {
    assertCorruptAndUntouched("{ not json");
  }

  @Test
  void anEmptyFileIsCorrupt() throws IOException {
    assertCorruptAndUntouched("");
  }

  @Test
  void aTopLevelArrayIsCorrupt() throws IOException {
    assertCorruptAndUntouched("[]");
  }

  @Test
  void trailingContentIsCorrupt() throws IOException {
    assertCorruptAndUntouched("{\"schemaVersion\":" + ProgressFile.CURRENT_SCHEMA + ",\"units\":{}} garbage");
  }

  @Test
  void aMissingSchemaVersionIsCorrupt() throws IOException {
    assertCorruptAndUntouched("{\"units\":{}}");
  }

  @Test
  void aSchemaVersionThatIsNotAnIntegerIsCorrupt() throws IOException {
    assertCorruptAndUntouched("{\"schemaVersion\":\"1\",\"units\":{}}");
  }

  @Test
  void aZeroOrNegativeSchemaVersionIsCorrupt() throws IOException {
    assertCorruptAndUntouched("{\"schemaVersion\":0,\"units\":{}}");
  }

  @Test
  void anUnknownPropertyIsCorrupt() throws IOException {
    assertCorruptAndUntouched("{\"schemaVersion\":" + ProgressFile.CURRENT_SCHEMA + ",\"units\":{},\"surprise\":true}");
  }

  @Test
  void anUnknownEnumValueIsCorrupt() throws IOException {
    assertCorruptAndUntouched(
        "{\"schemaVersion\":" + ProgressFile.CURRENT_SCHEMA + ",\"units\":{\"DS-ARRAY-003\":{\"startedAt\":null,\"hintLevel\":0,"
            + "\"solutionViewed\":false,\"attempts\":[{\"at\":\"2026-12-28T10:00:00Z\","
            + "\"profile\":\"SLOW\",\"outcome\":\"COMPLETE\",\"passed\":1,\"incomplete\":0,"
            + "\"incorrect\":0,\"skipped\":0,\"assisted\":false}],\"assessments\":[],\"strictSince\":null}}}");
  }

  @Test
  void anOutOfRangeHintLevelIsCorrupt() throws IOException {
    assertCorruptAndUntouched(
        "{\"schemaVersion\":" + ProgressFile.CURRENT_SCHEMA + ",\"units\":{\"DS-ARRAY-003\":{\"startedAt\":null,\"hintLevel\":6,"
            + "\"solutionViewed\":false,\"attempts\":[],\"assessments\":[],\"strictSince\":null}}}");
  }

  @Test
  void aNegativeCountIsCorrupt() throws IOException {
    assertCorruptAndUntouched(
        "{\"schemaVersion\":" + ProgressFile.CURRENT_SCHEMA + ",\"units\":{\"DS-ARRAY-003\":{\"startedAt\":null,\"hintLevel\":0,"
            + "\"solutionViewed\":false,\"attempts\":[{\"at\":\"2026-12-28T10:00:00Z\","
            + "\"profile\":\"FULL\",\"outcome\":\"COMPLETE\",\"passed\":-1,\"incomplete\":0,"
            + "\"incorrect\":0,\"skipped\":0,\"assisted\":false}],\"assessments\":[],\"strictSince\":null}}}");
  }

  @Test
  void aBadTimestampIsCorrupt() throws IOException {
    assertCorruptAndUntouched(
        "{\"schemaVersion\":" + ProgressFile.CURRENT_SCHEMA + ",\"units\":{\"DS-ARRAY-003\":{\"startedAt\":\"tomorrow\",\"hintLevel\":0,"
            + "\"solutionViewed\":false,\"attempts\":[],\"assessments\":[],\"strictSince\":null}}}");
  }

  @Test
  void aMissingRequiredNumberIsCorrupt() throws IOException {
    assertCorruptAndUntouched(
        "{\"schemaVersion\":" + ProgressFile.CURRENT_SCHEMA + ",\"units\":{\"DS-ARRAY-003\":{\"startedAt\":null,\"solutionViewed\":false,"
            + "\"attempts\":[],\"assessments\":[],\"strictSince\":null}}}");
  }

  @Test
  void aDifferentCorruptContentGetsItsOwnCopy() throws IOException {
    Files.createDirectories(file.getParent());
    Files.writeString(file, "one");
    assertThatThrownBy(() -> store.load()).isInstanceOf(ProgressStoreException.class);
    Files.writeString(file, "two");
    ProgressStore later = new ProgressStore(file, Clock.fixed(NOW.plusMillis(5), ZoneOffset.UTC));
    assertThatThrownBy(later::load).isInstanceOf(ProgressStoreException.class);
    assertThat(siblings().stream().filter(n -> n.contains(".corrupt-")).toList()).hasSize(2);
  }

  // ---- newer schema

  @Test
  void aNewerSchemaIsRefusedAndNeverModified() throws IOException {
    Files.createDirectories(file.getParent());
    Files.writeString(file, "{\"schemaVersion\":" + (ProgressFile.CURRENT_SCHEMA + 1) + ",\"units\":{},\"future\":1}");
    byte[] original = Files.readAllBytes(file);
    assertThatThrownBy(() -> store.load())
        .isInstanceOfSatisfying(
            ProgressStoreException.class,
            e -> assertThat(e.kind()).isEqualTo(ProgressStoreException.Kind.NEWER_SCHEMA));
    assertThatThrownBy(() -> store.update(p -> p.withStarted("DS-ARRAY-003", NOW)))
        .isInstanceOf(ProgressStoreException.class);
    assertThat(Files.readAllBytes(file)).isEqualTo(original);
    assertThat(siblings()).isSubsetOf("progress.json", "progress.json.lock");
  }

  // ---- migration

  /** The shipped migrations: version 1 (the golden file) to the current schema. */
  private static Migrations shipped() {
    return Migrations.shipped();
  }

  @Test
  void anOlderFileIsMigratedInMemoryOnLoadWithoutWriting() throws IOException {
    Files.createDirectories(file.getParent());
    Files.writeString(file, golden());
    byte[] original = Files.readAllBytes(file);
    ProgressStore v2 = new ProgressStore(file, CLOCK, shipped(), () -> {});
    ProgressFile loaded = v2.load();
    assertThat(loaded.schemaVersion()).isEqualTo(ProgressFile.CURRENT_SCHEMA);
    assertThat(loaded.unit("DS-ARRAY-001").attempts()).allMatch(a -> a.skipped() == 0);
    assertThat(loaded.unit("DS-ARRAY-001").hintLevel()).isEqualTo(2);
    assertThat(Files.readAllBytes(file)).isEqualTo(original);
    assertThat(siblings()).containsExactly("progress.json");
  }

  @Test
  void writingAMigratedFileKeepsABackupOfTheOriginalFirst() throws IOException {
    Files.createDirectories(file.getParent());
    Files.writeString(file, golden());
    byte[] original = Files.readAllBytes(file);
    ProgressStore v2 = new ProgressStore(file, CLOCK, shipped(), () -> {});
    v2.update(p -> p.withHint("DS-ARRAY-002", 1));
    assertThat(Files.readAllBytes(file.resolveSibling("progress.json.bak-v1"))).isEqualTo(original);
    assertThat(v2.load().schemaVersion()).isEqualTo(ProgressFile.CURRENT_SCHEMA);
    assertThat(v2.load().unit("DS-ARRAY-002").hintLevel()).isEqualTo(1);
    assertThat(v2.load().unit("DS-ARRAY-001").attempts()).hasSize(2);

    v2.update(p -> p.withHint("DS-ARRAY-002", 2));
    assertThat(Files.readAllBytes(file.resolveSibling("progress.json.bak-v1")))
        .as("the backup is of the original and is never replaced")
        .isEqualTo(original);
  }

  @Test
  void aMigrationThatFailsToSetTheVersionIsRejected() {
    Migrations bad = new Migrations(2, Map.of(1, (ObjectNode doc) -> doc));
    ObjectNode doc = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode();
    doc.put("schemaVersion", 1);
    assertThatThrownBy(() -> bad.upgrade(doc, 1)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void aMigrationSetWithAGapIsRejected() {
    assertThatThrownBy(() -> new Migrations(3, Map.of(1, (ObjectNode d) -> d)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  // ---- concurrency

  @Test
  void concurrentUpdatesFromDifferentStoreInstancesAreNotLost() throws Exception {
    int threads = 8;
    int perThread = 15;
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    try {
      List<Future<?>> futures = new ArrayList<>();
      for (int t = 0; t < threads; t++) {
        futures.add(
            pool.submit(
                () -> {
                  ProgressStore mine = new ProgressStore(file, CLOCK);
                  for (int i = 0; i < perThread; i++) {
                    mine.update(p -> p.withAttempt("DS-ARRAY-003", attempt(Profile.QUICK, Outcome.INCOMPLETE)));
                  }
                }));
      }
      for (Future<?> f : futures) {
        f.get();
      }
    } finally {
      pool.shutdownNow();
    }
    assertThat(store.load().unit("DS-ARRAY-003").attempts()).hasSize(threads * perThread);
  }
}

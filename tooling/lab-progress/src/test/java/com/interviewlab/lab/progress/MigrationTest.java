package com.interviewlab.lab.progress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The shipped schema migration, version 1 to 2 (Independent Review 002, F-008). */
class MigrationTest {

  private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-28T12:00:00Z"), ZoneOffset.UTC);

  @TempDir Path dir;
  private Path file;
  private ProgressStore store;

  @BeforeEach
  void setUp() {
    file = dir.resolve("progress.json");
    store = new ProgressStore(file, CLOCK);
  }

  private static String resource(String name) throws IOException {
    try (InputStream in = MigrationTest.class.getResourceAsStream(name)) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  @Test
  void versionTwoIsAnOlderSchemaThatIsStillRead() {
    // Version 3 added the assessment fields (see MigrationV3Test); a version 2 file must keep loading.
    assertThat(ProgressFile.CURRENT_SCHEMA).isGreaterThan(2);
    assertThat(Migrations.shipped().current()).isEqualTo(ProgressFile.CURRENT_SCHEMA);
  }

  @Test
  void theVersionTwoGoldenFileLoadsWithExplicitSkippedCounts() throws IOException {
    Files.writeString(file, resource("/golden/progress-v2.json"));
    UnitProgress a = store.load().unit("DS-ARRAY-001");
    assertThat(a.attempts()).extracting(Attempt::skipped).containsExactly(0, 3, 0);
    assertThat(a.attempts().get(1).outcome()).isEqualTo(Outcome.INCOMPLETE);
    assertThat(MasteryRules.status(a)).isEqualTo(UnitStatus.COMPLETE);
  }

  @Test
  void rewritingTheVersionTwoGoldenFileKeepsEveryFactAndOnlyUpgradesTheSchema() throws IOException {
    Files.writeString(file, resource("/golden/progress-v2.json"));
    ProgressFile before = store.load();
    store.update(p -> p);
    assertThat(store.load()).isEqualTo(before);
    assertThat(Files.readString(file)).contains("\"skipped\" : 3").contains("\"schemaVersion\" : " + ProgressFile.CURRENT_SCHEMA);
  }

  @Test
  void aVersionOneFileIsMigratedWithSkippedZeroAndKeepsEveryOtherFact() throws IOException {
    Files.writeString(file, resource("/golden/progress-v1.json"));
    ProgressFile migrated = store.load();
    assertThat(migrated.schemaVersion()).isEqualTo(ProgressFile.CURRENT_SCHEMA);
    UnitProgress a = migrated.unit("DS-ARRAY-001");
    assertThat(a.attempts()).extracting(Attempt::skipped).containsOnly(0);
    assertThat(a.attempts()).extracting(Attempt::passed).containsExactly(0, 57);
    assertThat(a.attempts()).extracting(Attempt::outcome).containsExactly(Outcome.INCOMPLETE, Outcome.COMPLETE);
  }

  @Test
  void aVersionOneAttemptThatContradictsItsOutcomeIsRefusedNotRepaired() throws IOException {
    String v1 =
        "{\"schemaVersion\":1,\"units\":{\"DS-ARRAY-001\":{\"startedAt\":null,\"hintLevel\":0,"
            + "\"solutionViewed\":false,\"attempts\":[{\"at\":\"2026-12-28T10:00:00Z\",\"profile\":\"FULL\","
            + "\"outcome\":\"INCOMPLETE\",\"passed\":3,\"incomplete\":0,\"incorrect\":0,\"assisted\":false}]}}}";
    Files.writeString(file, v1);
    byte[] original = Files.readAllBytes(file);
    assertThatThrownBy(() -> store.load())
        .isInstanceOfSatisfying(
            ProgressStoreException.class,
            e -> assertThat(e.kind()).isEqualTo(ProgressStoreException.Kind.CORRUPT));
    assertThatThrownBy(() -> store.update(p -> p)).isInstanceOf(ProgressStoreException.class);
    assertThat(Files.readAllBytes(file)).isEqualTo(original);
  }

  @Test
  void aVersionOneAttemptThatAlreadyHasASkippedFieldIsRefused() throws IOException {
    String v1 =
        "{\"schemaVersion\":1,\"units\":{\"DS-ARRAY-001\":{\"startedAt\":null,\"hintLevel\":0,"
            + "\"solutionViewed\":false,\"attempts\":[{\"at\":\"2026-12-28T10:00:00Z\",\"profile\":\"FULL\","
            + "\"outcome\":\"COMPLETE\",\"passed\":3,\"incomplete\":0,\"incorrect\":0,\"skipped\":0,\"assisted\":false}]}}}";
    Files.writeString(file, v1);
    assertThatThrownBy(() -> store.load()).isInstanceOf(ProgressStoreException.class);
  }

  @Test
  void aVersionOneFileWithoutAttemptsIsStillRefusedByTheStrictSchema() throws IOException {
    Files.writeString(file, "{\"schemaVersion\":1,\"units\":{\"DS-ARRAY-001\":{\"startedAt\":null,\"hintLevel\":0,\"solutionViewed\":false}}}");
    assertThatThrownBy(() -> store.load()).isInstanceOf(ProgressStoreException.class);
  }

  @Test
  void writingAMigratedFileKeepsTheVersionOneBackup() throws IOException {
    Files.writeString(file, resource("/golden/progress-v1.json"));
    byte[] original = Files.readAllBytes(file);
    store.update(p -> p.withHint("DS-ARRAY-002", 1));
    assertThat(Files.readAllBytes(dir.resolve("progress.json.bak-v1"))).isEqualTo(original);
    assertThat(store.load().schemaVersion()).isEqualTo(ProgressFile.CURRENT_SCHEMA);
  }
}

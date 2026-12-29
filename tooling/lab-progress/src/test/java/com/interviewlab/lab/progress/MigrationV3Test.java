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

/**
 * Schema version 3 adds the separately recorded assessment attempts and strict assessment mode
 * (G3). A version 2 file is migrated with empty assessments and strict mode off, which is the only
 * honest value for a learner who could not have taken an assessment, and every other fact is
 * untouched. Progress is never silently discarded: the original bytes are kept before the first
 * write, and a file that does not fit the schema is refused, not repaired.
 */
class MigrationV3Test {

  private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-29T12:00:00Z"), ZoneOffset.UTC);

  @TempDir Path dir;
  private Path file;
  private ProgressStore store;

  @BeforeEach
  void setUp() {
    file = dir.resolve("progress.json");
    store = new ProgressStore(file, CLOCK);
  }

  private static String resource(String name) throws IOException {
    try (InputStream in = MigrationV3Test.class.getResourceAsStream(name)) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  @Test
  void versionThreeIsTheCurrentSchema() {
    assertThat(ProgressFile.CURRENT_SCHEMA).isEqualTo(3);
  }

  @Test
  void theVersionThreeGoldenFileLoadsWithItsAssessments() throws IOException {
    Files.writeString(file, resource("/golden/progress-v3.json"));
    ProgressFile loaded = store.load();
    assertThat(loaded.schemaVersion()).isEqualTo(3);
    UnitProgress a = loaded.unit("DS-ARRAY-001");
    assertThat(a.assessments()).extracting(AssessmentAttempt::outcome).containsExactly(Outcome.INCORRECT, Outcome.COMPLETE);
    assertThat(a.assessments()).extracting(AssessmentAttempt::assisted).containsExactly(true, true);
    assertThat(a.strictSince()).isEqualTo("2026-12-29T08:55:00Z");
    assertThat(AssessmentRules.unaidedMastery(a)).as("assisted completions are not unaided mastery").isFalse();
    assertThat(AssessmentRules.unaidedMastery(loaded.unit("DS-ARRAY-002"))).isTrue();
    assertThat(MasteryRules.status(loaded.unit("DS-ARRAY-002"))).isEqualTo(UnitStatus.NOT_STARTED);
  }

  @Test
  void rewritingTheVersionThreeGoldenFileChangesNothingButFormatting() throws IOException {
    Files.writeString(file, resource("/golden/progress-v3.json"));
    ProgressFile before = store.load();
    store.update(p -> p);
    assertThat(store.load()).isEqualTo(before);
    assertThat(Files.readString(file)).contains("\"schemaVersion\" : 3").contains("\"strictSince\" : \"2026-12-29T08:55:00Z\"");
    assertThat(dir.resolve("progress.json.bak-v3")).doesNotExist();
  }

  @Test
  void aVersionTwoFileIsMigratedWithEmptyAssessmentsAndKeepsEveryOtherFact() throws IOException {
    Files.writeString(file, resource("/golden/progress-v2.json"));
    ProgressFile migrated = store.load();
    assertThat(migrated.schemaVersion()).isEqualTo(3);
    UnitProgress a = migrated.unit("DS-ARRAY-001");
    assertThat(a.assessments()).isEmpty();
    assertThat(a.strictSince()).isNull();
    assertThat(a.startedAt()).isEqualTo("2026-12-28T10:00:00Z");
    assertThat(a.hintLevel()).isEqualTo(2);
    assertThat(a.attempts()).extracting(Attempt::passed).containsExactly(0, 50, 63);
    assertThat(a.attempts()).extracting(Attempt::skipped).containsExactly(0, 3, 0);
    assertThat(a.attempts()).extracting(Attempt::assisted).containsExactly(false, false, true);
    UnitProgress b = migrated.unit("DS-ARRAY-002");
    assertThat(b.assessments()).isEmpty();
    assertThat(b.solutionViewed()).isTrue();
    assertThat(b.startedAt()).isNull();
    assertThat(migrated.units()).containsOnlyKeys("DS-ARRAY-001", "DS-ARRAY-002");
  }

  @Test
  void aVersionOneFileIsMigratedThroughBothStepsToTheCurrentSchema() throws IOException {
    Files.writeString(file, resource("/golden/progress-v1.json"));
    ProgressFile migrated = store.load();
    assertThat(migrated.schemaVersion()).isEqualTo(3);
    assertThat(migrated.unit("DS-ARRAY-001").attempts()).extracting(Attempt::skipped).containsOnly(0);
    assertThat(migrated.unit("DS-ARRAY-001").assessments()).isEmpty();
    assertThat(migrated.unit("DS-ARRAY-001").strictSince()).isNull();
  }

  @Test
  void loadingAnOlderFileWritesNothing() throws IOException {
    Files.writeString(file, resource("/golden/progress-v2.json"));
    byte[] original = Files.readAllBytes(file);
    store.load();
    assertThat(Files.readAllBytes(file)).isEqualTo(original);
    assertThat(dir.toFile().list()).containsExactly("progress.json");
  }

  @Test
  void writingAMigratedVersionTwoFileKeepsTheOriginalBytesFirstAndNeverReplacesThem() throws IOException {
    Files.writeString(file, resource("/golden/progress-v2.json"));
    byte[] original = Files.readAllBytes(file);
    store.update(p -> p.withAssessmentOpened("DS-ARRAY-002", Instant.parse("2026-12-29T12:00:00Z")));
    assertThat(Files.readAllBytes(dir.resolve("progress.json.bak-v2"))).isEqualTo(original);
    assertThat(store.load().schemaVersion()).isEqualTo(3);
    assertThat(store.load().unit("DS-ARRAY-001").attempts()).hasSize(3);
    store.update(p -> p.withHint("DS-ARRAY-001", 3).withAssessmentClosed("DS-ARRAY-002"));
    assertThat(Files.readAllBytes(dir.resolve("progress.json.bak-v2"))).as("the backup is never replaced").isEqualTo(original);
    assertThat(dir.resolve("progress.json.bak-v3")).doesNotExist();
  }

  @Test
  void aVersionTwoUnitThatAlreadyHasAnAssessmentFieldIsRefusedNotRepaired() throws IOException {
    String v2 =
        "{\"schemaVersion\":2,\"units\":{\"DS-ARRAY-001\":{\"startedAt\":null,\"hintLevel\":0,\"solutionViewed\":false,"
            + "\"attempts\":[],\"assessments\":[]}}}";
    Files.writeString(file, v2);
    byte[] original = Files.readAllBytes(file);
    assertThatThrownBy(() -> store.load())
        .isInstanceOfSatisfying(ProgressStoreException.class, e -> assertThat(e.kind()).isEqualTo(ProgressStoreException.Kind.CORRUPT));
    assertThatThrownBy(() -> store.update(p -> p)).isInstanceOf(ProgressStoreException.class);
    assertThat(Files.readAllBytes(file)).isEqualTo(original);
    String strict =
        "{\"schemaVersion\":2,\"units\":{\"DS-ARRAY-001\":{\"startedAt\":null,\"hintLevel\":0,\"solutionViewed\":false,"
            + "\"attempts\":[],\"strictSince\":null}}}";
    Files.writeString(file, strict);
    assertThatThrownBy(() -> store.load()).isInstanceOf(ProgressStoreException.class);
  }

  @Test
  void aVersionTwoUnitThatContradictsItselfIsStillCorruptAfterMigration() throws IOException {
    String v2 =
        "{\"schemaVersion\":2,\"units\":{\"DS-ARRAY-001\":{\"startedAt\":null,\"hintLevel\":0,\"solutionViewed\":false,"
            + "\"attempts\":[{\"at\":\"2026-12-28T10:00:00Z\",\"profile\":\"FULL\",\"outcome\":\"COMPLETE\",\"passed\":3,"
            + "\"incomplete\":0,\"incorrect\":1,\"skipped\":0,\"assisted\":false}]}}}";
    Files.writeString(file, v2);
    assertThatThrownBy(() -> store.load()).isInstanceOf(ProgressStoreException.class);
  }

  @Test
  void aVersionTwoUnitWithoutAnAttemptsListIsStillRefusedByTheStrictSchema() throws IOException {
    Files.writeString(file, "{\"schemaVersion\":2,\"units\":{\"DS-ARRAY-001\":{\"startedAt\":null,\"hintLevel\":0,\"solutionViewed\":false}}}");
    assertThatThrownBy(() -> store.load()).isInstanceOf(ProgressStoreException.class);
  }

  @Test
  void aNewerSchemaIsStillRefusedAndNeverModified() throws IOException {
    Files.writeString(file, "{\"schemaVersion\":4,\"units\":{},\"future\":1}");
    byte[] original = Files.readAllBytes(file);
    assertThatThrownBy(() -> store.load())
        .isInstanceOfSatisfying(ProgressStoreException.class, e -> assertThat(e.kind()).isEqualTo(ProgressStoreException.Kind.NEWER_SCHEMA));
    assertThat(Files.readAllBytes(file)).isEqualTo(original);
  }

  @Test
  void theShippedMigrationsCoverEveryVersionBelowTheCurrentOne() {
    Migrations shipped = Migrations.shipped();
    assertThat(shipped.current()).isEqualTo(3);
    var v1 = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode();
    v1.put("schemaVersion", 1);
    v1.putObject("units");
    assertThat(shipped.upgrade(v1, 1).path("schemaVersion").asInt()).isEqualTo(3);
    var v2 = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode();
    v2.put("schemaVersion", 2);
    v2.putObject("units");
    assertThat(shipped.upgrade(v2, 2).path("schemaVersion").asInt()).isEqualTo(3);
  }
}

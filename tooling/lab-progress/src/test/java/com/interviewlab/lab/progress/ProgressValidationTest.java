package com.interviewlab.lab.progress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Independent Review 002, F-009: a malformed progress document must be refused, never read as
 * empty or partial data, and never overwritten by an update.
 */
class ProgressValidationTest {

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

  private static String attempt(String outcome, int passed, int incomplete, int incorrect, int skipped) {
    return "{\"at\":\"2026-12-28T10:00:00Z\",\"profile\":\"FULL\",\"outcome\":\"" + outcome
        + "\",\"passed\":" + passed + ",\"incomplete\":" + incomplete + ",\"incorrect\":" + incorrect
        + ",\"skipped\":" + skipped + ",\"assisted\":false}";
  }

  private static String unit(String attempts) {
    return "{\"startedAt\":null,\"hintLevel\":0,\"solutionViewed\":false,\"attempts\":[" + attempts + "],"
        + "\"assessments\":[],\"strictSince\":null}";
  }

  private static String document(String units) {
    return "{\"schemaVersion\":" + ProgressFile.CURRENT_SCHEMA + ",\"units\":" + units + "}";
  }

  private void assertRefusedAndUntouched(String content, ProgressStoreException.Kind kind) throws IOException {
    Files.createDirectories(file.getParent());
    Files.writeString(file, content, StandardCharsets.UTF_8);
    byte[] original = Files.readAllBytes(file);

    assertThatThrownBy(() -> store.load())
        .as("load must refuse: " + content)
        .isInstanceOfSatisfying(
            ProgressStoreException.class, e -> assertThat(e.kind()).isEqualTo(kind));
    boolean[] applied = {false};
    assertThatThrownBy(
            () ->
                store.update(
                    p -> {
                      applied[0] = true;
                      return p.withStarted("DS-ARRAY-009", NOW);
                    }))
        .as("update must refuse: " + content)
        .isInstanceOf(ProgressStoreException.class);
    assertThat(applied[0]).as("the change must not run on a malformed file").isFalse();
    assertThat(Files.readAllBytes(file)).as("the original bytes are preserved").isEqualTo(original);
  }

  private void assertCorrupt(String content) throws IOException {
    assertRefusedAndUntouched(content, ProgressStoreException.Kind.CORRUPT);
  }

  // ---- missing and null collections

  @Test
  void aMissingUnitsMapIsCorruptNotEmptyProgress() throws IOException {
    assertCorrupt("{\"schemaVersion\":" + ProgressFile.CURRENT_SCHEMA + "}");
  }

  @Test
  void anExplicitNullUnitsMapIsCorrupt() throws IOException {
    assertCorrupt(document("null"));
  }

  @Test
  void aUnitsValueThatIsNotAnObjectIsCorrupt() throws IOException {
    assertCorrupt(document("[]"));
  }

  @Test
  void aMissingAttemptsListIsCorruptNotNoAttempts() throws IOException {
    assertCorrupt(
        document("{\"DS-ARRAY-001\":{\"startedAt\":null,\"hintLevel\":0,\"solutionViewed\":false,\"assessments\":[],\"strictSince\":null}}"));
  }

  @Test
  void anExplicitNullAttemptsListIsCorrupt() throws IOException {
    assertCorrupt(
        document("{\"DS-ARRAY-001\":{\"startedAt\":null,\"hintLevel\":0,\"solutionViewed\":false,\"attempts\":null,\"assessments\":[],\"strictSince\":null}}"));
  }

  @Test
  void aNullAttemptInTheListIsCorrupt() throws IOException {
    assertCorrupt(document("{\"DS-ARRAY-001\":" + unit("null") + "}"));
  }

  @Test
  void aNullUnitIsCorrupt() throws IOException {
    assertCorrupt(document("{\"DS-ARRAY-001\":null}"));
  }

  @Test
  void aMissingStartedAtFieldIsCorruptBecauseEveryFieldIsWrittenExplicitly() throws IOException {
    assertCorrupt(
        document("{\"DS-ARRAY-001\":{\"hintLevel\":0,\"solutionViewed\":false,\"attempts\":[],\"assessments\":[],\"strictSince\":null}}"));
  }

  @Test
  void aMissingSolutionViewedFieldIsCorrupt() throws IOException {
    assertCorrupt(
        document("{\"DS-ARRAY-001\":{\"startedAt\":null,\"hintLevel\":0,\"attempts\":[],\"assessments\":[],\"strictSince\":null}}"));
  }

  @Test
  void aMissingAttemptFieldIsCorrupt() throws IOException {
    assertCorrupt(
        document(
            "{\"DS-ARRAY-001\":"
                + unit("{\"at\":\"2026-12-28T10:00:00Z\",\"profile\":\"FULL\",\"outcome\":\"COMPLETE\","
                    + "\"passed\":1,\"incomplete\":0,\"incorrect\":0,\"assisted\":false}")
                + "}"));
  }

  @Test
  void aMissingAssistedFlagIsCorrupt() throws IOException {
    assertCorrupt(
        document(
            "{\"DS-ARRAY-001\":"
                + unit("{\"at\":\"2026-12-28T10:00:00Z\",\"profile\":\"FULL\",\"outcome\":\"COMPLETE\","
                    + "\"passed\":1,\"incomplete\":0,\"incorrect\":0,\"skipped\":0}")
                + "}"));
  }

  // ---- duplicate keys

  @Test
  void aDuplicateUnitKeyIsCorruptNotLastOneWins() throws IOException {
    assertCorrupt(document("{\"DS-ARRAY-001\":" + unit("") + ",\"DS-ARRAY-001\":" + unit("") + "}"));
  }

  @Test
  void aDuplicateTopLevelKeyIsCorrupt() throws IOException {
    assertCorrupt(
        "{\"schemaVersion\":" + ProgressFile.CURRENT_SCHEMA + ",\"units\":{},\"units\":{}}");
  }

  @Test
  void aDuplicateFieldInsideAnAttemptIsCorrupt() throws IOException {
    assertCorrupt(
        document(
            "{\"DS-ARRAY-001\":"
                + unit("{\"at\":\"2026-12-28T10:00:00Z\",\"profile\":\"FULL\",\"outcome\":\"COMPLETE\","
                    + "\"passed\":1,\"passed\":9,\"incomplete\":0,\"incorrect\":0,\"skipped\":0,"
                    + "\"assisted\":false}")
                + "}"));
  }

  // ---- unit identifiers

  @Test
  void anInvalidUnitIdentifierIsCorrupt() throws IOException {
    for (String id : List.of("A-1", "ds-array-001", "DS-ARRAY-1", "DS-ARRAY-0001", "XX-ARRAY-001", "", " DS-ARRAY-001")) {
      Files.createDirectories(file.getParent());
      Files.writeString(file, document("{\"" + id + "\":" + unit("") + "}"), StandardCharsets.UTF_8);
      assertThatThrownBy(() -> store.load()).as("id '" + id + "'").isInstanceOf(ProgressStoreException.class);
    }
  }

  @Test
  void anInvalidUnitIdentifierCannotBeRecordedEither() {
    assertThatThrownBy(() -> ProgressFile.empty().withStarted("not-a-unit", NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("not-a-unit");
  }

  // ---- contradictory attempts and nested values

  @Test
  void aCompleteAttemptWithFailuresIsCorrupt() throws IOException {
    assertCorrupt(document("{\"DS-ARRAY-001\":" + unit(attempt("COMPLETE", 5, 0, 1, 0)) + "}"));
  }

  @Test
  void aCompleteAttemptWithNoPassedTestsIsCorrupt() throws IOException {
    assertCorrupt(document("{\"DS-ARRAY-001\":" + unit(attempt("COMPLETE", 0, 0, 0, 0)) + "}"));
  }

  @Test
  void anIncorrectAttemptWithNoFailuresIsCorrupt() throws IOException {
    assertCorrupt(document("{\"DS-ARRAY-001\":" + unit(attempt("INCORRECT", 5, 2, 0, 0)) + "}"));
  }

  @Test
  void anIncompleteAttemptWithNoIncompleteEvidenceIsCorrupt() throws IOException {
    assertCorrupt(document("{\"DS-ARRAY-001\":" + unit(attempt("INCOMPLETE", 5, 0, 0, 0)) + "}"));
  }

  @Test
  void anAttemptMarkedAssistedWithNoHintOrSolutionViewedIsCorrupt() throws IOException {
    assertCorrupt(
        document(
            "{\"DS-ARRAY-001\":"
                + unit(attempt("COMPLETE", 5, 0, 0, 0).replace("\"assisted\":false", "\"assisted\":true"))
                + "}"));
  }

  @Test
  void anAttemptAtAnInvalidTimeIsCorrupt() throws IOException {
    assertCorrupt(
        document(
            "{\"DS-ARRAY-001\":" + unit(attempt("COMPLETE", 5, 0, 0, 0).replace("2026-12-28T10:00:00Z", "later")) + "}"));
  }

  @Test
  void aStringWhereANumberBelongsIsCorrupt() throws IOException {
    assertCorrupt(
        document(
            "{\"DS-ARRAY-001\":" + unit(attempt("COMPLETE", 5, 0, 0, 0).replace("\"passed\":5", "\"passed\":\"5\"")) + "}"));
  }

  @Test
  void aFractionalCountIsCorrupt() throws IOException {
    assertCorrupt(
        document(
            "{\"DS-ARRAY-001\":" + unit(attempt("COMPLETE", 5, 0, 0, 0).replace("\"passed\":5", "\"passed\":5.5")) + "}"));
  }

  // ---- absent versus malformed

  @Test
  void aGenuinelyAbsentFileIsEmptyProgressAndIsCreatedByTheFirstUpdate() throws IOException {
    assertThat(store.load().units()).isEmpty();
    store.update(p -> p.withStarted("DS-ARRAY-001", NOW));
    assertThat(Files.exists(file)).isTrue();
    assertThat(store.load().hasUnit("DS-ARRAY-001")).isTrue();
  }

  @Test
  void aDirectoryWhereTheFileShouldBeIsAnIoErrorNotEmptyProgress() throws IOException {
    Files.createDirectories(file);
    assertThatThrownBy(() -> store.load())
        .isInstanceOfSatisfying(
            ProgressStoreException.class,
            e -> assertThat(e.kind()).isEqualTo(ProgressStoreException.Kind.IO));
    assertThatThrownBy(() -> store.update(p -> p.withStarted("DS-ARRAY-001", NOW)))
        .isInstanceOf(ProgressStoreException.class);
    assertThat(Files.isDirectory(file)).isTrue();
  }

  @Test
  void aDanglingSymlinkIsNotTreatedAsAnAbsentFile() throws IOException {
    Files.createDirectories(file.getParent());
    try {
      Files.createSymbolicLink(file, dir.resolve("no-such-target.json"));
    } catch (UnsupportedOperationException | IOException e) {
      org.junit.jupiter.api.Assumptions.abort("symbolic links are not available here");
    }
    assertThatThrownBy(() -> store.update(p -> p.withStarted("DS-ARRAY-001", NOW)))
        .isInstanceOf(ProgressStoreException.class);
    assertThat(Files.isSymbolicLink(file)).isTrue();
    try (Stream<Path> siblings = Files.list(file.getParent())) {
      assertThat(siblings.map(p -> p.getFileName().toString()))
          .as("nothing was created in place of the unreadable file")
          .doesNotContain("progress.json.tmp");
    }
  }

  // ---- a well-formed file is still accepted

  @Test
  void aCompleteWellFormedDocumentLoads() throws IOException {
    Files.createDirectories(file.getParent());
    Files.writeString(
        file, document("{\"DS-ARRAY-001\":" + unit(attempt("COMPLETE", 5, 0, 0, 0)) + "}"), StandardCharsets.UTF_8);
    assertThat(store.load().unit("DS-ARRAY-001").attempts()).hasSize(1);
  }
}

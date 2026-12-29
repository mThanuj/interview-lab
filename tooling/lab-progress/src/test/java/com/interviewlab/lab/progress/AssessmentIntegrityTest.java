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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The integrity guarantees of Independent Reviews 002 and 003 extend to the assessment fields
 * (G3): the schema is strict, an assessment attempt must agree with its own counts, an assisted
 * attempt needs a hint or solution on record, and a corrupt file is left exactly as it was.
 */
class AssessmentIntegrityTest {

  private static final Instant NOW = Instant.parse("2026-12-29T12:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

  @TempDir Path dir;
  private Path file;
  private ProgressStore store;

  @BeforeEach
  void setUp() {
    file = dir.resolve(".lab").resolve("progress.json");
    store = new ProgressStore(file, CLOCK);
  }

  private static String assessment(String at, String outcome, int passed, int incomplete, int incorrect, int skipped, boolean assisted) {
    return "{\"at\":\"" + at + "\",\"outcome\":\"" + outcome + "\",\"passed\":" + passed + ",\"incomplete\":" + incomplete
        + ",\"incorrect\":" + incorrect + ",\"skipped\":" + skipped + ",\"assisted\":" + assisted + "}";
  }

  private static String good(boolean assisted) {
    return assessment("2026-12-29T10:00:00Z", "COMPLETE", 4, 0, 0, 0, assisted);
  }

  private static String unit(int hintLevel, boolean solutionViewed, String assessments, String strictSince) {
    return "{\"startedAt\":null,\"hintLevel\":" + hintLevel + ",\"solutionViewed\":" + solutionViewed
        + ",\"attempts\":[],\"assessments\":" + assessments + ",\"strictSince\":" + strictSince + "}";
  }

  private static String document(String unit) {
    return "{\"schemaVersion\":" + ProgressFile.CURRENT_SCHEMA + ",\"units\":{\"DS-ARRAY-001\":" + unit + "}}";
  }

  private void assertCorrupt(String content) throws IOException {
    Files.createDirectories(file.getParent());
    Files.writeString(file, content, StandardCharsets.UTF_8);
    byte[] original = Files.readAllBytes(file);
    assertThatThrownBy(() -> store.load())
        .as("load must refuse: " + content)
        .isInstanceOfSatisfying(ProgressStoreException.class, e -> assertThat(e.kind()).isEqualTo(ProgressStoreException.Kind.CORRUPT));
    boolean[] applied = {false};
    assertThatThrownBy(() -> store.update(p -> {
          applied[0] = true;
          return p;
        }))
        .isInstanceOf(ProgressStoreException.class);
    assertThat(applied[0]).as("the change must not run on a malformed file").isFalse();
    assertThat(Files.readAllBytes(file)).as("the original bytes are preserved").isEqualTo(original);
  }

  private UnitProgress loaded(String unit) throws IOException {
    Files.createDirectories(file.getParent());
    Files.writeString(file, document(unit), StandardCharsets.UTF_8);
    return store.load().unit("DS-ARRAY-001");
  }

  // ---- a valid document round-trips

  @Test
  void aValidDocumentWithAssessmentsAndStrictModeIsRead() throws IOException {
    UnitProgress u = loaded(unit(1, false, "[" + good(true) + "]", "\"2026-12-29T09:00:00Z\""));
    assertThat(u.assessments()).singleElement().satisfies(a -> {
      assertThat(a.outcome()).isEqualTo(Outcome.COMPLETE);
      assertThat(a.assisted()).isTrue();
    });
    assertThat(u.strictSince()).isEqualTo("2026-12-29T09:00:00Z");
  }

  @Test
  void whatIsWrittenIsWhatIsReadIncludingTheAssessmentFields() {
    VerifiedFixture f = new VerifiedFixture();
    store.update(p -> p.withHint("DS-ARRAY-001", 1).withAssessmentOpened("DS-ARRAY-001", NOW).withAssessment(f.report(), f.scope(), "run", NOW));
    ProgressFile read = new ProgressStore(file, CLOCK).load();
    assertThat(read.unit("DS-ARRAY-001").assessments()).hasSize(1);
    assertThat(read.unit("DS-ARRAY-001").assessments().get(0).assisted()).isTrue();
    assertThat(read.unit("DS-ARRAY-001").strictSince()).isEqualTo(NOW.toString());
  }

  // ---- the schema is strict

  @Test
  void aMissingAssessmentsListIsCorruptNotNoAssessments() throws IOException {
    assertCorrupt(document("{\"startedAt\":null,\"hintLevel\":0,\"solutionViewed\":false,\"attempts\":[],\"strictSince\":null}"));
  }

  @Test
  void anExplicitNullAssessmentsListIsCorrupt() throws IOException {
    assertCorrupt(document(unit(0, false, "null", "null")));
  }

  @Test
  void aMissingStrictSinceFieldIsCorruptBecauseEveryFieldIsWrittenExplicitly() throws IOException {
    assertCorrupt(document("{\"startedAt\":null,\"hintLevel\":0,\"solutionViewed\":false,\"attempts\":[],\"assessments\":[]}"));
  }

  @Test
  void aNullAssessmentInTheListIsCorrupt() throws IOException {
    assertCorrupt(document(unit(0, false, "[null]", "null")));
  }

  @Test
  void aBadStrictSinceTimeIsCorrupt() throws IOException {
    assertCorrupt(document(unit(0, false, "[]", "\"tomorrow\"")));
  }

  @Test
  void aMissingAssessmentFieldIsCorrupt() throws IOException {
    assertCorrupt(
        document(unit(0, false, "[{\"at\":\"2026-12-29T10:00:00Z\",\"outcome\":\"COMPLETE\",\"passed\":4,\"incomplete\":0,\"incorrect\":0,\"assisted\":false}]", "null")));
    assertCorrupt(
        document(unit(0, false, "[{\"at\":\"2026-12-29T10:00:00Z\",\"outcome\":\"COMPLETE\",\"passed\":4,\"incomplete\":0,\"incorrect\":0,\"skipped\":0}]", "null")));
  }

  @Test
  void anUnknownAssessmentFieldIsCorrupt() throws IOException {
    assertCorrupt(
        document(unit(0, false, "[{\"at\":\"2026-12-29T10:00:00Z\",\"outcome\":\"COMPLETE\",\"passed\":4,\"incomplete\":0,\"incorrect\":0,\"skipped\":0,\"assisted\":false,\"profile\":\"FULL\"}]", "null")));
  }

  @Test
  void aDuplicateFieldInsideAnAssessmentIsCorrupt() throws IOException {
    assertCorrupt(
        document(unit(0, false, "[{\"at\":\"2026-12-29T10:00:00Z\",\"outcome\":\"COMPLETE\",\"passed\":4,\"passed\":9,\"incomplete\":0,\"incorrect\":0,\"skipped\":0,\"assisted\":false}]", "null")));
  }

  @Test
  void anUnknownOutcomeIsCorrupt() throws IOException {
    assertCorrupt(document(unit(0, false, "[" + assessment("2026-12-29T10:00:00Z", "PERFECT", 4, 0, 0, 0, false) + "]", "null")));
  }

  @Test
  void aFractionalCountIsCorrupt() throws IOException {
    assertCorrupt(
        document(unit(0, false, "[{\"at\":\"2026-12-29T10:00:00Z\",\"outcome\":\"COMPLETE\",\"passed\":4.0,\"incomplete\":0,\"incorrect\":0,\"skipped\":0,\"assisted\":false}]", "null")));
  }

  // ---- the evidence rules

  @Test
  void anAssessmentWhoseOutcomeContradictsItsCountsIsCorrupt() throws IOException {
    assertCorrupt(document(unit(0, false, "[" + assessment("2026-12-29T10:00:00Z", "COMPLETE", 4, 0, 1, 0, false) + "]", "null")));
    assertCorrupt(document(unit(0, false, "[" + assessment("2026-12-29T10:00:00Z", "COMPLETE", 0, 0, 0, 0, false) + "]", "null")));
    assertCorrupt(document(unit(0, false, "[" + assessment("2026-12-29T10:00:00Z", "INCORRECT", 4, 0, 0, 0, false) + "]", "null")));
    assertCorrupt(document(unit(0, false, "[" + assessment("2026-12-29T10:00:00Z", "INCOMPLETE", 4, 0, 0, 0, false) + "]", "null")));
    assertCorrupt(document(unit(0, false, "[" + assessment("2026-12-29T10:00:00Z", "COMPLETE", -1, 0, 0, 0, false) + "]", "null")));
  }

  @Test
  void anAssistedAssessmentWithNoHintOrSolutionOnRecordIsCorrupt() throws IOException {
    assertCorrupt(document(unit(0, false, "[" + good(true) + "]", "null")));
  }

  @Test
  void anAssistedAssessmentIsFineWhenAHintOrTheSolutionIsOnRecord() throws IOException {
    assertThat(loaded(unit(1, false, "[" + good(true) + "]", "null")).assessments()).hasSize(1);
    assertThat(loaded(unit(0, true, "[" + good(true) + "]", "null")).assessments()).hasSize(1);
  }

  @Test
  void assistanceNeverRevertsSoAnUnassistedAttemptCannotFollowAnAssistedOne() throws IOException {
    String assistedThenNot =
        "[" + assessment("2026-12-29T10:00:00Z", "COMPLETE", 4, 0, 0, 0, true) + "," + assessment("2026-12-29T11:00:00Z", "COMPLETE", 4, 0, 0, 0, false) + "]";
    assertCorrupt(document(unit(1, false, assistedThenNot, "null")));
    String notThenAssisted =
        "[" + assessment("2026-12-29T10:00:00Z", "COMPLETE", 4, 0, 0, 0, false) + "," + assessment("2026-12-29T11:00:00Z", "COMPLETE", 4, 0, 0, 0, true) + "]";
    assertThat(loaded(unit(1, false, notThenAssisted, "null")).assessments()).extracting(AssessmentAttempt::assisted).containsExactly(false, true);
  }

  @Test
  void aTamperedFileIsNeverOverwrittenByAnUpdate() throws IOException {
    assertCorrupt(document(unit(0, false, "[" + good(true) + "]", "null")));
    assertThat(Files.list(file.getParent()).map(p -> p.getFileName().toString()).filter(n -> n.contains(".corrupt-")).count()).isEqualTo(1);
  }

  // ---- strict mode survives the store: the refusal is atomic with the write

  @Test
  void aHintUpdateWhileTheAssessmentIsOpenIsRefusedAndWritesNothing() throws IOException {
    store.update(p -> p.withAssessmentOpened("DS-ARRAY-001", NOW));
    byte[] before = Files.readAllBytes(file);
    assertThatThrownBy(() -> store.update(p -> p.withHint("DS-ARRAY-001", 1))).isInstanceOf(StrictModeException.class);
    assertThatThrownBy(() -> store.update(p -> p.withSolutionViewed("DS-ARRAY-001"))).isInstanceOf(StrictModeException.class);
    assertThat(Files.readAllBytes(file)).isEqualTo(before);
    assertThat(new ProgressStore(file, CLOCK).load().unit("DS-ARRAY-001").hintLevel()).isZero();
    store.update(p -> p.withAssessmentClosed("DS-ARRAY-001").withHint("DS-ARRAY-001", 1));
    assertThat(store.load().unit("DS-ARRAY-001").hintLevel()).isEqualTo(1);
  }

  // ---- the model refuses the same things when a value is built directly

  @Test
  void aUnitCannotBeBuiltWithoutAnAssessmentsListOrWithANullInIt() {
    assertThatThrownBy(() -> new UnitProgress(null, 0, false, java.util.List.of(), null, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("assessments is required");
    assertThatThrownBy(() -> new UnitProgress(null, 0, false, java.util.List.of(), java.util.Arrays.asList((AssessmentAttempt) null), null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("must not contain null");
  }

  @Test
  void aUnitCannotBeBuiltWithABadStrictModeTime() {
    assertThatThrownBy(() -> new UnitProgress(null, 0, false, java.util.List.of(), java.util.List.of(), "tomorrow"))
        .isInstanceOf(RuntimeException.class);
  }

  @Test
  void aUnitCannotBeBuiltWithAnUnassistedAttemptAfterAnAssistedOneOrAnAssistedOneWithoutHistory() {
    AssessmentAttempt helped = AssessmentAttempt.of(NOW, Outcome.COMPLETE, 1, 0, 0, 0, true);
    AssessmentAttempt alone = AssessmentAttempt.of(NOW.plusSeconds(1), Outcome.COMPLETE, 1, 0, 0, 0, false);
    assertThatThrownBy(() -> new UnitProgress(null, 1, false, java.util.List.of(), java.util.List.of(helped, alone), null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("never reverts");
    assertThatThrownBy(() -> new UnitProgress(null, 0, false, java.util.List.of(), java.util.List.of(helped), null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("no hint or solution");
    assertThat(new UnitProgress(null, 0, true, java.util.List.of(), java.util.List.of(helped), null).assessments()).hasSize(1);
    assertThat(new UnitProgress(null, 1, false, java.util.List.of(), java.util.List.of(alone, helped), null).assessments()).hasSize(2);
  }

  /** A real verified report, to write through the store. */
  private static final class VerifiedFixture {
    com.interviewlab.lab.verify.VerificationScope scope() {
      return com.interviewlab.lab.verify.VerificationScope.of(
          "DS-ARRAY-001", "assessment", java.util.List.of(com.interviewlab.lab.verify.ExpectedTest.single("p.AAssessmentTest", "t")));
    }

    com.interviewlab.lab.verify.VerdictReport report() {
      return new com.interviewlab.lab.verify.VerdictReport(
          com.interviewlab.lab.verify.Verdict.COMPLETE, 1, 0, 0, 0, 0, java.util.List.of(), java.util.List.of(), "run", scope());
    }
  }
}

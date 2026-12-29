package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Independent Review 007, F-022: a failure while replacing a portal must not lose the previous one. */
class OutputFailureTest {

  @TempDir Path tmp;
  Path repo;
  Path out;
  List<String> v1;

  @BeforeEach
  void anExistingPortal() throws Exception {
    repo = RepoFixture.create(tmp.resolve("repo")).root();
    out = tmp.resolve("site");
    OutputDirectory.replace(OutputDirectory.resolve(repo, out), NioFileOps.INSTANCE, OutputReplacementTest.site(NioFileOps.INSTANCE, "v1"));
    v1 = TestTrees.describe(out);
  }

  private OutputDirectory.Target target() throws IOException {
    return OutputDirectory.resolve(repo, out);
  }

  private static boolean isRenameInto(FaultOps.Op op, Path out) {
    return op.kind() == FaultOps.Kind.RENAME && out.equals(op.target());
  }

  @Test
  void aFailureWhileWritingTheStageLeavesThePreviousSiteAndNoStage() throws Exception {
    OutputDirectory.Populate failsHalfway =
        stage -> {
          Files.writeString(stage.resolve("half.html"), "half");
          throw new IOException("disk full");
        };
    assertThatThrownBy(() -> OutputDirectory.replace(target(), NioFileOps.INSTANCE, failsHalfway)).hasMessageContaining("disk full");
    assertThat(TestTrees.describe(out)).isEqualTo(v1);
    assertThat(TestTrees.names(tmp)).noneMatch(n -> n.contains(".build-") || n.contains(".old-"));
  }

  @Test
  void aFailureOfTheRenameThatPutsTheNewSiteInPlaceRestoresThePreviousSite() throws Exception {
    Path canonicalOut = target().canonicalOut();
    FaultOps ops = FaultOps.failing(op -> isRenameInto(op, canonicalOut) && op.path().getFileName().toString().contains(".build-"));
    assertThatThrownBy(() -> OutputDirectory.replace(target(), ops, OutputReplacementTest.site(ops, "v2"))).isInstanceOf(IOException.class).hasMessageContaining("injected fault");
    assertThat(TestTrees.describe(out)).isEqualTo(v1);
    assertThat(TestTrees.names(tmp)).noneMatch(n -> n.contains(".build-") || n.contains(".old-"));
  }

  @Test
  void ifTheRestoreAlsoFailsTheExceptionSaysWherePreviousSiteIsAndNothingIsDeleted() throws Exception {
    Path canonicalOut = target().canonicalOut();
    FaultOps ops = FaultOps.failing(op -> isRenameInto(op, canonicalOut));
    assertThatThrownBy(() -> OutputDirectory.replace(target(), ops, OutputReplacementTest.site(ops, "v2")))
        .isInstanceOfSatisfying(
            PreviousPortalPreservedException.class,
            e -> {
              assertThat(e.preservedAt().getFileName().toString()).contains(".old-");
              try {
                assertThat(TestTrees.describe(e.preservedAt())).as("the previous site, complete and unchanged").isEqualTo(v1);
              } catch (Exception inner) {
                throw new AssertionError(inner);
              }
            });
    assertThat(out).doesNotExist();
  }

  @Test
  void aFailureToDeleteTheOldSiteIsOnlyAWarningAndTheNewSiteIsInPlace() throws Exception {
    FaultOps ops = FaultOps.failing(op -> op.kind() == FaultOps.Kind.DELETE_TREE && op.path().getFileName().toString().contains(".old-"));
    List<String> warnings = OutputDirectory.replace(target(), ops, OutputReplacementTest.site(ops, "v2"));
    assertThat(out.resolve("index.html")).hasContent("index v2");
    assertThat(warnings).singleElement().asString().contains(".old-").contains("could not be deleted");
  }
}

package com.interviewlab.lab.docs;

import static com.interviewlab.lab.docs.PublicationPolicy.Kind.ASSET;
import static com.interviewlab.lab.docs.PublicationPolicy.Kind.ESCAPES;
import static com.interviewlab.lab.docs.PublicationPolicy.Kind.EXCLUDED;
import static com.interviewlab.lab.docs.PublicationPolicy.Kind.OUTSIDE_ROOTS;
import static com.interviewlab.lab.docs.PublicationPolicy.Kind.PAGE;
import static com.interviewlab.lab.docs.PublicationPolicy.Kind.SYMLINK;
import static com.interviewlab.lab.docs.PublicationPolicy.Kind.UNTRACKED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PublicationPolicyTest {

  private static final String UNIT = "010-d/010-foundation/010-t/010-s/010-u";
  private static final String UNIT_DIR = "curriculum/" + UNIT;

  @TempDir Path tmp;

  private PublicationPolicy policy(RepoFixture repo) throws IOException {
    return new PublicationPolicy(repo.root(), repo.tracked(), repo.load().units());
  }

  private static void posixOnly() {
    assumeTrue(!System.getProperty("os.name", "").toLowerCase().contains("win"), "needs symbolic links");
  }

  @Test
  void theDecisionTable() throws Exception {
    RepoFixture repo = RepoFixture.create(tmp.resolve("r")).unit("U-1", UNIT, "hints/");
    for (String path : List.of("docs/a.md", "docs/img/a.png", "docs/img/B.SVG", "docs/data.csv", ".lab/x", "reference-solutions/a.md",
        "curriculum/_templates/unit/README.md", "modules/m/A.java", UNIT_DIR + "/hints/1.md", "CONTRIBUTING.md")) {
      repo.write(path, "x");
    }
    PublicationPolicy policy = policy(repo);
    assertThat(policy.decide("README.md").kind()).isEqualTo(PAGE);
    assertThat(policy.decide("CONTRIBUTING.md").kind()).isEqualTo(PAGE);
    assertThat(policy.decide("docs/a.md").kind()).isEqualTo(PAGE);
    assertThat(policy.decide(UNIT_DIR + "/README.md").kind()).isEqualTo(PAGE);
    assertThat(policy.decide("docs/img/a.png").kind()).isEqualTo(ASSET);
    assertThat(policy.decide("docs/img/B.SVG").kind()).isEqualTo(ASSET);
    assertThat(policy.decide("docs/data.csv").kind()).isEqualTo(EXCLUDED);
    assertThat(policy.decide(UNIT_DIR + "/unit.yaml").kind()).isEqualTo(EXCLUDED);
    assertThat(policy.decide(".lab/x").kind()).isEqualTo(OUTSIDE_ROOTS);
    assertThat(policy.decide("reference-solutions/a.md").kind()).isEqualTo(OUTSIDE_ROOTS);
    assertThat(policy.decide("modules/m/A.java").kind()).isEqualTo(OUTSIDE_ROOTS);
    assertThat(policy.decide("curriculum/_templates/unit/README.md").kind()).isEqualTo(EXCLUDED);
    assertThat(policy.decide(UNIT_DIR + "/hints/1.md").kind()).isEqualTo(EXCLUDED);
    assertThat(policy.decide("README.md").published()).isTrue();
    assertThat(policy.decide("docs/img/a.png").published()).isTrue();
    assertThat(policy.decide(UNIT_DIR + "/hints/1.md").published()).isFalse();
  }

  @Test
  void aDeclaredHintsDirectoryIsExcludedWhateverItIsCalled() throws Exception {
    RepoFixture repo = RepoFixture.create(tmp.resolve("r")).unit("U-1", UNIT, "help/").write(UNIT_DIR + "/help/1.md", "x").write(UNIT_DIR + "/help/deeper/2.md", "x");
    PublicationPolicy policy = policy(repo);
    assertThat(policy.decide(UNIT_DIR + "/help/1.md")).isEqualTo(new PublicationPolicy.Decision(EXCLUDED, "hint"));
    assertThat(policy.decide(UNIT_DIR + "/help/deeper/2.md").kind()).isEqualTo(EXCLUDED);
  }

  @Test
  void exclusionNamesMatchCaseInsensitively() throws Exception {
    RepoFixture repo = RepoFixture.create(tmp.resolve("r")).unit("U-1", UNIT, "help/");
    PublicationPolicy policy = policy(repo);
    assertThat(policy.decide("curriculum/x/HINTS/1.md").kind()).isEqualTo(EXCLUDED);
    assertThat(policy.decide("curriculum/x/Hints/sub/1.md").kind()).isEqualTo(EXCLUDED);
    assertThat(policy.decide(UNIT_DIR + "/HELP/1.md").kind()).isEqualTo(EXCLUDED);
    assertThat(policy.decide("curriculum/_TEMPLATES/unit/README.md").kind()).isEqualTo(EXCLUDED);
    assertThat(policy.decide("docs/Reference-Solutions/x.md").kind()).isEqualTo(EXCLUDED);
    assertThat(policy.decide("docs/.LAB/x.md").kind()).isEqualTo(EXCLUDED);
  }

  @Test
  void aFileThatIsNotTrackedIsNotPublishable() throws Exception {
    RepoFixture repo = RepoFixture.create(tmp.resolve("r")).untracked("docs/notes.md", "personal");
    assertThat(policy(repo).decide("docs/notes.md").kind()).isEqualTo(UNTRACKED);
  }

  @Test
  void dotDotSegmentsThatLeaveTheRepositoryAreAnEscapeAndOthersAreNormalised() throws Exception {
    RepoFixture repo = RepoFixture.create(tmp.resolve("r")).write("docs/a.md", "x");
    PublicationPolicy policy = policy(repo);
    assertThat(policy.decide("docs/../../outside.md").kind()).isEqualTo(ESCAPES);
    assertThat(policy.decide("../outside.md").kind()).isEqualTo(ESCAPES);
    assertThat(policy.decide("/etc/passwd").kind()).isEqualTo(ESCAPES);
    assertThat(policy.decide("docs\\a.md").kind()).isEqualTo(ESCAPES);
    assertThat(policy.decide("docs/x/../a.md").kind()).isEqualTo(PAGE);
  }

  @Test
  void aSymbolicLinkedDirectoryOrFileIsNeverPublished() throws Exception {
    posixOnly();
    RepoFixture repo = RepoFixture.create(tmp.resolve("r")).unit("U-1", UNIT, "hints/").write(UNIT_DIR + "/hints/1.md", "x");
    Files.createDirectories(repo.root().resolve("docs"));
    Files.createSymbolicLink(repo.root().resolve("docs/alias"), repo.root().resolve(UNIT_DIR + "/hints"));
    Files.createDirectories(repo.root().resolve(".lab"));
    Files.writeString(repo.root().resolve(".lab/progress.json"), "{}");
    Files.createSymbolicLink(repo.root().resolve("docs/p.md"), repo.root().resolve(".lab/progress.json"));
    PublicationPolicy policy = policy(repo);
    assertThat(policy.decide("docs/alias/1.md").kind()).isEqualTo(SYMLINK);
    assertThat(policy.decide("docs/p.md").kind()).isEqualTo(SYMLINK);
  }

  @Test
  void aSymbolicLinkInAParentDirectoryIsNotFollowed() throws Exception {
    posixOnly();
    RepoFixture repo = RepoFixture.create(tmp.resolve("r")).write("reference-solutions/x.md", "x");
    Files.createDirectories(repo.root().resolve("docs"));
    Files.createSymbolicLink(repo.root().resolve("docs/up"), repo.root());
    assertThat(policy(repo).decide("docs/up/reference-solutions/x.md").kind()).isEqualTo(SYMLINK);
  }

  @Test
  void theDecisionDoesNotChangeWhenCalledManyTimes() throws Exception {
    RepoFixture repo = RepoFixture.create(tmp.resolve("r")).write("docs/a.md", "x");
    PublicationPolicy policy = policy(repo);
    List<PublicationPolicy.Decision> seen = new ArrayList<>();
    for (int i = 0; i < 5; i++) {
      seen.add(policy.decide("docs/a.md"));
    }
    assertThat(seen).containsOnly(new PublicationPolicy.Decision(PAGE, ""));
  }
}

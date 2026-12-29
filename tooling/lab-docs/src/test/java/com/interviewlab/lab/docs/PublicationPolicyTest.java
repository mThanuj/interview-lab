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

  // ---- Gap 1 (Review 007 follow-up): publication roots are matched on the real spelling of the path.
  // On a case-insensitive file system (the macOS default) "DOCS/a.md" is the real file docs/a.md, so it must
  // be judged as that file; on a case-sensitive one it names no file. Each test says which branch ran.

  private static String upperFirstSegment(String path) {
    int slash = path.indexOf('/');
    return path.substring(0, slash).toUpperCase(java.util.Locale.ROOT) + path.substring(slash);
  }

  private static boolean sameFile(RepoFixture repo, String respelled) {
    return Files.exists(repo.root().resolve(respelled));
  }

  @Test
  void aRespelledPublicationRootReachesTheSameDecisionAsTheRealPath() throws Exception {
    RepoFixture repo = RepoFixture.create(tmp.resolve("r")).write("docs/a.md", "x").write("curriculum/c/README.md", "x").write("docs/img/a.png", "x").write("CONTRIBUTING.md", "x");
    PublicationPolicy policy = policy(repo);
    if (sameFile(repo, "DOCS/a.md")) {
      // Branch that ran where the file system ignores case: the real file decides.
      assertThat(policy.decide("DOCS/a.md").kind()).isEqualTo(PAGE);
      assertThat(policy.decide("Docs/A.MD").kind()).isEqualTo(PAGE);
      assertThat(policy.decide("CURRICULUM/c/readme.md").kind()).isEqualTo(PAGE);
      assertThat(policy.decide("docs/IMG/A.PNG").kind()).isEqualTo(ASSET);
      assertThat(policy.decide("contributing.MD").kind()).isEqualTo(PAGE);
    } else {
      // Branch that ran on a case-sensitive file system: these names do not exist, so nothing is published.
      assertThat(policy.decide("DOCS/a.md").published()).isFalse();
      assertThat(policy.decide("CURRICULUM/c/readme.md").published()).isFalse();
      assertThat(policy.decide("contributing.MD").published()).isFalse();
    }
  }

  @Test
  void theCanonicalSpellingIsTheTrackedOne() throws Exception {
    RepoFixture repo = RepoFixture.create(tmp.resolve("r")).write("docs/a.md", "x").write("modules/m/A.java", "x");
    PublicationPolicy policy = policy(repo);
    assertThat(policy.canonicalPath("docs/a.md")).isEqualTo("docs/a.md");
    assertThat(policy.canonicalPath("docs/x/../a.md")).isEqualTo("docs/a.md");
    assertThat(policy.canonicalPath("docs/missing.md")).isNull();
    assertThat(policy.canonicalPath("../outside.md")).isNull();
    assertThat(policy.canonicalPath("docs\\a.md")).isNull();
    if (sameFile(repo, "DOCS/A.MD")) {
      assertThat(policy.canonicalPath("DOCS/A.MD")).isEqualTo("docs/a.md");
      assertThat(policy.canonicalPath("MODULES/M/a.JAVA")).isEqualTo("modules/m/A.java");
    } else {
      assertThat(policy.canonicalPath("DOCS/A.MD")).isNull();
    }
  }

  @Test
  void anExcludedFileStaysExcludedInEverySpellingOfItsRoot() throws Exception {
    RepoFixture repo = RepoFixture.create(tmp.resolve("r")).unit("U-1", UNIT, "Help/").write(UNIT_DIR + "/Help/1.md", "x").write(UNIT_DIR + "/hints/9.md", "x")
        .write("docs/.lab/x.md", "x").write("docs/node_modules/x.md", "x").write("curriculum/_templates/t.md", "x").write("docs/reference-solutions/r.md", "x")
        .write("docs/target/t.md", "x").write("docs/img/hints/p.png", "x");
    PublicationPolicy policy = policy(repo);
    List<String> excluded = List.of(UNIT_DIR + "/Help/1.md", UNIT_DIR + "/hints/9.md", "docs/.lab/x.md", "docs/node_modules/x.md", "curriculum/_templates/t.md",
        "docs/reference-solutions/r.md", "docs/target/t.md", "docs/img/hints/p.png");
    for (String path : excluded) {
      for (String spelling : List.of(path, path.toUpperCase(java.util.Locale.ROOT), upperFirstSegment(path))) {
        PublicationPolicy.Decision decision = policy.decide(spelling);
        assertThat(decision.published()).as(spelling).isFalse();
        if (sameFile(repo, spelling)) {
          // The respelled path reaches the real excluded file (case-insensitive file system): it is EXCLUDED, never merely outside the roots.
          assertThat(decision.kind()).as(spelling).isEqualTo(EXCLUDED);
        }
      }
    }
  }

  @Test
  void aRespelledPathToAFileOutsideTheRootsIsStillOutsideTheRoots() throws Exception {
    RepoFixture repo = RepoFixture.create(tmp.resolve("r")).write("modules/m/A.java", "x").write("tooling/t.md", "x");
    PublicationPolicy policy = policy(repo);
    assertThat(policy.decide("MODULES/m/A.java").published()).isFalse();
    assertThat(policy.decide("Tooling/t.md").published()).isFalse();
    if (sameFile(repo, "TOOLING/t.md")) {
      assertThat(policy.decide("Tooling/t.md").kind()).isEqualTo(OUTSIDE_ROOTS);
    }
  }

  @Test
  void aRespelledUntrackedFileIsStillUntracked() throws Exception {
    RepoFixture repo = RepoFixture.create(tmp.resolve("r")).untracked("docs/notes.md", "personal");
    PublicationPolicy policy = policy(repo);
    assertThat(policy.decide("DOCS/NOTES.md").published()).isFalse();
    if (sameFile(repo, "DOCS/NOTES.md")) {
      assertThat(policy.decide("DOCS/NOTES.md").kind()).isEqualTo(UNTRACKED);
    }
  }

  @Test
  void aRespelledPathThroughASymbolicLinkIsStillASymlink() throws Exception {
    posixOnly();
    RepoFixture repo = RepoFixture.create(tmp.resolve("r")).write("reference-solutions/x.md", "x");
    Files.createDirectories(repo.root().resolve("docs"));
    Files.createSymbolicLink(repo.root().resolve("docs/alias"), repo.root().resolve("reference-solutions"));
    PublicationPolicy policy = policy(repo);
    assertThat(policy.decide("DOCS/ALIAS/x.md").published()).isFalse();
    assertThat(policy.decide("docs/alias/x.md").kind()).isEqualTo(SYMLINK);
    assertThat(policy.canonicalPath("docs/alias/x.md")).isNull();
    if (sameFile(repo, "DOCS/alias/x.md")) {
      assertThat(policy.decide("DOCS/alias/x.md").kind()).isEqualTo(SYMLINK);
      assertThat(policy.canonicalPath("DOCS/alias/x.md")).isNull();
    }
  }

  @Test
  void aHintsDirectoryStaysExcludedWhateverUnicodeFormTheFileSystemOrTheLinkUses() throws Exception {
    // "ü" as one character (composed) and as "u" plus a combining diaeresis (decomposed). A file system that
    // ignores the difference (APFS) reaches the same directory by either spelling, and the policy must
    // exclude it by either one; a file system that keeps them apart has two names and one of them is absent.
    String composed = "hilfe-\u00fc";
    String decomposed = "hilfe-u\u0308";
    for (String[] onDisk : new String[][] {{composed, decomposed}, {decomposed, composed}}) {
      Path root = tmp.resolve("u" + (onDisk[0].equals(composed) ? "1" : "2"));
      RepoFixture repo = RepoFixture.create(root).unit("U-1", UNIT, composed + "/").write(UNIT_DIR + "/" + onDisk[0] + "/1.md", "x");
      PublicationPolicy policy = policy(repo);
      String written = UNIT_DIR + "/" + onDisk[1] + "/1.md";
      assertThat(policy.decide(UNIT_DIR + "/" + onDisk[0] + "/1.md").kind()).isEqualTo(EXCLUDED);
      assertThat(policy.decide(written).published()).isFalse();
      if (sameFile(repo, written)) {
        // Branch that ran where both spellings are one directory (macOS APFS): excluded, not merely missing.
        assertThat(policy.decide(written).kind()).isEqualTo(EXCLUDED);
      }
    }
  }
}

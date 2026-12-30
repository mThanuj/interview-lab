package com.interviewlab.lab.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.docs.FileOps;
import com.interviewlab.lab.docs.NioFileOps;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.StringReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

/**
 * Phase 5, Task 7: {@code lab docs build | check | search} against a small fixture repository that is a
 * real git repository (the default mode publishes the files git tracks). The pipeline's own rules are
 * tested in {@code lab-docs}; here the question is the command: its options, its exit codes, what it
 * prints and how much, and that an unsafe output or a failure leaves everything as it was.
 */
class DocsCommandTest {

  private static final String UNIT = "curriculum/010-d/010-foundation/010-a/010-s/010-u/";
  private static final Instant NOW = Instant.parse("2026-12-29T12:00:00Z");

  @TempDir Path tmp;
  private Path repo;
  private ByteArrayOutputStream out;
  private ByteArrayOutputStream err;

  @BeforeEach
  void fixture() throws Exception {
    repo = tmp.resolve("repo");
    write("README.md", "# Fixture\n\nStart here. Run `./lab list` to see the units.\n");
    write("docs/guide.md", "# Guide\n\nRead the [unit](../" + UNIT + "README.md).\n");
    write(UNIT + "unit.yaml", unitYaml("U-1"));
    write(UNIT + "README.md", "# Unit U-1\n\nImplement sumRange over a half-open range, then run `./lab verify U-1`.\n");
    write(UNIT + "assessment.md", "# Assessment U-1\n\nTasks.\n");
    write(UNIT + "hints/1.md", "# Hint\n\nzanzibarquux is the trick, and hintOnlyHelper does it.\n");
    git("init", "-q");
    git("add", "-A");
  }

  /**
   * A process outside the test (the machine's own tooling that watches git commands) can still be writing
   * into {@code .git} when the framework deletes the temporary directory, and one late file fails a test
   * whose assertions all passed. So everything under the directory is deleted here first, again until it is gone.
   */
  @AfterEach
  void removeTheFixtureBeforeTheFrameworkDoes() throws Exception {
    for (int attempt = 0; attempt < 40 && hasChildren(tmp); attempt++) {
      try (Stream<Path> walk = Files.walk(tmp)) {
        walk.filter(p -> !p.equals(tmp)).sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
      }
      if (hasChildren(tmp)) {
        Thread.sleep(50);
      }
    }
  }

  private static boolean hasChildren(Path dir) throws IOException {
    try (Stream<Path> children = Files.list(dir)) {
      return children.findAny().isPresent();
    }
  }

  // ---- helpers

  private static String unitYaml(String id) {
    return """
        schemaVersion: 1
        id: %s
        title: Title of %s
        domain: data-structures
        level: foundation
        topic: arrays
        subtopic: fundamentals
        order: 10
        prerequisites: []
        objectives:
          - Explain something
        competencies:
          - implementation
        effort: 2h
        exercises:
          - %s-E1
        patterns: []
        docs: README.md
        hints: hints/
        assessment: assessment.md
        infrastructure: []
        starter:
          mainRoot: modules/m/src/main/java
          package: fixture.pkg
        tests:
          selectors:
            - fixture.pkg.XTest
        reference:
          overlay: reference-solutions/m/src/main/java
          required: true
        revision:
          authoredAt: 2026-12-29
          lastReviewed: 2026-12-29
        curriculumVersion: 1
        """.formatted(id, id, id);
  }

  private void write(String path, String content) throws IOException {
    Path file = repo.resolve(path);
    Files.createDirectories(file.getParent());
    Files.writeString(file, content, StandardCharsets.UTF_8);
  }

  private void git(String... args) throws Exception {
    // no background daemon or maintenance may touch the repository while the temporary directory is deleted
    List<String> command = new ArrayList<>(List.of("git", "-c", "core.fsmonitor=false", "-c", "gc.auto=0", "-c", "maintenance.auto=false", "-C", repo.toString()));
    command.addAll(List.of(args));
    Process p = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
    assertThat(p.waitFor(60, TimeUnit.SECONDS)).isTrue();
    assertThat(p.exitValue()).as("git " + String.join(" ", args)).isZero();
  }

  private Environment env(Path root) {
    out = new ByteArrayOutputStream();
    err = new ByteArrayOutputStream();
    return new Environment(
        root,
        root.resolve(".lab/progress.json"),
        Clock.fixed(NOW, ZoneOffset.UTC),
        new PrintStream(out, true, StandardCharsets.UTF_8),
        new PrintStream(err, true, StandardCharsets.UTF_8),
        new BufferedReader(new StringReader("")),
        null,
        () -> "run",
        Map.of());
  }

  private int lab(String... args) {
    return Lab.execute(args, env(repo));
  }

  /** Runs the command with the file operations of the write replaced, the seam a test uses to make writing fail. */
  private int labWith(FileOps ops, String... args) {
    Environment env = env(repo);
    CommandLine.IFactory factory =
        new CommandLine.IFactory() {
          @Override
          public <K> K create(Class<K> cls) throws Exception {
            return cls == DocsCommand.class ? cls.cast(new DocsCommand(ops)) : CommandLine.defaultFactory().create(cls);
          }
        };
    CommandLine cmd = new CommandLine(new Lab(env), factory);
    cmd.setOut(new java.io.PrintWriter(env.out(), true));
    cmd.setErr(new java.io.PrintWriter(env.err(), true));
    return cmd.execute(args);
  }

  private String stdout() {
    return out.toString(StandardCharsets.UTF_8);
  }

  private String stderr() {
    return err.toString(StandardCharsets.UTF_8);
  }

  private static final Pattern URL_LINE = Pattern.compile("(?m)^open: (file://\\S+index\\.html)$");

  private Path openedIndex() throws IOException {
    Matcher m = URL_LINE.matcher(stdout());
    assertThat(m.find()).as("a line `open: file://.../index.html` in:\n" + stdout()).isTrue();
    return Path.of(URI.create(m.group(1)));
  }

  private static List<String> describe(Path root) throws Exception {
    List<String> lines = new ArrayList<>();
    try (Stream<Path> walk = Files.walk(root)) {
      for (Path path : walk.sorted().toList()) {
        String relative = root.relativize(path).toString();
        if (relative.startsWith(".git")) {
          continue;
        }
        if (Files.isDirectory(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
          lines.add(relative + " <dir>");
        } else {
          lines.add(relative + " " + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))));
        }
      }
    }
    return lines;
  }

  // ---- build

  @Test
  void buildWritesTheSiteToTheDefaultPortalHomeAndPrintsAFileUrlThatEndsInIndexHtml() throws Exception {
    assertThat(lab("docs", "build")).as(stderr()).isZero();
    Path index = openedIndex();
    assertThat(index.toRealPath()).isEqualTo(repo.resolve(".lab/portal/index.html").toRealPath());
    assertThat(index).isRegularFile();
    assertThat(repo.resolve(".lab/portal/assets/search-index.js")).isRegularFile();
    assertThat(repo.resolve(".lab/portal/.lab-portal")).isRegularFile();
    assertThat(stdout()).containsPattern("built the portal: \\d+ pages \\(1 of them units\\)").doesNotContain("working tree");
    assertThat(stderr()).isEmpty();
  }

  @Test
  void buildWithOutWritesThereAndTheUrlPointsThere() throws Exception {
    Path site = tmp.resolve("elsewhere/site");
    assertThat(lab("docs", "build", "--out", site.toString())).as(stderr()).isZero();
    assertThat(openedIndex().toRealPath()).isEqualTo(site.resolve("index.html").toRealPath());
    assertThat(site.resolve("docs/guide.html")).isRegularFile();
    assertThat(repo.resolve(".lab")).doesNotExist();
  }

  @Test
  void aRelativeOutIsRelativeToTheDirectoryTheCommandRunsIn() throws Exception {
    Path relative = Path.of("lab-docs-test-relative-" + System.nanoTime());
    Path expected = relative.toAbsolutePath();
    try {
      assertThat(lab("docs", "build", "--out", relative.toString())).as(stderr()).isZero();
      assertThat(openedIndex().toRealPath()).isEqualTo(expected.resolve("index.html").toRealPath());
    } finally {
      deleteTree(expected);
    }
  }

  private static void deleteTree(Path path) throws IOException {
    if (!Files.exists(path)) {
      return;
    }
    try (Stream<Path> walk = Files.walk(path)) {
      for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
        Files.delete(p);
      }
    }
    Path lock = path.resolveSibling("." + path.getFileName().toString().toLowerCase(java.util.Locale.ROOT) + ".lock");
    Files.deleteIfExists(lock);
  }

  @Test
  void aViolationGivesExit4WritesNothingAndLeavesAnExistingEmptyOutputEmpty() throws Exception {
    write("docs/bad.md", "# Bad\n\n[x](missing.md)\n");
    git("add", "-A");
    Path site = Files.createDirectories(tmp.resolve("site"));
    assertThat(lab("docs", "build", "--out", site.toString())).isEqualTo(4);
    assertThat(site).isEmptyDirectory();
    assertThat(stderr()).contains("1 problem").contains("nothing was written");
    assertThat(stderr().lines().filter(l -> l.startsWith("  BROKEN_LINK docs/bad.md: "))).as("the file is shown from the repository root").hasSize(1);
    assertThat(stdout()).doesNotContain("open: ");
    Path absent = tmp.resolve("absent");
    assertThat(lab("docs", "build", "--out", absent.toString())).isEqualTo(4);
    assertThat(absent).doesNotExist();
  }

  @Test
  void aSecondBuildAfterTheProblemIsFixedWorks() throws Exception {
    write("docs/bad.md", "# Bad\n\n[x](missing.md)\n");
    git("add", "-A");
    assertThat(lab("docs", "build")).isEqualTo(4);
    write("docs/bad.md", "# Bad\n\nFixed.\n");
    assertThat(lab("docs", "build")).as(stderr()).isZero();
    assertThat(repo.resolve(".lab/portal/docs/bad.html")).isRegularFile();
  }

  @Test
  void outputIsBoundedTenViolationsAndHowManyMore() throws Exception {
    for (int i = 0; i < 25; i++) {
      write("docs/bulk/p" + String.format("%02d", i) + ".md", "# P" + i + "\n\n[x](missing.md)\n");
    }
    git("add", "-A");
    assertThat(lab("docs", "check")).isEqualTo(4);
    List<String> lines = stderr().lines().filter(l -> l.contains("BROKEN_LINK")).toList();
    assertThat(lines).hasSize(10);
    assertThat(stderr()).contains("25 problem").contains("15 more");
    assertThat(lines.get(0)).startsWith("  BROKEN_LINK docs/bulk/p00.md: ");
    assertThat(stderr()).doesNotContain("p10.md");
  }

  @Test
  void exactlyTenViolationsHaveNoMoreLine() throws Exception {
    for (int i = 0; i < 10; i++) {
      write("docs/bulk/p" + String.format("%02d", i) + ".md", "# P" + i + "\n\n[x](missing.md)\n");
    }
    git("add", "-A");
    assertThat(lab("docs", "check")).isEqualTo(4);
    assertThat(stderr().lines().filter(l -> l.contains("BROKEN_LINK"))).hasSize(10);
    assertThat(stderr()).contains("10 problem").doesNotContain(" more");
  }

  @Test
  void anUnsafeOutputExits4AndTheTargetIsUntouchedByHash() throws Exception {
    Path nonEmpty = Files.createDirectories(tmp.resolve("mine"));
    Files.writeString(nonEmpty.resolve("keep.txt"), "mine");
    Files.createDirectories(repo.resolve(".lab"));
    Files.writeString(repo.resolve(".lab/progress.json"), "{\"schemaVersion\":2}");
    List<Path> unsafe = List.of(repo, repo.resolve("docs"), repo.resolve("curriculum"), repo.resolve(".lab"), repo.resolve(".git"), nonEmpty);
    for (Path target : unsafe) {
      List<String> repoBefore = describe(repo);
      List<String> targetBefore = describe(target);
      assertThat(lab("docs", "build", "--out", target.toString())).as(target.toString() + ": " + stderr()).isEqualTo(4);
      assertThat(stderr()).startsWith("lab: ");
      assertThat(describe(repo)).as(target.toString()).isEqualTo(repoBefore);
      assertThat(describe(target)).as(target.toString()).isEqualTo(targetBefore);
    }
  }

  @Test
  void buildIntoASymlinkAliasOfTheRepositoryIsRefusedAndNothingChanges() throws Exception {
    Path alias = tmp.resolve("alias");
    try {
      Files.createSymbolicLink(alias, repo);
    } catch (UnsupportedOperationException | IOException e) {
      org.junit.jupiter.api.Assumptions.abort("symbolic links are not available here");
    }
    Files.createDirectories(repo.resolve(".lab"));
    Files.writeString(repo.resolve(".lab/progress.json"), "{\"schemaVersion\":2}");
    List<String> before = describe(repo);
    for (String target : List.of("alias", "alias/docs", "alias/.lab", "alias/curriculum/010-d")) {
      assertThat(lab("docs", "build", "--out", tmp.resolve(target).toString())).as(target + ": " + stderr()).isEqualTo(4);
      assertThat(describe(repo)).as(target).isEqualTo(before);
    }
  }

  @Test
  void buildIntoTheDefaultPortalHomeIsAllowedAndProgressIsUntouched() throws Exception {
    Files.createDirectories(repo.resolve(".lab"));
    Files.writeString(repo.resolve(".lab/progress.json"), "{\"schemaVersion\":2,\"units\":{}}");
    byte[] before = Files.readAllBytes(repo.resolve(".lab/progress.json"));
    assertThat(lab("docs", "build")).as(stderr()).isZero();
    assertThat(lab("docs", "build")).as(stderr()).isZero();
    assertThat(Files.readAllBytes(repo.resolve(".lab/progress.json"))).isEqualTo(before);
    assertThat(repo.resolve(".lab/portal/index.html")).isRegularFile();
  }

  @Test
  void anUntrackedNoteIsNotPublishedAndIsWarnedAbout() throws Exception {
    write("docs/notes.md", "# Notes\n\nSENTINEL-NOTE zanzibarnote\n");
    assertThat(lab("docs", "build")).as(stderr()).isZero();
    assertThat(stdout()).contains("warning: ").contains("docs/notes.md").contains("not tracked");
    assertThat(repo.resolve(".lab/portal/docs/notes.html")).doesNotExist();
    for (String file : filesOf(repo.resolve(".lab/portal"))) {
      assertThat(Files.readString(repo.resolve(".lab/portal").resolve(file), StandardCharsets.UTF_8)).as(file).doesNotContain("SENTINEL-NOTE").doesNotContain("zanzibarnote");
    }
  }

  @Test
  void workingTreeFlagPublishesItAndSaysSo() throws Exception {
    write("docs/notes.md", "# Notes\n\nSENTINEL-NOTE\n");
    assertThat(lab("docs", "build", "--working-tree")).as(stderr()).isZero();
    assertThat(stdout()).contains("from the working tree").contains("--working-tree");
    assertThat(Files.readString(repo.resolve(".lab/portal/docs/notes.html"), StandardCharsets.UTF_8)).contains("SENTINEL-NOTE");
    assertThat(lab("docs", "check", "--working-tree")).as(stderr()).isZero();
    assertThat(stdout()).contains("from the working tree");
  }

  @Test
  void warningsAreBoundedToo() throws Exception {
    for (int i = 0; i < 15; i++) {
      write("docs/notes/n" + String.format("%02d", i) + ".md", "# Note " + i + "\n");
    }
    assertThat(lab("docs", "check")).as(stderr()).isZero();
    List<String> warnings = stdout().lines().filter(l -> l.startsWith("warning: ")).toList();
    // ten named, one that counts the other five (the selector's), and of those eleven the command shows ten and counts one
    assertThat(warnings).hasSize(11);
    assertThat(warnings.get(0)).contains("docs/notes/n00.md");
    assertThat(warnings.get(10)).isEqualTo("warning: 1 more warning");
    assertThat(stdout()).doesNotContain("n10.md");
  }

  @Test
  void aDefaultBuildDoesNotMentionTheWorkingTree() throws Exception {
    assertThat(lab("docs", "check")).isZero();
    assertThat(stdout()).doesNotContain("working tree");
  }

  @Test
  void aDirectoryThatIsNotAGitRepositoryExits4AndNamesTheWorkingTreeOption() throws Exception {
    Path plain = tmp.resolve("plain");
    Files.createDirectories(plain.resolve("docs"));
    Files.writeString(plain.resolve("README.md"), "# Plain\n");
    assertThat(Lab.execute(new String[] {"docs", "check"}, env(plain))).isEqualTo(4);
    assertThat(stderr()).startsWith("lab: ").contains("--working-tree");
    assertThat(Lab.execute(new String[] {"docs", "check", "--working-tree"}, env(plain))).as(stderr()).isZero();
  }

  // ---- check

  @Test
  void checkWritesNothingAndSaysSo() throws Exception {
    List<String> before = describe(repo);
    assertThat(lab("docs", "check")).as(stderr()).isZero();
    assertThat(stdout()).containsPattern("\\d+ pages \\(1 of them units\\)").contains("nothing was written");
    assertThat(describe(repo)).isEqualTo(before);
    assertThat(repo.resolve(".lab")).doesNotExist();
  }

  @Test
  void checkWithAViolationExits4AndListsIt() throws Exception {
    write("docs/bad.md", "# Bad\n\n`modules/m/Nope.java`\n");
    git("add", "-A");
    assertThat(lab("docs", "check")).isEqualTo(4);
    assertThat(stderr()).contains("MISSING_REPO_PATH").contains("docs/bad.md").contains("Nope.java");
  }

  @Test
  void theCommandsTheChecksAllowAreTheLiveRegistry() throws Exception {
    List<String> names = new ArrayList<>(new TreeSet<>(new CommandLine(new Lab(null)).getSubcommands().keySet()));
    StringBuilder page = new StringBuilder("# Commands\n\n");
    for (String name : names) {
      page.append("- `lab ").append(name).append("`\n");
    }
    write("docs/commands.md", page.toString());
    git("add", "-A");
    assertThat(names).contains("docs", "list", "verify", "assess");
    assertThat(lab("docs", "check")).as(stderr()).isZero();
    write("docs/commands.md", page + "\nBut `lab frobnicate` is not one.\n");
    git("add", "-A");
    assertThat(lab("docs", "check")).isEqualTo(4);
    assertThat(stderr()).contains("UNKNOWN_COMMAND").contains("frobnicate").doesNotContain("`lab docs`");
  }

  // ---- search

  @Test
  void searchFindsAUnitByACamelCasePartOfAMethodNameAndNeverReturnsTheTextOfAHint() throws Exception {
    assertThat(lab("docs", "search", "sumRange")).as(stderr()).isZero();
    assertThat(stdout()).contains("Unit U-1").contains(UNIT + "README.md");
    assertThat(lab("docs", "search", "range")).isZero();
    assertThat(stdout()).contains(UNIT + "README.md");
    assertThat(lab("docs", "search", "zanzibarquux")).isZero();
    assertThat(stdout().strip()).isEqualTo("no results");
    assertThat(lab("docs", "search", "hintOnlyHelper")).isZero();
    assertThat(stdout().strip()).isEqualTo("no results");
  }

  @Test
  void searchPrintsTitleBreadcrumbAndPathAndAtMostTen() throws Exception {
    for (int i = 0; i < 15; i++) {
      write("docs/many/p" + String.format("%02d", i) + ".md", "# Page " + i + "\n\ncommonword here\n");
    }
    git("add", "-A");
    assertThat(lab("docs", "search", "commonword")).isZero();
    List<String> lines = stdout().lines().filter(l -> !l.isBlank()).toList();
    assertThat(lines).hasSize(10);
    assertThat(lines.get(0)).matches("Page \\d+ {2}\\(Home > Docs > Many\\) {2}docs/many/p\\d\\d\\.md");
    assertThat(lab("docs", "search", "unit", "U-1")).isZero();
    assertThat(stdout()).contains("Unit U-1  (Home > Curriculum > D > Foundation > A > S)  " + UNIT + "README.md");
  }

  @Test
  void aHomePageResultHasNoEmptyBreadcrumb() throws Exception {
    assertThat(lab("docs", "search", "start", "here")).isZero();
    assertThat(stdout()).contains("Fixture  README.md").doesNotContain("()");
  }

  @Test
  void searchWithNoWordsIsAUsageError() {
    assertThat(lab("docs", "search")).isEqualTo(1);
    assertThat(stderr()).startsWith("lab: ").contains("search");
    assertThat(lab("docs", "search", "  ")).isEqualTo(1);
    assertThat(stdout()).isEmpty();
  }

  @Test
  void searchSeesAnUntrackedNoteOnlyWithTheWorkingTreeOption() throws Exception {
    write("docs/notes.md", "# Notes\n\nzanzibarnote\n");
    assertThat(lab("docs", "search", "zanzibarnote")).isZero();
    assertThat(stdout().strip()).isEqualTo("no results");
    assertThat(lab("docs", "search", "--working-tree", "zanzibarnote")).isZero();
    assertThat(stdout()).contains("docs/notes.md");
  }

  // ---- the docs command alone

  @Test
  void docsWithNoSubcommandShowsItsUsageAndExits1() {
    assertThat(lab("docs")).isEqualTo(1);
    assertThat(stdout()).contains("build").contains("check").contains("search");
  }

  @Test
  void docsIsListedByLabHelp() {
    assertThat(lab("--help")).isZero();
    assertThat(stdout()).contains("docs");
  }

  // ---- failures keep the previous portal

  @Test
  void aBuildFailureKeepsThePreviousPortalAndSaysSo() throws Exception {
    assertThat(lab("docs", "build")).as(stderr()).isZero();
    Path portal = repo.resolve(".lab/portal");
    List<String> before = describe(portal);
    write("docs/new-page.md", "# New page\n");
    git("add", "-A");
    FileOps failing = new Faulty(op -> op.kind.equals("write") && op.path.getFileName().toString().equals("new-page.html"));
    assertThat(labWith(failing, "docs", "build")).isEqualTo(4);
    assertThat(stderr()).startsWith("lab: ").contains("injected fault");
    assertThat(describe(portal)).isEqualTo(before);
    assertThat(stdout()).doesNotContain("open: ");
  }

  @Test
  void whenThePreviousPortalCannotBeMovedBackTheCommandSaysWhereItIs() throws Exception {
    assertThat(lab("docs", "build")).as(stderr()).isZero();
    Path portal = repo.resolve(".lab/portal");
    List<String> before = describe(portal);
    FileOps failing = new Faulty(op -> op.kind.equals("rename") && op.target != null && op.target.getFileName().toString().equals("portal"));
    assertThat(labWith(failing, "docs", "build")).isEqualTo(4);
    Matcher preserved = Pattern.compile("preserved, complete, at (\\S+\\.old-[0-9a-f]{12})").matcher(stderr());
    assertThat(preserved.find()).as(stderr()).isTrue();
    Path where = Path.of(preserved.group(1));
    assertThat(where).isDirectory();
    List<String> kept = describe(where);
    assertThat(kept).isEqualTo(before);
  }

  @Test
  void aLeftoverThatCannotBeDeletedIsReportedAsAWarningAndTheBuildSucceeds() throws Exception {
    assertThat(lab("docs", "build")).as(stderr()).isZero();
    FileOps failing = new Faulty(op -> op.kind.equals("delete") && op.path.getFileName().toString().contains(".old-"));
    assertThat(labWith(failing, "docs", "build")).as(stderr()).isZero();
    assertThat(stdout()).contains("warning: ").contains("could not be deleted").contains("open: ");
  }

  /** The real file system, except that the operations a test names fail. */
  private static final class Faulty implements FileOps {
    private final Predicate<OpView> fail;

    Faulty(Predicate<OpView> fail) {
      this.fail = fail;
    }

    /** What a predicate sees. */
    static final class OpView {
      final String kind;
      final Path path;
      final Path target;

      OpView(String kind, Path path, Path target) {
        this.kind = kind;
        this.path = path;
        this.target = target;
      }
    }

    private void check(String kind, Path path, Path target) throws IOException {
      if (fail.test(new OpView(kind, path, target))) {
        throw new IOException("injected fault: " + kind + " " + path);
      }
    }

    @Override
    public void createDirectories(Path directory) throws IOException {
      check("mkdirs", directory, null);
      NioFileOps.INSTANCE.createDirectories(directory);
    }

    @Override
    public void write(Path file, byte[] bytes) throws IOException {
      check("write", file, null);
      NioFileOps.INSTANCE.write(file, bytes);
    }

    @Override
    public void rename(Path from, Path to) throws IOException {
      check("rename", from, to);
      NioFileOps.INSTANCE.rename(from, to);
    }

    @Override
    public void deleteTree(Path path) throws IOException {
      check("delete", path, null);
      NioFileOps.INSTANCE.deleteTree(path);
    }

    @Override
    public boolean exists(Path path) {
      return NioFileOps.INSTANCE.exists(path);
    }
  }

  // ---- two builds at once

  /** Blocks inside the first write until released. */
  private static final class Blocking implements FileOps {
    final CountDownLatch inside = new CountDownLatch(1);
    final CountDownLatch release = new CountDownLatch(1);
    private boolean first = true;

    @Override
    public void createDirectories(Path directory) throws IOException {
      NioFileOps.INSTANCE.createDirectories(directory);
    }

    @Override
    public synchronized void write(Path file, byte[] bytes) throws IOException {
      if (first && !file.getFileName().toString().equals(".lab-portal")) {
        first = false;
        inside.countDown();
        try {
          if (!release.await(30, TimeUnit.SECONDS)) {
            throw new IOException("the test never released the build");
          }
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          throw new IOException(e);
        }
      }
      NioFileOps.INSTANCE.write(file, bytes);
    }

    @Override
    public void rename(Path from, Path to) throws IOException {
      NioFileOps.INSTANCE.rename(from, to);
    }

    @Override
    public void deleteTree(Path path) throws IOException {
      NioFileOps.INSTANCE.deleteTree(path);
    }

    @Override
    public boolean exists(Path path) {
      return NioFileOps.INSTANCE.exists(path);
    }
  }

  @RepeatedTest(20)
  void aSecondBuildForTheSameOutputIsRefusedWhileOneIsWritingAndNothingIsLeftBehind() throws Exception {
    Blocking blocking = new Blocking();
    Path site = tmp.resolve("site");
    ExecutorService pool = Executors.newSingleThreadExecutor();
    ByteArrayOutputStream firstOut = new ByteArrayOutputStream();
    try {
      Future<Integer> first =
          pool.submit(
              () -> {
                Environment env =
                    new Environment(repo, repo.resolve(".lab/progress.json"), Clock.fixed(NOW, ZoneOffset.UTC), new PrintStream(firstOut, true, StandardCharsets.UTF_8), new PrintStream(new ByteArrayOutputStream()), null, null, () -> "run", Map.of());
                CommandLine.IFactory factory =
                    new CommandLine.IFactory() {
                      @Override
                      public <K> K create(Class<K> cls) throws Exception {
                        return cls == DocsCommand.class ? cls.cast(new DocsCommand(blocking)) : CommandLine.defaultFactory().create(cls);
                      }
                    };
                CommandLine cmd = new CommandLine(new Lab(env), factory);
                cmd.setOut(new java.io.PrintWriter(env.out(), true));
                return cmd.execute("docs", "build", "--out", site.toString());
              });
      assertThat(blocking.inside.await(30, TimeUnit.SECONDS)).as("the first build is writing").isTrue();
      assertThat(lab("docs", "build", "--out", site.toString())).as(stderr()).isEqualTo(4);
      assertThat(stderr()).startsWith("lab: ").contains("already writing");
      assertThat(site).doesNotExist();
      blocking.release.countDown();
      assertThat(first.get(60, TimeUnit.SECONDS)).isZero();
    } finally {
      blocking.release.countDown();
      pool.shutdownNow();
    }
    assertThat(site.resolve("index.html")).isRegularFile();
    assertThat(lab("docs", "build", "--out", site.toString())).as(stderr()).isZero();
    try (Stream<Path> beside = Files.list(tmp)) {
      assertThat(beside.map(p -> p.getFileName().toString()).filter(n -> n.startsWith(".")).sorted().toList()).containsExactly(".site.lock");
    }
  }

  private static List<String> filesOf(Path dir) throws IOException {
    try (Stream<Path> walk = Files.walk(dir)) {
      return walk.filter(Files::isRegularFile).map(p -> dir.relativize(p).toString().replace('\\', '/')).sorted().toList();
    }
  }
}

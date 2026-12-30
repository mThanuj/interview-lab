package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Task 4, part 2: the writer. It writes the manifest and nothing else, and only through the safe replacement of F-022. */
class SiteWriterTest {

  @TempDir Path tmp;
  Path out;

  @BeforeEach
  void setUp() {
    out = tmp.resolve("site");
  }

  static Map<String, byte[]> search() {
    Map<String, byte[]> extras = new TreeMap<>();
    extras.put("assets/search.js", "var search = 1;\n".getBytes(StandardCharsets.UTF_8));
    extras.put("assets/search-index.js", "var index = [];\n".getBytes(StandardCharsets.UTF_8));
    return extras;
  }

  /** The fixture repository: two units, some docs, one image shown by one page, and a stray image no page shows. */
  static RepoFixture repository(Path root) throws Exception {
    RepoFixture repo = NavigationTest.fullFixture(root);
    repo.write("docs/planning/pic.png", "PNG-BYTES\u0001\u0002");
    repo.write("docs/planning/stray.png", "STRAY");
    repo.write("docs/planning/with-image.md", "# With image\n\n![a picture](pic.png)\n");
    repo.write("curriculum/010-d/010-foundation/010-a/010-s/010-u/hints/1.md", "SENTINEL-HINT-TEXT one\n");
    return repo;
  }

  static List<String> filesOf(Path root) throws IOException {
    try (Stream<Path> walk = Files.walk(root)) {
      return walk.filter(Files::isRegularFile).map(p -> root.relativize(p).toString().replace('\\', '/')).sorted().toList();
    }
  }

  private OutputDirectory.Target target(RepoFixture repo) throws IOException {
    return OutputDirectory.resolve(repo.root(), out);
  }

  private List<String> build(RepoFixture repo) throws Exception {
    return SiteWriter.write(Assembling.assemble(repo), repo.root(), target(repo), NioFileOps.INSTANCE, search());
  }

  private static JsonNode provenance(Path out) throws IOException {
    return new ObjectMapper().readTree(out.resolve("provenance.json").toFile());
  }

  // ---- the plan: what would be written, in memory, before anything is

  @Test
  void thePlanHoldsExactlyTheFilesTheWriterWritesAndTheManifestItRecords() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    Site site = Assembling.assemble(repo);
    SiteWriter.Plan plan = SiteWriter.plan(site, repo.root(), search());
    SiteWriter.write(site, repo.root(), target(repo), NioFileOps.INSTANCE, search());

    List<String> written = new ArrayList<>(filesOf(out));
    written.remove(OutputDirectory.MARKER);
    assertThat(plan.files().keySet()).containsExactlyElementsOf(written);
    for (Map.Entry<String, byte[]> file : plan.files().entrySet()) {
      assertThat(Files.readAllBytes(out.resolve(file.getKey()))).as(file.getKey()).isEqualTo(file.getValue());
    }

    List<String> recorded = new ArrayList<>();
    provenance(out).get("files").forEach(f -> recorded.add(f.get("path").asText() + " " + f.get("kind").asText() + " " + f.get("sources")));
    assertThat(plan.manifest().stream().map(p -> p.outputPath() + " " + p.kind() + " " + new ObjectMapper().valueToTree(p.sources())).toList())
        .containsExactlyInAnyOrderElementsOf(recorded);
  }

  @Test
  void theManifestOfAPlanListsTheStylesheetAndTheExtrasButNotItselfOrTheMarker() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    SiteWriter.Plan plan = SiteWriter.plan(Assembling.assemble(repo), repo.root(), search());
    assertThat(plan.files()).containsKeys("provenance.json", "assets/style.css", "assets/search.js", "assets/search-index.js");
    assertThat(plan.manifest()).extracting(Provenance::outputPath).contains("assets/style.css", "assets/search.js", "assets/search-index.js").doesNotContain("provenance.json", OutputDirectory.MARKER);
    assertThat(plan.manifest()).filteredOn(p -> p.outputPath().equals("assets/style.css")).singleElement().satisfies(p -> {
      assertThat(p.kind()).isEqualTo(Provenance.Kind.PORTAL_ASSET);
      assertThat(p.sources()).isEmpty();
    });
    assertThat(plan.manifest()).filteredOn(p -> p.outputPath().equals("assets/search-index.js")).singleElement().satisfies(p -> assertThat(p.kind()).isEqualTo(Provenance.Kind.GENERATED));
  }

  @Test
  void aPlanIsWrittenAsItIsAndNothingElseIsAdded() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    SiteWriter.Plan plan = SiteWriter.plan(Assembling.assemble(repo), repo.root(), search());
    Map<String, byte[]> files = new TreeMap<>(plan.files());
    files.put("assets/added-by-a-caller.txt", "ADDED".getBytes(StandardCharsets.UTF_8));
    files.put("zzzzzzzz-added-last.txt", "LAST".getBytes(StandardCharsets.UTF_8));
    files.remove("sitemap.html");
    SiteWriter.write(new SiteWriter.Plan(files, plan.manifest()), target(repo), NioFileOps.INSTANCE);
    List<String> written = new ArrayList<>(filesOf(out));
    written.remove(OutputDirectory.MARKER);
    assertThat(written).containsExactlyElementsOf(files.keySet());
    assertThat(Files.readString(out.resolve("assets/added-by-a-caller.txt"))).isEqualTo("ADDED");
    assertThat(Files.readString(out.resolve("zzzzzzzz-added-last.txt"))).isEqualTo("LAST");
    assertThat(out.resolve(OutputDirectory.MARKER)).isRegularFile();
  }

  @Test
  void aPlanDoesNotTouchTheOutput() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    SiteWriter.plan(Assembling.assemble(repo), repo.root(), search());
    assertThat(out).doesNotExist();
  }

  // ---- what is written

  @Test
  void everyFileOfTheSiteHasAProvenanceEntryAndEveryEntryIsAFile() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    build(repo);
    List<String> files = new ArrayList<>(filesOf(out));
    assertThat(files).contains(OutputDirectory.MARKER, "provenance.json", "assets/style.css", "assets/search.js", "assets/search-index.js", "index.html", "sitemap.html", "docs/planning/pic.png");
    files.remove(OutputDirectory.MARKER);
    files.remove("provenance.json");
    List<String> listed = new ArrayList<>();
    provenance(out).get("files").forEach(f -> listed.add(f.get("path").asText()));
    assertThat(listed).containsExactlyInAnyOrderElementsOf(files).doesNotHaveDuplicates();
  }

  @Test
  void theProvenanceFileIsSortedUsesLineFeedsAndNamesOnlyPublishedSources() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    build(repo);
    String text = Files.readString(out.resolve("provenance.json"), StandardCharsets.UTF_8);
    assertThat(text).endsWith("}\n").doesNotContain("\r");
    List<String> paths = new ArrayList<>();
    provenance(out).get("files").forEach(f -> paths.add(f.get("path").asText()));
    assertThat(paths).isSorted();
    PublicationPolicy policy = new PublicationPolicy(repo.root(), repo.tracked(), repo.load().units());
    provenance(out).get("files").forEach(f -> f.get("sources").forEach(s -> assertThat(policy.decide(s.asText()).published()).as(f.get("path") + " names " + s).isTrue()));
  }

  @Test
  void portalAssetsAreTheOnlyNonPageFilesWithoutSources() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    build(repo);
    List<String> withoutSources = new ArrayList<>();
    provenance(out).get("files").forEach(f -> {
      boolean empty = f.get("sources").isEmpty();
      if (empty) {
        withoutSources.add(f.get("path").asText());
        assertThat(f.get("kind").asText()).isEqualTo("PORTAL_ASSET");
      } else {
        assertThat(f.get("kind").asText()).isIn("PAGE", "GENERATED", "ASSET");
      }
    });
    assertThat(withoutSources).containsExactly("assets/style.css");
  }

  @Test
  void theStylesheetIsThePortalResourceByteForByte() throws Exception {
    build(repository(tmp.resolve("repo")));
    assertThat(Files.readAllBytes(out.resolve("assets/style.css"))).isEqualTo(ContrastTest.css().getBytes(StandardCharsets.UTF_8));
  }

  @Test
  void suppliedExtrasAreWrittenAsGivenAndRecordedAsDerivedFromEveryPublishedPage() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    Site site = Assembling.assemble(repo);
    SiteWriter.write(site, repo.root(), target(repo), NioFileOps.INSTANCE, search());
    assertThat(out.resolve("assets/search.js")).hasContent("var search = 1;\n");
    assertThat(out.resolve("assets/search-index.js")).hasContent("var index = [];\n");
    List<String> realPages = site.pages().stream().filter(p -> !Site.isGenerated(p)).map(p -> p.page().repoPath()).sorted().toList();
    for (JsonNode f : provenance(out).get("files")) {
      if (f.get("path").asText().startsWith("assets/search")) {
        assertThat(f.get("kind").asText()).isEqualTo("GENERATED");
        List<String> sources = new ArrayList<>();
        f.get("sources").forEach(s -> sources.add(s.asText()));
        assertThat(sources).isEqualTo(realPages);
      }
    }
  }

  @Test
  void aSiteBuiltWithNoExtrasIsStillWritten() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    SiteWriter.write(Assembling.assemble(repo), repo.root(), target(repo), NioFileOps.INSTANCE, Map.of());
    assertThat(out.resolve("index.html")).isRegularFile();
    assertThat(out.resolve("assets/search.js")).doesNotExist();
  }

  @Test
  void imagesAreCopiedByteForByteAndOnlyTheOnesAPageShows() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    build(repo);
    assertThat(Files.readAllBytes(out.resolve("docs/planning/pic.png"))).isEqualTo(Files.readAllBytes(repo.root().resolve("docs/planning/pic.png")));
    assertThat(out.resolve("docs/planning/stray.png")).doesNotExist();
  }

  @Test
  void aStageIsWrittenOnlyFromTheManifest() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    Site site = Assembling.assemble(repo);
    Site withoutImage = new Site(site.pages(), site.units(), site.manifest().stream().filter(m -> m.kind() != Provenance.Kind.ASSET).toList(), site.violations(), site.warnings());
    SiteWriter.write(withoutImage, repo.root(), target(repo), NioFileOps.INSTANCE, search());
    assertThat(out.resolve("docs/planning/pic.png")).as("an image the manifest does not list").doesNotExist();
    assertThat(out.resolve("docs/planning/with-image.html")).isRegularFile();
  }

  @Test
  void aPageWithNoProvenanceEntryStopsTheBuildBeforeAnythingIsWritten() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    build(repo);
    List<String> before = TestTrees.describe(out);
    Site site = Assembling.assemble(repo);
    Site missing = new Site(site.pages(), site.units(), site.manifest().stream().filter(m -> !m.outputPath().equals("docs/planning/note.html")).toList(), site.violations(), site.warnings());
    assertThatThrownBy(() -> SiteWriter.write(missing, repo.root(), target(repo), NioFileOps.INSTANCE, search())).isInstanceOf(IOException.class).hasMessageContaining("docs/planning/note.html");
    assertThat(TestTrees.describe(out)).isEqualTo(before);
    assertThat(TestTrees.names(tmp)).noneMatch(n -> n.contains(".build-") || n.contains(".old-"));
  }

  @Test
  void aManifestEntryWithNoPageStopsTheBuild() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    Site site = Assembling.assemble(repo);
    List<Provenance> manifest = new ArrayList<>(site.manifest());
    manifest.add(new Provenance("docs/ghost.html", Provenance.Kind.PAGE, List.of("docs/ghost.md")));
    Site ghost = new Site(site.pages(), site.units(), manifest, site.violations(), site.warnings());
    assertThatThrownBy(() -> SiteWriter.write(ghost, repo.root(), target(repo), NioFileOps.INSTANCE, search())).isInstanceOf(IOException.class).hasMessageContaining("docs/ghost.html");
    assertThat(out).doesNotExist();
  }

  // ---- refusals

  @Test
  void anUnsafeOutputPathInTheManifestIsRefusedBeforeAnythingIsWritten() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    Site site = Assembling.assemble(repo);
    for (String bad : List.of("../evil.html", "/etc/evil.html", "docs//x.html", "docs/./x.html", "a b.html", ".lab-portal", "docs/..")) {
      SitePage page = site.pages().get(0);
      SitePage evil = new SitePage(page.page(), bad, page.section(), page.breadcrumb(), null, null, "");
      Site hostile = new Site(List.of(evil), List.of(), List.of(new Provenance(bad, Provenance.Kind.PAGE, List.of("README.md"))), List.of(), List.of());
      assertThatThrownBy(() -> SiteWriter.write(hostile, repo.root(), target(repo), NioFileOps.INSTANCE, Map.of())).as(bad).isInstanceOf(IOException.class);
      assertThat(out).as(bad).doesNotExist();
      assertThat(tmp.resolve("evil.html")).doesNotExist();
    }
  }

  @Test
  void twoOutputsThatDifferOnlyInCaseAreRefused() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    Site site = Assembling.assemble(repo);
    SitePage page = Assembling.page(site, "docs/planning/note.html");
    SitePage upper = new SitePage(page.page(), "docs/planning/NOTE.html", page.section(), page.breadcrumb(), null, null, "");
    List<SitePage> pages = new ArrayList<>(site.pages());
    pages.add(upper);
    List<Provenance> manifest = new ArrayList<>(site.manifest());
    manifest.add(new Provenance("docs/planning/NOTE.html", Provenance.Kind.PAGE, List.of("docs/planning/note.md")));
    Site clash = new Site(pages, site.units(), manifest, site.violations(), site.warnings());
    assertThatThrownBy(() -> SiteWriter.write(clash, repo.root(), target(repo), NioFileOps.INSTANCE, Map.of())).isInstanceOf(IOException.class).hasMessageContaining("NOTE.html");
    assertThat(out).doesNotExist();
  }

  @Test
  void anExtraMustBeUnderAssetsSafeAndNotAClash() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    Site site = Assembling.assemble(repo);
    byte[] x = {1};
    for (String key : List.of("../x.js", "index.html", "assets/../index.html", "assets/style.css", "provenance.json", "assets//x.js", "assets/a b.js", "/assets/x.js", "assets/", "docs/planning/note.html", "x.js", "other/x.js", "assetsx/x.js")) {
      Map<String, byte[]> extras = new TreeMap<>();
      extras.put(key, x);
      assertThatThrownBy(() -> SiteWriter.write(site, repo.root(), target(repo), NioFileOps.INSTANCE, extras)).as(key).isInstanceOf(IOException.class);
      assertThat(out).as(key).doesNotExist();
    }
    Map<String, byte[]> caseClash = new TreeMap<>();
    caseClash.put("assets/Search.js", x);
    caseClash.put("assets/search.js", x);
    assertThatThrownBy(() -> SiteWriter.write(site, repo.root(), target(repo), NioFileOps.INSTANCE, caseClash)).isInstanceOf(IOException.class);
    assertThat(out).doesNotExist();
  }

  private Site siteWithAsset(Site site, String output, String source) {
    List<Provenance> manifest = new ArrayList<>(site.manifest());
    manifest.add(new Provenance(output, Provenance.Kind.ASSET, List.of(source)));
    return new Site(site.pages(), site.units(), manifest, site.violations(), site.warnings());
  }

  @Test
  void anAssetThatIsMissingOutsideTheRootsOrNotAnImageIsRefused() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    repo.write("modules/x.png", "x");
    repo.write("docs/notes.txt", "x");
    Site site = Assembling.assemble(repo);
    for (String source : List.of("docs/missing.png", "modules/x.png", "docs/notes.txt", "README.md", "docs/../README.md", "../outside.png")) {
      Site hostile = siteWithAsset(site, source, source);
      assertThatThrownBy(() -> SiteWriter.write(hostile, repo.root(), target(repo), NioFileOps.INSTANCE, Map.of())).as(source).isInstanceOf(IOException.class);
      assertThat(out).as(source).doesNotExist();
    }
  }

  @Test
  void anAssetsOutputPathMustBeItsSourcePath() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    Site site = Assembling.assemble(repo);
    Site moved = siteWithAsset(site, "docs/planning/other.png", "docs/planning/pic.png");
    assertThatThrownBy(() -> SiteWriter.write(moved, repo.root(), target(repo), NioFileOps.INSTANCE, Map.of())).isInstanceOf(IOException.class);
    assertThat(out).doesNotExist();
  }

  @Test
  void anAssetMustHaveExactlyOneSource() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    Site site = Assembling.assemble(repo);
    List<Provenance> manifest = new ArrayList<>(site.manifest());
    manifest.add(new Provenance("docs/planning/stray.png", Provenance.Kind.ASSET, List.of("docs/planning/stray.png", "docs/planning/pic.png")));
    Site two = new Site(site.pages(), site.units(), manifest, site.violations(), site.warnings());
    assertThatThrownBy(() -> SiteWriter.write(two, repo.root(), target(repo), NioFileOps.INSTANCE, Map.of())).isInstanceOf(IOException.class);
    List<Provenance> none = new ArrayList<>(site.manifest());
    none.add(new Provenance("docs/planning/stray.png", Provenance.Kind.ASSET, List.of()));
    assertThatThrownBy(() -> SiteWriter.write(new Site(site.pages(), site.units(), none, site.violations(), site.warnings()), repo.root(), target(repo), NioFileOps.INSTANCE, Map.of())).isInstanceOf(IOException.class);
    assertThat(out).doesNotExist();
  }

  @Test
  void aPortalAssetInTheManifestIsRefusedBecauseOnlyTheWriterAddsThem() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    Site site = Assembling.assemble(repo);
    List<Provenance> manifest = new ArrayList<>(site.manifest());
    manifest.add(new Provenance("assets/other.css", Provenance.Kind.PORTAL_ASSET, List.of()));
    assertThatThrownBy(() -> SiteWriter.write(new Site(site.pages(), site.units(), manifest, site.violations(), site.warnings()), repo.root(), target(repo), NioFileOps.INSTANCE, Map.of())).isInstanceOf(IOException.class);
    assertThat(out).doesNotExist();
  }

  @Test
  void anAssetThatIsASymbolicLinkIsNeverCopied() throws Exception {
    assumeTrue(!System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win"));
    RepoFixture repo = repository(tmp.resolve("repo"));
    Path secret = tmp.resolve("secret.png");
    Files.writeString(secret, "SECRET");
    Files.createSymbolicLink(repo.root().resolve("docs/planning/link.png"), secret);
    Site site = Assembling.assemble(repo);
    Site hostile = siteWithAsset(site, "docs/planning/link.png", "docs/planning/link.png");
    assertThatThrownBy(() -> SiteWriter.write(hostile, repo.root(), target(repo), NioFileOps.INSTANCE, Map.of())).isInstanceOf(IOException.class);
    assertThat(out).doesNotExist();

    Files.createDirectories(tmp.resolve("elsewhere"));
    Files.writeString(tmp.resolve("elsewhere/p.png"), "SECRET");
    Files.createSymbolicLink(repo.root().resolve("docs/dirlink"), tmp.resolve("elsewhere"));
    Site viaDirectory = siteWithAsset(site, "docs/dirlink/p.png", "docs/dirlink/p.png");
    assertThatThrownBy(() -> SiteWriter.write(viaDirectory, repo.root(), target(repo), NioFileOps.INSTANCE, Map.of())).isInstanceOf(IOException.class);
    assertThat(out).doesNotExist();
  }

  @Test
  void anImageOverTheSizeLimitIsRefused() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    Files.write(repo.root().resolve("docs/planning/big.png"), new byte[(int) LinkResolver.MAX_IMAGE_BYTES + 1]);
    Site site = Assembling.assemble(repo);
    Site hostile = siteWithAsset(site, "docs/planning/big.png", "docs/planning/big.png");
    assertThatThrownBy(() -> SiteWriter.write(hostile, repo.root(), target(repo), NioFileOps.INSTANCE, Map.of())).isInstanceOf(IOException.class).hasMessageContaining("big.png");
  }

  @Test
  void anImageExactlyAtTheLimitIsCopied() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    Files.write(repo.root().resolve("docs/planning/exact.png"), new byte[(int) LinkResolver.MAX_IMAGE_BYTES]);
    Site site = Assembling.assemble(repo);
    SiteWriter.write(siteWithAsset(site, "docs/planning/exact.png", "docs/planning/exact.png"), repo.root(), target(repo), NioFileOps.INSTANCE, Map.of());
    assertThat(Files.size(out.resolve("docs/planning/exact.png"))).isEqualTo(LinkResolver.MAX_IMAGE_BYTES);
  }

  // ---- replacement is the safe one of F-022

  @Test
  void aNonEmptyDirectoryWithoutTheMarkerIsRefusedAndLeftUntouched() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    Files.createDirectories(out);
    Files.writeString(out.resolve("precious.txt"), "mine");
    assertThatThrownBy(() -> build(repo)).isInstanceOf(UnsafeOutputException.class);
    assertThat(TestTrees.describe(out)).anyMatch(l -> l.startsWith("precious.txt"));
    assertThat(filesOf(out)).containsExactly("precious.txt");
    assertThat(out.resolve("precious.txt")).hasContent("mine");
  }

  @Test
  void aDirectoryWithTheMarkerIsReplacedAndOldFilesAreGone() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    build(repo);
    Files.writeString(out.resolve("only-in-old.html"), "old");
    build(repo);
    assertThat(out.resolve("only-in-old.html")).doesNotExist();
    assertThat(out.resolve(OutputDirectory.MARKER)).isRegularFile();
    assertThat(out.resolve("index.html")).isRegularFile();
    assertThat(TestTrees.names(tmp)).containsExactlyInAnyOrder("repo", "site", ".site.lock");
  }

  @Test
  void anAbsentOrEmptyDirectoryIsAccepted() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    build(repo);
    assertThat(out.resolve("index.html")).isRegularFile();
    Path empty = tmp.resolve("empty");
    Files.createDirectories(empty);
    SiteWriter.write(Assembling.assemble(repo), repo.root(), OutputDirectory.resolve(repo.root(), empty), NioFileOps.INSTANCE, search());
    assertThat(empty.resolve("index.html")).isRegularFile();
  }

  @Test
  void aSymlinkInsideTheOutputIsNotFollowedWhenReplacing() throws Exception {
    assumeTrue(!System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win"));
    RepoFixture repo = repository(tmp.resolve("repo"));
    build(repo);
    Path elsewhere = tmp.resolve("elsewhere");
    Files.createDirectories(elsewhere);
    Files.writeString(elsewhere.resolve("keep.txt"), "keep");
    Files.createSymbolicLink(out.resolve("link"), elsewhere);
    build(repo);
    assertThat(elsewhere.resolve("keep.txt")).hasContent("keep");
    assertThat(out.resolve("link")).doesNotExist();
  }

  @Test
  void aFailedBuildLeavesThePreviousSiteIntact() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    build(repo);
    List<String> before = TestTrees.describe(out);
    FaultOps ops = FaultOps.failing(op -> op.kind() == FaultOps.Kind.WRITE && op.path().toString().endsWith("docs/planning/note.html"));
    assertThatThrownBy(() -> SiteWriter.write(Assembling.assemble(repo), repo.root(), target(repo), ops, search())).isInstanceOf(IOException.class);
    assertThat(TestTrees.describe(out)).isEqualTo(before);
    assertThat(TestTrees.names(tmp)).containsExactlyInAnyOrder("repo", "site", ".site.lock");
  }

  @Test
  void everyWriteGoesToTheStageAndTheOutputIsOnlyEverRenamed() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    build(repo);
    FaultOps ops = FaultOps.never();
    SiteWriter.write(Assembling.assemble(repo), repo.root(), target(repo), ops, search());
    Path canonicalOut = target(repo).canonicalOut();
    assertThat(ops.seen()).isNotEmpty();
    long writes = 0;
    for (FaultOps.Op op : ops.seen()) {
      if (op.kind() == FaultOps.Kind.WRITE) {
        writes++;
        assertThat(op.path().startsWith(canonicalOut)).as("a write straight into the output: " + op.path()).isFalse();
        assertThat(op.path().getParent().toString()).as(op.path().toString()).contains(".site.build-");
      }
      if (op.kind() == FaultOps.Kind.RENAME) {
        assertThat(op.path().equals(canonicalOut) || op.target().equals(canonicalOut)).as("a rename that is not a swap of the output: " + op).isTrue();
      }
    }
    assertThat(writes).isGreaterThan(15);
  }

  @Test
  void aFaultAtEveryOperationOfARealBuildKeepsThePreviousSiteOrCompletesTheNewOne() throws Exception {
    RepoFixture first = repository(tmp.resolve("repo-1"));
    RepoFixture second = repository(tmp.resolve("repo-2"));
    second.write("docs/planning/added-later.md", "# Added later\n");
    Site siteOne = Assembling.assemble(first);
    Site siteTwo = Assembling.assemble(second);

    Path cleanOne = tmp.resolve("clean-1");
    Path cleanTwo = tmp.resolve("clean-2");
    SiteWriter.write(siteOne, first.root(), OutputDirectory.resolve(first.root(), cleanOne), NioFileOps.INSTANCE, search());
    SiteWriter.write(siteTwo, second.root(), OutputDirectory.resolve(second.root(), cleanTwo), NioFileOps.INSTANCE, search());
    List<String> v1 = TestTrees.describe(cleanOne);
    List<String> v2 = TestTrees.describe(cleanTwo);
    assertThat(v1).isNotEqualTo(v2);

    int operations;
    {
      Path counted = tmp.resolve("counted");
      SiteWriter.write(siteOne, first.root(), OutputDirectory.resolve(first.root(), counted), NioFileOps.INSTANCE, search());
      FaultOps counting = FaultOps.never();
      SiteWriter.write(siteTwo, second.root(), OutputDirectory.resolve(second.root(), counted), counting, search());
      operations = counting.operations();
    }
    assertThat(operations).as("a real build is many operations").isGreaterThan(25);

    for (boolean crash : new boolean[] {false, true}) {
      for (int i = 1; i <= operations; i++) {
        Path parent = tmp.resolve((crash ? "crash-" : "fail-") + i);
        Path site = parent.resolve("site");
        SiteWriter.write(siteOne, first.root(), OutputDirectory.resolve(first.root(), site), NioFileOps.INSTANCE, search());
        FaultOps ops = crash ? FaultOps.crashingAt(i) : FaultOps.failingAt(i);
        try {
          SiteWriter.write(siteTwo, second.root(), OutputDirectory.resolve(second.root(), site), ops, search());
        } catch (IOException expected) {
          // the build failed, as injected
        }
        String where = (crash ? "crash" : "failure") + " at operation " + i;
        OutputDirectory.recover(OutputDirectory.resolve(first.root(), site), NioFileOps.INSTANCE);
        assertThat(site).as(where).isDirectory();
        assertThat(TestTrees.describe(site)).as("old site or complete new site: " + where).isIn(v1, v2);
        assertThat(TestTrees.names(parent)).as("no leftovers: " + where).noneMatch(n -> n.contains(".build-") || n.contains(".old-"));
        SiteWriter.write(siteTwo, second.root(), OutputDirectory.resolve(second.root(), site), NioFileOps.INSTANCE, search());
        assertThat(TestTrees.describe(site)).as("the next build works: " + where).isEqualTo(v2);
      }
    }
  }

  // ---- determinism and offline

  @Test
  void outputIsByteIdenticalWhenBuiltTwiceAndFromADifferentCheckoutPath() throws Exception {
    RepoFixture one = repository(tmp.resolve("checkout-one/deep/er"));
    RepoFixture two = repository(tmp.resolve("checkout-two"));
    Path outOne = tmp.resolve("out-one");
    Path outTwo = tmp.resolve("out-two");
    Path outThree = tmp.resolve("out-three");
    SiteWriter.write(Assembling.assemble(one), one.root(), OutputDirectory.resolve(one.root(), outOne), NioFileOps.INSTANCE, search());
    SiteWriter.write(Assembling.assemble(two), two.root(), OutputDirectory.resolve(two.root(), outTwo), NioFileOps.INSTANCE, search());
    SiteWriter.write(Assembling.assemble(one), one.root(), OutputDirectory.resolve(one.root(), outThree), NioFileOps.INSTANCE, search());
    assertThat(TestTrees.describe(outTwo)).isEqualTo(TestTrees.describe(outOne));
    assertThat(TestTrees.describe(outThree)).isEqualTo(TestTrees.describe(outOne));
    assertThat(filesOf(outOne)).hasSizeGreaterThan(15);
  }

  @Test
  void noAbsolutePathOrTimestampOrCarriageReturnIsEmbedded() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo-root-marker"));
    build(repo);
    String home = System.getProperty("user.home");
    Pattern date = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    String sources = repo.tracked().files().stream().map(f -> read(repo.root().resolve(f))).reduce("", String::concat);
    for (String file : filesOf(out)) {
      if (file.endsWith(".png")) {
        continue;
      }
      String text = read(out.resolve(file));
      assertThat(text).as(file).doesNotContain(tmp.toString()).doesNotContain("repo-root-marker").doesNotContain(home).doesNotContain("\r");
      java.util.regex.Matcher m = date.matcher(text);
      while (m.find()) {
        assertThat(sources).as(file + " has a date the sources do not have: " + m.group()).contains(m.group());
      }
    }
  }

  @Test
  void outputDoesNotDependOnTheDefaultLocale() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    repo.write("docs/items/info.md", "# Info\n");
    Path a = tmp.resolve("a");
    Path b = tmp.resolve("b");
    Locale before = Locale.getDefault();
    try {
      Locale.setDefault(Locale.ROOT);
      SiteWriter.write(Assembling.assemble(repo), repo.root(), OutputDirectory.resolve(repo.root(), a), NioFileOps.INSTANCE, search());
      Locale.setDefault(Locale.forLanguageTag("tr-TR"));
      SiteWriter.write(Assembling.assemble(repo), repo.root(), OutputDirectory.resolve(repo.root(), b), NioFileOps.INSTANCE, search());
    } finally {
      Locale.setDefault(before);
    }
    assertThat(TestTrees.describe(b)).isEqualTo(TestTrees.describe(a));
  }

  @Test
  void everyInternalAddressOfTheWholeSiteLeadsToAFileOfTheSite() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    build(repo);
    List<String> files = filesOf(out);
    int checked = 0;
    for (String file : files) {
      if (!file.endsWith(".html")) {
        continue;
      }
      var doc = Xhtml.parse(Files.readString(out.resolve(file), StandardCharsets.UTF_8));
      for (String address : Xhtml.addresses(doc)) {
        assertThat(address).as(file).doesNotContain("://").doesNotStartWith("/");
        String path = address.contains("#") ? address.substring(0, address.indexOf('#')) : address;
        if (!path.isEmpty()) {
          assertThat(files).as(file + " -> " + address).contains(NavigationTest.resolve(file, path));
          checked++;
        }
      }
    }
    assertThat(checked).isGreaterThan(50);
  }

  @Test
  void noRemoteAddressAppearsAnywhereInTheSite() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    build(repo);
    for (String file : filesOf(out)) {
      if (!file.endsWith(".png")) {
        assertThat(read(out.resolve(file))).as(file).doesNotContain("http://").doesNotContain("https://");
      }
    }
  }

  @Test
  void aHintFilesTextAppearsNowhereInTheSite() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    build(repo);
    for (String file : filesOf(out)) {
      assertThat(read(out.resolve(file))).as(file).doesNotContain("SENTINEL-HINT-TEXT");
    }
    assertThat(filesOf(out)).noneMatch(f -> f.contains("hints"));
  }

  @Test
  void anOldPageThatTheRepositoryNoLongerHasIsGoneAfterARebuild() throws Exception {
    RepoFixture repo = repository(tmp.resolve("repo"));
    build(repo);
    assertThat(out.resolve("docs/planning/note.html")).isRegularFile();
    Files.delete(repo.root().resolve("docs/planning/note.md"));
    TrackedFiles tracked = TrackedFiles.of(repo.tracked().files().stream().filter(f -> !f.equals("docs/planning/note.md")).toList());
    SiteWriter.write(Assembling.assemble(repo, tracked, repo.load()), repo.root(), target(repo), NioFileOps.INSTANCE, search());
    assertThat(out.resolve("docs/planning/note.html")).doesNotExist();
  }

  private static String read(Path file) {
    try {
      return Files.readString(file, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }
}

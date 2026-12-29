package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.model.Violation;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Task 3: the site's shape: curriculum order, contextual navigation, generated listings, and provenance. */
class NavigationTest {

  private static final String SUBTOPIC = "010-foundation/010-a/010-s/";

  private static String unitDir(String domain, String unit) {
    return domain + "/" + SUBTOPIC + unit;
  }

  private static String urlOf(String domain, String unit) {
    return "curriculum/" + unitDir(domain, unit) + "/index.html";
  }

  @Test
  void unitOrderIsTheCurriculumOrderNotTheIdOrder(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp)
        .unit("DS-ZZZ-001", "020-ds/010-foundation/010-a/010-s/010-u", "hints/")
        .unit("DS-AAA-001", "020-ds/010-foundation/010-a/010-s/020-u", "hints/");
    Site site = Assembling.assemble(repo);
    assertThat(site.units()).extracting(p -> p.page().title()).containsExactlyElementsOf(repo.load().units().stream().map(u -> "Unit " + u.metadata().id()).toList());
    assertThat(site.units().get(0).url()).contains("010-u"); // ZZZ first: the directory order wins over the id
  }

  @Test
  void unitOrderDoesNotDependOnTheOrderTheLoaderHandedTheUnitsOver(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp);
    for (int i = 1; i <= 5; i++) {
      repo.unit("U-" + (6 - i), "020-ds/010-foundation/010-a/010-s/0" + i + "0-u", "hints/");
    }
    UnitLoader.Loaded loaded = repo.load();
    List<String> expected = loaded.units().stream().map(u -> u.metadata().id()).toList();
    assertThat(expected).containsExactly("U-5", "U-4", "U-3", "U-2", "U-1");
    List<com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit> shuffled = new ArrayList<>(loaded.units());
    Collections.reverse(shuffled);
    Site site = Assembling.assemble(repo, repo.tracked(), new UnitLoader.Loaded(shuffled, List.of()));
    assertThat(site.units()).extracting(p -> p.page().title()).containsExactlyElementsOf(expected.stream().map(id -> "Unit " + id).toList());
  }

  @Test
  void aUnitPageShowsHowToGetHintsButNeverThem(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp).unit("U-1", "010-d/010-foundation/010-t/010-s/010-u", "hints/");
    repo.write("curriculum/010-d/010-foundation/010-t/010-s/010-u/hints/1.md", "SENTINEL-HINT-TEXT");
    SitePage page = Assembling.assemble(repo).units().get(0);
    assertThat(page.panelHtml()).contains("lab hint U-1").doesNotContain("SENTINEL-HINT-TEXT");
    assertThat(page.page().html() + page.panelHtml()).doesNotContain("SENTINEL-HINT-TEXT");
  }

  @Test
  void aUnitPanelNeverMentionsTheContentOfAnExcludedFile(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp).unit("U-1", "010-d/010-foundation/010-t/010-s/010-u", "hints/");
    String unitDir = "curriculum/010-d/010-foundation/010-t/010-s/010-u/";
    repo.write(unitDir + "hints/1.md", "# SENTINEL-HINT-TEXT one\n");
    repo.write(unitDir + "hints/2.md", "SENTINEL-HINT-TEXT two\n");
    repo.write(unitDir + "README.md", "# Unit U-1\n\nSee [the first hint](hints/1.md).\n");
    repo.write("docs/planning/note.md", "# Note\n\nHints live in [hint one](../../curriculum/010-d/010-foundation/010-t/010-s/010-u/hints/1.md).\n");
    Site site = Assembling.assemble(repo);
    StringBuilder everything = new StringBuilder();
    for (SitePage page : site.pages()) {
      everything.append(page.page().html()).append(page.page().text()).append(page.page().title()).append(page.panelHtml());
    }
    site.manifest().forEach(m -> everything.append(m.outputPath()).append(m.sources()));
    assertThat(everything.toString()).doesNotContain("SENTINEL-HINT-TEXT");
    assertThat(site.manifest()).flatExtracting(Provenance::sources).noneMatch(s -> s.contains("hints"));
  }

  @Test
  void prerequisitesLinkToUnitPagesAndUnitsListWhatTheyUnlock(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp);
    UnitYaml.of("U-1").title("First unit").into(repo, unitDir("010-d", "010-u"));
    UnitYaml.of("U-2").title("Second unit").requires("U-1").into(repo, unitDir("010-d", "020-u"));
    Site site = Assembling.assemble(repo);
    SitePage first = Assembling.page(site, urlOf("010-d", "010-u"));
    SitePage second = Assembling.page(site, urlOf("010-d", "020-u"));
    String towardsFirst = PageUrls.relative(second.url(), first.url());
    String towardsSecond = PageUrls.relative(first.url(), second.url());
    assertThat(second.panelHtml()).contains("href=\"" + towardsFirst + "\"").contains("First unit");
    assertThat(first.panelHtml()).contains("href=\"" + towardsSecond + "\"").contains("Second unit");
    assertThat(first.panelHtml()).containsIgnoringCase("unlocks");
    assertThat(second.panelHtml()).doesNotContainIgnoringCase("unlocks");
  }

  @Test
  void aPrerequisiteThatDoesNotExistIsNotLinked(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp);
    UnitYaml.of("U-1").requires("NOPE").into(repo, unitDir("010-d", "010-u"));
    Site site = Assembling.assemble(repo);
    String panel = site.units().get(0).panelHtml();
    assertThat(panel).contains("NOPE").doesNotContain("href=\"NOPE").doesNotContain("NOPE</a>");
    assertThat(Assembling.codes(site)).isEmpty();
  }

  @Test
  void previousAndNextFollowCurriculumOrderAcrossDomains(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp);
    UnitYaml.of("B-1").into(repo, unitDir("020-b", "010-u"));
    UnitYaml.of("A-2").into(repo, unitDir("010-a", "020-u"));
    UnitYaml.of("A-1").into(repo, unitDir("010-a", "010-u"));
    Site site = Assembling.assemble(repo);
    assertThat(site.units()).extracting(SitePage::url).containsExactly(urlOf("010-a", "010-u"), urlOf("010-a", "020-u"), urlOf("020-b", "010-u"));
    SitePage firstOfFirstDomain = site.units().get(0);
    SitePage lastOfFirstDomain = site.units().get(1);
    SitePage firstOfSecondDomain = site.units().get(2);
    assertThat(firstOfFirstDomain.prevUrl()).isNull();
    assertThat(firstOfFirstDomain.nextUrl()).isEqualTo(lastOfFirstDomain.url());
    assertThat(lastOfFirstDomain.prevUrl()).isEqualTo(firstOfFirstDomain.url());
    assertThat(lastOfFirstDomain.nextUrl()).isEqualTo(firstOfSecondDomain.url());
    assertThat(firstOfSecondDomain.prevUrl()).isEqualTo(lastOfFirstDomain.url());
    assertThat(firstOfSecondDomain.nextUrl()).isNull();
  }

  @Test
  void pagesThatAreNotUnitsHaveNoPreviousOrNext(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp).write("docs/testing/a.md", "# A\n").write("docs/testing/b.md", "# B\n");
    UnitYaml.of("U-1").into(repo, unitDir("010-d", "010-u"));
    Site site = Assembling.assemble(repo);
    for (SitePage page : site.pages()) {
      if (!site.units().contains(page)) {
        assertThat(page.prevUrl()).as(page.url()).isNull();
        assertThat(page.nextUrl()).as(page.url()).isNull();
        assertThat(page.panelHtml()).as(page.url()).isEmpty();
      }
    }
  }

  @Test
  void aUnitWhoseDocsFileIsMissingIsAViolationNotACrash(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp);
    UnitYaml.of("U-1").into(repo, unitDir("010-d", "010-u"));
    UnitYaml.of("U-LOST").docs("absent.md").into(repo, unitDir("010-d", "020-u"));
    java.nio.file.Files.delete(repo.root().resolve("curriculum/" + unitDir("010-d", "020-u") + "/absent.md"));
    TrackedFiles tracked = TrackedFiles.of(repo.tracked().files().stream().filter(f -> !f.endsWith("absent.md")).toList());
    Site site = Assembling.assemble(repo, tracked, repo.load());
    List<Violation> found = site.violations().stream().filter(v -> v.code().equals("UNIT_DOC_MISSING")).toList();
    assertThat(found).hasSize(1);
    assertThat(found.get(0).message()).contains("U-LOST").contains("absent.md");
    assertThat(site.units()).extracting(p -> p.page().title()).containsExactly("Unit U-1");
  }

  @Test
  void twoUnitsThatShareOneDocsFileAreReportedAndOnlyTheFirstOwnsThePage(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp);
    UnitYaml.of("U-1").docs("../010-u/README.md").into(repo, unitDir("010-d", "020-u"));
    UnitYaml.of("U-0").into(repo, unitDir("010-d", "010-u"));
    Site site = Assembling.assemble(repo);
    assertThat(site.violations()).filteredOn(v -> v.code().equals("UNIT_DOC_SHARED")).hasSize(1);
    assertThat(site.units()).hasSize(1);
    assertThat(site.units().get(0).panelHtml()).contains("U-0");
  }

  @Test
  void assessmentIsLinkedOnlyWhenItExists(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp);
    UnitYaml.of("U-1").into(repo, unitDir("010-d", "010-u"));
    UnitYaml.of("U-2").assessment("absent.md").into(repo, unitDir("010-d", "020-u"));
    java.nio.file.Files.delete(repo.root().resolve("curriculum/" + unitDir("010-d", "020-u") + "/absent.md"));
    TrackedFiles tracked = TrackedFiles.of(repo.tracked().files().stream().filter(f -> !f.endsWith("absent.md")).toList());
    Site site = Assembling.assemble(repo, tracked, repo.load());
    SitePage with = Assembling.page(site, urlOf("010-d", "010-u"));
    SitePage without = Assembling.page(site, urlOf("010-d", "020-u"));
    assertThat(with.panelHtml().split("assessment.html", -1)).as("one link").hasSize(2);
    assertThat(with.panelHtml()).contains("href=\"assessment.html\"");
    assertThat(without.panelHtml()).doesNotContain("assessment");
    assertThat(site.manifest()).filteredOn(m -> m.outputPath().equals(with.url())).singleElement().satisfies(m -> assertThat(m.sources()).contains("curriculum/" + unitDir("010-d", "010-u") + "/assessment.md"));
  }

  @Test
  void aDirectoryWithoutAReadmeGetsAGeneratedListing(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp)
        .unit("U-2", "020-data-structures/020-advanced/010-t/010-s/010-u", "hints/")
        .unit("U-1", "020-data-structures/010-foundation/010-t/010-s/010-u", "hints/");
    Site site = Assembling.assemble(repo);
    SitePage listing = Assembling.page(site, "curriculum/020-data-structures/index.html");
    assertThat(Site.isGenerated(listing)).isTrue();
    assertThat(listing.page().title()).isEqualTo("Data structures");
    assertThat(listing.page().html()).contains("<h1>Data structures</h1>");
    List<String> hrefs = hrefs(listing.page().html());
    assertThat(hrefs).containsExactly("010-foundation/index.html", "020-advanced/index.html");
    assertThat(listing.section()).isEqualTo(Section.LEARN);
    // and a real README is never replaced by a listing
    assertThat(site.pages().stream().filter(p -> p.url().equals("index.html"))).hasSize(1);
    assertThat(Site.isGenerated(Assembling.page(site, "index.html"))).isFalse();
  }

  @Test
  void aListingOrdersUnitsByCurriculumOrderNotByTitleOrId(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp);
    UnitYaml.of("ZZZ").title("Alpha").into(repo, unitDir("010-d", "010-u"));
    UnitYaml.of("AAA").title("Zulu").into(repo, unitDir("010-d", "020-u"));
    Site site = Assembling.assemble(repo);
    SitePage subtopic = Assembling.page(site, "curriculum/" + unitDir("010-d", "").replaceAll("/$", "") + "/index.html");
    assertThat(hrefs(subtopic.page().html())).containsExactly("010-u/index.html", "020-u/index.html");
  }

  @Test
  void unknownDocsDirectoriesAreStillPublished(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp)
        .write("docs/zzz/new.md", "# New\n")
        .write("docs/aaa/early.md", "# Early\n")
        .write("docs/reviews/r.md", "# R\n")
        .write("docs/planning/p.md", "# P\n")
        .write("docs/architecture/a.md", "# A\n")
        .write("docs/testing/t.md", "# T\n");
    Site site = Assembling.assemble(repo);
    SitePage created = Assembling.page(site, "docs/zzz/new.html");
    assertThat(created.section()).isEqualTo(Section.PROJECT);
    SitePage docs = Assembling.page(site, "docs/index.html");
    assertThat(hrefs(docs.page().html())).containsExactly(
        "testing/index.html", "architecture/index.html", "planning/index.html", "reviews/index.html", "aaa/index.html", "zzz/index.html");
  }

  @Test
  void adrsAreOrderedByNumber(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp)
        .write("docs/architecture/adr/0002-second.md", "# Second\n")
        .write("docs/architecture/adr/0010-tenth.md", "# Tenth\n")
        .write("docs/architecture/adr/0001-first.md", "# First\n");
    Site site = Assembling.assemble(repo);
    SitePage adrs = Assembling.page(site, "docs/architecture/adr/index.html");
    assertThat(hrefs(adrs.page().html())).containsExactly("0001-first.html", "0002-second.html", "0010-tenth.html");
  }

  @Test
  void numberedNamesAreComparedAsNumbersNotText(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp)
        .write("docs/planning/9-nine.md", "# Nine\n")
        .write("docs/planning/10-ten.md", "# Ten\n")
        .write("docs/planning/1-one.md", "# One\n");
    Site site = Assembling.assemble(repo);
    assertThat(hrefs(Assembling.page(site, "docs/planning/index.html").page().html())).containsExactly("1-one.html", "9-nine.html", "10-ten.html");
  }

  @Test
  void breadcrumbsEndAtTheHomePage(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp).unit("U-1", "020-data-structures/010-foundation/010-arrays/010-fundamentals/010-u", "hints/");
    Site site = Assembling.assemble(repo);
    SitePage unit = site.units().get(0);
    List<Crumb> crumbs = unit.breadcrumb();
    assertThat(crumbs.get(0)).isEqualTo(new Crumb("Home", "index.html"));
    assertThat(crumbs).extracting(Crumb::title).containsExactly("Home", "Curriculum", "Data structures", "Foundation", "Arrays", "Fundamentals", "Unit U-1");
    assertThat(crumbs.get(crumbs.size() - 1).url()).isEqualTo(unit.url());
    assertThat(crumbs).extracting(Crumb::url).allSatisfy(u -> assertThat(u).doesNotStartWith("/").doesNotContain(":"));
    assertThat(Assembling.page(site, "index.html").breadcrumb()).containsExactly(new Crumb("Home", "index.html"));
  }

  @Test
  void theSitemapListsEveryPageOnce(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp)
        .write("CONTRIBUTING.md", "# Contributing\n")
        .write("docs/testing/t.md", "# T\n")
        .write("docs/curriculum/ROADMAP.md", "# Roadmap\n")
        .unit("U-1", "020-data-structures/010-foundation/010-arrays/010-fundamentals/010-u", "hints/");
    Site site = Assembling.assemble(repo);
    SitePage sitemap = Assembling.page(site, "sitemap.html");
    assertThat(site.pages()).contains(sitemap);
    List<String> listed = hrefs(sitemap.page().html()).stream().map(h -> resolve("sitemap.html", h)).toList();
    assertThat(listed).doesNotHaveDuplicates();
    assertThat(listed).containsExactlyInAnyOrderElementsOf(site.pages().stream().map(SitePage::url).toList());
    assertThat(sitemap.section()).isEqualTo(Section.START);
    assertThat(sitemap.page().html()).contains("<h1>Sitemap</h1>");
  }

  @Test
  void theSitemapGroupsPagesBySectionInOrder(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp)
        .write("CONTRIBUTING.md", "# Contributing\n")
        .write("docs/testing/t.md", "# T\n")
        .write("docs/curriculum/ROADMAP.md", "# Roadmap\n")
        .unit("U-1", "020-data-structures/010-foundation/010-arrays/010-fundamentals/010-u", "hints/");
    Site site = Assembling.assemble(repo);
    List<String> listed = hrefs(Assembling.page(site, "sitemap.html").page().html()).stream().map(h -> resolve("sitemap.html", h)).toList();
    List<Section> sections = listed.stream().map(u -> Assembling.page(site, u).section()).toList();
    List<Section> sorted = new ArrayList<>(sections);
    Collections.sort(sorted);
    assertThat(sections).isEqualTo(sorted);
    assertThat(sections).contains(Section.START, Section.LEARN, Section.REFERENCE, Section.PROJECT);
  }

  @Test
  void sectionsFollowWhereAPageLives(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp)
        .write("CONTRIBUTING.md", "# Contributing\n")
        .write("docs/README.md", "# Docs\n")
        .write("docs/testing/t.md", "# T\n")
        .write("docs/curriculum/ROADMAP.md", "# Roadmap\n")
        .write("curriculum/README.md", "# Curriculum\n");
    Site site = Assembling.assemble(repo);
    assertThat(Assembling.page(site, "index.html").section()).isEqualTo(Section.START);
    assertThat(Assembling.page(site, "CONTRIBUTING.html").section()).isEqualTo(Section.START);
    assertThat(Assembling.page(site, "curriculum/index.html").section()).isEqualTo(Section.LEARN);
    assertThat(Assembling.page(site, "docs/index.html").section()).isEqualTo(Section.PROJECT);
    assertThat(Assembling.page(site, "docs/testing/t.html").section()).isEqualTo(Section.PROJECT);
    assertThat(Assembling.page(site, "docs/curriculum/ROADMAP.html").section()).isEqualTo(Section.REFERENCE);
    assertThat(Assembling.page(site, "docs/curriculum/index.html").section()).isEqualTo(Section.REFERENCE);
  }

  @Test
  void answerKeyHeadingsAreRejectedOnUnitPages(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp)
        .unit("U-1", "010-d/010-foundation/010-t/010-s/010-u", "hints/")
        .unit("U-2", "010-d/010-foundation/010-t/010-s/020-u", "hints/")
        .write("docs/planning/x.md", "# X\n\n## Reference explanation\n\nFine here.\n");
    repo.write("curriculum/010-d/010-foundation/010-t/010-s/010-u/README.md", "# Unit U-1\n\n## Reference explanation\n\nthe answer\n");
    repo.write("curriculum/010-d/010-foundation/010-t/010-s/020-u/assessment.md", "# Assessment\n\n### Answer Key\n\nthe answer\n");
    Site site = Assembling.assemble(repo);
    List<Violation> found = site.violations().stream().filter(v -> v.code().equals("ANSWER_KEY_HEADING")).toList();
    assertThat(found).hasSize(2);
    assertThat(found).extracting(v -> v.file().toString()).anyMatch(f -> f.endsWith("010-u/README.md")).anyMatch(f -> f.endsWith("020-u/assessment.md"));
    assertThat(found).allSatisfy(v -> assertThat(v.file().toString()).doesNotContain("docs/planning"));
  }

  @Test
  void unitPanelTextIsEscaped(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp);
    UnitYaml.of("U-1").title("<b>x</b> & y").into(repo, unitDir("010-d", "010-u"));
    UnitYaml.of("U-2").requires("U-1", "<i>nope</i>").objectives("<script>alert(1)</script> & more").competencies("a<b").patterns("two\"quote").into(repo, unitDir("010-d", "020-u"));
    Site site = Assembling.assemble(repo);
    String panel = Assembling.page(site, urlOf("010-d", "020-u")).panelHtml();
    assertThat(panel).contains("&lt;b&gt;x&lt;/b&gt; &amp; y");
    assertThat(panel).contains("&lt;i&gt;nope&lt;/i&gt;").contains("&lt;script&gt;alert(1)&lt;/script&gt; &amp; more").contains("a&lt;b").contains("two&quot;quote");
    assertThat(panel).doesNotContain("<b>").doesNotContain("<script").doesNotContain("<i>");
    for (SitePage page : site.pages()) {
      assertThat(page.panelHtml()).doesNotContain("<b>x").doesNotContain("<script");
    }
  }

  @Test
  void aUnitPanelIsBuiltFromTheMetadata(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp);
    UnitYaml.of("U-1").objectives("Do the first thing", "Do the second thing").competencies("implementation", "testing").patterns("two-pointers").into(repo, unitDir("010-d", "010-u"));
    String panel = Assembling.assemble(repo).units().get(0).panelHtml();
    assertThat(panel).contains("U-1", "foundation", "data-structures", "arrays", "fundamentals", "2h", "Do the first thing", "Do the second thing", "implementation", "testing", "two-pointers", "U-1-E1", "2026-12-30");
    assertThat(panel).contains("./lab start U-1", "./lab test U-1", "./lab verify U-1", "./lab hint U-1");
  }

  @Test
  void everyOutputPageHasProvenance(@TempDir Path tmp) throws Exception {
    Site site = Assembling.assemble(fullFixture(tmp));
    List<String> manifestPaths = site.manifest().stream().map(Provenance::outputPath).toList();
    for (SitePage page : site.pages()) {
      assertThat(manifestPaths.stream().filter(p -> p.equals(page.url())).count()).as(page.url()).isEqualTo(1);
    }
    assertThat(manifestPaths).doesNotHaveDuplicates();
    assertThat(manifestPaths).isSorted();
    for (Provenance entry : site.manifest()) {
      boolean generated = entry.kind() == Provenance.Kind.GENERATED;
      boolean isPage = site.pages().stream().anyMatch(p -> p.url().equals(entry.outputPath()));
      if (isPage) {
        assertThat(generated).as(entry.outputPath()).isEqualTo(Site.isGenerated(Assembling.page(site, entry.outputPath())));
      }
    }
  }

  @Test
  void aRealPageNamesItsOwnMarkdownFileAsItsSource(@TempDir Path tmp) throws Exception {
    Site site = Assembling.assemble(fullFixture(tmp));
    Provenance home = site.manifest().stream().filter(m -> m.outputPath().equals("index.html")).findFirst().orElseThrow();
    assertThat(home.kind()).isEqualTo(Provenance.Kind.PAGE);
    assertThat(home.sources()).containsExactly("README.md");
    Provenance note = site.manifest().stream().filter(m -> m.outputPath().equals("docs/planning/note.html")).findFirst().orElseThrow();
    assertThat(note.sources()).containsExactly("docs/planning/note.md");
  }

  @Test
  void generatedListingsAndThePanelNameOnlyPublishedSources(@TempDir Path tmp) throws Exception {
    RepoFixture repo = fullFixture(tmp);
    repo.write("curriculum/" + unitDir("010-d", "010-u") + "/hints/9.md", "# HINT\n");
    Site site = Assembling.assemble(repo);
    PublicationPolicy policy = new PublicationPolicy(repo.root(), repo.tracked(), repo.load().units());
    assertThat(site.manifest()).isNotEmpty();
    for (Provenance entry : site.manifest()) {
      for (String source : entry.sources()) {
        assertThat(policy.decide(source).published()).as(entry.outputPath() + " names " + source).isTrue();
      }
      assertThat(entry.sources()).as(entry.outputPath()).isSorted().doesNotHaveDuplicates();
    }
    Provenance listing = site.manifest().stream().filter(m -> m.outputPath().equals("curriculum/index.html")).findFirst().orElseThrow();
    assertThat(listing.kind()).isEqualTo(Provenance.Kind.GENERATED);
    assertThat(listing.sources()).isNotEmpty();
    Provenance sitemap = site.manifest().stream().filter(m -> m.outputPath().equals("sitemap.html")).findFirst().orElseThrow();
    List<String> realPages = site.pages().stream().filter(p -> !Site.isGenerated(p)).map(p -> p.page().repoPath()).sorted().toList();
    assertThat(sitemap.sources()).containsExactlyElementsOf(realPages);
    Provenance panelUnit = site.manifest().stream().filter(m -> m.outputPath().equals(urlOf("010-d", "020-u"))).findFirst().orElseThrow();
    assertThat(panelUnit.sources()).contains("curriculum/" + unitDir("010-d", "020-u") + "/README.md", "curriculum/" + unitDir("010-d", "020-u") + "/assessment.md", "curriculum/" + unitDir("010-d", "010-u") + "/README.md");
  }

  @Test
  void aListingNamesTheSourcesOfTheListingsBelowItWhateverTheirNames(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp).write("docs/zzz/new.md", "# New\n").write("docs/aaa/early.md", "# Early\n").write("docs/mmm/sub/deep.md", "# Deep\n");
    Site site = Assembling.assemble(repo);
    Provenance docs = site.manifest().stream().filter(m -> m.outputPath().equals("docs/index.html")).findFirst().orElseThrow();
    assertThat(docs.sources()).containsExactly("docs/aaa/early.md", "docs/mmm/sub/deep.md", "docs/zzz/new.md");
  }

  @Test
  void imagesAreAssetsWithTheirOwnProvenanceEntryOnce(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp)
        .write("docs/img/pic.png", "not really a png")
        .write("docs/a.md", "# A\n\n![pic](img/pic.png)\n")
        .write("docs/b.md", "# B\n\n![pic again](img/pic.png)\n");
    Site site = Assembling.assemble(repo);
    List<Provenance> assets = site.manifest().stream().filter(m -> m.kind() == Provenance.Kind.ASSET).toList();
    assertThat(assets).singleElement().satisfies(m -> {
      assertThat(m.outputPath()).isEqualTo("docs/img/pic.png");
      assertThat(m.sources()).containsExactly("docs/img/pic.png");
    });
  }

  @Test
  void anImageWhoseNameCannotBeAnAddressIsAViolationAndIsNotInTheManifest(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp)
        .write("docs/img/my pic.png", "x")
        .write("docs/a.md", "# A\n\n![pic](<img/my pic.png>)\n");
    Site site = Assembling.assemble(repo);
    assertThat(Assembling.codes(site)).contains("UNSAFE_ASSET_PATH");
    assertThat(site.manifest()).noneMatch(m -> m.kind() == Provenance.Kind.ASSET);
  }

  @Test
  void anUntrackedUnitIsLeftOutWithAnUntrackedUnitWarning(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp);
    UnitYaml.of("U-KEEP").into(repo, unitDir("010-d", "010-u"));
    UnitYaml.of("U-NEW").into(repo, unitDir("010-d", "020-u"));
    TrackedFiles tracked = TrackedFiles.of(repo.tracked().files().stream().filter(f -> !f.contains("020-u/unit.yaml")).toList());
    Site site = Assembling.assemble(repo, tracked, repo.load());
    assertThat(site.units()).extracting(p -> p.page().title()).containsExactly("Unit U-KEEP");
    assertThat(site.warnings()).singleElement().asString().startsWith("UNTRACKED_UNIT").contains("U-NEW");
    // the unit's other files are still ordinary pages of the directory, but it has no panel and no unit entry
    assertThat(site.units()).noneMatch(p -> p.panelHtml().contains("U-NEW"));
  }

  @Test
  void theRenderersViolationsAreCarriedIntoTheSite(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp).write("docs/a.md", "# A\n\n[gone](nowhere.md)\n");
    Site site = Assembling.assemble(repo);
    assertThat(Assembling.codes(site)).contains("BROKEN_LINK");
  }

  @Test
  void aWellFormedRepositoryHasNoViolationsAndNoWarnings(@TempDir Path tmp) throws Exception {
    Site site = Assembling.assemble(fullFixture(tmp));
    assertThat(site.violations()).isEmpty();
    assertThat(site.warnings()).isEmpty();
  }

  @Test
  void everyAddressIsRelativeAndSafe(@TempDir Path tmp) throws Exception {
    Site site = Assembling.assemble(fullFixture(tmp));
    for (SitePage page : site.pages()) {
      List<String> addresses = new ArrayList<>(List.of(page.url()));
      page.breadcrumb().forEach(c -> addresses.add(c.url()));
      if (page.prevUrl() != null) {
        addresses.add(page.prevUrl());
      }
      if (page.nextUrl() != null) {
        addresses.add(page.nextUrl());
      }
      assertThat(addresses).allSatisfy(a -> assertThat(a).matches("[A-Za-z0-9._/-]+").doesNotStartWith("/").doesNotContain(".."));
    }
  }

  @Test
  void theSameRepositoryGivesTheSameSite(@TempDir Path tmp) throws Exception {
    Site one = Assembling.assemble(fullFixture(tmp.resolve("one")));
    Site two = Assembling.assemble(fullFixture(tmp.resolve("two")));
    assertThat(two.pages().stream().map(p -> p.url() + "|" + p.page().html() + "|" + p.panelHtml() + "|" + p.breadcrumb() + p.prevUrl() + p.nextUrl()).collect(Collectors.toList()))
        .isEqualTo(one.pages().stream().map(p -> p.url() + "|" + p.page().html() + "|" + p.panelHtml() + "|" + p.breadcrumb() + p.prevUrl() + p.nextUrl()).collect(Collectors.toList()));
    assertThat(two.manifest()).isEqualTo(one.manifest());
  }

  @Test
  void listingTitlesDoNotDependOnTheDefaultLocale(@TempDir Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp).write("docs/items/info.md", "# Info\n");
    java.util.Locale before = java.util.Locale.getDefault();
    try {
      java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr-TR"));
      Site site = Assembling.assemble(repo);
      assertThat(Assembling.page(site, "docs/items/index.html").page().title()).isEqualTo("Items");
    } finally {
      java.util.Locale.setDefault(before);
    }
  }

  /** A repository with two units (the second requires the first), a few docs, and a real root README. */
  static RepoFixture fullFixture(Path tmp) throws Exception {
    RepoFixture repo = RepoFixture.create(tmp);
    UnitYaml.of("U-1").title("First unit").into(repo, unitDir("010-d", "010-u"));
    UnitYaml.of("U-2").title("Second unit").requires("U-1").into(repo, unitDir("010-d", "020-u"));
    repo.write("CONTRIBUTING.md", "# Contributing\n");
    repo.write("docs/planning/note.md", "# Note\n\nText.\n");
    repo.write("docs/curriculum/ROADMAP.md", "# Roadmap\n");
    return repo;
  }

  /** The {@code href}s of the anchors in a fragment of HTML, in order. */
  static List<String> hrefs(String html) {
    List<String> found = new ArrayList<>();
    java.util.regex.Matcher m = java.util.regex.Pattern.compile("href=\"([^\"]*)\"").matcher(html);
    while (m.find()) {
      found.add(m.group(1));
    }
    return found;
  }

  /** The site address that a relative {@code href} on the page at {@code from} leads to. */
  static String resolve(String from, String href) {
    List<String> parts = new ArrayList<>(List.of(from.split("/")));
    parts.remove(parts.size() - 1);
    for (String part : href.split("/")) {
      if (part.equals("..")) {
        parts.remove(parts.size() - 1);
      } else if (!part.equals(".")) {
        parts.add(part);
      }
    }
    return String.join("/", parts);
  }
}

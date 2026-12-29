# Phase 5 — Documentation Portal: Implementation Plan

> **Status: PROPOSED, awaiting the owner's approval (prepared 2026-12-29). Nothing in this plan is implemented.** Phase 6 does not start without separate approval.
>
> **For agentic workers:** REQUIRED SUB-SKILL: use `superpowers:subagent-driven-development` (recommended for the mechanical tasks) or `superpowers:executing-plans`. Steps use checkbox (`- [ ]`) syntax. Test code is given in full for the tests that define a contract; the other tests are specified row by row (setup, action, exact assertion) and are written in the same step.

**Goal:** a locally generated, offline, searchable HTML portal built from the repository's Markdown and unit metadata, that authors no content of its own, reveals no hint or reference solution, never touches progress, and is verified to the same standard as the rest of the project.

**Architecture:** a new module `tooling/lab-docs` (Java, no new runtime toolchain) parses the Markdown with commonmark-java, orders the curriculum with the existing `UnitLoader` and `CurriculumOrder`, resolves and validates every link, and writes a deterministic static site with a client-side search index. The CLI gets `lab docs build|check|search`. The portal is a pure function of tracked files: the same repository gives the same bytes, wherever it is checked out.

**Tech Stack:** Java 25, Maven Wrapper 3.9.x, JUnit and AssertJ (already managed), Jackson (already managed), and two new public Maven Central artifacts, `org.commonmark:commonmark` and `org.commonmark:commonmark-ext-gfm-tables` (BSD-2-Clause). Hand-written CSS and about 100 lines of JavaScript, no external hosts.

**Spec:** `docs/planning/PROJECT_SPEC.md` ("Documentation": *Markdown is the source of truth. A locally generated, searchable portal may be built from it but never authors content separately.*), `docs/testing/VERIFICATION_POLICY.md`, ADR-0001, ADR-0006, ADR-0011 (single ordering system, exercise-scoped verification), `docs/planning/PROGRESS.md` ("Outstanding commitments").

## Global Constraints

Every task's requirements include this section. Values are copied from the specification and the accepted decisions.

- Java 25 LTS, Maven Wrapper 3.9.x, base package `com.interviewlab` (D-001, D-002). The shell default is AppleJDK 21, which the build rejects: set `JAVA_HOME` to Temurin 25 first.
- **AI independence.** No AI API calls at runtime, no mandatory subscription, no online account, no external learning platform. The portal and every learner workflow work with the JDK and the Maven Wrapper alone. Nothing in the site loads from, or calls, a remote host.
- **Public dependencies only** (D-011, ADR-0006): Maven Central, public GitHub. `NonPublicHostScanner` passes on sources and on generated output.
- **Markdown is the source of truth.** The portal adds derived navigation and a metadata panel built from `unit.yaml`; it never contains prose of its own. `src/main/resources` holds only a stylesheet and a script.
- **One ordering system** (D-054): the curriculum order is `CurriculumOrder`, through `UnitLoader`. The portal never sorts units by anything else.
- **Verification and progress are untouched.** The portal never runs Maven, never reads or writes `.lab/`, never changes a verdict, a plan, a scope, or the progress schema (ADR-0008 to ADR-0012).
- **No spoilers.** Hints and reference solutions are never rendered, indexed, or copied (`PROJECT_SPEC.md`: hints are progressive; assisted and unassisted attempts are recorded separately). `lab hint` and `lab solution` stay the only way to see them, because they record that the learner did.
- **Testing standards:** tests are never disabled or weakened to pass; no wall-clock assertions for correctness; a test that measures time uses a very large margin. Every defect class is proved by a seeded defect that makes a test fail. Defect injection (mutation) results are recorded.
- Exit codes (D-010): 0 success, 1 usage, 2 incomplete, 3 incorrect, 4 environment or untrusted, 5 internal.
- Git: repo-local identity `mthanuj`, `commit.gpgsign=false`, no AI attribution anywhere, no force-push. Push at verified task boundaries, after the repository host scan. Ping the owner after a push that needs review.
- Reports separate **verified here** from **pending the owner's run**. Failures and skipped checks are reported plainly.
- Anything that cannot run in the agent's sandbox is handed to the owner as an exact command with absolute paths, with the output to send back. Results are never inferred.

**Shell setup for every command in this plan** (the commands use these variables):

```bash
export REPO=/Users/mullaguri.thanuj/IdeaProjects/InterviewLab
export JAVA_HOME=/Users/mullaguri.thanuj/Library/Java/JavaVirtualMachines/temurin-25.0.5.1/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
```

---

## Decisions for the owner to approve

Approving this plan approves the three decisions below and the two documentation corrections after them. Each decision has a recommendation; say if you want a different choice and the affected tasks are named.

### A. OD-002: which portal tool (D-063)

| | **Option 1: in-repo Java generator** (recommended) | Option 2: MkDocs Material |
|---|---|---|
| Toolchain | JDK and Maven Wrapper only, like every other learner workflow | adds Python and pip; a second toolchain to install and keep working |
| Ordering | reads `UnitLoader`/`CurriculumOrder`: the portal order is, by construction, the `lab list` order | needs a generated `nav`; a second place where curriculum order can drift (the F-018 defect class) |
| Content outside `docs/` | reads `curriculum/` and `docs/` directly | `docs_dir` is one tree, so `curriculum/` needs symlinks, a copy step, or a plugin, i.e. generator code anyway |
| No spoilers | exclusion rules are code, with seeded-defect tests (a hint, wherever its directory is declared) | a glob in `mkdocs.yml`, which no test of ours can prove against a renamed `hints:` directory |
| Offline and `file://` | designed for it (search index is a script, not a fetched JSON) | works, with plugin settings |
| Cost | we write and test about 1,500 lines, and the look is plainer | polished theme, built-in search, no code of ours to test |

**Recommendation: Option 1.** It keeps the baseline (ADR-0001), reuses the ordering and metadata code that three reviews hardened, and lets the spoiler rule be tested. If you choose Option 2 instead, Tasks 2 to 6 are replaced by a smaller "generate `mkdocs.yml` and the staging tree from `UnitLoader`" task, and the Python requirement is recorded as a known limitation; Tasks 1, 7 (as `lab docs` calling `mkdocs`), 8, and 9 still apply.

### B. Publication and spoiler policy (D-064)

1. Published: the root `README.md`, `CONTRIBUTING.md`, everything under `curriculum/` and `docs/` that is Markdown (units, assessments, domain and topic READMEs, the curriculum, testing, architecture, planning, and review documents). Not published: `curriculum/_templates/`, every unit's declared hints directory (whatever its name) and any directory named `hints`, `reference-solutions/`, and everything outside the roots.
2. `assessment.md` is learner-facing and published. The authoring standard (section 6) says an assessment has a "reference explanation". That explanation must not be in `assessment.md`: it moves to `reference-solutions/<module>/assessments/<unit-id>.md`, and the standard is amended (Task 9). The portal rejects a unit page that has a heading such as "Reference explanation" or "Answer key".
3. The portal never reads `.lab/`. Progress stays in `lab status`, so the portal cannot disclose a learner's progress when someone shares the generated site.

### C. Commitments (D-062, D-066)

1. The OD-005 items (jqwik, PIT with a CI-enforced score, the `assessment` profile, `UNCOVERED_FAILURE`) and the automated "every code sample in the docs is compiled or run" check become **a gate between Phase 5 and Phase 6**, with its own plan and approval. Reason: Phase 6 mass-authors units, and the authoring standard (sections 4, 6, and 7) already requires, for every unit, a `mutation` profile run and verified code samples. Without the gate, each Phase 6 unit would either break the standard or carry a manual exception. This plan does not build any of it.
2. The CLI commands in the specification that no phase was assigned get the landings in `PROGRESS.md`: `modules`, `topics`, `roadmap`, `next`, `progress`, `dashboard` in Phase 6; `benchmark` in Phase 7; `infra` in Phase 8; `interview` in Phase 10; `revise`, `weaknesses` in Phase 11; `audit` in Phase 12.

### Two documentation defects the new checks will find (fixed in Task 7)

I ran the planned path and command checks as a throwaway script over the 43 Markdown files the portal would publish today (this plan will be the 44th). They report exactly two problems, both older than this phase. They are fixed in Task 7, test-first, because the real-repository test would otherwise fail:

1. `docs/curriculum/ROADMAP.md` says "The CLI's `next` command derives the real recommendation from prerequisites." There is no `next` command. It is reworded to say the command is planned and where it is tracked.
2. `docs/testing/VERIFICATION_POLICY.md` says "Audit reports live in `docs/testing/audits/`." That directory does not exist, and the 2026-12-28 audit is recorded in `PROGRESS.md`. The policy text is owner-approved (D-023) and is **not** changed. Instead `docs/testing/audits/README.md` is added, an index of where the audit records are (`PROGRESS.md`, "Verification audit (2026-12-28)", and the verification-audit sections of the review reports). No audit is moved.

## Scope and non-goals

**In scope:** the generator, the site, search (browser and `lab docs search`), the checks that make the docs trustworthy (links, anchors, repository paths, CLI commands named in the docs), the `lab docs` commands, the verification harness for all of it, CI, and the documentation of the above.

**Out of scope (each stays tracked, nothing is dropped):** any change to exercises, starters, tests, reference solutions, `verification.yaml`, verification, progress, mastery, or CLI verdicts; progress or dashboard views in the portal; a hosted or deployed site; Mermaid or other diagram languages (images are supported, and code fences render as code); syntax highlighting (it would need a bundled library; tracked as a limitation); the OD-005 items and the CLI commands above; Windows verification; the licence (OD-001).

## What is preserved, and the guard for each

| Invariant | Guard in this plan |
|---|---|
| One curriculum order (D-054) | The navigation is built only from `UnitLoader.load(...).units()`. Task 3 tests it against shuffled input; Task 7 adds a test that the portal's unit order equals `lab list`. |
| Independent exercise verification (ADR-0011) | No file under `modules/`, `reference-solutions/`, `tooling/lab-verify/`, `tooling/lab-progress/`, `curriculum/**/unit.yaml`, `verification.yaml`, `hints/`, or `assessment.md` changes. Task 8's script runs `git diff --name-only` against the baseline and fails if any is touched. `Lab.java` gains one registration line; `DocsCommand` is a new file. |
| Progress integrity (ADR-0009, ADR-0010) | The portal never opens `.lab/`. Task 6 has a test that a build with a `.lab/progress.json` present is byte-identical to one without. Hints are not published, so a learner cannot read them without `lab hint` recording it. |
| Testing standards | Test-first in every task; a seeded defect for each defect class (Tasks 1 to 7); a defect-injection pass with at least 32 mutants (Task 8); a real run on the real repository. |
| AI independence | JDK and Maven Wrapper only; no network at build or read time; Task 4 and Task 8 check the output for any URL the sources did not contain. |
| Public dependencies (ADR-0006) | Two Maven Central artifacts, both BSD-2-Clause; the host scan runs on the sources and on the generated site. |
| Verdict semantics and timeouts (ADR-0008 to ADR-0012) | Not touched; `LabCliTest`, `TimeoutCliTest`, and the other existing tests must pass unchanged. |

## Commitments register (carried forward, none weakened)

The register is in `docs/planning/PROGRESS.md` (D-062). It already lists each item with its proposed landing. This phase's changes to it are: OD-002 leaves the register when the plan is approved and built (Task 9); the two documentation corrections leave it in Task 7; every other row stays exactly as it is.

## File structure

```text
pom.xml                                            modify: module, two managed dependencies
tooling/lab-docs/pom.xml                           create
tooling/lab-docs/src/main/java/com/interviewlab/lab/docs/
  package-info.java
  PageUrls.java            repo path -> site URL, relative links between URLs
  SourceSelector.java      which Markdown files are pages, and why the others are not
  Slugger.java             heading ids (GitHub rules, unique per page)
  SiteRenderer.java        parse, resolve links, render; collects violations
  LinkResolver.java        one link: page, unrendered file, image, external, or a violation
  Navigation.java          the Site: pages, sections, breadcrumbs, siblings, prev/next
  UnitPanel.java           the derived metadata panel of a unit page
  PageTemplate.java        the HTML around a page
  OutputDirectory.java     the safe-to-write rules for --out
  SiteWriter.java          deterministic writing, atomic replace
  SearchIndex.java         tokenizer, index, query (the reference semantics)
  DocChecks.java           repository paths and CLI commands named in the docs
  OutputAudit.java         checks on the generated site itself
  SiteBuilder.java         the pipeline: build() and check()
  BuildReport.java
tooling/lab-docs/src/main/resources/portal/
  style.css  search.js  (layout fragments are Java text blocks, not resources)
tooling/lab-docs/src/test/java/com/interviewlab/lab/docs/   one test class per class above, plus RepoFixture
cli/lab-cli/src/main/java/com/interviewlab/lab/cli/DocsCommand.java   create
cli/lab-cli/src/main/java/com/interviewlab/lab/cli/Lab.java           modify: register DocsCommand (one line)
cli/lab-cli/pom.xml                                modify: depend on lab-docs
cli/lab-cli/src/test/java/com/interviewlab/lab/cli/DocsCommandTest.java, PortalRealRepositoryTest.java
tooling/scripts/portal-check.sh                    create
.github/workflows/verification.yml                 modify: a `portal` job
docs/...                                           see Task 9
```

---

## Task 1: Module, dependencies, and which files are pages

**Files:**
- Modify: `$REPO/pom.xml` (module list, `commonmark.version` property, two `dependencyManagement` entries)
- Create: `$REPO/tooling/lab-docs/pom.xml`, `.../docs/package-info.java`, `PageUrls.java`, `SourceSelector.java`
- Test: `.../docs/RepoFixture.java` (helper), `PageUrlsTest.java`, `SourceSelectorTest.java`

**Interfaces:**
- Produces:
  - `final class PageUrls { static String of(String repoPath); static String relative(String fromUrl, String toUrl); }`. `README.md` maps to `index.html`, `a/README.md` to `a/index.html`, `a/b.md` to `a/b.html`. `relative("a/b.html", "c/d.html")` is `../c/d.html`.
  - `record SourceSelector.Selection(List<String> pages, Map<String,String> excluded, List<Violation> violations)`. `pages` are repository-relative, `/`-separated, sorted; `excluded` maps a Markdown path inside the published roots to its reason (`hint` or `template`).
  - `static Selection SourceSelector.select(Path repoRoot, List<UnitLoader.LoadedUnit> units) throws IOException`.
  - Test helper `RepoFixture`: `create(Path)`, `write(String repoPath, String content)`, `unit(String id, String dirUnderCurriculum, String hintsDir, String... prerequisites)` (writes a valid `unit.yaml`, a `README.md` titled with the id, and an `assessment.md`), `load()` returning `UnitLoader.Loaded`, `root()`.
- Consumes: `UnitLoader.load(Path curriculum)`, `UnitLoader.LoadedUnit(unitDir, unitFile, metadata)`, `UnitMetadata.hints()`, `Violation(code, file, message)`.

- [ ] **Step 1: Pre-flight, owner's terminal (the agent's sandbox has no network).** Print the current release of the two artifacts:

```bash
for a in commonmark commonmark-ext-gfm-tables; do printf '%s ' "$a"; curl -s "https://repo1.maven.org/maven2/org/commonmark/$a/maven-metadata.xml" | grep -E '<release>' | tr -d ' \n'; echo; done
```

Send back the two lines. Let `V` be the release both print (they are released together). If they differ, the older one is `V` and both are pinned to it.

- [ ] **Step 2: Declare the dependencies.** In the root POM add `<commonmark.version>V</commonmark.version>` and the two managed artifacts. Create `tooling/lab-docs/pom.xml` with parent `interview-lab`, dependencies `lab-curriculum`, `commonmark`, `commonmark-ext-gfm-tables`, `jackson-databind`, and test dependencies `junit-jupiter`, `assertj-core`. Add the module before `cli/lab-cli`. Ask the owner to resolve once, online:

```bash
"$REPO/mvnw" -B -f "$REPO/pom.xml" -pl tooling/lab-docs -am dependency:resolve
```

Expected: `BUILD SUCCESS`. After that the agent runs everything with `-o`.

- [ ] **Step 3: Write `RepoFixture` and the failing tests.** `RepoFixture.unit` writes the `unit.yaml` by copying `curriculum/020-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics/unit.yaml` as a Java text block and replacing `id`, `title`, `hints`, and `prerequisites`, because `UnitLoader` parses in strict mode and rejects unknown or missing fields. `SourceSelectorTest` and `PageUrlsTest` (rows below), plus this contract-defining test:

```java
@Test
void aUnitsDeclaredHintsDirectoryIsNeverAPageWhateverItIsCalled(@TempDir Path tmp) throws Exception {
  RepoFixture repo = RepoFixture.create(tmp).unit("U-1", "010-d/010-foundation/010-t/010-s/010-u", "help/");
  repo.write("curriculum/010-d/010-foundation/010-t/010-s/010-u/help/1.md", "SENTINEL-HINT-TEXT");
  SourceSelector.Selection s = SourceSelector.select(repo.root(), repo.load().units());
  assertThat(s.pages()).noneMatch(p -> p.contains("/help/"));
  assertThat(s.excluded()).containsEntry("curriculum/010-d/010-foundation/010-t/010-s/010-u/help/1.md", "hint");
}
```

`SourceSelectorTest` rows:

| Test | Setup | Assertion |
|---|---|---|
| `rootsArePublished` | `README.md`, `CONTRIBUTING.md`, `docs/a/b.md`, a unit README and assessment | `pages` is exactly those, sorted |
| `markdownOutsideTheRootsIsNotAPage` | `modules/x/README.md`, `reference-solutions/x/README.md`, `tooling/README.md`, `.github/x.md` | none in `pages`, none in `excluded` |
| `conventionalHintsDirectoryIsExcludedEvenIfUndeclared` | `curriculum/x/hints/1.md` with no `unit.yaml` | in `excluded` as `hint` |
| `hintsAtAnyDepthAreExcluded` | `.../hints/sub/2.md` | excluded as `hint` |
| `templatesAreNotPages` | `curriculum/_templates/unit/README.md` | excluded as `template` |
| `generatedAndHiddenDirectoriesAreSkipped` | `docs/target/x.md`, `docs/.lab/y.md`, `docs/node_modules/z.md`, `docs/.git/w.md` | none in `pages` |
| `caseInsensitiveUrlCollisionIsAViolation` | `docs/A.md` and `docs/a.md` | one `DUPLICATE_PAGE_URL` violation naming both |
| `symlinksAreNotFollowed` (skipped on Windows) | `docs/out` is a symlink to a directory outside the repository holding `leak.md` | `leak.md` is in neither list |
| `pagesAreSortedWithForwardSlashes` | files created in shuffled order | `pages` equals its sorted copy and has no `\` |

`PageUrlsTest` rows: `README.md` to `index.html`; `curriculum/a/README.md` to `curriculum/a/index.html`; `docs/x.md` to `docs/x.html`; `relative` from the same directory, from a deeper one, from the root, and between sibling directories; a path with a space or `#` is rejected with `IllegalArgumentException`.

- [ ] **Step 4: Run, and see it fail.**

```bash
"$REPO/mvnw" -o -B -f "$REPO/pom.xml" -pl tooling/lab-docs -am -Dtest='SourceSelectorTest,PageUrlsTest' -Dsurefire.failIfNoSpecifiedTests=false verify
```

Expected: compilation failure (the classes do not exist).

- [ ] **Step 5: Implement** `PageUrls` and `SourceSelector` (walk the three roots without following symlinks; skip `target`, `.lab`, `.git`, `node_modules` at any depth; exclude by the units' declared `hints` directories and by the name `hints`; exclude `_templates`; detect URL collisions on the lower-cased URL).
- [ ] **Step 6: Run the same command.** Expected: all tests pass. Then `"$REPO/mvnw" -o -B -f "$REPO/pom.xml" verify` (whole build): `BUILD SUCCESS`, existing counts unchanged (lab-support 1, lab-verify 135, lab-curriculum 167, lab-progress 160, lab-cli 110).
- [ ] **Step 7: Commit and push** (host scan is in the build): `feat(docs): lab-docs module and page selection (Phase 5, task 1)`.

---

## Task 2: Render Markdown safely and resolve every link

**Files:** create `Slugger.java`, `LinkResolver.java`, `SiteRenderer.java`; test `SlugAndRenderTest.java`, `LinkResolverTest.java`.

**Interfaces:**
- Consumes: `SourceSelector.Selection`, `PageUrls`.
- Produces:
  - `record Heading(int level, String id, String text)`.
  - `record RenderedPage(String repoPath, String title, String html, List<Heading> headings, String text, List<String> images)`; `text` is plain text for search, `images` are the repository paths to copy.
  - `record SiteRenderer.Result(List<RenderedPage> pages, List<Violation> violations)`.
  - `static Result SiteRenderer.render(Path repoRoot, SourceSelector.Selection selection) throws IOException`: pass 1 parses every page and collects heading ids; pass 2 resolves links and renders.
  - Violation codes (stable): `BROKEN_LINK` (same code `LinkChecker` uses), `BROKEN_ANCHOR`, `LINK_ESCAPES_REPOSITORY`, `UNSAFE_URL`, `MISSING_TITLE`, `IMAGE_MISSING`, `IMAGE_TYPE`, `IMAGE_TOO_LARGE`.

- [ ] **Step 1: Write the failing tests.** Contract-defining ones:

```java
@Test
void rawHtmlAndScriptsAreEscapedNeverEmitted() throws Exception {
  RenderedPage p = renderOne("# T\n\n<script>alert(1)</script>\n\ntext <b onclick=x>b</b>\n");
  assertThat(p.html()).doesNotContain("<script").doesNotContain("<b onclick").contains("&lt;script&gt;");
}

@Test
void aJavascriptLinkIsAViolationAndIsNotEmitted() throws Exception {
  Result r = render("docs/a.md", "# T\n\n[x](javascript:alert(1))\n");
  assertThat(r.violations()).extracting(Violation::code).contains("UNSAFE_URL");
  assertThat(r.pages().get(0).html()).doesNotContain("javascript:");
}

@Test
void aLinkThatLeavesTheRepositoryIsRejectedEvenWhenTheTargetExists() throws Exception {
  Files.writeString(tmp.getParent().resolve("outside.md"), "# O\n");
  Result r = render("docs/a.md", "# T\n\n[x](../../outside.md)\n");
  assertThat(r.violations()).extracting(Violation::code).containsExactly("LINK_ESCAPES_REPOSITORY");
}

@Test
void aLinkToAnExistingFileThatIsNotAPageIsShownAsItsRepositoryPath() throws Exception {
  repo.write("modules/m/A.java", "class A {}");
  Result r = render("docs/a.md", "# T\n\nSee [A](../modules/m/A.java).\n");
  assertThat(r.violations()).isEmpty();
  assertThat(r.pages().get(0).html()).contains("A <code>modules/m/A.java</code>").doesNotContain("<a href=\"../modules");
}
```

Remaining rows:

| Test | Setup | Assertion |
|---|---|---|
| `slugRulesMatchGitHub` | headings `Hello, World!`, `Step 1: Do it`, `` `code` heading ``, `Überblick`, `  padded  ` | ids `hello-world`, `step-1-do-it`, `code-heading`, `überblick`, `padded` |
| `duplicateHeadingsGetNumberedIds` | three `## Same` | ids `same`, `same-1`, `same-2` |
| `relativeMarkdownLinkBecomesHtml` | `docs/x/y.md` links `../z.md` | `href="../z.html"` |
| `linkToADirectoryWithAReadmeGoesToItsIndex` | `[d](../curriculum/a/)` and `a/README.md` exists | `href` ends `a/index.html` |
| `sameDocumentAnchorAndCrossPageAnchorResolve` | `[a](#s)` and `[b](z.md#t)`, headings exist | no violations, `href="#s"`, `z.html#t` |
| `anchorToAMissingHeadingIsABrokenAnchor` | `[b](z.md#nope)` | `BROKEN_ANCHOR` |
| `linkToAMissingFileIsBrokenLink` | `[x](nope.md)` | `BROKEN_LINK` |
| `linkToAHintFileIsPlainPathAndItsContentIsNeverRead` | `[h](../hints/1.md)`, hint file holds `SENTINEL` | html has `<code>…/hints/1.md</code>`; html and `text` do not contain `SENTINEL` |
| `externalLinksKeepTheirHrefWithNoopener` | `[e](https://example.org/p)` | `href="https://example.org/p"` and `rel="noopener noreferrer"` |
| `localImageIsRecordedAndRelative` | `![d](img/a.png)`, file exists | `images` has the path, `src` relative |
| `imageProblems` | missing file; `.exe`; 3 MiB file | `IMAGE_MISSING`, `IMAGE_TYPE`, `IMAGE_TOO_LARGE` |
| `tablesRender` | GFM table | `<table>` present |
| `titleIsTheFirstH1AndAPageWithoutOneIsAViolation` | no `# ` line | `MISSING_TITLE` |
| `plainTextHasNoMarkup` | `**bold** and \`code\`` | `text` is `bold and code` |

- [ ] **Step 2: Run, see them fail** (class missing): the Task 1 command with `-Dtest='SlugAndRenderTest,LinkResolverTest'`.
- [ ] **Step 3: Implement.** Configure commonmark with the tables extension, `escapeHtml(true)`, `sanitizeUrls(true)`, and a custom attribute provider for heading ids. Resolve every `Link` and `Image` node in a visitor before rendering; classify the target as page, unrendered existing file (replace the link by its text plus a code span), image, external, or violation. These two library options are what the tests above pin: if the pinned version behaves differently, the tests fail and the configuration is corrected, not the tests.
- [ ] **Step 4: Run the tests.** Expected: pass. Run the whole build. Expected: `BUILD SUCCESS`.
- [ ] **Step 5: Commit and push:** `feat(docs): safe Markdown rendering and link resolution (Phase 5, task 2)`.

---

## Task 3: Navigation and unit pages

**Files:** create `Navigation.java`, `UnitPanel.java`; test `NavigationTest.java`, `UnitPanelTest.java`.

**Interfaces:**
- Consumes: `SiteRenderer.Result`, `UnitLoader.Loaded`, `CurriculumOrder`.
- Produces:
  - `enum Section { START, LEARN, REFERENCE, PROJECT }`.
  - `record SitePage(RenderedPage page, String url, Section section, List<Crumb> breadcrumb, String prevUrl, String nextUrl, String panelHtml)`; `record Crumb(String title, String url)`.
  - `record Site(List<SitePage> pages, List<SitePage> units, List<Violation> violations)`.
  - `static Site Navigation.assemble(Path repoRoot, SiteRenderer.Result rendered, UnitLoader.Loaded curriculum)`.
- **Navigation is contextual, not global:** each page gets its breadcrumb, its siblings, its children, and previous/next in curriculum order, plus a generated `sitemap.html` listing everything once. A global tree in every page would grow with the square of the number of units, and this curriculum will have hundreds. A directory with no README gets a generated listing page (derived, not authored).
- Sections: README and `CONTRIBUTING.md` are START; `curriculum/**` is LEARN; `docs/curriculum/**` is REFERENCE; the rest of `docs/**` is PROJECT, ordered `testing`, `architecture` (ADRs by their number), `planning`, `reviews`, then any other directory alphabetically (a new directory is never dropped).

- [ ] **Step 1: Write the failing tests.** Contract-defining:

```java
@Test
void unitOrderIsTheCurriculumOrderNotTheIdOrder(@TempDir Path tmp) throws Exception {
  RepoFixture repo = RepoFixture.create(tmp)
      .unit("DS-ZZZ-001", "020-ds/010-foundation/010-a/010-s/010-u", "hints/")
      .unit("DS-AAA-001", "020-ds/010-foundation/010-a/010-s/020-u", "hints/");
  Site site = assemble(repo);
  assertThat(site.units()).extracting(p -> p.page().title())
      .containsExactlyElementsOf(repo.load().units().stream().map(u -> u.metadata().title()).toList());
  assertThat(site.units().get(0).url()).contains("010-u"); // ZZZ first: the directory order wins
}

@Test
void aUnitPageShowsHowToGetHintsButNeverThem(@TempDir Path tmp) throws Exception {
  RepoFixture repo = RepoFixture.create(tmp).unit("U-1", "010-d/010-foundation/010-t/010-s/010-u", "hints/");
  repo.write("curriculum/010-d/010-foundation/010-t/010-s/010-u/hints/1.md", "SENTINEL-HINT-TEXT");
  SitePage page = assemble(repo).units().get(0);
  assertThat(page.panelHtml()).contains("lab hint U-1").doesNotContain("SENTINEL-HINT-TEXT");
  assertThat(page.page().html() + page.panelHtml()).doesNotContain("SENTINEL-HINT-TEXT");
}
```

| Test | Setup | Assertion |
|---|---|---|
| `prerequisitesLinkToUnitPagesAndUnitsListWhatTheyUnlock` | U-2 requires U-1 | U-2's panel links U-1's URL; U-1's panel lists U-2 under "unlocks" |
| `aPrerequisiteThatDoesNotExistIsNotLinked` | prerequisite `NOPE` | shown as plain text `NOPE`, no violation (the validator owns that) |
| `previousAndNextFollowCurriculumOrderAcrossDomains` | units in two domains | next of the last unit of domain 1 is the first of domain 2; first has no previous |
| `aUnitWhoseDocsFileIsMissingIsAViolationNotACrash` | `docs: README.md` absent | `UNIT_DOC_MISSING` naming the unit |
| `assessmentIsLinkedOnlyWhenItExists` | one unit with, one without | link present once |
| `aDirectoryWithoutAReadmeGetsAGeneratedListing` | `curriculum/010-d/` has only subdirectories | a page exists whose links are its children in order, and its title is the humanised directory name |
| `unknownDocsDirectoriesAreStillPublished` | `docs/zzz/new.md` | a PROJECT page exists for it, after the known directories |
| `adrsAreOrderedByNumber` | `0002-…`, `0010-…`, `0001-…` | order 1, 2, 10 |
| `breadcrumbsEndAtTheHomePage` | a deep unit | crumbs from Home down to the unit |
| `theSitemapListsEveryPageOnce` | | each page URL appears exactly once |
| `answerKeyHeadingsAreRejectedOnUnitPages` | unit README has `## Reference explanation` | `ANSWER_KEY_HEADING`; the same heading in `docs/` is fine |
| `unitPanelTextIsEscaped` | a unit title `<b>x</b> & y` | escaped in the panel |

- [ ] **Step 2: Run, see fail.**
- [ ] **Step 3: Implement** (title for a directory page is its README's H1 or the humanised directory name; the panel is built only from `UnitMetadata`).
- [ ] **Step 4: Run the tests, then the whole build.**
- [ ] **Step 5: Commit and push:** `feat(docs): curriculum-order navigation and unit pages (Phase 5, task 3)`.

---

## Task 4: The static site, written safely

**Files:** create `PageTemplate.java`, `OutputDirectory.java`, `SiteWriter.java`, `src/main/resources/portal/style.css`; test `PageTemplateTest.java`, `OutputDirectoryTest.java`, `SiteWriterTest.java`, `ContrastTest.java`.

**Interfaces:**
- Consumes: `Site`.
- Produces: `static String PageTemplate.html(SitePage page, Site site, String assetsPrefix)`; `final class OutputDirectory { static Path prepare(Path repoRoot, Path requested) throws IOException; }` (throws `UnsafeOutputException extends IOException`); `static void SiteWriter.write(Site site, Path repoRoot, Path out, byte[] searchScript, byte[] searchIndexScript) throws IOException` (the images to copy come from each page's `RenderedPage.images()`).

Rules the tests pin:
- Every page is well-formed XHTML-compatible HTML (parsed by the JDK's own XML parser in the test, after removing the doctype), has `lang="en"`, one `<title>`, exactly one `<h1>`, `<header>`, `<nav>`, `<main>`, a skip link that is the first focusable element, heading levels that never skip, unique ids, and works with JavaScript off (the search box is the only element that needs it, and it is hidden until the script runs).
- Every `href` and `src` the template emits is relative; every internal one resolves to a file in the output. No `http://` or `https://` appears in `style.css`, `search.js`, or a template. The page opens from `file://`.
- Output is deterministic: sorted, UTF-8, LF, no timestamps, no absolute path of the machine.
- **The write is safe.** `--out` is refused if it is the repository root, an ancestor of it, inside `curriculum/`, `docs/`, `modules/`, `reference-solutions/`, `tooling/`, `cli/`, or `.git/`, a file, or a non-empty directory without the marker file `.lab-portal`. The site is written to a sibling temporary directory and moved into place only after every file is written, so a failed build leaves the previous site intact. Only a directory that holds the marker is ever emptied, and symlinks are not followed.

- [ ] **Step 1: Write the failing tests.** Contract-defining:

```java
@ParameterizedTest
@ValueSource(strings = {".", "curriculum", "curriculum/020-data-structures", "docs", "modules", ".git", ".."})
void unsafeOutputDirectoriesAreRefused(String relative, @TempDir Path tmp) throws Exception {
  RepoFixture repo = RepoFixture.create(tmp);
  Files.createDirectories(repo.root().resolve("modules"));
  Files.createDirectories(repo.root().resolve(".git"));
  assertThatThrownBy(() -> OutputDirectory.prepare(repo.root(), repo.root().resolve(relative).normalize()))
      .isInstanceOf(UnsafeOutputException.class);
}

@Test
void aFailedBuildLeavesThePreviousSiteIntact(@TempDir Path tmp) throws Exception {
  Path out = tmp.resolve("site");
  SiteWriter.write(smallSite(), repo, out, js, idx);
  String before = hashTree(out);
  assertThatThrownBy(() -> SiteWriter.write(siteWithAnUnwritablePage(), repo, out, js, idx)).isInstanceOf(IOException.class);
  assertThat(hashTree(out)).isEqualTo(before);
}
```

| Test | Assertion |
|---|---|
| `aNonEmptyDirectoryWithoutTheMarkerIsRefusedAndLeftUntouched` | exception; the existing file is still there with the same bytes |
| `aDirectoryWithTheMarkerIsReplaced` | old files gone, new files present, marker present |
| `anAbsentOrEmptyDirectoryIsAccepted` | site written |
| `aSymlinkInsideTheOutputIsNotFollowedWhenReplacing` (POSIX) | the symlink's target outside the output is untouched |
| `outputIsByteIdenticalWhenBuiltTwiceAndFromADifferentCheckoutPath` | two builds from two copies of the fixture at different temp paths give equal trees |
| `noAbsolutePathOrTimestampIsEmbedded` | no file contains the temp root or a 4-digit year-month-day pattern the build could have produced |
| `everyPageIsWellFormedWithOneH1LandmarksAndASkipLink` | as above |
| `everyInternalHrefAndSrcResolvesToAnOutputFile` | walk the output |
| `noUrlInAssets` | `style.css`, `search.js` contain neither `http://` nor `https://` nor `@import url(` |
| `contrastPairsMeetWcagAA` | the colour pairs in `PageTemplate.PALETTE` (light and dark) have contrast ratio at least 4.5 (3.0 for large text); the test computes the ratio from the hex values |
| `theSearchBoxIsHiddenUntilTheScriptRuns` | the form has the `hidden` attribute in the HTML |

- [ ] **Step 2: Run, see fail.**
- [ ] **Step 3: Implement** (layout fragments as Java text blocks; CSS with `prefers-color-scheme`, visible focus styles, a readable measure).
- [ ] **Step 4: Run the tests and the whole build.**
- [ ] **Step 5: Commit and push:** `feat(docs): static site writer with safe output handling (Phase 5, task 4)`.

---

## Task 5: Search, with one reference implementation

**Files:** create `SearchIndex.java`, `src/main/resources/portal/search.js`; test `SearchIndexTest.java`, `SearchScriptContractTest.java`.

**Interfaces:**
- Produces: `static SearchIndex SearchIndex.build(List<SitePage> pagesInNavigationOrder)`; `List<Hit> query(String q, int limit)` with `record Hit(String url, String title, String breadcrumb, int score)`; `String toScript()` (the file `search-index.js`, which assigns `window.LAB_SEARCH`; a script, not a JSON file, so the site works from `file://`).
- Semantics (the reference; the JavaScript mirrors it):
  - **Tokens:** split on every character that is not a Unicode letter or digit; keep pieces of two or more characters, lower-cased; a piece with a lower-to-upper or letter-digit boundary also yields its parts, so `sumRange` gives `sumrange`, `sum`, `range`, and `DS-ARRAY-001` gives `ds`, `array`, `001`.
  - **Page term score:** `8` if in the title, `+4` if in a heading, `+min(count in body, 5)`.
  - **Query:** each query token matches every indexed term it is a prefix of; the token's score for a page is the best matching term's score, doubled when the term equals the token; a page matches when every token has a score above zero (AND); the hit's score is the sum; hits are ordered by score descending, then by navigation order; at most `limit`.
  - Hints are not indexed because they are not pages. A page's index entry is built from `RenderedPage.text()` only.
- The index is emitted with terms sorted and numbers as integers, so it is deterministic. A build warning (not an error) is reported above 5 MiB, because a later sharding decision is then due (tracked in the limitations).

- [ ] **Step 1: Write the failing tests.** Contract-defining:

```java
@Test
void camelCaseIdentifiersAreFoundByTheirParts() {
  SearchIndex idx = SearchIndex.build(List.of(page("docs/a.html", "Arrays", "The sumRange method adds a half-open range.")));
  assertThat(idx.query("range", 10)).extracting(SearchIndex.Hit::url).containsExactly("docs/a.html");
  assertThat(idx.query("sumrange", 10)).hasSize(1);
  assertThat(idx.query("sum rang", 10)).hasSize(1);          // AND of two prefixes
  assertThat(idx.query("sum banana", 10)).isEmpty();         // AND: one token has no match
}

@Test
void aTitleMatchOutranksABodyMatchAndTiesFollowNavigationOrder() {
  SearchIndex idx = SearchIndex.build(List.of(
      page("a.html", "Other", "arrays arrays arrays"), page("b.html", "Arrays", "x"), page("c.html", "Third", "arrays")));
  assertThat(idx.query("arrays", 10)).extracting(SearchIndex.Hit::url).containsExactly("b.html", "a.html", "c.html");
}
```

| Test | Assertion |
|---|---|
| `tokenizerTable` | `sumRange` gives `[sumrange,sum,range]`; `DS-ARRAY-001` gives `[ds,array,001]`; `O(1)` gives `[]`; `Überblick` gives `[überblick]`; punctuation only gives `[]` |
| `prefixAndExactScoring` | an exact term scores double a prefix match of the same weight |
| `emptyAndWhitespaceQueriesReturnNothing` | `""`, `"  "` give an empty list, no exception |
| `limitIsHonoured` | 30 matching pages, `limit` 20 gives 20 |
| `scriptRoundTrips` | `toScript()` parsed back (strip `window.LAB_SEARCH=` and the trailing `;`, read with Jackson) gives pages, terms, and postings equal to the in-memory index |
| `scriptIsDeterministic` | two builds give equal strings |
| `hintTextIsNeverInTheIndex` | built through `Navigation` on a fixture with a hint holding `SENTINEL`, `toScript()` does not contain it |
| `scriptHasNoNetworkOrDynamicCodeFeatures` (`SearchScriptContractTest`) | `search.js` contains none of `fetch(`, `XMLHttpRequest`, `import(`, `eval(`, `new Function`, `document.write`, `http:`, `https:`, `WebSocket` |
| `scriptVersionMatchesTheIndexVersion` | the constant read by `search.js` equals `SearchIndex.VERSION` |

- [ ] **Step 2: Run, see fail.**
- [ ] **Step 3: Implement** the index and the script (a binary search for the prefix range, the same scoring, results rendered as a list in an `aria-live="polite"` region, Enter opens the first result; the index script is loaded lazily when the box first gets focus).
- [ ] **Step 4: Run the tests and the whole build.**
- [ ] **Step 5: Commit and push:** `feat(docs): search index and query semantics (Phase 5, task 5)`.

---

## Task 6: The pipeline, and the checks that make the docs trustworthy

**Files:** create `DocChecks.java`, `OutputAudit.java`, `BuildReport.java`, `SiteBuilder.java`; test `DocChecksTest.java`, `OutputAuditTest.java`, `SiteBuilderTest.java`.

**Interfaces:**
- Consumes: everything above, and a `Set<String> labCommands` supplied by the caller (the CLI passes the real subcommand names; `lab-docs` cannot depend on `lab-cli`).
- Produces: `record BuildReport(int pages, int units, List<Violation> violations, List<String> warnings, Path out)`; `static BuildReport SiteBuilder.build(Path repoRoot, Path out, Set<String> labCommands) throws IOException`; `static BuildReport SiteBuilder.check(Path repoRoot, Set<String> labCommands) throws IOException` (the same pipeline, writes nothing); `static SearchIndex SiteBuilder.index(Path repoRoot) throws IOException` (for `lab docs search`).
- **Fail closed:** if there is any violation, nothing is written. A violation list is deterministic (sorted by file, then code, then message).
- `DocChecks` (violations `MISSING_REPO_PATH`, `UNKNOWN_COMMAND`), applied to every page except those under `docs/planning/` and `docs/reviews/` (historical and forward-looking records may name paths and commands that no longer or do not yet exist):
  - an inline code span that looks like a repository path (it starts with `modules/`, `curriculum/`, `reference-solutions/`, `docs/`, `tooling/`, `cli/`, `assessments/`, `infrastructure/`, has no `<`, `*`, `{`, or `...`, and is not under `target/` or `.lab/`) must exist;
  - an inline code span or a `bash` fence line of the form `lab <word>` or `./lab <word>`, or the phrase ``the CLI's `<word>` command``, must name a command in `labCommands` (or `--help`, `--version`).
- `OutputAudit`: the generated site must contain no URL that the sources did not (external links the docs themselves contain are allowed), and `NonPublicHostScanner` finds nothing in it.

- [ ] **Step 1: Write the failing tests.** Contract-defining:

```java
@Test
void theRoadmapStyleSentenceAboutACommandThatDoesNotExistIsCaught() throws Exception {
  repo.write("docs/curriculum/ROADMAP.md", "# Roadmap\n\nThe CLI's `next` command derives the real recommendation.\n");
  BuildReport r = SiteBuilder.check(repo.root(), Set.of("list", "verify"));
  assertThat(r.violations()).extracting(Violation::code).containsExactly("UNKNOWN_COMMAND");
}

@Test
void aBuildWithAViolationWritesNothing() throws Exception {
  repo.write("docs/a.md", "# A\n\n[x](missing.md)\n");
  BuildReport r = SiteBuilder.build(repo.root(), tmp.resolve("site"), Set.of());
  assertThat(r.violations()).extracting(Violation::code).contains("BROKEN_LINK");
  assertThat(tmp.resolve("site")).doesNotExist();
}

@Test
void aProgressFileAnywhereChangesNothingInTheOutput() throws Exception {
  BuildReport a = SiteBuilder.build(repo.root(), tmp.resolve("a"), Set.of("list"));
  repo.write(".lab/progress.json", "{\"schemaVersion\":2,\"units\":{\"U-1\":{\"hintLevel\":5}}}");
  BuildReport b = SiteBuilder.build(repo.root(), tmp.resolve("b"), Set.of("list"));
  assertThat(hashTree(tmp.resolve("a"))).isEqualTo(hashTree(tmp.resolve("b")));
}
```

| Test | Assertion |
|---|---|
| `aMissingRepositoryPathInACodeSpanIsReported` | `` `modules/m/Nope.java` `` gives `MISSING_REPO_PATH`; an existing one, a `target/` path, a glob, and a path in `docs/planning/` do not |
| `commandsInFencesAndSpans` | `lab verify` ok; `lab frobnicate` gives `UNKNOWN_COMMAND`; `./lab --help` ok; the same sentence in `docs/reviews/` is exempt |
| `unloadableUnitsAreReportedNotFatal` | a broken `unit.yaml` gives a `Violation` from `UnitLoader`, the build still lists every problem |
| `externalLinkInTheDocsIsAllowedButNeverFetched` | the URL appears in the page; no other `http` appears in the site |
| `anUrlThatOnlyTheGeneratorWouldAddIsAViolation` | a mutated template that adds a CDN `<script src>` gives `OUTPUT_EXTERNAL_URL` (the audit is tested against a deliberately bad site) |
| `hostScanRunsOnTheOutput` | a source URL on the scanner's denylist gives the scanner's finding (the existing integrity test already blocks the source; this proves the output audit) |
| `checkAndBuildReportTheSameViolations` | equal lists |
| `reportOrderIsDeterministic` | violations sorted |
| `searchIndexForTheFixtureExcludesHints` | `index(...).toScript()` has no `SENTINEL` |

- [ ] **Step 2: Run, see fail.**
- [ ] **Step 3: Implement** the pipeline: load, select, render, assemble, run `DocChecks`, build the index, run `OutputAudit` on the in-memory output, and only then write.
- [ ] **Step 4: Run the tests and the whole build.** Expected: the real repository is not yet a test input (that arrives with Task 7, which has the real command registry).
- [ ] **Step 5: Commit and push:** `feat(docs): site pipeline, documentation checks, output audit (Phase 5, task 6)`.

---

## Task 7: `lab docs build | check | search`, and the real repository

**Files:** create `DocsCommand.java`, `DocsCommandTest.java`, `PortalRealRepositoryTest.java`; modify `Lab.java` (register the subcommand, one line), `cli/lab-cli/pom.xml` (depend on `lab-docs`).

**Interfaces:**
- Consumes: `SiteBuilder`, `OutputDirectory`, the picocli `CommandLine` registry.
- Produces:
  - `lab docs build [--out <dir>]`: default `<repo>/.lab/portal` (already git-ignored). Prints the page and unit counts and the `file://` URL of `index.html`. Exit 0; with violations, prints at most ten (code, file relative to the repository, message), says how many more, writes nothing, exit 4; an unsafe `--out` exits 4 and touches nothing.
  - `lab docs check`: the same checks, no output directory.
  - `lab docs search <words…>`: prints up to ten results as `title  (breadcrumb)  path`, or `no results`; exit 0. No words is exit 1.
  - The command set given to the checks is `new CommandLine(new Lab()).getSubcommands().keySet()`.

- [ ] **Step 1: Write the failing tests.** `DocsCommandTest` (fake environment, a fixture repository): `build` writes the site and prints a `file://` URL ending `index.html`; a violation gives exit 4 and an empty output directory; `--out` set to the repository root, `docs`, or an existing non-empty directory without the marker gives exit 4 with the target untouched (compare a hash before and after); `check` writes nothing; `search` finds a unit by a camel-case part of a method name and never returns the text of a hint; `search` with no words is exit 1; output is bounded (25 violations print 10 and "15 more"). `PortalRealRepositoryTest` (runs in the default build against the real repository): `SiteBuilder.check(repoRoot, realCommands)` has **zero violations**; the page count is at least the number of Markdown files under the published roots minus the excluded ones; the unit pages are in the same order as `Catalog.load(repo).units()` (the order `lab list` prints); no output file path contains `/hints/`; `index("sumRange")` finds `DS-ARRAY-001` first.
- [ ] **Step 2: Run, see fail.** (`DocsCommandTest` and `PortalRealRepositoryTest` do not compile.) `PortalRealRepositoryTest` asserts **zero** violations and is expected to fail on its first run with exactly two real, pre-existing defects: `UNKNOWN_COMMAND` (`next`) in `docs/curriculum/ROADMAP.md` and `MISSING_REPO_PATH` (`docs/testing/audits/`) in `docs/testing/VERIFICATION_POLICY.md`. The assertion is never loosened. This plan and the review records name commands and paths in `docs/planning/` and `docs/reviews/`, which are exempt.
- [ ] **Step 3: Implement** `DocsCommand`, then re-run: the two violations above are the only failures.
- [ ] **Step 3a: Fix the two defects** as described in "Two documentation defects" above: reword the `ROADMAP.md` sentence to "A `next` command that derives the recommendation from prerequisites is planned (see the commitments register in `docs/planning/PROGRESS.md`); today the recommended path is the prerequisite graph in each unit's metadata.", and add `docs/testing/audits/README.md`. Remove the corresponding row from the commitments register. Re-run: `PortalRealRepositoryTest` passes with zero violations.
- [ ] **Step 4: Run the new tests, then the whole build; run the existing CLI tests unchanged** (`LabCliTest`, `TimeoutCliTest`, `DiagnosticsCliTest`): the counts for the existing classes must equal the baseline.
- [ ] **Step 5: Drive it for real:**

```bash
"$REPO/lab" docs build --out /tmp/portal-real && echo "exit=$?" && ls /tmp/portal-real | head
"$REPO/lab" docs search sumRange
"$REPO/lab" docs build --out "$REPO/docs"; echo "exit=$?"   # must exit 4 and change nothing
git -C "$REPO" status --short                                # must show only the intended files
```

- [ ] **Step 6: Commit and push:** `feat(cli): lab docs build, check, and search (Phase 5, task 7)`.

---

## Task 8: Verification harness: script, CI job, defect injection, browser check

**Files:** create `tooling/scripts/portal-check.sh`; modify `.github/workflows/verification.yml`; create (not committed, like Review 005's) a mutant runner under `/tmp`.

- [ ] **Step 1: `portal-check.sh`** (real repository, real `./lab`, in a throwaway copy where it writes). It fails with a clear message on the first failure and checks:
  1. `lab docs build` on the real repository exits 0 and `check` exits 0.
  2. **No spoilers.** Every non-empty line of every real hint file is absent from the whole site (`grep -rF`); every line that appears in a reference overlay Java file but in no starter file of the same relative path, at least 25 characters long and not a comment, is absent from the site; no output path contains `/hints/`.
  3. **No foreign URLs.** The set of `https?://` URLs in the site is a subset of the URLs in the source Markdown; `assets/` holds none.
  4. **Determinism and relocation.** Two builds give identical trees (`diff -r`); a build of a copy of the repository at a different path gives the same tree.
  5. **Safety.** A directory with an unrelated file refuses `--out` (exit 4, file intact); a directory with the marker is replaced.
  6. **Links.** A standard-library `html.parser` pass (python3, already used by `cli-check.sh`) confirms every relative `href` and `src` exists.
  7. **Frozen paths.** `git diff --name-only <baseline>..HEAD` (baseline `0c360cc`) contains nothing under `modules/`, `reference-solutions/`, `tooling/lab-verify/`, `tooling/lab-progress/`, `curriculum/**/unit.yaml`, `verification.yaml`, `hints/`, or any `assessment.md`.
- [ ] **Step 2: Run it** and record the output. Expected: every check prints `ok`. Then prove each check can fail: seed a hint line into a rendered README, add a CDN URL to the template, move a relative link target, and touch `modules/`; each must make the script exit non-zero (the results go in `REVIEW_007.md`).
- [ ] **Step 3: CI.** Add a `portal` job to `verification.yml` (public actions only, JDK 25) running `tooling/scripts/portal-check.sh`.
- [ ] **Step 4: Defect injection.** Write at least 32 mutants **before** running any, covering: `SourceSelector` (S1 hint convention removed, S2 declared hints ignored, S3 templates included, S4 roots widened to `modules/`, S5 collision check removed), `SiteRenderer`/`LinkResolver` (R1 `escapeHtml` off, R2 `sanitizeUrls` off, R3 root-escape check removed, R4 missing-target check removed, R5 anchor check removed, R6 unrendered target emitted as a link, R7 `.md` not rewritten, R8 duplicate-id suffix removed, R9 image size check removed), `Navigation` (N1 order by id, N2 previous and next swapped, N3 unknown docs directory dropped, N4 prerequisites linked wrongly, N5 answer-key check removed), `SiteWriter`/`OutputDirectory` (W1 marker check removed, W2 refusal list shortened, W3 non-atomic replace, W4 absolute path embedded, W5 timestamp embedded, W6 symlinks followed), `SearchIndex` (Q1 prefix to exact, Q2 AND to OR, Q3 title weight removed, Q4 camel-case split removed, Q5 unstable tie-break), `DocChecks`/`OutputAudit` (A1 command check off, A2 path check off, A3 external-URL audit off, A4 host scan off), and the CLI (C1 unsafe `--out` accepted, C2 wrong exit code on violations, C3 `search` ignores the limit). Run each against the `lab-docs` and `lab-cli` tests in a throwaway copy. **Every mutant must be killed by a named test, or be shown equivalent with a written reason; a survivor gets a test and is re-run.** Results and the survivors found go in `REVIEW_007.md`.
- [ ] **Step 5: Browser check of search.** Open the built site from `file://` in a real browser (a headless Playwright run from a scratch directory outside the repository, which is not a repository dependency): reading works with JavaScript disabled; with it enabled, typing `sumrange` lists DS-ARRAY-001 first, Enter opens it, and the results match `lab docs search` for five fixed queries. If no browser can run in the agent's sandbox, this step is **pending the owner's run**, with the exact commands, and is reported that way.
- [ ] **Step 6: Commit and push:** `test(docs): portal verification script and CI job (Phase 5, task 8)`.

---

## Task 9: Documentation, decisions, and the review packet

**Files:** modify `README.md`, `curriculum/README.md`, `docs/curriculum/EXERCISE_AUTHORING_STANDARD.md`, `docs/curriculum/ROADMAP.md`, `docs/testing/TEST_STRATEGY.md`, `docs/planning/KNOWN_LIMITATIONS.md`, `DECISION_LOG.md`, `IMPLEMENTATION_PLAN.md`, `PROGRESS.md`; create `docs/architecture/adr/0013-documentation-portal.md`, `docs/reviews/REVIEW_007.md`.

- [ ] **Step 1: README.** Replace "The documentation portal is added in a later phase" with how to build and open it (`./lab docs build`, then the printed `file://` URL), that it needs no network and no tool beyond the JDK, that it shows no hints or solutions, and `./lab docs search`.
- [ ] **Step 2: `curriculum/README.md`.** What appears on the portal; that hints and reference solutions never do; that assessments are published, so a reference explanation goes under `reference-solutions/<module>/assessments/<unit-id>.md`.
- [ ] **Step 3: Authoring standard.** Section 6: the assessment's reference explanation lives under `reference-solutions/`, not in `assessment.md`; add to section 7 "`lab docs check` reports no violations". No other line of the standard changes.
- [ ] **Step 4: ADR-0013** (Accepted when the plan is approved): the decision, the options in "Decision A", the rejected alternatives (MkDocs Material; the Maven site plugin, whose search and navigation do not fit; a Node static-site tool), the spoiler policy, contextual navigation, determinism, the safe-write rules, and the consequences.
- [ ] **Step 5: `TEST_STRATEGY.md`** gains a "Portal" section naming the test classes, the seeded-defect approach, the script, and what is verified only by the script or the browser. **`KNOWN_LIMITATIONS.md`** gains: search behaviour in a browser is verified by the script and the browser check, not by the default build; no syntax highlighting; no diagram languages; the index is one file (warned above 5 MiB, sharding is a later decision); Windows is unverified; a learner who forks and adds content sees violations until the links and paths are right (the intended behaviour).
- [ ] **Step 6: Decision log and plan.** Rows D-063 (OD-002: the in-repo generator), D-064 (publication and spoiler policy), D-065 (the portal is a pure function of tracked files and never reads progress), D-066 (the OD-005 gate and the CLI command landings); OD-002 closed. `IMPLEMENTATION_PLAN.md`: the Phase 5 row and a detailed section, and a "Phase 5 gate" entry for the commitments gate. `PROGRESS.md`: current state, evidence, the register (OD-002 removed because built and verified; everything else unchanged).
- [ ] **Step 7: Final verification chain**, in this order, each with its output recorded: `"$REPO/mvnw" -o -B -f "$REPO/pom.xml" verify`; `reference-verify.sh`; `verdict-trust-check.sh`; `learner-tests-check.sh`; `negative-controls.sh` in both modes; `cli-check.sh`; `portal-check.sh`; `lab docs check`. The existing counts must not drop (lab-support 1, lab-verify 135, lab-curriculum 167, lab-progress 160, lab-cli at least 110) and quick 26, full 31, stress 3, 31 controls, `COMPLETE passed=63` must be unchanged.
- [ ] **Step 8: `REVIEW_007.md`** records, as a historical report, the evidence, the defect-injection result, the survivors found and the tests added for them, and what is pending the owner's run.
- [ ] **Step 9: Push, wait for `CI` and `Verification` (including the new `portal` job) on GitHub, record the run ids in the decision log, ping the owner.** Report **verified here** and **pending your run** separately. Stop: Phase 6 does not start.

---

## Phase 5 acceptance criteria

1. `./mvnw -o -B verify` passes, including every `lab-docs` test and `PortalRealRepositoryTest`; the baseline test counts and tier counts above are unchanged.
2. `./lab docs build` on the real repository has zero violations; the site opens from `file://`, reads with JavaScript off, and searches with it on.
3. `portal-check.sh` passes: no hint line and no reference-only line anywhere in the site, no foreign URL, deterministic and relocatable output, safe `--out` handling, every internal link resolves, no frozen path touched.
4. Defect injection: at least 32 mutants, each killed by a named test or shown equivalent with a reason.
5. `CI` and `Verification` (with the `portal` job) pass on GitHub for the final commit.
6. Documentation, decision log, plan, `PROGRESS.md`, and the commitments register are updated, and every register row that was not built is still there, unchanged.
7. The report separates what was verified here from what is pending the owner's run (the browser check, if no browser is available to the agent; Windows).

## Risks

| Risk | Handling |
|---|---|
| commonmark's `escapeHtml` or `sanitizeUrls` behave differently from what the tests pin in the pinned version | the tests are the specification; the configuration is changed, never the test |
| The first dependency resolution needs the network | Task 1, Step 2 is the owner's command; everything after runs offline |
| Search in a real browser is not covered by the default build | the Java reference semantics, the script contract test, the script's 5-query comparison, and the browser check; stated as a limitation, not hidden |
| The index grows with the curriculum | a warning above 5 MiB; sharding is a decision for the phase that gets there |
| The defect-injection runner is not committed (PIT is still an open commitment) | same as Review 005; its mutant list and results are in `REVIEW_007.md` |
| The `docs/planning` and `docs/reviews` exemption could hide a stale path | it is deliberate (they are dated records) and written in `KNOWN_LIMITATIONS.md` |
| Windows | unverified and tracked; `lab docs` is Java, so `lab.cmd` gets it without change |

## Estimate

Nine tasks, in order; each ends green, committed, and pushed. Roughly two to three working sessions, dominated by Task 2 (rendering and links), Task 4 (safe writing), and Task 8 (defect injection and the script). No calendar promise: the pace is set by your approval and by the results of each real run.

## Execution handoff

Once approved there are two ways to run it:

1. **Inline, with checkpoints** (recommended): I execute the tasks in this session in order, with a push and a short report after each. The tasks depend on each other, the first resolution needs your terminal, and the repository's sandbox constraints reward one pair of hands.
2. **Subagent-driven:** a fresh agent per task with a review after each, which is roughly nine implementer runs and nine review runs (18 agents, mostly on the cheaper model for Tasks 1, 4, 7, and 9, and the stronger model for Tasks 2, 3, 5, 6, and 8). Faster in wall-clock time, at a higher cost. Say so if you prefer it, and I will confirm the scale before starting.

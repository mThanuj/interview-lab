package com.interviewlab.lab.docs;

import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.UnaryOperator;

/**
 * The pipeline of the portal (Phase 5, Task 6): load the units, choose the published files, render,
 * assemble the site, run the documentation checks, plan the output in memory, audit it, and only then
 * write. It fails closed: if anything is wrong, nothing is written, and the previous portal is untouched.
 *
 * <p>The stages, in order. Each adds to one list of violations, and the audits run only when the earlier
 * stages found none (an audit of a site that is already refused would only add noise, and a site with
 * a broken link may not even be plannable):
 *
 * <ol>
 *   <li>The files that may be published: {@link TrackedFiles#ofGit} (the git index), or every regular
 *       file under the roots with {@link BuildOptions#workingTree()}, which the report says.
 *   <li>The units ({@link UnitLoader}). A {@code unit.yaml} that does not load is a violation if git
 *       tracks it and a warning if not (work in progress). The publication policy is given every unit that
 *       loaded, tracked or not, so a hints directory is excluded whoever declares it.
 *   <li>{@link SourceSelector}, {@link SiteRenderer}, {@link Navigation}: the pages, and the problems of
 *       the renderer and the navigation ({@link Site#violations()}, {@link Site#warnings()}).
 *   <li>{@link DocChecks} over every published page, with the command names the caller supplies.
 *   <li>The search index from {@link SearchDocuments} and the client script, then {@link SiteWriter#plan}.
 *   <li>The audits over the planned bytes: {@link OutputAudit} (remote resources, developer paths,
 *       provenance, non-public hosts) and {@link SpoilerAudit} with the secrets of the repository.
 *   <li>The write, through {@link OutputDirectory}'s safe replacement.
 * </ol>
 *
 * The output location is decided first, before anything is read, so an unsafe {@code --out} fails
 * without work and without touching anything.
 */
public final class SiteBuilder {

  /** One line of search results: what to show for a page, and where its source is. */
  public record SearchResult(String title, String breadcrumb, String path, int score) {}

  /**
   * What a test may replace.
   *
   * @param ops every file operation of the write
   * @param afterPlan applied to the plan before it is audited and written, so a test can hand the audits a defective site
   * @param indexWarnBytes the size above which the search index is a warning
   * @param userHome the home directory the output may not contain
   */
  record Seams(FileOps ops, UnaryOperator<SiteWriter.Plan> afterPlan, long indexWarnBytes, Path userHome) {

    static Seams real() {
      String home = System.getProperty("user.home");
      return new Seams(NioFileOps.INSTANCE, plan -> plan, SearchIndex.WARN_BYTES, home == null ? Path.of("") : Path.of(home));
    }

    Seams withOps(FileOps value) {
      return new Seams(value, afterPlan, indexWarnBytes, userHome);
    }

    Seams withAfterPlan(UnaryOperator<SiteWriter.Plan> hook) {
      return new Seams(ops, hook, indexWarnBytes, userHome);
    }

    Seams withUserHome(Path home) {
      return new Seams(ops, afterPlan, indexWarnBytes, home);
    }
  }

  /**
   * The planned site and what the audits say about it, whatever the documentation checks and the
   * navigation found. For tests that look at the real output below the command; nothing is written.
   */
  record Inspection(Site site, SiteWriter.Plan plan, List<Violation> audit) {}

  /** The pipeline up to the navigation: nothing is checked or planned yet. */
  private record Assembled(Path root, TrackedFiles tracked, UnitLoader.Loaded loaded, SourceSelector.Selection selection, Site site, List<Violation> violations, List<String> warnings) {}

  private SiteBuilder() {}

  // ---- the public API

  public static BuildReport build(Path repoRoot, Path out, Set<String> labCommands) throws IOException {
    return build(repoRoot, out, labCommands, BuildOptions.DEFAULT);
  }

  public static BuildReport build(Path repoRoot, Path out, Set<String> labCommands, BuildOptions options) throws IOException {
    return build(repoRoot, out, labCommands, options, Seams.real());
  }

  /** As above, with every file operation of the write going through {@code ops} (a test injects faults here). */
  public static BuildReport build(Path repoRoot, Path out, Set<String> labCommands, BuildOptions options, FileOps ops) throws IOException {
    return build(repoRoot, out, labCommands, options, Seams.real().withOps(ops));
  }

  /**
   * Builds the site and writes it to {@code out}, or writes nothing and says why.
   *
   * @throws UnsafeOutputException if {@code out} is a place the portal must not write (nothing was read or touched)
   * @throws OutputBusyException if another build of the same output is running
   * @throws PreviousPortalPreservedException if the new site could not be put in place and the previous one could not be moved back
   * @throws IOException if git cannot list the files (the message names {@code --working-tree}), or writing fails
   */
  static BuildReport build(Path repoRoot, Path out, Set<String> labCommands, BuildOptions options, Seams seams) throws IOException {
    Path root = repoRoot.toAbsolutePath().normalize();
    OutputDirectory.Target target = OutputDirectory.resolve(root, out);
    Run run = run(root, labCommands, options, seams);
    if (!run.violations().isEmpty()) {
      return report(run, null, List.of());
    }
    List<String> replaced = SiteWriter.write(run.plan(), target, seams.ops());
    return report(run, target.canonicalOut(), replaced);
  }

  public static BuildReport check(Path repoRoot, Set<String> labCommands) throws IOException {
    return check(repoRoot, labCommands, BuildOptions.DEFAULT);
  }

  public static BuildReport check(Path repoRoot, Set<String> labCommands, BuildOptions options) throws IOException {
    return check(repoRoot, labCommands, options, Seams.real());
  }

  /** The same pipeline as {@link #build}, which stops before the write. */
  static BuildReport check(Path repoRoot, Set<String> labCommands, BuildOptions options, Seams seams) throws IOException {
    return report(run(repoRoot.toAbsolutePath().normalize(), labCommands, options, seams), null, List.of());
  }

  /** The search index of the published pages, which is what {@code lab docs search} queries. It does not run the checks. */
  static SearchIndex index(Path repoRoot) throws IOException {
    return index(repoRoot, BuildOptions.DEFAULT);
  }

  static SearchIndex index(Path repoRoot, BuildOptions options) throws IOException {
    return SearchIndex.build(SearchDocuments.of(assemble(repoRoot.toAbsolutePath().normalize(), options).site()));
  }

  /**
   * The repository paths of the unit pages, in the order {@code lab list} prints the units (the
   * curriculum order, which is the only order the portal ever gives units). A unit that is left out is
   * not here.
   */
  public static List<String> unitPagePaths(Path repoRoot, BuildOptions options) throws IOException {
    return assemble(repoRoot.toAbsolutePath().normalize(), options).site().units().stream().map(p -> p.page().repoPath()).toList();
  }

  /** The site, its plan, and the audits' findings, without the documentation checks and without a violation stopping anything. */
  static Inspection inspect(Path repoRoot, BuildOptions options) throws IOException {
    Path root = repoRoot.toAbsolutePath().normalize();
    Seams seams = Seams.real();
    Assembled assembled = assemble(root, options);
    SiteWriter.Plan plan = plan(root, assembled, seams, new ArrayList<>());
    return new Inspection(assembled.site(), plan, audit(root, assembled, plan, seams.userHome()));
  }

  /**
   * The best {@code limit} pages for {@code query}, best first. Search reads the published pages and
   * nothing else, so a hint can never be a result, and it works when the documentation has problems.
   */
  public static List<SearchResult> search(Path repoRoot, BuildOptions options, String query, int limit) throws IOException {
    Assembled assembled = assemble(repoRoot.toAbsolutePath().normalize(), options);
    SearchIndex index = SearchIndex.build(SearchDocuments.of(assembled.site()));
    Map<String, String> pathOfUrl = new HashMap<>();
    for (SitePage page : assembled.site().pages()) {
      pathOfUrl.put(page.url(), page.page().repoPath());
    }
    List<SearchResult> results = new ArrayList<>();
    for (SearchIndex.Hit hit : index.query(query, limit)) {
      results.add(new SearchResult(hit.title(), hit.breadcrumb(), pathOfUrl.get(hit.url()), hit.score()));
    }
    return List.copyOf(results);
  }

  // ---- the pipeline

  /** Everything a check or a build knows after the stages that can fail: the violations, the warnings, and the plan if there was one to make. */
  private record Run(Assembled assembled, List<Violation> violations, List<String> warnings, SiteWriter.Plan plan) {}

  private static BuildReport report(Run run, Path out, List<String> replacementWarnings) {
    List<String> warnings = new ArrayList<>(run.warnings());
    warnings.addAll(replacementWarnings);
    return new BuildReport(run.assembled().site().pages().size(), run.assembled().site().units().size(), run.violations(), warnings, out);
  }

  private static Run run(Path root, Set<String> labCommands, BuildOptions options, Seams seams) throws IOException {
    Assembled assembled = assemble(root, options);
    List<Violation> violations = new ArrayList<>(assembled.violations());
    List<String> warnings = new ArrayList<>(assembled.warnings());
    violations.addAll(DocChecks.check(root, assembled.tracked(), assembled.selection().pages(), labCommands));

    SiteWriter.Plan plan = null;
    if (violations.isEmpty()) {
      plan = plan(root, assembled, seams, warnings);
      violations.addAll(audit(root, assembled, plan, seams.userHome()));
    }
    violations.sort(order(root));
    return new Run(assembled, List.copyOf(violations), List.copyOf(warnings), plan);
  }

  /** The search files and the whole site, in memory; a search index above the size limit adds a warning. */
  private static SiteWriter.Plan plan(Path root, Assembled assembled, Seams seams, List<String> warnings) throws IOException {
    SearchIndex index = SearchIndex.build(SearchDocuments.of(assembled.site()));
    String sizeWarning = index.sizeWarning(seams.indexWarnBytes());
    if (sizeWarning != null) {
      warnings.add(sizeWarning);
    }
    Map<String, byte[]> extras = new TreeMap<>();
    extras.put("assets/search.js", SearchIndex.clientScript());
    extras.put("assets/search-index.js", index.toScript().getBytes(StandardCharsets.UTF_8));
    return seams.afterPlan().apply(SiteWriter.plan(assembled.site(), root, extras));
  }

  private static Assembled assemble(Path root, BuildOptions options) throws IOException {
    TrackedFiles tracked = options.workingTree() ? TrackedFiles.ofWorkingTree(root) : TrackedFiles.ofGit(root);
    UnitLoader.Loaded loaded = UnitLoader.load(root.resolve("curriculum"));
    List<Violation> violations = new ArrayList<>();
    List<String> warnings = new ArrayList<>();
    if (options.workingTree()) {
      warnings.add("WORKING_TREE: this site was built from the working tree (--working-tree): every regular file under the publication roots is published, not only the files git tracks");
    }
    for (Violation problem : loaded.violations()) {
      if (tracked.contains(slashed(root, problem.file()))) {
        violations.add(problem);
      } else {
        warnings.add(slashed(root, problem.file()) + " is not tracked by git and could not be read as a unit (" + problem.message() + "), so it is ignored (git add it to publish the unit)");
      }
    }
    // every unit that loaded, tracked or not, so that a hints directory is excluded whoever declares it
    List<LoadedUnit> units = loaded.units();
    SourceSelector.Selection selection = SourceSelector.select(root, tracked, units);
    violations.addAll(selection.violations());
    warnings.addAll(selection.warnings());
    SiteRenderer.Result rendered = SiteRenderer.render(root, tracked, units, selection);
    Site site = Navigation.assemble(root, tracked, rendered, loaded);
    violations.addAll(site.violations());
    warnings.addAll(site.warnings());
    return new Assembled(root, tracked, loaded, selection, site, violations, warnings);
  }

  /** The three audits over the bytes that would be written. */
  private static List<Violation> audit(Path root, Assembled assembled, SiteWriter.Plan plan, Path userHome) throws IOException {
    List<LoadedUnit> units = assembled.loaded().units();
    List<Violation> found = new ArrayList<>(OutputAudit.audit(plan.files(), root, userHome));
    found.addAll(OutputAudit.nonPublicHosts(plan.files()));
    found.addAll(OutputAudit.provenance(plan.files().keySet(), plan.manifest(), new PublicationPolicy(root, assembled.tracked(), units)));
    SpoilerAuditSecrets.Collected secrets = SpoilerAuditSecrets.collect(root, assembled.tracked(), units);
    found.addAll(SpoilerAudit.audit(plan.files(), secrets.secrets(), secrets.publishedSourceTexts(), secrets.visiblePaths()));
    return found;
  }

  /** By file (a repository file as its repository path, an output file as its path in the site), then code, then message. */
  private static Comparator<Violation> order(Path root) {
    return Comparator.comparing((Violation v) -> slashed(root, v.file())).thenComparing(Violation::code).thenComparing(Violation::message);
  }

  private static String slashed(Path root, Path file) {
    Path shown = file.isAbsolute() && file.startsWith(root) ? root.relativize(file) : file;
    return shown.toString().replace('\\', '/');
  }
}

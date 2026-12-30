package com.interviewlab.lab.cli;

import com.interviewlab.lab.curriculum.model.Violation;
import com.interviewlab.lab.docs.BuildOptions;
import com.interviewlab.lab.docs.BuildReport;
import com.interviewlab.lab.docs.FileOps;
import com.interviewlab.lab.docs.NioFileOps;
import com.interviewlab.lab.docs.SiteBuilder;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.ParentCommand;
import picocli.CommandLine.Spec;

/**
 * {@code lab docs build | check | search} (Phase 5, Task 7): the documentation portal, an offline site
 * generated from the repository's Markdown and unit metadata. The pipeline is {@link SiteBuilder}; this
 * class is the command around it. It never runs Maven and never reads {@code .lab/progress.json}.
 *
 * <p>Exit codes: 0 success, 1 usage, 4 environment (an unsafe or busy output, a failed write, git that
 * cannot list the files) or problems in the documentation, which are reported and stop a build before
 * anything is written. At most {@value #MAX_LISTED} problems and {@value #MAX_LISTED} warnings are
 * listed; the rest are counted.
 */
@Command(
    name = "docs",
    mixinStandardHelpOptions = true,
    description = {
      "Build, check, and search the documentation portal: an offline site made from the repository's Markdown and the units' metadata.",
      "",
      "The portal publishes the files git tracks (use --working-tree to publish every file under the documentation directories instead). It never shows a hint or a reference solution, never touches your progress, and loads nothing from the network, so it opens from a file."
    },
    subcommands = {DocsCommand.Build.class, DocsCommand.Check.class, DocsCommand.Search.class})
final class DocsCommand implements Callable<Integer> {

  /** At most this many problems (and warnings) are printed; the rest are counted. */
  static final int MAX_LISTED = 10;

  private static final String WORKING_TREE = "publish every regular file under the documentation directories, not only the files git tracks (use it where git cannot list the files)";

  @ParentCommand Lab lab;
  @Spec CommandSpec spec;

  /** Every file operation of the write goes through this, so a test can make one fail. */
  private final FileOps ops;

  DocsCommand() {
    this(NioFileOps.INSTANCE);
  }

  DocsCommand(FileOps ops) {
    this.ops = ops;
  }

  /** With no subcommand it only shows how to use it. */
  @Override
  public Integer call() {
    spec.commandLine().usage(lab.env.out());
    return Lab.USAGE;
  }

  abstract static class Sub implements Callable<Integer> {
    @ParentCommand DocsCommand docs;
    @Spec CommandSpec spec;

    abstract int run() throws IOException;

    @Override
    public final Integer call() {
      try {
        return run();
      } catch (IOException e) {
        docs.lab.env.err().println("lab: " + (e.getMessage() != null ? e.getMessage() : e.toString()));
        return Lab.ENVIRONMENT;
      }
    }

    Environment env() {
      return docs.lab.env;
    }

    /** The command names the documentation may name: the commands this CLI really has. */
    Set<String> commands() {
      return new TreeSet<>(spec.root().subcommands().keySet());
    }

    /** Warnings go to the output a reader sees with the result. */
    void printWarnings(BuildReport report) {
      PrintStream out = env().out();
      List<String> warnings = report.warnings();
      for (String warning : warnings.subList(0, Math.min(MAX_LISTED, warnings.size()))) {
        out.println("warning: " + warning);
      }
      if (warnings.size() > MAX_LISTED) {
        int more = warnings.size() - MAX_LISTED;
        out.println("warning: " + more + " more warning" + (more == 1 ? "" : "s"));
      }
    }

    /** The problems, bounded, on the error stream; the caller exits 4. */
    void printProblems(BuildReport report, boolean build) {
      PrintStream err = env().err();
      List<Violation> problems = report.violations();
      err.println("lab: the documentation has " + problems.size() + (problems.size() == 1 ? " problem" : " problems") + (build ? "; nothing was written" : ""));
      for (Violation problem : problems.subList(0, Math.min(MAX_LISTED, problems.size()))) {
        err.println("  " + problem.code() + " " + shown(problem.file()) + ": " + problem.message());
      }
      if (problems.size() > MAX_LISTED) {
        err.println("  ... and " + (problems.size() - MAX_LISTED) + " more");
      }
    }

    /** A file of the repository as its path from the repository root; an output file as its path in the site. */
    private String shown(Path file) {
      Path root = env().repoRoot();
      Path relative = file.isAbsolute() && file.startsWith(root) ? root.relativize(file) : file;
      return relative.toString().replace('\\', '/');
    }

    BuildOptions options(boolean workingTree) {
      return new BuildOptions(workingTree);
    }
  }

  @Command(
      name = "build",
      mixinStandardHelpOptions = true,
      description = {
        "Build the portal. Writes nothing if any check fails.",
        "",
        "The site goes to .lab/portal in the repository, or to --out. Only .lab/portal inside the repository, or a place outside it, is accepted; the repository, its documentation, your progress, and any directory that is not empty and was not written by this command are refused. A build that fails leaves the previous portal as it was.",
        "",
        "Exit codes: 0 built, 4 problems in the documentation, an unsafe or busy output, or a failed write (nothing is lost)."
      })
  static final class Build extends Sub {
    @Option(names = "--out", paramLabel = "<dir>", description = "where to write the site (default: .lab/portal in the repository)")
    Path out;

    @Option(names = "--working-tree", description = WORKING_TREE)
    boolean workingTree;

    @Override
    int run() throws IOException {
      Path root = env().repoRoot();
      Path target = out != null ? out : root.resolve(".lab").resolve("portal");
      BuildReport report = SiteBuilder.build(root, target, commands(), options(workingTree), docs.ops);
      if (!report.violations().isEmpty()) {
        printProblems(report, true);
        printWarnings(report);
        return Lab.ENVIRONMENT;
      }
      PrintStream stdout = env().out();
      stdout.println("built the portal: " + report.pages() + " pages (" + report.units() + " of them units)");
      stdout.println("open: " + report.out().resolve("index.html").toUri());
      printWarnings(report);
      return Lab.OK;
    }
  }

  @Command(
      name = "check",
      mixinStandardHelpOptions = true,
      description = {
        "Run every check of the build and write nothing: links and anchors, paths and commands the documents name, the audits of the generated site.",
        "",
        "Exit codes: 0 no problems, 4 problems found."
      })
  static final class Check extends Sub {
    @Option(names = "--working-tree", description = WORKING_TREE)
    boolean workingTree;

    @Override
    int run() throws IOException {
      BuildReport report = SiteBuilder.check(env().repoRoot(), commands(), options(workingTree));
      if (!report.violations().isEmpty()) {
        printProblems(report, false);
        printWarnings(report);
        return Lab.ENVIRONMENT;
      }
      env().out().println("the documentation checks pass: " + report.pages() + " pages (" + report.units() + " of them units); nothing was written");
      printWarnings(report);
      return Lab.OK;
    }
  }

  @Command(
      name = "search",
      mixinStandardHelpOptions = true,
      description = {
        "Search the published pages for words. Prints up to ten results as: title  (where it sits)  path.",
        "",
        "Hints and reference solutions are not pages, so they are never searched or shown here; `lab hint` is the only way to see a hint."
      })
  static final class Search extends Sub {
    @Parameters(arity = "0..*", paramLabel = "<words>", description = "the words to look for; every word must match")
    List<String> words;

    @Option(names = "--working-tree", description = WORKING_TREE)
    boolean workingTree;

    @Override
    int run() throws IOException {
      String query = words == null ? "" : String.join(" ", words).strip();
      if (query.isEmpty()) {
        env().err().println("lab: docs search needs at least one word, for example `lab docs search sumRange`");
        return Lab.USAGE;
      }
      List<SiteBuilder.SearchResult> found = SiteBuilder.search(env().repoRoot(), options(workingTree), query, MAX_LISTED);
      PrintStream out = env().out();
      if (found.isEmpty()) {
        out.println("no results");
        return Lab.OK;
      }
      for (SiteBuilder.SearchResult result : found) {
        out.println(result.title() + (result.breadcrumb().isEmpty() ? "" : "  (" + result.breadcrumb() + ")") + "  " + result.path());
      }
      return Lab.OK;
    }
  }
}

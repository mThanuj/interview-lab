package com.interviewlab.lab.cli;

import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.model.Violation;
import com.interviewlab.lab.curriculum.validate.AssessmentTests;
import com.interviewlab.lab.curriculum.validate.CurriculumValidator;
import com.interviewlab.lab.curriculum.validate.LearnerTestOwnership;
import com.interviewlab.lab.progress.AssessmentAttempt;
import com.interviewlab.lab.progress.AssessmentRules;
import com.interviewlab.lab.progress.Attempt;
import com.interviewlab.lab.progress.EvidenceMismatchException;
import com.interviewlab.lab.progress.MasteryRules;
import com.interviewlab.lab.progress.Profile;
import com.interviewlab.lab.progress.ProgressFile;
import com.interviewlab.lab.progress.ProgressStore;
import com.interviewlab.lab.progress.ProgressStoreException;
import com.interviewlab.lab.progress.StrictModeException;
import com.interviewlab.lab.progress.UnitProgress;
import com.interviewlab.lab.progress.UnitStatus;
import com.interviewlab.lab.verify.VerdictReport;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.ParentCommand;

/**
 * The learner command line. Exit codes (ADR-0005): 0 success, 1 usage, 2 incomplete, 3 incorrect,
 * 4 environment (including an UNVERIFIED result), 5 internal.
 */
@Command(
    name = "lab",
    mixinStandardHelpOptions = true,
    version = "Interview Lab 0.1.0-SNAPSHOT",
    description = "Interview Lab: learn by implementing, verified by tests.",
    subcommands = {
      Lab.ListCmd.class,
      Lab.StatusCmd.class,
      Lab.DueCmd.class,
      Lab.DoctorCmd.class,
      Lab.StartCmd.class,
      Lab.HintCmd.class,
      Lab.SolutionCmd.class,
      Lab.TestCmd.class,
      Lab.VerifyCmd.class,
      DocsCommand.class,
      Lab.AssessCmd.class
    })
public final class Lab implements Callable<Integer> {

  static final int OK = 0;
  static final int USAGE = 1;
  static final int INCOMPLETE = 2;
  static final int INCORRECT = 3;
  static final int ENVIRONMENT = 4;
  static final int INTERNAL = 5;

  final Environment env;

  Lab(Environment env) {
    this.env = env;
  }

  public static void main(String[] args) {
    Path root = Path.of(System.getProperty("lab.repo", ".")).toAbsolutePath().normalize();
    Environment env =
        new Environment(
            root,
            root.resolve(".lab").resolve("progress.json"),
            Clock.systemUTC(),
            System.out,
            System.err,
            new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)),
            new ProcessMavenRunner(),
            () -> UUID.randomUUID().toString(),
            System.getenv());
    System.exit(execute(args, env));
  }

  /** Runs one command line against {@code env} and returns its exit code. */
  public static int execute(String[] args, Environment env) {
    CommandLine cmd = new CommandLine(new Lab(env));
    cmd.setOut(new java.io.PrintWriter(env.out(), true));
    cmd.setErr(new java.io.PrintWriter(env.err(), true));
    cmd.setExitCodeExceptionMapper(e -> INTERNAL);
    cmd.setExecutionExceptionHandler(
        (e, c, r) -> {
          env.err().println("lab: " + describe(e));
          return e instanceof IOException || e instanceof ProgressStoreException ? ENVIRONMENT : INTERNAL;
        });
    cmd.setParameterExceptionHandler(
        (e, args1) -> {
          env.err().println("lab: " + e.getMessage());
          env.err().println("Try `lab --help`.");
          return USAGE;
        });
    return cmd.execute(args);
  }

  private static String describe(Throwable e) {
    return e instanceof EvidenceMismatchException
        ? "internal error: the verification evidence does not belong to this unit and tier, and nothing was recorded: " + e.getMessage()
        : e.getMessage() != null ? e.getMessage() : e.toString();
  }

  /** The command line with no subcommand just shows help. */
  @Override
  public Integer call() {
    new CommandLine(this).usage(env.out());
    return USAGE;
  }

  // ---- shared helpers

  ProgressStore store() {
    return new ProgressStore(env.progressFile(), env.clock());
  }

  Catalog catalog() throws IOException {
    return Catalog.load(env.repoRoot());
  }

  LoadedUnit unit(Catalog catalog, String id) throws UnknownUnit {
    return catalog.find(id).orElseThrow(() -> new UnknownUnit(id));
  }

  /** A unit id that is not in the curriculum. A usage error, not a failure. */
  static final class UnknownUnit extends Exception {
    private static final long serialVersionUID = 1L;

    UnknownUnit(String id) {
      super("no unit with id " + id + " (see `lab list`)");
    }
  }

  abstract static class Sub implements Callable<Integer> {
    @ParentCommand Lab lab;

    abstract Integer run() throws Exception;

    @Override
    public final Integer call() throws Exception {
      try {
        return run();
      } catch (UnknownUnit e) {
        lab.env.err().println("lab: " + e.getMessage());
        return USAGE;
      }
    }
  }

  // ---- read-only commands

  @Command(name = "list", description = "List the units and your status in each.")
  static final class ListCmd extends Sub {
    @Override
    Integer run() throws Exception {
      Catalog catalog = lab.catalog();
      ProgressFile progress = lab.store().load();
      for (LoadedUnit u : catalog.units()) {
        UnitMetadata m = u.metadata();
        UnitStatus status = MasteryRules.status(progress.unit(m.id()));
        lab.env.out().printf("%-14s %-12s %s%n", m.id(), status, m.title());
      }
      return OK;
    }
  }

  @Command(name = "status", description = "Show your progress in one unit.")
  static final class StatusCmd extends Sub {
    @Parameters(index = "0", description = "the unit id, such as DS-ARRAY-001") String id;

    @Override
    Integer run() throws Exception {
      LoadedUnit u = lab.unit(lab.catalog(), id);
      UnitProgress p = lab.store().load().unit(id);
      var out = lab.env.out();
      out.println(id + ": " + u.metadata().title());
      out.println("status: " + MasteryRules.status(p));
      out.println("started: " + (p.startedAt() == null ? "no" : p.startedAt()));
      out.println("hints viewed: " + p.hintLevel() + " of " + UnitProgress.MAX_HINT_LEVEL);
      out.println("solution viewed: " + (p.solutionViewed() ? "yes" : "no"));
      if (MasteryRules.completedWithAssistance(p)) {
        out.println("completed with assistance");
      }
      MasteryRules.stressResult(p).ifPresent(o -> out.println("latest stress result: " + o + " (does not affect status)"));
      MasteryRules.nextRevisionDue(p).ifPresent(d -> out.println("next revision due: " + d));
      List<Attempt> attempts = p.attempts();
      out.println("attempts: " + attempts.size());
      for (Attempt a : attempts.subList(Math.max(0, attempts.size() - 5), attempts.size())) {
        out.printf(
            "  %s %-6s %-10s passed=%d incomplete=%d incorrect=%d skipped=%d%s%n",
            a.at(), a.profile(), a.outcome(), a.passed(), a.incomplete(), a.incorrect(), a.skipped(), a.assisted() ? " (assisted)" : "");
      }
      printAssessment(out, id, p);
      return OK;
    }
  }

  /** Assessment attempts are reported apart from learning, and assisted apart from unassisted. */
  static void printAssessment(java.io.PrintStream out, String id, UnitProgress p) {
    if (AssessmentRules.strictMode(p)) {
      out.println(
          "assessment: strict mode is ON since " + p.strictSince() + " (`lab hint` and `lab solution` refuse; leave with `lab assess " + id + " --end`)");
    }
    List<AssessmentAttempt> assessments = p.assessments();
    if (assessments.isEmpty()) {
      return;
    }
    out.println(
        "assessment attempts: " + assessments.size() + " (unassisted " + AssessmentRules.attempts(p, false).size() + ", assisted "
            + AssessmentRules.attempts(p, true).size() + ")");
    AssessmentRules.unaidedResult(p)
        .ifPresent(o -> out.println("unaided assessment result: " + o + (AssessmentRules.unaidedMastery(p) ? " (unaided mastery)" : "")));
    AssessmentRules.assistedResult(p)
        .ifPresent(o -> out.println("assisted assessment result: " + o + " (never counts as unaided mastery)"));
    for (AssessmentAttempt a : assessments.subList(Math.max(0, assessments.size() - 5), assessments.size())) {
      out.printf(
          "  %s ASSESS %-10s passed=%d incomplete=%d incorrect=%d skipped=%d%s%n",
          a.at(), a.outcome(), a.passed(), a.incomplete(), a.incorrect(), a.skipped(), a.assisted() ? " (assisted)" : "");
    }
  }

  @Command(name = "due", description = "List completed units that are due for revision.")
  static final class DueCmd extends Sub {
    @Override
    Integer run() throws Exception {
      Catalog catalog = lab.catalog();
      ProgressFile progress = lab.store().load();
      Instant now = lab.env.clock().instant();
      int due = 0;
      for (LoadedUnit u : catalog.units()) {
        UnitProgress p = progress.unit(u.metadata().id());
        if (MasteryRules.revisionDue(p, now)) {
          due++;
          lab.env.out().printf("%-14s due since %s  %s%n", u.metadata().id(), MasteryRules.nextRevisionDue(p).orElseThrow(), u.metadata().title());
        }
      }
      if (due == 0) {
        lab.env.out().println("nothing is due for revision");
      }
      return OK;
    }
  }

  @Command(name = "doctor", description = "Check the environment, the curriculum, and your progress file.")
  static final class DoctorCmd extends Sub {
    @Override
    Integer run() throws Exception {
      var out = lab.env.out();
      boolean ok = true;
      int java = Runtime.version().feature();
      boolean javaOk = java >= 25;
      out.println((javaOk ? "ok   " : "FAIL ") + "Java " + java + (javaOk ? "" : " (25 or newer is required)"));
      ok &= javaOk;
      boolean wrapper = Files.isRegularFile(lab.env.repoRoot().resolve("mvnw"));
      out.println((wrapper ? "ok   " : "FAIL ") + "Maven Wrapper at " + lab.env.repoRoot().resolve("mvnw"));
      ok &= wrapper;
      List<Violation> violations = CurriculumValidator.validate(lab.env.repoRoot());
      out.println((violations.isEmpty() ? "ok   " : "FAIL ") + "curriculum: " + violations.size() + " violation(s)");
      violations.stream().limit(10).forEach(v -> out.println("       " + v.code() + " " + v.file() + ": " + v.message()));
      ok &= violations.isEmpty();
      for (LearnerTestOwnership.Unowned stray :
          LearnerTestOwnership.unowned(lab.catalog().units().stream().map(u -> u.metadata()).toList(), lab.env.repoRoot())) {
        out.println("warn " + stray.message());
      }
      for (AssessmentTests.Unowned stray :
          AssessmentTests.unowned(lab.catalog().units().stream().map(u -> u.metadata()).toList(), lab.env.repoRoot())) {
        out.println("warn " + stray.message());
      }
      try {
        ProgressFile p = lab.store().load();
        out.println("ok   progress file readable (" + p.units().size() + " unit(s) with progress)");
      } catch (ProgressStoreException e) {
        out.println("FAIL progress file: " + e.getMessage());
        ok = false;
      }
      return ok ? OK : ENVIRONMENT;
    }
  }

  // ---- actions

  @Command(name = "start", description = "Start a unit: shows where to read and what to implement.")
  static final class StartCmd extends Sub {
    @Parameters(index = "0", description = "the unit id") String id;

    @Override
    Integer run() throws Exception {
      Catalog catalog = lab.catalog();
      LoadedUnit u = lab.unit(catalog, id);
      Instant now = lab.env.clock().instant();
      lab.store().update(p -> p.withStarted(id, now));
      var out = lab.env.out();
      out.println("started " + id + ": " + u.metadata().title());
      out.println("read:      " + lab.env.repoRoot().relativize(u.unitDir().resolve(u.metadata().docs())));
      out.println("implement: " + lab.env.repoRoot().relativize(catalog.starterDir(u.metadata())));
      out.println("check:     lab test " + id + "     (quick feedback)");
      out.println("complete:  lab verify " + id + "   (the full check that decides completion)");
      return OK;
    }
  }

  @Command(
      name = "hint",
      mixinStandardHelpOptions = true,
      description = {
        "Show a hint. Hints are progressive: level 1 first. Refused during an assessment.",
        "",
        "While a unit's assessment is open (`lab assess <unit-id>`, strict mode) no hint is shown and nothing is recorded; leave strict mode with `lab assess <unit-id> --end`. A hint viewed at any time makes every later attempt at the unit's assessment assisted."
      })
  static final class HintCmd extends Sub {
    @Parameters(index = "0", description = "the unit id") String id;

    @Parameters(index = "1", arity = "0..1", description = "hint level 1-5; default is the next one") Integer level;

    @Override
    Integer run() throws Exception {
      LoadedUnit u = lab.unit(lab.catalog(), id);
      UnitProgress current = lab.store().load().unit(id);
      if (AssessmentRules.strictMode(current)) {
        return refuseInStrictMode(lab, id, current.strictSince());
      }
      int viewed = current.hintLevel();
      int wanted = level == null ? viewed + 1 : level;
      if (wanted < 1 || wanted > UnitProgress.MAX_HINT_LEVEL) {
        lab.env.err().println(
            wanted > UnitProgress.MAX_HINT_LEVEL && level == null
                ? "lab: you have viewed every hint for " + id
                : "lab: hint level must be between 1 and " + UnitProgress.MAX_HINT_LEVEL);
        return USAGE;
      }
      if (wanted > viewed + 1) {
        lab.env.err().println("lab: hints are progressive; view hint " + (viewed + 1) + " first");
        return USAGE;
      }
      Path file = u.unitDir().resolve(u.metadata().hints()).resolve(wanted + ".md");
      String text = Files.readString(file);
      // The hint is shown only after the view is recorded, and recording is refused in strict mode.
      if (!recordView(lab, id, p -> p.withHint(id, wanted))) {
        return USAGE;
      }
      lab.env.out().println("Hint " + wanted + " of " + UnitProgress.MAX_HINT_LEVEL + " (attempts from now on are marked assisted)");
      lab.env.out().println();
      lab.env.out().print(text);
      return OK;
    }
  }

  @Command(
      name = "solution",
      mixinStandardHelpOptions = true,
      description = {
        "Reveal where the reference solution is. Marks the unit assisted. Refused during an assessment.",
        "",
        "While a unit's assessment is open (`lab assess <unit-id>`, strict mode) the solution is not revealed and nothing is recorded; leave strict mode with `lab assess <unit-id> --end`. Viewing the solution at any time makes every later attempt at the unit's assessment assisted."
      })
  static final class SolutionCmd extends Sub {
    @Parameters(index = "0", description = "the unit id") String id;

    @Option(names = "--yes", description = "confirm without asking") boolean yes;

    @Override
    Integer run() throws Exception {
      Catalog catalog = lab.catalog();
      LoadedUnit u = lab.unit(catalog, id);
      if (u.metadata().reference() == null) {
        lab.env.err().println("lab: " + id + " has no reference solution");
        return USAGE;
      }
      UnitProgress current = lab.store().load().unit(id);
      if (AssessmentRules.strictMode(current)) {
        return refuseInStrictMode(lab, id, current.strictSince());
      }
      if (!yes) {
        lab.env.out().print("Viewing the solution marks every later attempt at " + id + " as assisted. Type 'yes' to continue: ");
        lab.env.out().flush();
        String answer = lab.env.in().readLine();
        if (answer == null || !answer.trim().equalsIgnoreCase("yes")) {
          lab.env.out().println("not revealed");
          return USAGE;
        }
      }
      // The location is shown only after the view is recorded, and recording is refused in strict mode.
      if (!recordView(lab, id, p -> p.withSolutionViewed(id))) {
        return USAGE;
      }
      lab.env.out().println("reference solution: " + lab.env.repoRoot().relativize(catalog.overlayDir(u.metadata())));
      return OK;
    }
  }

  @Command(name = "test", description = "Quick check of your solution. Passing it does not complete the unit.")
  static final class TestCmd extends Sub {
    @Parameters(index = "0", description = "the unit id") String id;

    @Override
    Integer run() throws Exception {
      return verifyAndReport(lab, id, Profile.QUICK);
    }
  }

  @Command(name = "verify", description = "The full check that decides whether the unit is complete.")
  static final class VerifyCmd extends Sub {
    @Parameters(index = "0", description = "the unit id") String id;

    @Option(names = "--stress", description = "run the large-input tier instead; it never changes completion") boolean stress;

    @Override
    Integer run() throws Exception {
      return verifyAndReport(lab, id, stress ? Profile.STRESS : Profile.FULL);
    }
  }

  /**
   * Records a hint or solution view in one atomic update. Returns false, after printing the refusal,
   * when the unit's assessment is open: the view was not recorded, so the caller must show nothing.
   * The earlier check of the loaded progress only spares the learner a prompt; this is the guard,
   * because the assessment may be opened between the check and the write.
   */
  static boolean recordView(Lab lab, String id, java.util.function.UnaryOperator<ProgressFile> view) {
    try {
      lab.store().update(view);
      return true;
    } catch (StrictModeException e) {
      refuseInStrictMode(lab, id, e.since());
      return false;
    }
  }

  /** The refusal of `lab hint` and `lab solution` while the unit's assessment is open. Nothing is shown or recorded. */
  static int refuseInStrictMode(Lab lab, String id, String since) {
    var err = lab.env.err();
    err.println("lab: the assessment of " + id + " is open (strict mode since " + since + "), so hints and the solution are not available.");
    err.println("     Leave strict mode with `lab assess " + id + " --end`. Hints or the solution viewed after that make every later");
    err.println("     attempt assisted, and an assisted attempt never counts as unaided mastery.");
    return USAGE;
  }

  @Command(
      name = "assess",
      mixinStandardHelpOptions = true,
      description = {
        "Sit a unit's assessment: its independent tests, run unaided, in strict mode.",
        "",
        "Runs the unit's assessment tests (the `assessment` Maven profile, apart from the learning tiers) against your code and records the result separately from learning completion. Running it puts the unit in strict mode: `lab hint` and `lab solution` refuse and this command never shows a hint or a solution. An attempt is recorded as assisted if a hint or the solution was ever viewed for the unit, and an assisted attempt never counts as unaided mastery. Learning verification (`lab verify`) is unaffected and still works.",
        "",
        "Leave strict mode with `lab assess <unit-id> --end`; nothing is run then.",
        "",
        "Exit codes: 0 complete, 1 usage (including a unit with no automated assessment), 2 incomplete, 3 incorrect, 4 the run could not be trusted or the environment failed (nothing is recorded), 5 internal."
      })
  static final class AssessCmd extends Sub {
    @Parameters(index = "0", description = "the unit id") String id;

    @Option(names = "--end", description = "leave strict mode (hints and the solution work again); runs nothing") boolean end;

    @Override
    Integer run() throws Exception {
      Catalog catalog = lab.catalog();
      LoadedUnit u = lab.unit(catalog, id);
      return end ? endAssessment() : sitAssessment(catalog, u);
    }

    private Integer endAssessment() {
      var out = lab.env.out();
      if (!AssessmentRules.strictMode(lab.store().load().unit(id))) {
        out.println("the assessment of " + id + " is not open; nothing changed");
        return OK;
      }
      lab.store().update(p -> p.withAssessmentClosed(id));
      out.println("left strict mode for " + id + ": `lab hint` and `lab solution` work again");
      out.println("hints or the solution viewed from now on make every later assessment attempt assisted, which never counts as unaided mastery");
      return OK;
    }

    private Integer sitAssessment(Catalog catalog, LoadedUnit u) throws Exception {
      var out = lab.env.out();
      if (u.metadata().starter() == null) {
        lab.env.err().println("lab: " + id + " has no starter code, so it has no automated assessment");
        return USAGE;
      }
      AssessmentTests.Owned owned = AssessmentTests.forUnit(u.metadata(), lab.env.repoRoot());
      if (!owned.problems().isEmpty()) {
        throw new IOException("assessment tests of " + id + " cannot be trusted: " + String.join("; ", owned.problems()));
      }
      if (!owned.hasTests()) {
        lab.env.err().println(
            "lab: " + id + " has no automated assessment; its assessment is written, see "
                + lab.env.repoRoot().relativize(u.unitDir().resolve(u.metadata().assessment())));
        return USAGE;
      }
      Instant now = lab.env.clock().instant();
      // Strict mode first: from here on no hint or solution can be recorded as viewed, so none can be shown.
      lab.store().update(p -> p.withAssessmentOpened(id, now));
      out.println("assessing " + id + " (assessment, unaided: hints and the solution are unavailable until `lab assess " + id + " --end`)");
      out.println("this runs Maven and can take a minute");
      VerificationService.Result result = new AssessmentService(lab.env, catalog, lab.store()).assess(u, owned);
      VerdictReport r = result.report();
      out.println(r.verdict() + " passed=" + r.passed() + " incomplete=" + r.incomplete() + " incorrect=" + r.incorrect() + " skipped=" + r.skipped());
      r.caveats().forEach(c -> out.println("note: " + c));
      if (result.recorded()) {
        boolean assisted = lab.store().load().unit(id).assessments().getLast().assisted();
        out.println(
            "recorded as " + (assisted ? "an assisted" : "an unassisted") + " assessment attempt in "
                + lab.env.repoRoot().relativize(lab.env.progressFile()));
        if (assisted) {
          out.println("a hint or the solution was viewed for this unit, so this attempt does not count as unaided mastery");
        }
      }
      Diagnostics.print(out, lab.env.repoRoot(), id, r, result.log(), result.reportsDir(), result.recorded(), result.timeouts(), true);
      out.println("strict mode stays on for " + id + " until you run `lab assess " + id + " --end`");
      return switch (r.verdict()) {
        case COMPLETE -> OK;
        case INCOMPLETE -> INCOMPLETE;
        case INCORRECT -> INCORRECT;
        case UNVERIFIED -> ENVIRONMENT;
      };
    }
  }

  static int verifyAndReport(Lab lab, String id, Profile profile) throws Exception {
    Catalog catalog = lab.catalog();
    LoadedUnit u = lab.unit(catalog, id);
    var out = lab.env.out();
    out.println("verifying " + id + " (" + profile.mode() + ")... this runs Maven and can take a minute");
    VerificationService.Result result = new VerificationService(lab.env, catalog, lab.store()).verify(u, profile);
    VerdictReport r = result.report();
    out.println(r.verdict() + " passed=" + r.passed() + " incomplete=" + r.incomplete() + " incorrect=" + r.incorrect() + " skipped=" + r.skipped());
    r.caveats().forEach(c -> out.println("note: " + c));
    if (result.recorded()) {
      out.println("recorded in " + lab.env.repoRoot().relativize(lab.env.progressFile()));
    }
    Diagnostics.print(out, lab.env.repoRoot(), id, r, result.log(), result.reportsDir(), result.recorded(), result.timeouts());
    if (profile == Profile.QUICK && r.verdict() == com.interviewlab.lab.verify.Verdict.COMPLETE) {
      out.println("the quick check passed, but it does not complete the unit; run `lab verify " + id + "` for that");
    }
    return switch (r.verdict()) {
      case COMPLETE -> OK;
      case INCOMPLETE -> INCOMPLETE;
      case INCORRECT -> INCORRECT;
      case UNVERIFIED -> ENVIRONMENT;
    };
  }
}

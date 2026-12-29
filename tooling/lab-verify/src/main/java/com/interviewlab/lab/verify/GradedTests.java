package com.interviewlab.lab.verify;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Grades a learner's own test suite against hidden defective implementations (ADR-0014, the testing
 * domain). The suite is run against the correct implementation, which it must pass, and against each
 * defective variant, which it must fail: a variant that every learner test passes is a defect the
 * suite {@linkplain Outcome#MISSED missed}.
 *
 * <p>Two honesty rules. A suite that fails the correct implementation is {@linkplain
 * Result#WRONG_TESTS wrong}, and is never graded against the defects: failing everything would
 * "catch" every defect and prove nothing. And the report holds only the defect's id and its
 * description in words ({@link Defect#breaks()}): never the variant's code, nor any text from the
 * runs against the variants, so grading cannot be used to read the hidden implementations.
 *
 * <p>Each run is a {@link VerdictReport} classified by {@link SurefireVerdicts} against the plan of
 * the learner's own test methods, so a run that did not execute every learner test, or whose
 * reports cannot be trusted, is {@code UNVERIFIED} and never counts as a catch or a miss.
 */
public final class GradedTests {

  private GradedTests() {}

  private static final Pattern ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}");
  /** Characters that mark code, not words. */
  private static final Pattern CODE = Pattern.compile("[;{}`\\n\\r]");

  public static final int MAX_BREAKS_CHARS = 200;

  /**
   * One hidden defective variant.
   *
   * @param id the defect's identifier, shown to the learner
   * @param breaks what the defect breaks, in words, shown to the learner who missed it: one line of
   *     at most {@value #MAX_BREAKS_CHARS} characters, with no code characters
   */
  public record Defect(String id, String breaks) {
    public Defect {
      if (id == null || !ID.matcher(id).matches()) {
        throw new IllegalArgumentException("a defect id is 1 to 64 letters, digits, '.', '_' or '-', starting with a letter or digit");
      }
      if (breaks == null || breaks.isBlank() || breaks.length() > MAX_BREAKS_CHARS || CODE.matcher(breaks).find()) {
        throw new IllegalArgumentException(
            "defect " + id + ": what it breaks must be written in words: one line of at most " + MAX_BREAKS_CHARS
                + " characters, with no ';', braces, backticks or line breaks");
      }
      breaks = breaks.strip();
    }
  }

  /** What one defect did to the learner's suite. */
  public enum Outcome {
    /** At least one learner test failed against the variant (and none failed against the correct code). */
    CAUGHT,
    /** Every learner test passed against the variant: the suite cannot tell it from the correct code. */
    MISSED,
    /** The run against the variant cannot establish either: never counted as a catch. */
    UNVERIFIED
  }

  /** The verdict on the suite as a whole. */
  public enum Result {
    /** The suite passes the correct implementation and fails every defective variant. */
    PASSED,
    /** The suite passes the correct implementation but misses at least one defect. */
    MISSED_DEFECTS,
    /** The suite fails the correct implementation: its tests are wrong, whatever they catch. */
    WRONG_TESTS,
    /** The suite could not be graded, or not fully. */
    UNVERIFIED
  }

  public record DefectResult(Defect defect, Outcome outcome, String note) {}

  /**
   * @param failingOnCorrect for {@link Result#WRONG_TESTS}, the learner tests that fail the correct
   *     implementation, as {@code Class#test}
   */
  public record Report(Result result, List<DefectResult> defects, List<String> failingOnCorrect, List<String> problems) {

    public Report {
      defects = List.copyOf(defects);
      failingOnCorrect = List.copyOf(failingOnCorrect);
      problems = List.copyOf(problems);
    }

    /** The exit codes of ADR-0005: 0 passed, 2 more to do (defects missed), 3 wrong, 4 unverified. */
    public int exitCode() {
      return switch (result) {
        case PASSED -> 0;
        case MISSED_DEFECTS -> 2;
        case WRONG_TESTS -> 3;
        case UNVERIFIED -> 4;
      };
    }

    /** The text for the learner: a first line {@code GRADED <RESULT>}, then one line per defect or problem. */
    public String render() {
      StringBuilder out = new StringBuilder();
      long missed = defects.stream().filter(d -> d.outcome() == Outcome.MISSED).count();
      switch (result) {
        case PASSED -> out.append("GRADED PASSED: your tests pass the correct implementation and caught all ").append(defects.size()).append(" defects.\n");
        case MISSED_DEFECTS ->
            out.append("GRADED MISSED: your tests pass the correct implementation but missed ").append(missed).append(" of ").append(defects.size())
                .append(" defects.\n");
        case WRONG_TESTS ->
            out.append("GRADED WRONG: your tests fail the correct implementation, so they are wrong, not strong, and cannot be graded against the defects.\n");
        case UNVERIFIED -> out.append("GRADED UNVERIFIED: your tests could not be graded.\n");
      }
      for (String test : failingOnCorrect) {
        out.append("  fails the correct implementation: ").append(test).append('\n');
      }
      for (DefectResult d : defects) {
        switch (d.outcome()) {
          case CAUGHT -> out.append("  caught ").append(d.defect().id()).append('\n');
          case MISSED -> out.append("  missed ").append(d.defect().id()).append(": ").append(d.defect().breaks()).append('\n');
          case UNVERIFIED -> out.append("  could not check ").append(d.defect().id()).append(": ").append(d.note()).append('\n');
        }
      }
      for (String problem : problems) {
        out.append("  problem: ").append(problem).append('\n');
      }
      return out.toString();
    }
  }

  /**
   * Grades one suite.
   *
   * @param correct the learner suite's verdict against the correct implementation
   * @param defects the hidden variants, in the order to report them
   * @param variants the learner suite's verdict against each variant, by defect id; a variant with no
   *     entry is inconclusive, and an entry for an unlisted defect is ignored
   */
  public static Report grade(VerdictReport correct, List<Defect> defects, Map<String, VerdictReport> variants) {
    List<String> problems = new ArrayList<>();
    if (defects.isEmpty()) {
      problems.add("there are no defects to grade against");
      return new Report(Result.UNVERIFIED, List.of(), List.of(), problems);
    }
    switch (correct.verdict()) {
      case INCORRECT -> {
        List<String> failing =
            correct.findings().stream().filter(f -> f.kind() == TestFinding.Kind.INCORRECT).map(TestFinding::id).toList();
        return new Report(Result.WRONG_TESTS, List.of(), failing, List.of());
      }
      case UNVERIFIED -> {
        problems.add("your tests could not be run against the correct implementation");
        problems.addAll(correct.problems());
        return new Report(Result.UNVERIFIED, List.of(), List.of(), problems);
      }
      case INCOMPLETE -> {
        problems.add(correct.skipped() + " of your tests were skipped (or are not implemented), so the suite was not fully run and is not graded");
        return new Report(Result.UNVERIFIED, List.of(), List.of(), problems);
      }
      case COMPLETE -> {}
    }
    List<DefectResult> results = new ArrayList<>();
    for (Defect defect : defects) {
      results.add(resultFor(defect, variants.get(defect.id())));
    }
    boolean anyMissed = results.stream().anyMatch(r -> r.outcome() == Outcome.MISSED);
    boolean anyUnverified = results.stream().anyMatch(r -> r.outcome() == Outcome.UNVERIFIED);
    Result result = anyMissed ? Result.MISSED_DEFECTS : anyUnverified ? Result.UNVERIFIED : Result.PASSED;
    return new Report(result, results, List.of(), List.of());
  }

  private static DefectResult resultFor(Defect defect, VerdictReport variant) {
    if (variant == null) {
      return new DefectResult(defect, Outcome.UNVERIFIED, "no run against this variant");
    }
    return switch (variant.verdict()) {
      case INCORRECT -> new DefectResult(defect, Outcome.CAUGHT, "");
      case COMPLETE -> new DefectResult(defect, Outcome.MISSED, "");
      case INCOMPLETE -> new DefectResult(defect, Outcome.UNVERIFIED, "the run against this variant ended with skipped or unimplemented tests");
      case UNVERIFIED ->
          new DefectResult(defect, Outcome.UNVERIFIED, variant.problems().isEmpty() ? "the run could not be trusted" : variant.problems().get(0));
    };
  }
}

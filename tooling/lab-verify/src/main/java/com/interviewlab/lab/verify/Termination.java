package com.interviewlab.lab.verify;

/**
 * How the build that produced the reports ended (Independent Review 005, F-020). A run that was
 * stopped, because it exceeded its time budget or because the learner cancelled it, is an
 * infrastructure fact: whatever reports it left behind are real evidence, but the run cannot
 * establish completion, and it is never proof that the code is incorrect. Such a verdict is
 * {@link Verdict#UNVERIFIED}.
 *
 * @param kind how the run ended
 * @param detail a short explanation for the learner (bounded), empty for a normal end
 */
public record Termination(Kind kind, String detail) {

  public enum Kind {
    /** The build ended by itself, successfully or not. */
    NORMAL,
    /** The build was stopped because it exceeded its time budget. */
    TIMED_OUT,
    /** The build was stopped because the learner cancelled it. */
    CANCELLED
  }

  public static final int MAX_DETAIL_CHARS = 300;

  public static final Termination NORMAL = new Termination(Kind.NORMAL, "");

  public Termination {
    if (kind == null) {
      throw new IllegalArgumentException("a termination needs a kind");
    }
    detail = bound(detail);
  }

  public static Termination timedOut(String detail) {
    return new Termination(Kind.TIMED_OUT, detail);
  }

  public static Termination cancelled(String detail) {
    return new Termination(Kind.CANCELLED, detail);
  }

  public boolean normal() {
    return kind == Kind.NORMAL;
  }

  private static String bound(String text) {
    if (text == null) {
      return "";
    }
    String single = text.strip().replaceAll("\\s+", " ");
    return single.length() > MAX_DETAIL_CHARS ? single.substring(0, MAX_DETAIL_CHARS) + " [cut]" : single;
  }
}

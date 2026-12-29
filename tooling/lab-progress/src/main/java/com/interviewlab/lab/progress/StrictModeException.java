package com.interviewlab.lab.progress;

/**
 * Raised when a hint or the solution is asked for while the unit's assessment is open (strict
 * assessment mode). The refusal sits in {@link ProgressFile}, the one place a view is recorded, so
 * a command that shows a hint or a solution only after recording the view cannot show one while the
 * assessment is open.
 */
public final class StrictModeException extends IllegalStateException {

  private static final long serialVersionUID = 1L;

  private final String unit;
  private final String since;

  public StrictModeException(String unit, String since) {
    super("the assessment of " + unit + " is open (strict mode since " + since + "), so hints and the solution are not available");
    this.unit = unit;
    this.since = since;
  }

  /** When the assessment was opened (an ISO-8601 instant). */
  public String since() {
    return since;
  }

  /** The unit whose assessment is open. */
  public String unit() {
    return unit;
  }
}

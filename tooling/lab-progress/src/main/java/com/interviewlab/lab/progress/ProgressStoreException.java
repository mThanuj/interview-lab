package com.interviewlab.lab.progress;

/** Raised when progress cannot be read or written safely. Progress is never silently discarded. */
public final class ProgressStoreException extends RuntimeException {

  /** Why the store refused. */
  public enum Kind {
    /** The file exists but is not valid progress. It is left in place; writes are refused. */
    CORRUPT,
    /** The file was written by a newer version of this tool. It is left untouched. */
    NEWER_SCHEMA,
    /** A filesystem operation failed. */
    IO
  }

  private final Kind kind;

  public ProgressStoreException(Kind kind, String message, Throwable cause) {
    super(message, cause);
    this.kind = kind;
  }

  public ProgressStoreException(Kind kind, String message) {
    this(kind, message, null);
  }

  public Kind kind() {
    return kind;
  }
}

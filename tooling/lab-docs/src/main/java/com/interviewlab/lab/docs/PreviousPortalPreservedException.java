package com.interviewlab.lab.docs;

import java.io.IOException;
import java.nio.file.Path;

/**
 * The new portal could not be put in place and the previous one could not be moved back. Nothing was
 * deleted: the previous portal is complete at {@link #preservedAt()}.
 */
final class PreviousPortalPreservedException extends IOException {

  private final Path preservedAt;

  PreviousPortalPreservedException(Path preservedAt, Throwable cause) {
    super("the new portal could not be put in place, and the previous portal could not be moved back; it is preserved, complete, at " + preservedAt + " (" + cause.getMessage() + ")", cause);
    this.preservedAt = preservedAt;
  }

  Path preservedAt() {
    return preservedAt;
  }
}

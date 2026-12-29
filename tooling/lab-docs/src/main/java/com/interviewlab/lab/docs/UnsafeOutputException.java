package com.interviewlab.lab.docs;

import java.io.IOException;

/** The requested output directory is one the portal must not write to. Nothing was touched. */
final class UnsafeOutputException extends IOException {
  UnsafeOutputException(String message) {
    super(message);
  }
}

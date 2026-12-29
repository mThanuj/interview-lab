package com.interviewlab.lab.docs;

import java.io.IOException;

/** Another build of the same output is running. Nothing was touched. */
final class OutputBusyException extends IOException {
  OutputBusyException(String message) {
    super(message);
  }
}

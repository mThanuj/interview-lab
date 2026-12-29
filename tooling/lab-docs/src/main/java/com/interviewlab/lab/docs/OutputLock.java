package com.interviewlab.lab.docs;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * An exclusive, non-blocking claim on one output, held for the whole of a build (Independent Review
 * 007, F-022). It is an operating-system file lock on {@code .<name>.lock} beside the output, so it
 * works between processes, is released by the system if the process is killed, and is keyed by the
 * canonical parent and the folded-case name, so neither a symbolic-link alias of the directory nor a
 * respelling of the output's name claims a different lock.
 *
 * <p>The lock file is never deleted. Deleting it while another build is waiting on, or about to open,
 * the same name would let two builds hold "the" lock on two different files.
 */
final class OutputLock implements AutoCloseable {

  private final FileChannel channel;
  private final FileLock lock;

  private OutputLock(FileChannel channel, FileLock lock) {
    this.channel = channel;
    this.lock = lock;
  }

  /** Claims the output, or throws {@link OutputBusyException} at once if another build holds it. */
  static OutputLock acquire(OutputDirectory.Target target) throws IOException {
    // Lower-cased, so that "site" and "SITE" (one directory on a case-insensitive file system) share a
    // lock; on a case-sensitive one that only makes two different outputs take turns.
    Path file = target.parent().resolve("." + target.name().toLowerCase(java.util.Locale.ROOT) + ".lock");
    FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
    try {
      FileLock lock = channel.tryLock();
      if (lock != null) {
        return new OutputLock(channel, lock);
      }
    } catch (OverlappingFileLockException sameProcess) {
      // another thread of this process holds it: the same answer as another process holding it
    } catch (IOException | RuntimeException e) {
      channel.close();
      throw e;
    }
    channel.close();
    throw new OutputBusyException("another build is already writing " + target.canonicalOut() + " (lock " + file + "); wait for it to finish, or build to a different output");
  }

  @Override
  public void close() throws IOException {
    try {
      lock.release();
    } finally {
      channel.close();
    }
  }
}

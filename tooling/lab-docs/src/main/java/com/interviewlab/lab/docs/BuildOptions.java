package com.interviewlab.lab.docs;

/**
 * What a build may be told.
 *
 * @param workingTree publish every regular file under the publication roots instead of only the files git
 *     tracks (D-068); it is an explicit opt-in, and the report says so
 */
public record BuildOptions(boolean workingTree) {

  /** Tracked files only. */
  public static final BuildOptions DEFAULT = new BuildOptions(false);
}

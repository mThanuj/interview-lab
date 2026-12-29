package com.interviewlab.lab.progress;

import java.util.regex.Pattern;

/**
 * The shape of a unit identifier, such as {@code DS-ARRAY-001}. This is the same pattern the
 * curriculum validator enforces on {@code unit.yaml}; {@code UnitIdsTest} checks every real unit in
 * the repository against it so the two cannot drift apart.
 */
public final class UnitIds {

  static final Pattern PATTERN =
      Pattern.compile("(DS|AL|JF|JI|TS|CC|LLD|DB|NET|HLD|DIST|BE|DEV|PS)-[A-Z0-9]+(?:-[A-Z0-9]+)*-\\d{3}");

  private UnitIds() {}

  public static boolean isValid(String id) {
    return id != null && PATTERN.matcher(id).matches();
  }

  /** Returns {@code id}, or throws if it is not a valid unit identifier. */
  public static String require(String id) {
    if (!isValid(id)) {
      throw new IllegalArgumentException("not a valid unit identifier: '" + id + "'");
    }
    return id;
  }
}

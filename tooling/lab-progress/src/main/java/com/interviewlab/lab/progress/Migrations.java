package com.interviewlab.lab.progress;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * Upgrades an older progress document, one schema version at a time. {@code steps.get(n)} turns a
 * version n document into version n+1, including setting its {@code schemaVersion}.
 */
final class Migrations {

  private final int current;
  private final Map<Integer, UnaryOperator<ObjectNode>> steps;

  Migrations(int current, Map<Integer, UnaryOperator<ObjectNode>> steps) {
    this.current = current;
    this.steps = Map.copyOf(steps);
    for (int from = 1; from < current; from++) {
      if (!this.steps.containsKey(from)) {
        throw new IllegalArgumentException("no migration from schema version " + from);
      }
    }
  }

  /** The migrations shipped with this build. Version 1 is the first schema, so there are none. */
  static Migrations shipped() {
    return new Migrations(ProgressFile.CURRENT_SCHEMA, Map.of());
  }

  int current() {
    return current;
  }

  ObjectNode upgrade(ObjectNode document, int from) {
    ObjectNode result = document;
    for (int version = from; version < current; version++) {
      result = steps.get(version).apply(result);
      if (result.path("schemaVersion").asInt(-1) != version + 1) {
        throw new IllegalStateException("migration from " + version + " did not set schemaVersion");
      }
    }
    return result;
  }
}

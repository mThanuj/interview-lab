package com.interviewlab.lab.progress;

import com.fasterxml.jackson.databind.JsonNode;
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

  /**
   * The migrations shipped with this build.
   *
   * <p>Version 1 to 2 adds the explicit {@code skipped} count to every attempt. Version 1 never
   * stored skipped tests (a skipped required test was folded into nothing), so the only value a
   * migration can honestly give an old attempt is 0. This is the one documented place a missing
   * field receives a default; every other missing field is an error. A version 1 attempt whose
   * counts contradict its outcome still fails validation after migration and is treated as corrupt.
   */
  static Migrations shipped() {
    return new Migrations(ProgressFile.CURRENT_SCHEMA, Map.of(1, Migrations::oneToTwo, 2, Migrations::twoToThree));
  }

  /**
   * Version 2 to 3 adds the separately recorded {@code assessments} and the {@code strictSince}
   * marker to every unit (G3). A version 2 learner could not have taken an assessment, so empty and
   * null are the only honest values, and this is the second documented place a missing field
   * receives a default. A version 2 unit that already has either field is not a version 2 unit: it
   * is refused (and so left in place as corrupt), never repaired.
   */
  private static ObjectNode twoToThree(ObjectNode document) {
    JsonNode units = document.path("units");
    if (units.isObject()) {
      for (JsonNode unit : units) {
        if (unit instanceof ObjectNode object) {
          if (object.has("assessments") || object.has("strictSince")) {
            throw new IllegalArgumentException("a version 2 unit must not have assessments or strictSince");
          }
          object.putArray("assessments");
          object.putNull("strictSince");
        }
      }
    }
    document.put("schemaVersion", 3);
    return document;
  }

  private static ObjectNode oneToTwo(ObjectNode document) {
    JsonNode units = document.path("units");
    if (units.isObject()) {
      for (JsonNode unit : units) {
        JsonNode attempts = unit.path("attempts");
        if (attempts.isArray()) {
          for (JsonNode attempt : attempts) {
            if (attempt instanceof ObjectNode object) {
              if (object.has("skipped")) {
                throw new IllegalArgumentException("a version 1 attempt must not have a skipped count");
              }
              object.put("skipped", 0);
            }
          }
        }
      }
    }
    document.put("schemaVersion", 2);
    return document;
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

package com.interviewlab.lab.curriculum.validate;

import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.model.Violation;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Runs every curriculum check and returns the violations found. An empty list means valid. */
public final class CurriculumValidator {

  static final Pattern ID =
      Pattern.compile("(DS|AL|JF|JI|TS|CC|LLD|DB|NET|HLD|DIST|BE|DEV|PS|CAP)-[A-Z0-9]+(?:-[A-Z0-9]+)*-\\d{3}");
  static final Pattern EFFORT = Pattern.compile("\\d+(\\.\\d+)?[mhdw]");
  static final Pattern PREFIXED = Pattern.compile("(\\d{3})-(.+)");
  static final Set<String> COMPETENCIES =
      Set.of("theory", "implementation", "problem-solving", "testing", "optimization", "explanation", "assessment");
  static final Set<String> INFRASTRUCTURE =
      Set.of("postgresql", "redis", "kafka", "docker-compose", "kubernetes");
  static final int HINT_COUNT = 5;

  private CurriculumValidator() {}

  /** Validates {@code repoRoot/curriculum}. A missing curriculum folder has no violations. */
  public static List<Violation> validate(Path repoRoot) throws IOException {
    Path curriculum = repoRoot.resolve("curriculum");
    UnitLoader.Loaded loaded = UnitLoader.load(curriculum);
    List<Violation> out = new ArrayList<>(loaded.violations());
    for (LoadedUnit unit : loaded.units()) {
      checkUnit(unit, curriculum, repoRoot, out);
    }
    out.addAll(VerificationChecker.check(loaded.units(), repoRoot));
    out.addAll(TestOwnershipChecker.check(loaded.units(), repoRoot));
    out.addAll(UncoveredFailureChecker.check(loaded.units(), repoRoot));
    checkDuplicates(loaded.units(), out);
    checkOrdering(loaded.units(), curriculum, out);
    checkGraph(loaded.units(), out);
    out.addAll(LinkChecker.check(curriculum));
    return List.copyOf(out);
  }

  private static void checkUnit(
      LoadedUnit unit, Path curriculum, Path repoRoot, List<Violation> out) throws IOException {
    UnitMetadata m = unit.metadata();
    Path file = unit.unitFile();

    if (m.schemaVersion() != 1) {
      out.add(meta(file, "schemaVersion must be 1"));
    }
    if (m.curriculumVersion() < 1) {
      out.add(meta(file, "curriculumVersion must be at least 1"));
    }
    if (m.id() == null || !ID.matcher(m.id()).matches()) {
      out.add(new Violation("INVALID_ID", file, "id must look like DS-ARRAY-001, got: " + m.id()));
    }
    requireText(file, "title", m.title(), out);
    requireText(file, "domain", m.domain(), out);
    requireText(file, "level", m.level(), out);
    requireText(file, "topic", m.topic(), out);
    requireText(file, "subtopic", m.subtopic(), out);
    requireText(file, "docs", m.docs(), out);
    requireText(file, "hints", m.hints(), out);
    requireText(file, "assessment", m.assessment(), out);
    if (m.order() < 1) {
      out.add(meta(file, "order must be at least 1"));
    }
    if (m.effort() == null || !EFFORT.matcher(m.effort()).matches()) {
      out.add(meta(file, "effort must look like 2h, 30m, 1d, or 1.5w, got: " + m.effort()));
    }
    for (String competency : m.competencies()) {
      if (competency == null || !COMPETENCIES.contains(competency)) {
        out.add(meta(file, "unknown competency: " + competency));
      }
    }
    for (String infrastructure : m.infrastructure()) {
      if (infrastructure == null || !INFRASTRUCTURE.contains(infrastructure)) {
        out.add(meta(file, "unknown infrastructure: " + infrastructure));
      }
    }

    checkLayout(unit, curriculum, out);
    checkFiles(unit, out);
    checkStarterAndReference(unit, repoRoot, out);
    checkOverlay(unit, repoRoot, out);
  }

  /**
   * A reference overlay mirrors its starter: the same {@code .java} files, at the same relative paths.
   * Only checked when both trees exist; a missing tree is reported by checkStarterAndReference.
   */
  private static void checkOverlay(LoadedUnit unit, Path repoRoot, List<Violation> out)
      throws IOException {
    UnitMetadata m = unit.metadata();
    if (m.starter() == null
        || m.reference() == null
        || !notBlank(m.starter().mainRoot())
        || !notBlank(m.reference().overlay())) {
      return;
    }
    Path starter = repoRoot.resolve(m.starter().mainRoot());
    Path overlay = repoRoot.resolve(m.reference().overlay());
    if (!Files.isDirectory(starter) || !Files.isDirectory(overlay)) {
      return;
    }
    Set<String> starterFiles = javaFiles(starter);
    Set<String> overlayFiles = javaFiles(overlay);
    for (String file : starterFiles) {
      if (!overlayFiles.contains(file)) {
        out.add(
            new Violation(
                "OVERLAY_MISMATCH", unit.unitFile(), "reference overlay is missing " + file));
      }
    }
    for (String file : overlayFiles) {
      if (!starterFiles.contains(file)) {
        out.add(
            new Violation(
                "OVERLAY_MISMATCH",
                unit.unitFile(),
                "reference overlay has " + file + " with no starter counterpart"));
      }
    }
  }

  private static Set<String> javaFiles(Path root) throws IOException {
    try (Stream<Path> walk = Files.walk(root)) {
      return walk.filter(p -> p.toString().endsWith(".java") && Files.isRegularFile(p))
          .map(p -> root.relativize(p).toString().replace(File.separatorChar, '/'))
          .collect(Collectors.toCollection(TreeSet::new));
    }
  }

  /** A unit sits at domain/level/topic/subtopic/unit. Each directory's name matches the metadata. */
  private static void checkLayout(LoadedUnit unit, Path curriculum, List<Violation> out) {
    UnitMetadata m = unit.metadata();
    Path file = unit.unitFile();
    Path rel = curriculum.relativize(unit.unitDir());
    if (rel.getNameCount() != 5) {
      out.add(
          new Violation(
              "BAD_LAYOUT", file, "unit must sit at domain/level/topic/subtopic/unit, found: " + rel));
      return;
    }
    String[] expected = {m.domain(), m.level(), m.topic(), m.subtopic()};
    for (int i = 0; i < expected.length; i++) {
      String segment = rel.getName(i).toString();
      Matcher matcher = PREFIXED.matcher(segment);
      if (!matcher.matches()) {
        out.add(new Violation("DIR_ORDER_MISMATCH", file, "directory must start with NNN-: " + segment));
      } else if (!matcher.group(2).equals(expected[i])) {
        out.add(
            new Violation(
                "DIR_NAME_MISMATCH",
                file,
                "directory " + segment + " does not match metadata value " + expected[i]));
      }
    }
    String unitSegment = rel.getName(4).toString();
    Matcher unitMatcher = PREFIXED.matcher(unitSegment);
    if (!unitMatcher.matches()) {
      out.add(new Violation("DIR_ORDER_MISMATCH", file, "unit directory must start with NNN-: " + unitSegment));
    } else if (Integer.parseInt(unitMatcher.group(1)) != m.order()) {
      out.add(
          new Violation(
              "DIR_ORDER_MISMATCH",
              file,
              "unit directory prefix " + unitMatcher.group(1) + " does not match order " + m.order()));
    }
  }

  /** The levels of every domain, in their required learning order. Other level names are ordered by prefix only. */
  static final List<String> LEVELS = List.of("foundation", "intermediate", "advanced", "capstone");

  private static final String[] DIRECTORY_KINDS = {"domain", "level", "topic", "subtopic"};

  /**
   * The prefixes that order the directories must be unambiguous (Independent Review 004, F-018):
   * two different sibling directories may not share a prefix, and within a domain the levels
   * foundation, intermediate, advanced, and capstone must appear in that order. Unit order
   * duplicates are {@code DUP_ORDER}, and a unit directory prefix that differs from {@code order} is
   * {@code DIR_ORDER_MISMATCH}; there is no second ordering system.
   */
  private static void checkOrdering(List<LoadedUnit> units, Path curriculum, List<Violation> out) {
    // parent path -> prefix -> distinct directory names (and a unit file to report against)
    Map<String, Map<String, Map<String, Path>>> siblings = new java.util.TreeMap<>();
    // domain directory -> level name -> prefix
    Map<String, Map<String, Integer>> levels = new java.util.TreeMap<>();
    Map<String, Path> domainUnit = new HashMap<>();
    for (LoadedUnit unit : units) {
      Path rel = curriculum.relativize(unit.unitDir());
      if (rel.getNameCount() != 5) {
        continue; // BAD_LAYOUT is reported elsewhere
      }
      StringBuilder parent = new StringBuilder();
      for (int depth = 0; depth < DIRECTORY_KINDS.length; depth++) {
        String segment = rel.getName(depth).toString();
        Matcher matcher = PREFIXED.matcher(segment);
        if (matcher.matches()) {
          siblings
              .computeIfAbsent(depth + ":" + parent, k -> new java.util.TreeMap<>())
              .computeIfAbsent(matcher.group(1), k -> new java.util.TreeMap<>())
              .putIfAbsent(segment, unit.unitFile());
          if (depth == 1) {
            levels
                .computeIfAbsent(rel.getName(0).toString(), k -> new java.util.TreeMap<>())
                .put(matcher.group(2), Integer.parseInt(matcher.group(1)));
            domainUnit.putIfAbsent(rel.getName(0).toString(), unit.unitFile());
          }
        }
        parent.append('/').append(segment);
      }
    }
    for (Map.Entry<String, Map<String, Map<String, Path>>> level : siblings.entrySet()) {
      int depth = Integer.parseInt(level.getKey().substring(0, 1));
      String where = level.getKey().substring(2).isEmpty() ? "the curriculum" : level.getKey().substring(2);
      for (Map.Entry<String, Map<String, Path>> prefix : level.getValue().entrySet()) {
        if (prefix.getValue().size() > 1) {
          for (Path file : prefix.getValue().values()) {
            out.add(
                new Violation(
                    "AMBIGUOUS_ORDER",
                    file,
                    DIRECTORY_KINDS[depth] + " directories " + String.join(" and ", prefix.getValue().keySet())
                        + " share the prefix " + prefix.getKey() + " under " + where + ", so their order is undefined"));
          }
        }
      }
    }
    for (Map.Entry<String, Map<String, Integer>> domain : levels.entrySet()) {
      for (int a = 0; a < LEVELS.size(); a++) {
        for (int b = a + 1; b < LEVELS.size(); b++) {
          Integer pa = domain.getValue().get(LEVELS.get(a));
          Integer pb = domain.getValue().get(LEVELS.get(b));
          if (pa != null && pb != null && pa > pb) {
            out.add(
                new Violation(
                    "LEVEL_ORDER_MISMATCH",
                    domainUnit.get(domain.getKey()),
                    "in " + domain.getKey() + " level " + LEVELS.get(a) + " (" + pa + ") must come before " + LEVELS.get(b) + " (" + pb + ")"));
          }
        }
      }
    }
  }

  private static void checkFiles(LoadedUnit unit, List<Violation> out) {
    UnitMetadata m = unit.metadata();
    Path file = unit.unitFile();
    Path dir = unit.unitDir();
    if (notBlank(m.docs()) && !Files.exists(dir.resolve(m.docs()))) {
      out.add(new Violation("MISSING_DOC", file, "docs file not found: " + m.docs()));
    }
    if (notBlank(m.assessment()) && !Files.exists(dir.resolve(m.assessment()))) {
      out.add(new Violation("MISSING_DOC", file, "assessment file not found: " + m.assessment()));
    }
    if (notBlank(m.hints())) {
      Path hints = dir.resolve(m.hints());
      for (int i = 1; i <= HINT_COUNT; i++) {
        if (!Files.exists(hints.resolve(i + ".md"))) {
          out.add(new Violation("MISSING_HINTS", file, "hint file not found: " + m.hints() + i + ".md"));
        }
      }
    }
  }

  private static void checkStarterAndReference(LoadedUnit unit, Path repoRoot, List<Violation> out) {
    UnitMetadata m = unit.metadata();
    Path file = unit.unitFile();
    if (m.starter() != null
        && notBlank(m.starter().mainRoot())
        && !Files.exists(repoRoot.resolve(m.starter().mainRoot()))) {
      out.add(new Violation("MISSING_PATH", file, "starter path not found: " + m.starter().mainRoot()));
    }
    if (m.reference() != null && m.reference().required()) {
      String overlay = m.reference().overlay();
      if (!notBlank(overlay) || !Files.exists(repoRoot.resolve(overlay))) {
        out.add(new Violation("MISSING_REFERENCE", file, "required reference overlay not found: " + overlay));
      }
    }
  }

  private static void checkDuplicates(List<LoadedUnit> units, List<Violation> out) {
    Map<String, List<LoadedUnit>> byId = new HashMap<>();
    Map<String, List<LoadedUnit>> bySibling = new HashMap<>();
    for (LoadedUnit unit : units) {
      UnitMetadata m = unit.metadata();
      if (m.id() != null) {
        byId.computeIfAbsent(m.id(), k -> new ArrayList<>()).add(unit);
      }
      String sibling =
          String.join("/", text(m.domain()), text(m.level()), text(m.topic()), text(m.subtopic()));
      bySibling.computeIfAbsent(sibling + "#" + m.order(), k -> new ArrayList<>()).add(unit);
    }
    for (Map.Entry<String, List<LoadedUnit>> entry : byId.entrySet()) {
      if (entry.getValue().size() > 1) {
        for (LoadedUnit unit : entry.getValue()) {
          out.add(new Violation("DUP_ID", unit.unitFile(), "id used by " + entry.getValue().size() + " units: " + entry.getKey()));
        }
      }
    }
    for (Map.Entry<String, List<LoadedUnit>> entry : bySibling.entrySet()) {
      if (entry.getValue().size() > 1) {
        for (LoadedUnit unit : entry.getValue()) {
          out.add(new Violation("DUP_ORDER", unit.unitFile(), "order " + unit.metadata().order() + " is used by more than one sibling unit"));
        }
      }
    }
  }

  /** Checks the prerequisite graph: unknown prerequisites, cycles, and units no path reaches. */
  private static void checkGraph(List<LoadedUnit> units, List<Violation> out) {
    Map<String, LoadedUnit> byId = new LinkedHashMap<>();
    for (LoadedUnit unit : units) {
      if (unit.metadata().id() != null) {
        byId.putIfAbsent(unit.metadata().id(), unit);
      }
    }

    Set<String> hasUnknownPrereq = new HashSet<>();
    Map<String, List<String>> known = new HashMap<>();
    for (Map.Entry<String, LoadedUnit> entry : byId.entrySet()) {
      List<String> knownPrereqs = new ArrayList<>();
      for (String prereq : entry.getValue().metadata().prerequisites()) {
        if (prereq != null && byId.containsKey(prereq)) {
          knownPrereqs.add(prereq);
        } else {
          hasUnknownPrereq.add(entry.getKey());
          out.add(
              new Violation(
                  "UNKNOWN_PREREQ", entry.getValue().unitFile(), entry.getKey() + " requires unknown unit: " + prereq));
        }
      }
      known.put(entry.getKey(), knownPrereqs);
    }

    // Kahn's algorithm: repeatedly remove units whose known prerequisites are all removed.
    Map<String, Integer> pending = new HashMap<>();
    Map<String, List<String>> dependents = new HashMap<>();
    for (Map.Entry<String, List<String>> entry : known.entrySet()) {
      pending.put(entry.getKey(), entry.getValue().size());
      for (String prereq : entry.getValue()) {
        dependents.computeIfAbsent(prereq, k -> new ArrayList<>()).add(entry.getKey());
      }
    }
    Deque<String> ready = new ArrayDeque<>();
    for (String id : new TreeSet<>(known.keySet())) {
      if (pending.get(id) == 0) {
        ready.add(id);
      }
    }
    Set<String> done = new HashSet<>();
    while (!ready.isEmpty()) {
      String id = ready.poll();
      done.add(id);
      for (String dependent : dependents.getOrDefault(id, List.of())) {
        if (pending.merge(dependent, -1, Integer::sum) == 0) {
          ready.add(dependent);
        }
      }
    }

    TreeSet<String> remaining = new TreeSet<>(known.keySet());
    remaining.removeAll(done);
    if (!remaining.isEmpty()) {
      reportCycle(remaining, known, byId, out);
    }

    // Reachable: every prerequisite is reachable, starting from units with none.
    Set<String> reachable = new HashSet<>();
    boolean changed = true;
    while (changed) {
      changed = false;
      for (Map.Entry<String, List<String>> entry : known.entrySet()) {
        String id = entry.getKey();
        if (!reachable.contains(id)
            && !hasUnknownPrereq.contains(id)
            && reachable.containsAll(entry.getValue())) {
          reachable.add(id);
          changed = true;
        }
      }
    }
    for (String id : new TreeSet<>(known.keySet())) {
      if (!reachable.contains(id) && !hasUnknownPrereq.contains(id)) {
        out.add(
            new Violation(
                "UNREACHABLE",
                byId.get(id).unitFile(),
                id + " cannot be reached: it depends on a cycle or on an unreachable unit"));
      }
    }
  }

  private static void reportCycle(
      TreeSet<String> remaining,
      Map<String, List<String>> known,
      Map<String, LoadedUnit> byId,
      List<Violation> out) {
    String start = remaining.first();
    List<String> path = new ArrayList<>();
    Map<String, Integer> seen = new HashMap<>();
    String current = start;
    while (!seen.containsKey(current)) {
      seen.put(current, path.size());
      path.add(current);
      current =
          known.get(current).stream().filter(remaining::contains).findFirst().orElseThrow();
    }
    List<String> cycle = new ArrayList<>(path.subList(seen.get(current), path.size()));
    cycle.add(current);
    out.add(
        new Violation(
            "CYCLE",
            byId.get(cycle.get(0)).unitFile(),
            "prerequisite cycle: " + String.join(" -> ", cycle) + " (each requires the next)"));
  }

  private static void requireText(Path file, String field, String value, List<Violation> out) {
    if (!notBlank(value)) {
      out.add(meta(file, field + " is required"));
    }
  }

  private static Violation meta(Path file, String message) {
    return new Violation("INVALID_META", file, message);
  }

  private static boolean notBlank(String value) {
    return value != null && !value.isBlank();
  }

  private static String text(String value) {
    return value == null ? "" : value;
  }
}

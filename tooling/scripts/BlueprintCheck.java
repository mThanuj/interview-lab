import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Checks the curriculum blueprint (docs/curriculum/blueprint) against the rules the content streams
 * depend on. One file, JDK only, offline and deterministic: {@code java BlueprintCheck.java --help}.
 *
 * <p>Modes: the default checks a blueprint; {@code --show <unit-id>} prints one unit's row as
 * key=value lines (for scripts); {@code --self-test <fixtures>} runs every fixture and requires each
 * defective one to fail for exactly the rule it is named for. Exit codes: 0 passed, 1 findings,
 * 2 usage or unreadable input.
 */
public final class BlueprintCheck {

  // ---- vocabulary of the blueprint itself (the loader's own values are read from its source)

  static final List<String> UNIT_HEADER =
      List.of("id", "title", "tier", "batch", "stream", "domain", "level", "topic", "subtopic", "unit",
          "package", "module", "prereqs", "objectives", "competencies", "effort", "archetype", "patterns",
          "spec", "exercise", "needs");
  static final List<String> DOMAIN_HEADER =
      List.of("dir", "name", "module", "artifact", "basePackage", "idPrefix", "specs");
  static final List<String> VOCABULARY_HEADER = List.of("kind", "value", "meaning");

  static final Set<String> TIERS = Set.of("existing", "core", "stretch", "capstone");
  static final Set<String> ARCHETYPES = Set.of("F", "S", "C", "D", "N");
  static final Set<String> STREAMS = Set.of("C1", "C2", "C3");
  static final String CAPSTONE_STREAM = "WS6";
  static final String CAPSTONE_PREFIX = "CAP";
  static final int FIRST_CORE_BATCH = 2;
  static final int LAST_CORE_BATCH = 4;
  static final int AFTER_CORE_BATCH = 5;
  static final String HARNESS_NEED = "C0";
  static final int MIN_OBJECTIVES = 1;
  static final int MAX_OBJECTIVES = 3;
  static final int MIN_OBJECTIVE_CHARS = 15;
  static final String PROBLEM_SOLVING = "problem-solving";

  /** The plan: 50 core units in the batches of Days 2, 3 and 4 (ACCELERATED_PLAN section 5). */
  static final int PLAN_CORE_UNITS = 50;
  static final List<Integer> PLAN_BATCH_QUOTAS = List.of(18, 18, 14);
  static final List<String> PLAN_EXISTING = List.of("DS-ARRAY-001", "DS-ARRAY-002");

  static final List<String> COVERAGE_STATUS_PREFIXES = List.of("Planned", "In progress", "Authored", "Covered");

  static final Pattern DIR = Pattern.compile("(\\d+)-(.*)");
  static final Pattern DIR_NAME = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");
  static final Pattern ID_SHAPE = Pattern.compile("([A-Z]{2,4})-([A-Z0-9]+(?:-[A-Z0-9]+)*)-(\\d{3})");
  static final Pattern SPEC = Pattern.compile("5\\.(?:1[0-3]|[1-9])");
  static final Pattern PACKAGE_SEGMENT = Pattern.compile("[a-z][a-z0-9_]*");
  static final Pattern ID_PREFIX = Pattern.compile("[A-Z]{2,4}");
  static final Set<String> JAVA_KEYWORDS =
      Set.of("abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
          "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float", "for",
          "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native", "new",
          "package", "private", "protected", "public", "return", "short", "static", "strictfp", "super",
          "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void", "volatile", "while",
          "true", "false", "null", "_");

  /** Every rule the checker can report. The self-test requires a fixture for each one. */
  static final List<String> RULES =
      List.of("FORMAT", "LOADER_SOURCE", "DOMAIN_FIELD", "DUP_DOMAIN", "DOMAIN_UNKNOWN", "NO_CORE_UNITS",
          "DUP_ID", "DUP_DIR", "DUP_PACKAGE", "OVERLAPPING_PACKAGE", "BAD_ID", "ID_LOADER", "EXERCISE_ID",
          "DIR_STEP", "DIR_NAME", "BAD_LEVEL", "AMBIGUOUS_ORDER", "TOPIC_PREFIX", "ORDER_MISMATCH",
          "BAD_PACKAGE", "PACKAGE_MISMATCH", "MODULE_MISMATCH", "UNKNOWN_PREREQ", "SELF_PREREQ", "DUP_PREREQ",
          "LATE_PREREQ", "CROSS_STREAM_PREREQ", "CORE_DEPENDS_ON_STRETCH", "CYCLE", "BAD_COMPETENCY",
          "OBJECTIVES", "BAD_ARCHETYPE", "BAD_EFFORT", "BAD_TIER", "BAD_BATCH", "BAD_STREAM", "BAD_PATTERN",
          "PATTERN_REQUIRED", "BAD_NEED", "NEEDS_HARNESS", "BAD_SPEC", "SPEC_MISMATCH", "COUNT_CORE",
          "COUNT_BATCH", "COUNT_EXISTING", "EXISTING_MISSING", "COVERAGE_MISSING", "COVERAGE_ORPHAN",
          "COVERAGE_DUPLICATE", "COVERAGE_STATUS", "COVERAGE_CLAIM", "DOC_UNLISTED");

  // ---- data

  enum Severity { ERROR, NOTE }

  record Finding(Severity severity, String rule, String message) {
    String line() {
      return (severity == Severity.ERROR ? "ERROR [" : "NOTE  [") + rule + "] " + message;
    }

    String key() {
      return severity + " " + rule;
    }
  }

  record Domain(int line, String dir, String name, String module, String artifact, String basePackage,
      String idPrefix, List<String> specs) {}

  record Unit(int line, String id, String title, String tier, String batch, String stream, String domain,
      String level, String topic, String subtopic, String unit, String pkg, String module,
      List<String> prereqs, List<String> objectives, List<String> competencies, String effort,
      String archetype, List<String> patterns, String spec, String exercise, List<String> needs) {

    String path() {
      return String.join("/", domain, level, topic, subtopic, unit);
    }

    int batchNumber() {
      try {
        return Integer.parseInt(batch);
      } catch (NumberFormatException e) {
        return -1;
      }
    }

    boolean batchKnown() {
      return switch (tier) {
        case "existing" -> batchNumber() == 0;
        case "core" -> batchNumber() >= FIRST_CORE_BATCH && batchNumber() <= LAST_CORE_BATCH;
        case "stretch", "capstone" -> batchNumber() == AFTER_CORE_BATCH;
        default -> false;
      };
    }
  }

  record Loader(Set<String> competencies, List<String> levels, Pattern id, Pattern effort) {}

  record Options(Path dir, Path repo, Path loader, int expectCore, List<Integer> expectBatches,
      List<String> expectExisting, boolean strictLoader) {}

  record Result(int exit, List<Finding> findings, String summary) {}

  static final class UsageException extends Exception {
    private static final long serialVersionUID = 1L;

    UsageException(String message) {
      super(message);
    }
  }

  /** The state of one run. */
  private static final class Run {
    final Options options;
    final List<Finding> findings = new ArrayList<>();
    List<Domain> domains = List.of();
    List<Unit> units = List.of();
    Set<String> patternVocabulary = Set.of();
    Set<String> needVocabulary = Set.of();
    Loader loader;

    Run(Options options) {
      this.options = options;
    }

    void error(String rule, String message) {
      findings.add(new Finding(Severity.ERROR, rule, message));
    }

    void note(String rule, String message) {
      findings.add(new Finding(Severity.NOTE, rule, message));
    }

    Map<String, Domain> domainByDir() {
      Map<String, Domain> map = new LinkedHashMap<>();
      for (Domain d : domains) {
        map.putIfAbsent(d.dir(), d);
      }
      return map;
    }
  }

  // ---- entry point

  public static void main(String[] args) {
    List<String> arguments = Arrays.asList(args);
    try {
      if (arguments.contains("--help") || arguments.isEmpty()) {
        System.out.print(usage());
        System.exit(arguments.isEmpty() ? 2 : 0);
      }
      if (arguments.get(0).equals("--self-test")) {
        System.exit(selfTest(arguments.subList(1, arguments.size())));
      }
      if (arguments.get(0).equals("--show")) {
        System.exit(show(arguments));
      }
      Result result = run(arguments);
      result.findings().forEach(f -> System.out.println(f.line()));
      System.out.println(result.summary());
      System.exit(result.exit());
    } catch (UsageException e) {
      System.err.println("blueprint-check: " + e.getMessage());
      System.err.println("try --help");
      System.exit(2);
    }
  }

  static String usage() {
    return """
        usage: java BlueprintCheck.java --dir <docs/curriculum> [--repo <repository root>] [options]
               java BlueprintCheck.java --show <unit-id> --dir <docs/curriculum>
               java BlueprintCheck.java --self-test <fixtures directory> --repo <repository root>

        --dir <d>              holds blueprint/units.tsv, blueprint/domains.tsv, blueprint/vocabulary.tsv,
                               blueprint/BLUEPRINT.md and coverage/<domain directory>.md
        --repo <r>             the repository root: enables the checks against files on disk (existing
                               units, coverage claims) and locates the loader source
        --loader <file>        the loader source CurriculumValidator.java (default: under --repo)
        --expect-core <n>      core units expected (default 50)
        --expect-batches a,b,c core units expected in batches 2, 3, 4 (default 18,18,14)
        --expect-existing a,b  units that already exist (default DS-ARRAY-001,DS-ARRAY-002)
        --strict-loader        a unit ID the loader would reject is an error, not a note
        exit codes: 0 passed, 1 findings, 2 usage or unreadable input
        """;
  }

  // ---- argument parsing

  static Options parse(List<String> args) throws UsageException {
    Path dir = null;
    Path repo = null;
    Path loader = null;
    int expectCore = PLAN_CORE_UNITS;
    List<Integer> batches = PLAN_BATCH_QUOTAS;
    List<String> existing = PLAN_EXISTING;
    boolean strict = false;
    for (int i = 0; i < args.size(); i++) {
      String a = args.get(i);
      switch (a) {
        case "--dir" -> dir = Path.of(value(args, ++i, a));
        case "--repo" -> repo = Path.of(value(args, ++i, a));
        case "--loader" -> loader = Path.of(value(args, ++i, a));
        case "--expect-core" -> expectCore = integer(value(args, ++i, a), a);
        case "--expect-batches" ->
            batches = Arrays.stream(value(args, ++i, a).split(",")).map(s -> integer(s, a)).toList();
        case "--expect-existing" -> existing = List.of(value(args, ++i, a).split(","));
        case "--strict-loader" -> strict = true;
        default -> throw new UsageException("unknown option " + a);
      }
    }
    if (dir == null) {
      throw new UsageException("--dir is required");
    }
    if (batches.size() != LAST_CORE_BATCH - FIRST_CORE_BATCH + 1) {
      throw new UsageException("--expect-batches needs one number for each of batches 2, 3 and 4");
    }
    if (loader == null && repo != null) {
      loader = repo.resolve(
          "tooling/lab-curriculum/src/main/java/com/interviewlab/lab/curriculum/validate/CurriculumValidator.java");
    }
    return new Options(dir, repo, loader, expectCore, batches, existing, strict);
  }

  private static String value(List<String> args, int index, String option) throws UsageException {
    if (index >= args.size()) {
      throw new UsageException(option + " needs a value");
    }
    return args.get(index);
  }

  private static int integer(String text, String option) {
    try {
      return Integer.parseInt(text.trim());
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException(option + " needs a whole number, got: " + text);
    }
  }

  // ---- the check

  static Result run(List<String> args) throws UsageException {
    Options options;
    try {
      options = parse(args);
    } catch (IllegalArgumentException e) {
      throw new UsageException(e.getMessage());
    }
    Run run = new Run(options);
    Path blueprint = options.dir().resolve("blueprint");

    run.loader = options.loader() == null ? null : readLoader(run, options.loader());
    boolean domainsRead = readDomains(run, blueprint.resolve("domains.tsv"));
    boolean vocabularyRead = readVocabulary(run, blueprint.resolve("vocabulary.tsv"));
    boolean unitsRead = readUnits(run, blueprint.resolve("units.tsv"));

    if (domainsRead) {
      checkDomains(run);
    }
    if (unitsRead && domainsRead && vocabularyRead) {
      checkUnits(run);
      checkIdentity(run);
      checkDirectories(run);
      checkPackages(run);
      checkPrerequisites(run);
      checkCounts(run);
      checkOnDisk(run);
      checkCoverage(run);
      checkDocument(run, blueprint.resolve("BLUEPRINT.md"));
    }

    long errors = run.findings.stream().filter(f -> f.severity() == Severity.ERROR).count();
    long notes = run.findings.size() - errors;
    String summary = "blueprint-check: " + summarize(run) + ": "
        + (errors == 0 ? "OK" : "FAILED") + " (" + errors + " error(s), " + notes + " note(s))";
    return new Result(errors == 0 ? 0 : 1, List.copyOf(run.findings), summary);
  }

  private static String summarize(Run run) {
    Map<String, Long> tiers = run.units.stream().collect(Collectors.groupingBy(Unit::tier, TreeMap::new, Collectors.counting()));
    Map<Integer, Long> batches = run.units.stream().filter(u -> u.tier().equals("core"))
        .collect(Collectors.groupingBy(Unit::batchNumber, TreeMap::new, Collectors.counting()));
    return run.units.size() + " units " + tiers + ", core by batch " + batches + ", " + run.domains.size() + " domains";
  }

  // ---- reading the files

  private static boolean readTable(Run run, Path file, List<String> header, List<List<String>> rows, List<Integer> lines) {
    List<String> text;
    try {
      text = Files.readAllLines(file, StandardCharsets.UTF_8);
    } catch (IOException e) {
      run.error("FORMAT", file.getFileName() + " cannot be read: " + e.getClass().getSimpleName() + " " + file);
      return false;
    }
    boolean headerSeen = false;
    boolean ok = true;
    for (int i = 0; i < text.size(); i++) {
      String line = text.get(i);
      if (line.isBlank() || line.startsWith("#")) {
        continue;
      }
      List<String> cells = Arrays.stream(line.split("\t", -1)).map(String::strip).toList();
      if (!headerSeen) {
        headerSeen = true;
        if (!cells.equals(header)) {
          run.error("FORMAT", file.getFileName() + " line " + (i + 1) + ": the header must be exactly " + String.join("<TAB>", header));
          return false;
        }
        continue;
      }
      if (cells.size() != header.size()) {
        run.error("FORMAT", file.getFileName() + " line " + (i + 1) + ": expected " + header.size() + " tab-separated columns, found " + cells.size());
        ok = false;
        continue;
      }
      rows.add(cells);
      lines.add(i + 1);
    }
    if (!headerSeen) {
      run.error("FORMAT", file.getFileName() + " has no header line");
      return false;
    }
    return ok;
  }

  private static boolean readDomains(Run run, Path file) {
    List<List<String>> rows = new ArrayList<>();
    List<Integer> lines = new ArrayList<>();
    boolean ok = readTable(run, file, DOMAIN_HEADER, rows, lines);
    List<Domain> domains = new ArrayList<>();
    for (int i = 0; i < rows.size(); i++) {
      List<String> c = rows.get(i);
      domains.add(new Domain(lines.get(i), c.get(0), c.get(1), c.get(2), c.get(3), c.get(4), c.get(5), list(c.get(6))));
    }
    run.domains = List.copyOf(domains);
    return ok;
  }

  private static boolean readVocabulary(Run run, Path file) {
    List<List<String>> rows = new ArrayList<>();
    List<Integer> lines = new ArrayList<>();
    boolean ok = readTable(run, file, VOCABULARY_HEADER, rows, lines);
    Set<String> patterns = new TreeSet<>();
    Set<String> needs = new TreeSet<>();
    for (List<String> c : rows) {
      switch (c.get(0)) {
        case "pattern" -> patterns.add(c.get(1));
        case "need" -> needs.add(c.get(1));
        default -> {
          run.error("FORMAT", file.getFileName() + ": kind must be pattern or need, got: " + c.get(0));
          return false;
        }
      }
    }
    run.patternVocabulary = patterns;
    run.needVocabulary = needs;
    return ok;
  }

  private static boolean readUnits(Run run, Path file) {
    List<List<String>> rows = new ArrayList<>();
    List<Integer> lines = new ArrayList<>();
    boolean ok = readTable(run, file, UNIT_HEADER, rows, lines);
    List<Unit> units = new ArrayList<>();
    for (int i = 0; i < rows.size(); i++) {
      List<String> c = rows.get(i);
      units.add(new Unit(lines.get(i), c.get(0), c.get(1), c.get(2), c.get(3), c.get(4), c.get(5), c.get(6),
          c.get(7), c.get(8), c.get(9), c.get(10), c.get(11), list(c.get(12)), objectives(c.get(13)),
          list(c.get(14)), c.get(15), c.get(16), list(c.get(17)), c.get(18), c.get(19), list(c.get(20))));
    }
    run.units = List.copyOf(units);
    return ok;
  }

  /** A comma-separated cell; a single dash means none. */
  static List<String> list(String cell) {
    if (cell.equals("-") || cell.isBlank()) {
      return List.of();
    }
    return Arrays.stream(cell.split(",", -1)).map(String::strip).toList();
  }

  static List<String> objectives(String cell) {
    if (cell.equals("-") || cell.isBlank()) {
      return List.of();
    }
    return Arrays.stream(cell.split("\\|", -1)).map(String::strip).toList();
  }

  // ---- the loader's own vocabulary, read from its source so it cannot drift

  private static Loader readLoader(Run run, Path file) {
    String source;
    try {
      source = Files.readString(file, StandardCharsets.UTF_8);
    } catch (IOException e) {
      run.error("LOADER_SOURCE", "cannot read the loader source " + file.getFileName() + ": " + e.getClass().getSimpleName());
      return null;
    }
    Set<String> competencies = new TreeSet<>(quoted(source, "COMPETENCIES\\s*=\\s*Set\\.of\\(([^)]*)\\)"));
    List<String> levels = quoted(source, "LEVELS\\s*=\\s*List\\.of\\(([^)]*)\\)");
    String id = literal(source, "Pattern\\s+ID\\s*=\\s*Pattern\\.compile\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*\\)");
    String effort = literal(source, "Pattern\\s+EFFORT\\s*=\\s*Pattern\\.compile\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*\\)");
    List<String> missing = new ArrayList<>();
    if (competencies.isEmpty()) {
      missing.add("COMPETENCIES");
    }
    if (levels.isEmpty()) {
      missing.add("LEVELS");
    }
    if (id == null) {
      missing.add("ID");
    }
    if (effort == null) {
      missing.add("EFFORT");
    }
    if (!missing.isEmpty()) {
      run.error("LOADER_SOURCE", file.getFileName() + " does not declare " + String.join(", ", missing)
          + " in the expected form; the blueprint checker reads them from there, so update the checker with the loader");
      return null;
    }
    return new Loader(competencies, List.copyOf(levels), Pattern.compile(id), Pattern.compile(effort));
  }

  private static List<String> quoted(String source, String regex) {
    Matcher m = Pattern.compile(regex, Pattern.DOTALL).matcher(source);
    List<String> out = new ArrayList<>();
    if (m.find()) {
      Matcher q = Pattern.compile("\"([^\"]*)\"").matcher(m.group(1));
      while (q.find()) {
        out.add(q.group(1));
      }
    }
    return out;
  }

  private static String literal(String source, String regex) {
    Matcher m = Pattern.compile(regex, Pattern.DOTALL).matcher(source);
    if (!m.find()) {
      return null;
    }
    String raw = m.group(1);
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < raw.length(); i++) {
      char c = raw.charAt(i);
      if (c == '\\' && i + 1 < raw.length() && (raw.charAt(i + 1) == '\\' || raw.charAt(i + 1) == '"')) {
        out.append(raw.charAt(++i));
      } else {
        out.append(c);
      }
    }
    return out.toString();
  }

  // ---- domains

  private static void checkDomains(Run run) {
    Map<String, List<Domain>> byPrefix = new LinkedHashMap<>();
    Map<String, List<Domain>> byName = new LinkedHashMap<>();
    Map<String, List<Domain>> byPackage = new LinkedHashMap<>();
    Map<String, List<Domain>> byDir = new LinkedHashMap<>();
    for (Domain d : run.domains) {
      String where = "domains.tsv line " + d.line() + " (" + d.dir() + "): ";
      Matcher dir = DIR.matcher(d.dir());
      if (!dir.matches() || !DIR_NAME.matcher(dir.group(2)).matches()) {
        run.error("DOMAIN_FIELD", where + "dir must look like 020-data-structures");
      } else {
        if (!dir.group(2).equals(d.name())) {
          run.error("DOMAIN_FIELD", where + "name must equal the directory name without its prefix (" + dir.group(2) + "), got: " + d.name());
        }
        if (!prefixOk(dir.group(1))) {
          run.error("DIR_STEP", where + "the domain directory prefix must be three digits in increments of ten");
        }
      }
      if (!d.module().equals(d.dir())) {
        run.error("DOMAIN_FIELD", where + "module must equal the directory name (one module per domain, as modules/020-data-structures), got: " + d.module());
      }
      if (!d.artifact().equals(d.name())) {
        run.error("DOMAIN_FIELD", where + "artifact must equal the domain name, got: " + d.artifact());
      }
      if (!ID_PREFIX.matcher(d.idPrefix()).matches()) {
        run.error("DOMAIN_FIELD", where + "idPrefix must be two to four capital letters, got: " + d.idPrefix());
      }
      if (d.specs().isEmpty() || !d.specs().stream().allMatch(s -> SPEC.matcher(s).matches())) {
        run.error("DOMAIN_FIELD", where + "specs must list sections 5.1 to 5.13, got: " + d.specs());
      }
      if (!packageLegal(d.basePackage()) || !d.basePackage().startsWith("com.interviewlab.")) {
        run.error("BAD_PACKAGE", where + "basePackage must be a legal package below com.interviewlab, got: " + d.basePackage());
      }
      byPrefix.computeIfAbsent(d.idPrefix(), k -> new ArrayList<>()).add(d);
      byName.computeIfAbsent(d.name(), k -> new ArrayList<>()).add(d);
      byPackage.computeIfAbsent(d.basePackage(), k -> new ArrayList<>()).add(d);
      byDir.computeIfAbsent(d.dir(), k -> new ArrayList<>()).add(d);
    }
    reportDuplicates(run, "id prefix", byPrefix);
    reportDuplicates(run, "name", byName);
    reportDuplicates(run, "base package", byPackage);
    reportDuplicates(run, "directory", byDir);

    Map<String, Set<String>> namesByNumber = new TreeMap<>();
    for (Domain d : run.domains) {
      Matcher dir = DIR.matcher(d.dir());
      if (dir.matches()) {
        namesByNumber.computeIfAbsent(dir.group(1), k -> new TreeSet<>()).add(d.dir());
      }
    }
    namesByNumber.forEach((number, dirs) -> {
      if (dirs.size() > 1) {
        run.error("AMBIGUOUS_ORDER", "domains " + dirs + " share the prefix " + number + ", so their order is undefined");
      }
    });
  }

  private static void reportDuplicates(Run run, String what, Map<String, List<Domain>> groups) {
    groups.forEach((value, members) -> {
      if (members.size() > 1) {
        run.error("DUP_DOMAIN", "the domain " + what + " " + value + " is used by " + members.size() + " domains: "
            + members.stream().map(Domain::dir).toList());
      }
    });
  }

  // ---- per-unit values

  private static void checkUnits(Run run) {
    Map<String, Domain> domains = run.domainByDir();
    for (Unit u : run.units) {
      String where = u.id() + " (units.tsv line " + u.line() + "): ";
      Domain domain = domains.get(u.domain());

      if (domain == null) {
        run.error("DOMAIN_UNKNOWN", where + "domain " + u.domain() + " is not listed in domains.tsv");
      } else if (!u.module().equals(domain.module())) {
        run.error("MODULE_MISMATCH", where + "module must be " + domain.module() + " (the domain's module), got: " + u.module());
      }

      // tier, batch and stream travel together
      if (!TIERS.contains(u.tier())) {
        run.error("BAD_TIER", where + "tier must be one of " + new TreeSet<>(TIERS) + ", got: " + u.tier());
      } else {
        if (!u.batchKnown()) {
          run.error("BAD_BATCH", where + "a " + u.tier() + " unit belongs to batch " + switch (u.tier()) {
            case "existing" -> "0";
            case "core" -> FIRST_CORE_BATCH + " to " + LAST_CORE_BATCH;
            default -> String.valueOf(AFTER_CORE_BATCH);
          } + ", got: " + u.batch());
        }
        boolean streamOk = switch (u.tier()) {
          case "existing" -> u.stream().equals("-");
          case "capstone" -> u.stream().equals(CAPSTONE_STREAM);
          default -> STREAMS.contains(u.stream());
        };
        if (!streamOk) {
          run.error("BAD_STREAM", where + "a " + u.tier() + " unit needs stream "
              + (u.tier().equals("existing") ? "-" : u.tier().equals("capstone") ? CAPSTONE_STREAM : new TreeSet<>(STREAMS)) + ", got: " + u.stream());
        }
      }

      // identifier
      Matcher id = ID_SHAPE.matcher(u.id());
      String expectedPrefix = u.tier().equals("capstone") ? CAPSTONE_PREFIX : domain == null ? null : domain.idPrefix();
      boolean idOk = id.matches() && (expectedPrefix == null || id.group(1).equals(expectedPrefix));
      if (!idOk) {
        run.error("BAD_ID", where + "the id must look like " + (expectedPrefix == null ? "PREFIX" : expectedPrefix) + "-TOPIC-001, got: " + u.id());
      } else if (run.loader != null && !run.loader.id().matcher(u.id()).matches()) {
        String message = where + "the loader's ID pattern does not accept " + u.id() + " (prefix " + id.group(1)
            + "); add the prefix to CurriculumValidator.ID and curriculum/README.md before this unit is authored";
        if (run.options.strictLoader()) {
          run.error("ID_LOADER", message);
        } else {
          run.note("ID_LOADER", message);
        }
      }
      if (!u.exercise().equals(u.id() + "-E1")) {
        run.error("EXERCISE_ID", where + "the exercise id must be " + u.id() + "-E1, got: " + u.exercise());
      }

      // text and vocabulary values
      if (u.title().isBlank()) {
        run.error("FORMAT", where + "the title is empty");
      }
      if (u.objectives().size() < MIN_OBJECTIVES || u.objectives().size() > MAX_OBJECTIVES) {
        run.error("OBJECTIVES", where + "a unit needs " + MIN_OBJECTIVES + " to " + MAX_OBJECTIVES + " objectives separated by ' | ', found " + u.objectives().size());
      }
      Set<String> seen = new HashSet<>();
      for (String objective : u.objectives()) {
        if (objective.length() < MIN_OBJECTIVE_CHARS) {
          run.error("OBJECTIVES", where + "an objective must be a full sentence of at least " + MIN_OBJECTIVE_CHARS + " characters, got: '" + objective + "'");
        }
        if (!seen.add(objective)) {
          run.error("OBJECTIVES", where + "the objective is listed twice: " + objective);
        }
      }
      if (u.competencies().isEmpty()) {
        run.error("BAD_COMPETENCY", where + "a unit needs at least one competency");
      }
      if (run.loader != null) {
        for (String c : u.competencies()) {
          if (!run.loader.competencies().contains(c)) {
            run.error("BAD_COMPETENCY", where + "the loader rejects the competency '" + c + "'; it accepts " + run.loader.competencies());
          }
        }
        if (!run.loader.effort().matcher(u.effort()).matches()) {
          run.error("BAD_EFFORT", where + "the loader rejects the effort '" + u.effort() + "' (it must look like 2h, 30m, 1d or 1.5w)");
        }
      }
      if (!ARCHETYPES.contains(u.archetype())) {
        run.error("BAD_ARCHETYPE", where + "archetype must be one of " + new TreeSet<>(ARCHETYPES) + ", got: " + u.archetype());
      }
      for (String pattern : u.patterns()) {
        if (!run.patternVocabulary.contains(pattern)) {
          run.error("BAD_PATTERN", where + "the pattern '" + pattern + "' is not in vocabulary.tsv: " + run.patternVocabulary);
        }
      }
      if (domain != null && domain.name().equals(PROBLEM_SOLVING) && u.patterns().isEmpty()) {
        run.error("PATTERN_REQUIRED", where + "a problem-solving unit needs at least one pattern tag, so pattern mode can find it");
      }
      for (String need : u.needs()) {
        if (!run.needVocabulary.contains(need)) {
          run.error("BAD_NEED", where + "the need '" + need + "' is not in vocabulary.tsv: " + run.needVocabulary);
        }
      }
      if (u.archetype().equals("C") && !u.needs().contains(HARNESS_NEED)) {
        run.error("NEEDS_HARNESS", where + "a concurrent unit (archetype C) needs " + HARNESS_NEED + ", the deterministic harness, before it can be authored");
      }
      boolean specOk = SPEC.matcher(u.spec()).matches();
      if (!specOk) {
        run.error("BAD_SPEC", where + "spec must be a section from 5.1 to 5.13, got: " + u.spec());
      } else if (domain != null && !domain.specs().contains(u.spec())) {
        run.error("SPEC_MISMATCH", where + "section " + u.spec() + " is not one of the domain's sections " + domain.specs());
      }
    }
  }

  // ---- identity and uniqueness

  private static void checkIdentity(Run run) {
    group(run, "DUP_ID", "the unit id", run.units, Unit::id);
    group(run, "DUP_DIR", "the unit directory", run.units, Unit::path);
    group(run, "DUP_PACKAGE", "the package", run.units, Unit::pkg);
  }

  private static void group(Run run, String rule, String what, Collection<Unit> units, java.util.function.Function<Unit, String> key) {
    Map<String, List<Unit>> groups = new LinkedHashMap<>();
    for (Unit u : units) {
      groups.computeIfAbsent(key.apply(u), k -> new ArrayList<>()).add(u);
    }
    groups.forEach((value, members) -> {
      if (members.size() > 1) {
        run.error(rule, what + " " + value + " is used by " + members.stream().map(m -> m.id() + " (line " + m.line() + ")").toList());
      }
    });
  }

  // ---- directories and order

  private static boolean prefixOk(String digits) {
    if (digits.length() != 3) {
      return false;
    }
    int n = Integer.parseInt(digits);
    return n > 0 && n % 10 == 0;
  }

  /** The five directory segments of a unit, in order; checks each and returns whether all are valid. */
  private static boolean checkSegments(Run run, Unit u, List<String> segments, List<String> kinds) {
    boolean ok = true;
    for (int i = 0; i < segments.size(); i++) {
      String segment = segments.get(i);
      Matcher m = DIR.matcher(segment);
      if (!m.matches() || !prefixOk(m.group(1))) {
        run.error("DIR_STEP", u.id() + ": the " + kinds.get(i) + " directory '" + segment + "' must start with three digits in increments of ten (010, 020, ...)");
        ok = false;
      } else if (!DIR_NAME.matcher(m.group(2)).matches()) {
        run.error("DIR_NAME", u.id() + ": the " + kinds.get(i) + " directory name '" + m.group(2) + "' must be lower-case words joined by hyphens");
        ok = false;
      }
    }
    return ok;
  }

  private static int prefixOf(String segment) {
    Matcher m = DIR.matcher(segment);
    return m.matches() ? Integer.parseInt(m.group(1)) : -1;
  }

  private static String nameOf(String segment) {
    Matcher m = DIR.matcher(segment);
    return m.matches() ? m.group(2) : segment;
  }

  private static final List<String> KINDS = List.of("domain", "level", "topic", "subtopic", "unit");

  private static void checkDirectories(Run run) {
    Map<String, Domain> domains = run.domainByDir();
    List<Unit> known = run.units.stream().filter(u -> domains.containsKey(u.domain())).toList();

    // validity of every segment, and the level names and sequence
    Set<String> invalid = new HashSet<>();
    for (Unit u : known) {
      List<String> segments = List.of(u.domain(), u.level(), u.topic(), u.subtopic(), u.unit());
      if (!checkSegments(run, u, segments, KINDS)) {
        invalid.add(u.id() + "@" + u.line());
      }
      if (run.loader != null) {
        Matcher level = DIR.matcher(u.level());
        if (level.matches()) {
          int index = run.loader.levels().indexOf(level.group(2));
          if (index < 0) {
            run.error("BAD_LEVEL", u.id() + ": the level name '" + level.group(2) + "' is not one of "
                + canonicalLevels(run.loader.levels()));
          } else if (Integer.parseInt(level.group(1)) != (index + 1) * 10) {
            run.error("BAD_LEVEL", u.id() + ": the level '" + level.group(2) + "' must have the prefix "
                + String.format("%03d", (index + 1) * 10) + ", got: " + level.group(1));
          }
        }
      }
    }

    // two directories with one prefix, or one name with two prefixes, under one parent
    Map<String, Map<String, Set<String>>> namesByPrefix = new TreeMap<>();
    Map<String, Map<String, Set<String>>> prefixesByName = new TreeMap<>();
    Map<String, Map<String, Set<String>>> topicPrefixes = new TreeMap<>();
    for (Unit u : known) {
      List<String> segments = List.of(u.domain(), u.level(), u.topic(), u.subtopic(), u.unit());
      StringBuilder parent = new StringBuilder();
      for (int depth = 0; depth < segments.size(); depth++) {
        String segment = segments.get(depth);
        Matcher m = DIR.matcher(segment);
        if (m.matches() && depth > 0) {
          String scope = depth + "@" + parent;
          namesByPrefix.computeIfAbsent(scope, k -> new TreeMap<>()).computeIfAbsent(m.group(1), k -> new TreeSet<>()).add(segment);
          prefixesByName.computeIfAbsent(scope, k -> new TreeMap<>()).computeIfAbsent(m.group(2), k -> new TreeSet<>()).add(m.group(1));
        }
        if (depth == 2 && m.matches()) {
          topicPrefixes.computeIfAbsent(u.domain(), k -> new TreeMap<>()).computeIfAbsent(m.group(2), k -> new TreeSet<>()).add(m.group(1));
        }
        parent.append('/').append(segment);
      }
    }
    namesByPrefix.forEach((scope, byPrefix) -> byPrefix.forEach((prefix, names) -> {
      if (names.size() > 1) {
        run.error("AMBIGUOUS_ORDER", "under " + scope.substring(scope.indexOf('@') + 1) + " the directories " + names + " share the prefix " + prefix + ", so their order is undefined");
      }
    }));
    topicPrefixes.forEach((domain, byName) -> byName.forEach((name, prefixes) -> {
      if (prefixes.size() > 1) {
        run.error("TOPIC_PREFIX", "in " + domain + " the topic '" + name + "' has the prefixes " + prefixes + "; one topic keeps one prefix at every level");
      }
    }));

    // rows are listed in curriculum order: domain, level, topic, subtopic, unit
    Unit previous = null;
    for (Unit u : known) {
      if (previous != null && !invalid.contains(previous.id() + "@" + previous.line()) && !invalid.contains(u.id() + "@" + u.line())) {
        if (compareKeys(previous, u) > 0) {
          run.error("ORDER_MISMATCH", u.id() + " (line " + u.line() + ") is listed after " + previous.id() + " (line " + previous.line()
              + ") but sorts before it by directory prefixes; list rows in curriculum order");
        }
      }
      previous = u;
    }
  }

  private static String canonicalLevels(List<String> levels) {
    List<String> out = new ArrayList<>();
    for (int i = 0; i < levels.size(); i++) {
      out.add(String.format("%03d-%s", (i + 1) * 10, levels.get(i)));
    }
    return out.toString();
  }

  private static int compareKeys(Unit a, Unit b) {
    List<String> sa = List.of(a.domain(), a.level(), a.topic(), a.subtopic(), a.unit());
    List<String> sb = List.of(b.domain(), b.level(), b.topic(), b.subtopic(), b.unit());
    for (int i = 0; i < sa.size(); i++) {
      int c = Integer.compare(prefixOf(sa.get(i)), prefixOf(sb.get(i)));
      if (c != 0) {
        return c;
      }
    }
    return 0;
  }

  // ---- packages

  static boolean packageLegal(String pkg) {
    if (pkg.isEmpty()) {
      return false;
    }
    for (String segment : pkg.split("\\.", -1)) {
      if (!PACKAGE_SEGMENT.matcher(segment).matches() || JAVA_KEYWORDS.contains(segment)) {
        return false;
      }
    }
    return true;
  }

  private static void checkPackages(Run run) {
    Map<String, Domain> domains = run.domainByDir();
    for (Unit u : run.units) {
      Domain domain = domains.get(u.domain());
      if (!packageLegal(u.pkg())) {
        run.error("BAD_PACKAGE", u.id() + ": '" + u.pkg() + "' is not a legal Java package (lower-case segments of letters, digits and underscores, starting with a letter, no hyphens, no keywords)");
        continue;
      }
      if (domain == null || !packageLegal(domain.basePackage())) {
        continue;
      }
      List<String> segments = List.of(u.level(), u.topic(), u.subtopic(), u.unit());
      boolean parsable = true;
      for (String s : segments) {
        Matcher m = DIR.matcher(s);
        if (!m.matches() || !prefixOk(m.group(1)) || !DIR_NAME.matcher(m.group(2)).matches()) {
          parsable = false;
        }
      }
      if (!parsable) {
        continue; // the directory rules report this
      }
      String derived = domain.basePackage() + ".l" + digits(u.level()) + "_" + snake(u.level())
          + ".t" + digits(u.topic()) + "_" + snake(u.topic())
          + ".s" + digits(u.subtopic()) + "_" + snake(u.subtopic());
      String withUnit = derived + ".u" + digits(u.unit()) + "_" + snake(u.unit());
      if (!u.pkg().equals(derived) && !u.pkg().equals(withUnit)) {
        run.error("PACKAGE_MISMATCH", u.id() + ": the package must be " + derived + " (or " + withUnit + " when a subtopic holds several units), got: " + u.pkg());
      }
    }

    // two units of one module may not have equal or nested packages
    Map<String, List<Unit>> byModule = new LinkedHashMap<>();
    for (Unit u : run.units) {
      byModule.computeIfAbsent(u.module(), k -> new ArrayList<>()).add(u);
    }
    byModule.forEach((module, members) -> {
      for (Unit a : members) {
        for (Unit b : members) {
          if (a != b && !a.id().equals(b.id()) && b.pkg().startsWith(a.pkg() + ".")) {
            run.error("OVERLAPPING_PACKAGE", a.id() + " (" + a.pkg() + ") contains the package of " + b.id() + " (" + b.pkg() + "); learner tests could not be assigned to one unit");
          }
        }
      }
    });
  }

  private static String digits(String segment) {
    return String.format("%03d", prefixOf(segment));
  }

  private static String snake(String segment) {
    return nameOf(segment).replace('-', '_');
  }

  // ---- prerequisites

  private static void checkPrerequisites(Run run) {
    Map<String, Unit> byId = new LinkedHashMap<>();
    for (Unit u : run.units) {
      byId.putIfAbsent(u.id(), u);
    }
    Map<String, List<String>> edges = new LinkedHashMap<>();
    for (Unit u : run.units) {
      Set<String> seen = new HashSet<>();
      List<String> targets = new ArrayList<>();
      for (String p : u.prereqs()) {
        String where = u.id() + " (line " + u.line() + ") requires " + p + ": ";
        if (p.equals(u.id())) {
          run.error("SELF_PREREQ", where + "a unit cannot be its own prerequisite");
          continue;
        }
        if (!seen.add(p)) {
          run.error("DUP_PREREQ", where + "listed twice");
          continue;
        }
        Unit target = byId.get(p);
        if (target == null) {
          run.error("UNKNOWN_PREREQ", where + "no such unit in the blueprint");
          continue;
        }
        targets.add(p);
        if (u.batchKnown() && target.batchKnown() && target.batchNumber() > u.batchNumber()) {
          run.error("LATE_PREREQ", where + "it is built in batch " + target.batchNumber() + ", after this unit's batch " + u.batchNumber());
        }
        if (u.batchKnown() && target.batchKnown() && target.batchNumber() == u.batchNumber() && !u.tier().equals("existing")
            && !target.tier().equals("existing") && STREAMS.contains(u.stream()) && STREAMS.contains(target.stream()) && !target.stream().equals(u.stream())) {
          run.error("CROSS_STREAM_PREREQ", where + "both are built in batch " + u.batchNumber() + " but by different streams (" + target.stream() + " and " + u.stream()
              + "); the prerequisite could not be merged first, so move one of them to an earlier batch or the same stream");
        }
        if (u.tier().equals("core") && (target.tier().equals("stretch") || target.tier().equals("capstone"))) {
          run.error("CORE_DEPENDS_ON_STRETCH", where + "a core unit may not depend on a " + target.tier() + " unit, because dropping it would break the core");
        }
      }
      edges.put(u.id(), targets);
    }

    // cycles: depth-first search with three colours, deterministic in row order
    Map<String, Integer> colour = new HashMap<>();
    for (String start : edges.keySet()) {
      if (colour.getOrDefault(start, 0) == 0) {
        visit(run, start, edges, colour, new ArrayList<>());
      }
    }
  }

  private static void visit(Run run, String id, Map<String, List<String>> edges, Map<String, Integer> colour, List<String> path) {
    colour.put(id, 1);
    path.add(id);
    for (String next : edges.getOrDefault(id, List.of())) {
      int c = colour.getOrDefault(next, 0);
      if (c == 1) {
        List<String> cycle = new ArrayList<>(path.subList(path.indexOf(next), path.size()));
        cycle.add(next);
        run.error("CYCLE", "prerequisite cycle: " + String.join(" -> ", cycle) + " (each requires the next)");
      } else if (c == 0) {
        visit(run, next, edges, colour, path);
      }
    }
    path.remove(path.size() - 1);
    colour.put(id, 2);
  }

  // ---- counts

  private static void checkCounts(Run run) {
    Map<String, Domain> domains = run.domainByDir();
    Map<Integer, Integer> perBatch = new TreeMap<>();
    int core = 0;
    for (Unit u : run.units) {
      if (u.tier().equals("core") && u.batchKnown()) {
        core++;
        perBatch.merge(u.batchNumber(), 1, Integer::sum);
      }
    }
    if (core != run.options.expectCore()) {
      run.error("COUNT_CORE", "the blueprint has " + core + " core units, the plan commits to " + run.options.expectCore());
    }
    for (int i = 0; i < run.options.expectBatches().size(); i++) {
      int batch = FIRST_CORE_BATCH + i;
      int have = perBatch.getOrDefault(batch, 0);
      int want = run.options.expectBatches().get(i);
      if (have != want) {
        run.error("COUNT_BATCH", "batch " + batch + " has " + have + " core units, the plan's quota is " + want);
      }
    }
    Set<String> existing = run.units.stream().filter(u -> u.tier().equals("existing")).map(Unit::id).collect(Collectors.toCollection(TreeSet::new));
    if (!existing.equals(new TreeSet<>(run.options.expectExisting()))) {
      run.error("COUNT_EXISTING", "the existing units are " + existing + ", expected " + new TreeSet<>(run.options.expectExisting()));
    }
    for (Domain d : run.domains) {
      boolean hasCore = run.units.stream().anyMatch(u -> u.domain().equals(d.dir()) && u.tier().equals("core"));
      if (!hasCore) {
        run.error("NO_CORE_UNITS", "the domain " + d.dir() + " has no core unit; every domain needs at least one in v1.0");
      }
    }
  }

  // ---- files on disk

  private static Path unitFile(Run run, Unit u) {
    return run.options.repo().resolve("curriculum").resolve(u.domain()).resolve(u.level()).resolve(u.topic()).resolve(u.subtopic()).resolve(u.unit()).resolve("unit.yaml");
  }

  private static void checkOnDisk(Run run) {
    if (run.options.repo() == null) {
      return;
    }
    for (Unit u : run.units) {
      if (u.tier().equals("existing") && !Files.isRegularFile(unitFile(run, u))) {
        run.error("EXISTING_MISSING", u.id() + " is marked existing but " + run.options.repo().relativize(unitFile(run, u)) + " does not exist");
      }
    }
  }

  // ---- coverage files

  private static void checkCoverage(Run run) {
    Path dir = run.options.dir().resolve("coverage");
    Map<String, Unit> byId = new LinkedHashMap<>();
    run.units.forEach(u -> byId.putIfAbsent(u.id(), u));
    for (Domain d : run.domains) {
      Path file = dir.resolve(d.dir() + ".md");
      List<String> text;
      try {
        text = Files.readAllLines(file, StandardCharsets.UTF_8);
      } catch (IOException e) {
        run.error("COVERAGE_MISSING", "there is no coverage file coverage/" + d.dir() + ".md for the domain " + d.dir());
        continue;
      }
      Map<String, String> rows = new LinkedHashMap<>();
      for (String line : text) {
        if (!line.startsWith("|")) {
          continue;
        }
        List<String> cells = Arrays.stream(line.substring(1).split("\\|", -1)).map(String::strip).toList();
        if (cells.size() < 3 || !ID_SHAPE.matcher(cells.get(0)).matches()) {
          continue;
        }
        String id = cells.get(0);
        String status = cells.get(cells.size() - 2).isEmpty() ? cells.get(cells.size() - 1) : cells.get(cells.size() - 2);
        if (rows.putIfAbsent(id, status) != null) {
          run.error("COVERAGE_DUPLICATE", "coverage/" + d.dir() + ".md lists " + id + " more than once");
        }
      }
      for (Map.Entry<String, String> row : rows.entrySet()) {
        Unit u = byId.get(row.getKey());
        if (u == null) {
          run.error("COVERAGE_ORPHAN", "coverage/" + d.dir() + ".md has a row for " + row.getKey() + ", which is not in the blueprint");
          continue;
        }
        if (!u.domain().equals(d.dir())) {
          run.error("COVERAGE_ORPHAN", "coverage/" + d.dir() + ".md has a row for " + u.id() + ", which belongs to " + u.domain());
          continue;
        }
        String status = row.getValue();
        if (COVERAGE_STATUS_PREFIXES.stream().noneMatch(status::startsWith)) {
          run.error("COVERAGE_STATUS", u.id() + " has the status '" + status + "'; use one of " + COVERAGE_STATUS_PREFIXES);
        } else if (!status.startsWith("Planned") && run.options.repo() != null && !Files.isRegularFile(unitFile(run, u))) {
          run.error("COVERAGE_CLAIM", u.id() + " has the status '" + status + "' but its unit.yaml does not exist; only 'Planned' is true until the unit is authored");
        }
      }
      for (Unit u : run.units) {
        if (u.domain().equals(d.dir()) && !rows.containsKey(u.id())) {
          run.error("COVERAGE_MISSING", u.id() + " has no row in coverage/" + d.dir() + ".md");
        }
      }
    }
  }

  private static void checkDocument(Run run, Path file) {
    String text;
    try {
      text = Files.readString(file, StandardCharsets.UTF_8);
    } catch (IOException e) {
      run.error("DOC_UNLISTED", "blueprint/BLUEPRINT.md cannot be read, so no unit is listed in it");
      return;
    }
    for (Unit u : run.units) {
      Matcher m = Pattern.compile("(?<![A-Z0-9-])" + Pattern.quote(u.id()) + "(?![A-Z0-9-])").matcher(text);
      if (!m.find()) {
        run.error("DOC_UNLISTED", u.id() + " is in units.tsv but not listed in BLUEPRINT.md");
      }
    }
  }

  // ---- --show

  private static int show(List<String> args) throws UsageException {
    if (args.size() < 2) {
      throw new UsageException("--show needs a unit id");
    }
    String id = args.get(1);
    Options options;
    try {
      options = parse(args.subList(2, args.size()));
    } catch (IllegalArgumentException e) {
      throw new UsageException(e.getMessage());
    }
    Run run = new Run(options);
    boolean unitsRead = readUnits(run, options.dir().resolve("blueprint/units.tsv"));
    boolean domainsRead = readDomains(run, options.dir().resolve("blueprint/domains.tsv"));
    if (!unitsRead || !domainsRead) {
      run.findings.forEach(f -> System.err.println(f.line()));
      return 2;
    }
    Unit unit = run.units.stream().filter(u -> u.id().equals(id)).findFirst().orElse(null);
    if (unit == null) {
      System.err.println("blueprint-check: " + id + " is not in the blueprint");
      return 1;
    }
    Domain domain = run.domainByDir().get(unit.domain());
    Map<String, String> out = new LinkedHashMap<>();
    out.put("id", unit.id());
    out.put("title", unit.title());
    out.put("tier", unit.tier());
    out.put("batch", unit.batch());
    out.put("stream", unit.stream());
    out.put("domain", unit.domain());
    out.put("level", unit.level());
    out.put("topic", unit.topic());
    out.put("subtopic", unit.subtopic());
    out.put("unit", unit.unit());
    out.put("path", unit.path());
    out.put("package", unit.pkg());
    out.put("module", unit.module());
    out.put("artifact", domain == null ? "" : domain.artifact());
    out.put("domainName", domain == null ? "" : domain.name());
    out.put("prereqs", String.join(",", unit.prereqs()));
    out.put("objectives", String.join(" | ", unit.objectives()));
    out.put("competencies", String.join(",", unit.competencies()));
    out.put("effort", unit.effort());
    out.put("archetype", unit.archetype());
    out.put("patterns", String.join(",", unit.patterns()));
    out.put("spec", unit.spec());
    out.put("exercise", unit.exercise());
    out.put("needs", String.join(",", unit.needs()));
    out.forEach((k, v) -> System.out.println(k + "=" + v));
    return 0;
  }

  // ---- self-test

  private static final class CaseResult {
    final String name;
    final boolean passed;
    final String detail;

    CaseResult(String name, boolean passed, String detail) {
      this.name = name;
      this.passed = passed;
      this.detail = detail;
    }
  }

  static int selfTest(List<String> args) throws UsageException {
    if (args.isEmpty()) {
      throw new UsageException("--self-test needs the fixtures directory");
    }
    Path fixtures = Path.of(args.get(0));
    Path repo = null;
    Path loader = null;
    for (int i = 1; i < args.size(); i++) {
      switch (args.get(i)) {
        case "--repo" -> repo = Path.of(value(args, ++i, "--repo"));
        case "--loader" -> loader = Path.of(value(args, ++i, "--loader"));
        default -> throw new UsageException("unknown option " + args.get(i));
      }
    }
    if (loader == null && repo != null) {
      loader = repo.resolve("tooling/lab-curriculum/src/main/java/com/interviewlab/lab/curriculum/validate/CurriculumValidator.java");
    }
    if (loader == null) {
      throw new UsageException("--self-test needs --repo or --loader, to read the loader's vocabulary");
    }
    Path valid = fixtures.resolve("valid");
    Path cases = fixtures.resolve("cases");
    if (!Files.isDirectory(valid) || !Files.isDirectory(cases)) {
      throw new UsageException("the fixtures directory needs valid/ and cases/: " + fixtures);
    }

    List<CaseResult> results = new ArrayList<>();
    Set<String> covered = new TreeSet<>();
    Path work = null;
    try {
      work = Files.createTempDirectory("blueprint-selftest");
      results.add(runCase(valid, null, work, loader, "valid", covered));
      List<Path> caseDirs;
      try (Stream<Path> s = Files.list(cases)) {
        caseDirs = s.filter(Files::isDirectory).sorted(Comparator.comparing(p -> p.getFileName().toString())).toList();
      }
      for (Path c : caseDirs) {
        results.add(runCase(valid, c, work, loader, c.getFileName().toString(), covered));
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } finally {
      if (work != null) {
        deleteTree(work);
      }
    }

    int failed = 0;
    for (CaseResult r : results) {
      System.out.println((r.passed ? "ok   " : "FAIL ") + r.name + (r.detail.isEmpty() ? "" : "  " + r.detail));
      if (!r.passed) {
        failed++;
      }
    }
    List<String> uncovered = RULES.stream().filter(r -> !covered.contains(r)).toList();
    for (String rule : uncovered) {
      System.out.println("FAIL rule " + rule + " has no fixture that expects it");
      failed++;
    }
    System.out.println("self-test: " + results.size() + " fixtures (1 valid, " + (results.size() - 1) + " defective), "
        + (results.size() - failed + uncovered.size()) + " as expected, " + failed + " problem(s); "
        + (RULES.size() - uncovered.size()) + " of " + RULES.size() + " rules covered by a fixture");
    return failed == 0 ? 0 : 1;
  }

  private static CaseResult runCase(Path valid, Path caseDir, Path work, Path loader, String name, Set<String> covered) throws IOException {
    Path root = work.resolve(name);
    copyTree(valid, root);
    Set<String> expected = new TreeSet<>();
    Map<String, List<String>> needles = new HashMap<>();
    List<String> extra = new ArrayList<>();
    if (caseDir != null) {
      copyTree(caseDir, root);
      Files.deleteIfExists(root.resolve("expect"));
      Files.deleteIfExists(root.resolve("args"));
      Files.deleteIfExists(root.resolve("delete"));
      Path deleteFile = caseDir.resolve("delete");
      if (Files.isRegularFile(deleteFile)) {
        for (String line : Files.readAllLines(deleteFile)) {
          if (!line.isBlank()) {
            Files.deleteIfExists(root.resolve(line.strip()));
          }
        }
      }
      for (String line : Files.readAllLines(caseDir.resolve("expect"))) {
        if (!line.isBlank()) {
          String[] parts = line.strip().split(" ", 3);
          String key = parts[0] + " " + parts[1];
          expected.add(key);
          covered.add(parts[1]);
          if (parts.length == 3) {
            needles.computeIfAbsent(key, k -> new ArrayList<>()).add(parts[2]);
          }
        }
      }
      Path argsFile = caseDir.resolve("args");
      if (Files.isRegularFile(argsFile)) {
        for (String line : Files.readAllLines(argsFile)) {
          extra.addAll(Arrays.stream(line.strip().split("\\s+")).filter(s -> !s.isEmpty()).toList());
        }
      }
      // the case directory itself holds the overlay: remove the bookkeeping files copied above
    }
    List<String> args = new ArrayList<>(List.of("--dir", root.toString(), "--repo", root.toString(), "--loader", loader.toString(),
        "--expect-core", "6", "--expect-batches", "3,2,1", "--expect-existing", "DS-ARRAY-001"));
    for (String token : extra) {
      args.add(token.replace("@ROOT@", root.toString()).replace("@LOADER@", loader.toString()));
    }
    Result result;
    try {
      result = run(args);
    } catch (UsageException e) {
      return new CaseResult(name, false, "usage error: " + e.getMessage());
    } catch (RuntimeException e) {
      return new CaseResult(name, false, "the checker crashed: " + e);
    }
    Set<String> actual = result.findings().stream().map(Finding::key).collect(Collectors.toCollection(TreeSet::new));
    boolean hasError = result.findings().stream().anyMatch(f -> f.severity() == Severity.ERROR);
    List<String> problems = new ArrayList<>();
    if (!actual.equals(expected)) {
      problems.add("expected " + expected + " but found " + actual + " " + result.findings().stream().map(Finding::line).toList());
    }
    needles.forEach((key, texts) -> {
      for (String text : texts) {
        if (result.findings().stream().noneMatch(f -> f.key().equals(key) && f.message().contains(text))) {
          problems.add("no " + key + " finding mentions '" + text + "'");
        }
      }
    });
    if (hasError != (result.exit() == 1)) {
      problems.add("exit code " + result.exit() + " does not match the findings");
    }
    return new CaseResult(name, problems.isEmpty(), problems.isEmpty() ? (expected.isEmpty() ? "passes with no findings" : "reports " + expected) : String.join("; ", problems));
  }

  private static void copyTree(Path from, Path to) throws IOException {
    try (Stream<Path> walk = Files.walk(from)) {
      for (Path p : (Iterable<Path>) walk::iterator) {
        Path target = to.resolve(from.relativize(p).toString());
        if (Files.isDirectory(p)) {
          Files.createDirectories(target);
        } else {
          Files.createDirectories(target.getParent());
          Files.copy(p, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
      }
    }
  }

  private static void deleteTree(Path root) {
    try (Stream<Path> walk = Files.walk(root)) {
      walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
    } catch (IOException e) {
      // best effort: it is a temporary directory
    }
  }
}

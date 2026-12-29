package com.interviewlab.lab.curriculum.validate;

import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.model.VerificationSpec;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * The CI mutation gate (G2, OD-005): reads a PIT report ({@code mutations.xml} or {@code
 * mutations.csv}) and fails when a unit's mutation score is below the threshold its {@code
 * verification.yaml} records. Run by {@code tooling/scripts/mutation-check.sh}; the PIT run itself
 * happens in CI because PIT cannot bind a loopback socket on every machine.
 *
 * <p>How a score is computed, and why:
 *
 * <ul>
 *   <li><b>Which mutants belong to a unit.</b> Those in a class that has a source file in the unit's
 *       reference overlay, under the unit's starter package (nested, inner and anonymous classes
 *       included, by the {@code Name$...} prefix). Test classes share the package with the starters
 *       and are never in the overlay, so a mutant in a test class never counts, and a class of
 *       another unit never counts for this one.
 *   <li><b>Detected</b> is {@code KILLED}, {@code TIMED_OUT} (a mutant that never ends is caught, as
 *       PIT counts it), and {@code MEMORY_ERROR}. {@code SURVIVED} and {@code NO_COVERAGE} are not
 *       detected. {@code NON_VIABLE} mutants (code that does not load) cannot be tested and are left
 *       out of both sides.
 *   <li><b>Score</b> is {@code 100 * detected / counted}, compared with the threshold in exact
 *       decimal arithmetic, so a score a hair under the threshold fails.
 *   <li><b>No silent pass.</b> A missing, empty or malformed report (a report PIT did not finish
 *       writing has no closing tag and does not parse), a unit with no
 *       mutants in the report, a mutant PIT did not finish ({@code RUN_ERROR}, {@code NOT_STARTED},
 *       {@code STARTED}), a unit with no threshold, and a unit with no overlay classes are all
 *       problems, not passes.
 * </ul>
 *
 * Exit codes: 0 every unit meets its threshold; 1 usage; 2 at least one unit is below its
 * threshold; 3 the gate could not decide (a problem above), which is a failure too.
 */
public final class MutationCheck {

  /** The status PIT gives one mutant. */
  public enum Status {
    KILLED(true),
    TIMED_OUT(true),
    MEMORY_ERROR(true),
    SURVIVED(false),
    NO_COVERAGE(false),
    NON_VIABLE(false),
    RUN_ERROR(false),
    NOT_STARTED(false),
    STARTED(false);

    private final boolean detected;

    Status(boolean detected) {
      this.detected = detected;
    }

    /** True when the tests caught the mutant. */
    public boolean detected() {
      return detected;
    }

    boolean unfinished() {
      return this == RUN_ERROR || this == NOT_STARTED || this == STARTED;
    }
  }

  /** One mutant of a PIT report. */
  public record Mutant(String className, String method, int line, String mutator, Status status) {}

  /**
   * The parsed report. The {@code partial} attribute of PIT's XML header is deliberately not read: PIT
   * writes it from a field called {@code partialCoverage}, which describes the line-coverage data
   * (collected for the mutated classes only), and it is {@code "true"} on a complete run. Reading it as
   * "some mutants are missing" failed the first real CI run (run 52539907463) on a report that held all
   * 36 mutants PIT generated.
   */
  public record Report(List<Mutant> mutants) {
    public Report {
      mutants = List.copyOf(mutants);
    }
  }

  /** The score of one unit against its threshold. */
  public record UnitResult(
      String unitId,
      BigDecimal threshold,
      int detected,
      int counted,
      int survived,
      int noCoverage,
      int nonViable,
      List<Mutant> undetected) {

    public UnitResult {
      undetected = List.copyOf(undetected);
    }

    /** The score in percent, to two decimal places, for display. */
    public BigDecimal score() {
      return counted == 0 ? BigDecimal.ZERO : BigDecimal.valueOf(detected).multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(counted), 2, RoundingMode.HALF_UP);
    }

    /** True when {@code detected / counted >= threshold / 100}, in exact arithmetic. */
    public boolean met() {
      return counted > 0 && BigDecimal.valueOf(detected).multiply(BigDecimal.valueOf(100)).compareTo(threshold.multiply(BigDecimal.valueOf(counted))) >= 0;
    }
  }

  /** What the gate decided: a result per unit, and the problems that stopped it deciding. */
  public record Outcome(List<UnitResult> results, List<String> problems, int ignoredMutants) {
    public Outcome {
      results = List.copyOf(results);
      problems = List.copyOf(problems);
    }

    public int exitCode() {
      if (!problems.isEmpty()) {
        return 3;
      }
      return results.stream().allMatch(UnitResult::met) ? 0 : 2;
    }
  }

  private static final ObjectMapper YAML =
      YAMLMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
  private static final int MAX_LISTED = 20;

  private MutationCheck() {}

  // ---- reading a report

  /** Reads {@code mutations.xml} or {@code mutations.csv}, chosen by the file name's extension. */
  public static Report readReport(Path file) throws IOException {
    if (!Files.isRegularFile(file)) {
      throw new IOException("there is no PIT report at " + file);
    }
    String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
    if (name.endsWith(".xml")) {
      return parseXml(file);
    }
    if (name.endsWith(".csv")) {
      return parseCsv(file);
    }
    throw new IOException("the PIT report " + file.getFileName() + " is neither .xml nor .csv");
  }

  private static Report parseXml(Path file) throws IOException {
    Document document;
    try (InputStream in = Files.newInputStream(file)) {
      DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
      factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
      factory.setXIncludeAware(false);
      factory.setExpandEntityReferences(false);
      document = factory.newDocumentBuilder().parse(in);
    } catch (ParserConfigurationException | SAXException e) {
      throw new IOException("the PIT report " + file.getFileName() + " is not well-formed XML: " + e.getMessage(), e);
    }
    Element root = document.getDocumentElement();
    if (!"mutations".equals(root.getTagName())) {
      throw new IOException("the PIT report " + file.getFileName() + " does not start with <mutations>, so it is not a PIT XML report");
    }
    List<Mutant> mutants = new ArrayList<>();
    NodeList nodes = root.getChildNodes();
    for (int i = 0; i < nodes.getLength(); i++) {
      Node node = nodes.item(i);
      if (node instanceof Element mutation && "mutation".equals(mutation.getTagName())) {
        mutants.add(
            new Mutant(
                text(mutation, "mutatedClass"),
                text(mutation, "mutatedMethod"),
                lineOf(text(mutation, "lineNumber"), file),
                text(mutation, "mutator"),
                statusOf(mutation.getAttribute("status"), file)));
      }
    }
    return new Report(mutants);
  }

  private static String text(Element mutation, String tag) {
    NodeList found = mutation.getElementsByTagName(tag);
    return found.getLength() == 0 ? "" : found.item(0).getTextContent().strip();
  }

  private static Report parseCsv(Path file) throws IOException {
    List<Mutant> mutants = new ArrayList<>();
    int lineNo = 0;
    for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
      lineNo++;
      if (line.isBlank()) {
        continue;
      }
      // PIT writes: source file, class, mutator, method, line, status, killing test. The killing
      // test is last and is CSV-escaped, so only the first six columns are read.
      List<String> columns = splitCsv(line, 6);
      if (columns.size() < 6) {
        throw new IOException("line " + lineNo + " of the PIT report " + file.getFileName() + " has " + columns.size() + " columns, expected at least 6");
      }
      mutants.add(new Mutant(columns.get(1), columns.get(3), lineOf(columns.get(4), file), columns.get(2), statusOf(columns.get(5), file)));
    }
    return new Report(mutants);
  }

  /** The first {@code limit} comma-separated fields of a line, honouring double quotes. */
  static List<String> splitCsv(String line, int limit) {
    List<String> fields = new ArrayList<>();
    StringBuilder current = new StringBuilder();
    boolean quoted = false;
    for (int i = 0; i < line.length() && fields.size() < limit; i++) {
      char c = line.charAt(i);
      if (quoted) {
        if (c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
          current.append('"');
          i++;
        } else if (c == '"') {
          quoted = false;
        } else {
          current.append(c);
        }
      } else if (c == '"') {
        quoted = true;
      } else if (c == ',') {
        fields.add(current.toString().strip());
        current.setLength(0);
      } else {
        current.append(c);
      }
    }
    if (fields.size() < limit) {
      fields.add(current.toString().strip());
    }
    return fields;
  }

  private static int lineOf(String text, Path file) throws IOException {
    try {
      return Integer.parseInt(text.strip());
    } catch (NumberFormatException e) {
      throw new IOException("the PIT report " + file.getFileName() + " has a line number that is not a number: '" + text + "'");
    }
  }

  private static Status statusOf(String text, Path file) throws IOException {
    try {
      return Status.valueOf(text.strip());
    } catch (IllegalArgumentException e) {
      throw new IOException("the PIT report " + file.getFileName() + " has a mutant with the unknown status '" + text + "'");
    }
  }

  // ---- scoring

  /**
   * Scores every unit of {@code module} that has a mutation threshold. {@code onlyUnits}, when not
   * empty, restricts the check to those unit ids (the script's self-test uses it).
   */
  public static Outcome evaluate(Path repoRoot, String module, Report report, Set<String> onlyUnits) throws IOException {
    List<String> problems = new ArrayList<>();
    List<UnitResult> results = new ArrayList<>();
    if (report.mutants().isEmpty()) {
      problems.add("the PIT report holds no mutants at all: PIT analysed nothing (check targetClasses and that the tests ran)");
    }
    UnitLoader.Loaded loaded = UnitLoader.load(repoRoot.resolve("curriculum"));
    loaded.violations().forEach(v -> problems.add("unreadable unit " + v.file() + ": " + v.message()));
    List<Mutant> claimed = new ArrayList<>();
    List<String> unknown = new ArrayList<>(onlyUnits);
    for (LoadedUnit unit : loaded.units()) {
      UnitMetadata m = unit.metadata();
      if (m.starter() == null || !module.equals(moduleOf(m.starter().mainRoot())) || (!onlyUnits.isEmpty() && !onlyUnits.contains(m.id()))) {
        continue;
      }
      unknown.remove(m.id());
      scoreUnit(repoRoot, unit, report, claimed, results, problems);
    }
    if (!unknown.isEmpty()) {
      problems.add("no unit of module " + module + " has the id " + String.join(", ", unknown));
    }
    if (results.isEmpty() && problems.isEmpty()) {
      problems.add("module " + module + " has no unit with a mutation threshold, so there is nothing to enforce");
    }
    int ignored = (int) report.mutants().stream().filter(mu -> !claimed.contains(mu)).count();
    return new Outcome(results, problems, ignored);
  }

  private static void scoreUnit(Path repoRoot, LoadedUnit unit, Report report, List<Mutant> claimed, List<UnitResult> results, List<String> problems) throws IOException {
    UnitMetadata m = unit.metadata();
    Path spec = unit.unitDir().resolve("verification.yaml");
    if (!Files.isRegularFile(spec)) {
      problems.add(m.id() + " has no verification.yaml, so it has no mutation threshold");
      return;
    }
    VerificationSpec.Mutation mutation;
    try {
      mutation = YAML.readValue(spec.toFile(), VerificationSpec.class).mutation();
    } catch (JacksonException e) {
      problems.add(m.id() + ": verification.yaml cannot be read: " + e.getOriginalMessage());
      return;
    }
    if (mutation == null || mutation.threshold() == null) {
      problems.add(m.id() + " records no mutation threshold in its verification.yaml");
      return;
    }
    if (!(mutation.threshold() > 0 && mutation.threshold() <= 100)) {
      problems.add(m.id() + " records the mutation threshold " + mutation.threshold() + ", which is not above 0 and at most 100");
      return;
    }
    List<String> classes = overlayClasses(repoRoot, m);
    if (classes.isEmpty()) {
      problems.add(m.id() + " has no reference-overlay classes under " + m.starter().packageName() + ", so there is nothing PIT could mutate for it");
      return;
    }
    List<Mutant> mine = report.mutants().stream().filter(mu -> belongsTo(mu.className(), classes)).toList();
    claimed.addAll(mine);
    int unfinished = (int) mine.stream().filter(mu -> mu.status().unfinished()).count();
    if (unfinished > 0) {
      problems.add(m.id() + ": PIT did not finish analysing " + unfinished + " mutant(s) (RUN_ERROR, NOT_STARTED, or STARTED), so its score cannot be trusted");
    }
    int nonViable = (int) mine.stream().filter(mu -> mu.status() == Status.NON_VIABLE).count();
    List<Mutant> counted = mine.stream().filter(mu -> mu.status() != Status.NON_VIABLE).toList();
    if (counted.isEmpty()) {
      problems.add(m.id() + ": the PIT report holds no mutant of its classes (" + String.join(", ", classes.stream().limit(3).toList()) + (classes.size() > 3 ? ", ..." : "") + "), so nothing is verified");
      return;
    }
    int detected = (int) counted.stream().filter(mu -> mu.status().detected()).count();
    int survived = (int) counted.stream().filter(mu -> mu.status() == Status.SURVIVED).count();
    int noCoverage = (int) counted.stream().filter(mu -> mu.status() == Status.NO_COVERAGE).count();
    List<Mutant> undetected = counted.stream().filter(mu -> !mu.status().detected()).toList();
    results.add(new UnitResult(m.id(), BigDecimal.valueOf(mutation.threshold()), detected, counted.size(), survived, noCoverage, nonViable, undetected));
  }

  /** The binary names of the top-level classes the unit's reference overlay defines under its package. */
  static List<String> overlayClasses(Path repoRoot, UnitMetadata m) throws IOException {
    if (m.reference() == null || m.reference().overlay() == null || m.starter().packageName() == null) {
      return List.of();
    }
    Path packageDir = repoRoot.resolve(m.reference().overlay()).resolve(m.starter().packageName().replace('.', '/'));
    if (!Files.isDirectory(packageDir)) {
      return List.of();
    }
    Path overlayRoot = repoRoot.resolve(m.reference().overlay());
    try (Stream<Path> files = Files.walk(packageDir)) {
      return files
          .filter(p -> p.getFileName().toString().endsWith(".java") && !p.getFileName().toString().equals("package-info.java") && !p.getFileName().toString().equals("module-info.java"))
          .map(p -> overlayRoot.relativize(p).toString().replace('/', '.').replace('\\', '.'))
          .map(n -> n.substring(0, n.length() - ".java".length()))
          .sorted()
          .toList();
    }
  }

  /** True for the class itself and for its nested, inner, and anonymous classes. */
  static boolean belongsTo(String mutatedClass, List<String> overlayClasses) {
    for (String name : overlayClasses) {
      if (mutatedClass.equals(name) || mutatedClass.startsWith(name + "$")) {
        return true;
      }
    }
    return false;
  }

  private static String moduleOf(String mainRoot) {
    if (mainRoot == null) {
      return "";
    }
    String[] parts = mainRoot.split("/");
    return parts.length >= 2 && parts[0].equals("modules") ? parts[1] : "";
  }

  // ---- command line

  /**
   * {@code MutationCheck <repoRoot> <module> <report> [--units ID,ID]}. Prints the effective
   * thresholds first, then one line per unit and the mutants that were not detected.
   */
  public static int run(String[] args, PrintStream out, PrintStream err) {
    List<String> rest = new ArrayList<>(Arrays.asList(args));
    Set<String> only = new TreeSet<>();
    int flag = rest.indexOf("--units");
    if (flag >= 0) {
      if (flag + 1 >= rest.size()) {
        err.println("usage: MutationCheck <repoRoot> <module> <mutations.xml|mutations.csv> [--units ID,ID]");
        return 1;
      }
      Arrays.stream(rest.get(flag + 1).split(",")).map(String::strip).filter(s -> !s.isEmpty()).forEach(only::add);
      rest.remove(flag + 1);
      rest.remove(flag);
    }
    if (rest.size() != 3) {
      err.println("usage: MutationCheck <repoRoot> <module> <mutations.xml|mutations.csv> [--units ID,ID]");
      return 1;
    }
    Path repoRoot = Path.of(rest.get(0));
    String module = rest.get(1);
    Path reportFile = Path.of(rest.get(2));
    out.println("mutation gate: module " + module + ", report " + reportFile.getFileName());
    Report report;
    try {
      report = readReport(reportFile);
    } catch (IOException e) {
      err.println("FAIL: " + e.getMessage());
      return 3;
    }
    out.println("mutants in the report: " + report.mutants().size());
    Outcome outcome;
    try {
      outcome = evaluate(repoRoot, module, report, only);
    } catch (IOException e) {
      err.println("FAIL: " + e.getMessage());
      return 3;
    }
    for (UnitResult r : outcome.results()) {
      out.println(
          String.format(
              Locale.ROOT,
              "%-14s %6s%%  (%d of %d detected: %d survived, %d without coverage%s)  threshold %s%%  %s",
              r.unitId(),
              r.score().toPlainString(),
              r.detected(),
              r.counted(),
              r.survived(),
              r.noCoverage(),
              r.nonViable() > 0 ? ", " + r.nonViable() + " non-viable left out" : "",
              r.threshold().stripTrailingZeros().toPlainString(),
              r.met() ? "OK" : "BELOW THRESHOLD"));
      if (!r.met()) {
        r.undetected().stream().limit(MAX_LISTED).forEach(mu -> out.println("    " + mu.status() + " " + mu.className() + "." + mu.method() + ":" + mu.line() + " " + shortName(mu.mutator())));
        if (r.undetected().size() > MAX_LISTED) {
          out.println("    ... " + (r.undetected().size() - MAX_LISTED) + " more; the full list is in the PIT report");
        }
      }
    }
    if (outcome.ignoredMutants() > 0) {
      out.println("note: " + outcome.ignoredMutants() + " mutant(s) are in classes of no checked unit and were not scored");
    }
    for (String problem : outcome.problems()) {
      err.println("PROBLEM: " + problem);
    }
    int code = outcome.exitCode();
    if (code == 0) {
      out.println("mutation gate passed");
    } else if (code == 2) {
      err.println("FAIL: " + outcome.results().stream().filter(r -> !r.met()).count() + " unit(s) are below their mutation threshold: strengthen the tests, or document the equivalent mutants and lower the threshold with a justification");
    } else {
      err.println("FAIL: the mutation gate could not decide (see the problems above); that is a failure, not a pass");
    }
    return code;
  }

  private static String shortName(String mutator) {
    int dot = mutator.lastIndexOf('.');
    return dot < 0 ? mutator : mutator.substring(dot + 1);
  }

  public static void main(String[] args) {
    System.exit(run(args, System.out, System.err));
  }
}

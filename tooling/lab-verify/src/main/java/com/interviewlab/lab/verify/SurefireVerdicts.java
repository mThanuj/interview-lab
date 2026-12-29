package com.interviewlab.lab.verify;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Classifies one exercise from the Surefire XML reports of one verification run.
 *
 * <p>Trust checks come first. A report counts only if its {@code lab.run.id} property equals the
 * request's run id; reports from other runs are ignored. A counted report must also carry the
 * expected {@code lab.verification.mode} and {@code lab.main.source.directory}, and its test case
 * count must match the suite's declared count (which only detects a damaged report: a filtered run
 * declares exactly the subset it ran). Maven's exit code must agree with the test results.
 *
 * <p>Then the scope is checked method by method (Independent Review 002, F-007). Every {@link
 * ExpectedTest} in the request must appear in the reports with the right number of cases: exactly
 * one for an ordinary test, exactly the repetitions for {@code @RepeatedTest(n)}, and a gap-free
 * sequence of at least one for tests whose invocation count is only known at run time. A missing
 * method, a duplicate case that could stand in for a missing one, or a repeated test with
 * repetitions missing makes the verdict {@link Verdict#UNVERIFIED}. Any failed trust check does the
 * same.
 *
 * <p>Then the counted test cases of the required and additional classes are classified: a failure
 * mentioning {@code NotImplementedYet} is incomplete, any other failure is incorrect, a skipped test
 * is incomplete.
 */
public final class SurefireVerdicts {

  public static final String RUN_ID_PROPERTY = "lab.run.id";
  public static final String MODE_PROPERTY = "lab.verification.mode";
  public static final String SOURCES_PROPERTY = "lab.main.source.directory";
  private static final String NOT_IMPLEMENTED = "NotImplementedYet";

  private SurefireVerdicts() {}

  public static VerdictReport classify(VerificationRequest request) throws IOException {
    List<String> problems = new ArrayList<>();
    if (request.requiredTests().isEmpty()) {
      problems.add("no required tests were given, so nothing can establish completion");
    }
    Set<String> counted = new HashSet<>(request.requiredClasses());
    counted.addAll(request.additionalClasses());
    // Only a planned property is read for a jqwik summary: nobody else's output is parsed for one.
    Set<String> plannedProperties = new HashSet<>();
    for (ExpectedTest planned : request.requiredTests()) {
      if (planned.kind() == ExpectedTest.Kind.PROPERTY) {
        plannedProperties.add(planned.id());
      }
    }

    int ignored = 0;
    // class -> method -> the report cases for that method, in the order read
    Map<String, Map<String, List<CaseName>>> cases = new HashMap<>();
    int passed = 0;
    int incomplete = 0;
    int incorrect = 0;
    int skipped = 0;
    int timedOut = 0;
    List<TestFinding> findings = new ArrayList<>();

    for (Path file : reports(request.reportsDir())) {
      Document document;
      try {
        document = parse(file);
      } catch (IOException e) {
        problems.add("unreadable report " + file.getFileName() + ": " + rootMessage(e));
        continue;
      }
      Element suite = document.getDocumentElement();
      if (!"testsuite".equals(suite.getTagName())) {
        continue;
      }
      Map<String, String> properties = properties(suite);
      if (!request.runId().equals(properties.get(RUN_ID_PROPERTY))) {
        ignored++;
        continue;
      }
      String name = file.getFileName().toString();
      String mode = properties.get(MODE_PROPERTY);
      if (!request.mode().equals(mode)) {
        problems.add(name + " was produced in mode " + mode + ", expected " + request.mode());
      }
      String sources = properties.get(SOURCES_PROPERTY);
      if (request.mainSourceDirectory() != null
          && !samePath(request.mainSourceDirectory(), sources)) {
        problems.add(name + " was compiled from " + sources + ", expected " + request.mainSourceDirectory());
      }
      List<Element> testcases = children(suite, "testcase");
      String declared = suite.getAttribute("tests");
      if (declared.isEmpty() || !declared.equals(Integer.toString(testcases.size()))) {
        problems.add(name + " declares " + declared + " tests but contains " + testcases.size() + " (partial report)");
      }
      for (Element testcase : testcases) {
        String className = testcase.getAttribute("classname");
        if (!counted.contains(className) && !nestedInOwned(className, request.additionalClasses())) {
          continue;
        }
        CaseName caseName = CaseName.parse(testcase.getAttribute("name"));
        Element failure = firstChild(testcase, "failure", "error");
        JqwikReport jqwik = null;
        if (plannedProperties.contains(className + "#" + caseName.method())) {
          Element out = firstChild(testcase, "system-out");
          jqwik = JqwikReport.parse(out == null ? "" : out.getTextContent());
          caseName = caseName.withProperty(jqwik, failure == null && firstChild(testcase, "skipped") == null);
        }
        cases
            .computeIfAbsent(className, k -> new HashMap<>())
            .computeIfAbsent(caseName.method(), k -> new ArrayList<>())
            .add(caseName);
        if (failure != null && isJUnitTimeout(failure)) {
          timedOut++;
          findings.add(finding(TestFinding.Kind.TIMEOUT, className, testcase, failure));
        } else if (failure != null) {
          boolean stub = mentionsNotImplemented(failure);
          if (stub) {
            incomplete++;
          } else {
            incorrect++;
          }
          TestFinding found = finding(stub ? TestFinding.Kind.INCOMPLETE : TestFinding.Kind.INCORRECT, className, testcase, failure);
          if (jqwik != null && !stub) {
            found = found.withProperty(jqwik.seed(), jqwik.counterexample());
          }
          findings.add(found);
        } else if (firstChild(testcase, "skipped") != null) {
          skipped++;
          findings.add(
              new TestFinding(
                  TestFinding.Kind.SKIPPED, className, testcase.getAttribute("name"), "",
                  firstChild(testcase, "skipped").getAttribute("message"), "", ""));
        } else {
          passed++;
        }
      }
    }

    List<String> caveats = new ArrayList<>();
    Termination termination = request.termination();
    List<String> scopeProblems = new ArrayList<>();
    checkScope(request.requiredTests(), cases, scopeProblems, caveats);
    if (termination.normal()) {
      problems.addAll(scopeProblems);
    } else {
      // A stopped run leaves whole classes unreported; one line naming them says more than a line per test.
      scopeProblems.stream().filter(p -> !p.endsWith(DID_NOT_RUN)).forEach(problems::add);
      problems.add(stoppedMessage(termination));
      unfinishedClasses(request.requiredTests(), cases).ifPresent(problems::add);
    }
    if (timedOut > 0) {
      problems.add(
          timedOut + " test(s) timed out: JUnit stopped them after their time limit. A timeout means the check could not"
              + " finish (an endless loop, a missing base case, a blocked thread, or a slow machine), so this is not a verdict on"
              + " whether the code is correct");
    }
    int failing = incomplete + incorrect;
    if (termination.normal() && request.mavenExitCode().isPresent()) {
      int exit = request.mavenExitCode().getAsInt();
      if (exit != 0 && failing == 0 && timedOut == 0) {
        problems.add("Maven exited with " + exit + " but no counted test failed: a build, compilation, or environment failure");
      } else if (exit == 0 && (failing > 0 || timedOut > 0)) {
        List<String> disagreeing = new ArrayList<>();
        if (failing > 0) {
          disagreeing.add(failing + " counted tests failed");
        }
        if (timedOut > 0) {
          disagreeing.add(timedOut + " test(s) timed out");
        }
        problems.add("Maven succeeded although " + String.join(" and ", disagreeing) + ": the reports and the build disagree");
      }
    }
    if (problems.isEmpty() && passed + failing + skipped + timedOut == 0) {
      problems.add("no counted test ran");
    }

    Verdict verdict;
    if (!problems.isEmpty()) {
      verdict = Verdict.UNVERIFIED;
    } else if (incorrect > 0) {
      verdict = Verdict.INCORRECT;
    } else if (incomplete > 0 || skipped > 0) {
      verdict = Verdict.INCOMPLETE;
    } else {
      verdict = Verdict.COMPLETE;
    }
    findings.sort(
        java.util.Comparator.comparing(TestFinding::className)
            .thenComparing(TestFinding::testName)
            .thenComparing(TestFinding::kind));
    int shown = Math.min(findings.size(), VerdictReport.MAX_FINDINGS);
    return new VerdictReport(
        verdict, passed, incomplete, incorrect, skipped, ignored, problems, caveats, request.runId(), request.scope(),
        findings.subList(0, shown), findings.size() - shown, timedOut, termination);
  }

  private static final String DID_NOT_RUN = " did not run in this run";
  /** Test classes named in the "did not finish" problem; the rest are counted. */
  private static final int MAX_UNFINISHED_LISTED = 10;
  private static final Pattern JUNIT_TIMEOUT_MESSAGE = Pattern.compile("^[\\w$.<>\\[\\]]+\\([^)]*\\) timed out after \\d+(?:\\.\\d+)? \\w+.*", Pattern.DOTALL);

  /** JUnit's own per-test timeout: a {@code TimeoutException} saying {@code method() timed out after n seconds}. */
  private static boolean isJUnitTimeout(Element failure) {
    String type = failure.getAttribute("type");
    return (type.equals("java.util.concurrent.TimeoutException") || type.endsWith(".TimeoutException"))
        && JUNIT_TIMEOUT_MESSAGE.matcher(failure.getAttribute("message").strip()).matches();
  }

  private static String stoppedMessage(Termination termination) {
    String detail = termination.detail().isEmpty() ? "" : " (" + termination.detail() + ")";
    return switch (termination.kind()) {
      case TIMED_OUT -> "the build was stopped because it exceeded its time budget" + detail
          + ": this is not a verdict on whether the code is correct";
      case CANCELLED -> "the verification was cancelled" + detail + ": nothing was concluded";
      case NORMAL -> "";
    };
  }

  /** The required test classes with at least one required test that never reported, in plan order. */
  private static java.util.Optional<String> unfinishedClasses(
      List<ExpectedTest> required, Map<String, Map<String, List<CaseName>>> cases) {
    java.util.LinkedHashSet<String> unfinished = new java.util.LinkedHashSet<>();
    for (ExpectedTest test : required) {
      if (cases.getOrDefault(test.className(), Map.of()).getOrDefault(test.method(), List.of()).isEmpty()) {
        unfinished.add(test.className());
      }
    }
    if (unfinished.isEmpty()) {
      return java.util.Optional.empty();
    }
    List<String> listed = unfinished.stream().limit(MAX_UNFINISHED_LISTED).toList();
    int more = unfinished.size() - listed.size();
    return java.util.Optional.of(
        unfinished.size() + " test class(es) did not finish: " + String.join(", ", listed) + (more > 0 ? " and " + more + " more" : ""));
  }

  /** Frames scanned in a stack trace before giving up, so a huge trace costs a bounded amount of work. */
  private static final int MAX_TRACE_LINES = 400;

  private static final Pattern FRAME =
      Pattern.compile("^\\s*at\\s+(?:[\\w.]+/)?([\\w.$]+)\\.[\\w$<>]+\\(([\\w$]+\\.java):(\\d+)\\)");
  private static final List<String> FRAMEWORK_PREFIXES =
      List.of("org.junit.", "org.opentest4j.", "org.assertj.", "java.", "javax.", "jdk.", "sun.", "org.apache.maven.");

  private static TestFinding finding(TestFinding.Kind kind, String className, Element testcase, Element failure) {
    String trace = failure.getTextContent();
    String message = failure.getAttribute("message");
    if (message.isBlank()) {
      int newline = trace.indexOf('\n');
      message = newline < 0 ? trace : trace.substring(0, newline);
    }
    String testFile = simpleTopLevel(className) + ".java";
    String testLocation = "";
    String codeLocation = "";
    int scanned = 0;
    for (String line : trace.lines().toList()) {
      if (++scanned > MAX_TRACE_LINES) {
        break;
      }
      Matcher m = FRAME.matcher(line);
      if (!m.find()) {
        continue;
      }
      String owner = m.group(1);
      String file = m.group(2);
      String where = file + ":" + m.group(3);
      if (file.equals(testFile)) {
        if (testLocation.isEmpty()) {
          testLocation = where;
        }
      } else if (codeLocation.isEmpty() && FRAMEWORK_PREFIXES.stream().noneMatch(owner::startsWith)) {
        codeLocation = where;
      }
    }
    return new TestFinding(kind, className, testcase.getAttribute("name"), failure.getAttribute("type"), message, testLocation, codeLocation);
  }

  /**
   * A nested class of a learner test class the unit owns ({@code Owned$Inner}, at any depth)
   * belongs to the unit as well: the runner selects it with the owning class, so ignoring it would
   * turn a learner's failing nested test into an unexplained build failure. The match is on the
   * exact owner followed by {@code $}, so a class that merely shares a name prefix is not owned.
   */
  private static boolean nestedInOwned(String className, List<String> owned) {
    for (String owner : owned) {
      if (className.startsWith(owner + "$")) {
        return true;
      }
    }
    return false;
  }

  private static String simpleTopLevel(String className) {
    String top = className.contains("$") ? className.substring(0, className.indexOf('$')) : className;
    return top.substring(top.lastIndexOf('.') + 1);
  }

  /**
   * A test case name split into the method and, for an invocation, its index. {@code index} is
   * {@link #NONE} for a case with no {@code [n]} suffix and {@link #INVALID} for a suffix that is
   * not a number a test run could produce (more than nine digits would not fit an int safely).
   */
  private record CaseName(String method, int index, JqwikReport report, boolean passed) {
    private static final Pattern INVOCATION = Pattern.compile("^(.*)\\[(\\d+)\\]$", Pattern.DOTALL);
    static final int NONE = -1;
    static final int INVALID = -2;
    private static final int MAX_DIGITS = 9;

    static CaseName parse(String name) {
      Matcher m = INVOCATION.matcher(name);
      String body = m.matches() ? m.group(1) : name;
      int index = NONE;
      if (m.matches()) {
        index = m.group(2).length() > MAX_DIGITS ? INVALID : Integer.parseInt(m.group(2));
      }
      int paren = body.indexOf('(');
      return new CaseName(paren >= 0 ? body.substring(0, paren) : body, index, null, false);
    }

    /** This case with the jqwik summary read from its output, and whether it passed. */
    CaseName withProperty(JqwikReport summary, boolean passed) {
      return new CaseName(method, index, summary, passed);
    }

    boolean isInvocation() {
      return index != NONE;
    }
  }

  private static void checkScope(
      List<ExpectedTest> expected,
      Map<String, Map<String, List<CaseName>>> cases,
      List<String> problems,
      List<String> caveats) {
    int dynamic = 0;
    for (ExpectedTest test : expected) {
      List<CaseName> found =
          cases.getOrDefault(test.className(), Map.of()).getOrDefault(test.method(), List.of());
      switch (test.kind()) {
        case SINGLE -> checkOnePlainCase(test, found, problems);
        case PROPERTY -> {
          if (checkOnePlainCase(test, found, problems) && found.get(0).passed()) {
            checkTries(test, found.get(0).report(), problems);
          }
        }
        case REPEATED -> checkSequence(test, found, test.invocations(), problems);
        case DYNAMIC -> {
          dynamic++;
          checkSequence(test, found, -1, problems);
        }
      }
    }
    if (dynamic > 0) {
      caveats.add(
          dynamic + " required test(s) generate their invocations at run time (parameterized, factory, template, or"
              + " repeated with a non-literal count): at least one invocation, numbered without gaps, is required,"
              + " but a run that stopped early cannot be told apart from a complete one");
    }
  }

  /** Exactly one case, with no invocation index; adds a problem and returns false otherwise. */
  private static boolean checkOnePlainCase(ExpectedTest test, List<CaseName> found, List<String> problems) {
    if (found.isEmpty()) {
      problems.add("required test " + test.id() + " did not run in this run");
    } else if (found.size() > 1) {
      problems.add(
          "required test " + test.id() + " appears " + found.size()
              + " times in the reports; a duplicate case could mask a missing test");
    } else if (found.get(0).isInvocation()) {
      problems.add(
          "required test " + test.id() + " was expected as one plain test but the report shows an invocation ["
              + found.get(0).index() + "]");
    } else {
      return true;
    }
    return false;
  }

  /**
   * A passing property is only evidence if its jqwik summary shows what the plan fixed: exactly one
   * summary, exactly the planned tries, every try checked (none discarded by an assumption or a
   * filter, which would leave the property weaker than its try count says), and a seed so the run
   * can be reproduced. A falsified property stops at the falsifying try and is not held to a count.
   */
  private static void checkTries(ExpectedTest test, JqwikReport report, List<String> problems) {
    String who = "property " + test.id();
    if (report == null || report.blocks() == 0) {
      problems.add(who + " passed but its output holds no jqwik report, so its " + test.invocations() + " tries cannot be confirmed");
    } else if (report.blocks() > 1) {
      problems.add(who + " has " + report.blocks() + " jqwik reports in its output; exactly one is expected");
    } else if (report.tries() == null) {
      problems.add(who + ": its jqwik report has no valid number of tries");
    } else if (report.tries() != test.invocations()) {
      problems.add(who + " ran " + report.tries() + " tries but the plan fixes " + test.invocations()
          + " (the source and the compiled test differ, or the property was cut short)");
    } else if (report.checks() == null) {
      problems.add(who + ": its jqwik report has no valid number of checks");
    } else if (report.checks().intValue() != report.tries().intValue()) {
      problems.add(who + " checked only " + report.checks() + " of its " + report.tries()
          + " tries: the rest were discarded by an assumption or a filter, so the property is weaker than its try count says");
    } else if (report.seed().isEmpty()) {
      problems.add(who + ": its jqwik report names no seed, so the run cannot be reproduced");
    }
  }

  /** How many individual missing or offending indices a problem message names. */
  private static final int LISTED = 10;

  /**
   * Invocations must be {@code 1..n} each exactly once; with {@code n < 0}, {@code 1..k} for some
   * k >= 1. The work done is proportional to the number of cases in the report, never to the size
   * of an index: missing indices are counted arithmetically and only the first few are listed.
   */
  private static void checkSequence(ExpectedTest test, List<CaseName> found, int n, List<String> problems) {
    if (found.isEmpty()) {
      problems.add("required test " + test.id() + " did not run in this run");
      return;
    }
    java.util.TreeMap<Integer, Integer> perIndex = new java.util.TreeMap<>();
    for (CaseName c : found) {
      if (!c.isInvocation()) {
        problems.add("required test " + test.id() + " was expected to have numbered invocations but a case has none");
        return;
      }
      if (c.index() == CaseName.INVALID) {
        problems.add("required test " + test.id() + " has an invocation that is not a valid invocation index");
        return;
      }
      perIndex.merge(c.index(), 1, Integer::sum);
    }
    if (perIndex.containsKey(0)) {
      problems.add("required test " + test.id() + " has invocation [0]; numbering starts at 1");
    }
    for (var entry : perIndex.entrySet()) {
      if (entry.getValue() > 1) {
        problems.add("required test " + test.id() + " invocation [" + entry.getKey() + "] appears " + entry.getValue() + " times");
      }
    }
    int highest = perIndex.lastKey();
    long upTo = n >= 0 ? n : highest;
    long present = perIndex.keySet().stream().filter(i -> i >= 1 && i <= upTo).count();
    long missing = upTo - present;
    if (missing > 0) {
      List<Integer> first = new ArrayList<>();
      for (int i = 1; i <= upTo && first.size() < LISTED; i++) {
        if (!perIndex.containsKey(i)) {
          first.add(i);
        }
      }
      problems.add(
          "required test " + test.id() + " is missing invocation(s) " + first
              + (missing > first.size() ? " and " + (missing - first.size()) + " more (" + missing + " in all)" : ""));
    }
    if (n >= 0 && highest > n) {
      problems.add("required test " + test.id() + " has invocation [" + highest + "] beyond the expected " + n);
    }
  }

  /** Equal after normalising {@code //}, {@code .}, {@code ..}, and a trailing slash. */
  private static boolean samePath(String expected, String actual) {
    if (actual == null) {
      return false;
    }
    try {
      return Path.of(expected).normalize().equals(Path.of(actual).normalize());
    } catch (java.nio.file.InvalidPathException e) {
      return expected.equals(actual);
    }
  }

  private static List<Path> reports(Path reportsDir) throws IOException {
    if (!Files.isDirectory(reportsDir)) {
      return List.of();
    }
    try (Stream<Path> files = Files.list(reportsDir)) {
      return files
          .filter(p -> p.getFileName().toString().startsWith("TEST-")
              && p.getFileName().toString().endsWith(".xml"))
          .sorted()
          .toList();
    }
  }

  private static Document parse(Path report) throws IOException {
    try {
      DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
      factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
      factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
      factory.setExpandEntityReferences(false);
      var builder = factory.newDocumentBuilder();
      builder.setErrorHandler(null);
      return builder.parse(report.toFile());
    } catch (ParserConfigurationException | SAXException e) {
      throw new IOException("cannot read test report " + report, e);
    }
  }

  private static Map<String, String> properties(Element suite) {
    Map<String, String> out = new HashMap<>();
    for (Element block : children(suite, "properties")) {
      for (Element property : children(block, "property")) {
        out.put(property.getAttribute("name"), property.getAttribute("value"));
      }
    }
    return out;
  }

  /**
   * A failure is incomplete when {@code NotImplementedYet} appears in its type, message, or body.
   * Assertion libraries such as AssertJ report an unexpected exception as an assertion failure, so
   * the type alone is not enough.
   */
  private static boolean mentionsNotImplemented(Element failure) {
    return failure.getAttribute("type").contains(NOT_IMPLEMENTED)
        || failure.getAttribute("message").contains(NOT_IMPLEMENTED)
        || failure.getTextContent().contains(NOT_IMPLEMENTED);
  }

  private static List<Element> children(Element parent, String name) {
    List<Element> out = new ArrayList<>();
    NodeList nodes = parent.getChildNodes();
    for (int i = 0; i < nodes.getLength(); i++) {
      if (nodes.item(i) instanceof Element e && e.getTagName().equals(name)) {
        out.add(e);
      }
    }
    return out;
  }

  private static Element firstChild(Element parent, String... names) {
    NodeList nodes = parent.getChildNodes();
    for (int i = 0; i < nodes.getLength(); i++) {
      Node node = nodes.item(i);
      if (node instanceof Element element) {
        for (String name : names) {
          if (element.getTagName().equals(name)) {
            return element;
          }
        }
      }
    }
    return null;
  }

  private static String rootMessage(Throwable t) {
    Throwable root = t;
    while (root.getCause() != null) {
      root = root.getCause();
    }
    return root.getMessage() != null ? root.getMessage() : root.getClass().getSimpleName();
  }
}

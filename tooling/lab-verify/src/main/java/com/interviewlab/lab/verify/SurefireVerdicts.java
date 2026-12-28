package com.interviewlab.lab.verify;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
 * count must match the suite's declared count. Every required class must have at least one counted
 * test case. Maven's exit code must agree with the test results. Any failed trust check makes the
 * verdict {@link Verdict#UNVERIFIED}.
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
    if (request.requiredClasses().isEmpty()) {
      problems.add("no required test classes were given, so nothing can establish completion");
    }
    Set<String> counted = new HashSet<>(request.requiredClasses());
    counted.addAll(request.additionalClasses());

    int ignored = 0;
    Map<String, Integer> casesPerClass = new HashMap<>();
    int passed = 0;
    int incomplete = 0;
    int incorrect = 0;
    int skipped = 0;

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
        if (!counted.contains(className)) {
          continue;
        }
        casesPerClass.merge(className, 1, Integer::sum);
        Element failure = firstChild(testcase, "failure", "error");
        if (failure != null) {
          if (mentionsNotImplemented(failure)) {
            incomplete++;
          } else {
            incorrect++;
          }
        } else if (firstChild(testcase, "skipped") != null) {
          skipped++;
        } else {
          passed++;
        }
      }
    }

    for (String required : new LinkedHashSet<>(request.requiredClasses())) {
      if (!casesPerClass.containsKey(required)) {
        problems.add("required test class " + required + " did not run in this run");
      }
    }
    int failing = incomplete + incorrect;
    if (request.mavenExitCode().isPresent()) {
      int exit = request.mavenExitCode().getAsInt();
      if (exit != 0 && failing == 0) {
        problems.add("Maven exited with " + exit + " but no counted test failed: a build, compilation, or environment failure");
      } else if (exit == 0 && failing > 0) {
        problems.add("Maven succeeded although " + failing + " counted tests failed: the reports and the build disagree");
      }
    }
    if (problems.isEmpty() && passed + failing + skipped == 0) {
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
    return new VerdictReport(verdict, passed, incomplete, incorrect, skipped, ignored, problems);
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

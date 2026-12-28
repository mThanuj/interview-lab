package com.interviewlab.lab.verify;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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
 * Classifies an exercise from Surefire XML reports. A test that fails with {@code NotImplementedYet}
 * is incomplete; any other failure is incorrect; a skipped test is incomplete.
 */
public final class SurefireVerdicts {

  private static final String NOT_IMPLEMENTED = "NotImplementedYet";

  private SurefireVerdicts() {}

  /** Reads {@code TEST-*.xml} in {@code reportsDir}. A missing directory has no tests. */
  public static VerdictReport classify(Path reportsDir) throws IOException {
    return classify(reportsDir, List.of());
  }

  /**
   * Like {@link #classify(Path)}, but counts only test cases whose class matches a selector. A
   * selector is a fully qualified class name, or a package followed by {@code .*}. An empty list
   * selects every test.
   */
  public static VerdictReport classify(Path reportsDir, List<String> selectors) throws IOException {
    int passed = 0;
    int incomplete = 0;
    int incorrect = 0;
    for (Path report : reports(reportsDir)) {
      NodeList testcases = parse(report).getElementsByTagName("testcase");
      for (int i = 0; i < testcases.getLength(); i++) {
        Element testcase = (Element) testcases.item(i);
        if (!selected(testcase.getAttribute("classname"), selectors)) {
          continue;
        }
        Element failure = firstChild(testcase, "failure", "error");
        if (failure != null) {
          if (mentionsNotImplemented(failure)) {
            incomplete++;
          } else {
            incorrect++;
          }
        } else if (firstChild(testcase, "skipped") != null) {
          incomplete++;
        } else {
          passed++;
        }
      }
    }
    Verdict verdict;
    if (incorrect > 0) {
      verdict = Verdict.INCORRECT;
    } else if (incomplete > 0 || passed == 0) {
      verdict = Verdict.INCOMPLETE;
    } else {
      verdict = Verdict.COMPLETE;
    }
    return new VerdictReport(verdict, passed, incomplete, incorrect);
  }

  private static boolean selected(String className, List<String> selectors) {
    if (selectors.isEmpty()) {
      return true;
    }
    for (String selector : selectors) {
      if (selector.endsWith(".*")
          ? className.startsWith(selector.substring(0, selector.length() - 1))
          : className.equals(selector)) {
        return true;
      }
    }
    return false;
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
      return factory.newDocumentBuilder().parse(report.toFile());
    } catch (ParserConfigurationException | SAXException e) {
      throw new IOException("cannot read test report " + report, e);
    }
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

  private static Element firstChild(Element parent, String... names) {
    NodeList children = parent.getChildNodes();
    for (int i = 0; i < children.getLength(); i++) {
      Node child = children.item(i);
      if (child instanceof Element element) {
        for (String name : names) {
          if (element.getTagName().equals(name)) {
            return element;
          }
        }
      }
    }
    return null;
  }
}

package com.interviewlab.lab.docs;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

/** Test helper: parses a generated page with the JDK's own XML parser, which proves it is well formed. */
final class Xhtml {

  private Xhtml() {}

  /** Parses the page after removing its doctype; any ill-formed markup throws. */
  static Document parse(String html) throws Exception {
    String withoutDoctype = html.replaceFirst("^<!DOCTYPE html>\\s*", "");
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
    return factory.newDocumentBuilder().parse(new ByteArrayInputStream(withoutDoctype.getBytes(StandardCharsets.UTF_8)));
  }

  /** Every element, in document order. */
  static List<Element> elements(Document document) {
    List<Element> found = new ArrayList<>();
    collect(document.getDocumentElement(), found);
    return found;
  }

  private static void collect(Element element, List<Element> found) {
    found.add(element);
    for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
      if (child instanceof Element e) {
        collect(e, found);
      }
    }
  }

  static List<Element> byTag(Document document, String tag) {
    return elements(document).stream().filter(e -> e.getTagName().equals(tag)).toList();
  }

  static List<String> attributeNames(Element element) {
    NamedNodeMap map = element.getAttributes();
    List<String> names = new ArrayList<>();
    for (int i = 0; i < map.getLength(); i++) {
      names.add(map.item(i).getNodeName());
    }
    return names;
  }

  /** The page's own addresses: every {@code href} and {@code src} an element carries. */
  static List<String> addresses(Document document) {
    List<String> found = new ArrayList<>();
    for (Element e : elements(document)) {
      for (String name : List.of("href", "src")) {
        if (e.hasAttribute(name)) {
          found.add(e.getAttribute(name));
        }
      }
    }
    return found;
  }
}

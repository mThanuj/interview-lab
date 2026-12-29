package com.interviewlab.lab.docs;

import com.interviewlab.lab.curriculum.model.UnitMetadata;
import java.util.List;
import java.util.TreeSet;

/**
 * The metadata panel on a unit's page. It is built only from the unit's {@link UnitMetadata} and from
 * the addresses of other published pages, so it can say how to ask for a hint but can never contain
 * one: the panel never reads a file, and the hints directory is not an input.
 */
final class UnitPanel {

  /** A published page the panel links to. */
  record Ref(String url, String repoPath) {}

  /** A unit named by the panel; {@code page} is {@code null} when that unit has no published page, and it is then shown as text. */
  record Related(String id, String title, Ref page) {}

  /** The panel's HTML (links relative to the unit's own page) and the published files it was derived from. */
  record Panel(String html, List<String> sources) {}

  private UnitPanel() {}

  /**
   * @param assessment the unit's assessment page, or {@code null} if it has none that is published
   * @param prerequisites the units this one requires, in the order {@code unit.yaml} lists them
   * @param unlocks the units that require this one, in curriculum order
   */
  static Panel build(UnitMetadata unit, String pageUrl, Ref assessment, List<Related> prerequisites, List<Related> unlocks) {
    TreeSet<String> sources = new TreeSet<>();
    StringBuilder b = new StringBuilder();
    b.append("<section class=\"unit-panel\" aria-label=\"Unit details\">\n<dl>\n");
    row(b, "Unit", "<code>" + HtmlText.escape(unit.id()) + "</code>");
    row(b, "Level", HtmlText.escape(String.valueOf(unit.level())));
    row(b, "Domain", HtmlText.escape(String.valueOf(unit.domain())));
    row(b, "Topic", HtmlText.escape(String.valueOf(unit.topic())) + " / " + HtmlText.escape(String.valueOf(unit.subtopic())));
    row(b, "Effort", HtmlText.escape(String.valueOf(unit.effort())));
    row(b, "Prerequisites", prerequisites.isEmpty() ? "none" : relatedList(prerequisites, pageUrl, sources));
    if (!unlocks.isEmpty()) {
      row(b, "Unlocks", relatedList(unlocks, pageUrl, sources));
    }
    row(b, "Objectives", textList(unit.objectives()));
    row(b, "Competencies", String.join(", ", unit.competencies().stream().map(HtmlText::escape).toList()));
    if (!unit.patterns().isEmpty()) {
      row(b, "Patterns", String.join(", ", unit.patterns().stream().map(HtmlText::escape).toList()));
    }
    row(b, "Exercises", codeList(unit.exercises()));
    if (unit.revision() != null && unit.revision().lastReviewed() != null) {
      row(b, "Last reviewed", HtmlText.escape(unit.revision().lastReviewed()));
    }
    if (assessment != null) {
      sources.add(assessment.repoPath());
      row(b, "Assessment", "<a href=\"" + HtmlText.escape(PageUrls.relative(pageUrl, assessment.url())) + "\">Assessment</a>");
    }
    String id = HtmlText.escape(unit.id());
    row(b, "Commands",
        "<ul>\n"
            + "<li><code>./lab start " + id + "</code></li>\n"
            + "<li><code>./lab test " + id + "</code> (quick check)</li>\n"
            + "<li><code>./lab verify " + id + "</code> (the full check)</li>\n"
            + "<li><code>./lab hint " + id + "</code> (one level at a time; your use of hints is recorded)</li>\n"
            + "</ul>");
    b.append("</dl>\n</section>\n");
    return new Panel(b.toString(), List.copyOf(sources));
  }

  private static void row(StringBuilder b, String label, String valueHtml) {
    b.append("<dt>").append(label).append("</dt>\n<dd>").append(valueHtml).append("</dd>\n");
  }

  private static String relatedList(List<Related> related, String pageUrl, TreeSet<String> sources) {
    StringBuilder b = new StringBuilder("<ul>\n");
    for (Related item : related) {
      String shown = item.title() == null || item.title().isBlank() ? item.id() : item.id() + ": " + item.title();
      if (item.page() == null) {
        b.append("<li>").append(HtmlText.escape(shown)).append("</li>\n");
      } else {
        sources.add(item.page().repoPath());
        b.append("<li><a href=\"").append(HtmlText.escape(PageUrls.relative(pageUrl, item.page().url()))).append("\">").append(HtmlText.escape(shown)).append("</a></li>\n");
      }
    }
    return b.append("</ul>").toString();
  }

  private static String textList(List<String> items) {
    StringBuilder b = new StringBuilder("<ul>\n");
    for (String item : items) {
      b.append("<li>").append(HtmlText.escape(item)).append("</li>\n");
    }
    return b.append("</ul>").toString();
  }

  private static String codeList(List<String> items) {
    StringBuilder b = new StringBuilder("<ul>\n");
    for (String item : items) {
      b.append("<li><code>").append(HtmlText.escape(item)).append("</code></li>\n");
    }
    return b.append("</ul>").toString();
  }
}

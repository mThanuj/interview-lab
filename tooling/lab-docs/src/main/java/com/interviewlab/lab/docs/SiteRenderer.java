package com.interviewlab.lab.docs;

import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.commonmark.Extension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Code;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.IndentedCodeBlock;
import org.commonmark.node.Link;
import org.commonmark.node.ListItem;
import org.commonmark.node.Node;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;

/**
 * Turns every published Markdown page into HTML, with its title, headings, plain text, and the images
 * it needs (Independent Review 007, F-023 and F-022). Raw HTML is escaped, never emitted, and URLs are
 * sanitised by the renderer as well; {@link LinkResolver} decides what every link and image becomes.
 *
 * <p>Two passes: the first parses every page and gives every heading its id, so an anchor can be checked
 * against any page; the second resolves links and renders.
 */
final class SiteRenderer {

  /** A heading of a page: its level (1 to 6), its id on the page, and its plain text. */
  record Heading(int level, String id, String text) {}

  /**
   * One published page.
   *
   * @param repoPath the page's repository path
   * @param title the plain text of its first level-1 heading (the page's repository path if it has none)
   * @param html the rendered body, safe to place in a page template
   * @param text the plain text, for the search index
   * @param images the repository paths of the images the page shows, which are copied to the site
   */
  record RenderedPage(String repoPath, String title, String html, List<Heading> headings, String text, List<String> images) {}

  /** The rendered pages, in repository order, and every problem found. */
  record Result(List<RenderedPage> pages, List<Violation> violations) {}

  private static final List<Extension> EXTENSIONS = List.of(TablesExtension.create());

  private SiteRenderer() {}

  static Result render(Path repoRoot, TrackedFiles tracked, List<LoadedUnit> units, SourceSelector.Selection selection) throws IOException {
    Parser parser = Parser.builder().extensions(EXTENSIONS).build();
    PublicationPolicy policy = new PublicationPolicy(repoRoot, tracked, units);
    List<String> pageList = selection.pages();

    Map<String, Node> documents = new LinkedHashMap<>();
    Map<String, List<Heading>> headings = new LinkedHashMap<>();
    Map<String, Set<String>> anchors = new LinkedHashMap<>();
    Map<Node, String> ids = new IdentityHashMap<>();

    for (String page : pageList) {
      Node document = parser.parse(Files.readString(repoRoot.resolve(page), StandardCharsets.UTF_8));
      Slugger slugger = new Slugger();
      List<Heading> pageHeadings = new ArrayList<>();
      Set<String> pageAnchors = new HashSet<>();
      document.accept(new AbstractVisitor() {
        @Override
        public void visit(org.commonmark.node.Heading heading) {
          String text = plainText(heading);
          String id = slugger.unique(text);
          ids.put(heading, id);
          pageHeadings.add(new Heading(heading.getLevel(), id, text));
          pageAnchors.add(id);
        }
      });
      documents.put(page, document);
      headings.put(page, pageHeadings);
      anchors.put(page, pageAnchors);
    }

    LinkResolver resolver = new LinkResolver(repoRoot, tracked, policy, new HashSet<>(pageList), anchors);
    HtmlRenderer renderer =
        HtmlRenderer.builder()
            .extensions(EXTENSIONS)
            .escapeHtml(true)
            .sanitizeUrls(true)
            .attributeProviderFactory(
                context ->
                    (node, tagName, attributes) -> {
                      if (node instanceof org.commonmark.node.Heading && ids.containsKey(node)) {
                        attributes.put("id", ids.get(node));
                      }
                      if (node instanceof Link link && LinkResolver.isWebExternal(link.getDestination())) {
                        attributes.put("rel", "noopener noreferrer");
                      }
                    })
            .build();

    List<Violation> violations = new ArrayList<>();
    List<RenderedPage> rendered = new ArrayList<>();
    for (String page : pageList) {
      Node document = documents.get(page);
      Set<String> images = new LinkedHashSet<>();
      resolver.resolve(page, document, violations, images);
      List<Heading> pageHeadings = headings.get(page);
      String title = pageHeadings.stream().filter(h -> h.level() == 1).map(Heading::text).findFirst().orElse(null);
      if (title == null) {
        violations.add(new Violation("MISSING_TITLE", repoRoot.resolve(page), "the page has no level-1 heading, which is its title"));
        title = page;
      }
      rendered.add(new RenderedPage(page, title, renderer.render(document), pageHeadings, plainText(document), List.copyOf(images)));
    }
    return new Result(List.copyOf(rendered), List.copyOf(violations));
  }

  /** The text a reader sees, with no markup, single spaces between blocks, and the code paths links were shown as. */
  static String plainText(Node node) {
    StringBuilder b = new StringBuilder();
    node.accept(
        new AbstractVisitor() {
          @Override
          public void visit(Text text) {
            b.append(text.getLiteral());
          }

          @Override
          public void visit(Code code) {
            b.append(code.getLiteral());
          }

          @Override
          public void visit(SoftLineBreak lineBreak) {
            b.append(' ');
          }

          @Override
          public void visit(HardLineBreak lineBreak) {
            b.append(' ');
          }

          @Override
          public void visit(Paragraph paragraph) {
            visitChildren(paragraph);
            b.append(' ');
          }

          @Override
          public void visit(ListItem item) {
            visitChildren(item);
            b.append(' ');
          }

          @Override
          public void visit(FencedCodeBlock block) {
            b.append(block.getLiteral()).append(' ');
          }

          @Override
          public void visit(IndentedCodeBlock block) {
            b.append(block.getLiteral()).append(' ');
          }

          @Override
          public void visit(org.commonmark.node.Heading heading) {
            visitChildren(heading);
            b.append(' ');
          }
        });
    return b.toString().replaceAll("\\s+", " ").trim();
  }
}

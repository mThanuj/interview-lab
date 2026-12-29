package com.interviewlab.lab.docs;

import com.interviewlab.lab.docs.SiteRenderer.RenderedPage;
import java.util.List;

/**
 * A page of the site with its place in it.
 *
 * @param page the rendered Markdown, or, for a generated page, the derived listing
 * @param url the page's address from the site root, such as {@code curriculum/index.html}
 * @param section which part of the portal it belongs to
 * @param breadcrumb from the home page down to this page (this page is the last crumb)
 * @param prevUrl the previous unit in curriculum order, or {@code null} (unit pages only)
 * @param nextUrl the next unit in curriculum order, or {@code null} (unit pages only)
 * @param panelHtml the unit's metadata panel, built only from its {@code unit.yaml}; empty for any other page
 */
record SitePage(RenderedPage page, String url, Section section, List<Crumb> breadcrumb, String prevUrl, String nextUrl, String panelHtml) {

  SitePage {
    breadcrumb = List.copyOf(breadcrumb);
  }
}

package com.interviewlab.lab.docs;

import com.interviewlab.lab.curriculum.model.Violation;
import java.util.List;

/**
 * Everything the writer needs, in one value.
 *
 * @param pages every page of the site: the published Markdown pages, a generated listing for every
 *     directory that has no README, and the sitemap, sorted by address
 * @param units the unit pages in curriculum order (also in {@code pages})
 * @param manifest a provenance entry for every page, listing, sitemap, and image, sorted by output path
 * @param violations every problem found so far: the renderer's, then the navigation's
 * @param warnings things that are left out and should be said, such as a unit that git does not track
 */
record Site(List<SitePage> pages, List<SitePage> units, List<Provenance> manifest, List<Violation> violations, List<String> warnings) {

  /** The prefix of the repository path of a page that no file produced (a listing or the sitemap). */
  static final String GENERATED_PREFIX = "generated:";

  Site {
    pages = List.copyOf(pages);
    units = List.copyOf(units);
    manifest = List.copyOf(manifest);
    violations = List.copyOf(violations);
    warnings = List.copyOf(warnings);
  }

  /** Whether a page was derived (a listing or the sitemap) rather than rendered from one Markdown file. */
  static boolean isGenerated(SitePage page) {
    return page.page().repoPath().startsWith(GENERATED_PREFIX);
  }
}

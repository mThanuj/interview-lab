package com.interviewlab.lab.docs;

import java.util.List;

/**
 * Where one output file came from (Independent Review 007, F-023): its path in the site, what kind of
 * file it is, and the published repository paths it was derived from. A portal asset (the stylesheet)
 * is the only kind with no source.
 *
 * @param outputPath the file's path inside the site, {@code /}-separated
 * @param kind what the file is
 * @param sources repository paths of published pages and assets, sorted and without duplicates
 */
record Provenance(String outputPath, Kind kind, List<String> sources) {

  enum Kind {
    /** A page rendered from one Markdown file. */
    PAGE,
    /** A page or file derived from several published files: a directory listing, the sitemap, the search index. */
    GENERATED,
    /** An image copied from the repository. */
    ASSET,
    /** A file that belongs to the portal itself, such as the stylesheet. */
    PORTAL_ASSET
  }

  Provenance {
    sources = List.copyOf(sources);
  }
}

package com.interviewlab.lab.docs;

import com.interviewlab.lab.curriculum.model.Violation;
import java.nio.file.Path;
import java.util.List;

/**
 * The outcome of a build or a check.
 *
 * @param pages how many pages the site has (the published pages, the directory listings, and the sitemap)
 * @param units how many of them are unit pages
 * @param violations every problem found, sorted by file, code, then message; a build with any writes nothing
 * @param warnings things that are left out or could not be cleaned up, and the notice of a working-tree build
 * @param out the canonical directory the site was written to, or {@code null} if nothing was written (a
 *     check, or a build with violations)
 */
public record BuildReport(int pages, int units, List<Violation> violations, List<String> warnings, Path out) {

  public BuildReport {
    violations = List.copyOf(violations);
    warnings = List.copyOf(warnings);
  }
}

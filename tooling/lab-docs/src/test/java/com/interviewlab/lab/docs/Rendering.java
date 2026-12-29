package com.interviewlab.lab.docs;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.util.List;

/** Test helper: runs the renderer over a fixture repository, the way the build does (no units). */
final class Rendering {

  private Rendering() {}

  static SiteRenderer.Result render(RepoFixture repo) throws IOException {
    SourceSelector.Selection selection = SourceSelector.select(repo.root(), repo.tracked(), List.of());
    return SiteRenderer.render(repo.root(), repo.tracked(), List.of(), selection);
  }

  static SiteRenderer.RenderedPage page(SiteRenderer.Result result, String repoPath) {
    return result.pages().stream().filter(p -> p.repoPath().equals(repoPath)).findFirst().orElseThrow();
  }

  static List<String> codes(SiteRenderer.Result result) {
    return result.violations().stream().map(Violation::code).toList();
  }
}

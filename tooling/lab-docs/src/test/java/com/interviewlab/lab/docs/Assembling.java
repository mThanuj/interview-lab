package com.interviewlab.lab.docs;

import com.interviewlab.lab.curriculum.load.UnitLoader;
import java.io.IOException;

/** Test helper: the build up to the navigation, the way the pipeline runs it, over a fixture repository. */
final class Assembling {

  private Assembling() {}

  static Site assemble(RepoFixture repo) throws IOException {
    return assemble(repo, repo.tracked(), repo.load());
  }

  static Site assemble(RepoFixture repo, TrackedFiles tracked, UnitLoader.Loaded loaded) throws IOException {
    SourceSelector.TrackedUnits kept = SourceSelector.trackedUnits(repo.root(), tracked, loaded.units());
    SourceSelector.Selection selection = SourceSelector.select(repo.root(), tracked, kept.units());
    SiteRenderer.Result rendered = SiteRenderer.render(repo.root(), tracked, kept.units(), selection);
    return Navigation.assemble(repo.root(), tracked, rendered, loaded);
  }

  static SitePage page(Site site, String url) {
    return site.pages().stream().filter(p -> p.url().equals(url)).findFirst().orElseThrow(() -> new AssertionError("no page " + url + " in " + site.pages().stream().map(SitePage::url).toList()));
  }

  static java.util.List<String> codes(Site site) {
    return site.violations().stream().map(com.interviewlab.lab.curriculum.model.Violation::code).toList();
  }
}

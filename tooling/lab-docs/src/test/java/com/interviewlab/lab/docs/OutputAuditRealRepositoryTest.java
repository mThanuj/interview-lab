package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Phase 5, Task 6: {@link OutputAudit} over the real repository's rendered pages and search index. */
class OutputAuditRealRepositoryTest {

  private static StandInSite site;
  private static Path home;

  @BeforeAll
  static void load() throws IOException {
    site = StandInSite.ofRealRepository();
    home = Path.of(System.getProperty("user.home"));
  }

  @Test
  void theRenderedRealRepositoryLoadsNothingFromElsewhereAndNamesNoLocalPath() {
    Map<String, byte[]> output = site.output("");
    assertThat(output.size()).isGreaterThanOrEqualTo(46);
    assertThat(OutputAudit.audit(output, site.root, home)).isEmpty();
  }

  @Test
  void theSameAuditFindsARemoteImageSeededIntoARealPage() {
    Map<String, byte[]> output = site.output("");
    String page = new String(output.get("index.html"), StandardCharsets.UTF_8);
    output.put("index.html", page.replace("</body>", "<img src=\"https://example.org/tracker.png\"></body>").getBytes(StandardCharsets.UTF_8));
    List<Violation> found = OutputAudit.audit(output, site.root, home);
    assertThat(found).extracting(v -> v.file() + " " + v.code()).containsExactly("index.html OUTPUT_REMOTE_RESOURCE");
  }

  @Test
  void theSameAuditFindsTheRepositoryPathAndTheHomeDirectorySeededIntoRealPages() {
    Map<String, byte[]> output = site.output("");
    String page = new String(output.get("index.html"), StandardCharsets.UTF_8);
    output.put("index.html", page.replace("</body>", "<p>" + site.root + "</p></body>").getBytes(StandardCharsets.UTF_8));
    output.put("search-index.js", ("window.LAB_SEARCH={\"v\":1,\"pages\":[{\"u\":\"a\",\"t\":\"" + home.toString().replace("/", "\\u002f") + "\",\"b\":\"\"}],\"terms\":[],\"postings\":[]};").getBytes(StandardCharsets.UTF_8));
    List<Violation> found = OutputAudit.audit(output, site.root, home);
    // the checkout may itself be under the home directory, so a page can have both reasons
    assertThat(found).extracting(Violation::code).containsOnly("OUTPUT_DEVELOPER_PATH");
    assertThat(found).extracting(v -> v.file().toString()).containsOnly("index.html", "search-index.js");
    assertThat(found).anySatisfy(v -> assertThat(v.file()).isEqualTo(Path.of("index.html")));
    assertThat(found).filteredOn(v -> v.file().equals(Path.of("index.html"))).anySatisfy(v -> assertThat(v.message()).contains("repository's absolute path"));
    assertThat(found).filteredOn(v -> v.file().equals(Path.of("search-index.js"))).singleElement().satisfies(v -> assertThat(v.message()).contains("home directory"));
  }
}

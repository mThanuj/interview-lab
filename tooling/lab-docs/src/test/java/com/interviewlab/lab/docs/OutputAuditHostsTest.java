package com.interviewlab.lab.docs;

import static org.assertj.core.api.Assertions.assertThat;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Phase 5, Task 6 (Global Constraints: "{@code NonPublicHostScanner} passes on sources and on generated
 * output"): the repository's own host scanner, run over the planned output. The denylisted host is
 * assembled from parts, so that this file passes the scan of the sources.
 */
class OutputAuditHostsTest {

  private static final String HOST = String.join(".", "www", "apple", "com");

  private static Map<String, byte[]> files(String... namesAndContents) {
    Map<String, byte[]> files = new TreeMap<>();
    for (int i = 0; i < namesAndContents.length; i += 2) {
      files.put(namesAndContents[i], namesAndContents[i + 1].getBytes(StandardCharsets.UTF_8));
    }
    return files;
  }

  private static List<String> shown(List<Violation> violations) {
    return violations.stream().map(v -> v.code() + " " + v.file()).toList();
  }

  @Test
  void aCleanSiteHasNoFinding() throws IOException {
    assertThat(OutputAudit.nonPublicHosts(files("index.html", "<a href=\"https://example.org/x\">x</a>\n", "assets/style.css", "body { color: #000; }\n"))).isEmpty();
  }

  @Test
  void aHostOnTheDenylistIsReportedWithTheFileAndTheLine() throws IOException {
    List<Violation> found = OutputAudit.nonPublicHosts(files("docs/a.html", "<p>one</p>\n<p>see https://" + HOST + "/x</p>\n", "index.html", "<p>fine</p>\n"));
    assertThat(shown(found)).containsExactly("OUTPUT_NON_PUBLIC_HOST docs/a.html");
    assertThat(found.get(0).message()).contains("line 2").contains("non-public host");
  }

  @Test
  void everyMatchingLineOfEveryFileIsReportedInFileOrder() throws IOException {
    List<Violation> found = OutputAudit.nonPublicHosts(files("b.html", HOST + "\n", "a.html", "x\n" + HOST + "\ny\n" + HOST.toUpperCase() + "\n"));
    assertThat(shown(found)).containsExactly("OUTPUT_NON_PUBLIC_HOST a.html", "OUTPUT_NON_PUBLIC_HOST a.html", "OUTPUT_NON_PUBLIC_HOST b.html");
    assertThat(found.get(0).message()).contains("line 2");
    assertThat(found.get(1).message()).contains("line 4");
  }

  @Test
  void everyFileIsScannedWhateverItsPathLooksLike() throws IOException {
    // the scanner skips directories called out, dist, target, node_modules, .git and .lab: the output path must not decide what is scanned
    List<String> names = List.of("out/x.txt", "dist/y.js", "target/z.css", "node_modules/w.txt", ".lab/v.txt", ".git/u.txt", "tooling/lab-curriculum/src/t.txt", ".claude/worktrees/s.txt");
    for (String name : names) {
      assertThat(shown(OutputAudit.nonPublicHosts(files(name, "https://" + HOST + "\n")))).as(name).containsExactly("OUTPUT_NON_PUBLIC_HOST " + name);
    }
  }

  @Test
  void aBinaryFileIsSkippedLikeInTheScannerOfTheSources() throws IOException {
    Map<String, byte[]> files = new TreeMap<>();
    files.put("docs/img/a.png", ("\0" + HOST).getBytes(StandardCharsets.UTF_8));
    assertThat(OutputAudit.nonPublicHosts(files)).isEmpty();
  }

  @Test
  void anEmptySiteHasNoFinding() throws IOException {
    assertThat(OutputAudit.nonPublicHosts(Map.of())).isEmpty();
  }

  @Test
  void theScratchDirectoryIsRemovedWhetherOrNotAnythingWasFound() throws IOException {
    Path temp = Path.of(System.getProperty("java.io.tmpdir"));
    TreeSet<String> before = scratch(temp);
    OutputAudit.nonPublicHosts(files("a.html", HOST));
    OutputAudit.nonPublicHosts(files("a.html", "clean"));
    assertThat(scratch(temp)).isEqualTo(before);
  }

  private static TreeSet<String> scratch(Path temp) throws IOException {
    try (Stream<Path> entries = Files.list(temp)) {
      return entries.map(p -> p.getFileName().toString()).filter(n -> n.startsWith("lab-docs-hosts")).collect(java.util.stream.Collectors.toCollection(TreeSet::new));
    }
  }

  @Test
  void theMessageDoesNotQuoteTheHostSoItCannotReachALearnersTerminal() throws IOException {
    List<Violation> found = OutputAudit.nonPublicHosts(files("a.html", HOST + "\n"));
    assertThat(found).singleElement().satisfies(v -> assertThat(v.message()).doesNotContain(HOST));
  }
}

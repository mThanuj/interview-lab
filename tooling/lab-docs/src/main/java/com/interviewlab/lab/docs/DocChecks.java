package com.interviewlab.lab.docs;

import com.interviewlab.lab.curriculum.model.Violation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Code;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.IndentedCodeBlock;
import org.commonmark.node.Node;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.Text;
import org.commonmark.parser.IncludeSourceSpans;
import org.commonmark.parser.Parser;

/**
 * The checks that make the documentation trustworthy (Phase 5, Task 6, amended by Independent Review 007),
 * run over the Markdown sources of the published pages. Each finding is a {@link Violation} with a stable
 * code and a message that says what to do:
 *
 * <ul>
 *   <li>{@code MISSING_REPO_PATH}: an inline code span that looks like a repository path names a file or
 *       directory that is not tracked. A span looks like a path when it starts with one of
 *       {@link #PATH_PREFIXES}, has no whitespace, {@code <}, {@code *}, {@code {} or {@code ...}, and has no
 *       {@code target} or {@code .lab} segment (build output and private state are never tracked).
 *   <li>{@code UNKNOWN_COMMAND}: a code span, a line of a shell fence, or the phrase "the CLI's
 *       {@code <word>} command" names a CLI command that the caller's command set does not contain.
 *       {@code --help}, {@code --version}, {@code -h}, and {@code -V} are always allowed, and a word that is
 *       not a plain name (a placeholder such as {@code <command>}) is not a command claim.
 *   <li>{@code DEVELOPER_PATH}: a developer-specific absolute path (a home directory under {@code /Users},
 *       {@code /home}, or {@code C:\Users}) anywhere in a page. Placeholders ({@code $REPO},
 *       {@code /Users/<name>/}) are not paths, so a document may describe the rule.
 *   <li>{@code OBSOLETE_LEARNER_COMMAND}: in a page under {@code curriculum/}, a code span or a command of a
 *       code block that selects a learner profile together with a module ({@code -P learner-...} and
 *       {@code -pl modules/...}). That verifies every exercise of the module, which learners do not do
 *       (ADR-0011); they use {@code ./lab}.
 *   <li>{@code MULTIPLE_TITLES}: a level-1 heading after the first one. The renderer turns every level-1
 *       heading (written with {@code #} or underlined, in a quote or a list too) into an {@code <h1>}, and
 *       a page has exactly one, which is its title; a page with none is the renderer's {@code
 *       MISSING_TITLE}. Each extra heading is reported at its line.
 * </ul>
 *
 * <p>The first two checks do not apply to {@code docs/planning/} and {@code docs/reviews/}: those are
 * dated records, and a plan may name a path or a command that does not exist yet (or no longer does). The
 * developer-path check applies to every published page, records included. The learner-command check is
 * for {@code curriculum/} only, because maintainers legitimately use module-wide profiles elsewhere.
 *
 * <p>Pages are parsed with the same Markdown configuration as the renderer, so a code span is exactly what
 * the reader sees as one. Existence means tracked, the same rule links follow. Violations are sorted by
 * file, then code, then line, so the report is deterministic.
 */
final class DocChecks {

  /** The top-level directories whose paths a code span is checked against. */
  static final List<String> PATH_PREFIXES = List.of("modules/", "curriculum/", "reference-solutions/", "docs/", "tooling/", "cli/", "assessments/", "infrastructure/");

  private static final List<String> EXEMPT_FROM_PATH_AND_COMMAND_CHECKS = List.of("docs/planning/", "docs/reviews/");
  private static final Set<String> SHELL_LANGUAGES = Set.of("bash", "sh", "shell", "zsh", "console");
  private static final Set<String> ALWAYS_ALLOWED_OPTIONS = Set.of("--help", "--version", "-h", "-V");
  private static final Pattern COMMAND_WORD = Pattern.compile("[A-Za-z][A-Za-z0-9-]*");
  private static final Pattern PROGRAM = Pattern.compile("(?:\\./|\"?\\$REPO/)?lab\"?");
  private static final Pattern SHELL_COMMENT = Pattern.compile("(^|\\s)#.*$");
  private static final Pattern SHELL_SEPARATORS = Pattern.compile("&&|\\|\\||;|\\|");
  private static final Pattern CLI_PHRASE_BEFORE = Pattern.compile("(?i)the\\s+CLI['\u2019]s\\s*$");
  private static final Pattern CLI_PHRASE_AFTER = Pattern.compile("^\\s*command\\b");

  private static final Pattern LEARNER_PROFILE = Pattern.compile("(?:-P|--activate-profiles)[\\s=]*[\"']?learner-");
  private static final Pattern MODULE_SELECTION = Pattern.compile("(?:-pl|--projects)[\\s=]*[\"']?(?:\\./)?modules/");

  /** Names a developer may write in a document to mean "your own name"; compared without regard to case. */
  private static final Set<String> PLACEHOLDER_NAMES =
      Set.of("name", "user", "username", "you", "yourname", "your-name", "your_name", "youruser", "your-user", "your_user", "yourusername", "your-username", "your_username", "example");

  private static final String NAME = "[A-Za-z0-9._-]+";
  private static final Pattern UNIX_HOME =
      Pattern.compile("(?:^|[\\s\"'`(\\[{<>=:,;|*&]|file://|/mnt/[A-Za-z])(/(?:Users|home)/(" + NAME + "))(?![A-Za-z0-9._-])", Pattern.CASE_INSENSITIVE);
  private static final Pattern WINDOWS_HOME = Pattern.compile("(?<![A-Za-z0-9])([A-Za-z]:[\\\\/]{1,2}Users[\\\\/]{1,2}(" + NAME + "))(?![A-Za-z0-9._-])", Pattern.CASE_INSENSITIVE);

  private static final Parser PARSER =
      Parser.builder().extensions(List.of(TablesExtension.create())).includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES).build();

  private DocChecks() {}

  /** A problem before it becomes a {@link Violation}: the line is kept for sorting and for the message. */
  private record Finding(String page, String code, int line, String message) {}

  /** A developer-specific path found in a text: where, and what was written. */
  record DeveloperPath(int line, String path) {}

  /** Reads each page from {@code repoRoot} and checks it; see {@link #check(Path, TrackedFiles, Map, Set)}. */
  static List<Violation> check(Path repoRoot, TrackedFiles tracked, Collection<String> pages, Set<String> labCommands) throws IOException {
    Map<String, String> sources = new TreeMap<>();
    for (String page : pages) {
      sources.put(page, Files.readString(repoRoot.resolve(page), StandardCharsets.UTF_8));
    }
    return check(repoRoot, tracked, sources, labCommands);
  }

  /**
   * Checks the given pages.
   *
   * @param repoRoot the repository, for the file named by each violation
   * @param tracked the files that exist (existence means tracked)
   * @param sources the Markdown of each published page, by repository path
   * @param labCommands the names of the CLI's commands, supplied by the caller
   */
  static List<Violation> check(Path repoRoot, TrackedFiles tracked, Map<String, String> sources, Set<String> labCommands) {
    List<Finding> found = new ArrayList<>();
    for (Map.Entry<String, String> source : sources.entrySet()) {
      String page = source.getKey();
      String markdown = source.getValue();
      for (DeveloperPath path : developerPaths(markdown)) {
        found.add(
            new Finding(
                page,
                "DEVELOPER_PATH",
                path.line(),
                "line " + path.line() + " names a developer-specific path (" + path.path() + "): write a placeholder such as $REPO or <name> instead, so that the page is correct on every machine"));
      }
      boolean records = EXEMPT_FROM_PATH_AND_COMMAND_CHECKS.stream().anyMatch(page::startsWith);
      boolean learnerFacing = page.startsWith("curriculum/");
      Node document = PARSER.parse(markdown);
      document.accept(new PageVisitor(page, markdown, tracked, labCommands, !records, learnerFacing, found));
    }
    found.sort(Comparator.comparing(Finding::page).thenComparing(Finding::code).thenComparingInt(Finding::line).thenComparing(Finding::message));
    List<Violation> violations = new ArrayList<>();
    for (Finding finding : found) {
      violations.add(new Violation(finding.code(), repoRoot.resolve(finding.page()), finding.message()));
    }
    return List.copyOf(violations);
  }

  /** Every developer-specific absolute path in {@code text}, in order. Shared with the output audit. */
  static List<DeveloperPath> developerPaths(String text) {
    List<DeveloperPath> found = new ArrayList<>();
    String[] lines = text.split("\r\n|\r|\n", -1);
    for (int i = 0; i < lines.length; i++) {
      List<String> onThisLine = new ArrayList<>();
      List<int[]> windowsSpans = new ArrayList<>();
      // A Windows path is looked for first: its "/Users/name" tail is not a second path.
      for (Pattern pattern : List.of(WINDOWS_HOME, UNIX_HOME)) {
        Matcher matcher = pattern.matcher(lines[i]);
        while (matcher.find()) {
          int start = matcher.start(1);
          boolean insideWindowsPath = pattern == UNIX_HOME && windowsSpans.stream().anyMatch(span -> start >= span[0] && start < span[1]);
          if (!isPlaceholderName(matcher.group(2)) && !insideWindowsPath && !onThisLine.contains(matcher.group(1))) {
            onThisLine.add(matcher.group(1));
            if (pattern == WINDOWS_HOME) {
              windowsSpans.add(new int[] {start, matcher.end(1)});
            }
          }
        }
      }
      for (String path : onThisLine) {
        found.add(new DeveloperPath(i + 1, path));
      }
    }
    return found;
  }

  private static boolean isPlaceholderName(String name) {
    return name.chars().allMatch(c -> c == '.') || PLACEHOLDER_NAMES.contains(name.toLowerCase(Locale.ROOT));
  }

  /** Walks one page: code spans for paths and commands, code blocks for commands. */
  private static final class PageVisitor extends AbstractVisitor {
    private final String page;
    private final String markdown;
    private final TrackedFiles tracked;
    private final Set<String> labCommands;
    private final boolean checkPathsAndCommands;
    private final boolean checkLearnerCommands;
    private final List<Finding> found;
    private int titles;

    PageVisitor(String page, String markdown, TrackedFiles tracked, Set<String> labCommands, boolean checkPathsAndCommands, boolean checkLearnerCommands, List<Finding> found) {
      this.page = page;
      this.markdown = markdown;
      this.tracked = tracked;
      this.labCommands = labCommands;
      this.checkPathsAndCommands = checkPathsAndCommands;
      this.checkLearnerCommands = checkLearnerCommands;
      this.found = found;
    }

    @Override
    public void visit(org.commonmark.node.Heading heading) {
      if (heading.getLevel() == 1 && ++titles > 1) {
        int line = lineOf(heading);
        add("MULTIPLE_TITLES", line, "line " + line + " is a second level-1 heading, but a page has exactly one, its title: make it a level-2 heading (## ) or lower");
      }
      visitChildren(heading);
    }

    @Override
    public void visit(Code code) {
      String span = code.getLiteral();
      int line = lineOf(code);
      if (checkPathsAndCommands) {
        checkPath(span, line);
        for (String command : commandsIn(span)) {
          checkCommand(command, span, line);
        }
        String phrased = cliPhraseCommand(code);
        if (phrased != null) {
          checkCommand(phrased, "the CLI's `" + phrased + "` command", line);
        }
      }
      if (checkLearnerCommands) {
        checkLearnerCommand(span, line);
      }
    }

    @Override
    public void visit(FencedCodeBlock block) {
      String info = block.getInfo() == null ? "" : block.getInfo().strip();
      String language = info.isEmpty() ? "" : info.split("\\s+")[0].toLowerCase(Locale.ROOT);
      codeBlock(block.getLiteral(), lineOf(block) + 1, checkPathsAndCommands && SHELL_LANGUAGES.contains(language));
    }

    @Override
    public void visit(IndentedCodeBlock block) {
      codeBlock(block.getLiteral(), lineOf(block), false);
    }

    private void codeBlock(String literal, int firstLine, boolean shell) {
      String[] lines = literal.split("\n", -1);
      if (shell) {
        for (int i = 0; i < lines.length; i++) {
          for (String command : commandsIn(lines[i])) {
            checkCommand(command, lines[i].strip(), firstLine + i);
          }
        }
      }
      if (checkLearnerCommands) {
        // a command continued with a trailing backslash is one command, reported at its first line
        for (int i = 0; i < lines.length; i++) {
          int start = i;
          StringBuilder logical = new StringBuilder(lines[i]);
          while (lines[i].stripTrailing().endsWith("\\") && i + 1 < lines.length) {
            i++;
            logical.append(' ').append(lines[i]);
          }
          checkLearnerCommand(logical.toString(), firstLine + start);
        }
      }
    }

    private void checkPath(String span, int line) {
      if (PATH_PREFIXES.stream().noneMatch(span::startsWith) || !looksLikeAPath(span)) {
        return;
      }
      String path = span.replaceAll("/+$", "");
      if (!tracked.contains(path) && !tracked.hasDirectory(path)) {
        add("MISSING_REPO_PATH", line, "`" + span + "` (line " + line + ") names a path that is not in the repository: fix the path, or remove the code formatting if it is not a path");
      }
    }

    private static boolean looksLikeAPath(String span) {
      if (span.matches(".*\\s.*") || span.contains("<") || span.contains("*") || span.contains("{") || span.contains("...")) {
        return false;
      }
      for (String segment : span.split("/")) {
        if (segment.equals("target") || segment.equals(".lab")) {
          return false;
        }
      }
      return true;
    }

    /** The first word after the program name, for every command in {@code text} that runs the CLI. */
    private static List<String> commandsIn(String text) {
      List<String> words = new ArrayList<>();
      String withoutComment = SHELL_COMMENT.matcher(text).replaceFirst("");
      for (String segment : SHELL_SEPARATORS.split(withoutComment)) {
        String command = segment.strip();
        if (command.startsWith("$ ")) {
          command = command.substring(2).stripLeading();
        }
        String[] tokens = command.split("\\s+");
        if (tokens.length >= 2 && PROGRAM.matcher(tokens[0]).matches()) {
          words.add(tokens[1]);
        }
      }
      return words;
    }

    private void checkCommand(String word, String shown, int line) {
      if (ALWAYS_ALLOWED_OPTIONS.contains(word)) {
        return;
      }
      boolean option = word.startsWith("-");
      if (!option && (!COMMAND_WORD.matcher(word).matches() || labCommands.contains(word))) {
        return;
      }
      add(
          "UNKNOWN_COMMAND",
          line,
          "`" + shown + "` (line " + line + "): `" + word + "` is not " + (option ? "an option" : "a command") + " of the CLI (run `./lab --help` to list them): fix the name, or remove the code formatting if it is not a command");
    }

    /** The word of "the CLI's `word` command" when {@code code} is that word, else {@code null}. */
    private static String cliPhraseCommand(Code code) {
      Node before = code.getPrevious();
      if (before instanceof SoftLineBreak) {
        before = before.getPrevious();
      }
      Node after = code.getNext();
      if (after instanceof SoftLineBreak) {
        after = after.getNext();
      }
      boolean phrased =
          before instanceof Text beforeText
              && CLI_PHRASE_BEFORE.matcher(beforeText.getLiteral()).find()
              && after instanceof Text afterText
              && CLI_PHRASE_AFTER.matcher(afterText.getLiteral()).find();
      return phrased ? code.getLiteral().strip() : null;
    }

    private void checkLearnerCommand(String command, int line) {
      if (LEARNER_PROFILE.matcher(command).find() && MODULE_SELECTION.matcher(command).find()) {
        add(
            "OBSOLETE_LEARNER_COMMAND",
            line,
            "line " + line + " runs a learner profile for a whole module (-P learner-... with -pl modules/...), which verifies every exercise of the module: use `./lab test <id>`, `./lab verify <id>`, or `./lab verify --stress <id>` (module-wide profiles are for maintainers and belong outside curriculum/)");
      }
    }

    private void add(String code, int line, String message) {
      found.add(new Finding(page, code, line, message));
    }

    /** The 1-based source line of a node, from the nearest ancestor that has one (0 if none). */
    private static int lineOf(Node node) {
      for (Node n = node; n != null; n = n.getParent()) {
        if (!n.getSourceSpans().isEmpty()) {
          return n.getSourceSpans().get(0).getLineIndex() + 1;
        }
      }
      return 0;
    }
  }
}

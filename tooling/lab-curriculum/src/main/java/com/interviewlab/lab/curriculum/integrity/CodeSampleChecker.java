package com.interviewlab.lab.curriculum.integrity;

import com.interviewlab.lab.curriculum.integrity.MarkdownFences.Fence;
import com.interviewlab.lab.curriculum.model.Violation;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;

/**
 * Checks that every {@code java} code sample in the published Markdown compiles, or says why it does
 * not (ADR-0014; the authoring standard, section 6). JDK only, offline, deterministic: the compiler is
 * {@code javax.tools} with an empty class path, so a sample sees the JDK and nothing else, and each
 * compilation is bounded in time and size.
 *
 * <p>The fence convention (the info string after {@code java}):
 *
 * <ul>
 *   <li>none: a complete compilation unit, compiled as written (a public top-level type names the
 *       file);
 *   <li>{@code snippet}: statements and local declarations, wrapped in the body of a method of a
 *       class ({@value #HARNESS_NOTE});
 *   <li>{@code members}: field, method, and nested-type declarations, wrapped in the body of a class;
 *   <li>{@code no-compile="reason"}: deliberately not compilable (pseudo-code, a sketch, a broken
 *       example). The reason is required, and the tag is itself checked: a block tagged this way that
 *       does compile, under the interpretation its other tag gives, is a stale tag.
 * </ul>
 *
 * Violations: {@code BROKEN_CODE_SAMPLE} (a compile error, with the line in the Markdown file),
 * {@code INVALID_SAMPLE_TAG}, {@code STALE_SAMPLE_TAG}, {@code UNCLOSED_FENCE}, {@code
 * SAMPLE_TOO_LARGE}, and {@code SAMPLE_CHECK_TIMEOUT}.
 *
 * <p>The files are {@code README.md}, {@code CONTRIBUTING.md}, and the Markdown under {@code
 * curriculum/} (except hints and templates) and {@code docs/}.
 */
public final class CodeSampleChecker {

  static final String HARNESS_NOTE = "a fixed set of java.* imports and a class Snippet";
  static final int MAX_SAMPLE_LINES = 400;
  static final int MAX_FILE_BYTES = 2_000_000;
  static final long TIMEOUT_SECONDS = 30;
  private static final int MAX_ERRORS_REPORTED = 3;

  private static final List<String> HARNESS_IMPORTS =
      List.of(
          "import java.io.*;", "import java.math.*;", "import java.nio.file.*;", "import java.time.*;", "import java.util.*;",
          "import java.util.concurrent.*;", "import java.util.concurrent.atomic.*;", "import java.util.function.*;",
          "import java.util.stream.*;");
  private static final Set<String> EXCLUDED_DIRS = Set.of("hints", "_templates", "target", "node_modules", ".git");
  private static final Pattern ATTRIBUTE = Pattern.compile("\\G\\s*([A-Za-z][A-Za-z-]*)(?:=\"([^\"]*)\")?");

  /** Compiles one source and returns its errors; a seam so that the time bound can be tested. */
  interface Javac {
    List<Diag> compile(String className, String source) throws IOException;
  }

  private final Javac javac;
  private final long timeoutMillis;

  CodeSampleChecker(Javac javac, long timeoutMillis) {
    this.javac = javac;
    this.timeoutMillis = timeoutMillis;
  }

  private static CodeSampleChecker standard() {
    return new CodeSampleChecker(CodeSampleChecker::javac, TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));
  }

  /** What a sample is compiled as. */
  enum Mode {
    UNIT,
    SNIPPET,
    MEMBERS
  }

  /** The parsed attributes of a java fence. */
  record Tag(Mode mode, String noCompileReason, List<String> problems) {}

  /** Checks every published Markdown file under {@code repoRoot}. */
  public static List<Violation> check(Path repoRoot) throws IOException {
    return standard().checkAll(repoRoot);
  }

  List<Violation> checkAll(Path repoRoot) throws IOException {
    List<Violation> out = new ArrayList<>();
    for (Path file : files(repoRoot)) {
      out.addAll(checkMarkdown(file));
    }
    return List.copyOf(out);
  }

  /** The published Markdown files, sorted. */
  static List<Path> files(Path repoRoot) throws IOException {
    List<Path> files = new ArrayList<>();
    for (String name : List.of("README.md", "CONTRIBUTING.md")) {
      if (Files.isRegularFile(repoRoot.resolve(name))) {
        files.add(repoRoot.resolve(name));
      }
    }
    for (String root : List.of("curriculum", "docs")) {
      Path dir = repoRoot.resolve(root);
      if (!Files.isDirectory(dir)) {
        continue;
      }
      try (Stream<Path> walk = Files.walk(dir)) {
        walk.filter(p -> p.getFileName().toString().endsWith(".md"))
            .filter(Files::isRegularFile)
            .filter(p -> dir.relativize(p).getNameCount() == 1 || notExcluded(dir.relativize(p).getParent()))
            .forEach(files::add);
      }
    }
    return files.stream().sorted().toList();
  }

  private static boolean notExcluded(Path relativeDirectory) {
    for (Path part : relativeDirectory) {
      if (EXCLUDED_DIRS.contains(part.toString())) {
        return false;
      }
    }
    return true;
  }

  /** Checks the java fences of one Markdown file. */
  public static List<Violation> checkFile(Path file) throws IOException {
    return standard().checkMarkdown(file);
  }

  List<Violation> checkMarkdown(Path file) throws IOException {
    if (Files.size(file) > MAX_FILE_BYTES) {
      return List.of(new Violation("SAMPLE_TOO_LARGE", file, "the file is larger than " + MAX_FILE_BYTES + " bytes and is not checked"));
    }
    List<String> lines;
    try {
      lines = Files.readAllLines(file, StandardCharsets.UTF_8);
    } catch (CharacterCodingException e) {
      return List.of(new Violation("BROKEN_CODE_SAMPLE", file, "the file is not valid UTF-8, so its code samples cannot be read"));
    }
    List<Violation> out = new ArrayList<>();
    for (Fence fence : MarkdownFences.parse(lines)) {
      if (fence.language().equalsIgnoreCase("java")) {
        checkFence(file, fence, out);
      }
    }
    return out;
  }

  /** The attributes after {@code java} in an info string. */
  static Tag parseTag(String info) {
    String language = info.isEmpty() ? "" : info.split("[\\s{,]", 2)[0];
    String rest = info.substring(language.length());
    List<String> problems = new ArrayList<>();
    Mode mode = Mode.UNIT;
    boolean modeSet = false;
    String reason = null;
    Set<String> seen = new java.util.HashSet<>();
    Matcher m = ATTRIBUTE.matcher(rest);
    int end = 0;
    while (m.find()) {
      end = m.end();
      String name = m.group(1);
      String value = m.group(2);
      if (!seen.add(name)) {
        problems.add("the attribute " + name + " is given twice");
        continue;
      }
      switch (name) {
        case "snippet", "members" -> {
          if (value != null) {
            problems.add(name + " takes no value");
          }
          if (modeSet) {
            problems.add("snippet and members cannot be combined");
          }
          modeSet = true;
          mode = name.equals("snippet") ? Mode.SNIPPET : Mode.MEMBERS;
        }
        case "no-compile" -> {
          if (value == null || value.isBlank()) {
            problems.add("no-compile needs a reason, written no-compile=\"why this is not compilable\"");
          } else {
            reason = value.strip();
          }
        }
        default -> problems.add("unknown attribute " + name + " (the attributes are snippet, members, and no-compile=\"reason\")");
      }
    }
    if (!rest.substring(Math.min(end, rest.length())).isBlank()) {
      problems.add("cannot read the attributes near: " + rest.substring(Math.min(end, rest.length())).strip());
    }
    return new Tag(mode, reason, problems);
  }

  private void checkFence(Path file, Fence fence, List<Violation> out) {
    Tag tag = parseTag(fence.info());
    if (!tag.problems().isEmpty()) {
      for (String problem : tag.problems()) {
        out.add(new Violation("INVALID_SAMPLE_TAG", file, "line " + fence.openLine() + ": " + problem));
      }
      return;
    }
    if (!fence.closed()) {
      out.add(new Violation("UNCLOSED_FENCE", file, "line " + fence.openLine() + ": this java sample is never closed, so it runs to the end of the file"));
      return;
    }
    if (fence.content().size() > MAX_SAMPLE_LINES) {
      out.add(new Violation("SAMPLE_TOO_LARGE", file, "line " + fence.openLine() + ": a sample is at most " + MAX_SAMPLE_LINES + " lines; split it or tag it no-compile"));
      return;
    }
    List<String> errors;
    try {
      errors = compile(tag.mode(), fence.content(), fence);
    } catch (TimeoutException e) {
      out.add(new Violation("SAMPLE_CHECK_TIMEOUT", file, "line " + fence.openLine() + ": compiling this sample took longer than " + timeoutMillis + " ms"));
      return;
    }
    if (tag.noCompileReason() == null) {
      for (String error : errors) {
        out.add(new Violation("BROKEN_CODE_SAMPLE", file, error));
      }
    } else if (errors.isEmpty()) {
      out.add(
          new Violation(
              "STALE_SAMPLE_TAG", file,
              "line " + fence.openLine() + ": this sample is tagged no-compile (" + tag.noCompileReason() + ") but it compiles; remove the tag"));
    }
  }

  // ---- compiling

  record Diag(long line, String message) {}

  private List<String> compile(Mode mode, List<String> content, Fence fence) throws TimeoutException {
    String body = String.join("\n", content) + "\n";
    String source;
    String className;
    int offset;
    switch (mode) {
      case SNIPPET -> {
        String header = String.join("\n", HARNESS_IMPORTS) + "\n@SuppressWarnings(\"all\")\nfinal class Snippet {\n  void snippet() throws Throwable {\n";
        source = header + body + "  }\n}\n";
        className = "Snippet";
        offset = (int) header.lines().count();
      }
      case MEMBERS -> {
        String header = String.join("\n", HARNESS_IMPORTS) + "\n@SuppressWarnings(\"all\")\nfinal class Snippet {\n";
        source = header + body + "}\n";
        className = "Snippet";
        offset = (int) header.lines().count();
      }
      default -> {
        source = body;
        className = publicTypeName(body);
        offset = 0;
      }
    }
    ExecutorService pool = Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "code-sample-compiler");
      t.setDaemon(true);
      return t;
    });
    List<Diag> diagnostics;
    try {
      Future<List<Diag>> result = pool.submit(() -> javac.compile(className, source));
      diagnostics = result.get(timeoutMillis, TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new TimeoutException("interrupted");
    } catch (ExecutionException e) {
      return List.of("line " + fence.openLine() + ": the compiler failed on this sample: " + e.getCause());
    } finally {
      pool.shutdownNow();
    }
    List<String> errors = new ArrayList<>();
    for (Diag d : diagnostics) {
      if (errors.size() == MAX_ERRORS_REPORTED) {
        break;
      }
      long inSample = d.line() - offset;
      long line = inSample >= 1 && inSample <= content.size() ? fence.firstContentLine() + inSample - 1 : fence.openLine();
      errors.add("line " + line + ": " + d.message());
    }
    return errors;
  }

  /** The name of the public top-level type of a complete unit, else {@code Sample}. */
  static String publicTypeName(String source) {
    Matcher m = Pattern.compile("(?m)^\\s*public\\s+(?:(?:final|abstract|sealed|non-sealed|strictfp)\\s+)*(?:class|interface|enum|record|@interface)\\s+([A-Za-z_$][\\w$]*)").matcher(source);
    return m.find() ? m.group(1) : "Sample";
  }

  static List<Diag> javac(String className, String source) throws IOException {
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    if (compiler == null) {
      throw new IOException("no JDK compiler is available; run on a JDK");
    }
    DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
    try (StandardJavaFileManager standard = compiler.getStandardFileManager(diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
      standard.setLocation(StandardLocation.CLASS_PATH, List.of());
      JavaFileManager discarding =
          new ForwardingJavaFileManager<>(standard) {
            @Override
            public JavaFileObject getJavaFileForOutput(Location location, String name, JavaFileObject.Kind kind, FileObject sibling) {
              return new SimpleJavaFileObject(URI.create("mem:///" + name.replace('.', '/') + kind.extension), kind) {
                @Override
                public OutputStream openOutputStream() {
                  return new ByteArrayOutputStream();
                }
              };
            }
          };
      JavaFileObject unit =
          new SimpleJavaFileObject(URI.create("string:///" + className + ".java"), JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
              return source;
            }
          };
      boolean ok =
          compiler
              .getTask(null, discarding, diagnostics, List.of("-proc:none", "--release", "25", "-Xlint:none", "-implicit:none"), null, List.of(unit))
              .call();
      List<Diag> errors = new ArrayList<>();
      for (Diagnostic<? extends JavaFileObject> d : diagnostics.getDiagnostics()) {
        if (d.getKind() == Diagnostic.Kind.ERROR) {
          errors.add(new Diag(d.getLineNumber(), describe(d.getMessage(Locale.ROOT))));
        }
      }
      if (!ok && errors.isEmpty()) {
        errors.add(new Diag(0, "the compiler reported a failure without a message"));
      }
      return errors;
    }
  }

  /** The first line of a compiler message, plus its {@code symbol:} line, which is what "cannot find symbol" is about. */
  static String describe(String message) {
    List<String> lines = message.lines().toList();
    String first = lines.isEmpty() ? message : lines.get(0);
    return lines.stream()
        .skip(1)
        .map(String::strip)
        .filter(l -> l.startsWith("symbol:"))
        .findFirst()
        .map(symbol -> first + " (" + symbol + ")")
        .orElse(first);
  }

  /** {@code CodeSampleChecker <repoRoot>}: prints each violation; exit 0 when none, 4 when there are some, 1 on usage. */
  public static void main(String[] args) throws IOException {
    if (args.length != 1) {
      System.err.println("usage: CodeSampleChecker <repoRoot>");
      System.exit(1);
    }
    List<Violation> violations = check(Path.of(args[0]));
    violations.forEach(v -> System.out.println(v.code() + " " + v.file() + ": " + v.message()));
    System.out.println(violations.isEmpty() ? "ok: every java code sample compiles or says why not" : violations.size() + " violation(s)");
    System.exit(violations.isEmpty() ? 0 : 4);
  }
}

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Breaks BlueprintCheck.java on purpose, one change at a time, and requires the fixtures (or, for
 * the constants of the plan, the real blueprint) to notice each break. The checker's own source is
 * never touched: every mutant is written to a temporary directory, compiled there, and run there.
 *
 * <p>usage: java BlueprintMutants.java &lt;BlueprintCheck.java&gt; &lt;fixtures dir&gt; &lt;repo root&gt; &lt;javac&gt; &lt;java&gt;
 *
 * <p>mutants.tsv, in the fixtures directory, has four tab-separated columns: a name, the exact text to
 * replace (it must occur exactly once), the replacement (may be empty), and the fixtures that must
 * fail because of it, comma-separated, or REAL when the real blueprint must fail instead.
 */
public final class BlueprintMutants {

  record Mutant(String name, String search, String replacement, List<String> expected) {}

  public static void main(String[] args) throws Exception {
    if (args.length != 5) {
      System.err.println("usage: BlueprintMutants.java <BlueprintCheck.java> <fixtures dir> <repo root> <javac> <java>");
      System.exit(2);
    }
    Path source = Path.of(args[0]);
    Path fixtures = Path.of(args[1]);
    Path repo = Path.of(args[2]);
    String javac = args[3];
    String java = args[4];

    String original = Files.readString(source, StandardCharsets.UTF_8);
    String before = sha(original);
    List<Mutant> mutants = read(fixtures.resolve("mutants.tsv"));
    Path work = Files.createTempDirectory("blueprint-mutants");
    int killed = 0;
    int survived = 0;
    int invalid = 0;
    try {
      // the unmodified checker must pass both the fixtures and the real blueprint
      Outcome base = evaluate(original, work.resolve("baseline"), fixtures, repo, javac, java);
      if (base.compileError != null || !base.failingFixtures.isEmpty() || base.realExit != 0 || base.selfTestExit != 0) {
        System.out.println("BASELINE FAILED: the unmodified checker must pass the fixtures and the real blueprint");
        System.out.println(base);
        System.exit(1);
      }
      System.out.println("baseline: the unmodified checker passes every fixture and the real blueprint");

      for (Mutant m : mutants) {
        int count = occurrences(original, m.search());
        if (count != 1) {
          System.out.println("INVALID   " + m.name() + ": the search text occurs " + count + " times, not once");
          invalid++;
          continue;
        }
        String mutated = original.replace(m.search(), m.replacement());
        Outcome o = evaluate(mutated, work.resolve(m.name()), fixtures, repo, javac, java);
        if (o.compileError != null) {
          System.out.println("INVALID   " + m.name() + ": the mutant does not compile: " + o.compileError);
          invalid++;
          continue;
        }
        boolean wantsReal = m.expected().equals(List.of("REAL"));
        boolean caught;
        String by;
        if (wantsReal) {
          caught = o.realExit != 0;
          by = "the real blueprint (exit " + o.realExit + ")";
        } else {
          caught = o.failingFixtures.containsAll(m.expected());
          by = "fixtures " + new TreeSet<>(o.failingFixtures);
        }
        if (caught) {
          System.out.println("killed    " + m.name() + "  by " + by);
          killed++;
        } else {
          System.out.println("SURVIVED  " + m.name() + "  expected " + m.expected() + " to fail; failing: " + new TreeSet<>(o.failingFixtures) + "; real exit " + o.realExit);
          survived++;
        }
      }
    } finally {
      deleteTree(work);
    }
    String after = sha(Files.readString(source, StandardCharsets.UTF_8));
    if (!before.equals(after)) {
      System.out.println("PROBLEM: the checker's source changed while the mutants ran");
      System.exit(1);
    }
    System.out.println("mutants: " + mutants.size() + ", killed " + killed + ", survived " + survived + ", invalid " + invalid
        + "; the checker's source is unchanged (sha-256 " + before.substring(0, 12) + ")");
    System.exit(survived + invalid == 0 ? 0 : 1);
  }

  record Outcome(String compileError, Set<String> failingFixtures, int selfTestExit, int realExit) {}

  private static Outcome evaluate(String text, Path dir, Path fixtures, Path repo, String javac, String java) throws IOException, InterruptedException {
    Files.createDirectories(dir.resolve("classes"));
    Files.writeString(dir.resolve("BlueprintCheck.java"), text, StandardCharsets.UTF_8);
    Run compile = exec(List.of(javac, "-d", dir.resolve("classes").toString(), dir.resolve("BlueprintCheck.java").toString()));
    if (compile.exit != 0) {
      return new Outcome(compile.output.lines().findFirst().orElse("javac failed"), Set.of(), -1, -1);
    }
    String classes = dir.resolve("classes").toString();
    Run self = exec(List.of(java, "-cp", classes, "BlueprintCheck", "--self-test", fixtures.toString(), "--repo", repo.toString()));
    Set<String> failing = new TreeSet<>();
    for (String line : self.output.split("\\R")) {
      if (line.startsWith("FAIL ")) {
        failing.add(line.substring(5).split("\\s+")[0]);
      }
    }
    if (self.exit != 0 && failing.isEmpty()) {
      failing.add("(self-test crashed or reported a rule without a fixture)");
    }
    Run real = exec(List.of(java, "-cp", classes, "BlueprintCheck", "--dir", repo.resolve("docs/curriculum").toString(), "--repo", repo.toString()));
    return new Outcome(null, failing, self.exit, real.exit);
  }

  private record Run(int exit, String output) {}

  private static Run exec(List<String> command) throws IOException, InterruptedException {
    Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
    String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    return new Run(p.waitFor(), out);
  }

  private static List<Mutant> read(Path file) throws IOException {
    List<Mutant> out = new ArrayList<>();
    for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
      if (line.isBlank() || line.startsWith("#")) {
        continue;
      }
      String[] c = line.split("\t", -1);
      if (c.length != 4) {
        throw new IOException("mutants.tsv needs four tab-separated columns: " + line);
      }
      out.add(new Mutant(c[0], c[1], c[2], Arrays.asList(c[3].split(","))));
    }
    return out;
  }

  private static int occurrences(String text, String search) {
    int count = 0;
    for (int i = text.indexOf(search); i >= 0; i = text.indexOf(search, i + search.length())) {
      count++;
    }
    return count;
  }

  private static String sha(String text) throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
  }

  private static void deleteTree(Path root) {
    try (var walk = Files.walk(root)) {
      walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
    } catch (IOException e) {
      // a temporary directory
    }
  }
}

import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import com.interviewlab.lab.curriculum.model.Violation;
import com.interviewlab.lab.curriculum.validate.CurriculumValidator;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Runs the repository's real curriculum loader and validators and prints what they say about one
 * unit, for unit-dod-check.sh. Nothing is reimplemented here: the facts come from
 * {@link UnitLoader} and the violations from {@link CurriculumValidator}.
 *
 * <p>usage (with the lab-curriculum classpath): java UnitDodProbe.java &lt;repository root&gt;
 * &lt;unit id&gt; &lt;unit directory relative to curriculum/&gt; &lt;package path, with slashes&gt;
 *
 * <p>Output, one item per line: {@code loaded=true|false}, {@code violation=CODE<TAB>file<TAB>message}
 * for each violation that concerns the unit, {@code elsewhere=N} for the violations of other units,
 * and {@code meta.<key>=<value>} for the unit's metadata when it loaded. Exit 0, or 2 when the
 * validators could not run.
 */
public final class UnitDodProbe {

  public static void main(String[] args) throws Exception {
    if (args.length != 4) {
      System.err.println("usage: UnitDodProbe.java <repository root> <unit id> <unit directory> <package path>");
      System.exit(2);
    }
    Path repo = Path.of(args[0]).toAbsolutePath().normalize();
    String id = args[1];
    Path unitDir = repo.resolve("curriculum").resolve(args[2]).normalize();
    String packagePath = args[3];

    List<Violation> all;
    UnitLoader.Loaded loaded;
    try {
      loaded = UnitLoader.load(repo.resolve("curriculum"));
      all = CurriculumValidator.validate(repo);
    } catch (Exception e) {
      System.out.println("error=" + e.getClass().getSimpleName() + ": " + e.getMessage());
      System.exit(2);
      return;
    }

    LoadedUnit unit = loaded.units().stream().filter(u -> id.equals(u.metadata().id())).findFirst().orElse(null);
    System.out.println("loaded=" + (unit != null));

    int elsewhere = 0;
    for (Violation v : all) {
      String file = v.file() == null ? "" : v.file().toAbsolutePath().normalize().toString();
      boolean concerns = file.startsWith(unitDir.toString())
          || file.contains("/NC-" + id + "-")
          || (!packagePath.isEmpty() && file.contains("/" + packagePath + "/"))
          || (v.message() != null && v.message().contains(id));
      if (concerns) {
        String shown = file.startsWith(repo.toString()) ? repo.relativize(Path.of(file)).toString() : file;
        System.out.println("violation=" + v.code() + "\t" + shown + "\t" + String.valueOf(v.message()).replace('\n', ' '));
      } else {
        elsewhere++;
      }
    }
    System.out.println("elsewhere=" + elsewhere);

    if (unit != null) {
      UnitMetadata m = unit.metadata();
      Path curriculum = repo.resolve("curriculum");
      System.out.println("meta.path=" + curriculum.relativize(unit.unitDir()).toString().replace('\\', '/'));
      System.out.println("meta.id=" + m.id());
      System.out.println("meta.title=" + m.title());
      System.out.println("meta.domain=" + m.domain());
      System.out.println("meta.level=" + m.level());
      System.out.println("meta.topic=" + m.topic());
      System.out.println("meta.subtopic=" + m.subtopic());
      System.out.println("meta.order=" + m.order());
      System.out.println("meta.prerequisites=" + String.join(",", new TreeSet<>(m.prerequisites())));
      System.out.println("meta.patterns=" + String.join(",", new TreeSet<>(m.patterns())));
      System.out.println("meta.objectives=" + String.join(" | ", m.objectives()));
      System.out.println("meta.competencies=" + String.join(",", new TreeSet<>(m.competencies())));
      System.out.println("meta.effort=" + m.effort());
      System.out.println("meta.exercises=" + String.join(",", m.exercises()));
      System.out.println("meta.package=" + (m.starter() == null ? "" : m.starter().packageName()));
      System.out.println("meta.mainRoot=" + (m.starter() == null ? "" : m.starter().mainRoot()));
      System.out.println("meta.overlay=" + (m.reference() == null ? "" : m.reference().overlay()));
      List<String> selectors = m.tests() == null || m.tests().selectors() == null ? new ArrayList<>() : m.tests().selectors();
      System.out.println("meta.selectors=" + String.join(",", selectors));
    }
  }
}

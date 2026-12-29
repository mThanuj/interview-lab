package com.interviewlab.lab.cli;

import com.interviewlab.lab.curriculum.load.UnitLoader;
import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import com.interviewlab.lab.curriculum.model.UnitMetadata;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** The units of the repository's curriculum, as the CLI sees them. */
final class Catalog {

  private final Path repoRoot;
  private final List<LoadedUnit> units;

  private Catalog(Path repoRoot, List<LoadedUnit> units) {
    this.repoRoot = repoRoot;
    this.units = units;
  }

  static Catalog load(Path repoRoot) throws IOException {
    UnitLoader.Loaded loaded = UnitLoader.load(repoRoot.resolve("curriculum"));
    if (!loaded.violations().isEmpty()) {
      throw new IOException(
          "the curriculum has unreadable units (run `lab doctor`): " + loaded.violations().get(0).message());
    }
    return new Catalog(
        repoRoot,
        loaded.units().stream().sorted(Comparator.comparing((LoadedUnit u) -> u.metadata().id())).toList());
  }

  List<LoadedUnit> units() {
    return units;
  }

  Optional<LoadedUnit> find(String id) {
    return units.stream().filter(u -> u.metadata().id().equals(id)).findFirst();
  }

  /** The module directory name under {@code modules/}, from the unit's starter root. */
  static String moduleDir(UnitMetadata m) {
    String root = m.starter().mainRoot();
    String[] parts = root.split("/");
    if (parts.length < 2 || !parts[0].equals("modules")) {
      throw new IllegalArgumentException(m.id() + ": starter.mainRoot must be under modules/, got " + root);
    }
    return parts[1];
  }

  Path moduleRoot(UnitMetadata m) {
    return repoRoot.resolve("modules").resolve(moduleDir(m));
  }

  Path starterDir(UnitMetadata m) {
    return repoRoot.resolve(m.starter().mainRoot()).resolve(m.starter().packageName().replace('.', '/'));
  }

  Path overlayDir(UnitMetadata m) {
    return repoRoot.resolve(m.reference().overlay()).resolve(m.starter().packageName().replace('.', '/'));
  }
}

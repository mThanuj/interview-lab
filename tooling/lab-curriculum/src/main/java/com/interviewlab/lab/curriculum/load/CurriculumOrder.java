package com.interviewlab.lab.curriculum.load;

import com.interviewlab.lab.curriculum.load.UnitLoader.LoadedUnit;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The learning order of units (Independent Review 004, F-018). It is the curriculum's own
 * convention and nothing else: the numeric prefixes of the domain, level, topic, and subtopic
 * directories, then the unit's {@code order} (whose value must equal its directory prefix, which
 * the validator enforces). Identifiers play no part, so they stay stable when units move. Prefixes
 * compare as numbers, not text, with no locale involved, and ties and unparsable layouts fall back
 * to the unit's path (always written with {@code /}) and then its id, so the result is the same on
 * every operating system and in whatever order the filesystem lists the units.
 */
public final class CurriculumOrder {

  private static final Pattern PREFIXED = Pattern.compile("(\\d{3})-.+");
  /** Directory levels that carry an ordering prefix: domain, level, topic, subtopic, unit. */
  static final int DEPTH = 5;

  private CurriculumOrder() {}

  /** The units in learning order. */
  public static List<LoadedUnit> sort(List<LoadedUnit> units, Path curriculumRoot) {
    List<LoadedUnit> sorted = new ArrayList<>(units);
    sorted.sort(comparator(curriculumRoot));
    return List.copyOf(sorted);
  }

  public static Comparator<LoadedUnit> comparator(Path curriculumRoot) {
    return Comparator.<LoadedUnit, int[]>comparing(u -> key(u, curriculumRoot), CurriculumOrder::compare)
        .thenComparing(u -> relative(u, curriculumRoot))
        .thenComparing(u -> String.valueOf(u.metadata().id()));
  }

  /**
   * The numeric prefixes of a unit's directories, domain first. A unit not laid out as
   * {@code domain/level/topic/subtopic/unit} (reported as {@code BAD_LAYOUT}) gets
   * {@link Integer#MAX_VALUE} throughout, and an unnumbered directory gets it at its level, so such
   * a unit sorts after every well-formed one.
   */
  public static int[] key(LoadedUnit unit, Path curriculumRoot) {
    int[] key = new int[DEPTH];
    java.util.Arrays.fill(key, Integer.MAX_VALUE);
    Path rel = curriculumRoot.relativize(unit.unitDir());
    if (rel.getNameCount() != DEPTH) {
      return key;
    }
    for (int i = 0; i < Math.min(DEPTH, rel.getNameCount()); i++) {
      Matcher m = PREFIXED.matcher(rel.getName(i).toString());
      if (m.matches()) {
        key[i] = Integer.parseInt(m.group(1));
      }
    }
    return key;
  }

  private static int compare(int[] a, int[] b) {
    for (int i = 0; i < a.length; i++) {
      int c = Integer.compare(a[i], b[i]);
      if (c != 0) {
        return c;
      }
    }
    return 0;
  }

  private static String relative(LoadedUnit unit, Path curriculumRoot) {
    return curriculumRoot.relativize(unit.unitDir()).toString().replace('\\', '/');
  }
}

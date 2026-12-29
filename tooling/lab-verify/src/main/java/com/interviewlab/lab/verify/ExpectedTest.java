package com.interviewlab.lab.verify;

/**
 * One test method that a verification run must execute, as the plan derived from the test sources
 * (Independent Review 002, F-007). The classifier requires every expected test to appear in the
 * run's reports; it never infers completeness from Surefire's declared test count, because a
 * filtered run (for example {@code -Dtest=Class#method}) declares exactly the subset it ran.
 *
 * <p>How invocations appear in a Surefire report, observed with Surefire 3.7.0 and JUnit 6.1.3
 * (fixtures {@code surefire/DynTest.xml} and {@code surefire/NamedTest.xml}):
 *
 * <ul>
 *   <li>{@link Kind#SINGLE}, an ordinary {@code @Test}: one case named {@code method}, or {@code
 *       method(ParamTypes)} when it declares parameters such as {@code TestInfo}. Exactly one case.
 *   <li>{@link Kind#REPEATED}, {@code @RepeatedTest(n)} with a literal {@code n}: cases named
 *       {@code method()[1]} to {@code method()[n]}. Exactly those, each once.
 *   <li>{@link Kind#DYNAMIC}: {@code @ParameterizedTest}, {@code @TestFactory}, {@code
 *       @TestTemplate}, or a {@code @RepeatedTest} whose count is not a literal. Cases are named
 *       {@code method(ParamTypes)[i]}. The expected count cannot be known from the source, so the
 *       classifier requires at least one invocation, each index once, numbered 1 to k without gaps.
 *       A run that stops after the first k invocations cannot be told apart from a complete one;
 *       the report says so in its caveats.
 *   <li>{@link Kind#PROPERTY}, a jqwik {@code @Property} whose tries are fixed in the source
 *       (ADR-0014): one case named {@code method}, exactly like {@link Kind#SINGLE}. A passing
 *       property must also show, in the jqwik summary printed into its {@code system-out}, exactly
 *       the planned number of tries with none discarded and a seed ({@code
 *       surefire/jqwik-passing.xml}). A failing property stops at the falsifying try, so no try
 *       count is demanded of it.
 * </ul>
 *
 * @param className binary class name as Surefire reports it, such as {@code pkg.Outer$Inner}
 * @param method the method name
 * @param kind how the method's invocations are counted
 * @param invocations for {@link Kind#REPEATED}, the exact repetition count; for {@link
 *     Kind#PROPERTY}, the fixed number of tries; otherwise 0
 */
public record ExpectedTest(String className, String method, Kind kind, int invocations) {

  /** How many cases a test method yields in a report. */
  public enum Kind {
    SINGLE,
    REPEATED,
    DYNAMIC,
    PROPERTY
  }

  public ExpectedTest {
    if (className == null || className.isBlank() || method == null || method.isBlank() || kind == null) {
      throw new IllegalArgumentException("className, method, and kind are required");
    }
    if (kind == Kind.REPEATED && invocations < 1) {
      throw new IllegalArgumentException("a repeated test needs a positive repetition count");
    }
    if (kind == Kind.PROPERTY && invocations < 1) {
      throw new IllegalArgumentException("a property needs a positive number of tries");
    }
    if (kind != Kind.REPEATED && kind != Kind.PROPERTY && invocations != 0) {
      throw new IllegalArgumentException("only a repeated test has a repetition count and only a property has tries");
    }
  }

  public static ExpectedTest single(String className, String method) {
    return new ExpectedTest(className, method, Kind.SINGLE, 0);
  }

  public static ExpectedTest repeated(String className, String method, int count) {
    return new ExpectedTest(className, method, Kind.REPEATED, count);
  }

  public static ExpectedTest dynamic(String className, String method) {
    return new ExpectedTest(className, method, Kind.DYNAMIC, 0);
  }

  /** A jqwik property with exactly {@code tries} tries, as fixed in its source. */
  public static ExpectedTest property(String className, String method, int tries) {
    return new ExpectedTest(className, method, Kind.PROPERTY, tries);
  }

  /** {@code pkg.Class#method}. */
  public String id() {
    return className + "#" + method;
  }
}

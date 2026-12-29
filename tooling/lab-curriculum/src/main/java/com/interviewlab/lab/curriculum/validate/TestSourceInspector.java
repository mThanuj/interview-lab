package com.interviewlab.lab.curriculum.validate;

import com.interviewlab.lab.verify.ExpectedTest;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.ImportTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.PrimitiveTypeTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.JavacTask;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import javax.lang.model.element.Modifier;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/**
 * Parses a Java test source with the JDK's own parser, so comments, string literals, helper
 * methods, and non-test methods are not mistaken for tests. It parses only; it does not resolve
 * types, so it needs no classpath.
 */
final class TestSourceInspector {

  private static final Set<String> VOID_TEST_ANNOTATIONS =
      Set.of("Test", "ParameterizedTest", "RepeatedTest");
  private static final Set<String> JUNIT_TEST_ANNOTATIONS =
      Set.of("Test", "ParameterizedTest", "RepeatedTest", "TestFactory", "TestTemplate");
  /** jqwik's test annotations (ADR-0014); {@code @Property} may return a boolean, so it is not in the void set. */
  private static final Set<String> JQWIK_TEST_ANNOTATIONS = Set.of("Property", "Example");
  private static final Set<String> TEST_ANNOTATIONS = unionOf(JUNIT_TEST_ANNOTATIONS, JQWIK_TEST_ANNOTATIONS);
  private static final String JQWIK_PACKAGE = "net.jqwik.api";
  private static final String JUNIT_PACKAGE = "org.junit.jupiter.api";

  private static Set<String> unionOf(Set<String> a, Set<String> b) {
    Set<String> all = new HashSet<>(a);
    all.addAll(b);
    return Set.copyOf(all);
  }

  /**
   * What a source file imports, so that an annotation written by its simple name can be resolved
   * to its package without a classpath. {@code explicit} holds the single-type imports, {@code
   * wildcards} the packages of the {@code import p.*;} lines.
   */
  private record Imports(Set<String> explicit, Set<String> wildcards) {
    static Imports of(CompilationUnitTree unit) {
      Set<String> explicit = new HashSet<>();
      Set<String> wildcards = new HashSet<>();
      for (ImportTree i : unit.getImports()) {
        if (i.isStatic()) {
          continue;
        }
        String name = i.getQualifiedIdentifier().toString();
        if (name.endsWith(".*")) {
          wildcards.add(name.substring(0, name.length() - 2));
        } else {
          explicit.add(name);
        }
      }
      return new Imports(explicit, wildcards);
    }

    /** The fully qualified name {@code simple} stands for, or null when imports alone cannot say. */
    String resolve(String simple) {
      for (String name : explicit) {
        if (name.endsWith("." + simple)) {
          return name;
        }
      }
      boolean jqwik = wildcards.contains(JQWIK_PACKAGE);
      boolean junit = wildcards.contains(JUNIT_PACKAGE);
      if (jqwik != junit) {
        return (jqwik ? JQWIK_PACKAGE : JUNIT_PACKAGE) + "." + simple;
      }
      return null;
    }
  }

  /** What is known about the file being read: its name for messages, whether it holds jqwik tests, its imports. */
  private record Source(Path file, boolean jqwik, Imports imports) {

    /**
     * jqwik ignores JUnit's {@code @Tag} and {@code @Disabled}: it takes only its own (ADR-0014). In a
     * jqwik source the annotation must therefore be jqwik's, or the plan would show a tag or a skip
     * that the run never sees (a "tagged" property that the default build then runs). Anywhere else
     * the simple name is enough, as it always was.
     */
    void requireJqwik(AnnotationTree annotation, String simple) throws IOException {
      if (!jqwik) {
        return;
      }
      String written = annotation.getAnnotationType().toString();
      String type = written.contains(".") ? written : imports.resolve(simple);
      String wanted = JQWIK_PACKAGE + "." + simple;
      if (type == null) {
        throw new IOException(
            file.getFileName() + ": cannot tell whether @" + simple + " is " + wanted + " or JUnit's; import " + wanted + " explicitly");
      }
      if (!type.equals(wanted)) {
        throw new IOException(
            file.getFileName() + ": @" + simple + " here is " + type + ", which jqwik ignores, so the property would not be "
                + (simple.equals("Tag") ? "tagged" : "disabled") + " when it runs; use " + wanted);
      }
    }
  }

  /** One executable JUnit test method. */
  record TestMethod(String name) {}

  /**
   * One test method as the run plan sees it (Independent Review 002, F-007). A disabled method is
   * included on purpose: it is part of the required scope, and JUnit reports it as skipped, which
   * prevents completion.
   *
   * @param kind how its invocations appear in a report
   * @param repetitions the literal repetition count of a {@code @RepeatedTest}, or the fixed tries of
   *     a jqwik {@code @Property}, else 0
   * @param tags the method's own {@code @Tag} values
   */
  record PlannedMethod(
      String name, ExpectedTest.Kind kind, int repetitions, Set<String> tags, boolean disabled) {}

  /**
   * One class that can hold tests: a top-level class or a {@code @Nested} class.
   *
   * @param binaryName the name Surefire reports, such as {@code pkg.Outer$Inner}
   * @param tags {@code @Tag} values on this class and every enclosing class
   */
  record PlannedClass(String binaryName, Set<String> tags, boolean disabled, List<PlannedMethod> methods) {}

  /**
   * What was found in one source file.
   *
   * @param qualifiedName package plus top-level class name
   * @param tags values of {@code @Tag} on the class
   * @param disabled whether the class is {@code @Disabled}
   * @param tests executable test methods by name; a method that is {@code @Disabled}, private,
   *     static, or has the wrong return type is not in this map
   * @param classes every top-level and {@code @Nested} class in the file that has test methods
   */
  record Inspected(
      String qualifiedName,
      Set<String> tags,
      boolean disabled,
      Map<String, TestMethod> tests,
      List<PlannedClass> classes) {}

  private TestSourceInspector() {}

  /** Returns the top-level class named after the file, or throws if the file does not parse. */
  static Inspected inspect(Path file) throws IOException {
    return inspect(file, true);
  }

  /**
   * Like {@link #inspect(Path)}, but with {@code requireNamedClass} false a file that declares no
   * class named after itself (a record, enum, or interface helper, say) yields an Inspected with no
   * tests instead of an error. Test discovery uses this so helpers of any kind are simply not tests.
   */
  static Inspected inspect(Path file, boolean requireNamedClass) throws IOException {
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    if (compiler == null) {
      throw new IOException("no JDK compiler is available to parse " + file + "; run on a JDK");
    }
    DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
    try (StandardJavaFileManager files = compiler.getStandardFileManager(diagnostics, null, null)) {
      JavacTask task =
          (JavacTask)
              compiler.getTask(
                  null,
                  files,
                  diagnostics,
                  List.of("-proc:none", "--release", "25"),
                  null,
                  files.getJavaFileObjects(file));
      Iterable<? extends CompilationUnitTree> units = task.parse();
      for (Diagnostic<? extends JavaFileObject> d : diagnostics.getDiagnostics()) {
        if (d.getKind() == Diagnostic.Kind.ERROR) {
          throw new IOException("cannot parse " + file.getFileName() + ": " + d.getMessage(null));
        }
      }
      String expected = file.getFileName().toString().replaceFirst("\\.java$", "");
      Inspected main = null;
      List<PlannedClass> all = new ArrayList<>();
      for (CompilationUnitTree unit : units) {
        String pkg = unit.getPackageName() == null ? "" : unit.getPackageName().toString();
        Source source = new Source(file, usesJqwik(unit), Imports.of(unit));
        for (Tree type : unit.getTypeDecls()) {
          if (type instanceof ClassTree cls && cls.getKind() == Tree.Kind.CLASS) {
            String binary = pkg.isEmpty() ? cls.getSimpleName().toString() : pkg + "." + cls.getSimpleName();
            collect(source, binary, cls, Set.of(), all);
            if (cls.getSimpleName().contentEquals(expected)) {
              main = describe(pkg, cls);
            }
          }
        }
      }
      if (main == null) {
        if (requireNamedClass) {
          throw new IOException(file.getFileName() + " has no top-level class " + expected);
        }
        main = new Inspected(expected, Set.of(), false, Map.of(), List.of());
      }
      return new Inspected(main.qualifiedName(), main.tags(), main.disabled(), main.tests(), List.copyOf(all));
    } catch (IllegalStateException | IllegalArgumentException e) {
      throw new IOException("cannot parse " + file.getFileName() + ": " + e.getMessage(), e);
    }
  }

  private static Inspected describe(String pkg, ClassTree cls) {
    Set<String> tags = new HashSet<>();
    boolean disabled = false;
    for (AnnotationTree annotation : cls.getModifiers().getAnnotations()) {
      String name = simpleName(annotation);
      if (name.equals("Tag")) {
        stringValue(annotation).ifPresent(tags::add);
      } else if (name.equals("Disabled")) {
        disabled = true;
      }
    }
    Map<String, TestMethod> tests = new HashMap<>();
    for (Tree member : cls.getMembers()) {
      if (member instanceof MethodTree method && isExecutableTest(method)) {
        tests.put(method.getName().toString(), new TestMethod(method.getName().toString()));
      }
    }
    String qualified = pkg.isEmpty() ? cls.getSimpleName().toString() : pkg + "." + cls.getSimpleName();
    return new Inspected(qualified, Set.copyOf(tags), disabled, Map.copyOf(tests), List.of());
  }

  /** Adds this class, if it has tests, and every {@code @Nested} class inside it, to {@code out}. */
  private static void collect(
      Source source, String binaryName, ClassTree cls, Set<String> outerTags, List<PlannedClass> out)
      throws IOException {
    Path file = source.file();
    Set<String> tags = new HashSet<>(outerTags);
    boolean disabled = false;
    for (AnnotationTree annotation : cls.getModifiers().getAnnotations()) {
      String name = simpleName(annotation);
      if (name.equals("Tag")) {
        source.requireJqwik(annotation, "Tag");
        stringValue(annotation).ifPresent(tags::add);
      } else if (name.equals("Tags")) {
        throw new IOException(file.getFileName() + ": @Tags is not supported; repeat @Tag instead");
      } else if (name.equals("Disabled")) {
        source.requireJqwik(annotation, "Disabled");
        disabled = true;
      } else if (name.equals("Group")) {
        throw groupsUnsupported(file);
      }
    }
    rejectMixedFrameworks(file, binaryName, cls);
    List<PlannedMethod> methods = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    for (Tree member : cls.getMembers()) {
      if (member instanceof MethodTree method) {
        PlannedMethod planned = plannedMethod(source, method);
        if (planned != null) {
          if (!seen.add(planned.name())) {
            throw new IOException(
                file.getFileName() + ": test method name " + planned.name() + " is overloaded in " + binaryName
                    + "; the run plan matches methods by name, so test methods must have distinct names");
          }
          methods.add(planned);
        }
      }
    }
    boolean looksLikeATest = !methods.isEmpty() || cls.getSimpleName().toString().matches(".*Tests?");
    if (looksLikeATest && (cls.getExtendsClause() != null || !cls.getImplementsClause().isEmpty())) {
      throw new IOException(
          file.getFileName() + ": " + binaryName + " extends or implements another type, so the tests it inherits"
              + " cannot be listed from the source; declare every test method in the class itself");
    }
    if (!methods.isEmpty()) {
      out.add(new PlannedClass(binaryName, Set.copyOf(tags), disabled, List.copyOf(methods)));
    }
    for (Tree member : cls.getMembers()) {
      if (member instanceof ClassTree nested && hasAnnotation(nested.getModifiers(), "Group")) {
        throw groupsUnsupported(file);
      }
      if (member instanceof ClassTree nested
          && nested.getKind() == Tree.Kind.CLASS
          && nested.getModifiers().getAnnotations().stream().anyMatch(a -> simpleName(a).equals("Nested"))) {
        collect(source, binaryName + "$" + nested.getSimpleName(), nested, tags, out);
      }
    }
  }

  /** The planned form of a test method, or null if it is not a test JUnit or jqwik would run. */
  private static PlannedMethod plannedMethod(Source source, MethodTree method) throws IOException {
    Path file = source.file();
    ModifiersTree modifiers = method.getModifiers();
    boolean disabled = false;
    boolean isTest = false;
    ExpectedTest.Kind kind = ExpectedTest.Kind.SINGLE;
    int repetitions = 0;
    Set<String> tags = new HashSet<>();
    for (AnnotationTree annotation : modifiers.getAnnotations()) {
      String name = simpleName(annotation);
      switch (name) {
        case "Disabled" -> {
          source.requireJqwik(annotation, "Disabled");
          disabled = true;
        }
        case "Tag" -> {
          source.requireJqwik(annotation, "Tag");
          stringValue(annotation).ifPresent(tags::add);
        }
        case "Tags" -> throw new IOException(file.getFileName() + ": @Tags is not supported; repeat @Tag instead");
        case "Test" -> isTest = true;
        case "Example" -> isTest = true;
        case "Property" -> {
          isTest = true;
          OptionalInt tries = fixedTries(annotation, method);
          if (tries.isPresent()) {
            kind = ExpectedTest.Kind.PROPERTY;
            repetitions = tries.getAsInt();
          } else {
            kind = ExpectedTest.Kind.DYNAMIC;
          }
        }
        case "RepeatedTest" -> {
          isTest = true;
          OptionalInt literal = literalRepetitions(annotation);
          if (literal.isPresent() && literal.getAsInt() >= 1) {
            kind = ExpectedTest.Kind.REPEATED;
            repetitions = literal.getAsInt();
          } else {
            kind = ExpectedTest.Kind.DYNAMIC;
          }
        }
        case "TestFactory", "TestTemplate" -> {
          isTest = true;
          kind = ExpectedTest.Kind.DYNAMIC;
        }
        case "ParameterizedTest" -> {
          isTest = true;
          OptionalInt literal = literalInvocations(modifiers.getAnnotations());
          if (literal.isPresent()) {
            kind = ExpectedTest.Kind.REPEATED;
            repetitions = literal.getAsInt();
          } else {
            kind = ExpectedTest.Kind.DYNAMIC;
          }
        }
        default -> {}
      }
    }
    if (!isTest
        || modifiers.getFlags().contains(Modifier.PRIVATE)
        || modifiers.getFlags().contains(Modifier.STATIC)
        || modifiers.getFlags().contains(Modifier.ABSTRACT)) {
      return null;
    }
    return new PlannedMethod(method.getName().toString(), kind, repetitions, Set.copyOf(tags), disabled);
  }

  /**
   * The tries of a jqwik {@code @Property} whose run is fully fixed by its source (ADR-0014): a
   * literal {@code tries} of at least 1, a literal non-blank {@code seed}, {@code generation =
   * RANDOMIZED} (any other mode may run fewer tries than asked, for instance an exhaustive one over
   * a small domain), and at least one {@code @ForAll} parameter (without one, jqwik prints no
   * report for a single try, and the property is an example). Anything less is empty, which plans
   * the property as dynamic: its coverage cannot be established.
   */
  private static OptionalInt fixedTries(AnnotationTree annotation, MethodTree method) {
    OptionalInt tries = OptionalInt.empty();
    boolean seed = false;
    boolean randomized = false;
    for (ExpressionTree argument : annotation.getArguments()) {
      if (!(argument instanceof AssignmentTree assignment)) {
        return OptionalInt.empty();
      }
      String key = assignment.getVariable().toString();
      ExpressionTree value = assignment.getExpression();
      switch (key) {
        case "tries" -> {
          if (value instanceof LiteralTree literal && literal.getValue() instanceof Integer n && n >= 1) {
            tries = OptionalInt.of(n);
          }
        }
        case "seed" -> seed = value instanceof LiteralTree literal && literal.getValue() instanceof String text && !text.isBlank();
        case "generation" -> {
          String written = value.toString();
          randomized =
              written.equals("RANDOMIZED") || written.equals("GenerationMode.RANDOMIZED") || written.equals(JQWIK_PACKAGE + ".GenerationMode.RANDOMIZED");
        }
        default -> {}
      }
    }
    boolean forAll = false;
    for (VariableTree parameter : method.getParameters()) {
      forAll |= hasAnnotation(parameter.getModifiers(), "ForAll");
    }
    return seed && randomized && forAll ? tries : OptionalInt.empty();
  }

  private static boolean hasAnnotation(ModifiersTree modifiers, String simple) {
    return modifiers.getAnnotations().stream().anyMatch(a -> simpleName(a).equals(simple));
  }

  /** A source that uses jqwik's {@code @Property}, {@code @Example}, or {@code @Group} anywhere. */
  private static boolean usesJqwik(CompilationUnitTree unit) {
    boolean[] found = {false};
    new com.sun.source.util.TreeScanner<Void, Void>() {
      @Override
      public Void visitAnnotation(AnnotationTree annotation, Void unused) {
        String name = simpleName(annotation);
        found[0] |= name.equals("Property") || name.equals("Example") || name.equals("Group");
        return super.visitAnnotation(annotation, unused);
      }
    }.scan(unit, null);
    return found[0];
  }

  /** One class cannot hold both JUnit tests and jqwik properties: a tag on it would apply to only one engine. */
  private static void rejectMixedFrameworks(Path file, String binaryName, ClassTree cls) throws IOException {
    boolean jqwik = false;
    boolean junit = false;
    for (Tree member : cls.getMembers()) {
      if (member instanceof MethodTree method) {
        for (AnnotationTree annotation : method.getModifiers().getAnnotations()) {
          jqwik |= JQWIK_TEST_ANNOTATIONS.contains(simpleName(annotation));
          junit |= JUNIT_TEST_ANNOTATIONS.contains(simpleName(annotation));
        }
      }
    }
    if (jqwik && junit) {
      throw new IOException(
          file.getFileName() + ": " + binaryName + " declares both JUnit tests and jqwik properties; jqwik ignores JUnit's tags and"
              + " JUnit ignores jqwik's, so one class cannot be tagged for both. Put the properties in their own class");
    }
  }

  private static IOException groupsUnsupported(Path file) {
    return new IOException(
        file.getFileName() + ": @Group (nested jqwik containers) is not supported, because the run plan cannot list the properties"
            + " inside it; declare every property in the class itself");
  }

  /**
   * The invocation count of a {@code @ParameterizedTest} whose arguments are fully written out in
   * its source (Independent Review 003, F-016): exactly one argument-source annotation, and it is a
   * {@code @ValueSource} or {@code @CsvSource} holding a literal array. JUnit then runs one
   * invocation per element or row, named {@code method(types)[i]} like a repetition, so the test is
   * planned exactly. Anything else (a method source, an enum source, a null or empty source, several
   * sources, a text block, a constant instead of a literal, an empty array, a blank row) generates
   * its invocations at run time, so it stays {@link ExpectedTest.Kind#DYNAMIC}, whose coverage
   * cannot be established.
   */
  private static OptionalInt literalInvocations(List<? extends AnnotationTree> annotations) {
    AnnotationTree only = null;
    for (AnnotationTree annotation : annotations) {
      String name = simpleName(annotation);
      if (name.endsWith("Source") || name.endsWith("Sources") || name.equals("EmptySource") || name.equals("NullAndEmptySource")) {
        if (only != null) {
          return OptionalInt.empty();
        }
        only = annotation;
      }
    }
    if (only == null) {
      return OptionalInt.empty();
    }
    return switch (simpleName(only)) {
      case "ValueSource" -> valueSourceCount(only);
      case "CsvSource" -> csvSourceCount(only);
      default -> OptionalInt.empty();
    };
  }

  /** {@code @ValueSource(ints = {1, 2})}: one attribute whose value is a literal or a literal array. */
  private static OptionalInt valueSourceCount(AnnotationTree annotation) {
    if (annotation.getArguments().size() != 1 || !(annotation.getArguments().get(0) instanceof AssignmentTree assignment)) {
      return OptionalInt.empty();
    }
    ExpressionTree value = assignment.getExpression();
    if (value instanceof LiteralTree) {
      return OptionalInt.of(1);
    }
    if (value instanceof NewArrayTree array && array.getInitializers() != null && !array.getInitializers().isEmpty()) {
      boolean allLiterals = array.getInitializers().stream().allMatch(e -> e instanceof LiteralTree);
      return allLiterals ? OptionalInt.of(array.getInitializers().size()) : OptionalInt.empty();
    }
    return OptionalInt.empty();
  }

  /** {@code @CsvSource({"a,1", "b,2"})}: a literal array of non-blank rows, and no text block. */
  private static OptionalInt csvSourceCount(AnnotationTree annotation) {
    ExpressionTree rows = null;
    for (ExpressionTree argument : annotation.getArguments()) {
      if (argument instanceof AssignmentTree assignment) {
        if (assignment.getVariable().toString().equals("value")) {
          rows = assignment.getExpression();
        }
      } else {
        rows = argument;
      }
    }
    if (rows instanceof LiteralTree) {
      rows = null;
    }
    if (!(rows instanceof NewArrayTree array) || array.getInitializers() == null || array.getInitializers().isEmpty()) {
      return OptionalInt.empty();
    }
    boolean allRows =
        array.getInitializers().stream()
            .allMatch(e -> e instanceof LiteralTree l && l.getValue() instanceof String text && !text.isBlank());
    return allRows ? OptionalInt.of(array.getInitializers().size()) : OptionalInt.empty();
  }

  /** The literal repetition count of {@code @RepeatedTest(n)} or {@code @RepeatedTest(value = n)}. */
  private static OptionalInt literalRepetitions(AnnotationTree annotation) {
    for (ExpressionTree argument : annotation.getArguments()) {
      ExpressionTree value = argument;
      if (argument instanceof AssignmentTree assignment) {
        if (!assignment.getVariable().toString().equals("value")) {
          continue;
        }
        value = assignment.getExpression();
      }
      return value instanceof LiteralTree literal && literal.getValue() instanceof Integer n
          ? OptionalInt.of(n)
          : OptionalInt.empty();
    }
    return OptionalInt.empty();
  }

  private static boolean isExecutableTest(MethodTree method) {
    ModifiersTree modifiers = method.getModifiers();
    boolean isTest = false;
    boolean needsVoid = false;
    for (AnnotationTree annotation : modifiers.getAnnotations()) {
      String name = simpleName(annotation);
      if (name.equals("Disabled")) {
        return false;
      }
      if (TEST_ANNOTATIONS.contains(name)) {
        isTest = true;
        needsVoid |= VOID_TEST_ANNOTATIONS.contains(name);
      }
    }
    if (!isTest
        || modifiers.getFlags().contains(Modifier.PRIVATE)
        || modifiers.getFlags().contains(Modifier.STATIC)
        || modifiers.getFlags().contains(Modifier.ABSTRACT)) {
      return false;
    }
    if (needsVoid) {
      Tree returnType = method.getReturnType();
      return returnType instanceof PrimitiveTypeTree primitive
          && primitive.getPrimitiveTypeKind().name().equals("VOID");
    }
    return true;
  }

  private static String simpleName(AnnotationTree annotation) {
    String type = annotation.getAnnotationType().toString();
    return type.substring(type.lastIndexOf('.') + 1);
  }

  /** The first string literal argument, written either as {@code @Tag("x")} or {@code value = "x"}. */
  private static java.util.Optional<String> stringValue(AnnotationTree annotation) {
    List<String> found = new ArrayList<>();
    for (ExpressionTree argument : annotation.getArguments()) {
      ExpressionTree value =
          argument instanceof AssignmentTree assignment ? assignment.getExpression() : argument;
      if (value instanceof LiteralTree literal && literal.getValue() instanceof String text) {
        found.add(text);
      }
    }
    return found.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(found.get(0));
  }
}

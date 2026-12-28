package com.interviewlab.lab.curriculum.validate;

import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.tree.PrimitiveTypeTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.JavacTask;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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
  private static final Set<String> TEST_ANNOTATIONS =
      Set.of("Test", "ParameterizedTest", "RepeatedTest", "TestFactory", "TestTemplate");

  /** One executable JUnit test method. */
  record TestMethod(String name) {}

  /**
   * What was found in one source file.
   *
   * @param qualifiedName package plus top-level class name
   * @param tags values of {@code @Tag} on the class
   * @param disabled whether the class is {@code @Disabled}
   * @param tests executable test methods by name; a method that is {@code @Disabled}, private,
   *     static, or has the wrong return type is not in this map
   */
  record Inspected(String qualifiedName, Set<String> tags, boolean disabled, Map<String, TestMethod> tests) {}

  private TestSourceInspector() {}

  /** Returns the top-level class named after the file, or throws if the file does not parse. */
  static Inspected inspect(Path file) throws IOException {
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
      for (CompilationUnitTree unit : units) {
        String pkg = unit.getPackageName() == null ? "" : unit.getPackageName().toString();
        for (Tree type : unit.getTypeDecls()) {
          if (type instanceof ClassTree cls && cls.getSimpleName().contentEquals(expected)) {
            return describe(pkg, cls);
          }
        }
      }
      throw new IOException(file.getFileName() + " has no top-level class " + expected);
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
    return new Inspected(qualified, Set.copyOf(tags), disabled, Map.copyOf(tests));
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

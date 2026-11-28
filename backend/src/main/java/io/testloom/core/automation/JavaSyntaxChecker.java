package io.testloom.core.automation;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.util.JavacTask;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.lang.model.element.Modifier;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/** Parses generated Java with the JDK's own compiler front end. It checks syntax only, not types. */
public final class JavaSyntaxChecker {

    public record Result(List<String> problems, Optional<String> publicClass) {
    }

    private JavaSyntaxChecker() {
    }

    public static Result check(String path, String source) {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            return new Result(List.of(path + ": syntax not checked; run TestLoom on a JDK, not a JRE."), Optional.empty());
        }
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        JavaFileObject file = new SimpleJavaFileObject(URI.create("string:///" + path), JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return source;
            }
        };
        JavacTask task = (JavacTask) compiler.getTask(null, null, diagnostics, List.of("-proc:none"), null, List.of(file));
        Optional<String> publicClass = Optional.empty();
        try {
            for (CompilationUnitTree unit : task.parse()) {
                publicClass = unit.getTypeDecls().stream()
                    .filter(ClassTree.class::isInstance).map(ClassTree.class::cast)
                    .filter(c -> c.getModifiers().getFlags().contains(Modifier.PUBLIC))
                    .map(c -> c.getSimpleName().toString())
                    .findFirst();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        List<String> problems = new ArrayList<>();
        for (Diagnostic<? extends JavaFileObject> d : diagnostics.getDiagnostics()) {
            if (d.getKind() == Diagnostic.Kind.ERROR) {
                problems.add(path + ":" + d.getLineNumber() + ": " + d.getMessage(null));
            }
        }
        return new Result(problems, publicClass);
    }
}

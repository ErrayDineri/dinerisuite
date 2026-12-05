package dinerisuite.script;

import dinerisuite.extensions.ScriptLibraryPanel.Function;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Turns the text of a script, which is the body of its function's method, into
 * something that runs. Import lines may come anywhere a line starts; they are
 * moved to the top, and the lines of the script keep their numbers.
 */
public final class ScriptCompiler {

    private static final AtomicLong COUNT = new AtomicLong();
    private static final String PACKAGE = "dinerisuite.userscript";

    private ScriptCompiler() {}

    /** Whether this Java can compile scripts: a trimmed runtime may come without a compiler. */
    public static boolean available() { return ToolProvider.getSystemJavaCompiler() != null; }

    /** Load the compiler meanwhile, when there are scripts for it: the first use of it takes longest. */
    public static void warmUp() {
        if (!available()) return;
        Thread t = new Thread(() -> {
            try {
                for (Function f : Function.values()) {
                    if (ScriptLibrary.list(f).isEmpty()) continue;
                    compile("warm-up", Function.FILTER, "return true;").close();
                    return;
                }
            } catch (ScriptException | RuntimeException e) { dinerisuite.core.Debug.log("script compiler warm-up: " + e); }
        }, "script-warm-up");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    public static Script compile(String name, Function function, String text) throws ScriptException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new ScriptException("Scripts need a Java runtime that includes its compiler, and this one does not.");

        String className = "Script" + COUNT.incrementAndGet();
        StringBuilder imports = new StringBuilder(), body = new StringBuilder();
        for (String line : text.split("\n", -1)) {
            boolean isImport = line.strip().matches("import\\s+(static\\s+)?[\\w.]+(\\.\\*)?\\s*;");
            if (isImport) imports.append(line.strip()).append(' ');
            body.append(isImport ? "" : line).append('\n');
        }
        String head = "package " + PACKAGE + "; import java.util.*; import java.util.regex.*; import java.nio.charset.StandardCharsets;"
                + " import dinerisuite.core.*; import dinerisuite.script.*; " + imports
                + "public final class " + className + " { public static " + function.signature + " throws Exception {\n";
        String source = head + body + "}}\n";
        int firstLine = 2;

        DiagnosticCollector<JavaFileObject> problems = new DiagnosticCollector<>();
        Map<String, ByteArrayOutputStream> classes = new HashMap<>();
        boolean ok;
        try (StandardJavaFileManager standard = compiler.getStandardFileManager(problems, Locale.ROOT, null)) {
            JavaFileManager files = new ForwardingJavaFileManager<JavaFileManager>(standard) {
                @Override public JavaFileObject getJavaFileForOutput(Location where, String cls, JavaFileObject.Kind kind, FileObject sibling) {
                    return new SimpleJavaFileObject(URI.create("mem:///" + cls.replace('.', '/') + kind.extension), kind) {
                        @Override public OutputStream openOutputStream() {
                            return classes.computeIfAbsent(cls, c -> new ByteArrayOutputStream());
                        }
                    };
                }
            };
            JavaFileObject file = new SimpleJavaFileObject(URI.create("mem:///" + className + ".java"), JavaFileObject.Kind.SOURCE) {
                @Override public CharSequence getCharContent(boolean ignoreErrors) { return source; }
            };
            // No annotation processors: compiling a script must not run anything.
            ok = compiler.getTask(null, files, problems, List.of("-proc:none", "-classpath", classPath()), null, List.of(file)).call();
        } catch (java.io.IOException e) {
            throw new ScriptException("Could not compile " + name + ": " + e.getMessage(), e);
        }
        if (!ok) {
            StringBuilder b = new StringBuilder();
            for (Diagnostic<? extends JavaFileObject> d : problems.getDiagnostics()) {
                if (d.getKind() != Diagnostic.Kind.ERROR) continue;
                if (b.length() > 0) b.append('\n');
                long line = Math.max(1, d.getLineNumber() - firstLine + 1);
                b.append("Line ").append(line).append(": ").append(d.getMessage(Locale.ROOT));
            }
            throw new ScriptException(b.toString());
        }

        ClassLoader loader = new ClassLoader(ScriptCompiler.class.getClassLoader()) {
            @Override protected Class<?> findClass(String cls) throws ClassNotFoundException {
                ByteArrayOutputStream code = classes.get(cls);
                if (code == null) throw new ClassNotFoundException(cls);
                return defineClass(cls, code.toByteArray(), 0, code.size());
            }
        };
        try {
            String method = function.signature.replaceAll("^.*?(\\w+)\\(.*$", "$1");
            return new Script(name, function, loader.loadClass(PACKAGE + "." + className)
                    .getMethod(method, HttpRequestResponse.class, Utilities.class), firstLine);
        } catch (ReflectiveOperationException e) {
            throw new ScriptException("Could not load " + name + ": " + e, e);
        }
    }

    private static String classPath() {
        String path = System.getProperty("java.class.path", "");
        try {
            String own = java.nio.file.Path.of(HttpRequestResponse.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
            return path.isEmpty() ? own : path + java.io.File.pathSeparator + own;
        } catch (Exception e) {
            return path;
        }
    }
}

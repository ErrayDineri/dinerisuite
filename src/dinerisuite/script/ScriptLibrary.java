package dinerisuite.script;

import dinerisuite.extensions.ScriptLibraryPanel;
import dinerisuite.extensions.ScriptLibraryPanel.Function;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The saved scripts, compiled when they are first run and again after they change. */
public final class ScriptLibrary {

    public record Saved(String name, Function function, Path file) {}

    private record Cached(String text, Script script) {}

    private static final Map<Path, Cached> CACHE = new HashMap<>();

    private ScriptLibrary() {}

    public static Path folder(Function function) { return ScriptLibraryPanel.root().resolve(function.dir()); }

    /** The saved scripts of a function, by name. */
    public static List<Saved> list(Function function) { return list(function, folder(function)); }

    static List<Saved> list(Function function, Path folder) {
        List<Saved> out = new ArrayList<>();
        if (!Files.isDirectory(folder)) return out;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.java")) {
            for (Path f : files) out.add(new Saved(f.getFileName().toString().replaceAll("\\.java$", ""), function, f));
        } catch (IOException e) {
            dinerisuite.core.Debug.log("could not list scripts: " + e);
        }
        out.sort(Comparator.comparing(Saved::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    private static Path disabledFile() { return ScriptLibraryPanel.root().resolve("disabled-checks.txt"); }

    private static java.util.Set<String> disabled() {
        try {
            return new java.util.TreeSet<>(Files.readAllLines(disabledFile()));
        } catch (IOException e) {
            return new java.util.TreeSet<>();   // none has been switched off
        }
    }

    /** Whether audits run this scan check. One is enabled until it is switched off. */
    public static boolean enabled(Saved check) { return !disabled().contains(check.name()); }

    public static synchronized void setEnabled(String check, boolean on) throws IOException {
        java.util.Set<String> off = disabled();
        if (on ? !off.remove(check) : !off.add(check)) return;
        Files.createDirectories(disabledFile().getParent());
        Files.write(disabledFile(), off);
    }

    /** A copy of the script of the caller's own, to close when done. */
    public static Script open(Saved saved) throws ScriptException {
        return ScriptCompiler.compile(saved.name(), saved.function(), read(saved));
    }

    private static String read(Saved saved) throws ScriptException {
        try {
            return Files.readString(saved.file());
        } catch (IOException e) {
            throw new ScriptException("Could not read " + saved.name() + ": " + e.getMessage(), e);
        }
    }

    /** The script ready to run: the one made earlier, unless its text has changed or it had to be stopped. */
    public static synchronized Script load(Saved saved) throws ScriptException {
        String text = read(saved);
        Cached cached = CACHE.get(saved.file());
        if (cached != null && cached.text.equals(text) && !cached.script.stuck()) return cached.script;
        Script script = ScriptCompiler.compile(saved.name(), saved.function(), text);
        CACHE.put(saved.file(), new Cached(text, script));
        if (cached != null) cached.script.close();
        return script;
    }
}

package dinerisuite.ctf;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The workspace's Python environments: each a folder under {@code envs/}
 * holding a {@code pyproject.toml} (its packages), a {@code .python-version}
 * and a {@code uv.lock}, with the environment itself generated in
 * {@code .venv}. uv builds and changes them; this reads them.
 */
public final class PyEnvs {
    private PyEnvs() {}

    /** The environment tools use unless their entry names another. */
    public static final String MAIN = "main";
    /** An entry's env value that means "run without Python". */
    public static final String NONE = "none";

    /**
     * One environment, as its folder describes it.
     *
     * @param base  the environment it extends ([tool.dineri] extends), or null
     * @param extra what it adds to its base ([tool.dineri] extra); its whole list when it extends none
     */
    public record Env(String name, Path dir, String python, String description, List<String> dependencies,
                      String base, List<String> extra) {
        /** The interpreter in its .venv. */
        public Path interpreter() { return dir.resolve(".venv").resolve("bin").resolve("python"); }
        /** Whether .venv has been built. */
        public boolean built() { return Files.isExecutable(interpreter()); }
        public Path pyproject() { return dir.resolve("pyproject.toml"); }
    }

    /** Every environment, by name. A folder whose pyproject cannot be read is listed with what could be told. */
    public static List<Env> list(CtfHome home) {
        List<Env> out = new ArrayList<>();
        if (!Files.isDirectory(home.envs())) return out;
        try (Stream<Path> dirs = Files.list(home.envs())) {
            for (Path d : dirs.sorted().toList()) {
                if (Files.isRegularFile(d.resolve("pyproject.toml"))) out.add(read(d));
            }
        } catch (IOException ignored) { }
        return out;
    }

    public static Env find(CtfHome home, String name) {
        for (Env e : list(home)) if (e.name().equals(name)) return e;
        return null;
    }

    static Env read(Path dir) {
        String python = "", description = "", base = null;
        List<String> deps = List.of(), extra = List.of();
        try {
            Path pv = dir.resolve(".python-version");
            if (Files.isRegularFile(pv)) python = Files.readString(pv, StandardCharsets.UTF_8).strip();
            Map<String, Object> t = Toml.parse(Files.readString(dir.resolve("pyproject.toml"), StandardCharsets.UTF_8));
            description = Toml.str(t, "project.description", "");
            deps = Toml.strings(t, "project.dependencies");
            if (python.isEmpty()) python = Toml.str(t, "project.requires-python", "");
            base = Toml.str(t, "tool.dineri.extends", null);
            extra = Toml.strings(t, "tool.dineri.extra");
        } catch (IOException | Toml.ParseException ignored) { }
        return new Env(dir.getFileName().toString(), dir, python, description, deps, base, base == null ? deps : extra);
    }

    /** The environments that extend {@code base}, directly. */
    public static List<Env> extending(CtfHome home, String base) {
        List<Env> out = new ArrayList<>();
        for (Env e : list(home)) if (base.equals(e.base())) out.add(e);
        return out;
    }

    /**
     * Bring an extending environment's recipe in step with its base: its
     * dependencies become the base's, then its own extra, an extra naming a
     * package the base has taking that package's place. Its Python version
     * follows the base's too. True when the recipe changed (and wants a sync).
     */
    public static boolean compose(CtfHome home, Env e) throws IOException {
        if (e.base() == null) return false;
        Env base = find(home, e.base());
        if (base == null) throw new IOException("envs/" + e.name() + " extends envs/" + e.base() + ", which does not exist.");
        if (base.base() != null) compose(home, base);
        base = find(home, e.base());
        List<String> merged = merge(base.dependencies(), e.extra());
        boolean changed = false;
        String text = Files.readString(e.pyproject(), StandardCharsets.UTF_8);
        String next = withSection(withDependencies(text, merged), "tool.uv.sources",
                section(Files.readString(base.pyproject(), StandardCharsets.UTF_8), "tool.uv.sources"));
        if (!next.equals(text)) { Files.writeString(e.pyproject(), next, StandardCharsets.UTF_8); changed = true; }
        Path pv = e.dir().resolve(".python-version"), basePv = base.dir().resolve(".python-version");
        if (Files.isRegularFile(basePv)) {
            String want = Files.readString(basePv, StandardCharsets.UTF_8);
            if (!Files.isRegularFile(pv) || !Files.readString(pv, StandardCharsets.UTF_8).equals(want)) {
                Files.writeString(pv, want, StandardCharsets.UTF_8);
                changed = true;
            }
        }
        return changed;
    }

    /** A base's requirements followed by more, a later one replacing an earlier one for the same package. */
    static List<String> merge(List<String> base, List<String> more) {
        java.util.LinkedHashMap<String, String> byName = new java.util.LinkedHashMap<>();
        for (String d : base) byName.put(packageName(d), d);
        for (String d : more) { byName.remove(packageName(d)); byName.put(packageName(d), d); }
        return List.copyOf(byName.values());
    }

    /** A requirement's package name as pip compares them: lower case, with -, _ and . the same. */
    static String packageName(String requirement) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\s*([A-Za-z0-9][A-Za-z0-9._-]*)").matcher(requirement);
        String n = m.find() ? m.group(1) : requirement.strip();
        return n.toLowerCase(java.util.Locale.ROOT).replaceAll("[-_.]+", "-");
    }

    /**
     * The lines of a [section] (its header included) up to the next header,
     * blank lines at its end left out; null when the text has no such section.
     * Where packages come from ([tool.uv.sources]) is copied from a base this
     * way: both live in envs/, so a relative path means the same in each.
     */
    static String section(String text, String name) {
        String[] lines = text.split("\n", -1);
        StringBuilder out = null;
        for (String l : lines) {
            String t = l.strip();
            if (t.startsWith("[")) {
                if (out != null) break;
                if (t.equals("[" + name + "]")) out = new StringBuilder();
            }
            if (out != null) out.append(l).append('\n');
        }
        return out == null ? null : out.toString().replaceAll("\\s+$", "") + "\n";
    }

    /** A text with its [section] replaced by {@code body} (header included), added at the end when missing, removed when body is null. */
    static String withSection(String text, String name, String body) {
        String old = section(text, name);
        if (old == null) {
            if (body == null) return text;
            return text.replaceAll("\\s+$", "") + "\n\n" + body;
        }
        int at = text.indexOf("[" + name + "]");
        int end = at + old.length();
        String before = text.substring(0, at), after = end <= text.length() ? text.substring(end) : "";
        if (body == null) return (before.replaceAll("\\s+$", "") + "\n" + after).replaceAll("\\n{3,}", "\n\n");
        return before + body + after;
    }

    /** A pyproject.toml's text with its [project] dependencies replaced, comments elsewhere kept. */
    static String withDependencies(String text, List<String> deps) throws IOException {
        String[] lines = text.split("\n", -1);
        StringBuilder out = new StringBuilder();
        String section = "";
        boolean done = false;
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i], t = l.strip();
            if (t.startsWith("[")) section = t;
            if (!done && section.equals("[project]") && t.matches("dependencies\\s*=\\s*\\[.*")) {
                // Skip to the line that closes the array: the same line, or one that is just ].
                int end = i;
                if (!t.endsWith("]") || t.matches("dependencies\\s*=\\s*\\[\\s*")) {
                    end = i + 1;
                    while (end < lines.length && !lines[end].strip().equals("]")) end++;
                    if (end >= lines.length) throw new IOException("Its dependencies list is not closed by a line holding only ].");
                }
                out.append("dependencies = [\n");
                for (String d : deps) out.append("    ").append(quote(d)).append(",\n");
                out.append("]");
                if (end + 1 < lines.length) out.append('\n');
                i = end;
                done = true;
                continue;
            }
            out.append(l);
            if (i + 1 < lines.length) out.append('\n');
        }
        if (!done) throw new IOException("It has no dependencies list under [project].");
        return out.toString();
    }

    /** Whether {@code name} may be used for a new environment's folder. */
    public static boolean validName(String name) {
        return name != null && name.matches("[a-z0-9][a-z0-9_-]{0,40}");
    }

    /**
     * Write a new environment's recipe: its pyproject.toml and .python-version.
     * uv builds it after. Refuses a folder that is already there.
     */
    public static Env create(CtfHome home, String name, String python, String description, List<String> dependencies) throws IOException {
        return create(home, name, python, description, dependencies, null);
    }

    /**
     * Write a new environment's recipe. With a {@code base}, it extends that
     * environment: {@code dependencies} are what it adds, and its list and
     * Python version are composed from the base's.
     */
    public static Env create(CtfHome home, String name, String python, String description, List<String> dependencies, String base) throws IOException {
        if (base != null && find(home, base) == null) throw new IOException("envs/" + base + " does not exist to be extended.");
        if (!validName(name)) throw new IOException("An environment's name is lower-case letters, digits, - and _.");
        if (!python.matches("3\\.\\d{1,2}")) throw new IOException("Give the Python version as 3.x, such as 3.12.");
        Path dir = home.envs().resolve(name);
        if (Files.exists(dir)) throw new IOException("envs/" + name + " already exists.");
        Files.createDirectories(dir);
        int minor = Integer.parseInt(python.substring(2));
        StringBuilder b = new StringBuilder();
        b.append("# Made by DineriSuite. Its .venv is generated: uv sync --project ctf/envs/").append(name).append('\n');
        b.append("[project]\n");
        b.append("name = \"ctf-").append(name).append("\"\n");
        b.append("version = \"0\"\n");
        b.append("description = ").append(quote(description)).append('\n');
        b.append("requires-python = \">=").append(python).append(",<3.").append(minor + 1).append("\"\n");
        b.append("dependencies = [\n");
        for (String d : dependencies) b.append("    ").append(quote(d)).append(",\n");
        b.append("]\n\n");
        if (base != null) {
            b.append("# It extends ").append(base).append(": the list above is composed by DineriSuite; edit extra.\n");
            b.append("[tool.dineri]\nextends = ").append(quote(base)).append("\nextra = [");
            for (int k = 0; k < dependencies.size(); k++) b.append(k == 0 ? "" : ", ").append(quote(dependencies.get(k)));
            b.append("]\n\n");
        }
        b.append("[tool.uv]\npackage = false\n");
        // Sage built from source takes hours and a C toolchain: wheels only.
        if (dependencies.stream().anyMatch(d -> d.startsWith("passagemath"))) b.append("no-build = true\n");
        Files.writeString(dir.resolve("pyproject.toml"), b.toString(), StandardCharsets.UTF_8);
        Files.writeString(dir.resolve(".python-version"), python + "\n", StandardCharsets.UTF_8);
        if (base != null) compose(home, read(dir));
        return read(dir);
    }

    static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    /**
     * The requirement lines of a requirements.txt: comments, blank lines and
     * pip options left out, and the sagemath_* pins (which pip cannot install)
     * turned into passagemath, which is the same library published as wheels.
     */
    public static List<String> requirements(Path file) throws IOException {
        List<String> out = new ArrayList<>();
        boolean sage = false;
        for (String raw : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String l = raw.replaceFirst("\\s+#.*$", "").strip();
            if (l.isEmpty() || l.startsWith("#") || l.startsWith("-")) continue;
            if (l.toLowerCase(java.util.Locale.ROOT).startsWith("sagemath")) { sage = true; continue; }
            out.add(l);
        }
        if (sage) out.add("passagemath-standard");
        return out;
    }
}

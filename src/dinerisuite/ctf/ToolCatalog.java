package dinerisuite.ctf;

import dinerisuite.core.Category;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

/**
 * Finds the workspace's tools. In order, so the first to describe a file wins:
 * <ol>
 *   <li>catalogue entries, {@code tools/catalog/*.toml};</li>
 *   <li>{@code dineri.toml} files in tools' folders under {@code tools/};</li>
 *   <li>scripts in {@code tools/} itself that nothing describes: Python runs
 *       in the main environment, shell scripts with bash;</li>
 *   <li>challenges' solve scripts, {@code challenges/<category>/<name>/solve*.py},
 *       run in their challenge's folder with the main environment.</li>
 * </ol>
 * An entry that cannot be read is left out, and {@link Result#problems} says why.
 */
public final class ToolCatalog {
    private ToolCatalog() {}

    public record Result(List<ToolSpec> tools, List<String> problems) {
        public List<ToolSpec> in(Category c) {
            List<ToolSpec> out = new ArrayList<>();
            for (ToolSpec t : tools) if (t.categories().contains(c)) out.add(t);
            return out;
        }
    }

    /** Folders under tools/ never searched for dineri.toml files or scripts. */
    private static final Set<String> SKIP = Set.of(".git", ".venv", "venv", "__pycache__", "node_modules", "catalog", "templates");

    public static Result scan(CtfHome home) {
        List<ToolSpec> tools = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        Set<Path> described = new HashSet<>();

        // 1. The catalogue.
        if (Files.isDirectory(home.catalog())) {
            for (Path f : listSorted(home.catalog())) {
                if (!f.getFileName().toString().endsWith(".toml")) continue;
                String id = stem(f);
                add(tools, problems, described, () -> fromEntry(id, read(f), home.tools(), ToolSpec.Origin.CATALOG, home), home.root().relativize(f));
            }
        }

        // 2. dineri.toml in tools' own folders.
        if (Files.isDirectory(home.tools())) {
            try (Stream<Path> walk = Files.walk(home.tools(), 4)) {
                List<Path> manifests = walk.filter(p -> p.getFileName().toString().equals("dineri.toml"))
                        .filter(p -> !skipped(home.tools(), p)).sorted().toList();
                for (Path f : manifests) {
                    String id = home.tools().relativize(f.getParent()).toString();
                    add(tools, problems, described, () -> fromEntry(id, read(f), f.getParent(), ToolSpec.Origin.MANIFEST, home), home.root().relativize(f));
                }
            } catch (IOException e) { problems.add("tools/: " + e.getMessage()); }
        }

        // 3. Scripts in tools/ that nothing describes.
        if (Files.isDirectory(home.tools())) {
            for (Path f : listSorted(home.tools())) {
                String n = f.getFileName().toString();
                if (!Files.isRegularFile(f) || described.contains(f.toAbsolutePath().normalize())) continue;
                ToolSpec.Kind kind = kindOf(n);
                if (kind == null) continue;
                tools.add(new ToolSpec(n, n, List.of(Category.UTILITIES), "", home.tools(), f, kind,
                        kind == ToolSpec.Kind.PYTHON ? PyEnvs.MAIN : PyEnvs.NONE, true, false, false,
                        List.of(), List.of(), ToolSpec.Origin.SCRIPT, null, "", "", ToolSpec.How.SCRIPT));
            }
        }

        // 4. Challenges' solve scripts.
        if (Files.isDirectory(home.challenges())) {
            for (Path catDir : listSorted(home.challenges())) {
                Category cat = Category.named(catDir.getFileName().toString());
                if (cat == null || !Files.isDirectory(catDir)) continue;
                for (Path chall : listSorted(catDir)) {
                    if (!Files.isDirectory(chall)) continue;
                    for (Path f : listSorted(chall)) {
                        String n = f.getFileName().toString();
                        if (!Files.isRegularFile(f) || !n.startsWith("solve") || !n.endsWith(".py")) continue;
                        String challenge = chall.getFileName().toString();
                        Path files = chall.resolve("files");
                        tools.add(new ToolSpec(home.root().relativize(f).toString(), challenge + " › " + n, List.of(cat),
                                "Solve script of " + cat.title() + " challenge " + challenge + ".", chall, f,
                                ToolSpec.Kind.PYTHON, PyEnvs.MAIN, true, false, true, List.of(),
                                List.of(new ToolSpec.Input("file", Files.isDirectory(files) ? "Challenge file" : "Input file",
                                        ToolSpec.Input.Type.FILE, null, null, true, List.of(), null)),
                                ToolSpec.Origin.SOLVER, chall, "", "", ToolSpec.How.SOLVER));
                    }
                }
            }
        }
        return new Result(tools, problems);
    }

    private interface Build { ToolSpec make() throws IOException, Toml.ParseException, BadEntry; }

    /** What is wrong with an entry that parses but cannot be run. */
    static final class BadEntry extends Exception { BadEntry(String what) { super(what); } }

    private static void add(List<ToolSpec> tools, List<String> problems, Set<Path> described, Build b, Path shown) {
        try {
            ToolSpec t = b.make();
            for (ToolSpec other : tools) if (other.id().equals(t.id())) throw new BadEntry("another entry is already called " + t.id());
            tools.add(t);
            described.add(t.entry().toAbsolutePath().normalize());
        } catch (IOException | Toml.ParseException | BadEntry e) {
            problems.add(shown + ": " + e.getMessage());
        }
    }

    private static Map<String, Object> read(Path f) throws IOException, Toml.ParseException {
        return Toml.parse(Files.readString(f, StandardCharsets.UTF_8));
    }

    /**
     * A tool from a catalogue entry or a dineri.toml. {@code base} is what
     * {@code path} is relative to: tools/ for the catalogue, the manifest's
     * folder for a dineri.toml (where {@code path} may be left out).
     */
    static ToolSpec fromEntry(String id, Map<String, Object> t, Path base, ToolSpec.Origin origin, CtfHome home) throws BadEntry {
        String command = blankToNull(Toml.str(t, "command", null)), module = blankToNull(Toml.str(t, "entry", null));
        if (command != null && module != null) throw new BadEntry("it has both command and entry: one says what to start");
        String path = Toml.str(t, "path", origin == ToolSpec.Origin.MANIFEST || command != null ? "." : null);
        if (path == null || path.isBlank()) throw new BadEntry("it has no path (the tool's folder or file, relative to ctf/tools)");
        Path target = base.resolve(path).normalize();
        String run = Toml.str(t, "run", null);
        Path folder, entry;
        if (command != null) { folder = target; entry = null; }
        else if (module != null) { folder = target; entry = target; }
        else if (run != null && !run.isBlank()) { folder = target; entry = target.resolve(run).normalize(); }
        else if (Files.isDirectory(target)) throw new BadEntry("its path is a folder, so it needs run = \"<the file to start>\", or entry = \"module:function\"");
        else { entry = target; folder = target.getParent(); }
        List<Path> pythonPath = new ArrayList<>();
        for (String pp : Toml.strings(t, "pythonpath")) pythonPath.add(folder.resolve(pp).normalize());

        String name = Toml.str(t, "name", id);
        List<Category> cats = new ArrayList<>();
        for (String c : Toml.strings(t, "category")) {
            Category k = Category.named(c);
            if (k == null) throw new BadEntry("unknown category \"" + c + "\" (use " + categoryList() + ")");
            if (!cats.contains(k)) cats.add(k);
        }
        if (cats.isEmpty()) cats.add(Category.UTILITIES);

        ToolSpec.Kind kind;
        String interpreter = Toml.str(t, "interpreter", "");
        switch (interpreter) {
            case "python" -> kind = ToolSpec.Kind.PYTHON;
            case "bash", "shell" -> kind = ToolSpec.Kind.SHELL;
            case "program" -> kind = ToolSpec.Kind.PROGRAM;
            case "" -> {
                if (command != null) kind = ToolSpec.Kind.PROGRAM;
                else if (module != null) kind = ToolSpec.Kind.PYTHON;
                else { ToolSpec.Kind k = kindOf(entry.getFileName().toString()); kind = k == null ? ToolSpec.Kind.PROGRAM : k; }
            }
            default -> throw new BadEntry("unknown interpreter \"" + interpreter + "\" (python, bash or program)");
        }
        String env = Toml.str(t, "env", kind == ToolSpec.Kind.PYTHON ? PyEnvs.MAIN : PyEnvs.NONE);
        if (!env.equals(PyEnvs.NONE) && !PyEnvs.validName(env)) throw new BadEntry("env \"" + env + "\" is not an environment's name");
        if (module != null && kind != ToolSpec.Kind.PYTHON) throw new BadEntry("entry = \"module:function\" is started by Python");
        if (command != null) entry = locate(command, env, home);

        String workdir = Toml.str(t, "workdir", "challenge");
        if (!workdir.equals("challenge") && !workdir.equals("tool")) throw new BadEntry("workdir is \"challenge\" or \"tool\"");

        List<ToolSpec.Input> inputs = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (Map<String, Object> in : Toml.tables(t, "input")) {
            String n = Toml.str(in, "name", "");
            if (n.isBlank()) throw new BadEntry("an input has no name");
            if (!names.add(n)) throw new BadEntry("two inputs are called " + n);
            ToolSpec.Input.Type type;
            try { type = ToolSpec.Input.Type.valueOf(Toml.str(in, "type", "text").toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException e) { throw new BadEntry("input " + n + " has an unknown type (text, number, file, files, folder, choice, switch)"); }
            List<String> choices = Toml.strings(in, "choices");
            if (type == ToolSpec.Input.Type.CHOICE && choices.isEmpty()) throw new BadEntry("input " + n + " is a choice with no choices");
            if (type == ToolSpec.Input.Type.SWITCH && blankToNull(Toml.str(in, "flag", null)) == null) throw new BadEntry("input " + n + " is a switch with no flag to pass");
            Object def = Toml.get(in, "default");
            inputs.add(new ToolSpec.Input(n, Toml.str(in, "label", n), type, blankToNull(Toml.str(in, "flag", null)),
                    blankToNull(Toml.str(in, "env", null)), Toml.bool(in, "optional", false), choices,
                    def == null ? null : String.valueOf(def)));
        }

        return new ToolSpec(id, name, List.copyOf(cats), Toml.str(t, "description", ""), folder, entry, kind, env,
                Toml.bool(t, "isolated", true), Toml.bool(t, "interactive", false), workdir.equals("tool"),
                Toml.strings(t, "args"), List.copyOf(inputs), origin, null,
                Toml.str(t, "source.git", ""), Toml.str(t, "source.commit", ""),
                new ToolSpec.How(module, List.copyOf(pythonPath), command, Toml.str(t, "hint", ""), blankToNull(Toml.str(t, "guide", null)), Toml.str(t, "group", "Other"), presets(t, names)));
    }

    /**
     * A tool's guide: what its entry names (relative to ctf/guide), else
     * guide/tools/&lt;id&gt;.md. Null for a solve script, whose write-up is its guide.
     */
    public static Path guideOf(ToolSpec t, CtfHome home) {
        if (t.origin() == ToolSpec.Origin.SOLVER) return t.challenge() == null ? null : Challenges.read(t.home(), t.challenge()).writeup();
        if (t.how().guide() != null) return home.guide().resolve(t.how().guide()).normalize();
        return home.guide().resolve("tools").resolve(t.id().replaceAll("[^A-Za-z0-9._-]", "-") + ".md");
    }

    /**
     * Where a program is: in its environment's bin when it has one there,
     * else on PATH; else where its environment would put it once built, or
     * just its name, which marks it missing.
     */
    static Path locate(String command, String env, CtfHome home) {
        if (command.contains("/")) return home.tools().resolve(command).normalize();
        Path inEnv = env.equals(PyEnvs.NONE) || home == null ? null : home.envs().resolve(env).resolve(".venv").resolve("bin").resolve(command);
        if (inEnv != null && Files.isExecutable(inEnv)) return inEnv;
        String path = System.getenv("PATH");
        if (path != null) for (String d : path.split(java.io.File.pathSeparator)) {
            if (d.isEmpty()) continue;
            Path p = Path.of(d, command);
            if (Files.isExecutable(p) && !Files.isDirectory(p)) return p;
        }
        return inEnv != null ? inEnv : Path.of(command);
    }

    /**
     * The presets an entry ships: each [[preset]] table's name, and its other
     * keys as values for the inputs of the same names.
     */
    private static Map<String, Map<String, String>> presets(Map<String, Object> t, Set<String> inputs) throws BadEntry {
        Map<String, Map<String, String>> out = new LinkedHashMap<>();
        for (Map<String, Object> p : Toml.tables(t, "preset")) {
            String name = Toml.str(p, "name", "");
            if (name.isBlank()) throw new BadEntry("a preset has no name");
            Map<String, String> values = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : p.entrySet()) {
                if (e.getKey().equals("name")) continue;
                if (!inputs.contains(e.getKey()) && !e.getKey().equals("extra"))
                    throw new BadEntry("preset " + name + " sets " + e.getKey() + ", which is not one of its inputs (or extra)");
                values.put(e.getKey().equals("extra") ? FormMemory.EXTRA : e.getKey(), String.valueOf(e.getValue()));
            }
            out.put(name, Map.copyOf(values));
        }
        return out;
    }

    /** How a file is started, by its name; null for a file that is not a script. */
    static ToolSpec.Kind kindOf(String fileName) {
        if (fileName.endsWith(".py")) return ToolSpec.Kind.PYTHON;
        if (fileName.endsWith(".sh") || fileName.endsWith(".bash")) return ToolSpec.Kind.SHELL;
        return null;
    }

    private static String categoryList() {
        StringJoiner j = new StringJoiner(", ");
        for (Category c : Category.values()) j.add(c.name().toLowerCase(Locale.ROOT));
        return j.toString();
    }

    private static boolean skipped(Path tools, Path p) {
        for (Path part : tools.relativize(p)) if (SKIP.contains(part.toString())) return true;
        return false;
    }

    private static List<Path> listSorted(Path dir) {
        try (Stream<Path> s = Files.list(dir)) { return s.sorted().toList(); }
        catch (IOException e) { return List.of(); }
    }

    private static String stem(Path f) {
        String n = f.getFileName().toString();
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s; }
}

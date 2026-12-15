package dinerisuite.ctf;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * What starting a tool means: the command line, the folder it runs in and the
 * variables it gets, worked out from its spec and the values typed into its
 * form. Nothing runs here; {@link ToolRun} does that.
 *
 * <p>Python runs unbuffered ({@code -u}), so output arrives as it is printed,
 * and isolated ({@code -I}) unless the tool's entry says otherwise, so a
 * planted module in a challenge folder is never imported. The environment's
 * {@code bin} goes first on PATH, so a tool that calls {@code python} or a
 * console script of its environment gets that one.
 */
public final class ToolCommand {
    private ToolCommand() {}

    /** A launch: everything a process builder needs. */
    public record Launch(List<String> command, Path workdir, Map<String, String> environment) {
        /** The command as a shell would take it, for showing. */
        public String shown() {
            StringJoiner j = new StringJoiner(" ");
            for (String a : command) j.add(a.matches("[A-Za-z0-9_@%+=:,./-]+") ? a : "'" + a.replace("'", "'\\''") + "'");
            return j.toString();
        }
    }

    /** Why a tool cannot be started as asked, in words for the form. */
    public static class Problem extends Exception { public Problem(String what) { super(what); } }

    /** The tool's environment is described but not built yet: it can be, then the tool run. */
    public static final class NotBuilt extends Problem {
        public final PyEnvs.Env env;
        NotBuilt(PyEnvs.Env env) { super("Its environment, envs/" + env.name() + ", has not been built. Sync it under Environments."); this.env = env; }
    }

    /**
     * @param values    each input's value by name; a FILES input's files one per line
     * @param extra     more arguments, as typed: split as a shell would, quotes kept together
     * @param challenge the challenge folder chosen to run in, or null for the workspace
     */
    public static Launch build(ToolSpec t, CtfHome home, Map<String, String> values, String extra, Path challenge) throws Problem {
        return build(t, home, values, extra, challenge, Map.of());
    }

    /**
     * As above, with the workspace's global defaults: {@code {wordlist}},
     * {@code {flag_format}}, {@code {timeout}}, {@code {threads}} in an
     * entry's fixed arguments and defaults take these values; {@code {ctf}}
     * is always the workspace folder.
     */
    public static Launch build(ToolSpec t, CtfHome home, Map<String, String> values, String extra, Path challenge,
                               Map<String, String> defaults) throws Problem {
        if (!t.present()) {
            if (t.how().command() != null) throw new Problem(t.how().command() + " is not installed" + (t.how().hint().isBlank() ? "." : ": " + t.how().hint()));
            throw new Problem(t.sourceGit().isEmpty() ? t.entry() + " is missing."
                    : t.name() + " has not been fetched: " + ToolSpec.fetchHint(t));
        }
        List<String> cmd = new ArrayList<>();
        Map<String, String> env = new LinkedHashMap<>();
        env.put("CTF_HOME", home.root().toString());
        // pwntools draws progress bars for terminals; output goes to a text pane here.
        env.put("PWNLIB_NOTERM", "1");
        env.put("TERM", "dumb");
        // The event's flag format, for tools that look for flags.
        if (defaults.get("flag_format") != null) env.put("CTF_FLAG_FORMAT", defaults.get("flag_format"));

        // The tool's environment, for any kind of tool: its bin goes first on PATH.
        PyEnvs.Env e = null;
        if (!t.env().equals(PyEnvs.NONE)) {
            e = PyEnvs.find(home, t.env());
            if (e == null) throw new Problem("Its environment, envs/" + t.env() + ", does not exist. Make it under Environments.");
            if (!e.built()) throw new NotBuilt(e);
            Path bin = e.interpreter().getParent();
            env.put("VIRTUAL_ENV", e.dir().resolve(".venv").toString());
            env.put("PATH", bin + java.io.File.pathSeparator + System.getenv().getOrDefault("PATH", "/usr/bin:/bin"));
        }

        switch (t.kind()) {
            case PYTHON -> {
                cmd.add(e == null ? "python3" : e.interpreter().toString());
                cmd.add("-u");
                if (t.isolated()) cmd.add("-I");
                if (t.how().module() != null) { cmd.add("-c"); cmd.add(bootstrap(t)); }
                else cmd.add(t.entry().toString());
            }
            case SHELL -> { cmd.add("bash"); cmd.add(t.entry().toString()); }
            case PROGRAM -> {
                Path exe = t.entry();
                // A program its environment provides is looked for again: it appears once the environment is built.
                if (t.how().command() != null && e != null) {
                    Path inEnv = e.interpreter().getParent().resolve(t.how().command());
                    if (Files.isExecutable(inEnv)) exe = inEnv;
                }
                if (exe == null || !Files.isExecutable(exe) || Files.isDirectory(exe)) {
                    String name = t.how().command() != null ? t.how().command() : String.valueOf(exe);
                    throw new Problem(name + " is not installed" + (t.how().hint().isBlank() ? "." : ": " + t.how().hint()));
                }
                cmd.add(exe.toString());
            }
        }
        // {ctf} in fixed arguments and defaults is the workspace folder: a wordlist default can say {ctf}/wordlists/rockyou.txt.
        Map<String, String> vars = new java.util.HashMap<>(defaults);
        vars.put("ctf", home.root().toString());
        for (String arg : t.args()) cmd.add(expand(arg, vars));

        for (ToolSpec.Input in : t.inputs()) {
            String raw = values.getOrDefault(in.name(), "");
            if (in.type() == ToolSpec.Input.Type.SWITCH) {
                boolean on = raw.isBlank() ? "true".equalsIgnoreCase(in.defaultValue()) : "true".equalsIgnoreCase(raw.strip());
                if (on) cmd.add(in.flag());
                continue;
            }
            List<String> given = new ArrayList<>();
            if (in.type() == ToolSpec.Input.Type.FILES) {
                for (String l : raw.split("\n")) if (!l.isBlank()) given.add(l.strip());
            } else if (!raw.isBlank()) {
                given.add(in.type() == ToolSpec.Input.Type.TEXT ? raw : raw.strip());
            }
            if (given.isEmpty() && in.defaultValue() != null) {
                String d = expand(in.defaultValue(), vars);
                if (!d.isBlank()) given.add(d);
            }
            if (given.isEmpty()) {
                if (in.optional()) continue;
                throw new Problem(in.label() + " is needed.");
            }
            switch (in.type()) {
                case NUMBER -> {
                    if (!given.get(0).matches("[-+]?(0x[0-9a-fA-F]+|\\d+(\\.\\d+)?)"))
                        throw new Problem(in.label() + " is a number.");
                }
                case CHOICE -> {
                    if (!in.choices().contains(given.get(0)))
                        throw new Problem(in.label() + " is one of " + String.join(", ", in.choices()) + ".");
                }
                case FILE, FILES, FOLDER -> {
                    for (String g : given) {
                        Path p = Path.of(g);
                        boolean ok = in.type() == ToolSpec.Input.Type.FOLDER ? Files.isDirectory(p) : Files.exists(p);
                        if (!ok) throw new Problem(in.label() + ": " + g + " is not there.");
                    }
                }
                default -> { }
            }
            if (in.envVar() != null) { env.put(in.envVar(), String.join(" ", given)); continue; }
            // A flag ending in = takes its value joined to it: --wordlist=rockyou.txt.
            if (in.flag() != null && in.flag().endsWith("=")) { for (String g : given) cmd.add(in.flag() + g); continue; }
            if (in.flag() != null) cmd.add(in.flag());
            cmd.addAll(given);
        }

        cmd.addAll(split(extra));

        // With no challenge chosen, a tool runs in ctf/output/ (kept out of git), so what it writes lands there.
        Path dir = t.inTool() ? t.folder() : challenge != null ? challenge : home.root().resolve("output");
        if (dir.equals(home.root().resolve("output"))) {
            try { Files.createDirectories(dir); } catch (java.io.IOException x) { throw new Problem("Could not make " + dir + ": " + x.getMessage()); }
        }
        if (!Files.isDirectory(dir)) throw new Problem("The folder to run in, " + dir + ", is not there.");
        return new Launch(List.copyOf(cmd), dir, env);
    }

    /**
     * The Python that starts a package's function ({@code entry = "module:function"}):
     * its folders first on the import path, the command line as the package
     * sees it, and the function's return as the exit code. Run with -c, so
     * -I still keeps the working folder off the import path.
     */
    static String bootstrap(ToolSpec t) {
        String spec = t.how().module();
        String mod = spec.contains(":") ? spec.substring(0, spec.indexOf(':')) : spec;
        String fn = spec.contains(":") ? spec.substring(spec.indexOf(':') + 1) : "";
        StringBuilder paths = new StringBuilder("[");
        for (Path p : t.how().pythonPath()) paths.append(py(p.toString())).append(", ");
        paths.append("]");
        String name = py(t.name());
        return "import sys, importlib, runpy\n"
                + "sys.path[0:0] = " + paths + "\n"
                + "sys.argv[0] = " + name + "\n"
                + (fn.isEmpty()
                    ? "runpy.run_module(" + py(mod) + ", run_name='__main__', alter_sys=True)\n"
                    : "sys.exit(getattr(importlib.import_module(" + py(mod) + "), " + py(fn) + ")())\n");
    }

    /** A Python string literal. */
    static String py(String s) {
        StringBuilder b = new StringBuilder("'");
        for (char c : s.toCharArray()) {
            if (c == '\\' || c == '\'') b.append('\\').append(c);
            else if (c == '\n') b.append("\\n");
            else if (c < 0x20) b.append(String.format("\\x%02x", (int) c));
            else b.append(c);
        }
        return b.append('\'').toString();
    }

    /** Replace {name} by its value, for the names given; other braces (a regex's) are left alone. */
    static String expand(String s, Map<String, String> vars) {
        String out = s;
        for (Map.Entry<String, String> v : vars.entrySet()) out = out.replace("{" + v.getKey() + "}", v.getValue() == null ? "" : v.getValue());
        return out;
    }

    /** Split arguments as a shell would: on spaces, with '\u2026' and "\u2026" kept whole and \ escaping. */
    public static List<String> split(String s) throws Problem {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        StringBuilder cur = new StringBuilder();
        boolean any = false;
        char quote = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quote == '\'') { if (c == '\'') quote = 0; else cur.append(c); continue; }
            if (quote == '"') {
                if (c == '"') quote = 0;
                else if (c == '\\' && i + 1 < s.length() && "\"\\$`".indexOf(s.charAt(i + 1)) >= 0) cur.append(s.charAt(++i));
                else cur.append(c);
                continue;
            }
            if (Character.isWhitespace(c)) { if (any) { out.add(cur.toString()); cur.setLength(0); any = false; } continue; }
            any = true;
            if (c == '\'' || c == '"') quote = c;
            else if (c == '\\' && i + 1 < s.length()) cur.append(s.charAt(++i));
            else cur.append(c);
        }
        if (quote != 0) throw new Problem("A quote in the arguments is not closed.");
        if (any) out.add(cur.toString());
        return out;
    }
}

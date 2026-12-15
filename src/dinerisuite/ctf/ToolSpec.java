package dinerisuite.ctf;

import dinerisuite.core.Category;

import java.nio.file.Path;
import java.util.List;

/**
 * One runnable tool from the CTF workspace, however it was found: a
 * catalogue entry, a {@code dineri.toml} in a tool's folder, a script
 * dropped in {@code tools/}, or a challenge's solve script.
 *
 * @param id          unique within the catalogue: the entry's file name, or the script's path
 * @param folder      the tool's folder: where {@code workdir = "tool"} runs it
 * @param entry       the file started
 * @param env         an environment's name, or {@link PyEnvs#NONE}
 * @param isolated    run Python with -I, which also keeps the script's own folder off the import path
 * @param interactive it reads from its input while it runs
 * @param inTool      runs in its own folder rather than the chosen challenge's
 * @param args        passed first, before the inputs
 * @param challenge   the challenge folder a solve script belongs to, or null
 */
public record ToolSpec(String id, String name, List<Category> categories, String description,
                       Path folder, Path entry, Kind kind, String env, boolean isolated, boolean interactive,
                       boolean inTool, List<String> args, List<Input> inputs, Origin origin, Path challenge,
                       String sourceGit, String sourceCommit, How how) {

    /**
     * How a tool is started when it is not a script file.
     *
     * @param module     "module:function" or "module" run by the environment's Python, for a package started by a function
     * @param pythonPath folders put first on its import path, for a package that is not installed (a src/ layout)
     * @param command    a program: found in the environment's bin first, then on PATH
     * @param hint       how to install it, shown when it is missing
     * @param guide      its guide, relative to ctf/guide, when it is not tools/&lt;id&gt;.md; or null
     * @param group      the heading it is listed under in the Toolbox ("RSA", "Hash cracking")
     * @param presets    named sets of form values its entry ships ([[preset]] tables), by name
     */
    public record How(String module, List<Path> pythonPath, String command, String hint, String guide, String group,
                      java.util.Map<String, java.util.Map<String, String>> presets) {
        public static final How SCRIPT = new How(null, List.of(), null, "", null, "Scripts", java.util.Map.of());
        public static final How SOLVER = new How(null, List.of(), null, "", null, "Solve scripts", java.util.Map.of());
    }

    /** How it is started. */
    public enum Kind {
        /** By the environment's Python. */
        PYTHON,
        /** By bash. */
        SHELL,
        /** As a program of its own. */
        PROGRAM
    }

    /** Where it was found. */
    public enum Origin { CATALOG, MANIFEST, SCRIPT, SOLVER }

    /** One field of its form. */
    public record Input(String name, String label, Type type, String flag, String envVar, boolean optional,
                        List<String> choices, String defaultValue) {
        /** SWITCH: a checkbox that passes its flag when ticked. */
        public enum Type { TEXT, NUMBER, FILE, FILES, FOLDER, CHOICE, SWITCH }
    }

    public Category home() { return categories.get(0); }

    /** How to bring back a third-party tool that is not here: the clone its entry pins. */
    public static String fetchHint(ToolSpec t) {
        return "git clone " + t.sourceGit() + " " + t.folder()
                + (t.sourceCommit().isEmpty() ? "" : " && git -C " + t.folder() + " checkout " + t.sourceCommit());
    }

    /**
     * Whether what it starts is there: a third-party tool that was never
     * fetched is not, nor a program that is not installed. A program its
     * environment provides counts as there: building the environment brings it.
     */
    public boolean present() {
        if (how.module() != null) return java.nio.file.Files.isDirectory(folder);
        if (how.command() != null && !env.equals(PyEnvs.NONE)) return true;
        return java.nio.file.Files.isRegularFile(entry);
    }
}

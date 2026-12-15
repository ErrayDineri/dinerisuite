package dinerisuite.ctf;

import dinerisuite.core.Settings;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Where the CTF workspace is: the folder holding {@code tools/}, {@code envs/},
 * {@code challenges/}, {@code guide/} and {@code wordlists/}. The setting
 * wins; then the DINERISUITE_CTF variable; then the {@code ctf} folder of the
 * source tree (DINERISUITE_SRC, else ~/projects/dinerisuite), since the
 * installed app runs from a copy of the jar elsewhere.
 */
public record CtfHome(Path root) {

    /** Settings key: the workspace folder, when it is not the default. */
    public static final String SETTING = "ctf.home";

    public static CtfHome resolve(Settings settings) {
        String set = settings == null ? "" : settings.get(SETTING, "").strip();
        if (!set.isEmpty()) return new CtfHome(expand(set));
        String env = System.getenv("DINERISUITE_CTF");
        if (env != null && !env.isBlank()) return new CtfHome(expand(env.strip()));
        String src = System.getenv("DINERISUITE_SRC");
        Path base = src != null && !src.isBlank() ? expand(src.strip())
                : Path.of(System.getProperty("user.home"), "projects", "dinerisuite");
        return new CtfHome(base.resolve("ctf"));
    }

    /** A path as typed: a leading ~ is the home folder. */
    static Path expand(String p) {
        if (p.equals("~")) return Path.of(System.getProperty("user.home"));
        if (p.startsWith("~/")) return Path.of(System.getProperty("user.home"), p.substring(2));
        return Path.of(p);
    }

    public boolean exists() { return Files.isDirectory(root); }
    public Path tools() { return root.resolve("tools"); }
    public Path catalog() { return tools().resolve("catalog"); }
    public Path envs() { return root.resolve("envs"); }
    public Path challenges() { return root.resolve("challenges"); }
    public Path guide() { return root.resolve("guide"); }
    public Path wordlists() { return root.resolve("wordlists"); }
}

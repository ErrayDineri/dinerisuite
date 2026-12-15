package dinerisuite.ctf;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The uv commands the Environments tab runs. uv builds every environment
 * from its folder's pyproject.toml and keeps uv.lock in step, installing the
 * Python version a folder asks for when the machine does not have it.
 */
public final class Uv {
    private Uv() {}

    /** Where uv is: on PATH, else where its installer puts it; null when it is nowhere. */
    public static Path find() {
        String path = System.getenv("PATH");
        if (path != null) for (String d : path.split(File.pathSeparator)) {
            Path p = Path.of(d, "uv");
            if (Files.isExecutable(p)) return p;
        }
        String home = System.getProperty("user.home");
        for (Path p : List.of(Path.of(home, ".local", "bin", "uv"), Path.of(home, ".cargo", "bin", "uv")))
            if (Files.isExecutable(p)) return p;
        return null;
    }

    private static ToolCommand.Launch launch(Path uv, Path dir, String... args) {
        List<String> cmd = new ArrayList<>();
        cmd.add(uv.toString());
        cmd.addAll(List.of(args));
        Map<String, String> env = new LinkedHashMap<>();
        env.put("NO_COLOR", "1");
        // uv draws progress for terminals only; plain lines read better in a pane.
        env.put("UV_NO_PROGRESS", "1");
        return new ToolCommand.Launch(List.copyOf(cmd), dir, env);
    }

    /** Build or update an environment's .venv from its lock, locking first if the recipe changed. */
    public static ToolCommand.Launch sync(Path uv, PyEnvs.Env e) {
        return launch(uv, e.dir(), "sync", "--project", e.dir().toString());
    }

    /** Add packages to an environment: its pyproject.toml, uv.lock and .venv together. */
    public static ToolCommand.Launch add(Path uv, PyEnvs.Env e, List<String> packages) {
        List<String> a = new ArrayList<>(List.of("add", "--project", e.dir().toString()));
        a.addAll(packages);
        return launch(uv, e.dir(), a.toArray(String[]::new));
    }

    public static ToolCommand.Launch remove(Path uv, PyEnvs.Env e, List<String> packages) {
        List<String> a = new ArrayList<>(List.of("remove", "--project", e.dir().toString()));
        a.addAll(packages);
        return launch(uv, e.dir(), a.toArray(String[]::new));
    }

    /**
     * Resolve an environment's packages together with more requirements,
     * installing nothing: it succeeds when they can live in one environment,
     * and when they cannot, uv's output names the clash. The requirements are
     * written to the process's input ({@link #checkInput}).
     */
    public static ToolCommand.Launch check(Path uv, PyEnvs.Env e) {
        String python = e.python().matches("3\\.\\d+.*") ? e.python() : "3.12";
        return launch(uv, e.dir(), "pip", "compile", "--quiet", "--no-header", "--python-version", python, "-");
    }

    /** What {@link #check} reads: the environment's packages, then the new ones. */
    public static String checkInput(PyEnvs.Env e, List<String> more) {
        StringBuilder b = new StringBuilder();
        for (String d : e.dependencies()) b.append(d).append('\n');
        for (String d : more) b.append(d).append('\n');
        return b.toString();
    }
}

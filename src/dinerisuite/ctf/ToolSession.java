package dinerisuite.ctf;

import javax.swing.*;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One tool's working state: what was typed into its form, the folder it runs
 * in, its console, and its run when one is going. Kept by the workspace so
 * every panel showing the tool shows the same. Used on the event thread;
 * output from the run's thread is gathered and handed over in batches.
 */
final class ToolSession {

    private final CtfWorkspace ws;
    final String toolId;
    final Map<String, String> values = new HashMap<>();
    String extra = "";
    /** Whether the remembered values were read in, once per run of the suite. */
    boolean recalled;
    /** The challenge folder chosen to run in, or null for the workspace. */
    Path workdir;
    private final Console console;
    private final JScrollPane scroll;
    private ToolRun run;
    private long started;
    private java.util.function.IntConsumer after;
    private final List<Runnable> listeners = new ArrayList<>();

    private final StringBuilder pending = new StringBuilder();
    private boolean flushQueued;

    ToolSession(CtfWorkspace ws, String toolId) {
        this.ws = ws;
        this.toolId = toolId;
        this.console = new Console(ws.flagPattern());
        this.scroll = new JScrollPane(console);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(16);
    }

    Console console() { return console; }
    JScrollPane view() { return scroll; }
    boolean running() { return run != null && run.running(); }

    /** Be told when a run starts or ends. */
    void addListener(Runnable r) { listeners.add(r); }
    void removeListener(Runnable r) { listeners.remove(r); }
    private void changed() { for (Runnable r : List.copyOf(listeners)) r.run(); }

    /**
     * Start the tool with what its form holds. Problems are written to the
     * console; an environment that is not built yet is offered to be built
     * first, after which the tool starts.
     */
    void start(ToolSpec t, java.awt.Component parent) {
        if (running()) return;
        ToolCommand.Launch l;
        try {
            l = ToolCommand.build(t, ws.home(), values, extra, workdir, ws.defaults());
        } catch (ToolCommand.NotBuilt nb) {
            buildThenStart(t, nb.env, parent);
            return;
        } catch (ToolCommand.Problem p) {
            console.error(p.getMessage());
            return;
        }
        launch(l, null, null);
    }

    private void buildThenStart(ToolSpec t, PyEnvs.Env env, java.awt.Component parent) {
        java.nio.file.Path uv = Uv.find();
        if (uv == null) { console.error("envs/" + env.name() + " is not built, and uv is not installed to build it."); return; }
        String heavy = env.dependencies().stream().anyMatch(d -> d.startsWith("passagemath")) ? "\nIt includes Sage: a few GB to download the first time." : "";
        if (JOptionPane.showConfirmDialog(parent, t.name() + " runs in envs/" + env.name() + ", which is not built yet." + heavy
                + "\n\nBuild it now, then run " + t.name() + "?", "Build environment", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        try {
            if (PyEnvs.compose(ws.home(), env)) console.note("envs/" + env.name() + " follows envs/" + env.base() + ": its recipe was brought in step.");
        } catch (java.io.IOException e) { console.error(e.getMessage()); return; }
        console.note("Building envs/" + env.name() + " first.");
        launch(Uv.sync(uv, env), null, code -> { if (code == 0) start(t, parent); });
    }

    /**
     * Run a launch here, writing {@code input} to it first and closing its
     * input when given; {@code after} gets the exit code, on the event thread.
     */
    void launch(ToolCommand.Launch l, String input, java.util.function.IntConsumer after) {
        if (running()) return;
        console.note("$ " + l.shown());
        console.note("  in " + l.workdir());
        try {
            started = System.nanoTime();
            this.after = after;
            run = ToolRun.start(l, this::arrived, this::ended);
            if (input != null) { run.write(input); run.closeInput(); }
        } catch (java.io.IOException e) {
            console.error("Could not start it: " + e.getMessage());
            run = null;
        }
        changed();
    }

    private void arrived(String text) {
        synchronized (pending) {
            pending.append(text);
            if (flushQueued) return;
            flushQueued = true;
        }
        SwingUtilities.invokeLater(this::flush);
    }

    private void flush() {
        String text;
        synchronized (pending) {
            text = pending.toString();
            pending.setLength(0);
            flushQueued = false;
        }
        if (!text.isEmpty()) console.output(text);
    }

    private void ended(int code) {
        SwingUtilities.invokeLater(() -> {
            flush();
            double secs = (System.nanoTime() - started) / 1e9;
            String took = secs < 10 ? String.format(java.util.Locale.ROOT, "%.1fs", secs) : Math.round(secs) + "s";
            boolean stoppedByHand = run != null && run.stopped();
            if (stoppedByHand) console.note("[stopped after " + took + "]");
            else if (code == 0) console.note("[done in " + took + "]");
            else console.error("[exit code " + code + " after " + took + "]");
            java.util.function.IntConsumer then = after;
            after = null;
            changed();
            if (then != null) then.accept(stoppedByHand ? -1 : code);
        });
    }

    /** Send a line to the running tool. */
    void send(String line) {
        if (!running()) return;
        console.typed(line + "\n");
        if (!run.write(line + "\n")) console.error("It no longer reads its input.");
    }

    /** Tell the tool its input is over (Ctrl+D). */
    void endInput() { if (running()) { run.closeInput(); console.note("[input closed]"); } }

    void stop() { if (running()) run.stop(); }
}

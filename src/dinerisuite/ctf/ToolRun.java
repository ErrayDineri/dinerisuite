package dinerisuite.ctf;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * One run of a tool: a process started from a {@link ToolCommand.Launch},
 * with its output and errors merged and handed on as text as soon as any
 * arrives (a prompt without a line end included), terminal colour codes
 * taken out. Input can be written to it while it runs. Stopping ends it and
 * every process it started.
 */
public final class ToolRun {

    private final Process process;
    private final Writer stdin;
    private volatile boolean stopped;

    private ToolRun(Process process) {
        this.process = process;
        this.stdin = new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8);
    }

    /**
     * Start a launch. {@code output} is called from a thread of the run's own,
     * in order; {@code exited} once, last, with the exit code.
     */
    public static ToolRun start(ToolCommand.Launch l, Consumer<String> output, IntConsumer exited) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(l.command()).directory(l.workdir().toFile()).redirectErrorStream(true);
        pb.environment().putAll(l.environment());
        ToolRun run = new ToolRun(pb.start());
        Thread reader = new Thread(() -> run.pump(output, exited), "tool-run-" + run.process.pid());
        reader.setDaemon(true);
        reader.start();
        return run;
    }

    private void pump(Consumer<String> output, IntConsumer exited) {
        Ansi ansi = new Ansi();
        try (Reader r = new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8)) {
            char[] buf = new char[8192];
            int n;
            while ((n = r.read(buf)) >= 0) {
                String text = ansi.strip(new String(buf, 0, n));
                if (!text.isEmpty()) output.accept(text);
            }
        } catch (IOException ignored) {
            // The stream closes when the process is stopped.
        }
        int code;
        try { code = process.waitFor(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); code = -1; }
        exited.accept(code);
    }

    /** Write to the tool's input. False once it no longer reads. */
    public boolean write(String text) {
        try { stdin.write(text); stdin.flush(); return true; }
        catch (IOException e) { return false; }
    }

    /** Close the tool's input, as Ctrl+D would. */
    public void closeInput() {
        try { stdin.close(); } catch (IOException ignored) { }
    }

    public boolean running() { return process.isAlive(); }
    public boolean stopped() { return stopped; }
    public long pid() { return process.pid(); }

    /** End it and everything it started: politely, then after two seconds by force. */
    public void stop() {
        stopped = true;
        ProcessHandle h = process.toHandle();
        java.util.List<ProcessHandle> family = new java.util.ArrayList<>(h.descendants().toList());
        family.forEach(ProcessHandle::destroy);
        h.destroy();
        Thread t = new Thread(() -> {
            try { if (!process.waitFor(2, TimeUnit.SECONDS)) { family.forEach(ProcessHandle::destroyForcibly); process.destroyForcibly(); } }
            catch (InterruptedException ignored) { }
            family.stream().filter(ProcessHandle::isAlive).forEach(ProcessHandle::destroyForcibly);
        }, "tool-stop-" + process.pid());
        t.setDaemon(true);
        t.start();
    }

    /** Takes terminal escape sequences out of text that arrives in pieces: one cut in two is held until it is whole. */
    static final class Ansi {
        private String held = "";

        String strip(String chunk) {
            String s = held + chunk;
            held = "";
            StringBuilder out = new StringBuilder(s.length());
            int i = 0;
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == '\r') {    // a carriage return alone redraws a line; as a line end it is noise
                    if (i + 1 < s.length() && s.charAt(i + 1) == '\n') { i++; continue; }
                    if (i + 1 == s.length()) { held = "\r"; break; }
                    out.append('\n'); i++; continue;
                }
                if (c != 0x1b) { out.append(c); i++; continue; }
                if (i + 1 >= s.length()) { held = s.substring(i); break; }
                char k = s.charAt(i + 1);
                int j;
                if (k == '[') {                     // CSI: parameters, then a final byte @ to ~
                    j = i + 2;
                    while (j < s.length() && (s.charAt(j) < 0x40 || s.charAt(j) > 0x7e)) j++;
                    if (j >= s.length()) { held = s.substring(i); break; }
                    i = j + 1;
                } else if (k == ']') {              // OSC: up to BEL or ESC \
                    j = i + 2;
                    while (j < s.length() && s.charAt(j) != 0x07 && !(s.charAt(j) == 0x1b && j + 1 < s.length() && s.charAt(j + 1) == '\\')) j++;
                    if (j >= s.length()) { held = s.substring(i); break; }
                    i = s.charAt(j) == 0x07 ? j + 1 : j + 2;
                } else {
                    i += 2;                         // a two-byte escape
                }
            }
            return out.toString();
        }
    }
}

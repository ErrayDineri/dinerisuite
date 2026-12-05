package dinerisuite.engine;

import dinerisuite.core.HttpMessage;
import dinerisuite.core.HttpService;
import dinerisuite.core.Issue;
import dinerisuite.core.LogEntry;
import dinerisuite.core.Param;
import dinerisuite.core.ProjectOptions;
import dinerisuite.core.ScanTask;
import dinerisuite.core.SuiteContext;
import dinerisuite.extensions.ScriptLibraryPanel.Function;
import dinerisuite.script.HttpRequestResponse;
import dinerisuite.script.Script;
import dinerisuite.script.ScriptException;
import dinerisuite.script.ScriptLibrary;
import dinerisuite.script.Utilities;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

/**
 * Runs the user's enabled scan checks on the requests of one audit, on a thread
 * of its own beside the engine. It pauses and stops with the scan, and what a
 * check sends stays inside the scan's limits.
 */
public final class CustomChecks {

    /** How long a check may take over one request. */
    static final Duration LIMIT = Duration.ofSeconds(60);
    private static final int ERRORS_SAID = 3, LINES_SAID = 1000;

    /**
     * The audits under way. The engine's history is read by whichever scan looks
     * first, so every request read is offered to all, and each takes its own.
     */
    private static final List<CustomChecks> ACTIVE = new CopyOnWriteArrayList<>();

    private final SuiteContext ctx;
    private final ScanTask task;
    private final Predicate<LogEntry> takes;
    private final Utilities.Gate limits;
    private final boolean maySend;
    private final int delayMs;
    private final List<Script> checks = new ArrayList<>();
    private final Map<Script, Integer> errors = new HashMap<>();
    private final LinkedBlockingQueue<LogEntry> queue = new LinkedBlockingQueue<>();
    private final Set<String> offered = new HashSet<>();
    private final AtomicInteger waiting = new AtomicInteger(), sent = new AtomicInteger(), found = new AtomicInteger(), lines = new AtomicInteger();
    private volatile boolean closed, stoppedByPause;
    private Thread worker;

    /**
     * @param takes   whether a request is one this audit checks
     * @param limits  why a request may not be sent by this audit, or null when it may
     * @param maySend false for a passive scan
     */
    CustomChecks(SuiteContext ctx, ScanTask task, Predicate<LogEntry> takes, Utilities.Gate limits, boolean maySend, int delayMs) {
        this.ctx = ctx;
        this.task = task;
        this.takes = takes;
        this.limits = limits;
        this.maySend = maySend;
        this.delayMs = delayMs;
    }

    /** Load the enabled checks and begin. */
    CustomChecks start() {
        for (ScriptLibrary.Saved s : ScriptLibrary.list(Function.SCAN_CHECK)) {
            if (!ScriptLibrary.enabled(s)) continue;
            try { checks.add(ScriptLibrary.open(s)); }
            catch (ScriptException e) { task.log("Custom check " + s.name() + " was left out: " + e.getMessage()); }
        }
        if (checks.isEmpty()) return this;
        task.log("Running " + checks.size() + " custom check" + (checks.size() == 1 ? "" : "s"));
        ACTIVE.add(this);
        worker = new Thread(this::work, "custom-checks-" + task.number);
        worker.setDaemon(true);
        worker.start();
        return this;
    }

    /** A request with its response, as read from the engine. */
    static void offer(LogEntry e) {
        for (CustomChecks c : ACTIVE) c.take(e);
    }

    void take(LogEntry e) {
        if (closed || !e.hasRequest() || !e.hasResponse() || !takes.test(e)) return;
        synchronized (offered) { if (!offered.add(key(e))) return; }
        waiting.incrementAndGet();
        queue.add(e);
    }

    /** The same method, address and parameter names is the same request, whatever the values. */
    private static String key(LogEntry e) {
        HttpMessage req = e.request();
        Set<String> names = new TreeSet<>();
        for (Param p : req.parameters()) names.add(p.type() + ":" + p.name());
        return req.method() + " " + e.service().url() + req.path() + " " + names;
    }

    /** Wait for the checks to have seen every request taken, unless the scan is stopped. */
    void finish() throws InterruptedException {
        while (waiting.get() > 0 && !task.cancelled() && !closed) Thread.sleep(200);
        for (Map.Entry<Script, Integer> e : errors.entrySet()) {
            if (e.getValue() > ERRORS_SAID) task.log("Custom check " + e.getKey().name() + " failed on " + e.getValue() + " requests in all");
        }
        if (sent.get() > 0) task.addRequests(sent.getAndSet(0));
    }

    /** How many issues the checks reported. */
    int found() { return found.get(); }

    void close() {
        closed = true;
        ACTIVE.remove(this);
        if (worker != null) worker.interrupt();
        for (Script s : checks) s.close();
    }

    private void work() {
        try {
            while (!closed && !task.cancelled()) {
                LogEntry e = queue.poll(500, TimeUnit.MILLISECONDS);
                if (e == null) continue;
                try { for (Script s : new ArrayList<>(checks)) check(s, e); }
                finally { waiting.decrementAndGet(); }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void check(Script s, LogEntry e) throws InterruptedException {
        while (true) {
            while (task.state() == ScanTask.State.PAUSED && !closed && !task.cancelled()) Thread.sleep(300);
            if (closed || task.cancelled()) return;
            stoppedByPause = false;
            try {
                Object result = s.run(new HttpRequestResponse(e.service(), e.request(), e.response()),
                        new Utilities(ctx, line -> say(s, line), this::refuse, ProjectOptions.AUDIT_TOOL), LIMIT);
                // A pause cut the check short even if it made nothing of that: it is run again.
                if (stoppedByPause) continue;
                report(s, result);
                return;
            } catch (ScriptException x) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                if (stoppedByPause && !s.stuck()) continue;
                if (s.stuck()) checks.remove(s);
                int n = errors.merge(s, 1, Integer::sum);
                if (n <= ERRORS_SAID) task.log("Custom check failed on " + e.url() + ": " + x.getMessage()
                        + (s.stuck() ? " It is left out of the rest of this scan." : ""));
                return;
            }
        }
    }

    private String refuse(HttpService service, HttpMessage request) {
        if (!maySend) return "A passive scan sends no requests of its own.";
        if (closed || task.cancelled()) return "The scan was stopped.";
        if (task.state() == ScanTask.State.PAUSED) {
            stoppedByPause = true;
            return "The scan is paused.";
        }
        String why = limits.refuse(service, request);
        if (why != null) return why;
        if (delayMs > 0) {
            try { Thread.sleep(delayMs); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); return "The check was stopped."; }
        }
        sent.incrementAndGet();
        return null;
    }

    private void say(Script s, String line) {
        int n = lines.incrementAndGet();
        if (n <= LINES_SAID) task.log("Custom check " + s.name() + ": " + line);
        else if (n == LINES_SAID + 1) task.log("Custom checks: further output is not shown");
    }

    private void report(Script s, Object result) {
        if (!(result instanceof Iterable<?> list)) return;
        for (Object o : list) {
            if (!(o instanceof Issue is)) continue;
            if (is.service() == null || is.path() == null) {
                say(s, "an issue was left out because it names no address. Start it with utilities.issue(title, base).");
                continue;
            }
            is.setSource("Scan " + task.number);
            ctx.addIssue(is);
            found.incrementAndGet();
        }
    }
}

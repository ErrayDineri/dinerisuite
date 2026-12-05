package dinerisuite.script;

import dinerisuite.extensions.ScriptLibraryPanel.Function;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * A compiled script. It runs on a thread of its own, one call at a time. A call
 * that passes its time limit is interrupted and the script is not run again,
 * as its thread may still be busy.
 */
public final class Script {

    private final String name;
    private final Function function;
    private final Method method;
    private final int firstLine;
    private final ExecutorService thread;
    private volatile boolean stuck;

    Script(String name, Function function, Method method, int firstLine) {
        this.name = name;
        this.function = function;
        this.method = method;
        this.firstLine = firstLine;
        this.thread = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "script-" + name);
            t.setDaemon(true);
            return t;
        });
    }

    public String name() { return name; }

    public Function function() { return function; }

    /** Whether an earlier call ran for too long, so that the script no longer runs. */
    public boolean stuck() { return stuck; }

    /** Run the script and wait for it, for no longer than the limit. */
    public synchronized Object run(HttpRequestResponse message, Utilities utilities, Duration limit) throws ScriptException {
        if (stuck) throw new ScriptException(name + " ran for too long earlier and was stopped.");
        Future<Object> call;
        try {
            call = thread.submit(() -> method.invoke(null, message, utilities));
        } catch (java.util.concurrent.RejectedExecutionException e) {
            throw new ScriptException(name + " is closed.");
        }
        try {
            return call.get(limit.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            stuck = true;
            thread.shutdownNow();
            throw new ScriptException(name + " did not finish in " + limit.toMillis() + " ms and was stopped.");
        } catch (InterruptedException e) {
            call.cancel(true);
            Thread.currentThread().interrupt();
            throw new ScriptException(name + " was stopped.");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() instanceof InvocationTargetException i ? i.getCause() : e.getCause();
            throw new ScriptException(name + line(cause) + ": " + cause, cause);
        }
    }

    /** Let go of the script's thread. */
    public void close() { thread.shutdownNow(); }

    private String line(Throwable t) {
        for (StackTraceElement x : t.getStackTrace()) {
            if (x.getClassName().startsWith(method.getDeclaringClass().getName())) {
                return ", line " + (x.getLineNumber() - firstLine + 1);
            }
        }
        return "";
    }
}

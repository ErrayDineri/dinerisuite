package dinerisuite.script;

import dinerisuite.core.LogEntry;
import dinerisuite.extensions.ScriptLibraryPanel.Function;

import java.time.Duration;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * A saved filter or custom column, run on the rows of a table. Each row's answer
 * is kept until the row's messages change, because tables ask often.
 */
public final class RowScript {

    /** How long one row may take. */
    static final Duration LIMIT = Duration.ofSeconds(2);

    private record Stamp(boolean response, boolean edited, int length) {}

    private record Answer(Stamp stamp, Object value, String problem) {}

    private final String name;
    private final Function function;
    private final Utilities utilities = Utilities.lookingOnly(line -> dinerisuite.core.Debug.log("script: " + line));
    private final Map<Object, Answer> answers = new WeakHashMap<>();
    private Script script;
    private String problem = "";

    public RowScript(String name, Function function) {
        this.name = name;
        this.function = function;
    }

    public String name() { return name; }

    /** What went wrong most recently, or an empty string. */
    public synchronized String problem() { return problem; }

    /** The script's answer for the entry. */
    public Object value(LogEntry e) throws ScriptException {
        return value(e, new Stamp(e.hasResponse(), e.edited(), e.responseLen()),
                () -> new HttpRequestResponse(e.service(), e.request(), e.response()));
    }

    private synchronized Object value(Object row, Stamp stamp, java.util.function.Supplier<HttpRequestResponse> message) throws ScriptException {
        Answer known = answers.get(row);
        if (known == null || !known.stamp.equals(stamp)) {
            known = ask(stamp, message);
            answers.put(row, known);
        }
        if (known.problem != null) throw new ScriptException(known.problem);
        return known.value;
    }

    private Answer ask(Stamp stamp, java.util.function.Supplier<HttpRequestResponse> message) {
        try {
            if (script == null) script = load();
            Object value = script.run(message.get(), utilities, LIMIT);
            // Only plain values are kept, so that an answer cannot hold on to the messages.
            if (value != null && !(value instanceof Number) && !(value instanceof Boolean)) value = String.valueOf(value);
            return new Answer(stamp, value, null);
        } catch (ScriptException e) {
            problem = e.getMessage();
            return new Answer(stamp, null, e.getMessage());
        } catch (RuntimeException e) {
            problem = name + ": " + e;
            return new Answer(stamp, null, problem);
        }
    }

    private Script load() throws ScriptException {
        for (ScriptLibrary.Saved s : ScriptLibrary.list(function)) if (s.name().equals(name)) return ScriptLibrary.load(s);
        throw new ScriptException(name + " is not in the script library.");
    }
}

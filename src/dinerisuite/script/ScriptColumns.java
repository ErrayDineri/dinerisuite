package dinerisuite.script;

import dinerisuite.core.LogEntry;
import dinerisuite.extensions.ScriptLibraryPanel.Function;

import javax.swing.SwingUtilities;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The custom columns of one table, which come after the table's own. Values are
 * worked out on a thread of their own and filled in as they are ready, so a slow
 * script never holds up the window. Used on the event thread only.
 */
public final class ScriptColumns {

    /** Orders numbers by size and everything else by its text. */
    public static final Comparator<Object> ORDER = (a, b) -> {
        boolean na = a instanceof Number, nb = b instanceof Number;
        if (na && nb) return Double.compare(((Number) a).doubleValue(), ((Number) b).doubleValue());
        if (na != nb) return na ? -1 : 1;
        return String.CASE_INSENSITIVE_ORDER.compare(String.valueOf(a), String.valueOf(b));
    };

    private static final class Column {
        final RowScript script;
        final Map<LogEntry, Object> values = new WeakHashMap<>();
        final Map<LogEntry, Integer> sizes = new WeakHashMap<>();   // the row as it was when its value was worked out
        Column(String name) { script = new RowScript(name, Function.TABLE_COLUMN); }
    }

    private record Wanted(Column column, LogEntry row, int size) {}

    private final List<Column> columns = new ArrayList<>();
    private final Map<Wanted, Boolean> wanted = new LinkedHashMap<>();
    private Runnable filled = () -> {};
    private boolean working;

    /** Called when values have been filled in. */
    public void onFilled(Runnable r) { filled = r; }

    public int count() { return columns.size(); }

    public String name(int i) { return columns.get(i).script.name(); }

    public void add(String name) { columns.add(new Column(name)); }

    /** Take a column away by its place. */
    public void remove(int i) { columns.remove(i); }

    /** The value to show now: an empty string while it is being worked out. */
    public Object value(int i, LogEntry e) {
        Column c = columns.get(i);
        int size = e.hasResponse() ? e.responseLen() + 1 : 0;
        Integer had = c.sizes.get(e);
        if (had == null || had != size) {
            wanted.put(new Wanted(c, e, size), true);
            if (!working) work();
        }
        return c.values.getOrDefault(e, "");
    }

    private void work() {
        working = true;
        List<Wanted> batch = new ArrayList<>(wanted.keySet());
        Thread t = new Thread(() -> {
            Map<Wanted, Object> done = new HashMap<>();
            for (Wanted w : batch) {
                try {
                    Object v = w.column.script.value(w.row);
                    done.put(w, v == null ? "" : v);
                } catch (ScriptException e) {
                    done.put(w, "Error: " + e.getMessage());
                }
            }
            SwingUtilities.invokeLater(() -> {
                done.forEach((w, v) -> {
                    w.column.values.put(w.row, v);
                    w.column.sizes.put(w.row, w.size);
                    wanted.remove(w);
                });
                working = false;
                filled.run();
                if (!wanted.isEmpty()) work();
            });
        }, "custom-columns");
        t.setDaemon(true);
        t.start();
    }
}

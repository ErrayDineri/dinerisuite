package dinerisuite.ui;

import dinerisuite.core.Settings;
import dinerisuite.extensions.ScriptLibraryPanel.Function;
import dinerisuite.script.ScriptColumns;
import dinerisuite.script.ScriptCompiler;
import dinerisuite.script.ScriptException;
import dinerisuite.script.ScriptLibrary;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableColumn;
import javax.swing.table.TableColumnModel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The menu every table's kebab opens: "Table layout" with one check item per
 * column to show or hide it, "Restore default layout", and "Add custom
 * column". Hidden columns are kept (removed from the column model, remembered
 * on the table) so they can be restored; the default layout is whatever the
 * table had the first time the menu saw it.
 */
public final class TableLayoutMenu {
    private TableLayoutMenu() {}

    private static final String HIDDEN = "dinerisuite.table.hidden";
    private static final String DEFAULT = "dinerisuite.table.default";
    private static final String CUSTOM = "dinerisuite.table.customColumns";

    /** Build the menu for this table. */
    public static JPopupMenu build(JTable table) {
        JPopupMenu m = new JPopupMenu();
        JMenu layout = new JMenu("Table layout");
        layout.setFont(Ui.PLAIN);
        layout.setIcon(Glyphs.copy(14, Theme.MUTED));
        rememberDefault(table);
        List<TableColumn> hidden = hidden(table);
        // Every column the model knows, in the table's current order then the hidden ones.
        List<TableColumn> all = new ArrayList<>();
        TableColumnModel cm = table.getColumnModel();
        for (int i = 0; i < cm.getColumnCount(); i++) all.add(cm.getColumn(i));
        all.addAll(hidden);
        for (TableColumn col : all) {
            String name = String.valueOf(col.getHeaderValue());
            if (name.isBlank()) name = "(column " + (col.getModelIndex() + 1) + ")";
            JCheckBoxMenuItem item = new JCheckBoxMenuItem(name, !hidden.contains(col));
            item.setFont(Ui.PLAIN);
            item.addActionListener(e -> {
                if (item.isSelected()) { hidden.remove(col); cm.addColumn(col); }
                else if (cm.getColumnCount() > 1) { hidden.add(col); cm.removeColumn(col); }
            });
            layout.add(item);
        }
        layout.addSeparator();
        JMenuItem restore = new JMenuItem("Restore default layout");
        restore.setFont(Ui.PLAIN);
        restore.addActionListener(e -> restoreDefault(table));
        layout.add(restore);
        m.add(layout);

        if (!(table.getClientProperty(CUSTOM) instanceof Columns c)) return m;
        JMenuItem custom = new JMenuItem("Add custom column");
        custom.setFont(Ui.PLAIN);
        custom.setIcon(Glyphs.plus(14, Theme.MUTED));
        custom.addActionListener(e -> addCustomColumn(table, c));
        m.add(custom);
        if (c.scripts.count() > 0) {
            JMenu remove = new JMenu("Remove custom column");
            remove.setFont(Ui.PLAIN);
            for (int i = 0; i < c.scripts.count(); i++) {
                int at = i;
                JMenuItem item = new JMenuItem(c.scripts.name(i));
                item.setFont(Ui.PLAIN);
                item.addActionListener(e -> { removeColumn(table, c, at); save(c); });
                remove.add(item);
            }
            m.add(remove);
        }
        return m;
    }

    @SuppressWarnings("unchecked")
    private static List<TableColumn> hidden(JTable t) {
        Object o = t.getClientProperty(HIDDEN);
        if (o instanceof List<?> l) return (List<TableColumn>) l;
        List<TableColumn> l = new ArrayList<>();
        t.putClientProperty(HIDDEN, l);
        return l;
    }

    private static void rememberDefault(JTable t) {
        if (t.getClientProperty(DEFAULT) != null) return;
        List<TableColumn> cols = new ArrayList<>();
        TableColumnModel cm = t.getColumnModel();
        for (int i = 0; i < cm.getColumnCount(); i++) cols.add(cm.getColumn(i));
        t.putClientProperty(DEFAULT, cols);
    }

    @SuppressWarnings("unchecked")
    private static void restoreDefault(JTable t) {
        Object o = t.getClientProperty(DEFAULT);
        if (!(o instanceof List<?> def)) return;
        TableColumnModel cm = t.getColumnModel();
        List<TableColumn> shown = new ArrayList<>(java.util.Collections.list(cm.getColumns()));
        while (cm.getColumnCount() > 0) cm.removeColumn(cm.getColumn(0));
        List<TableColumn> custom = new ArrayList<>(hidden(t));
        custom.addAll(shown);
        custom.removeIf(c -> def.contains(c) || !String.valueOf(c.getIdentifier()).startsWith(CUSTOM + ":"));
        for (TableColumn c : (List<TableColumn>) def) cm.addColumn(c);
        for (TableColumn c : custom) cm.addColumn(c);   // added since the default was noted
        hidden(t).clear();
    }

    // ---- custom columns ----

    private record Columns(ScriptColumns scripts, Settings settings, String key, int own) {}

    /**
     * Let the table have custom columns, which its model shows after its own,
     * and put back the ones chosen last time. A table without this offers none.
     */
    public static void customColumns(JTable t, ScriptColumns scripts, Settings settings, String id) {
        Columns c = new Columns(scripts, settings, "table." + id + ".customColumns", t.getModel().getColumnCount());
        t.putClientProperty(CUSTOM, c);
        scripts.onFilled(() -> {
            int rows = t.getModel().getRowCount();
            if (rows > 0) ((AbstractTableModel) t.getModel()).fireTableRowsUpdated(0, rows - 1);
        });
        // The columns are added one by one below; the table must not make them all again.
        t.setAutoCreateColumnsFromModel(false);
        for (String name : settings.get(c.key, "").split("\n")) if (!name.isBlank()) addColumn(t, c, name);
    }

    private static void addColumn(JTable t, Columns c, String name) {
        c.scripts.add(name);
        TableColumn col = new TableColumn(c.own + c.scripts.count() - 1, 120);
        col.setHeaderValue(name);
        col.setIdentifier(CUSTOM + ":" + name);
        t.getColumnModel().addColumn(col);
        modelChanged(t, c);
    }

    private static void removeColumn(JTable t, Columns c, int at) {
        List<TableColumn> all = new ArrayList<>(java.util.Collections.list(t.getColumnModel().getColumns()));
        all.addAll(hidden(t));
        for (TableColumn col : all) {
            if (col.getModelIndex() == c.own + at) {
                t.getColumnModel().removeColumn(col);
                hidden(t).remove(col);
                if (t.getClientProperty(DEFAULT) instanceof List<?> def) def.remove(col);
            } else if (col.getModelIndex() > c.own + at) {
                col.setModelIndex(col.getModelIndex() - 1);
            }
        }
        c.scripts.remove(at);
        modelChanged(t, c);
    }

    /** Tell the sorter of the new shape, keeping the order the rows are in. */
    private static void modelChanged(JTable t, Columns c) {
        RowSorter<? extends javax.swing.table.TableModel> sorter = t.getRowSorter();
        List<? extends RowSorter.SortKey> keys = sorter == null ? List.of() : sorter.getSortKeys();
        ((AbstractTableModel) t.getModel()).fireTableStructureChanged();
        if (!(sorter instanceof DefaultRowSorter<?, ?> d)) return;
        for (int i = 0; i < c.scripts.count(); i++) d.setComparator(c.own + i, ScriptColumns.ORDER);
        d.setSortKeys(keys.stream().filter(k -> k.getColumn() < c.own).toList());
    }

    private static void save(Columns c) {
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < c.scripts.count(); i++) names.append(c.scripts.name(i)).append('\n');
        c.settings.set(c.key, names.toString());
    }

    /** A custom column is a script of the library: pick a saved one, or write one and save it there. */
    private static void addCustomColumn(JTable t, Columns c) {
        List<ScriptLibrary.Saved> saved = ScriptLibrary.list(Function.TABLE_COLUMN);
        String[] choices = new String[saved.size() + 1];
        choices[0] = "New script";
        for (int i = 0; i < saved.size(); i++) choices[i + 1] = saved.get(i).name();
        JComboBox<String> from = Ui.combo(choices);
        JTextField name = Ui.field("");
        String example = "return requestResponse.response() == null ? \"\" : requestResponse.response().statusCode();";
        JTextArea script = new JTextArea(example, 8, 56);
        script.setFont(Ui.MONO);
        from.addActionListener(e -> {
            int i = from.getSelectedIndex();
            name.setText(i <= 0 ? "" : saved.get(i - 1).name());
            name.setEnabled(i <= 0);
            try { script.setText(i <= 0 ? example : Files.readString(saved.get(i - 1).file())); }
            catch (IOException ex) { script.setText(""); }
            script.setEditable(i <= 0);
        });
        JPanel form = new JPanel(new java.awt.BorderLayout(0, 6));
        form.add(Ui.form("Script:", from, "Column name:", name), java.awt.BorderLayout.NORTH);
        form.add(Ui.vbox(Ui.label(Function.TABLE_COLUMN.signature), Ui.scroll(script)), java.awt.BorderLayout.CENTER);
        while (JOptionPane.showConfirmDialog(t, form, "Add custom column", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            String problem = null, n = name.getText().strip();
            if (!n.matches("[A-Za-z0-9 _.-]+")) problem = "Give the column a name of letters, digits, spaces, dots, dashes and underscores.";
            for (int i = 0; i < c.scripts.count(); i++) if (c.scripts.name(i).equals(n)) problem = "This table already has that column.";
            if (problem == null) {
                try {
                    ScriptCompiler.compile(n, Function.TABLE_COLUMN, script.getText()).close();
                    if (from.getSelectedIndex() <= 0) {
                        Path file = ScriptLibrary.folder(Function.TABLE_COLUMN).resolve(n + ".java");
                        if (Files.exists(file)) problem = "The library already has a custom column named " + n + ".";
                        else {
                            Files.createDirectories(file.getParent());
                            Files.writeString(file, script.getText());
                        }
                    }
                } catch (ScriptException e) {
                    problem = e.getMessage();
                } catch (IOException e) {
                    problem = "Could not save the script: " + e.getMessage();
                }
            }
            if (problem == null) {
                addColumn(t, c, n);
                save(c);
                return;
            }
            JOptionPane.showMessageDialog(t, problem, "Add custom column", JOptionPane.WARNING_MESSAGE);
        }
    }
}

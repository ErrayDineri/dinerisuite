package dinerisuite.extensions;

import dinerisuite.engine.ZapEngine;
import dinerisuite.ui.Glyphs;
import dinerisuite.ui.Theme;
import dinerisuite.ui.Ui;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Extensions > Installed, below DineriSuite's own extensions: the scan engine's
 * add-ons installed from the Store. They are code for the engine rather than
 * tools of the suite, so what DineriSuite shows of them is their scan checks.
 * The table says how many each brings, which other add-on needs it, and
 * whether the running engine has it yet. It is read again each time it is
 * shown, so an install or removal in the Store is seen here.
 */
final class EngineAddonsSection extends JPanel {

    static final String[] COLUMNS = {"Name", "Version", "Status", "In DineriSuite", "Needed by", "State"};

    private List<ZapEngine.Addon> rows = List.of();
    final DefaultTableModel model = new DefaultTableModel(COLUMNS, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable table = new JTable(model);
    final JTextArea said = Ui.note("");
    private final JButton remove = Ui.button("Remove", "Take the selected add-on out of the scan engine");

    EngineAddonsSection() {
        super(new BorderLayout());
        setOpaque(false);
        boolean big = Ui.fontGrowth() > 0;

        JButton help = Ui.helpButton("Scan engine add-ons",
                "An add-on from the Store is code for the scan engine, ZAP. What DineriSuite shows of it is its scan checks: "
                + "active ones under Settings > Scanner > active policy, passive ones under Settings > Scanner > passive, "
                + "where each can be switched off. They run in your scans like the engine's own checks. "
                + "Windows, menus, tools and settings pages an add-on adds to ZAP's own window, such as the Fuzzer, "
                + "do not appear in DineriSuite. "
                + "An add-on that others need was installed with them. "
                + "The engine takes up an add-on when it starts: one installed while it runs is used once DineriSuite is restarted.");
        help.setIcon(Glyphs.help(big ? 22 : 21, Theme.TEXT));
        help.setBorder(big ? Ui.pad(0, 0, 0, 1) : null);
        JPanel headRow = new JPanel(new BorderLayout());
        headRow.setOpaque(false);
        JLabel title = Ui.heading("Scan engine add-ons");
        title.setBorder(big ? Ui.pad(0, 0, 2, 0) : Ui.pad(1, 0, 1, 0));
        headRow.add(title, BorderLayout.WEST);
        headRow.add(help, BorderLayout.EAST);
        headRow.setPreferredSize(new Dimension(10, big ? 22 : 21));
        JLabel blurb = Ui.label("Add-ons installed from the Store run inside the scan engine. Their scan checks are listed under Settings > Scanner.");
        blurb.setForeground(Theme.TEXT);
        blurb.setBorder(Ui.pad(0, 0, 9, 0));

        Ui.styleTable(table);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        Ui.distributeWidths(table, 170, 80, 60, 230, 150, 150);
        table.getSelectionModel().addListSelectionListener(e -> remove.setEnabled(selected() != null));
        remove.setEnabled(false);
        remove.addActionListener(e -> remove());
        remove.setBorder(Ui.pad(big ? 2 : 0, 0, 0, 0));

        JPanel block = new JPanel(new GridLayout(1, 1));
        block.setOpaque(false);
        block.add(remove);
        block.setPreferredSize(Ui.buttonBlock(1));
        JPanel buttons = new JPanel(new BorderLayout());
        buttons.setOpaque(false);
        buttons.add(block, BorderLayout.NORTH);
        JScrollPane sp = Ui.scroll(table);
        // Room for four rows under the heading.
        sp.setPreferredSize(new Dimension(600, table.getRowHeight() * 4 + table.getTableHeader().getPreferredSize().height + 6));
        JPanel tableRow = new JPanel(new BorderLayout(10, 0));
        tableRow.setOpaque(false);
        tableRow.add(buttons, BorderLayout.WEST);
        tableRow.add(sp, BorderLayout.CENTER);
        said.setBorder(Ui.pad(6, 0, 0, 0));
        Ui.sizeNote(said, 760);

        add(dinerisuite.ui.Sections.column(0, dinerisuite.ui.Sections.fill(headRow), dinerisuite.ui.Sections.gap(big ? 11 : 10),
                dinerisuite.ui.Sections.fill(blurb), dinerisuite.ui.Sections.gap(6), dinerisuite.ui.Sections.fill(tableRow),
                dinerisuite.ui.Sections.fill(said)), BorderLayout.CENTER);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER), Ui.pad(big ? 11 : 10, 15, 17, 15)));

        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) reload();
        });
        reload();
    }

    /** Read the store's add-ons again, keeping the selection. */
    void reload() {
        ZapEngine.Addon was = selected();
        rows = chosenFirst(ZapEngine.installedAddonDetails());
        Set<String> inUse = inUse();
        model.setRowCount(0);
        for (ZapEngine.Addon a : rows) model.addRow(new Object[]{
                a.name(), a.version(), status(a.status()), adds(a), neededBy(a, rows), state(a, inUse)});
        if (was != null) for (int r = 0; r < rows.size(); r++) if (rows.get(r).id().equals(was.id())) table.setRowSelectionInterval(r, r);
        remove.setEnabled(selected() != null);
        if (rows.isEmpty() && said.getText().isEmpty()) say("None installed. Add-ons the Store installs are listed here.");
        else if (!rows.isEmpty() && said.getText().startsWith("None installed")) say("");
    }

    /** The add-ons the user chose before those installed because one of them needs them; by name within each. */
    static List<ZapEngine.Addon> chosenFirst(List<ZapEngine.Addon> all) {
        List<ZapEngine.Addon> out = new ArrayList<>(all);
        out.sort(java.util.Comparator.comparing(a -> !neededBy(a, all).isEmpty()));
        return out;
    }

    private ZapEngine.Addon selected() {
        int r = table.getSelectedRow();
        return r < 0 || r >= rows.size() ? null : rows.get(r);
    }

    private void remove() {
        ZapEngine.Addon a = selected();
        if (a == null) return;
        String needers = neededBy(a, rows);
        if (!needers.isEmpty()) {
            int go = JOptionPane.showConfirmDialog(SwingUtilities.getWindowAncestor(this),
                    needers + " needs " + a.name() + ", and will not load without it.\nRemove " + a.name() + " anyway?",
                    "Remove add-on", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
            if (go != JOptionPane.OK_OPTION) return;
        }
        try {
            ZapEngine.removeAddon(a.id());
        } catch (java.io.IOException e) {
            say("Could not remove " + a.name() + ": " + e.getMessage());
            return;
        }
        Set<String> using = inUse();
        boolean running = using != null && using.contains(a.id());
        rows = chosenFirst(ZapEngine.installedAddonDetails());
        List<String> left = new ArrayList<>();
        for (ZapEngine.Addon other : rows) if (a.needs().contains(other.id()) && neededBy(other, rows).isEmpty()) left.add(other.name());
        say("Removed " + a.name() + "."
                + (running ? " The running engine keeps it until DineriSuite is restarted." : "")
                + (left.isEmpty() ? "" : " " + String.join(" and ", left) + (left.size() == 1 ? " was" : " were")
                        + " installed with it, and nothing needs " + (left.size() == 1 ? "it" : "them") + " now."));
        reload();
    }

    private void say(String text) {
        said.setText(text);
        Ui.sizeNote(said, 760);
        revalidate();
    }

    /** The add-ons the running engine was started with; null when it is not running. */
    private static Set<String> inUse() {
        try {
            ZapEngine engine = ZapEngine.shared();
            return engine != null && engine.running() ? engine.addonsInUse() : null;
        } catch (RuntimeException e) { return null; }
    }

    static String status(String s) {
        return s.isEmpty() ? "" : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    /** What of the add-on DineriSuite shows: its scan checks. */
    static String adds(ZapEngine.Addon a) {
        List<String> parts = new ArrayList<>();
        if (a.activeChecks() > 0) parts.add(a.activeChecks() + " active");
        if (a.passiveChecks() > 0) parts.add(a.passiveChecks() + " passive");
        if (parts.isEmpty()) return "No scan checks";
        return String.join(" and ", parts) + (a.activeChecks() + a.passiveChecks() == 1 ? " scan check" : " scan checks");
    }

    /** The names of the installed add-ons that need this one. */
    static String neededBy(ZapEngine.Addon a, List<ZapEngine.Addon> all) {
        List<String> by = new ArrayList<>();
        for (ZapEngine.Addon other : all) if (other != a && other.needs().contains(a.id())) by.add(other.name());
        by.sort(String.CASE_INSENSITIVE_ORDER);
        return String.join(", ", by);
    }

    /** Whether the engine uses it: it takes up the store's add-ons as it starts. */
    static String state(ZapEngine.Addon a, Set<String> inUse) {
        if (inUse == null) return "Ready";
        return inUse.contains(a.id()) ? "In use" : "After a restart";
    }
}

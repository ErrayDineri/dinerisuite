package dinerisuite.ui;

import dinerisuite.core.HttpMessage;
import dinerisuite.core.HttpService;
import dinerisuite.core.SuiteContext;
import dinerisuite.extensions.ScriptLibraryPanel.Function;
import dinerisuite.script.HttpRequestResponse;
import dinerisuite.script.ScriptException;
import dinerisuite.script.ScriptLibrary;
import dinerisuite.script.Utilities;

import javax.swing.*;
import java.awt.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/**
 * The "Custom actions" side panel of a message editor: scripts that act on
 * the shown request or response. Empty until some exist, with Add samples,
 * Load and New; populated, a list of the actions with Run beside each.
 * Actions are scripts of the custom-action function in the script library
 * (Extensions > Script library), so one place manages them.
 */
public final class CustomActionsPanel extends JPanel {

    /** The messages an action runs on, and where a changed request goes. */
    public interface Target {
        SuiteContext context();
        HttpService service();
        /** The request as it is now, or null when there is none. */
        HttpMessage request();
        /** The response shown, or null when there is none. */
        HttpMessage response();
        /** Show a changed request. */
        void showRequest(byte[] raw);
    }

    private static final Duration LIMIT = Duration.ofSeconds(60);
    private static final int OUTPUT_LIMIT = 100_000;

    private static Path dir() { return ScriptLibrary.folder(Function.CUSTOM_ACTION); }

    private final Target target;
    private final JList<String> list;
    private final JButton run, stop;
    private final JTextArea output = new JTextArea();
    private Thread running;

    private final CardLayout cards = new CardLayout();
    private final DefaultListModel<String> model = new DefaultListModel<>();

    public CustomActionsPanel(Target target) {
        this.target = target;
        setLayout(cards);
        setOpaque(false);

        JPanel col = new JPanel();
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        col.setOpaque(false);
        JLabel icon = new JLabel(Glyphs.bolt(64, new Color(0x5C, 0x9A, 0xCF)));
        JLabel h = new JLabel("No custom actions");
        h.setFont(new Font("Dialog", Font.BOLD, 16));
        JTextArea t = Ui.note("Try our sample scripts to see how they work. You can also load scripts from your library or create your own.");
        Ui.sizeNote(t, 240);
        JButton samples = Ui.primaryButton("Add samples", "Add sample custom actions to the library");
        samples.addActionListener(e -> { addSamples(); reload(); });
        JButton load = Ui.button("Load", "Select a script from the library");
        load.setIcon(Glyphs.arrow(14, Theme.ICON, 1));
        load.addActionListener(e -> load());
        JButton neu = Ui.button("New", "Create a custom action");
        neu.setIcon(Glyphs.plus(14, Theme.ICON));
        neu.addActionListener(e -> goToLibrary());
        JLabel learn = new JLabel("<html><u>Learn more</u></html>");
        learn.setFont(Ui.PLAIN);
        learn.setForeground(new Color(0x1A, 0x5F, 0xB4));
        learn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        learn.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) { Unbuilt.openProject(CustomActionsPanel.this); }
        });
        for (JComponent c : new JComponent[]{icon, h, t, samples, Ui.row(load, neu), learn}) {
            c.setAlignmentX(Component.CENTER_ALIGNMENT);
            col.add(c);
            col.add(Box.createVerticalStrut(12));
        }
        JPanel empty = new JPanel(new GridBagLayout());
        empty.setOpaque(false);
        empty.add(col, new GridBagConstraints());
        add(empty, "empty");

        list = new JList<>(model);
        list.setFont(Ui.PLAIN);
        list.setFixedCellHeight(26);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) { if (e.getClickCount() == 2) runSelected(); }
        });
        run = Ui.primaryButton("Run", "run the selected action on this message");
        run.addActionListener(e -> runSelected());
        stop = Ui.button("Stop", "Stop the action that is running");
        stop.setEnabled(false);
        stop.addActionListener(e -> { if (running != null) running.interrupt(); });
        JButton edit = Ui.button("Edit");
        edit.addActionListener(e -> goToLibrary());
        JButton more = Ui.button("Load");
        more.addActionListener(e -> load());
        JPanel full = new JPanel(new BorderLayout(0, 6));
        full.setOpaque(false);
        full.setBorder(Ui.pad(8, 8, 8, 8));
        output.setFont(Ui.MONO);
        output.setEditable(false);
        output.setLineWrap(true);
        output.setWrapStyleWord(true);
        JScrollPane outputScroll = Ui.scroll(output);
        outputScroll.setPreferredSize(new Dimension(10, 140));
        JPanel south = new JPanel(new BorderLayout(0, 6));
        south.setOpaque(false);
        south.add(Ui.vbox(Ui.row(run, stop), Ui.row(edit, more)), BorderLayout.NORTH);
        south.add(outputScroll, BorderLayout.CENTER);
        full.add(Ui.scroll(list), BorderLayout.CENTER);
        full.add(south, BorderLayout.SOUTH);
        add(full, "list");
        // Scripts may have been added in the library since the panel was last open.
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) reload();
        });
        reload();
    }

    private void reload() {
        String selected = list.getSelectedValue();
        model.clear();
        for (ScriptLibrary.Saved s : ScriptLibrary.list(Function.CUSTOM_ACTION)) model.addElement(s.name());
        if (selected != null) list.setSelectedValue(selected, true);
        cards.show(this, model.isEmpty() ? "empty" : "list");
    }

    // ---- running ----

    private void runSelected() {
        String name = list.getSelectedValue();
        if (name == null || running != null) return;
        ScriptLibrary.Saved saved = ScriptLibrary.list(Function.CUSTOM_ACTION).stream()
                .filter(s -> s.name().equals(name)).findFirst().orElse(null);
        if (saved == null) { reload(); return; }
        HttpMessage request = target.request();
        byte[] before = request == null ? null : request.raw().clone();
        HttpRequestResponse message = new HttpRequestResponse(target.service(),
                request == null ? null : request.copy(), target.response() == null ? null : target.response().copy());
        Utilities utilities = new Utilities(target.context(), this::say);
        output.setText("");
        run.setEnabled(false);
        stop.setEnabled(true);
        running = new Thread(() -> {
            String problem = null;
            try {
                ScriptLibrary.load(saved).run(message, utilities, LIMIT);
            } catch (ScriptException e) {
                problem = e.getMessage();
            } catch (RuntimeException e) {
                problem = e.toString();
            }
            String failed = problem;
            SwingUtilities.invokeLater(() -> finished(name, message, before, failed));
        }, "custom-action");
        running.setDaemon(true);
        running.start();
    }

    private void finished(String name, HttpRequestResponse message, byte[] before, String failed) {
        running = null;
        run.setEnabled(true);
        stop.setEnabled(false);
        if (failed != null) { append(failed); return; }
        if (message.requestChanged()) {
            HttpMessage now = target.request();
            // What was typed while the action ran is not overwritten.
            if (now == null || !java.util.Arrays.equals(now.raw(), before)) {
                append("The request was edited while " + name + " ran, so the action's changes were not applied.");
                return;
            }
            target.showRequest(message.request().raw());
        }
        append("Finished: " + name);
    }

    private void say(String line) { SwingUtilities.invokeLater(() -> append(line)); }

    private void append(String line) {
        output.append(line + "\n");
        int over = output.getDocument().getLength() - OUTPUT_LIMIT;
        if (over > 0) output.replaceRange("", 0, over);
        output.setCaretPosition(output.getDocument().getLength());
    }

    private void addSamples() {
        try {
            Files.createDirectories(dir());
            write("Add a header", "// void action(HttpRequestResponse requestResponse, Utilities utilities)\n"
                    + "requestResponse.request().setHeader(\"X-Custom\", \"1\");\n");
            write("Copy response body", "// void action(HttpRequestResponse requestResponse, Utilities utilities)\n"
                    + "utilities.clipboard(requestResponse.response().body());\n");
            write("Log status code", "// void action(HttpRequestResponse requestResponse, Utilities utilities)\n"
                    + "utilities.log(\"Status: \" + requestResponse.response().statusCode());\n");
        } catch (java.io.IOException e) {
            JOptionPane.showMessageDialog(this, "Could not write the samples: " + e.getMessage(), "Add samples", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void write(String name, String body) throws java.io.IOException {
        Path f = dir().resolve(name + ".java");
        if (!Files.exists(f)) Files.writeString(f, body);
    }

    private void load() {
        JFileChooser fc = new dinerisuite.ui.FileChooser();
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            Files.createDirectories(dir());
            Path src = fc.getSelectedFile().toPath();
            String base = src.getFileName().toString().replaceAll("\\.[^.]+$", "");
            Files.copy(src, dir().resolve(base + ".java"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (java.io.IOException e) {
            JOptionPane.showMessageDialog(this, "Could not load: " + e.getMessage(), "Load", JOptionPane.ERROR_MESSAGE);
        }
        reload();
    }

    private void goToLibrary() {
        for (Frame f : Frame.getFrames()) if (f instanceof SuiteFrame sf) { sf.selectTool("extensions"); break; }
    }
}

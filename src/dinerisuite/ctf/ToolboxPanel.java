package dinerisuite.ctf;

import dinerisuite.core.Category;
import dinerisuite.ui.Theme;
import dinerisuite.ui.Ui;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * The tools of the CTF workspace, or of one category of it: a searchable
 * list on the left; on the right the chosen tool's form, where it runs, and
 * its console, with a line to type to it while it runs and the flags its
 * output held.
 */
final class ToolboxPanel extends JPanel {

    private final CtfWorkspace ws;
    private final Category filter;
    private final DefaultListModel<ToolSpec> model = new DefaultListModel<>();
    private final JList<ToolSpec> list = new JList<>(model);
    private final JTextField search = Ui.field("", 14);
    private final JLabel problems = new JLabel();
    /** The right side: the chosen tool or the empty state. The guide view in it is built once and stays put. */
    private final CardLayout rightCards = new CardLayout();
    private final JPanel right = new JPanel(rightCards);
    private final JPanel emptyCard = new JPanel(new BorderLayout());
    private final JPanel headHolder = new JPanel(new BorderLayout());
    private final JPanel runHolder = new JPanel(new BorderLayout());
    private final JTabbedPane toolTabs = new JTabbedPane();
    private final GuideView guide = new GuideView(true);
    /** Tools whose Run tab was looked at, so their guide does not come first again. */
    private final java.util.Set<String> runSeen = new java.util.HashSet<>();
    private ToolSpec shown;
    private ToolSession session;
    private Runnable sessionListener;
    private final Runnable rescanListener = this::reload;

    // The parts of the right-hand side that follow the session's state.
    private JButton runButton, stopButton;
    private JTextField inputLine;
    private JButton sendButton, eofButton;
    private final JPanel flagRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
    private final JPanel consoleHolder = new JPanel(new BorderLayout());

    ToolboxPanel(CtfWorkspace ws, Category filter) {
        super(new BorderLayout());
        this.ws = ws;
        this.filter = filter;
        setBackground(Theme.BG);

        list.setCellRenderer(new Row());
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) show(list.getSelectedValue()); });
        search.putClientProperty("JTextField.placeholderText", "Search tools");
        search.getDocument().addDocumentListener(onChange(this::refill));

        JButton refresh = Ui.button("Rescan", "Look for tools in the workspace again: new catalogue entries, scripts and solve scripts");
        refresh.addActionListener(e -> ws.rescan());
        problems.setForeground(new Color(0xE0, 0x46, 0x5A));
        problems.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        problems.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) { showProblems(); }
        });

        JPanel top = new JPanel(new BorderLayout(6, 0));
        top.setOpaque(false);
        top.setBorder(Ui.pad(8, 8, 6, 8));
        top.add(search, BorderLayout.CENTER);
        top.add(refresh, BorderLayout.EAST);
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setOpaque(false);
        bottom.setBorder(Ui.pad(4, 10, 6, 8));
        bottom.add(problems, BorderLayout.WEST);
        JPanel left = new JPanel(new BorderLayout());
        left.setBackground(Theme.BG);
        left.add(top, BorderLayout.NORTH);
        JScrollPane ls = new JScrollPane(list);
        GroupedRows.reflowOnResize(list, ls);
        ls.setBorder(BorderFactory.createMatteBorder(1, 0, 1, 0, Theme.BORDER));
        ls.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        left.add(ls, BorderLayout.CENTER);
        left.add(bottom, BorderLayout.SOUTH);
        left.setMinimumSize(new Dimension(200, 100));

        right.setBackground(Theme.BG);
        emptyCard.setOpaque(false);
        headHolder.setOpaque(false);
        runHolder.setOpaque(false);
        toolTabs.setFont(Ui.PLAIN);
        toolTabs.addTab("Run", runHolder);
        toolTabs.addTab("Guide", guide);
        toolTabs.addChangeListener(e -> { if (shown != null && toolTabs.getSelectedIndex() == 0) runSeen.add(shown.id()); });
        JPanel toolCard = new JPanel(new BorderLayout());
        toolCard.setOpaque(false);
        toolCard.add(headHolder, BorderLayout.NORTH);
        toolCard.add(toolTabs, BorderLayout.CENTER);
        right.add(toolCard, "tool");
        right.add(emptyCard, "empty");
        consoleHolder.setOpaque(false);
        flagRow.setOpaque(false);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setDividerLocation(280);
        split.setResizeWeight(0);
        split.setBorder(null);
        add(split, BorderLayout.CENTER);

        // The console of the tool on screen may have been taken by another panel showing the same tool.
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) { mountConsole(); SwingUtilities.invokeLater(ws::rescanIfChanged); }
        });
        ws.addListener(rescanListener);
        reload();
    }

    /** Choose a tool in the list, clearing a search that hides it. */
    void select(String toolId) {
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < model.size(); i++) if (model.get(i).id().equals(toolId)) { list.setSelectedIndex(i); list.ensureIndexIsVisible(i); return; }
            search.setText("");
        }
    }

    /** Stop following the workspace: the panel is leaving the window. */
    void dispose() {
        guide.dispose();
        ws.removeListener(rescanListener);
        if (session != null && sessionListener != null) session.removeListener(sessionListener);
    }

    // ---- the list ----

    private void reload() {
        List<String> p = ws.catalog().problems();
        problems.setText(p.isEmpty() ? "" : p.size() == 1 ? "1 entry could not be read" : p.size() + " entries could not be read");
        refill();
    }

    private void refill() {
        String keep = shown == null ? null : shown.id();
        String q = search.getText().strip().toLowerCase(Locale.ROOT);
        model.clear();
        List<ToolSpec> all = new java.util.ArrayList<>(filter == null ? ws.catalog().tools() : ws.catalog().in(filter));
        // By group, then name; scripts and solve scripts last.
        all.sort(java.util.Comparator.comparing((ToolSpec t) -> groupOrder(t.how().group())).thenComparing(t -> t.how().group())
                .thenComparing(t -> t.name().toLowerCase(Locale.ROOT)));
        for (ToolSpec t : all) {
            if (!q.isEmpty() && !(t.name() + " " + t.description() + " " + t.id()).toLowerCase(Locale.ROOT).contains(q)) continue;
            model.addElement(t);
        }
        int at = -1;
        for (int i = 0; i < model.size(); i++) if (model.get(i).id().equals(keep)) at = i;
        if (at >= 0) list.setSelectedIndex(at);
        else if (!model.isEmpty() && q.isEmpty()) list.setSelectedIndex(0);
        else show(null);
    }

    private void showProblems() {
        List<String> p = ws.catalog().problems();
        if (p.isEmpty()) return;
        JTextArea a = new JTextArea(String.join("\n\n", p), Math.min(16, p.size() * 2 + 1), 70);
        a.setEditable(false);
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        JOptionPane.showMessageDialog(this, new JScrollPane(a), "Catalogue entries that could not be read", JOptionPane.WARNING_MESSAGE);
    }

    /** A tool in the list: its name, and under it where it belongs and what runs it. */
    /** Where a group sorts: named groups first, then Other, Scripts and Solve scripts. */
    private static int groupOrder(String g) {
        return switch (g) { case "Other" -> 1; case "Scripts" -> 2; case "Solve scripts" -> 3; default -> 0; };
    }

    private final class Row implements ListCellRenderer<ToolSpec> {
        private final GroupedRows row = new GroupedRows();
        @Override public Component getListCellRendererComponent(JList<? extends ToolSpec> l, ToolSpec t, int i, boolean sel, boolean focus) {
            boolean first = i == 0 || !model.get(i - 1).how().group().equals(t.how().group());
            String sub = (filter == null ? t.home().title() + " · " : "") + runsWith(t)
                    + (t.present() ? "" : t.how().command() != null ? " · not installed" : " · not fetched");
            return row.fill(l, i, first ? t.how().group() : null, t.name(), sub, null, sel);
        }
    }

    private static String runsWith(ToolSpec t) {
        return switch (t.kind()) {
            case PYTHON -> t.env().equals(PyEnvs.NONE) ? "system python" : "env " + t.env();
            case SHELL -> "bash";
            case PROGRAM -> t.how().command() == null ? "program"
                    : t.how().command() + (t.env().equals(PyEnvs.NONE) ? "" : " · env " + t.env());
        };
    }

    // ---- the chosen tool ----

    private void show(ToolSpec t) {
        if (session != null && sessionListener != null) session.removeListener(sessionListener);
        shown = t;
        session = t == null ? null : ws.session(t);
        if (session != null && !session.recalled) recall(t);
        if (t == null) {
            emptyCard.removeAll();
            emptyCard.add(emptyState(), BorderLayout.CENTER);
            rightCards.show(right, "empty");
        } else {
            headHolder.removeAll();
            headHolder.add(header(t), BorderLayout.CENTER);
            runHolder.removeAll();
            runHolder.add(form(t), BorderLayout.NORTH);
            runHolder.add(consoleArea(), BorderLayout.CENTER);
            Path g = ToolCatalog.guideOf(t, ws.home());
            if (g != null && Files.isRegularFile(g)) guide.open(g, null);
            else guide.showText("# " + t.name() + "\n\nNo guide yet. Write one in `"
                    + (g == null ? "ctf/guide/tools/<tool>.md" : ws.home().root().relativize(g)) + "` and it shows here.", ws.home().guide());
            // A tool not yet run here opens on its guide; after that, on Run.
            boolean fresh = !runSeen.contains(t.id()) && session.console().text().isEmpty() && g != null && Files.isRegularFile(g);
            toolTabs.setSelectedIndex(fresh ? 1 : 0);
            rightCards.show(right, "tool");
            sessionListener = this::followSession;
            session.addListener(sessionListener);
            mountConsole();
            refreshFlags();
            followSession();
        }
        headHolder.revalidate();
        runHolder.revalidate();
        right.revalidate();
        right.repaint();
    }

    private JComponent emptyState() {
        String where = filter == null ? "the workspace" : filter.title();
        String text = !ws.home().exists()
                ? "The CTF workspace was not found at " + ws.home().root() + "."
                : "No tools in " + where + " yet. Add an entry to ctf/tools/catalog, drop a script in ctf/tools, or keep a solve.py in a challenge folder.";
        JPanel col = new JPanel();
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        col.setOpaque(false);
        JLabel title = Ui.heading("CTF tools");
        title.setAlignmentX(CENTER_ALIGNMENT);
        JTextArea body = Ui.note(text);
        body.setAlignmentX(CENTER_ALIGNMENT);
        col.add(title);
        col.add(Box.createVerticalStrut(10));
        col.add(body);
        if (!ws.home().exists()) {
            JButton choose = Ui.button("Choose workspace folder");
            choose.addActionListener(e -> chooseWorkspace());
            choose.setAlignmentX(CENTER_ALIGNMENT);
            col.add(Box.createVerticalStrut(14));
            col.add(choose);
        }
        JPanel wrap = new JPanel(new GridBagLayout());
        wrap.setOpaque(false);
        wrap.add(col);
        return wrap;
    }

    private void chooseWorkspace() {
        JFileChooser fc = new dinerisuite.ui.FileChooser(System.getProperty("user.home"));
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle("CTF workspace folder");
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) ws.moveTo(fc.getSelectedFile().toPath());
    }

    private JPanel header(ToolSpec t) {
        JLabel name = Ui.heading(t.name());
        StringBuilder meta = new StringBuilder();
        for (Category c : t.categories()) meta.append(meta.length() == 0 ? "" : ", ").append(c.title());
        meta.append("  ·  ").append(runsWith(t)).append("  ·  ").append(shownPath(t));
        JLabel sub = new JLabel(meta.toString());
        sub.setFont(Ui.PLAIN);
        sub.setForeground(Theme.MUTED);
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        p.setBorder(Ui.pad(12, 16, 8, 16));
        name.setAlignmentX(LEFT_ALIGNMENT);
        sub.setAlignmentX(LEFT_ALIGNMENT);
        p.add(name);
        p.add(Box.createVerticalStrut(4));
        p.add(sub);
        if (!t.description().isBlank()) {
            JTextArea d = Ui.note(t.description());
            d.setAlignmentX(LEFT_ALIGNMENT);
            p.add(Box.createVerticalStrut(6));
            p.add(d);
        }
        if (!t.present()) {
            JLabel warn = new JLabel(t.how().command() != null
                    ? "Not installed" + (t.how().hint().isBlank() ? "." : ": " + t.how().hint())
                    : t.sourceGit().isEmpty() ? "Its file is missing: " + t.entry()
                    : "Not fetched yet: " + ToolSpec.fetchHint(t));
            warn.setForeground(new Color(0xE0, 0x46, 0x5A));
            warn.setAlignmentX(LEFT_ALIGNMENT);
            p.add(Box.createVerticalStrut(6));
            p.add(warn);
        }
        return p;
    }

    private String shownPath(ToolSpec t) {
        // Inside the workspace, its path there; a system program, where it is.
        if (t.entry() == null) return t.how().command() == null ? "" : t.how().command();
        if (!t.entry().startsWith(ws.home().root())) return t.entry().toString();
        return ws.home().root().relativize(t.entry()).toString();
    }

    private JComponent form(ToolSpec t) {
        JPanel f = new JPanel(new GridBagLayout());
        f.setOpaque(false);
        f.setBorder(Ui.pad(4, 16, 8, 16));
        GridBagConstraints l = new GridBagConstraints(), c = new GridBagConstraints();
        l.gridx = 0; l.anchor = GridBagConstraints.NORTHWEST; l.insets = new Insets(5, 0, 5, 12);
        c.gridx = 1; c.weightx = 1; c.fill = GridBagConstraints.HORIZONTAL; c.insets = new Insets(2, 0, 2, 0);
        int row = 0;
        for (ToolSpec.Input in : t.inputs()) {
            l.gridy = c.gridy = row++;
            f.add(label(in.label() + (in.optional() || in.type() == ToolSpec.Input.Type.SWITCH ? "" : " *")), l);
            f.add(field(in), c);
        }
        l.gridy = c.gridy = row++;
        f.add(label("Run in"), l);
        f.add(workdirChooser(t), c);
        l.gridy = c.gridy = row++;
        f.add(label("More arguments"), l);
        JTextField extra = Ui.field(session.extra);
        extra.setFont(Ui.MONO);
        extra.setToolTipText(Ui.tip("Added after the form's arguments, split as a shell would split them"));
        extra.getDocument().addDocumentListener(onChange(() -> session.extra = extra.getText()));
        extra.addActionListener(e -> run(t));
        f.add(extra, c);

        runButton = Ui.primaryButton("Run", "Start it with these values");
        runButton.addActionListener(e -> run(t));
        stopButton = Ui.button("Stop", "End it and everything it started");
        stopButton.addActionListener(e -> session.stop());
        JButton clear = Ui.button("Clear", "Empty the console");
        clear.addActionListener(e -> { session.console().clearAll(); refreshFlags(); });
        JButton copy = Ui.button("Copy output", "Copy everything in the console");
        copy.addActionListener(e -> Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(session.console().text()), null));
        JButton open = Ui.button("Open folder", "Show the tool's folder in the file manager");
        open.addActionListener(e -> openFolder(t.folder()));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.setOpaque(false);
        JButton presets = Ui.button("Presets \u25be", "Fill the form from a preset, or save it as one");
        presets.addActionListener(e -> presetMenu(t).show(presets, 0, presets.getHeight()));
        for (JButton b : new JButton[] { runButton, stopButton, presets, clear, copy, open }) buttons.add(b);
        l.gridy = c.gridy = row;
        c.insets = new Insets(10, -8, 0, 0);
        f.add(buttons, c);
        return f;
    }

    private static JLabel label(String text) {
        JLabel l = new JLabel(text);
        l.setFont(Ui.PLAIN);
        l.setForeground(Theme.TEXT);
        return l;
    }

    /** The field for one input, holding what was typed into it before. */
    private JComponent field(ToolSpec.Input in) {
        String now = session.values.getOrDefault(in.name(), in.defaultValue() == null ? "" : in.defaultValue());
        session.values.put(in.name(), now);
        switch (in.type()) {
            case SWITCH -> {
                JCheckBox box = new JCheckBox(in.flag());
                box.setFont(Ui.MONO);
                box.setOpaque(false);
                box.setSelected("true".equalsIgnoreCase(now));
                session.values.put(in.name(), String.valueOf(box.isSelected()));
                box.addActionListener(e -> session.values.put(in.name(), String.valueOf(box.isSelected())));
                return box;
            }
            case CHOICE -> {
                JComboBox<String> box = Ui.combo(in.choices().toArray(String[]::new));
                if (in.optional()) box.insertItemAt("", 0);
                box.setSelectedItem(now.isEmpty() && !in.optional() ? in.choices().get(0) : now);
                session.values.put(in.name(), String.valueOf(box.getSelectedItem()));
                box.addActionListener(e -> session.values.put(in.name(), String.valueOf(box.getSelectedItem())));
                return box;
            }
            case FILES -> {
                JTextArea area = new JTextArea(now, 3, 30);
                area.setFont(Ui.MONO);
                area.setToolTipText(Ui.tip("One file per line"));
                area.getDocument().addDocumentListener(onChange(() -> session.values.put(in.name(), area.getText())));
                JButton add = Ui.button("Add\u2026", "Choose files to add");
                add.addActionListener(e -> {
                    JFileChooser fc = chooser(false);
                    fc.setMultiSelectionEnabled(true);
                    if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
                    StringBuilder b = new StringBuilder(area.getText().strip());
                    for (java.io.File file : fc.getSelectedFiles()) b.append(b.length() == 0 ? "" : "\n").append(file.getPath());
                    area.setText(b.toString());
                });
                return withButton(new JScrollPane(area), add);
            }
            case FILE, FOLDER -> {
                JTextField tf = Ui.field(now);
                tf.setFont(Ui.MONO);
                tf.getDocument().addDocumentListener(onChange(() -> session.values.put(in.name(), tf.getText())));
                JButton pick = Ui.button("Choose\u2026");
                pick.addActionListener(e -> {
                    JFileChooser fc = chooser(in.type() == ToolSpec.Input.Type.FOLDER);
                    if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) tf.setText(fc.getSelectedFile().getPath());
                });
                return withButton(tf, pick);
            }
            default -> {
                JTextField tf = Ui.field(now);
                if (in.type() == ToolSpec.Input.Type.NUMBER) tf.setFont(Ui.MONO);
                tf.getDocument().addDocumentListener(onChange(() -> session.values.put(in.name(), tf.getText())));
                tf.addActionListener(e -> run(shown));
                return tf;
            }
        }
    }

    private static JComponent withButton(JComponent field, JButton b) {
        JPanel p = new JPanel(new BorderLayout(6, 0));
        p.setOpaque(false);
        p.add(field, BorderLayout.CENTER);
        JPanel east = new JPanel(new BorderLayout());
        east.setOpaque(false);
        east.add(b, BorderLayout.NORTH);
        p.add(east, BorderLayout.EAST);
        return p;
    }

    /** A file chooser opening where the run's files are likely to be: the challenge's files/, else its folder. */
    private JFileChooser chooser(boolean folders) {
        Path start = session.workdir != null ? session.workdir : shown != null && shown.challenge() != null ? shown.challenge() : ws.home().challenges();
        if (Files.isDirectory(start.resolve("files"))) start = start.resolve("files");
        JFileChooser fc = new dinerisuite.ui.FileChooser(start.toFile());
        if (folders) fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        return fc;
    }

    /** One choice of where to run: the workspace, a challenge, or a folder picked by hand. */
    private record Place(String label, Path path) {
        @Override public String toString() { return label; }
    }

    private JComponent workdirChooser(ToolSpec t) {
        if (t.inTool()) {
            JLabel l = label(t.origin() == ToolSpec.Origin.SOLVER ? "its challenge's folder" : "its own folder");
            l.setForeground(Theme.MUTED);
            l.setToolTipText(t.folder().toString());
            return l;
        }
        DefaultComboBoxModel<Place> places = new DefaultComboBoxModel<>();
        places.addElement(new Place("No challenge (ctf/output/)", null));
        for (Path ch : challenges()) places.addElement(new Place("challenges/" + ws.home().challenges().relativize(ch), ch));
        Place other = new Place("Other folder\u2026", Path.of(""));
        places.addElement(other);
        JComboBox<Place> box = new JComboBox<>(places);
        box.setFont(Ui.PLAIN);
        Place keep = places.getElementAt(0);
        if (session.workdir != null) {
            keep = null;
            for (int i = 0; i < places.getSize(); i++) if (session.workdir.equals(places.getElementAt(i).path())) keep = places.getElementAt(i);
            if (keep == null) { keep = new Place(session.workdir.toString(), session.workdir); places.insertElementAt(keep, places.getSize() - 1); }
        }
        box.setSelectedItem(keep);
        box.addActionListener(e -> {
            Place p = (Place) box.getSelectedItem();
            if (p == other) {
                JFileChooser fc = chooser(true);
                if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                    Place picked = new Place(fc.getSelectedFile().getPath(), fc.getSelectedFile().toPath());
                    places.insertElementAt(picked, places.getSize() - 1);
                    box.setSelectedItem(picked);
                } else {
                    box.setSelectedIndex(0);
                }
                return;
            }
            session.workdir = p == null ? null : p.path();
            // Another challenge: the values used there before, if any, come back.
            Map<String, String> there = ws.memory().recall(t.id(), place(t));
            if (!there.isEmpty() && !there.equals(currentValues())) { apply(there); show(t); }
        });
        return box;
    }

    /** The challenge folders, newest first: the one being worked on is usually at the top. */
    private List<Path> challenges() {
        List<Path> out = new ArrayList<>();
        Path root = ws.home().challenges();
        if (!Files.isDirectory(root)) return out;
        try (Stream<Path> cats = Files.list(root)) {
            for (Path cat : cats.filter(Files::isDirectory).toList()) {
                if (filter != null && filter != Category.named(cat.getFileName().toString())) continue;
                try (Stream<Path> ch = Files.list(cat)) { out.addAll(ch.filter(Files::isDirectory).toList()); }
            }
        } catch (java.io.IOException ignored) { }
        out.sort((a, b) -> Long.compare(modified(b), modified(a)));
        return out;
    }

    private static long modified(Path p) {
        try { return Files.getLastModifiedTime(p).toMillis(); } catch (java.io.IOException e) { return 0; }
    }

    private JComponent consoleArea() {
        inputLine = Ui.field("");
        inputLine.setFont(Ui.MONO);
        inputLine.putClientProperty("JTextField.placeholderText", "Type to the tool while it runs, then Enter");
        inputLine.addActionListener(e -> sendLine());
        sendButton = Ui.button("Send", "Send the line to the tool");
        sendButton.addActionListener(e -> sendLine());
        eofButton = Ui.button("End input", "Close the tool's input, as Ctrl+D does in a terminal");
        eofButton.addActionListener(e -> session.endInput());
        JPanel send = new JPanel(new BorderLayout(6, 0));
        send.setOpaque(false);
        send.add(inputLine, BorderLayout.CENTER);
        JPanel sb = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        sb.setOpaque(false);
        sb.add(sendButton);
        sb.add(eofButton);
        send.add(sb, BorderLayout.EAST);

        JPanel south = new JPanel(new BorderLayout());
        south.setOpaque(false);
        south.setBorder(Ui.pad(6, 16, 10, 16));
        south.add(send, BorderLayout.NORTH);
        south.add(flagRow, BorderLayout.SOUTH);

        JPanel box = new JPanel(new BorderLayout());
        box.setOpaque(false);
        consoleHolder.setBorder(BorderFactory.createCompoundBorder(Ui.pad(0, 16, 0, 16), BorderFactory.createLineBorder(Theme.BORDER)));
        box.add(consoleHolder, BorderLayout.CENTER);
        box.add(south, BorderLayout.SOUTH);
        return box;
    }

    private void sendLine() {
        if (session == null) return;
        session.send(inputLine.getText());
        inputLine.setText("");
    }

    private void mountConsole() {
        if (session == null) return;
        consoleHolder.removeAll();
        consoleHolder.add(session.view(), BorderLayout.CENTER);
        session.console().onFlag(f -> refreshFlags());
        consoleHolder.revalidate();
        consoleHolder.repaint();
    }

    private void refreshFlags() {
        flagRow.removeAll();
        if (session != null && !session.console().flags().isEmpty()) {
            JLabel head = label("Flags:");
            head.setFont(Ui.BOLD);
            flagRow.add(head);
            for (String f : session.console().flags()) {
                JButton b = new JButton(f);
                b.setFont(Ui.MONO);
                b.setForeground(Theme.ACCENT);
                b.setToolTipText(Ui.tip("Copy " + f));
                b.addActionListener(e -> Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(f), null));
                flagRow.add(b);
            }
        }
        flagRow.revalidate();
        flagRow.repaint();
    }

    /** Buttons and the input line follow whether the tool is running. */
    private void followSession() {
        if (session == null || runButton == null) return;
        boolean running = session.running();
        runButton.setEnabled(!running);
        stopButton.setEnabled(running);
        inputLine.setEnabled(running);
        sendButton.setEnabled(running);
        eofButton.setEnabled(running);
        if (running && shown != null && shown.interactive()) inputLine.requestFocusInWindow();
    }

    private void openFolder(Path p) {
        try { Desktop.getDesktop().open(p.toFile()); }
        catch (Exception e) {
            try { new ProcessBuilder("xdg-open", p.toString()).start(); }
            catch (java.io.IOException x) { JOptionPane.showMessageDialog(this, "Could not open " + p + ": " + x.getMessage()); }
        }
    }

    // ---- remembered values and presets ----

    /** Where a run of this tool is remembered under: its challenge, or anywhere. */
    private String place(ToolSpec t) {
        Path where = t.origin() == ToolSpec.Origin.SOLVER ? t.challenge() : t.inTool() ? null : session.workdir;
        if (where == null) return FormMemory.ANYWHERE;
        try { return ws.home().root().relativize(where).toString(); } catch (IllegalArgumentException e) { return where.toString(); }
    }

    /** The form as it stands, with the More arguments line and the folder it runs in. */
    private Map<String, String> currentValues() {
        Map<String, String> v = new java.util.LinkedHashMap<>(session.values);
        v.put(FormMemory.EXTRA, session.extra);
        if (session.workdir != null) v.put("__workdir", session.workdir.toString());
        return v;
    }

    /** Fill the session from remembered or preset values. */
    private void apply(Map<String, String> v) {
        for (Map.Entry<String, String> e : v.entrySet()) {
            switch (e.getKey()) {
                case FormMemory.EXTRA -> session.extra = e.getValue();
                case "__workdir" -> { Path p = Path.of(e.getValue()); if (Files.isDirectory(p)) session.workdir = p; }
                default -> session.values.put(e.getKey(), e.getValue());
            }
        }
    }

    /** The first time a tool is shown in this run of the suite: its last values come back, and the challenge it ran in. */
    private void recall(ToolSpec t) {
        session.recalled = true;
        Map<String, String> anywhere = ws.memory().recall(t.id(), FormMemory.ANYWHERE);
        apply(anywhere);
        Map<String, String> here = ws.memory().recall(t.id(), place(t));
        if (!here.equals(anywhere)) apply(here);
    }

    /** Remember the form, then run. */
    private void run(ToolSpec t) {
        if (t == null) return;
        Map<String, String> v = currentValues();
        ws.memory().remember(t.id(), place(t), v);
        toolTabs.setSelectedIndex(0);
        session.start(t, this);
    }

    private JPopupMenu presetMenu(ToolSpec t) {
        JPopupMenu m = new JPopupMenu();
        java.util.function.BiConsumer<String, Map<String, String>> item = (name, values) -> {
            JMenuItem i = new JMenuItem(name);
            i.setFont(Ui.PLAIN);
            i.addActionListener(e -> { apply(values); show(t); });
            m.add(i);
        };
        if (!t.how().presets().isEmpty()) {
            m.add(menuHead("From the tool's entry"));
            t.how().presets().forEach(item);
        }
        List<String> mine = ws.memory().presets(t.id());
        if (!mine.isEmpty()) {
            if (m.getComponentCount() > 0) m.addSeparator();
            m.add(menuHead("Yours"));
            for (String n : mine) item.accept(n, ws.memory().preset(t.id(), n));
        }
        if (m.getComponentCount() > 0) m.addSeparator();
        JMenuItem save = new JMenuItem("Save the form as a preset\u2026");
        save.setFont(Ui.PLAIN);
        save.addActionListener(e -> {
            String n = JOptionPane.showInputDialog(this, "Preset name:");
            if (n == null || n.isBlank()) return;
            Map<String, String> v = currentValues();
            v.remove("__workdir");
            ws.memory().savePreset(t.id(), n.strip(), v);
        });
        m.add(save);
        if (!mine.isEmpty()) {
            JMenu del = new JMenu("Delete a preset");
            del.setFont(Ui.PLAIN);
            for (String n : mine) {
                JMenuItem d = new JMenuItem(n);
                d.setFont(Ui.PLAIN);
                d.addActionListener(e -> ws.memory().deletePreset(t.id(), n));
                del.add(d);
            }
            m.add(del);
        }
        return m;
    }

    private static JMenuItem menuHead(String text) {
        JMenuItem h = new JMenuItem(text);
        h.setEnabled(false);
        h.setFont(Ui.BOLD);
        return h;
    }

    // ---- small helpers ----

    static DocumentListener onChange(Runnable r) {
        return new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { r.run(); }
            @Override public void removeUpdate(DocumentEvent e) { r.run(); }
            @Override public void changedUpdate(DocumentEvent e) { r.run(); }
        };
    }

    private static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    private static String hex(Color c) { return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue()); }
}

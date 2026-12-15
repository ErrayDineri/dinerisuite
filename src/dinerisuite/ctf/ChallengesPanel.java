package dinerisuite.ctf;

import dinerisuite.core.Category;
import dinerisuite.ui.Theme;
import dinerisuite.ui.Ui;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import java.util.stream.Stream;

/**
 * The workspace's challenges, or one category's: a list, newest worked-on
 * first, with each one's state; for the chosen one, its write-up rendered,
 * its files, and what triage and its solve scripts printed. New challenges
 * are made here too, through the workspace's own {@code new.sh}.
 */
final class ChallengesPanel extends JPanel {

    private final CtfWorkspace ws;
    private final Category filter;
    private final DefaultListModel<Challenges.Challenge> model = new DefaultListModel<>();
    private final JList<Challenges.Challenge> list = new JList<>(model);
    private final JTextField search = Ui.field("", 14);
    /** The right side: the chosen challenge, or a note when there is none. Built once: only the header changes. */
    private final CardLayout rightCards = new CardLayout();
    private final JPanel right = new JPanel(rightCards);
    private final JPanel headerHolder = new JPanel(new BorderLayout());
    private final JTextArea emptyNote = Ui.note("");
    private final GuideView writeup = new GuideView(true);
    private final FileTable files = new FileTable();
    private final JTable fileTable = new JTable(files);
    private final JTabbedPane tabs = new JTabbedPane();
    private final JPanel logHolder = new JPanel(new BorderLayout());
    private Challenges.Challenge shown;
    private String selectAfterReload;

    ChallengesPanel(CtfWorkspace ws, Category filter) {
        super(new BorderLayout());
        this.ws = ws;
        this.filter = filter;
        setBackground(Theme.BG);

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new Row());
        list.addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) show(list.getSelectedValue()); });
        search.putClientProperty("JTextField.placeholderText", "Search: name, event, tags, flag");
        search.getDocument().addDocumentListener(ToolboxPanel.onChange(this::refill));
        JButton add = Ui.primaryButton("New\u2026", "Make a challenge folder from the templates and move its files in");
        add.addActionListener(e -> newChallenge());

        JPanel top = new JPanel(new BorderLayout(6, 0));
        top.setOpaque(false);
        top.setBorder(Ui.pad(8, 8, 6, 8));
        top.add(search, BorderLayout.CENTER);
        top.add(add, BorderLayout.EAST);
        JPanel left = new JPanel(new BorderLayout());
        left.setBackground(Theme.BG);
        left.add(top, BorderLayout.NORTH);
        JScrollPane ls = new JScrollPane(list);
        GroupedRows.reflowOnResize(list, ls);
        ls.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));
        ls.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        left.add(ls, BorderLayout.CENTER);
        left.setMinimumSize(new Dimension(200, 100));

        fileTable.setFont(Ui.PLAIN);
        fileTable.setRowHeight(Ui.em(24));
        fileTable.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                int r = fileTable.getSelectedRow();
                if (e.getClickCount() == 2 && r >= 0) revealInFolder(files.rows.get(r));
            }
        });
        tabs.setFont(Ui.PLAIN);
        tabs.addTab("Write-up", writeup);
        tabs.addTab("Files", Ui.scroll(fileTable));
        logHolder.setOpaque(false);
        tabs.addTab("Console", logHolder);
        right.setBackground(Theme.BG);
        headerHolder.setOpaque(false);
        JPanel challengeCard = new JPanel(new BorderLayout());
        challengeCard.setOpaque(false);
        challengeCard.add(headerHolder, BorderLayout.NORTH);
        challengeCard.add(tabs, BorderLayout.CENTER);
        JPanel emptyCard = new JPanel(new GridBagLayout());
        emptyCard.setOpaque(false);
        emptyCard.add(emptyNote);
        right.add(challengeCard, "challenge");
        right.add(emptyCard, "empty");

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setDividerLocation(300);
        split.setBorder(null);
        add(split, BorderLayout.CENTER);

        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) SwingUtilities.invokeLater(ws::rescanIfChanged);
        });
        ws.addListener(this::refill);
        refill();
    }

    // ---- the list ----

    private void refill() {
        String keep = selectAfterReload != null ? selectAfterReload : shown == null ? null : shown.dir().toString();
        selectAfterReload = null;
        String q = search.getText().strip().toLowerCase(Locale.ROOT);
        model.clear();
        for (Challenges.Challenge c : ws.challenges()) {
            if (filter != null && c.category() != filter) continue;
            String hay = (c.name() + " " + c.event() + " " + c.tags() + " " + c.flag() + " " + c.category().title()).toLowerCase(Locale.ROOT);
            if (!q.isEmpty() && !hay.contains(q)) continue;
            model.addElement(c);
        }
        int at = -1;
        for (int i = 0; i < model.size(); i++) if (model.get(i).dir().toString().equals(keep)) at = i;
        if (at >= 0) list.setSelectedIndex(at);
        else if (!model.isEmpty()) list.setSelectedIndex(0);
        else show(null);
    }

    private final class Row implements ListCellRenderer<Challenges.Challenge> {
        private final GroupedRows row = new GroupedRows();
        @Override public Component getListCellRendererComponent(JList<? extends Challenges.Challenge> l, Challenges.Challenge c, int i, boolean sel, boolean focus) {
            String state = switch (c.status()) {
                case SOLVED -> "<span style='color:" + hex(Theme.OK) + "'>\u2714 solved</span>";
                case UNSOLVED -> "<span style='color:" + hex(Theme.ACCENT) + "'>\u25cb unsolved</span>";
                case UNKNOWN -> "<span style='color:" + hex(Theme.MUTED) + "'>no write-up state</span>";
            };
            String where = (filter == null ? c.category().title() + " \u00b7 " : "") + (c.event().isEmpty() ? "" : esc(c.event()) + " \u00b7 ");
            String line = "<br><span style='color:" + hex(sel ? l.getSelectionForeground() : Theme.MUTED) + "'>" + where + "</span>" + state;
            return row.fill(l, i, null, c.name(), null, line, sel);
        }
    }

    // ---- the chosen challenge ----

    private void show(Challenges.Challenge c) {
        boolean same = c != null && shown != null && c.dir().equals(shown.dir());
        shown = c;
        // The write-up's WebView stays where it is: taking it out of the window and back would rebuild it on every click.
        if (c == null) {
            emptyNote.setText(filter == null ? "No challenges yet. New\u2026 makes one from the templates." : "No " + filter.title() + " challenges yet.");
            rightCards.show(right, "empty");
        } else {
            headerHolder.removeAll();
            headerHolder.add(header(c), BorderLayout.CENTER);
            headerHolder.revalidate();
            rightCards.show(right, "challenge");
            files.load(c);
            if (c.writeup() != null) writeup.open(c.writeup(), null);
            else writeup.showText("# " + c.name() + "\n\nNo write-up yet. **New write-up** above makes one from the template.", c.dir());
            if (!same) tabs.setSelectedIndex(0);
            ToolSession log = ws.session("challenge:" + c.dir());
            logHolder.removeAll();
            logHolder.add(log.view(), BorderLayout.CENTER);
        }
        right.revalidate();
        right.repaint();
    }

    private JComponent header(Challenges.Challenge c) {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        p.setBorder(Ui.pad(12, 16, 8, 16));
        JLabel name = Ui.heading(c.name());
        String meta = c.category().title() + (c.event().isEmpty() ? "" : "  ·  " + c.event()) + "  ·  "
                + ws.home().root().relativize(c.dir()) + "  ·  " + c.fileCount() + (c.fileCount() == 1 ? " file" : " files");
        JLabel sub = new JLabel(meta);
        sub.setFont(Ui.PLAIN);
        sub.setForeground(Theme.MUTED);
        for (JComponent j : new JComponent[] { name, sub }) j.setAlignmentX(LEFT_ALIGNMENT);
        p.add(name);
        p.add(Box.createVerticalStrut(4));
        p.add(sub);
        // Always a tags line, so the header keeps one height and the write-up below doesn't resize from one challenge to the next.
        JLabel tags = new JLabel(c.tags().isEmpty() ? "No tags" : "Tags: " + c.tags());
        tags.setFont(Ui.PLAIN);
        if (c.tags().isEmpty()) tags.setForeground(Theme.MUTED);
        tags.setAlignmentX(LEFT_ALIGNMENT);
        p.add(Box.createVerticalStrut(4));
        p.add(tags);
        JPanel state = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        state.setOpaque(false);
        state.setAlignmentX(LEFT_ALIGNMENT);
        if (c.status() == Challenges.Status.SOLVED) {
            JLabel l = new JLabel("✔ Solved:");
            l.setForeground(Theme.OK);
            l.setFont(Ui.BOLD);
            JButton flag = new JButton(c.flag());
            flag.setFont(Ui.MONO);
            flag.setForeground(Theme.ACCENT);
            flag.setToolTipText(Ui.tip("Copy the flag"));
            flag.addActionListener(e -> Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(c.flag()), null));
            state.add(l);
            state.add(flag);
        } else {
            JLabel l = new JLabel(c.status() == Challenges.Status.UNSOLVED ? "○ Unsolved" : "No flag in its write-up yet");
            l.setForeground(c.status() == Challenges.Status.UNSOLVED ? Theme.ACCENT : Theme.MUTED);
            l.setFont(Ui.BOLD);
            state.add(l);
        }
        p.add(Box.createVerticalStrut(8));
        p.add(state);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(LEFT_ALIGNMENT);
        JButton triage = Ui.button("Triage files", "Run triage.sh over everything in files/: type, hashes, flag-looking strings, metadata, embedded files");
        triage.addActionListener(e -> triage(c));
        triage.setEnabled(c.fileCount() > 0 && Files.isRegularFile(script("triage.sh")));
        buttons.add(triage);
        for (Path s : c.solvers()) {
            JButton run = Ui.button("Run " + s.getFileName(), "Open " + s.getFileName() + " in the toolbox, ready to run in the challenge's folder");
            run.addActionListener(e -> ws.reveal(ws.home().root().relativize(s).toString(), c.category()));
            buttons.add(run);
        }
        if (c.solvers().isEmpty()) {
            JButton make = Ui.button("New solve.py", "Copy the solve.py template into the challenge");
            make.addActionListener(e -> newSolver(c));
            buttons.add(make);
        }
        JButton edit = Ui.button(c.writeup() == null ? "New write-up" : "Edit write-up", "Open the write-up in your editor");
        edit.addActionListener(e -> editWriteup(c));
        JButton open = Ui.button("Open folder", "Show the challenge's folder");
        open.addActionListener(e -> revealInFolder(c.dir()));
        buttons.add(edit);
        buttons.add(open);
        p.add(Box.createVerticalStrut(10));
        p.add(buttons);
        return p;
    }

    /** The triage to run from the button: ctfkit's modular one, else the shell script. */
    /** One of the workspace's own scripts in ctf/tools/, which these buttons run directly. */
    private Path script(String name) { return ws.home().tools().resolve(name); }

    /** A launch of one of those scripts with bash, telling it where the workspace is and the flag format. */
    private ToolCommand.Launch scriptLaunch(String name, List<String> args, Path dir) {
        List<String> cmd = new ArrayList<>(List.of("bash", script(name).toString()));
        cmd.addAll(args);
        Map<String, String> env = new java.util.HashMap<>();
        env.put("CTF_HOME", ws.home().root().toString());
        String flag = ws.settings().get(CtfWorkspace.FLAG_SETTING, "");
        if (!flag.isBlank()) env.put("FLAG_RE", flag);      // triage.sh's flag format
        return new ToolCommand.Launch(cmd, dir, env);
    }

    private void triage(Challenges.Challenge c) {
        if (!Files.isRegularFile(script("triage.sh"))) return;
        List<String> paths = new ArrayList<>();
        try (Stream<Path> s = Files.walk(c.files())) { s.filter(Files::isRegularFile).sorted().forEach(p -> paths.add(p.toString())); }
        catch (java.io.IOException e) { return; }
        ToolSession log = ws.session("challenge:" + c.dir());
        tabs.setSelectedIndex(2);
        log.launch(scriptLaunch("triage.sh", paths, c.dir()), null, null);
    }

    private void newSolver(Challenges.Challenge c) {
        Path template = ws.home().tools().resolve("templates").resolve("solve.py");
        Path to = c.dir().resolve("solve.py");
        try {
            Files.copy(template, to);
            ws.rescan();
        } catch (java.io.IOException e) {
            JOptionPane.showMessageDialog(this, "Could not make solve.py: " + e.getMessage());
        }
    }

    private void editWriteup(Challenges.Challenge c) {
        Path doc = c.writeup();
        if (doc == null) {
            doc = c.dir().resolve("WRITEUP.md");
            Path template = ws.home().tools().resolve("templates").resolve("WRITEUP.md");
            try {
                String t = Files.readString(template)
                        .replace("{{NAME}}", c.name()).replace("{{CATEGORY}}", c.category().name().toLowerCase(Locale.ROOT))
                        .replace("{{DATE}}", java.time.LocalDate.now().toString());
                Files.writeString(doc, t);
            } catch (java.io.IOException e) { JOptionPane.showMessageDialog(this, "Could not make the write-up: " + e.getMessage()); return; }
            ws.rescan();
        }
        try { Desktop.getDesktop().open(doc.toFile()); }
        catch (Exception e) {
            try { new ProcessBuilder("xdg-open", doc.toString()).start(); } catch (java.io.IOException ignored) { }
        }
    }

    private void revealInFolder(Path p) {
        Path target = Files.isDirectory(p) ? p : p.getParent();
        try { Desktop.getDesktop().open(target.toFile()); }
        catch (Exception e) {
            try { new ProcessBuilder("xdg-open", target.toString()).start(); } catch (java.io.IOException ignored) { }
        }
    }

    // ---- a new challenge ----

    private void newChallenge() {
        if (!Files.isRegularFile(script("new.sh"))) { JOptionPane.showMessageDialog(this, "The workspace has no tools/new.sh to make a challenge with."); return; }
        List<String> cats = new ArrayList<>();
        for (Category c : Category.values()) if (c != Category.UTILITIES) cats.add(c.name().toLowerCase(Locale.ROOT));
        JComboBox<String> cat = Ui.combo(cats.toArray(String[]::new));
        cat.setSelectedItem((filter != null ? filter : Category.CRYPTO).name().toLowerCase(Locale.ROOT));
        JTextField name = Ui.field("", 24);
        name.putClientProperty("JTextField.placeholderText", "event-name, e.g. myctf-babyrsa");
        DefaultListModel<String> chosen = new DefaultListModel<>();
        JList<String> fileList = new JList<>(chosen);
        fileList.setVisibleRowCount(5);
        fileList.setFont(Ui.MONO);
        JButton addFiles = Ui.button("Add files\u2026", "The challenge's downloaded files: they are moved into its files/ folder");
        addFiles.addActionListener(e -> {
            JFileChooser fc = new dinerisuite.ui.FileChooser(Path.of(System.getProperty("user.home"), "Downloads").toFile());
            fc.setMultiSelectionEnabled(true);
            if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) for (java.io.File f : fc.getSelectedFiles()) chosen.addElement(f.getPath());
        });
        JPanel filesBox = new JPanel(new BorderLayout(0, 4));
        filesBox.setOpaque(false);
        filesBox.add(new JScrollPane(fileList), BorderLayout.CENTER);
        filesBox.add(addFiles, BorderLayout.SOUTH);
        JPanel form = Ui.form("Category:", cat, "Event and name:", name, "Files (moved in):", filesBox);
        if (JOptionPane.showConfirmDialog(this, form, "New challenge", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        String n = name.getText().strip();
        if (!n.matches("[A-Za-z0-9][A-Za-z0-9._-]*")) {
            JOptionPane.showMessageDialog(this, "A challenge's name is letters, digits, dots, dashes and underscores, like event-name.");
            return;
        }
        String c = (String) cat.getSelectedItem();
        ToolSession log = ws.session("challenges:new");
        List<String> args = new ArrayList<>(List.of(c, n));
        args.addAll(Collections.list(chosen.elements()));
        Path made = ws.home().challenges().resolve(c).resolve(n);
        log.launch(scriptLaunch("new.sh", args, ws.home().root()), null, code -> {
            if (code == 0) { selectAfterReload = made.toString(); ws.rescan(); }
            else showLog(log);
        });
    }

    private void showLog(ToolSession log) {
        JTextArea a = new JTextArea(log.console().text(), 14, 80);
        a.setEditable(false);
        a.setFont(Ui.MONO);
        JOptionPane.showMessageDialog(this, new JScrollPane(a), "New challenge failed", JOptionPane.WARNING_MESSAGE);
    }

    // ---- files ----

    /** The challenge's files and what came out of them, with sizes. */
    private static final class FileTable extends AbstractTableModel {
        final List<Path> rows = new ArrayList<>();
        private Path root;
        void load(Challenges.Challenge c) {
            rows.clear();
            root = c.dir();
            for (Path d : List.of(c.files(), c.output())) {
                try (Stream<Path> s = Files.walk(d)) { s.filter(Files::isRegularFile).sorted().forEach(rows::add); }
                catch (java.io.IOException | java.io.UncheckedIOException ignored) { }
            }
            fireTableDataChanged();
        }
        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return 2; }
        @Override public String getColumnName(int c) { return c == 0 ? "File" : "Size"; }
        @Override public Object getValueAt(int r, int c) {
            Path p = rows.get(r);
            if (c == 0) return root.relativize(p).toString();
            try { long b = Files.size(p); return b < 1024 ? b + " B" : b < 1 << 20 ? b / 1024 + " KB" : String.format(Locale.ROOT, "%.1f MB", b / 1048576.0); }
            catch (java.io.IOException e) { return ""; }
        }
    }

    void dispose() { writeup.dispose(); }

    private static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;"); }
    private static String hex(Color c) { return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue()); }
}

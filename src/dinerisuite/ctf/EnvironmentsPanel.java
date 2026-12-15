package dinerisuite.ctf;

import dinerisuite.ui.Theme;
import dinerisuite.ui.Ui;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The workspace's Python environments and its settings: where the workspace
 * is, the flag format runs mark, and for each environment its Python, its
 * packages and whether it is built. Builds, changes and makes environments
 * through uv, and checks a tool's requirements against the main one before
 * they go in it, offering an environment of its own when they clash.
 */
final class EnvironmentsPanel extends JPanel {

    private final CtfWorkspace ws;
    private final ToolSession log;
    private List<PyEnvs.Env> envs = new ArrayList<>();
    private final EnvTable model = new EnvTable();
    private final JTable table = new JTable(model);
    private final JLabel home = new JLabel();
    private final JLabel uvState = new JLabel();
    private final List<JButton> needsEnv = new ArrayList<>();
    private final List<JButton> all = new ArrayList<>();
    /** Each built environment's size on disk, as worked out in the background. */
    private final java.util.Map<String, String> sizes = new java.util.concurrent.ConcurrentHashMap<>();

    EnvironmentsPanel(CtfWorkspace ws) {
        super(new BorderLayout());
        this.ws = ws;
        this.log = ws.session("environments");
        setBackground(Theme.BG);

        add(settings(), BorderLayout.NORTH);

        table.setFont(Ui.PLAIN);
        table.setRowHeight(Ui.em(26));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getSelectionModel().addListSelectionListener(e -> followState());
        int[] widths = { 100, 60, 80, 70, 110, 420 };
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);

        JButton sync = button("Sync", "Build or update the environment from its recipe (uv sync)", true, this::sync);
        JButton add = button("Add packages\u2026", "Install packages into it and record them in its recipe (uv add)", true, this::addPackages);
        JButton remove = button("Remove packages\u2026", "Take packages out of it and its recipe (uv remove)", true, this::removePackages);
        JButton check = button("Check requirements\u2026", "See whether a tool's requirements.txt fits in the main environment, and make it one of its own when it does not", false, this::checkRequirements);
        JButton create = button("New environment\u2026", "Make an environment with its own Python version and packages, or one that extends another", false, () -> newEnvironment("", "3.12", List.of(), ""));
        JButton free = button("Free space", "Move the built environment (.venv) to the trash; its recipe stays, and it is built again when a tool needs it", true, this::freeSpace);
        JButton open = button("Open folder", "Show the environment's folder", true, () -> {
            PyEnvs.Env e = selected();
            if (e != null) try { Desktop.getDesktop().open(e.dir().toFile()); } catch (Exception ignored) { }
        });
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.setOpaque(false);
        for (JButton b : new JButton[] { sync, add, remove, check, create, free, open }) buttons.add(b);

        JPanel middle = new JPanel(new BorderLayout(0, 8));
        middle.setOpaque(false);
        middle.setBorder(Ui.pad(0, 16, 8, 16));
        JScrollPane ts = Ui.scroll(table);
        ts.setPreferredSize(new Dimension(600, Ui.em(26) * 6 + 30));
        middle.add(ts, BorderLayout.CENTER);
        middle.add(buttons, BorderLayout.SOUTH);

        JPanel console = new JPanel(new BorderLayout());
        console.setOpaque(false);
        console.setBorder(BorderFactory.createCompoundBorder(Ui.pad(0, 16, 12, 16), BorderFactory.createLineBorder(Theme.BORDER)));
        console.add(log.view(), BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, middle, console);
        split.setBorder(null);
        split.setResizeWeight(0.35);
        add(split, BorderLayout.CENTER);

        log.addListener(this::followState);
        ws.addListener(this::reload);
        reload();
    }

    private JButton button(String text, String tip, boolean forOne, Runnable action) {
        JButton b = Ui.button(text, tip);
        b.addActionListener(e -> action.run());
        (forOne ? needsEnv : all).add(b);
        if (forOne) all.add(b);
        return b;
    }

    // ---- workspace settings ----

    private JComponent settings() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);
        p.setBorder(Ui.pad(14, 16, 12, 16));
        GridBagConstraints l = new GridBagConstraints(), c = new GridBagConstraints(), b = new GridBagConstraints();
        l.gridx = 0; l.anchor = GridBagConstraints.WEST; l.insets = new Insets(4, 0, 4, 12);
        c.gridx = 1; c.weightx = 1; c.fill = GridBagConstraints.HORIZONTAL;
        b.gridx = 2; b.insets = new Insets(2, 8, 2, 0);

        l.gridy = c.gridy = b.gridy = 0;
        p.add(Ui.bold("Workspace"), l);
        home.setFont(Ui.MONO);
        p.add(home, c);
        JButton move = Ui.button("Change\u2026", "Use another folder as the CTF workspace");
        move.addActionListener(e -> {
            JFileChooser fc = new dinerisuite.ui.FileChooser(ws.home().root().toFile());
            fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) ws.moveTo(fc.getSelectedFile().toPath());
        });
        p.add(move, b);

        l.gridy = c.gridy = b.gridy = 1;
        p.add(Ui.bold("uv"), l);
        uvState.setFont(Ui.MONO);
        p.add(uvState, c);

        l.gridy = c.gridy = b.gridy = 2;
        p.add(Ui.bold("Flag format"), l);
        JTextField flag = Ui.field(ws.settings().get(CtfWorkspace.FLAG_SETTING, ""));
        flag.setFont(Ui.MONO);
        flag.putClientProperty("JTextField.placeholderText", Console.DEFAULT_FLAG);
        flag.setToolTipText(Ui.tip("A regular expression for the event's flags, such as CTF\\{[^}]+\\}. Empty: anything like prefix{...}."));
        p.add(flag, c);
        JButton save = Ui.button("Apply", "Mark flags of this format in every console from now on");
        save.addActionListener(e -> {
            String v = flag.getText().strip();
            if (!v.isEmpty()) {
                try { java.util.regex.Pattern.compile(v); }
                catch (java.util.regex.PatternSyntaxException x) { log.console().error("Not a regular expression: " + x.getDescription()); return; }
            }
            ws.settings().set(CtfWorkspace.FLAG_SETTING, v);
            ws.rescan();
            log.console().note("Flag format: " + (v.isEmpty() ? Console.DEFAULT_FLAG + " (the usual)" : v));
        });
        flag.addActionListener(e -> save.doClick());
        p.add(save, b);
        return p;
    }

    // ---- the environments ----

    private void reload() {
        PyEnvs.Env keep = selected();
        envs = PyEnvs.list(ws.home());
        model.fireTableDataChanged();
        measure();
        int at = 0;
        for (int i = 0; i < envs.size(); i++) if (keep != null && envs.get(i).name().equals(keep.name())) at = i;
        if (!envs.isEmpty()) table.setRowSelectionInterval(at, at);
        home.setText(ws.home().root().toString() + (ws.home().exists() ? "" : "  (not found)"));
        Path uv = Uv.find();
        uvState.setText(uv == null ? "not found: install it from docs.astral.sh/uv into ~/.local/bin" : uv.toString());
        uvState.setForeground(uv == null ? new Color(0xE0, 0x46, 0x5A) : Theme.TEXT);
        followState();
    }

    private PyEnvs.Env selected() {
        int r = table.getSelectedRow();
        return r < 0 || r >= envs.size() ? null : envs.get(r);
    }

    private void followState() {
        boolean idle = !log.running() && Uv.find() != null;
        for (JButton b : all) b.setEnabled(idle && (!needsEnv.contains(b) || selected() != null));
    }

    private final class EnvTable extends AbstractTableModel {
        private final String[] cols = { "Environment", "Python", "Extends", "Packages", "Built", "For" };
        @Override public int getRowCount() { return envs.size(); }
        @Override public int getColumnCount() { return cols.length; }
        @Override public String getColumnName(int c) { return cols[c]; }
        @Override public Object getValueAt(int r, int c) {
            PyEnvs.Env e = envs.get(r);
            return switch (c) {
                case 0 -> e.name();
                case 1 -> e.python();
                case 2 -> e.base() == null ? "" : e.base() + " +" + e.extra().size();
                case 3 -> e.dependencies().size();
                case 4 -> !e.built() ? "not built" : sizes.containsKey(e.name()) ? "yes, " + sizes.get(e.name()) : "yes";
                default -> e.description();
            };
        }
    }

    // ---- what uv does ----

    private Path uv() { return Uv.find(); }

    /** Run a uv launch in the log; afterwards read the environments again, then {@code then} with the exit code. */
    private void run(ToolCommand.Launch l, String input, java.util.function.IntConsumer then) {
        log.launch(l, input, code -> {
            ws.rescan();
            if (then != null) then.accept(code);
        });
    }

    private void sync() {
        PyEnvs.Env e = selected();
        if (e == null || !composed(e)) return;
        run(Uv.sync(uv(), e), null, null);
    }

    /** Bring an extending environment's recipe in step with its base first; false when that failed. */
    private boolean composed(PyEnvs.Env e) {
        try {
            if (PyEnvs.compose(ws.home(), e)) log.console().note("envs/" + e.name() + " follows envs/" + e.base() + ": its recipe was brought in step.");
            return true;
        } catch (java.io.IOException x) { log.console().error(x.getMessage()); return false; }
    }

    /** After a base changed: the environments extending it follow its recipe, and are rebuilt if they were built. */
    private void followBase(PyEnvs.Env base) {
        for (PyEnvs.Env d : PyEnvs.extending(ws.home(), base.name())) {
            if (!composed(d)) continue;
            if (d.built()) {
                log.console().note("envs/" + d.name() + " extends envs/" + base.name() + ": rebuilding it to match.");
                run(Uv.sync(uv(), d), null, code -> followBase(d));
                return;     // one at a time: the next follows when this one is done
            }
            log.console().note("envs/" + d.name() + " extends envs/" + base.name() + ": its recipe follows; it is built when a tool needs it.");
        }
    }

    private void freeSpace() {
        PyEnvs.Env e = selected();
        if (e == null || !e.built()) return;
        if (JOptionPane.showConfirmDialog(this, "Move envs/" + e.name() + "/.venv" + (sizes.containsKey(e.name()) ? " (" + sizes.get(e.name()) + ")" : "")
                + " to the trash?\nIts recipe stays; it is built again when a tool needs it. Empty the trash to get the space back.",
                "Free space", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        run(new ToolCommand.Launch(List.of("gio", "trash", e.dir().resolve(".venv").toString()), e.dir(), java.util.Map.of()), null, null);
        sizes.remove(e.name());
    }

    /** Work out the built environments' sizes off the event thread, and show them when known. */
    private void measure() {
        for (PyEnvs.Env e : envs) {
            if (!e.built() || sizes.containsKey(e.name())) continue;
            Thread t = new Thread(() -> {
                long[] total = { 0 };
                try (java.util.stream.Stream<Path> w = Files.walk(e.dir().resolve(".venv"))) {
                    w.filter(Files::isRegularFile).forEach(f -> { try { total[0] += Files.size(f); } catch (java.io.IOException ignored) { } });
                } catch (java.io.IOException | java.io.UncheckedIOException ignored) { return; }
                sizes.put(e.name(), human(total[0]));
                SwingUtilities.invokeLater(model::fireTableDataChanged);
            }, "env-size-" + e.name());
            t.setDaemon(true);
            t.start();
        }
    }

    private static String human(long bytes) {
        double g = bytes / 1e9;
        return g >= 1 ? String.format(java.util.Locale.ROOT, "%.1f GB", g) : String.format(java.util.Locale.ROOT, "%.0f MB", bytes / 1e6);
    }

    private void addPackages() {
        PyEnvs.Env e = selected();
        if (e == null) return;
        List<String> pkgs = ask("Packages to add to " + e.name() + ", separated by spaces (pip names, with versions if needed):");
        if (pkgs.isEmpty()) return;
        if (e.base() != null) { addExtra(e, pkgs); return; }
        run(Uv.add(uv(), e, pkgs), null, code -> { if (code == 0) followBase(e); });
    }

    /** Packages added to an extending environment go in its extra, then it is composed and built. */
    private void addExtra(PyEnvs.Env e, List<String> pkgs) {
        try {
            String text = Files.readString(e.pyproject(), StandardCharsets.UTF_8);
            List<String> extra = PyEnvs.merge(e.extra(), pkgs);
            StringBuilder line = new StringBuilder("extra = [");
            for (int k = 0; k < extra.size(); k++) line.append(k == 0 ? "" : ", ").append(PyEnvs.quote(extra.get(k)));
            line.append("]");
            String next = text.replaceFirst("(?m)^extra\\s*=\\s*\\[.*\\]\\s*$", java.util.regex.Matcher.quoteReplacement(line.toString()));
            if (next.equals(text)) { log.console().error("Could not find envs/" + e.name() + "'s extra list (one line, under [tool.dineri])."); return; }
            Files.writeString(e.pyproject(), next, StandardCharsets.UTF_8);
        } catch (java.io.IOException x) { log.console().error(x.getMessage()); return; }
        PyEnvs.Env now = PyEnvs.find(ws.home(), e.name());
        if (now != null && composed(now)) run(Uv.sync(uv(), now), null, null);
    }

    private void removePackages() {
        PyEnvs.Env e = selected();
        if (e == null) return;
        List<String> pkgs = ask("Packages to remove from " + e.name() + ", separated by spaces:\n" + String.join(", ", e.dependencies()));
        if (pkgs.isEmpty()) return;
        if (e.base() != null) { log.console().error("envs/" + e.name() + " extends envs/" + e.base() + ": take packages out of its extra list in " + e.pyproject() + ", or out of envs/" + e.base() + "."); return; }
        run(Uv.remove(uv(), e, pkgs), null, code -> { if (code == 0) followBase(e); });
    }

    private List<String> ask(String question) {
        String s = JOptionPane.showInputDialog(this, question);
        List<String> out = new ArrayList<>();
        if (s != null) for (String p : s.trim().split("\\s+")) if (!p.isEmpty()) out.add(p);
        return out;
    }

    /**
     * Choose a requirements file and resolve it with the main environment's
     * packages. If they fit together, offer to add them to main; if not, show
     * the clash and offer an environment of the tool's own.
     */
    private void checkRequirements() {
        PyEnvs.Env main = PyEnvs.find(ws.home(), PyEnvs.MAIN);
        if (main == null) { log.console().error("There is no main environment (envs/main) to check against."); return; }
        JFileChooser fc = new dinerisuite.ui.FileChooser(ws.home().tools().toFile());
        fc.setDialogTitle("A tool's requirements.txt");
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        Path file = fc.getSelectedFile().toPath();
        List<String> reqs;
        try { reqs = PyEnvs.requirements(file); }
        catch (java.io.IOException x) { log.console().error("Could not read " + file + ": " + x.getMessage()); return; }
        if (reqs.isEmpty()) { log.console().note(file + " lists no packages."); return; }
        log.console().note("Checking " + file.getFileName() + " (" + String.join(", ", reqs) + ") against envs/main\u2026");
        run(Uv.check(uv(), main), Uv.checkInput(main, reqs), code -> {
            if (code < 0) return;
            Path folder = file.getParent();
            String tool = folder.getFileName().toString().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_-]", "-");
            if (code == 0) {
                log.console().note("They fit in the main environment.");
                if (JOptionPane.showConfirmDialog(this, "Its requirements fit in the main environment.\nAdd them to envs/main?",
                        "Requirements fit", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION)
                    run(Uv.add(uv(), main, reqs), null, c -> { if (c == 0) followBase(main); });
            } else {
                log.console().note("They clash with the main environment (above). A tool like this gets an environment of its own.");
                newEnvironment(tool, pythonOf(folder), reqs, folder.getFileName().toString());
            }
        });
    }

    /** The Python version a tool's folder asks for in a .python-version, as 3.x; 3.12 when it asks for none. */
    private static String pythonOf(Path folder) {
        try {
            Path pv = folder.resolve(".python-version");
            if (Files.isRegularFile(pv)) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(3\\.\\d+)").matcher(Files.readString(pv, StandardCharsets.UTF_8).strip());
                if (m.find()) return m.group(1);
            }
        } catch (java.io.IOException ignored) { }
        return "3.12";
    }

    /** Ask for a new environment's name, Python and packages, write its recipe and build it. */
    private void newEnvironment(String name, String python, List<String> packages, String forWhat) {
        JTextField n = Ui.field(name, 20), py = Ui.field(python, 6), what = Ui.field(forWhat, 30);
        JTextArea pk = new JTextArea(String.join("\n", packages), 6, 30);
        pk.setFont(Ui.MONO);
        List<String> bases = new ArrayList<>(List.of("(nothing: its own packages only)"));
        for (PyEnvs.Env e : envs) bases.add(e.name());
        JComboBox<String> ext = Ui.combo(bases.toArray(String[]::new));
        ext.setToolTipText(Ui.tip("Extending main gives it everything in main plus the packages below, resolved together; the Python version follows main's"));
        ext.addActionListener(e -> py.setEnabled(ext.getSelectedIndex() == 0));
        JPanel form = Ui.form("Name (envs/<name>):", n, "Extends:", ext, "Python version:", py, "For:", what, "Packages, one per line:", new JScrollPane(pk));
        if (JOptionPane.showConfirmDialog(this, form, "New environment", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        List<String> deps = new ArrayList<>();
        for (String l : pk.getText().split("\n")) if (!l.isBlank()) deps.add(l.strip());
        PyEnvs.Env e;
        String base = ext.getSelectedIndex() == 0 ? null : (String) ext.getSelectedItem();
        String version = py.getText().strip();
        if (base != null) { PyEnvs.Env b = PyEnvs.find(ws.home(), base); if (b != null && b.python().matches("3\\.\\d+")) version = b.python(); }
        try { e = PyEnvs.create(ws.home(), n.getText().strip(), version, what.getText().strip(), deps, base); }
        catch (java.io.IOException x) { log.console().error(x.getMessage()); return; }
        log.console().note("Made envs/" + e.name() + " (Python " + e.python() + "); building it. Point the tool's catalogue entry at it with env = \"" + e.name() + "\".");
        run(Uv.sync(uv(), e), null, null);
    }
}

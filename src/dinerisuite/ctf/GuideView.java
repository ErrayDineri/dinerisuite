package dinerisuite.ctf;

import dinerisuite.ui.Theme;
import dinerisuite.ui.Ui;
import org.xhtmlrenderer.render.Box;
import org.xhtmlrenderer.simple.FSScrollPane;
import org.xhtmlrenderer.simple.XHTMLPanel;
import org.xhtmlrenderer.swing.BasicPanel;
import org.xhtmlrenderer.swing.FSMouseListener;
import org.xhtmlrenderer.swing.LinkListener;
import org.xhtmlrenderer.swing.NaiveUserAgent;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.function.Consumer;

/**
 * Shows one Markdown file of the workspace at a time, rendered. Links between
 * files open here, keeping a back and forward history; links to the web open
 * in the desktop's browser; other files open in their usual program. The page
 * follows the file: when it changes on disk while showing, it is shown again
 * in place.
 *
 * <p>The page is drawn by Flying Saucer, an HTML and CSS renderer written in
 * Java that paints with Swing itself: it scales with the rest of the window at
 * any scale, fractional ones included, and needs no second UI toolkit. It
 * draws CSS 2.1, has no scripts and no text selection, so search, zoom, links
 * and copying code are done here in Java.
 */
public final class GuideView extends JPanel {

    static {
        // Flying Saucer reports every stylesheet and image it loads to java.util.logging.
        org.xhtmlrenderer.util.XRLog.setLoggingEnabled(false);
    }

    /** A place in a file: its heading anchor, or null for the top. */
    record Place(Path file, String anchor) { }

    private final JLabel title = new JLabel(" ");
    private final JButton back = Ui.button("←", "Back");
    private final JButton forward = Ui.button("→", "Forward");
    private final JTextField find = Ui.field("", 14);
    private final JLabel findCount = new JLabel(" ");
    private final XHTMLPanel panel = new XHTMLPanel(new LocalOnly());
    private final FSScrollPane scroll = new FSScrollPane(panel);
    private final Deque<Place> backStack = new ArrayDeque<>(), forwardStack = new ArrayDeque<>();
    private Place current;
    /** What is on screen: its Markdown and the folder its relative links start from. */
    private String shownMarkdown = "";
    private Path shownFolder;
    private long shownModified;
    private List<String> codeBlocks = List.of();
    /** The search on screen, which match is current, and how many there are. */
    private String findQuery;
    private int findIndex, findTotal;
    /** Where to scroll once the page is laid out, when it is not showing yet. */
    private Runnable afterLayout;
    private Consumer<Path> onShow = p -> { };
    private final Timer watch;

    // ---- zoom: one level for every guide view, remembered between runs ----

    private static final String ZOOM_KEY = "ctf.guideZoom";
    private static final java.util.List<java.lang.ref.WeakReference<GuideView>> VIEWS = new java.util.ArrayList<>();
    private static double zoom = readZoom();
    private final JButton zoomLabel = Ui.button("100%", "Back to 100% (Ctrl+0)");

    private static double readZoom() {
        try { return clampZoom(Double.parseDouble(new dinerisuite.core.Settings().get(ZOOM_KEY, "1.0"))); }
        catch (RuntimeException e) { return 1.0; }
    }

    private static double clampZoom(double z) { return Math.round(Math.max(0.5, Math.min(3.0, z)) * 10) / 10.0; }

    /** Set the zoom of every guide view, and remember it. */
    static void setZoom(double z) {
        zoom = clampZoom(z);
        try { new dinerisuite.core.Settings().set(ZOOM_KEY, String.valueOf(zoom)); } catch (RuntimeException ignored) { }
        for (java.util.Iterator<java.lang.ref.WeakReference<GuideView>> it = VIEWS.iterator(); it.hasNext(); ) {
            GuideView v = it.next().get();
            if (v == null) { it.remove(); continue; }
            v.zoomLabel.setText(Math.round(zoom * 100) + "%");
            v.redraw(true);
        }
    }

    GuideView(boolean withToolbar) {
        super(new BorderLayout());
        setBackground(Theme.CONTENT);
        title.setFont(Ui.BOLD);
        findCount.setFont(Ui.PLAIN);
        findCount.setForeground(Theme.MUTED);
        VIEWS.add(new java.lang.ref.WeakReference<>(this));
        zoomLabel.setText(Math.round(zoom * 100) + "%");

        panel.setBackground(Theme.CONTENT);
        panel.setFocusable(true);
        // The panel's own link listener would load the link inside it; this one decides where each goes.
        for (FSMouseListener l : List.copyOf(panel.getMouseTrackingListeners())) {
            if (l instanceof LinkListener) panel.removeMouseTrackingListener(l);
        }
        panel.addMouseTrackingListener(new LinkListener() {
            @Override public void linkClicked(BasicPanel p, String uri) { SwingUtilities.invokeLater(() -> follow(uri)); }
        });
        panel.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mousePressed(java.awt.event.MouseEvent e) { panel.requestFocusInWindow(); }
        });
        // Ctrl+wheel zooms; a plain wheel scrolls, which the scroll pane only does when the panel hands it on.
        panel.addMouseWheelListener(e -> {
            if (e.isControlDown()) { if (e.getWheelRotation() != 0) setZoom(zoom + (e.getWheelRotation() < 0 ? 0.1 : -0.1)); }
            else scroll.dispatchEvent(SwingUtilities.convertMouseEvent(panel, e, scroll));
        });
        scroll.setBorder(null);
        scroll.getViewport().setBackground(Theme.CONTENT);
        scroll.getVerticalScrollBar().setUnitIncrement(Math.max(16, Ui.PLAIN.getSize() * 2));

        if (withToolbar) add(toolbar(), BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
        keys();
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) {
                reloadIfChanged();
                if (afterLayout != null) SwingUtilities.invokeLater(this::settle);
            }
        });
        // A file edited while it shows is shown again: checked every two seconds, only while on screen.
        watch = new Timer(2000, e -> { if (isShowing()) reloadIfChanged(); });
        watch.start();
        follow();
    }

    /** Be told which file comes on screen, as a list beside the view may want to follow. */
    void onShow(Consumer<Path> c) { onShow = c; }

    Place current() { return current; }

    private JComponent toolbar() {
        back.addActionListener(e -> goBack());
        forward.addActionListener(e -> goForward());
        JButton reload = Ui.button("Reload", "Read the file again");
        reload.addActionListener(e -> { if (current != null) render(current, true); });
        JButton edit = Ui.button("Edit", "Open the file in your editor");
        edit.addActionListener(e -> { if (current != null) openOutside(current.file()); });
        find.putClientProperty("JTextField.placeholderText", "Find in page");
        find.addActionListener(e -> findNext(find.getText(), false));
        find.setToolTipText(Ui.tip("Enter finds the next match, Shift+Enter the one before, Escape clears (Ctrl+F comes here)"));
        find.getInputMap().put(KeyStroke.getKeyStroke("shift ENTER"), "dineri.findBack");
        find.getActionMap().put("dineri.findBack", action(() -> findNext(find.getText(), true)));
        find.getInputMap().put(KeyStroke.getKeyStroke("ESCAPE"), "dineri.findClear");
        find.getActionMap().put("dineri.findClear", action(() -> { find.setText(""); findNext("", false); }));

        JPanel west = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        west.setOpaque(false);
        west.add(back);
        west.add(forward);
        // The file's name takes what room is left, and shortens with an ellipsis rather than run under the buttons.
        title.setBorder(Ui.pad(0, 8, 0, 8));
        title.setMinimumSize(new Dimension(0, 0));
        JPanel east = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        east.setOpaque(false);
        JButton out = Ui.button("−", "Zoom out (Ctrl+−, or Ctrl+scroll)");
        out.addActionListener(e -> setZoom(zoom - 0.1));
        JButton in = Ui.button("+", "Zoom in (Ctrl+=, or Ctrl+scroll)");
        in.addActionListener(e -> setZoom(zoom + 0.1));
        zoomLabel.addActionListener(e -> setZoom(1.0));
        east.add(out);
        east.add(zoomLabel);
        east.add(in);
        east.add(javax.swing.Box.createHorizontalStrut(6));
        east.add(find);
        east.add(findCount);
        east.add(reload);
        east.add(edit);
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(Theme.BG);
        bar.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER), Ui.pad(6, 8, 6, 8)));
        bar.add(west, BorderLayout.WEST);
        bar.add(title, BorderLayout.CENTER);
        bar.add(east, BorderLayout.EAST);
        return bar;
    }

    /**
     * Zoom and find keys, while anything in the view has the focus. Bound
     * here, they come before the View menu's Ctrl+= and Ctrl+−, which change
     * the whole suite's size and restart it.
     */
    private void keys() {
        int ctrl = InputEvent.CTRL_DOWN_MASK;
        InputMap im = getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        ActionMap am = getActionMap();
        for (int k : new int[] { KeyEvent.VK_EQUALS, KeyEvent.VK_PLUS, KeyEvent.VK_ADD }) im.put(KeyStroke.getKeyStroke(k, ctrl), "dineri.zoomIn");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_EQUALS, ctrl | InputEvent.SHIFT_DOWN_MASK), "dineri.zoomIn");
        for (int k : new int[] { KeyEvent.VK_MINUS, KeyEvent.VK_SUBTRACT }) im.put(KeyStroke.getKeyStroke(k, ctrl), "dineri.zoomOut");
        for (int k : new int[] { KeyEvent.VK_0, KeyEvent.VK_NUMPAD0 }) im.put(KeyStroke.getKeyStroke(k, ctrl), "dineri.zoomReset");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_F, ctrl), "dineri.find");
        am.put("dineri.zoomIn", action(() -> setZoom(zoom + 0.1)));
        am.put("dineri.zoomOut", action(() -> setZoom(zoom - 0.1)));
        am.put("dineri.zoomReset", action(() -> setZoom(1.0)));
        am.put("dineri.find", action(() -> { find.requestFocusInWindow(); find.selectAll(); }));
    }

    private static Action action(Runnable r) {
        return new AbstractAction() { @Override public void actionPerformed(java.awt.event.ActionEvent e) { r.run(); } };
    }

    // ---- what is shown ----

    /** Show a short Markdown text instead of a file, as for a challenge with no write-up; it does not go in the history. */
    void showText(String markdown, Path folder) {
        if (current != null) backStack.push(current);
        forwardStack.clear();
        current = null;
        follow();
        title.setText(" ");
        title.setToolTipText(null);
        shownModified = -1;
        draw(markdown, folder, null, false);
    }

    /** Show a file, at an anchor or at the top, remembering where it was for Back. */
    void open(Path file, String anchor) {
        Place to = new Place(file.toAbsolutePath().normalize(), anchor);
        if (to.equals(current)) return;
        if (current != null) backStack.push(current);
        forwardStack.clear();
        current = to;
        render(to, false);
    }

    /**
     * Find text in the page: every match is marked, and Enter moves to the next
     * (or, backwards, the one before), going round at the end. Empty text
     * clears the marks.
     */
    void findNext(String text, boolean backwards) {
        String q = text == null || text.isBlank() ? null : text;
        if (q == null) { findQuery = null; findIndex = 0; redraw(true); return; }
        if (!q.equals(findQuery)) { findQuery = q; findIndex = backwards ? -1 : 0; }
        else if (findTotal > 0) findIndex = Math.floorMod(findIndex + (backwards ? -1 : 1), findTotal);
        jumpToMatch = true;
        redraw(true);
    }

    /** Whether the next drawing goes to the current match rather than staying where the reader was. */
    private boolean jumpToMatch;

    /** Fill the find field and mark the matches, as when a guide is opened from a search. */
    void findFirst(String text) {
        find.setText(text);
        findQuery = text == null || text.isBlank() ? null : text;
        findIndex = 0;
    }

    private void goBack() {
        if (backStack.isEmpty()) return;
        if (current != null) forwardStack.push(current);
        current = backStack.pop();
        render(current, false);
    }

    private void goForward() {
        if (forwardStack.isEmpty()) return;
        if (current != null) backStack.push(current);
        current = forwardStack.pop();
        render(current, false);
    }

    private void follow() {
        back.setEnabled(!backStack.isEmpty());
        forward.setEnabled(!forwardStack.isEmpty());
    }

    private void reloadIfChanged() {
        if (current == null) return;
        long m = modified(current.file());
        if (m != shownModified) render(current, true);
    }

    private static long modified(Path p) {
        try { return Files.getLastModifiedTime(p).toMillis(); } catch (java.io.IOException e) { return -1; }
    }

    /** Read a place's file and show it; {@code keepScroll} stays where the reader was, as on a reload. */
    private void render(Place p, boolean keepScroll) {
        follow();
        title.setText(p.file().getFileName().toString());
        title.setToolTipText(p.file().toString());
        onShow.accept(p.file());
        String md;
        try {
            md = Files.readString(p.file(), StandardCharsets.UTF_8);
            shownModified = modified(p.file());
        } catch (java.io.IOException e) {
            md = "# Cannot read this file\n\n`" + p.file() + "`: " + e.getMessage();
            shownModified = -1;
        }
        draw(md, p.file().getParent(), keepScroll ? null : p.anchor(), keepScroll);
    }

    /** Draw the page on screen again, as after a zoom or a search, where the reader was. */
    private void redraw(boolean keepScroll) {
        if (shownFolder == null && shownMarkdown.isEmpty()) return;
        draw(shownMarkdown, shownFolder, null, keepScroll);
    }

    /**
     * Lay out a Markdown text and show it: at an anchor, where the reader was
     * ({@code keepScroll}), at the current search match, or at the top.
     */
    private void draw(String md, Path folder, String anchor, boolean keepScroll) {
        boolean same = md.equals(shownMarkdown) && java.util.Objects.equals(folder, shownFolder);
        // The reader's place as a share of the page, so a zoom (which changes the height) keeps it.
        double share = keepScroll && same ? scrollShare() : -1;
        shownMarkdown = md;
        shownFolder = folder;
        GuideRender.Page page = GuideRender.page(md, zoom, findQuery, findIndex);
        codeBlocks = page.codeBlocks();
        findTotal = page.matches();
        if (findQuery != null && findTotal > 0) findIndex = Math.floorMod(findIndex, findTotal);
        findCount.setText(findQuery == null ? " " : findTotal == 0 ? "no match" : (findIndex + 1) + " of " + findTotal);
        panel.setDocument(page.document(), baseUri(folder));
        boolean toMatch = jumpToMatch && findQuery != null && findTotal > 0;
        jumpToMatch = false;
        Runnable where;
        if (anchor != null) where = () -> scrollToId(anchor);
        else if (toMatch) where = this::scrollToMatch;
        else if (share >= 0) where = () -> scrollToShare(share);
        else if (findQuery != null && findTotal > 0) where = this::scrollToMatch;
        else where = () -> scroll.getViewport().setViewPosition(new Point(0, 0));
        whenLaidOut(where);
    }

    private static String baseUri(Path folder) {
        if (folder == null) return Path.of(System.getProperty("user.home")).toUri().toString();
        String u = folder.toAbsolutePath().toUri().toString();
        return u.endsWith("/") ? u : u + "/";
    }

    /** Run {@code r} once the page is laid out: at once when showing, else the next time it shows. */
    private void whenLaidOut(Runnable r) {
        afterLayout = r;
        if (isShowing()) SwingUtilities.invokeLater(this::settle);
    }

    /** Lay the page out now, so boxes have their places, then scroll as asked. */
    private void settle() {
        Runnable r = afterLayout;
        if (r == null || !panel.isShowing()) return;
        afterLayout = null;
        Graphics g = panel.getGraphics();
        if (g != null) {
            try { panel.doDocumentLayout(g); } finally { g.dispose(); }
        }
        r.run();
    }

    private double scrollShare() {
        int h = panel.getHeight() - scroll.getViewport().getHeight();
        return h <= 0 ? 0 : scroll.getViewport().getViewPosition().y / (double) h;
    }

    private void scrollToShare(double share) {
        int h = panel.getPreferredSize().height - scroll.getViewport().getHeight();
        scroll.getViewport().setViewPosition(new Point(0, Math.max(0, (int) Math.round(share * Math.max(0, h)))));
    }

    /** Scroll so the element with this id is at the top, a little below the edge. */
    private void scrollToId(String id) {
        Box b = panel.getSharedContext().getBoxById(id);
        if (b == null) b = panel.getSharedContext().getBoxById("user-content-" + id);
        if (b != null) scrollToY(b.getAbsY() - Ui.PLAIN.getSize());
    }

    /** Scroll so the current search match is a third of the way down. */
    private void scrollToMatch() {
        Box b = panel.getSharedContext().getBoxById(GuideRender.FIND_ID + findIndex);
        if (b != null) scrollToY(b.getAbsY() - scroll.getViewport().getHeight() / 3);
    }

    private void scrollToY(int y) {
        int max = Math.max(0, panel.getPreferredSize().height - scroll.getViewport().getHeight());
        scroll.getViewport().setViewPosition(new Point(0, Math.max(0, Math.min(max, y))));
    }

    // ---- links ----

    /**
     * Where a link goes: a Copy link puts its code block on the clipboard; an
     * anchor scrolls here; another Markdown file opens here; the web opens in
     * the desktop's browser; any other file in its usual program.
     */
    private void follow(String uri) {
        if (uri == null || uri.isBlank()) return;
        if (uri.startsWith(GuideRender.COPY_SCHEME)) {
            try {
                String text = codeBlocks.get(Integer.parseInt(uri.substring(GuideRender.COPY_SCHEME.length())));
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
                flash("Copied");
            } catch (RuntimeException ignored) { }
            return;
        }
        if (uri.startsWith("#")) {
            scrollToId(java.net.URLDecoder.decode(uri.substring(1), StandardCharsets.UTF_8));
            return;
        }
        try {
            java.net.URI u = new java.net.URI(baseUri(shownFolder)).resolve(uri);
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(java.util.Locale.ROOT);
            if (scheme.equals("file")) {
                Path p = Path.of(new java.net.URI("file", null, u.getPath(), null));
                if (p.getFileName() != null && p.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".md") && Files.isRegularFile(p)) {
                    if (current != null && p.equals(current.file()) && u.getFragment() != null) scrollToId(u.getFragment());
                    else open(p, u.getFragment());
                } else if (Files.exists(p)) {
                    openOutside(p);
                } else {
                    JOptionPane.showMessageDialog(this, p + " is not there.", "Link", JOptionPane.WARNING_MESSAGE);
                }
            } else if (scheme.equals("http") || scheme.equals("https") || scheme.equals("mailto")) {
                Desktop.getDesktop().browse(u);
            }
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Could not open " + uri + ": " + e.getMessage(), "Link", JOptionPane.WARNING_MESSAGE);
        }
    }

    /** A word in place of the file's name for a moment, as a Copy link's answer. */
    private void flash(String word) {
        String was = title.getText();
        title.setText(word);
        title.setForeground(Theme.ACCENT);
        Timer t = new Timer(1200, e -> { title.setText(was); title.setForeground(UIManager.getColor("Label.foreground")); });
        t.setRepeats(false);
        t.start();
    }

    private void openOutside(Path p) {
        try { Desktop.getDesktop().open(p.toFile()); }
        catch (Exception e) {
            try { new ProcessBuilder("xdg-open", p.toString()).start(); }
            catch (java.io.IOException x) { JOptionPane.showMessageDialog(this, "Could not open " + p + ": " + x.getMessage()); }
        }
    }

    /**
     * Loads what a page needs from this machine only: its pictures from
     * files, and the renderer's own default stylesheet from its jar. A
     * picture on the web would be fetched while the page is being laid out,
     * on the event thread, and freeze the window until it came; a write-up's
     * could also tell its host when it was read.
     */
    static final class LocalOnly extends NaiveUserAgent {
        @Override protected java.io.InputStream openStream(String uri) throws java.io.IOException {
            if (!isLocal(uri)) throw new java.io.IOException("only local files are loaded: " + uri);
            return super.openStream(uri);
        }

        static boolean isLocal(String uri) {
            if (uri == null) return false;
            String u = uri.toLowerCase(java.util.Locale.ROOT);
            return u.startsWith("file:") || u.startsWith("jar:file:") || u.startsWith("data:");
        }
    }

    /** Stop watching the file: the view is leaving the window. */
    void dispose() { watch.stop(); }
}

package dinerisuite.ctf;

import dinerisuite.ui.Theme;
import dinerisuite.ui.Ui;

import javax.swing.*;
import java.awt.*;
import java.nio.file.Path;
import java.util.List;

/**
 * Every document of the workspace: a list on the left, searchable through
 * the documents' text, and the chosen one rendered on the right. A document
 * opened while a search is typed has its first match found.
 */
final class GuidesPanel extends JPanel {

    private final CtfWorkspace ws;
    private final DefaultListModel<Guides.Doc> model = new DefaultListModel<>();
    private final JList<Guides.Doc> list = new JList<>(model);
    private final JTextField search = Ui.field("", 14);
    private final GuideView view = new GuideView(true);
    private boolean syncing;

    GuidesPanel(CtfWorkspace ws) {
        super(new BorderLayout());
        this.ws = ws;
        setBackground(Theme.BG);

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        GroupedRows row = new GroupedRows();
        list.setCellRenderer((l, d, i, sel, focus) -> {
            boolean first = i == 0 || !model.get(i - 1).group().equals(d.group());
            return row.fill(l, i, first ? d.group() : null, d.title(), null, null, sel);
        });
        list.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting() || syncing) return;
            Guides.Doc d = list.getSelectedValue();
            if (d == null) return;
            String q = search.getText().strip();
            if (!q.isEmpty()) view.findFirst(q);
            view.open(d.file(), null);
        });
        view.onShow(this::select);

        search.putClientProperty("JTextField.placeholderText", "Search the guides");
        search.getDocument().addDocumentListener(ToolboxPanel.onChange(this::reload));

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.setBorder(Ui.pad(8, 8, 6, 8));
        top.add(search, BorderLayout.CENTER);
        JPanel left = new JPanel(new BorderLayout());
        left.setBackground(Theme.BG);
        left.add(top, BorderLayout.NORTH);
        JScrollPane ls = new JScrollPane(list);
        GroupedRows.reflowOnResize(list, ls);
        ls.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));
        ls.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        left.add(ls, BorderLayout.CENTER);
        left.setMinimumSize(new Dimension(180, 100));

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, view);
        split.setDividerLocation(260);
        split.setBorder(null);
        add(split, BorderLayout.CENTER);

        ws.addListener(this::reload);
        reload();
        if (!model.isEmpty()) list.setSelectedIndex(0);
    }

    private void reload() {
        String q = search.getText().strip();
        Path keep = view.current() == null ? null : view.current().file();
        syncing = true;
        model.clear();
        List<Guides.Doc> docs = Guides.list(ws.home());
        for (Guides.Doc d : docs) if (q.isEmpty() || d.title().toLowerCase().contains(q.toLowerCase()) || Guides.mentions(d, q)) model.addElement(d);
        syncing = false;
        select(keep);
    }

    /** Mark the document on screen in the list, without opening it again. */
    private void select(Path file) {
        syncing = true;
        list.clearSelection();
        if (file != null) for (int i = 0; i < model.size(); i++) if (model.get(i).file().equals(file)) list.setSelectedIndex(i);
        syncing = false;
    }

    void dispose() { view.dispose(); }

    private static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;"); }
    private static String hex(Color c) { return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue()); }
}

package dinerisuite.ctf;

import dinerisuite.ui.Theme;
import dinerisuite.ui.Ui;

import javax.swing.*;
import java.awt.*;
import java.util.Locale;

/**
 * How the workspace's lists (tools, challenges, guides) draw a row: an
 * optional group heading above the first row of each group, drawn as a band
 * that stands out from the rows, and the row's own text, wrapped to the
 * list's width rather than cut off at its edge.
 */
final class GroupedRows extends JPanel {

    private final JLabel head = new JLabel();
    private final JPanel headBox = new JPanel(new BorderLayout());
    private final JLabel item = new JLabel();

    GroupedRows() {
        super(new BorderLayout());
        head.setFont(Ui.BOLD);
        head.setForeground(Theme.ACCENT);
        headBox.setBackground(Theme.SURFACE);
        headBox.add(head, BorderLayout.CENTER);
        item.setVerticalAlignment(SwingConstants.TOP);
        add(headBox, BorderLayout.NORTH);
        add(item, BorderLayout.CENTER);
    }

    /**
     * Fill this row.
     *
     * @param group the heading to show above it, or null when it is not the first of its group
     * @param title the row's name, in bold
     * @param sub   a second line in muted colour (HTML-escaped here), or null
     * @param extra already-written HTML put after the second line, or null
     */
    Component fill(JList<?> list, int index, String group, String title, String sub, String extra, boolean selected) {
        headBox.setVisible(group != null);
        if (group != null) {
            head.setText(group.toUpperCase(Locale.ROOT));
            // Space above every heading but the first, an accent bar on its left, a line under it.
            headBox.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(index == 0 ? 0 : 1, 0, 1, 0, Theme.BORDER),
                    BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 3, 0, 0, Theme.ACCENT), Ui.pad(5, 8, 5, 8))));
            setBorder(index == 0 ? null : BorderFactory.createEmptyBorder(Ui.em(8), 0, 0, 0));
        } else {
            setBorder(null);
        }
        Color bg = selected ? list.getSelectionBackground() : list.getBackground();
        Color fg = selected ? list.getSelectionForeground() : list.getForeground();
        setBackground(list.getBackground());
        item.setOpaque(true);
        item.setBackground(bg);
        item.setForeground(fg);
        item.setFont(list.getFont());
        item.setBorder(Ui.pad(6, 11, 6, 8));
        StringBuilder html = new StringBuilder("<html><b>").append(esc(title)).append("</b>");
        if (sub != null && !sub.isEmpty()) {
            html.append("<br><span style='color:").append(hex(selected ? fg : Theme.MUTED)).append("'>").append(esc(sub)).append("</span>");
        }
        if (extra != null) html.append(extra);
        item.setText(html.append("</html>").toString());
        // Wrap to the visible list's width, so a long name breaks onto a second line instead of running out of sight.
        // The label's HTML view is laid out at that width to learn its height: a CSS width would be off, as Swing's
        // HTML counts a CSS pixel as about 1.4 of the screen's.
        Container p = list.getParent();
        int listWidth = p instanceof JViewport ? p.getWidth() : list.getWidth();
        Insets in = item.getInsets();
        int textWidth = listWidth - in.left - in.right;
        javax.swing.text.View v = (javax.swing.text.View) item.getClientProperty(javax.swing.plaf.basic.BasicHTML.propertyKey);
        if (v != null && textWidth > 40) {
            v.setSize(textWidth, 0);
            int h = (int) Math.ceil(v.getPreferredSpan(javax.swing.text.View.Y_AXIS));
            item.setPreferredSize(new Dimension(listWidth, h + in.top + in.bottom));
        } else {
            item.setPreferredSize(null);
        }
        return this;
    }

    /**
     * Make a list's rows follow its width: when the list is resized their
     * wrapped heights change, which a JList only notices once its cached row
     * sizes are dropped.
     */
    static void reflowOnResize(JList<?> list, JScrollPane scroll) {
        scroll.getViewport().addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                list.setFixedCellHeight(1);
                list.setFixedCellHeight(-1);
            }
        });
    }

    static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    static String hex(Color c) { return String.format(Locale.ROOT, "#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue()); }
}

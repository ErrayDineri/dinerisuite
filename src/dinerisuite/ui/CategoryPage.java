package dinerisuite.ui;

import dinerisuite.core.Category;

import javax.swing.*;
import java.awt.*;

/**
 * The page a category shows while no tool has joined it: its glyph and
 * name, what it is for, and the tools planned for it. It goes from the
 * category's tab strip when the first tool arrives.
 */
final class CategoryPage {
    private CategoryPage() {}

    private static final int ART_SCALE = 3;

    static JComponent of(Category c) {
        JPanel col = new JPanel();
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        col.setOpaque(false);

        Icon glyph = CategoryIcons.of(c, Theme.ACCENT);
        JLabel art = new JLabel(new Icon() {
            @Override public int getIconWidth() { return glyph.getIconWidth() * ART_SCALE; }
            @Override public int getIconHeight() { return glyph.getIconHeight() * ART_SCALE; }
            @Override public void paintIcon(Component comp, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.translate(x, y);
                g2.scale(ART_SCALE, ART_SCALE);
                glyph.paintIcon(comp, g2, 0, 0);
                g2.dispose();
            }
        });

        JLabel title = new JLabel(c.title());
        title.setFont(Ui.HEADING.deriveFont((float) Ui.em(20)));
        title.setForeground(Theme.TAB_TEXT_ON);

        JLabel summary = new JLabel(c.summary());
        summary.setFont(Ui.PLAIN);
        summary.setForeground(Theme.MUTED);

        JLabel soon = new JLabel("No tools here yet");
        soon.setFont(Ui.BOLD);
        soon.setForeground(Theme.ACCENT);

        for (JComponent j : new JComponent[] { art, title, summary, soon }) j.setAlignmentX(Component.CENTER_ALIGNMENT);
        col.add(art);
        col.add(Box.createVerticalStrut(18));
        col.add(title);
        col.add(Box.createVerticalStrut(6));
        col.add(summary);
        col.add(Box.createVerticalStrut(14));
        col.add(soon);

        if (!c.planned().isEmpty()) {
            JPanel card = new JPanel();
            card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
            card.setBackground(Theme.SURFACE);
            card.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(Theme.BORDER), Ui.pad(14, 18, 14, 22)));
            JLabel head = new JLabel("Planned");
            head.setFont(Ui.BOLD);
            head.setForeground(Theme.TEXT);
            head.setAlignmentX(Component.LEFT_ALIGNMENT);
            card.add(head);
            card.add(Box.createVerticalStrut(8));
            for (String tool : c.planned()) {
                JLabel row = new JLabel("♦  " + tool);
                row.setFont(Ui.PLAIN);
                row.setForeground(Theme.TEXT);
                row.setAlignmentX(Component.LEFT_ALIGNMENT);
                row.setBorder(Ui.pad(3, 0, 3, 0));
                card.add(row);
            }
            card.setAlignmentX(Component.CENTER_ALIGNMENT);
            card.setMaximumSize(card.getPreferredSize());
            col.add(Box.createVerticalStrut(22));
            col.add(card);
        }

        JLabel note = new JLabel("Tools that join " + c.title() + " appear here as tabs.");
        note.setFont(Ui.PLAIN);
        note.setForeground(Theme.MUTED);
        note.setAlignmentX(Component.CENTER_ALIGNMENT);
        col.add(Box.createVerticalStrut(18));
        col.add(note);

        JPanel page = new JPanel(new GridBagLayout());
        page.setBackground(Theme.CONTENT);
        page.add(col, new GridBagConstraints());
        JScrollPane scroll = new JScrollPane(page);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(Theme.CONTENT);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }
}

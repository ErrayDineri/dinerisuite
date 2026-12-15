package dinerisuite.ui;

import dinerisuite.core.Category;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * The strip down the left of the window that picks a category: a glyph and
 * a name for each, the chosen one marked with the accent, Utilities apart at
 * the foot. A dot on a glyph says a tool in that category has something new
 * that has not been looked at. A category no tool has joined yet is drawn
 * quieter, but opens all the same, on the page about what it will hold.
 */
final class CategoryRail extends JPanel {

    private static final int ITEM_HEIGHT = 58;
    private static final int BAR = 3;

    private final Map<Category, Item> items = new EnumMap<>(Category.class);
    private final Predicate<Category> unread;
    private final ToIntFunction<Category> toolCount;
    private final Font labelFont = Ui.PLAIN.deriveFont((float) Math.max(10, Ui.PLAIN.getSize() - 2));
    private final int width;
    private Category selected = Category.WEB;

    /**
     * @param pick      runs when a category is clicked
     * @param unread    whether a category holds a tool with something not yet looked at
     * @param toolCount how many tools a category holds
     */
    CategoryRail(Consumer<Category> pick, Predicate<Category> unread, ToIntFunction<Category> toolCount) {
        this.unread = unread;
        this.toolCount = toolCount;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(Theme.CHROME);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.BORDER), Ui.pad(6, 0, 6, 0)));

        FontMetrics fm = getFontMetrics(labelFont);
        int widest = 0;
        for (Category c : Category.values()) widest = Math.max(widest, fm.stringWidth(c.title()));
        width = Math.max(64, widest + 18);

        for (Category c : Category.values()) if (!c.bottom()) add(item(c, pick));
        add(Box.createVerticalGlue());
        for (Category c : Category.values()) if (c.bottom()) add(item(c, pick));
    }

    private Item item(Category c, Consumer<Category> pick) {
        Item it = new Item(c, pick);
        items.put(c, it);
        return it;
    }

    @Override public Dimension getPreferredSize() { return new Dimension(width + 1, super.getPreferredSize().height); }
    @Override public Dimension getMinimumSize() { return new Dimension(width + 1, 0); }

    /** Mark the category on screen. */
    void select(Category c) {
        selected = c;
        repaint();
    }

    /** Draw the dots and the quiet categories again, after a tool came, went or was badged. */
    void refresh() {
        for (Item it : items.values()) it.updateTip();
        repaint();
    }

    /** One category's place on the rail. */
    private final class Item extends JComponent {
        private final Category category;
        private boolean over;

        Item(Category category, Consumer<Category> pick) {
            this.category = category;
            Dimension d = new Dimension(width, ITEM_HEIGHT);
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
            setAlignmentX(LEFT_ALIGNMENT);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            updateTip();
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { over = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { over = false; repaint(); }
                @Override public void mousePressed(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) pick.accept(category);
                }
            });
        }

        void updateTip() {
            int n = toolCount.applyAsInt(category);
            String count = n == 0 ? "no tools yet" : n == 1 ? "1 tool" : n + " tools";
            setToolTipText("<html><b>" + category.title() + "</b> (" + count + ")<br>" + category.summary() + "</html>");
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            boolean on = category == selected;
            boolean empty = toolCount.applyAsInt(category) == 0;

            if (on || over) {
                g2.setColor(on ? Theme.SURFACE : Theme.SURFACE_2);
                g2.fillRoundRect(5, 2, w - 10, h - 4, 8, 8);
            }
            if (on) {
                g2.setColor(Theme.ACCENT);
                g2.fillRoundRect(0, 10, BAR, h - 20, BAR, BAR);
            }

            Color ink = on ? Theme.ACCENT : empty ? Theme.MUTED : Theme.ICON;
            Icon icon = CategoryIcons.of(category, ink);
            int ix = (w - icon.getIconWidth()) / 2, iy = 9;
            icon.paintIcon(this, g2, ix, iy);

            if (!on && unread.test(category)) {
                g2.setColor(Theme.ACCENT);
                int r = 7;
                g2.fillOval(ix + icon.getIconWidth() - r + 2, iy - 2, r, r);
            }

            g2.setFont(labelFont);
            g2.setColor(on ? Theme.TEXT : empty ? Theme.MUTED : Theme.TEXT);
            FontMetrics fm = g2.getFontMetrics();
            String t = category.title();
            g2.drawString(t, (w - fm.stringWidth(t)) / 2, iy + icon.getIconHeight() + 6 + fm.getAscent());
            g2.dispose();
        }
    }
}

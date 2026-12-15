package dinerisuite.ui;

import dinerisuite.core.Category;

import javax.swing.*;
import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * The window's tools, sorted by category: one tab strip per category, of
 * which one shows at a time. A category no tool has joined shows a single
 * page about it instead, which goes as soon as a tool arrives and comes back
 * when the last one leaves.
 *
 * <p>A tool may sit in several categories. It is still one tool with one
 * view, and a Swing component can be in only one place at once, so each of
 * its tabs holds an empty frame and the view is moved into whichever frame
 * is on screen: when its tab is chosen, and when its category is.
 *
 * <p>Tools are found by name, without regard to case, as the menus, the
 * command palette and the hotkeys name them.
 */
final class CategoryDeck {

    /** One tool on the deck: its view, its categories (home first) and its frame in each. */
    private static final class Placed {
        final String name;
        final JComponent view;
        final List<Category> categories;
        final Map<Category, JPanel> frames = new EnumMap<>(Category.class);
        Placed(String name, JComponent view, List<Category> categories) {
            this.name = name; this.view = view; this.categories = categories;
        }
    }

    /** The title of the tab that stands in for an empty category. */
    static final String PLACEHOLDER_TITLE = "overview";

    private final Map<Category, JTabbedPane> panes = new EnumMap<>(Category.class);
    private final Map<Category, JComponent> placeholders = new EnumMap<>(Category.class);
    private final Map<String, Placed> tools = new LinkedHashMap<>();
    private final Map<Component, Placed> byFrame = new HashMap<>();
    private final CardLayout cardLayout = new CardLayout();
    private final JPanel cards = new JPanel(cardLayout);
    private final List<Runnable> listeners = new ArrayList<>();
    private Category current = Category.WEB;

    /**
     * @param paneMaker        makes the tab strip of a category
     * @param placeholderMaker makes the page an empty category shows
     */
    CategoryDeck(Function<Category, JTabbedPane> paneMaker, Function<Category, JComponent> placeholderMaker) {
        cards.setOpaque(false);
        for (Category c : Category.values()) {
            JTabbedPane pane = paneMaker.apply(c);
            panes.put(c, pane);
            placeholders.put(c, placeholderMaker.apply(c));
            cards.add(pane, c.name());
            pane.addChangeListener(e -> { if (c == current) { mount(c); fire(); } });
            refreshPlaceholder(c);
        }
        cardLayout.show(cards, current.name());
    }

    /** What goes in the window: the strips, one showing at a time. */
    JComponent component() { return cards; }

    /** Be told when another category or tab comes on screen, or a tab's title changes. */
    void addListener(Runnable r) { listeners.add(r); }

    private void fire() { for (Runnable r : listeners) r.run(); }

    // ---- tools coming and going ----

    /**
     * Give a tool its tab in each of its categories. Its view starts in its
     * home category, the first. A name already on the deck is refused.
     */
    void add(String name, JComponent view, List<Category> categories) {
        if (find(name) != null) throw new IllegalArgumentException("a tool called " + name + " is already in the window");
        Placed p = new Placed(name, view, Category.clean(categories));
        tools.put(name, p);
        for (Category c : p.categories) {
            JPanel frame = new JPanel(new BorderLayout());
            frame.setOpaque(false);
            p.frames.put(c, frame);
            byFrame.put(frame, p);
            JTabbedPane pane = panes.get(c);
            // A strip that held only its placeholder gets its first tool: the placeholder goes first,
            // so the tool's tab is not added beside it and then left unselected.
            int stale = pane.indexOfComponent(placeholders.get(c));
            if (stale >= 0) pane.remove(stale);
            pane.addTab(name, frame);
        }
        p.frames.get(p.categories.get(0)).add(view, BorderLayout.CENTER);
        mount(current);
        fire();
    }

    /** Take a tool's tabs down. Nothing happens for a name the deck does not hold. */
    void remove(String name) {
        Placed p = find(name);
        if (p == null) return;
        tools.remove(p.name);
        for (Map.Entry<Category, JPanel> f : p.frames.entrySet()) {
            panes.get(f.getKey()).remove(f.getValue());
            byFrame.remove(f.getValue());
            refreshPlaceholder(f.getKey());
        }
        if (p.view.getParent() != null) p.view.getParent().remove(p.view);
        mount(current);
        fire();
    }

    /** Put an empty category's page up, or take it down once a tool has joined. */
    private void refreshPlaceholder(Category c) {
        JTabbedPane pane = panes.get(c);
        JComponent page = placeholders.get(c);
        int at = pane.indexOfComponent(page);
        boolean empty = toolCount(c) == 0;
        if (empty && at < 0) pane.addTab(PLACEHOLDER_TITLE, page);
        else if (!empty && at >= 0) pane.remove(at);
    }

    /** Move the view of the tool whose tab is chosen in {@code c} into that tab. */
    private void mount(Category c) {
        Placed p = byFrame.get(panes.get(c).getSelectedComponent());
        if (p == null) return;
        JPanel frame = p.frames.get(c);
        if (p.view.getParent() == frame) return;
        frame.add(p.view, BorderLayout.CENTER);
        frame.revalidate();
        frame.repaint();
    }

    // ---- what is on screen ----

    /** The category showing. */
    Category current() { return current; }

    /** Bring a category's strip on screen, with the tab it last had chosen. */
    void show(Category c) {
        if (c == null) return;
        current = c;
        cardLayout.show(cards, c.name());
        mount(c);
        fire();
    }

    /**
     * Bring a tool on screen: in the category showing when it is one of the
     * tool's, else in its home category. False when no tool has that name.
     */
    boolean select(String name) {
        Placed p = find(name);
        if (p == null) return false;
        Category in = p.categories.contains(current) ? current : p.categories.get(0);
        if (in != current) show(in);
        panes.get(in).setSelectedComponent(p.frames.get(in));
        mount(in);
        return true;
    }

    /** The name of the tool on screen, or empty when the category showing has none. */
    String selectedTool() {
        Placed p = byFrame.get(panes.get(current).getSelectedComponent());
        return p == null ? "" : p.name;
    }

    /** The tab strip showing. */
    JTabbedPane currentPane() { return panes.get(current); }

    /** A category's tab strip. */
    JTabbedPane pane(Category c) { return panes.get(c); }

    // ---- tools by name ----

    private Placed find(String name) {
        if (name == null) return null;
        Placed exact = tools.get(name);
        if (exact != null) return exact;
        for (Placed p : tools.values()) if (p.name.equalsIgnoreCase(name.strip())) return p;
        return null;
    }

    /** Whether a tool of this name is on the deck. */
    boolean has(String name) { return find(name) != null; }

    /** The tools' names, in the order they arrived. */
    List<String> names() { return List.copyOf(tools.keySet()); }

    /** A tool's view, or null. */
    JComponent view(String name) {
        Placed p = find(name);
        return p == null ? null : p.view;
    }

    /** A tool's categories, its home first; empty for a name the deck does not hold. */
    List<Category> categoriesOf(String name) {
        Placed p = find(name);
        return p == null ? List.of() : p.categories;
    }

    /** How many tools a category holds. */
    int toolCount(Category c) {
        int n = 0;
        for (Placed p : tools.values()) if (p.categories.contains(c)) n++;
        return n;
    }

    /** The titles on a category's tabs, as they read now, its placeholder's left out. */
    List<String> titles(Category c) {
        JTabbedPane pane = panes.get(c);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < pane.getTabCount(); i++) if (byFrame.containsKey(pane.getComponentAt(i))) out.add(pane.getTitleAt(i));
        return out;
    }

    /** A tool's tab title as its home strip shows it, or null. */
    String titleOf(String name) {
        Placed p = find(name);
        if (p == null) return null;
        Category home = p.categories.get(0);
        JTabbedPane pane = panes.get(home);
        return pane.getTitleAt(pane.indexOfComponent(p.frames.get(home)));
    }

    /** Change a tool's tab title in every category it is in. */
    void retitle(String name, UnaryOperator<String> change) {
        Placed p = find(name);
        if (p == null) return;
        boolean changed = false;
        for (Map.Entry<Category, JPanel> f : p.frames.entrySet()) {
            JTabbedPane pane = panes.get(f.getKey());
            int i = pane.indexOfComponent(f.getValue());
            String now = pane.getTitleAt(i), next = change.apply(now);
            if (!next.equals(now)) { pane.setTitleAt(i, next); changed = true; }
        }
        if (changed) fire();
    }

    /** Tint a tool's tab in every category it is in; null takes the tint off. */
    void tint(String name, Color colour) {
        Placed p = find(name);
        if (p == null) return;
        for (Map.Entry<Category, JPanel> f : p.frames.entrySet()) {
            JTabbedPane pane = panes.get(f.getKey());
            pane.setBackgroundAt(pane.indexOfComponent(f.getValue()), colour);
        }
    }
}

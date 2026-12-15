package dinerisuite.ctf;

import dinerisuite.core.Category;
import dinerisuite.core.SuiteContext;
import dinerisuite.core.ToolModule;

import java.util.List;
import java.util.Locale;

/**
 * The CTF workspace's tools as a tab: in Utilities, every tool ("toolbox");
 * in any other category, that category's tools ("crypto tools").
 */
final class ToolboxTool implements ToolModule {

    private final CtfWorkspace ws;
    private final Category category;
    private ToolboxPanel panel;

    /** @param category the category whose tools it shows, or null for all of them, in Utilities */
    ToolboxTool(CtfWorkspace ws, Category category) {
        this.ws = ws;
        this.category = category;
    }

    @Override public String name() {
        return category == null ? "toolbox" : category.title().toLowerCase(Locale.ROOT) + " tools";
    }

    @Override public List<Category> categories() { return List.of(category == null ? Category.UTILITIES : category); }

    @Override public void init(SuiteContext ctx) {
        if (ctx.frame() instanceof dinerisuite.ui.ToolHost host) ws.setHost(host);
        // Coming back to the window after adding a tool, a challenge or a chapter outside it shows them.
        if (category == null && ctx.frame() != null) ctx.frame().addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowActivated(java.awt.event.WindowEvent e) { ws.rescanIfChanged(); }
        });
    }

    /** Choose a tool in this tab's list. */
    void select(String toolId) {
        tabs();
        panel.select(toolId);
    }

    @Override public Tab[] tabs() {
        if (panel == null) panel = new ToolboxPanel(ws, category);
        return new Tab[] { new Tab(name(), panel) };
    }

    @Override public void shutdown() {
        if (category == null) ws.stopAll();
        if (panel != null) panel.dispose();
    }
}

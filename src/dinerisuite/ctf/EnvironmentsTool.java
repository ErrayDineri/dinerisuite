package dinerisuite.ctf;

import dinerisuite.core.Category;
import dinerisuite.core.ToolModule;

import java.util.List;

/** The CTF workspace's Python environments and settings, as a tab in Utilities. */
final class EnvironmentsTool implements ToolModule {

    private final CtfWorkspace ws;
    private EnvironmentsPanel panel;

    EnvironmentsTool(CtfWorkspace ws) { this.ws = ws; }

    @Override public String name() { return "environments"; }

    @Override public List<Category> categories() { return List.of(Category.UTILITIES); }

    @Override public Tab[] tabs() {
        if (panel == null) panel = new EnvironmentsPanel(ws);
        return new Tab[] { new Tab(name(), panel) };
    }
}

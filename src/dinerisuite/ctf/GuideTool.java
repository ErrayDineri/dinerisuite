package dinerisuite.ctf;

import dinerisuite.core.Category;
import dinerisuite.core.ToolModule;

import javax.swing.JComponent;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * The workspace's guide as a tab: in Utilities every document ("guides"), in
 * a category its own chapter ("forensics guide").
 */
final class GuideTool implements ToolModule {

    private final CtfWorkspace ws;
    private final Category category;
    private JComponent panel;

    /** @param category whose chapter it shows, or null for every document, in Utilities */
    GuideTool(CtfWorkspace ws, Category category) {
        this.ws = ws;
        this.category = category;
    }

    @Override public String name() {
        return category == null ? "guides" : category.title().toLowerCase(Locale.ROOT) + " guide";
    }

    @Override public List<Category> categories() { return List.of(category == null ? Category.UTILITIES : category); }

    @Override public Tab[] tabs() {
        if (panel == null) {
            if (category == null) panel = new GuidesPanel(ws);
            else {
                GuideView v = new GuideView(true);
                Path chapter = Guides.chapter(ws.home(), category);
                if (chapter != null) v.open(chapter, null);
                panel = v;
            }
        }
        return new Tab[] { new Tab(name(), panel) };
    }

    @Override public void shutdown() {
        if (panel instanceof GuideView v) v.dispose();
        if (panel instanceof GuidesPanel g) g.dispose();
    }
}

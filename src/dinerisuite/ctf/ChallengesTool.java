package dinerisuite.ctf;

import dinerisuite.core.Category;
import dinerisuite.core.ToolModule;

import java.util.List;
import java.util.Locale;

/** The workspace's challenges as a tab: every one in Utilities ("challenges"), a category's in that category ("crypto challenges"). */
final class ChallengesTool implements ToolModule {

    private final CtfWorkspace ws;
    private final Category category;
    private ChallengesPanel panel;

    ChallengesTool(CtfWorkspace ws, Category category) {
        this.ws = ws;
        this.category = category;
    }

    @Override public String name() {
        return category == null ? "challenges" : category.title().toLowerCase(Locale.ROOT) + " challenges";
    }

    @Override public List<Category> categories() { return List.of(category == null ? Category.UTILITIES : category); }

    @Override public Tab[] tabs() {
        if (panel == null) panel = new ChallengesPanel(ws, category);
        return new Tab[] { new Tab(name(), panel) };
    }

    @Override public void shutdown() { if (panel != null) panel.dispose(); }
}

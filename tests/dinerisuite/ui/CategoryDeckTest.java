package dinerisuite.ui;

import dinerisuite.core.Category;
import dinerisuite.testkit.Expect;
import dinerisuite.testkit.Harness;

import javax.swing.*;
import java.util.List;

/** The category deck: where tools land, how a tool in two categories shares its one view, and the empty categories' pages. */
public final class CategoryDeckTest {

    private static CategoryDeck deck() {
        return new CategoryDeck(c -> new JTabbedPane(), c -> new JLabel("about " + c.title()));
    }

    private static boolean placeholderShowing(CategoryDeck d, Category c) {
        JTabbedPane p = d.pane(c);
        return p.getTabCount() == 1 && CategoryDeck.PLACEHOLDER_TITLE.equals(p.getTitleAt(0));
    }

    public void run() {
        Harness.suite("category deck");

        Harness.test("every category starts on its own page, and Web is showing", () -> {
            CategoryDeck d = deck();
            for (Category c : Category.values()) Expect.isTrue(placeholderShowing(d, c), c + " shows its page");
            Expect.isTrue(d.current() == Category.WEB, "Web first");
            Expect.equal(d.selectedTool(), "", "no tool on a page");
        });

        Harness.test("a tool that names no category lands in Web, and its page goes", () -> {
            CategoryDeck d = deck();
            JPanel proxy = new JPanel();
            d.add("proxy", proxy, new dinerisuite.core.ToolModule() {
                public String name() { return "proxy"; }
                public Tab[] tabs() { return new Tab[0]; }
            }.categories());
            Expect.isTrue(d.categoriesOf("proxy").equals(List.of(Category.WEB)), "home is Web");
            Expect.equal(d.pane(Category.WEB).getTabCount(), 1, "Web holds the tool and no page");
            Expect.equal(d.selectedTool(), "proxy", "and shows it");
            Expect.isTrue(proxy.getParent() != null, "the view is placed");
            Expect.isTrue(placeholderShowing(d, Category.CRYPTO), "Crypto keeps its page");
        });

        Harness.test("a tool in two categories has a tab in each, and its one view follows the screen", () -> {
            CategoryDeck d = deck();
            JPanel decoder = new JPanel();
            d.add("proxy", new JPanel(), List.of(Category.WEB));
            d.add("decoder", decoder, List.of(Category.WEB, Category.UTILITIES));
            Expect.equal(d.toolCount(Category.UTILITIES), 1, "Utilities holds it");
            Expect.isTrue(!placeholderShowing(d, Category.UTILITIES), "Utilities' page is gone");

            d.show(Category.UTILITIES);
            Expect.equal(d.selectedTool(), "decoder", "the decoder is what Utilities shows");
            Expect.isTrue(decoder.getParent() == d.pane(Category.UTILITIES).getSelectedComponent(), "its view moved to Utilities");

            d.show(Category.WEB);
            d.select("decoder");
            Expect.isTrue(d.current() == Category.WEB, "chosen from Web, it stays in Web");
            Expect.isTrue(decoder.getParent() == d.pane(Category.WEB).getSelectedComponent(), "its view came back to Web");
        });

        Harness.test("going to a tool from another category goes to its home", () -> {
            CategoryDeck d = deck();
            d.add("proxy", new JPanel(), List.of(Category.WEB));
            d.add("rsa", new JPanel(), List.of(Category.CRYPTO, Category.UTILITIES));
            d.show(Category.FORENSICS);
            Expect.isTrue(d.select("RSA"), "found whatever the case");
            Expect.isTrue(d.current() == Category.CRYPTO, "its first category");
            Expect.equal(d.selectedTool(), "rsa", "and it is on screen");
            Expect.isTrue(!d.select("nothing"), "an unknown name is refused");
        });

        Harness.test("titles change in every category a tool is in, and a category with no tools gets its page back", () -> {
            CategoryDeck d = deck();
            d.add("organizer", new JPanel(), List.of(Category.WEB, Category.MISC));
            d.retitle("organizer", t -> t + " •");
            for (Category c : List.of(Category.WEB, Category.MISC))
                Expect.isTrue(d.titles(c).equals(List.of("organizer •")), c + " shows the new title");
            Expect.equal(d.titleOf("organizer"), "organizer •", "home title");

            d.remove("organizer");
            Expect.isTrue(placeholderShowing(d, Category.WEB), "Web's page is back");
            Expect.isTrue(placeholderShowing(d, Category.MISC), "Misc's page is back");
            Expect.isTrue(!d.has("organizer"), "the tool is gone");
        });

        Harness.test("a second tool of the same name is refused", () -> {
            CategoryDeck d = deck();
            d.add("proxy", new JPanel(), List.of(Category.WEB));
            boolean refused = false;
            try { d.add("Proxy", new JPanel(), List.of(Category.PWN)); } catch (IllegalArgumentException e) { refused = true; }
            Expect.isTrue(refused, "names are unique whatever the case");
        });

        Harness.test("category names are read in any case, and a tool's list is cleaned", () -> {
            Expect.isTrue(Category.named("osint") == Category.OSINT, "osint");
            Expect.isTrue(Category.named(" Utilities ") == Category.UTILITIES, "Utilities");
            Expect.isTrue(Category.named("nope") == null, "unknown");
            Expect.isTrue(Category.clean(null).equals(List.of(Category.WEB)), "nothing is Web");
            Expect.isTrue(Category.clean(java.util.Arrays.asList(Category.PWN, null, Category.PWN, Category.REVERSE))
                    .equals(List.of(Category.PWN, Category.REVERSE)), "nulls and repeats go, order stays");
        });
    }
}

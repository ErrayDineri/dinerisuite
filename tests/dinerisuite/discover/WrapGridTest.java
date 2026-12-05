package dinerisuite.discover;

import dinerisuite.testkit.Expect;
import dinerisuite.testkit.Harness;

import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Dimension;

/** The Discover page's card rows wrap to the window instead of running off its edge. */
public final class WrapGridTest {
    public void run() {
        Harness.suite("discover card rows");

        Harness.test("as many columns fit as the width allows, up to the maximum", () -> {
            int min = dinerisuite.ui.Ui.tall(200);
            DiscoverTool.WrapGrid g = new DiscoverTool.WrapGrid(4, 200, 10, 10);
            Expect.equal(g.columns(min * 4 + 30, 4), 4, "room for all four");
            Expect.equal(g.columns(min * 2 + 10, 4), 2, "room for two");
            Expect.equal(g.columns(min / 2, 4), 1, "never fewer than one");
            Expect.equal(g.columns(min * 10, 3), 3, "never more than there are cards");
        });

        Harness.test("cards that do not fit go onto another row, all inside the width", () -> {
            int min = dinerisuite.ui.Ui.tall(200);
            JPanel p = new JPanel(new DiscoverTool.WrapGrid(4, 200, 10, 10));
            for (int i = 0; i < 4; i++) { JLabel l = new JLabel("card"); l.setPreferredSize(new Dimension(50, 40)); p.add(l); }
            p.setSize(min * 2 + 10, 500);
            p.doLayout();
            Expect.equal(p.getComponent(2).getY(), 50, "the third card starts the second row");
            for (int i = 0; i < 4; i++)
                Expect.isTrue(p.getComponent(i).getX() + p.getComponent(i).getWidth() <= p.getWidth(), "card " + i + " inside the width");
            Expect.equal(p.getPreferredSize().height, 90, "two rows and the gap between them");
        });
    }
}

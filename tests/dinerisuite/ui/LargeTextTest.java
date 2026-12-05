package dinerisuite.ui;

import dinerisuite.testkit.Expect;
import dinerisuite.testkit.Harness;

import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

/** The view that shows large messages. */
public final class LargeTextTest {

    private static void onEdt(Runnable r) {
        Throwable[] thrown = new Throwable[1];
        try { SwingUtilities.invokeAndWait(() -> { try { r.run(); } catch (Throwable t) { thrown[0] = t; } }); }
        catch (Exception e) { throw new RuntimeException(e); }
        if (thrown[0] instanceof Error e) throw e;
        if (thrown[0] instanceof RuntimeException e) throw e;
    }

    private static JTextArea area(String text, int width) {
        JTextArea a = new JTextArea() { @Override public void updateUI() { setUI(new LargeText.AreaUI(this)); } };
        a.setFont(Ui.MONO);
        a.setLineWrap(true);
        a.setSize(width, 400);
        LargeText.setText(a, text);
        a.setSize(width, a.getPreferredSize().height);
        return a;
    }

    public void run() {
        Harness.suite("large text");

        Harness.test("a long text or a long line counts as large", () -> {
            Expect.isFalse(LargeText.isLarge("a\n".repeat(100), 1000), "short");
            Expect.isTrue(LargeText.isLarge("a\n".repeat(501), 1000), "long");
            Expect.isTrue(LargeText.isLarge("a\n" + "b".repeat(5001) + "\nc", 100_000), "a long line");
        });

        Harness.test("every place in a large text is found again from where it is drawn", () -> onEdt(() -> {
            JTextArea a = area("first\n\n\ttab 你好 😀 x\n" + "abcdefghij".repeat(700) + "\nlast", 300);
            Expect.isTrue(a.getUI().getRootView(a).getView(0) instanceof LargeText.RowsView, "shown by the large view");
            int n = a.getDocument().getLength();
            double y = -1;
            try {
                for (int i = 0; i <= n; i++) {
                    if (i > 0 && i < n && Character.isLowSurrogate(a.getText(i, 1).charAt(0))) continue;
                    Rectangle2D r = a.modelToView2D(i);
                    Expect.isTrue(r.getY() >= y, "places go down the page in order");
                    Expect.isTrue(r.getX() <= 300, "within the width: " + r);
                    y = r.getY();
                    Expect.equal(a.viewToModel2D(new Point2D.Double(r.getX() + 0.5, r.getCenterY())), i, "the place at " + i);
                }
            } catch (javax.swing.text.BadLocationException e) { throw new RuntimeException(e); }
        }));

        Harness.test("the view follows the text as it changes, and goes when it is short again", () -> onEdt(() -> {
            JTextArea a = area("x".repeat(6000), 300);
            int tall = a.getPreferredSize().height;
            a.append("y".repeat(6000));
            Expect.isTrue(a.getPreferredSize().height > tall, "taller when more is added");
            a.setLineWrap(false);
            Expect.isTrue(a.getPreferredSize().width > 12000, "one long line when not wrapped: " + a.getPreferredSize());
            LargeText.setText(a, "short");
            Expect.isFalse(a.getUI().getRootView(a).getView(0) instanceof LargeText.RowsView, "an ordinary view again");
            Expect.equal(a.getText(), "short", "its text");
        }));

        Harness.test("three megabytes on one line are laid out and drawn without a wait", () -> onEdt(() -> {
            long t = System.nanoTime();
            JTextArea a = area("{\"a\":[" + "1234567,".repeat(390_000) + "1]}", 600);
            BufferedImage im = new BufferedImage(600, 400, BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = im.createGraphics();
            g.setClip(0, 0, 600, 400);
            a.paint(g);
            g.dispose();
            long ms = (System.nanoTime() - t) / 1_000_000;
            Expect.isTrue(ms < 3000, "took " + ms + " ms");
        }));
    }
}

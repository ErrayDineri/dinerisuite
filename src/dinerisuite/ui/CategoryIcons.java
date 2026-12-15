package dinerisuite.ui;

import dinerisuite.core.Category;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.*;

/**
 * The category rail's glyphs: line drawings on a 22px square, in the colour
 * the rail asks for, so the selected category can take the accent. Drawn
 * rather than loaded, as the other glyphs are.
 */
final class CategoryIcons {
    private CategoryIcons() {}

    static final int SIZE = 22;

    /** The glyph for a category, drawn in {@code colour}. */
    static Icon of(Category c, Color colour) {
        return new Icon() {
            @Override public int getIconWidth() { return SIZE; }
            @Override public int getIconHeight() { return SIZE; }
            @Override public void paintIcon(Component comp, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.translate(x, y);
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                g2.setColor(colour);
                g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                draw(c, g2);
                g2.dispose();
            }
        };
    }

    private static void draw(Category c, Graphics2D g) {
        switch (c) {
            case WEB -> {           // a globe
                g.draw(new Ellipse2D.Double(2, 2, 18, 18));
                g.draw(new Ellipse2D.Double(7, 2, 8, 18));
                g.draw(new Line2D.Double(2, 11, 20, 11));
                g.draw(new Arc2D.Double(4, -2, 14, 8, 200, 140, Arc2D.OPEN));
                g.draw(new Arc2D.Double(4, 16, 14, 8, 20, 140, Arc2D.OPEN));
            }
            case CRYPTO -> {        // a padlock
                g.draw(new RoundRectangle2D.Double(3.5, 10, 15, 10, 3, 3));
                Path2D shackle = new Path2D.Double();
                shackle.moveTo(6.5, 10); shackle.lineTo(6.5, 7);
                shackle.append(new Arc2D.Double(6.5, 2.5, 9, 9, 180, -180, Arc2D.OPEN), true);
                shackle.lineTo(15.5, 10);
                g.draw(shackle);
                g.fill(new Ellipse2D.Double(9.6, 13, 2.8, 2.8));
                g.draw(new Line2D.Double(11, 15.5, 11, 17.5));
            }
            case FORENSICS -> {     // a page under a magnifier
                Path2D page = new Path2D.Double();
                page.moveTo(3, 2); page.lineTo(11, 2); page.lineTo(15, 6); page.lineTo(15, 8.5);
                page.moveTo(9, 20); page.lineTo(3, 20); page.lineTo(3, 2);
                g.draw(page);
                g.draw(new Line2D.Double(6, 7, 9, 7));
                g.draw(new Line2D.Double(6, 10.5, 9, 10.5));
                g.draw(new Ellipse2D.Double(10, 10, 7, 7));
                g.draw(new Line2D.Double(16, 16, 20, 20));
            }
            case REVERSE -> {       // a chip with its pins
                g.draw(new RoundRectangle2D.Double(5, 5, 12, 12, 2.5, 2.5));
                g.draw(new Rectangle2D.Double(8.5, 8.5, 5, 5));
                for (double p : new double[] { 8, 11, 14 }) {
                    g.draw(new Line2D.Double(p, 1.5, p, 5));
                    g.draw(new Line2D.Double(p, 17, p, 20.5));
                    g.draw(new Line2D.Double(1.5, p, 5, p));
                    g.draw(new Line2D.Double(17, p, 20.5, p));
                }
            }
            case PWN -> {           // a shell prompt in a window
                g.draw(new RoundRectangle2D.Double(2, 3.5, 18, 15, 3, 3));
                Path2D chevron = new Path2D.Double();
                chevron.moveTo(5.5, 8); chevron.lineTo(9, 11); chevron.lineTo(5.5, 14);
                g.draw(chevron);
                g.draw(new Line2D.Double(11, 14.5, 16, 14.5));
            }
            case STEGO -> {         // a picture: a frame, a hill and the sun
                g.draw(new RoundRectangle2D.Double(2, 3.5, 18, 15, 3, 3));
                Path2D hills = new Path2D.Double();
                hills.moveTo(2.5, 16.5); hills.lineTo(8, 10.5); hills.lineTo(12, 14.5); hills.lineTo(14.5, 12); hills.lineTo(19.5, 17);
                g.draw(hills);
                g.draw(new Ellipse2D.Double(13.5, 6, 3.5, 3.5));
            }
            case OSINT -> {         // an eye
                Path2D eye = new Path2D.Double();
                eye.moveTo(1.5, 11);
                eye.quadTo(11, 1, 20.5, 11);
                eye.quadTo(11, 21, 1.5, 11);
                eye.closePath();
                g.draw(eye);
                g.draw(new Ellipse2D.Double(7.5, 7.5, 7, 7));
                g.fill(new Ellipse2D.Double(9.8, 9.8, 2.4, 2.4));
            }
            case MISC -> {          // four tiles, one of them a diamond
                g.draw(new RoundRectangle2D.Double(2.5, 2.5, 7, 7, 2, 2));
                g.draw(new RoundRectangle2D.Double(12.5, 12.5, 7, 7, 2, 2));
                g.draw(new RoundRectangle2D.Double(2.5, 12.5, 7, 7, 2, 2));
                Path2D diamond = new Path2D.Double();
                diamond.moveTo(16, 1.5); diamond.lineTo(20.5, 6); diamond.lineTo(16, 10.5); diamond.lineTo(11.5, 6); diamond.closePath();
                g.draw(diamond);
            }
            case UTILITIES -> {     // a spanner
                Area head = new Area(new Ellipse2D.Double(11, 2, 9, 9));
                head.subtract(new Area(new Rectangle2D.Double(14, 0, 3.5, 6.5)));
                Area handle = new Area(new RoundRectangle2D.Double(-1.6, -9, 3.2, 14, 3.2, 3.2));
                handle.transform(AffineTransform.getRotateInstance(Math.toRadians(45)));
                handle.transform(AffineTransform.getTranslateInstance(8.5, 13.5));
                head.add(handle);
                g.draw(head);
            }
        }
    }
}

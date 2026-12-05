package dinerisuite.ui;

import javax.swing.JTextArea;
import javax.swing.JTextPane;
import javax.swing.event.DocumentEvent;
import javax.swing.plaf.basic.BasicTextAreaUI;
import javax.swing.plaf.basic.BasicTextPaneUI;
import javax.swing.text.*;
import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.util.Arrays;
import java.util.function.BooleanSupplier;

/**
 * Shows a large message without laying all of it out.
 *
 * <p>Swing's own views keep an object for every line and every row, and lay a
 * line out again and again when it is very long, so a few megabytes of
 * minified script held the window for minutes. The view here keeps one number
 * for each row, the place it starts at, and draws only the rows on screen. It
 * is used for a message that is large or has a very long line; any other is
 * shown by Swing's views as before.
 */
final class LargeText {

    /** Text longer than this, or with a line longer than {@link #LONG_LINE}, is shown by the view here. The Pretty view's own layout is the slower. */
    static final int LARGE_PRETTY = 8_000, LARGE_RAW = 100_000, LONG_LINE = 5_000;

    private LargeText() {}

    static boolean isLarge(String text, int large) {
        if (text.length() > large) return true;
        for (int from = 0; from < text.length(); ) {
            int eol = text.indexOf('\n', from);
            if (eol < 0) eol = text.length();
            if (eol - from > LONG_LINE) return true;
            from = eol + 1;
        }
        return false;
    }

    /** A text component that can be told which kind of view to use. */
    interface Switch {
        void large(boolean on);
        /** The length from which text is large here. */
        int limit();
    }

    /** Put text in a component, shown the way its size calls for. */
    static void setText(JTextComponent c, String text) {
        if (!(c.getUI() instanceof Switch ui)) { c.setText(text); return; }
        boolean large = isLarge(text, ui.limit());
        if (large) ui.large(true);      // before, so that the ordinary view never sees it
        c.setText(text);
        if (!large) ui.large(false);    // after, so that it never sees the old one
    }

    /** For the Pretty view. */
    static final class PaneUI extends BasicTextPaneUI implements Switch {
        private final JTextPane pane;
        private final BooleanSupplier wrap;
        private boolean large;

        PaneUI(JTextPane pane, BooleanSupplier wrap) { this.pane = pane; this.wrap = wrap; }

        @Override public void large(boolean on) {
            if (large == on) return;
            large = on;
            modelChanged();
        }

        @Override public int limit() { return LARGE_PRETTY; }

        /** The editor kit's views, but for the whole of a large message. */
        @Override public View create(Element e) { return null; }

        @Override protected void modelChanged() {
            super.modelChanged();
            if (large) setView(new RowsView(pane.getDocument().getDefaultRootElement(), wrap, true, 4));
        }
    }

    /** For the Raw view. */
    static final class AreaUI extends BasicTextAreaUI implements Switch {
        private final JTextArea area;
        private boolean large;

        AreaUI(JTextArea area) { this.area = area; }

        @Override public void large(boolean on) {
            if (large == on) return;
            large = on;
            modelChanged();
        }

        @Override public int limit() { return LARGE_RAW; }

        @Override public View create(Element e) {
            return large ? new RowsView(e, area::getLineWrap, area.getWrapStyleWord(), area.getTabSize()) : super.create(e);
        }
    }

    /** The whole of a document, as rows of a fixed height. */
    static final class RowsView extends View {
        private final BooleanSupplier wrap;
        private final boolean words;        // whether a line goes on below after a space, where there is one
        private final int tabChars;
        private int[] rows = { 0 };         // where each row starts
        private int count = 1;
        private boolean stale = true;
        private boolean wrapped;            // how the rows were laid out
        private float width = Float.MAX_VALUE, widest;
        private Font font;
        private FontMetrics metrics;
        private float cell;                 // the width of an ordinary character
        private float[] widths;             // of the others, once measured

        RowsView(Element e, BooleanSupplier wrap, boolean words, int tabChars) {
            super(e);
            this.wrap = wrap;
            this.words = words;
            this.tabChars = Math.max(1, tabChars);
        }

        private JTextComponent host() { return (JTextComponent) getContainer(); }

        private int length() { return getDocument().getLength(); }

        // ---- measuring ----

        private void measure() {
            JTextComponent c = host();
            if (c == null || (c.getFont() == font && metrics != null)) return;
            font = c.getFont();
            metrics = c.getFontMetrics(font);
            // Over many, so that the rounding of one does not add up along a row.
            cell = (float) font.getStringBounds("0".repeat(100), metrics.getFontRenderContext()).getWidth() / 100;
            widths = null;
            stale = true;
        }

        private static boolean ordinary(char ch) { return ch >= ' ' && ch < 0x7F || ch >= 0xA0 && ch < 0x300; }

        /** The width of a character that starts at x. */
        private float width(char ch, float x) {
            if (ordinary(ch)) return cell;
            if (ch == '\t') { float tab = cell * tabChars; return ((int) (x / tab + 0.001f) + 1) * tab - x; }
            if (ch == '\n' || ch == '\r' || Character.isLowSurrogate(ch)) return 0;   // a pair is as wide as its first half says
            if (Character.isHighSurrogate(ch)) return cell * 2;
            if (widths == null) widths = new float[Character.MAX_VALUE + 1];
            float w = widths[ch];
            if (w == 0) widths[ch] = w = Math.max(metrics.charWidth(ch), 0.01f);
            return w;
        }

        private void layout() {
            measure();
            boolean w = wrap.getAsBoolean();
            if (metrics == null || (!stale && w == wrapped)) return;
            stale = false;
            wrapped = w;
            // A row holds a few characters at least, however narrow the pane.
            float limit = w ? Math.max(width, cell * 8) : Float.MAX_VALUE;
            Segment s = new Segment();
            int n = length();
            try { getDocument().getText(0, n, s); } catch (BadLocationException e) { return; }
            char[] text = s.array;
            int at = s.offset;
            int[] out = new int[Math.max(64, n / 60)];
            int k = 1;
            float x = 0, most = 0;
            int space = -1;     // just after the last space on this row
            for (int i = 0; i < n; i++) {
                char ch = text[at + i];
                if (ch == '\n') {
                    if (x > most) most = x;
                    x = 0;
                    space = -1;
                    if (k == out.length) out = Arrays.copyOf(out, k * 2);
                    out[k++] = i + 1;
                    continue;
                }
                float cw = width(ch, x);
                if (x + cw > limit && x > 0 && !Character.isLowSurrogate(ch)) {
                    if (x > most) most = x;
                    x = 0;
                    if (k == out.length) out = Arrays.copyOf(out, k * 2);
                    int at0 = words && space > out[k - 1] ? space : i;
                    out[k++] = at0;
                    for (int j = at0; j < i; j++) x += width(text[at + j], x);      // the start of a word that goes down whole
                    space = -1;
                    cw = width(ch, x);
                }
                x += cw;
                if (ch == ' ' || ch == '\t') space = i + 1;
            }
            rows = out;
            count = k;
            widest = Math.max(most, x);
        }

        private int rowOf(int pos) {
            int i = Arrays.binarySearch(rows, 0, count, pos);
            return i >= 0 ? i : -i - 2;
        }

        private int rowEnd(int row) { return row + 1 < count ? rows[row + 1] : length(); }

        /** A row's text, without the end of its line. */
        private Segment row(int row) {
            Segment s = new Segment();
            int from = rows[row], to = rowEnd(row);
            try { getDocument().getText(from, Math.max(0, to - from), s); } catch (BadLocationException e) { s.count = 0; }
            if (s.count > 0 && s.array[s.offset + s.count - 1] == '\n') s.count--;
            return s;
        }

        // ---- size ----

        @Override public float getPreferredSpan(int axis) {
            layout();
            if (metrics == null) return 0;
            if (axis == Y_AXIS) return (float) count * metrics.getHeight();
            return wrapped ? Math.min(width, widest) : widest + cell;
        }

        @Override public float getMinimumSpan(int axis) { return axis == X_AXIS ? 0 : getPreferredSpan(axis); }
        @Override public float getMaximumSpan(int axis) { return Integer.MAX_VALUE; }
        @Override public int getResizeWeight(int axis) { return 1; }

        @Override public void setSize(float w, float h) {
            if (w == width) return;
            width = w;
            if (wrap.getAsBoolean()) stale = true;
        }

        // ---- places ----

        @Override public Shape modelToView(int pos, Shape a, Position.Bias b) throws BadLocationException {
            if (pos < 0 || pos > length() + 1) throw new BadLocationException("out of the text", pos);
            layout();
            Rectangle2D r = a.getBounds2D();
            if (metrics == null) return new Rectangle2D.Float((float) r.getX(), (float) r.getY(), 1, 1);
            int row = rowOf(Math.min(pos, length()));
            Segment s = row(row);
            float x = 0;
            int upTo = Math.min(Math.min(pos, length()) - rows[row], s.count);
            for (int i = 0; i < upTo; i++) x += width(s.array[s.offset + i], x);
            return new Rectangle2D.Float((float) r.getX() + x, (float) r.getY() + (float) row * metrics.getHeight(), 1, metrics.getHeight());
        }

        @Override public int viewToModel(float px, float py, Shape a, Position.Bias[] bias) {
            layout();
            bias[0] = Position.Bias.Forward;
            if (metrics == null) return 0;
            Rectangle2D r = a.getBounds2D();
            if (py < r.getY()) return 0;
            int row = (int) ((py - r.getY()) / metrics.getHeight());
            if (row >= count) return length();
            Segment s = row(row);
            float x = 0, want = px - (float) r.getX();
            for (int i = 0; i < s.count; i++) {
                float w = width(s.array[s.offset + i], x);
                if (want < x + w / 2) return rows[row] + i;
                x += w;
            }
            // Past the end: of its line, or of a row whose line goes on below, where the last character keeps the place on this row.
            boolean goesOn = row + 1 < count && rows[row] + s.count == rows[row + 1];
            return rows[row] + Math.max(0, goesOn ? s.count - 1 : s.count);
        }

        // ---- drawing ----

        @Override public void paint(Graphics graphics, Shape a) {
            layout();
            JTextComponent c = host();
            if (metrics == null || c == null) return;
            Rectangle2D r = a.getBounds2D();
            Rectangle clip = graphics.getClipBounds();
            if (clip == null) clip = r.getBounds();
            int h = metrics.getHeight();
            int first = Math.max(0, (int) ((clip.y - r.getY()) / h));
            int last = Math.min(count - 1, (int) ((clip.y + clip.height - r.getY()) / h));
            Graphics2D g = (Graphics2D) graphics;
            g.setFont(font);
            Theme.textSmoothing(g);
            LayeredHighlighter layers = c.getHighlighter() instanceof LayeredHighlighter lh ? lh : null;
            boolean selecting = c.getCaret() != null && c.getCaret().isSelectionVisible();
            int from = selecting ? c.getSelectionStart() : 0, to = selecting ? c.getSelectionEnd() : 0;
            Color chosen = c.getSelectedTextColor() == null ? c.getForeground() : c.getSelectedTextColor();
            for (int row = first; row <= last; row++) {
                if (layers != null) layers.paintLayeredHighlights(g, rows[row], rowEnd(row), a, c, this);
                paintRow(g, c, row, (float) r.getX(), (float) r.getY() + (float) row * h + metrics.getAscent(), clip, from, to, chosen);
            }
        }

        private void paintRow(Graphics2D g, JTextComponent c, int row, float left, float base, Rectangle clip, int from, int to, Color chosen) {
            Segment s = row(row);
            StyledDocument styles = getDocument() instanceof StyledDocument d ? d : null;
            float x = left;
            int i = 0;
            while (i < s.count && x <= clip.x + clip.width) {
                char ch = s.array[s.offset + i];
                int pos = rows[row] + i;
                // As many characters as are drawn alike: the same colour, the same side of the selection, all ordinary or all not.
                int end = s.count;
                boolean inside = pos >= from && pos < to;
                if (inside) end = Math.min(end, to - rows[row]);
                else if (pos < from) end = Math.min(end, from - rows[row]);
                Color colour = chosen;
                if (!inside) {
                    colour = c.getForeground();
                    if (styles != null) {
                        Element e = styles.getCharacterElement(pos);
                        colour = styles.getForeground(e.getAttributes());
                        end = Math.min(end, Math.max(i + 1, e.getEndOffset() - rows[row]));
                    }
                }
                int j = i + 1;
                float w = width(ch, x - left);
                if (ch != '\t') {
                    boolean plain = ordinary(ch);
                    // Off the left edge, or past the right one, nothing need be drawn.
                    while (j < end && s.array[s.offset + j] != '\t' && ordinary(s.array[s.offset + j]) == plain
                            && (x + w <= clip.x + clip.width)) {
                        w += width(s.array[s.offset + j], x - left + w);
                        j++;
                    }
                    if (x + w >= clip.x) {
                        // Ordinary characters are all one width, so those off the left edge are stepped over.
                        int skip = plain && x < clip.x ? Math.max(0, (int) ((clip.x - x) / cell) - 1) : 0;
                        g.setColor(colour);
                        g.drawString(new String(s.array, s.offset + i + skip, j - i - skip), x + skip * cell, base);
                    }
                }
                x += w;
                i = j;
            }
        }

        // ---- changes ----

        private void changed() {
            stale = true;
            preferenceChanged(null, true, true);
            Container c = getContainer();
            if (c != null) c.repaint();
        }

        @Override public void insertUpdate(DocumentEvent e, Shape a, ViewFactory f) { changed(); }
        @Override public void removeUpdate(DocumentEvent e, Shape a, ViewFactory f) { changed(); }

        /** Colours only: no row moves. */
        @Override public void changedUpdate(DocumentEvent e, Shape a, ViewFactory f) {
            Container c = getContainer();
            if (c != null) c.repaint();
        }
    }
}

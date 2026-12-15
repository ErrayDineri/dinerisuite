package dinerisuite.ctf;

import dinerisuite.ui.Theme;
import dinerisuite.ui.Ui;
import org.commonmark.Extension;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the workspace's Markdown (guides, READMEs, write-ups) into a page the
 * guide viewer's Flying Saucer panel draws: commonmark-java reads GitHub's
 * tables, heading anchors, alerts ({@code > [!NOTE]}), task lists, autolinks,
 * strikethrough and footnotes; jsoup then makes the result a well-formed
 * XHTML document, with a Copy link on each code block and the matches of a
 * search marked. Raw HTML in a file is shown as text, not run: a write-up may
 * quote a challenge's page, scripts and all. The page takes the suite's
 * colours and fonts, and only CSS 2.1 (plus rounded corners), which is what
 * Flying Saucer draws.
 */
public final class GuideRender {
    private GuideRender() {}

    private static final List<Extension> EXTENSIONS = List.of(
            org.commonmark.ext.gfm.tables.TablesExtension.create(),
            org.commonmark.ext.heading.anchor.HeadingAnchorExtension.create(),
            org.commonmark.ext.gfm.alerts.AlertsExtension.create(),
            org.commonmark.ext.task.list.items.TaskListItemsExtension.create(),
            org.commonmark.ext.autolink.AutolinkExtension.create(),
            org.commonmark.ext.gfm.strikethrough.StrikethroughExtension.create(),
            org.commonmark.ext.footnotes.FootnotesExtension.create());

    private static final Parser PARSER = Parser.builder().extensions(EXTENSIONS).build();
    private static final HtmlRenderer RENDERER = HtmlRenderer.builder().extensions(EXTENSIONS)
            .escapeHtml(true).sanitizeUrls(true).build();

    static final String XHTML = "http://www.w3.org/1999/xhtml";

    /** Where a Copy link points: the code block's number follows. */
    static final String COPY_SCHEME = "dineri-copy:";
    /** The id of the n-th search match, counted from 0. */
    static final String FIND_ID = "dineri-find-";

    /**
     * A page to draw.
     *
     * @param document   the page, as Flying Saucer takes it
     * @param codeBlocks each code block's text, for its Copy link
     * @param matches    how many times the search was found
     */
    public record Page(org.w3c.dom.Document document, List<String> codeBlocks, int matches) { }

    /** The HTML of a Markdown text: the body only, as commonmark writes it. */
    public static String body(String markdown) {
        return RENDERER.render(PARSER.parse(markdown));
    }

    /**
     * A whole page: the body in the suite's colours, at a zoom (1 is the
     * suite's own text size), with every match of {@code find} marked and the
     * {@code current}-th of them stressed; find may be null.
     */
    public static Page page(String markdown, double zoom, String find, int current) {
        org.jsoup.nodes.Document d = org.jsoup.Jsoup.parse("<html><head><meta charset=\"utf-8\"/><title>guide</title></head>"
                + "<body><div class=\"page\">" + body(markdown) + "</div></body></html>");
        d.head().appendElement("style").appendChild(new org.jsoup.nodes.DataNode(css(zoom)));

        // Task list boxes: glyphs, not form controls (which would be live Swing widgets in the page).
        for (Element box : d.select("input[type=checkbox]")) {
            box.replaceWith(new Element("span").addClass("task").text(box.hasAttr("checked") ? "☑" : "☐"));
        }
        // A Copy link above each code block: the panel cannot select text, so this is how a command is taken out.
        List<String> code = new ArrayList<>();
        for (Element pre : d.select("pre")) {
            Element head = new Element("div").addClass("codehead");
            head.appendElement("a").attr("href", COPY_SCHEME + code.size()).text("Copy");
            pre.before(head);
            code.add(pre.wholeText().replaceAll("\n$", ""));
        }
        int matches = find == null || find.isBlank() ? 0 : mark(d.body(), find, Math.max(0, current));
        d.outputSettings().syntax(org.jsoup.nodes.Document.OutputSettings.Syntax.xml);
        // Flying Saucer styles and lays out only elements in the XHTML namespace: without it, the page is unknown XML,
        // drawn as one run of text (the stylesheet included).
        d.selectFirst("html").attr("xmlns", XHTML);
        return new Page(new org.jsoup.helper.W3CDom().fromJsoup(d), List.copyOf(code), matches);
    }

    /** Wrap every case-insensitive match of {@code find} in text in a marked span; returns how many there were. */
    private static int mark(Element root, String find, int current) {
        Pattern p = Pattern.compile(Pattern.quote(find), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        List<TextNode> texts = new ArrayList<>();
        root.traverse((node, depth) -> { if (node instanceof TextNode t && !t.isBlank()) texts.add(t); });
        int n = 0;
        for (TextNode t : texts) {
            // The Copy links are the viewer's own, not the page's.
            if (t.parent() instanceof Element e && e.parent() != null && e.parent().hasClass("codehead")) continue;
            String s = t.getWholeText();
            Matcher m = p.matcher(s);
            if (!m.find()) continue;
            List<org.jsoup.nodes.Node> parts = new ArrayList<>();
            int at = 0;
            do {
                if (m.start() > at) parts.add(new TextNode(s.substring(at, m.start())));
                Element span = new Element("span").addClass("find").attr("id", FIND_ID + n).text(m.group());
                if (n == current) span.addClass("current");
                parts.add(span);
                n++;
                at = m.end();
            } while (m.find());
            if (at < s.length()) parts.add(new TextNode(s.substring(at)));
            for (org.jsoup.nodes.Node part : parts) t.before(part);
            t.remove();
        }
        return n;
    }

    /** The page's style, from the suite's palette and fonts. Sizes are in em, so the zoom scales all of them. */
    static String css(double zoom) {
        String bg = hex(Theme.CONTENT), text = hex(Theme.TEXT), muted = hex(Theme.MUTED), accent = hex(Theme.ACCENT),
                surface = hex(Theme.SURFACE), border = hex(Theme.BORDER), code = hex(Theme.CODE_TEXT),
                zebra = hex(mix(Theme.CONTENT, Theme.SURFACE, 0.45));
        // The suite's text size, a little larger for reading; px here is the suite's own pixel, which the window's scale then scales.
        double base = Ui.PLAIN.getSize2D() * 1.12 * zoom;
        String sans = '"' + Ui.PLAIN.getFamily() + "\", sans-serif", mono = '"' + Ui.MONO.getFamily() + "\", monospace";
        // Locale.ROOT: a French locale would write 16,80px, which no CSS reader takes.
        return String.format(Locale.ROOT, """
            html { background-color: %1$s; }
            body { margin: 0; padding: 1.4em 2.4em 4em 2.4em; color: %2$s; background-color: %1$s; font-family: %3$s; font-size: %4$.2fpx; line-height: 1.55; }
            div.page { width: 62em; max-width: 100%%; margin: 0 auto; }
            h1, h2, h3, h4, h5, h6 { line-height: 1.25; margin: 1.5em 0 0.55em 0; font-weight: bold; }
            h1 { font-size: 1.85em; border-bottom: 1px solid %5$s; padding-bottom: 0.3em; margin-top: 0.3em; }
            h2 { font-size: 1.4em; border-bottom: 1px solid %5$s; padding-bottom: 0.25em; }
            h3 { font-size: 1.18em; }
            h4 { font-size: 1.05em; }
            p { margin: 0.6em 0; }
            a { color: %6$s; text-decoration: none; }
            code { font-family: %7$s; font-size: 0.9em; background-color: %8$s; color: %9$s; padding: 0.08em 0.35em; border-radius: 4px; }
            pre { font-family: %7$s; font-size: 0.9em; background-color: %8$s; border: 1px solid %5$s; border-radius: 6px;
                  padding: 0.75em 1em; margin: 0 0 1em 0; line-height: 1.45; white-space: pre-wrap; word-wrap: break-word; }
            pre code { background-color: transparent; padding: 0; border-radius: 0; font-size: 1em; }
            div.codehead { text-align: right; font-size: 0.78em; margin: 0.9em 0 0.2em 0; }
            div.codehead a { color: %10$s; }
            table { border-collapse: collapse; margin: 1em 0; }
            th, td { border: 1px solid %5$s; padding: 0.35em 0.8em; vertical-align: top; text-align: left; }
            th { background-color: %8$s; font-weight: bold; }
            tr:nth-child(even) td { background-color: %11$s; }
            blockquote { margin: 1em 0; padding: 0.1em 1em; color: %10$s; border-left: 4px solid %6$s; }
            hr { border: 0; border-top: 1px solid %5$s; margin: 2em 0; height: 0; }
            img { max-width: 100%%; }
            ul, ol { margin: 0.5em 0; padding-left: 1.8em; }
            li { margin: 0.2em 0; }
            li p { margin: 0.25em 0; }
            span.task { font-family: %3$s; margin-right: 0.35em; }
            del { color: %10$s; }
            div.markdown-alert { margin: 1em 0; padding: 0.4em 1em; border-left: 4px solid %6$s; background-color: %8$s; }
            p.markdown-alert-title { font-weight: bold; margin: 0.2em 0; }
            div.markdown-alert-note { border-left-color: #3b82f6; }
            div.markdown-alert-tip { border-left-color: #22c55e; }
            div.markdown-alert-important { border-left-color: #a855f7; }
            div.markdown-alert-warning { border-left-color: #eab308; }
            div.markdown-alert-caution { border-left-color: #ef4444; }
            section.footnotes, div.footnotes { font-size: 0.9em; color: %10$s; border-top: 1px solid %5$s; margin-top: 3em; }
            span.find { background-color: #f5d76e; color: #1a1a1a; }
            span.find.current { background-color: %6$s; color: #ffffff; }
            """, bg, text, sans, base, border, accent, mono, surface, code, muted, zebra);
    }

    private static Color mix(Color a, Color b, double t) {
        return new Color((int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    private static String hex(Color c) { return String.format(Locale.ROOT, "#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue()); }
}

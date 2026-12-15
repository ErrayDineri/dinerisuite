package dinerisuite.ctf;

import dinerisuite.ui.Theme;
import dinerisuite.ui.Ui;

import javax.swing.*;
import javax.swing.text.*;
import java.awt.*;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A run's output: monospaced, following the end while it grows, with
 * anything that looks like a flag marked out and collected, and lines the
 * suite adds (the command, the exit code) set apart from what the tool
 * printed. Holds the last two million characters; older output is dropped.
 */
final class Console extends JTextPane {

    private static final int CAP = 2_000_000;
    /** How far back a new piece of output is searched for a flag it completes. */
    private static final int OVERLAP = 400;

    private final SimpleAttributeSet plain = new SimpleAttributeSet();
    private final SimpleAttributeSet note = new SimpleAttributeSet();
    private final SimpleAttributeSet error = new SimpleAttributeSet();
    private final SimpleAttributeSet typed = new SimpleAttributeSet();
    private final SimpleAttributeSet flag = new SimpleAttributeSet();
    private Pattern flagPattern;
    private final Set<String> flags = new LinkedHashSet<>();
    private Consumer<String> onFlag = f -> { };
    private int scannedTo;

    Console(Pattern flagPattern) {
        this.flagPattern = flagPattern;
        setEditable(false);
        setFont(Ui.MONO);
        setBackground(Theme.CONTENT);
        setForeground(Theme.TEXT);
        setMargin(new Insets(8, 10, 8, 10));
        StyleConstants.setForeground(plain, Theme.TEXT);
        StyleConstants.setForeground(note, Theme.MUTED);
        StyleConstants.setItalic(note, true);
        StyleConstants.setForeground(error, new Color(0xE0, 0x46, 0x5A));
        StyleConstants.setForeground(typed, Theme.CODE_PARAM);
        StyleConstants.setBold(typed, true);
        StyleConstants.setForeground(flag, Theme.ACCENT);
        StyleConstants.setBold(flag, true);
        StyleConstants.setBackground(flag, Theme.SURFACE);
        ((DefaultCaret) getCaret()).setUpdatePolicy(DefaultCaret.ALWAYS_UPDATE);
    }

    /** Be told of each new flag, once. */
    void onFlag(Consumer<String> c) { onFlag = c; }

    Set<String> flags() { return flags; }

    void setFlagPattern(Pattern p) { flagPattern = p; }

    /** What the tool printed. */
    void output(String text) { add(text, plain); scan(); }

    /** A line of the suite's own: what is being run, how it ended. */
    void note(String line) { lineStart(); add(line + "\n", note); }

    void error(String line) { lineStart(); add(line + "\n", error); }

    /** What was typed to the tool, shown where the tool would have echoed it. */
    void typed(String text) { add(text, typed); }

    void clearAll() {
        setText("");
        flags.clear();
        scannedTo = 0;
    }

    /** The output as text, for copying or saving. */
    String text() {
        try { return getDocument().getText(0, getDocument().getLength()); }
        catch (BadLocationException e) { return ""; }
    }

    private void lineStart() {
        Document d = getDocument();
        try {
            if (d.getLength() > 0 && !d.getText(d.getLength() - 1, 1).equals("\n")) add("\n", plain);
        } catch (BadLocationException ignored) { }
    }

    private void add(String text, AttributeSet style) {
        StyledDocument d = getStyledDocument();
        try {
            d.insertString(d.getLength(), text, style);
            int over = d.getLength() - CAP;
            if (over > 0) {
                d.remove(0, over);
                scannedTo = Math.max(0, scannedTo - over);
            }
        } catch (BadLocationException ignored) { }
    }

    /** Mark flags in what arrived since the last look, and a little before it, for a flag split between pieces. */
    private void scan() {
        if (flagPattern == null) return;
        StyledDocument d = getStyledDocument();
        int from = Math.max(0, scannedTo - OVERLAP), to = d.getLength();
        String s;
        try { s = d.getText(from, to - from); } catch (BadLocationException e) { return; }
        Matcher m = flagPattern.matcher(s);
        while (m.find()) {
            d.setCharacterAttributes(from + m.start(), m.end() - m.start(), flag, false);
            if (flags.add(m.group())) onFlag.accept(m.group());
        }
        scannedTo = to;
    }

    /** The flag pattern a setting gives, or the usual one when it is empty or not a pattern. */
    static Pattern flagPattern(String setting) {
        if (setting != null && !setting.isBlank()) {
            try { return Pattern.compile(setting.strip()); } catch (java.util.regex.PatternSyntaxException ignored) { }
        }
        return Pattern.compile(DEFAULT_FLAG);
    }

    /** Something{...}: an event's prefix, then braces around at least three printable characters (no spaces). */
    static final String DEFAULT_FLAG = "[A-Za-z0-9_]{2,16}\\{[\\x21-\\x7c\\x7e]{3,}\\}";
}

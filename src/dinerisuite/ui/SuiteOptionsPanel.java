package dinerisuite.ui;

import dinerisuite.core.Debug;
import dinerisuite.core.SuiteContext;

import javax.swing.*;
import java.awt.*;

/** Suite-wide communication and display options. */
public class SuiteOptionsPanel extends JPanel {

    public SuiteOptionsPanel(SuiteContext ctx) {
        super(new BorderLayout());
        OptionsPage page = new OptionsPage();

        JTextField connect = Ui.shortField(String.valueOf(ctx.settings().getInt("timeout.connect", 120)));
        JTextField read    = Ui.shortField(String.valueOf(ctx.settings().getInt("timeout.read", 120)));
        connect.addActionListener(e -> ctx.settings().setInt("timeout.connect", parse(connect, 120)));
        read.addActionListener(e -> ctx.settings().setInt("timeout.read", parse(read, 120)));
        page.section("timeouts (seconds)",
                OptionsPage.fieldRow("connect", connect, ""),
                OptionsPage.fieldRow("read", read, ""));

        JCheckBox unpack = Ui.check("unpack gzip / deflate in responses",
                ctx.settings().getBool("http.unpackGzip", true));
        unpack.addActionListener(e -> ctx.settings().setBool("http.unpackGzip", unpack.isSelected()));
        JCheckBox allowRemote = Ui.check("allow the renderer to make HTTP requests (for images, etc.)",
                ctx.settings().getBool("render.allowHttp", false));
        allowRemote.addActionListener(e -> ctx.settings().setBool("render.allowHttp", allowRemote.isSelected()));
        page.section("HTTP", unpack, allowRemote);

        // Display scale control.
        String follow = "Follow the desktop (" + Math.round(UiScale.detect() * 100) + "%)";
        String[] scales = {follow, "100%", "125%", "150%", "175%", "200%"};
        JComboBox<String> scaleCombo = Ui.combo(scales);
        int cur = (int) Math.round(UiScale.desired() * 100);
        scaleCombo.setSelectedItem(UiScale.hasSaved() ? cur + "%" : follow);
        scaleCombo.addActionListener(e -> {
            String v = String.valueOf(scaleCombo.getSelectedItem());
            try {
                StateIO.saveBeforeRestart(ctx);
                if (v.equals(follow)) UiScale.followDesktop(Main.launchArgs);
                else UiScale.changeTo(Double.parseDouble(v.replace("%", "")) / 100.0, Main.launchArgs);
            }
            catch (Exception ex) { Debug.log("scale change: " + ex); }
        });
        JTextArea scaleNote = Ui.note(
            "Scales the whole interface using real HiDPI rendering, so fonts, columns and "
            + "borders all grow together and stay crisp. By default it follows the desktop's "
            + "display scale, so the suite is the same size as your other apps; pick a size "
            + "to override it. Changing it restarts the app. You can also launch with "
            + "-Ddinerisuite.scale=2 (or 1.5, etc.).");
        scaleNote.setPreferredSize(new java.awt.Dimension(600, 60));

        // Theme control: like scale, a change relaunches so the whole interface
        // (including the colours the Ui constants cache) comes up consistent.
        JComboBox<String> themeCombo = Ui.combo(new String[]{"light", "dark", "system"});
        String themeNow = Theme.preference();
        themeCombo.setSelectedItem(themeNow);
        themeCombo.addActionListener(e -> {
            String want = (String) themeCombo.getSelectedItem();
            if (want == null || want.equals(themeNow)) return;
            ctx.settings().set("ui.theme", want);
            StateIO.saveBeforeRestart(ctx);
            if (UiScale.relaunchWith(UiScale.desired(), Main.launchArgs)) System.exit(0);
        });
        JTextArea themeNote = Ui.note("Switches between the light and dark palette, or \"system\" for the "
                + "colours of your desktop's colour scheme (KDE Plasma). "
                + "Changing it restarts the app so every panel comes up in the new theme.");
        themeNote.setMaximumSize(new java.awt.Dimension(600, themeNote.getPreferredSize().height));

        page.section("display",
                OptionsPage.labelRow("interface scale", scaleCombo),
                scaleNote,
                OptionsPage.labelRow("theme", themeCombo),
                themeNote);

        JTextArea about = Ui.note(
            "DineriSuite is an HTTP interception and testing suite.\n\n" +
            "To use the proxy: set your browser to use 127.0.0.1 port " + dinerisuite.proxy.ProxyListener.DEFAULT_PORT + " for HTTP and HTTPS, "
            + "then browse to http://dinerisuite/ and install the certificate authority so that "
            + "TLS traffic can be inspected.");
        about.setPreferredSize(new Dimension(600, 90));
        page.section("about", about);

        add(page, BorderLayout.CENTER);
    }

    private static int parse(JTextField f, int def) {
        try { return Integer.parseInt(f.getText().trim()); } catch (Exception e) { return def; }
    }
}

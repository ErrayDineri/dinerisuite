package dinerisuite.ctf;

import dinerisuite.core.Settings;
import dinerisuite.ui.Ui;
import dinerisuite.ui.settings.SettingsPage;

import javax.swing.*;

/** Settings > CTF: where the workspace is, and the defaults every tool can take. */
final class CtfSettingsPages {
    private CtfSettingsPages() {}

    static SettingsPage workspace(CtfWorkspace ws) {
        Settings s = ws.settings();
        SettingsPage p = new SettingsPage();
        JComponent[] folder = SettingsPage.path(s, CtfHome.SETTING, "", true, "Choose folder ...", 320);
        p.block("Workspace folder", SettingsPage.Kind.USER,
                "The CTF workspace: tools, environments, challenges, guides and wordlists. Empty means the ctf folder of DineriSuite's source, "
                + "~/projects/dinerisuite/ctf. Now: " + ws.home().root(),
                () -> s.set(CtfHome.SETTING, ""),
                SettingsPage.line(22, folder[0], 5, folder[1]));
        java.nio.file.Path uv = Uv.find();
        p.block("uv", SettingsPage.Kind.USER,
                "uv builds and changes the Python environments. It is looked for on PATH, then in ~/.local/bin and ~/.cargo/bin.",
                null,
                Ui.label(uv == null ? "Not found: install it from docs.astral.sh/uv." : "Found: " + uv));
        JTextField flag = SettingsPage.text(s, CtfWorkspace.FLAG_SETTING, "", 40);
        flag.setFont(Ui.MONO);
        p.block("Flag format", SettingsPage.Kind.USER,
                "A regular expression for the event's flags, such as CTF\\{[^}]+\\}. Consoles mark what matches; tools get it as {flag_format}. "
                + "Empty: anything shaped like prefix{...}.",
                () -> s.set(CtfWorkspace.FLAG_SETTING, ""),
                flag);
        return p;
    }

    static SettingsPage defaults(CtfWorkspace ws) {
        Settings s = ws.settings();
        SettingsPage p = new SettingsPage();
        JComponent[] wordlist = SettingsPage.path(s, CtfWorkspace.WORDLIST_SETTING, "{ctf}/wordlists/rockyou.txt", false, "Choose file ...", 320);
        p.block("Wordlist", SettingsPage.Kind.USER,
                "The wordlist cracking tools start from ({wordlist} in a tool's entry). {ctf} stands for the workspace folder.",
                () -> s.set(CtfWorkspace.WORDLIST_SETTING, "{ctf}/wordlists/rockyou.txt"),
                SettingsPage.line(22, wordlist[0], 5, wordlist[1]));
        p.block("Timeout and threads", SettingsPage.Kind.USER,
                "What tools that take them get as {timeout} (seconds) and {threads}.",
                () -> { s.set(CtfWorkspace.TIMEOUT_SETTING, "60"); s.set(CtfWorkspace.THREADS_SETTING, String.valueOf(Runtime.getRuntime().availableProcessors())); },
                SettingsPage.labelled("Timeout:", SettingsPage.number(s, CtfWorkspace.TIMEOUT_SETTING, 60, 6)),
                SettingsPage.labelled("Threads:", SettingsPage.number(s, CtfWorkspace.THREADS_SETTING, Runtime.getRuntime().availableProcessors(), 6)));
        JButton forget = Ui.button("Forget remembered forms", "Every tool's form starts empty again; presets are kept");
        forget.addActionListener(e -> {
            if (JOptionPane.showConfirmDialog(forget, "Forget what was typed into every tool's form, in every challenge?\nSaved presets are kept.",
                    "Forget remembered forms", JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) ws.memory().forgetAll();
        });
        p.block("Remembered forms and presets", SettingsPage.Kind.USER,
                "Each tool's form is remembered per challenge, and as its last values anywhere, in ~/.dinerisuite/ctf/forms.properties. "
                + "Presets you save are in presets.properties next to it; presets a tool ships are in its catalogue entry.",
                null,
                forget);
        return p;
    }
}

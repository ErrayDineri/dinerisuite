package dinerisuite.ui;

import dinerisuite.testkit.Expect;
import dinerisuite.testkit.Harness;

import java.awt.Color;

/** The "system" theme: reading a KDE colour scheme and laying it over the palette. */
public final class DesktopColorsTest {

    private static final String SCHEME = String.join("\n",
            "[Colors:Header]", "BackgroundNormal=18,22,30",
            "[Colors:Header][Inactive]", "BackgroundNormal=1,2,3",
            "[Colors:Selection]", "BackgroundNormal=109,76,240",
            "[Colors:View]", "BackgroundNormal=13,16,22", "BackgroundAlternate=19,23,31",
            "DecorationFocus=0,229,255", "ForegroundNormal=226,240,250", "ForegroundInactive=150,150,150",
            "ForegroundNormal2=not,a,colour",
            "[Colors:Window]", "BackgroundNormal=18,22,30", "BackgroundAlternate=24,29,39",
            "[General]", "ColorScheme=NeoGlass");

    public void run() {
        Harness.suite("desktop colours");

        Harness.test("a kdeglobals colour scheme is read by group", () -> {
            DesktopColors d = DesktopColors.parse(SCHEME);
            Expect.equal(d.get("View", "BackgroundNormal", null), new Color(13, 16, 22), "the view background");
            Expect.equal(d.get("Header", "BackgroundNormal", null), new Color(18, 22, 30), "the active header, not its [Inactive] variant");
            Expect.isFalse(d.has("View", "ForegroundNormal2"), "a value that is no colour is skipped");
            Expect.isFalse(d.has("General", "ColorScheme"), "groups other than colours are skipped");
            Expect.isTrue(d.isDark(), "a navy window background is a dark scheme");
            Expect.isFalse(DesktopColors.parse("[Colors:Window]\nBackgroundNormal=239,240,241").isDark(), "Breeze light is light");
        });

        Harness.test("the system theme takes the desktop's colours", () -> {
            DesktopColors d = DesktopColors.parse(SCHEME);
            try {
                Theme.configure(d.isDark());
                Theme.applyDesktop(d);
                Expect.equal(Theme.BG, new Color(18, 22, 30), "the page is the window background");
                Expect.equal(Theme.CONTENT, new Color(13, 16, 22), "tables and editors are the view background");
                Expect.equal(Theme.TEXT, new Color(226, 240, 250), "text is the view's text");
                Expect.equal(Theme.ACCENT, new Color(109, 76, 240), "the accent is the selection colour");
                Expect.equal(Theme.CONTROL, Theme.ACCENT, "switched-on controls carry white marks, so they use it too");
                Expect.isTrue(DesktopColors.luminance(Theme.ACCENT_LIGHT) < 0.45,
                        "a selected row stays dark enough for the light text on it");
            } finally {
                Theme.configure(false);
            }
        });
    }
}

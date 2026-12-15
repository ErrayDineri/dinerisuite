package dinerisuite.ui;

import dinerisuite.testkit.Expect;
import dinerisuite.testkit.Harness;

import java.nio.file.Files;
import java.nio.file.Path;

/** The interface scale: reading the desktop's, and replacing a scale on a relaunch's command line. */
public final class UiScaleTest {

    public void run() {
        Harness.suite("interface scale");

        Harness.test("KWin's scale for X11 apps is read from its [Xwayland] section only", () -> {
            try {
                Path rc = Files.createTempFile("kwinrc", "");
                Files.writeString(rc, "[Plugins]\nScale=9\n\n[Xwayland]\nScale=1.45\n\n[Other]\nScale=3\n");
                Expect.isTrue(UiScale.xwaylandScale(rc) == 1.45, "1.45 from [Xwayland]");
                Files.writeString(rc, "[Compositing]\nBackend=OpenGL\n");
                Expect.isTrue(UiScale.xwaylandScale(rc) == 0, "none when the section is missing");
                Expect.isTrue(UiScale.xwaylandScale(rc.resolveSibling("no-such-kwinrc")) == 0, "none without the file");
            } catch (java.io.IOException e) { throw new RuntimeException(e); }
        });

        Harness.test("a relaunch recognises the scale options it must replace", () -> {
            for (String o : new String[] { "-Dsun.java2d.uiScale=1.75", "-Ddinerisuite.scaled=1.75",
                    "-D" + UiScale.SOURCE + "=desktop", "-Dprism.allowhidpi=false" })
                Expect.isTrue(UiScale.isScaleOption(o), o + " is a scale option");
            for (String o : new String[] { "-Xmx4g", "-jar", "-Ddinerisuite.scale=2", "-XX:+UseG1GC" })
                Expect.isTrue(!UiScale.isScaleOption(o), o + " is left alone");
        });
    }
}

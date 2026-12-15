package dinerisuite.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.prefs.Preferences;

/**
 * Interface scaling via Java's real HiDPI mechanism (sun.java2d.uiScale).
 *
 * That property scales the entire Swing rendering uniformly: fonts, column
 * widths, borders and all coordinates, and it stays crisp. It can only be set
 * at JVM startup, so changing scale relaunches the app. This is why scaling
 * "just works" here instead of leaving fixed pixel sizes behind.
 */
public final class UiScale {
    private UiScale() {}

    private static final String PREF_NODE = "dinerisuite.v1";
    private static final String PREF_KEY = "ui.scale";
    public static final double MIN = 0.75, MAX = 3.0;
    /**
     * Where the running scale came from, as run.sh or a relaunch tells it:
     * "desktop" (the desktop's own scale), "saved" (chosen in the app),
     * "flag" or "explicit" (given for this launch).
     */
    public static final String SOURCE = "dinerisuite.scaleSource";

    /**
     * The scale to use: the launch flag, else the saved preference, else a
     * default detected from the screen.
     */
    public static double desired() {
        String flag = System.getProperty("dinerisuite.scale");
        if (flag != null) {
            try { return clamp(Double.parseDouble(flag.trim())); } catch (Exception ignored) {}
        }
        try {
            String saved = Preferences.userRoot().node(PREF_NODE).get(PREF_KEY, null);
            if (saved != null) return clamp(Double.parseDouble(saved));
        } catch (Exception ignored) {}
        return detect();
    }

    /**
     * The scale the desktop asks applications to draw at, so the suite looks
     * the same size as every other app; 0 when the desktop does not say.
     *
     * <p>KDE Plasma on Wayland keeps it as the scale X11 applications draw at
     * themselves ({@code kwinrc [Xwayland] Scale}): Java runs under XWayland,
     * so that is exactly the number meant for it, and it is the exact value
     * (1.45), not a rounded DPI. Other desktops publish their text DPI over
     * XSETTINGS (96 is 100%).
     */
    public static double desktop() {
        if (dinerisuite.core.Os.MAC || dinerisuite.core.Os.WINDOWS) return 0;
        String config = System.getenv("XDG_CONFIG_HOME");
        java.nio.file.Path kwinrc = (config == null || config.isBlank()
                ? java.nio.file.Path.of(System.getProperty("user.home"), ".config") : java.nio.file.Path.of(config)).resolve("kwinrc");
        double kde = xwaylandScale(kwinrc);
        if (kde > 0) return kde;
        try {
            Object dpi = java.awt.Toolkit.getDefaultToolkit().getDesktopProperty("gnome.Xft/DPI");
            if (dpi instanceof Integer i && i > 0) return Math.round(i / 1024.0 / 96.0 * 20) / 20.0;
        } catch (Exception ignored) { }
        return 0;
    }

    /** KWin's scale for X11 applications, from its config file; 0 when it has none. */
    static double xwaylandScale(java.nio.file.Path kwinrc) {
        try {
            String section = "";
            for (String line : java.nio.file.Files.readAllLines(kwinrc)) {
                String t = line.strip();
                if (t.startsWith("[")) section = t;
                else if (section.equals("[Xwayland]") && t.startsWith("Scale=")) return Double.parseDouble(t.substring(6).strip());
            }
        } catch (Exception ignored) { }
        return 0;
    }

    /**
     * A sensible scale for this display, used when none was chosen: the
     * desktop's own scale when it has one, else a guess from the screen.
     *
     * <p>Defaulting to 1.0 made the interface unusably small on a high-density
     * screen, which is the common case now. Java cannot be relied on to tell us
     * the display is high-density: on a 4K panel under X11 it frequently reports
     * 96 DPI and a transform scale of 1.0, so there is nothing to key off except
     * the pixel dimensions themselves.
     *
     * <p>Only the three scales the view menu offers are returned, so the menu
     * always shows the current state accurately. A saved preference always
     * overrides this, so choosing a scale once makes the choice stick.
     */
    public static double detect() {
        // macOS scales for the display itself (Retina), and takes no fractional scale from Java.
        if (dinerisuite.core.Os.MAC) return 1.0;
        try {
            java.awt.GraphicsConfiguration gc = java.awt.GraphicsEnvironment
                    .getLocalGraphicsEnvironment().getDefaultScreenDevice()
                    .getDefaultConfiguration();
            // When the platform already scales for us, do not scale twice.
            double already = gc.getDefaultTransform().getScaleX();
            if (already >= 1.5) return 1.0;
            double d = desktop();
            if (d > 0) return clamp(d);

            java.awt.Rectangle b = gc.getBounds();
            int w = b.width, h = b.height;
            if (w >= 3200 || h >= 1800) return 2.0;    // 4K and above
            if (w >= 2400 || h >= 1350) return 1.5;    // 2.5K class
            return 1.0;
        } catch (Exception e) {
            return 1.0;   // headless or an unusual display: do not guess
        }
    }

    /** The scale this JVM runs at, or 0 when none was applied. */
    public static double appliedScale() {
        for (String k : new String[] { "dinerisuite.scaled", "sun.java2d.uiScale" }) {
            String v = System.getProperty(k);
            if (v != null) try { return Double.parseDouble(v.trim()); } catch (NumberFormatException ignored) { }
        }
        return 0;
    }

    /** Forget a scale chosen in the app and start again at the desktop's. */
    public static void followDesktop(String[] args) {
        clearSaved();
        if (relaunchWith(desired(), args)) System.exit(0);
    }

    /** Whether the JVM is already running with the scale applied. */
    public static boolean applied() {
        return System.getProperty("dinerisuite.scaled") != null
            || System.getProperty("sun.java2d.uiScale") != null;
    }

    static double clamp(double v) { return Math.max(MIN, Math.min(MAX, v)); }

    /** Whether a scale has been chosen by hand, rather than left to the display. */
    public static boolean hasSaved() {
        try { return Preferences.userRoot().node(PREF_NODE).get(PREF_KEY, null) != null; } catch (Exception e) { return false; }
    }

    /** Forget a scale chosen by hand, so the next start fits the display again. */
    public static void clearSaved() {
        try { Preferences p = Preferences.userRoot().node(PREF_NODE); p.remove(PREF_KEY); p.flush(); } catch (Exception ignored) {}
    }

    private static void save(double v) {
        try { Preferences.userRoot().node(PREF_NODE).put(PREF_KEY, String.valueOf(v)); }
        catch (Exception ignored) {}
    }

    /**
     * Relaunch this application in a fresh JVM with the given scale applied,
     * then exit the current one. Called at startup (when a non-default scale is
     * saved) and whenever the user changes scale from the UI.
     *
     * @return true if a relaunch was started (caller should return/stop).
     */
    public static boolean relaunchWith(double scale, String[] args) {
        double s = clamp(scale);
        // Re-exec the exact command that launched this process, whether that was
        // "java -jar ...", a jpackage launcher, or an AppImage, and inject the
        // scale through JAVA_TOOL_OPTIONS, which every JVM reads at start-up no
        // matter how it was launched. Reconstructing a "java -cp ..." line (the
        // old approach) only worked from a plain jar; inside a self-contained app
        // it failed silently and the UI came up unscaled.
        try {
            ProcessHandle.Info info = ProcessHandle.current().info();
            List<String> cmd = new ArrayList<>();
            // Windows tells a process its program but not its arguments, which is all a
            // packaged launcher needs; a plain java started by hand is rebuilt below.
            boolean bareJava = info.arguments().isEmpty() && info.command().map(c -> {
                String n = new java.io.File(c).getName().toLowerCase(java.util.Locale.ROOT);
                return n.equals("java.exe") || n.equals("javaw.exe") || n.equals("java");
            }).orElse(false);
            if (info.command().isPresent() && !bareJava) {
                cmd.add(info.command().get());
                info.arguments().ifPresent(a -> java.util.Collections.addAll(cmd, a));
            } else {
                // Fallback for platforms that hide the command line: rebuild a
                // java invocation from the classpath.
                cmd.add(System.getProperty("java.home") + java.io.File.separator
                        + "bin" + java.io.File.separator + "java");
                cmd.add("-cp");
                cmd.add(System.getProperty("java.class.path"));
                cmd.add("dinerisuite.ui.Main");
                if (args != null) java.util.Collections.addAll(cmd, args);
            }
            // The packaged Windows launcher is handed the project it was opened with again.
            if (dinerisuite.core.Os.WINDOWS && info.arguments().isEmpty() && !bareJava && args != null) java.util.Collections.addAll(cmd, args);
            // The scale, and where it came from (so the next start knows whether a
            // scale chosen in the app should replace the desktop's).
            // On a Mac the scale is applied to the font size instead (Theme.baseFontSize).
            String source = System.getProperty("dinerisuite.scale") != null ? "flag" : hasSaved() ? "saved" : "desktop";
            List<String> scaleOpts = new ArrayList<>();
            if (Math.abs(s - 1.0) > 0.001 && !dinerisuite.core.Os.MAC) scaleOpts.add("-Dsun.java2d.uiScale=" + s);
            scaleOpts.add("-Ddinerisuite.scaled=" + s);
            scaleOpts.add("-D" + SOURCE + "=" + source);
            // The command being reused may already carry a scale (run.sh passes the
            // desktop's): a -D on the command line beats JAVA_TOOL_OPTIONS, so the old
            // one would win and the new scale never apply. Take them out, and put the
            // new ones in their place when the command is java itself.
            cmd.removeIf(UiScale::isScaleOption);
            String exe = new java.io.File(cmd.get(0)).getName().toLowerCase(java.util.Locale.ROOT);
            boolean java = exe.equals("java") || exe.equals("java.exe") || exe.equals("javaw.exe");
            if (java) cmd.addAll(1, scaleOpts);
            ProcessBuilder pb = new ProcessBuilder(cmd).inheritIO();
            String prior = pb.environment().get("JAVA_TOOL_OPTIONS");
            List<String> tool = new ArrayList<>();
            if (prior != null) for (String o : prior.trim().split("\\s+")) if (!o.isEmpty() && !isScaleOption(o)) tool.add(o);
            // A packaged launcher (AppImage, jpackage) takes no -D of its own: there the scale goes through JAVA_TOOL_OPTIONS.
            if (!java) tool.addAll(scaleOpts);
            // The memory limit too, for a launcher that cannot read it itself (the macOS app).
            int mb = dinerisuite.core.Launch.memoryFileMb();
            if (mb > 0) tool.add("-Xmx" + mb + "m");
            if (tool.isEmpty()) pb.environment().remove("JAVA_TOOL_OPTIONS");
            else pb.environment().put("JAVA_TOOL_OPTIONS", String.join(" ", tool));
            pb.start();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Whether a JVM option sets the scale (or the old JavaFX scale workaround). */
    static boolean isScaleOption(String o) {
        return o.startsWith("-Dsun.java2d.uiScale=") || o.startsWith("-Ddinerisuite.scaled=")
                || o.startsWith("-D" + SOURCE + "=") || o.startsWith("-Dprism.allowhidpi=");
    }

    /** Save a new scale and relaunch to apply it. */
    public static void changeTo(double scale, String[] args) {
        double s = clamp(scale);
        save(s);
        if (relaunchWith(s, args)) System.exit(0);
    }

    // Kept for call-site compatibility; the JVM now does all scaling, so these
    // are no-ops and fonts stay at their base sizes.
    public static void installDefaults() {}
    public static void rescaleFonts() {}
    public static double factor() { return 1.0; }
    public static int px(int base) { return base; }
    public static java.awt.Font font(String family, int style, int baseSize) {
        return new java.awt.Font(family, style, baseSize);
    }
}

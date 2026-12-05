package dinerisuite.ui;

import java.awt.Color;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * The desktop's own colour scheme, for the "system" theme. KDE Plasma keeps
 * the active scheme in {@code kdeglobals} as {@code [Colors:Window]},
 * {@code [Colors:View]} and similar groups of {@code r,g,b} values; this
 * reads them so the suite can take the same colours as every other window.
 */
final class DesktopColors {
    private final Map<String, Color> colors;

    private DesktopColors(Map<String, Color> colors) { this.colors = colors; }

    /** The scheme the desktop uses now, or null when it publishes none. */
    static DesktopColors read() {
        String xdg = System.getenv("XDG_CONFIG_HOME");
        Path dir = xdg != null && !xdg.isBlank() ? Path.of(xdg) : Path.of(System.getProperty("user.home"), ".config");
        try {
            DesktopColors c = parse(Files.readString(dir.resolve("kdeglobals"), StandardCharsets.UTF_8));
            return c.has("Window", "BackgroundNormal") && c.has("View", "BackgroundNormal")
                    && c.has("View", "ForegroundNormal") ? c : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Parse the colour groups of a {@code kdeglobals} file. */
    static DesktopColors parse(String ini) {
        Map<String, Color> out = new HashMap<>();
        String group = null;
        for (String raw : ini.split("\\R")) {
            String line = raw.trim();
            if (line.startsWith("[")) {
                // "[Colors:Header][Inactive]" is a variant this does not use.
                group = line.startsWith("[Colors:") && line.indexOf(']') == line.length() - 1
                        ? line.substring(8, line.length() - 1) : null;
                continue;
            }
            int eq = line.indexOf('=');
            if (group == null || eq < 0) continue;
            Color c = color(line.substring(eq + 1));
            if (c != null) out.put(group + "." + line.substring(0, eq).trim(), c);
        }
        return new DesktopColors(out);
    }

    private static Color color(String v) {
        String[] p = v.trim().split(",");
        if (p.length < 3) return null;
        try {
            int r = Integer.parseInt(p[0].trim()), g = Integer.parseInt(p[1].trim()), b = Integer.parseInt(p[2].trim());
            if ((r | g | b) < 0 || r > 255 || g > 255 || b > 255) return null;
            return new Color(r, g, b);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    boolean has(String group, String key) { return colors.containsKey(group + "." + key); }

    /** A colour of the scheme, falling back to {@code fallback} when the scheme leaves it out. */
    Color get(String group, String key, Color fallback) {
        Color c = colors.get(group + "." + key);
        return c != null ? c : fallback;
    }

    /** Whether the scheme is a dark one: its window background is darker than mid grey. */
    boolean isDark() {
        return luminance(get("Window", "BackgroundNormal", Color.WHITE)) < 0.5;
    }

    static double luminance(Color c) {
        return (0.2126 * c.getRed() + 0.7152 * c.getGreen() + 0.0722 * c.getBlue()) / 255.0;
    }

    /** {@code a} moved {@code t} of the way towards {@code b}. */
    static Color mix(Color a, Color b, double t) {
        return new Color(
                (int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }
}

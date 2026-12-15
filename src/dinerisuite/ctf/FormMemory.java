package dinerisuite.ctf;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * What was typed into the tools' forms, kept between runs, and the presets
 * saved from them. Both live outside the workspace (whose files are in git),
 * in the suite's own folder: {@code forms.properties} and
 * {@code presets.properties}.
 *
 * <p>A form is remembered per tool and per place: the challenge it ran in
 * (its path inside the workspace), and also as the tool's last values
 * anywhere, which a challenge the tool has not been used in starts from. So
 * one challenge's numbers do not turn up in the next one's form, while a
 * wordlist chosen once stays chosen.
 */
final class FormMemory {

    /** The place a tool's last values anywhere are kept under. */
    static final String ANYWHERE = "*";
    /** The field the "More arguments" line is kept under. */
    static final String EXTRA = "__extra";

    private final Path forms, presets;

    FormMemory(Path folder) {
        this.forms = folder.resolve("forms.properties");
        this.presets = folder.resolve("presets.properties");
    }

    // ---- remembered values ----

    /**
     * A tool's remembered values for a place: what it last had there, else
     * its last values anywhere; empty when it has never run.
     */
    Map<String, String> recall(String tool, String place) {
        Properties p = load(forms);
        Map<String, String> here = section(p, tool, place);
        return here.isEmpty() ? section(p, tool, ANYWHERE) : here;
    }

    /** Remember a tool's values for a place, and as its last values anywhere. */
    void remember(String tool, String place, Map<String, String> values) {
        Properties p = load(forms);
        for (String pl : place.equals(ANYWHERE) ? List.of(ANYWHERE) : List.of(place, ANYWHERE)) put(p, tool, pl, values);
        save(forms, p, "DineriSuite: what was typed into each CTF tool's form, by tool and challenge");
    }

    /** Forget every remembered form. */
    void forgetAll() {
        save(forms, new Properties(), "DineriSuite: what was typed into each CTF tool's form, by tool and challenge");
    }

    // ---- presets saved from a form ----

    /** The names of a tool's saved presets, sorted. */
    List<String> presets(String tool) {
        Properties p = load(presets);
        TreeSet<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        String prefix = escape(tool) + "|";
        for (String k : p.stringPropertyNames()) {
            if (!k.startsWith(prefix)) continue;
            String rest = k.substring(prefix.length());
            int bar = rest.indexOf('|');
            if (bar > 0) names.add(unescape(rest.substring(0, bar)));
        }
        return List.copyOf(names);
    }

    Map<String, String> preset(String tool, String name) { return section(load(presets), tool, name); }

    void savePreset(String tool, String name, Map<String, String> values) {
        Properties p = load(presets);
        put(p, tool, name, values);
        save(presets, p, "DineriSuite: presets saved from CTF tools' forms");
    }

    void deletePreset(String tool, String name) {
        Properties p = load(presets);
        put(p, tool, name, Map.of());
        save(presets, p, "DineriSuite: presets saved from CTF tools' forms");
    }

    // ---- the store ----

    /** Keys are tool|place|field, each part escaped so a | inside one cannot be taken for a separator. */
    private static String key(String tool, String place, String field) {
        return escape(tool) + "|" + escape(place) + "|" + escape(field);
    }

    private static Map<String, String> section(Properties p, String tool, String place) {
        Map<String, String> out = new LinkedHashMap<>();
        String prefix = escape(tool) + "|" + escape(place) + "|";
        for (String k : new TreeSet<>(p.stringPropertyNames())) {
            if (k.startsWith(prefix)) out.put(unescape(k.substring(prefix.length())), p.getProperty(k));
        }
        return out;
    }

    /** Replace a section: its old fields go, the given ones are written. */
    private static void put(Properties p, String tool, String place, Map<String, String> values) {
        String prefix = escape(tool) + "|" + escape(place) + "|";
        p.stringPropertyNames().stream().filter(k -> k.startsWith(prefix)).toList().forEach(p::remove);
        for (Map.Entry<String, String> e : values.entrySet()) {
            if (e.getValue() != null) p.setProperty(key(tool, place, e.getKey()), e.getValue());
        }
    }

    private static String escape(String s) { return s.replace("%", "%25").replace("|", "%7C"); }

    private static String unescape(String s) { return s.replace("%7C", "|").replace("%25", "%"); }

    private static Properties load(Path file) {
        Properties p = new Properties();
        if (!Files.isRegularFile(file)) return p;
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { p.load(r); }
        catch (IOException ignored) { }
        return p;
    }

    /** Write through a temporary file and a rename, so a crash never leaves half a file. */
    private static void save(Path file, Properties p, String comment) {
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) { p.store(w, comment); }
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ignored) { }
    }
}

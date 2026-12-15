package dinerisuite.ctf;

import dinerisuite.core.Category;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The workspace's challenges: one folder each under
 * {@code challenges/<category>/<event>-<name>/}, with its untouched files in
 * {@code files/}, what came out of them in {@code output/}, solve scripts,
 * and a write-up. What a challenge's write-up states in its header lines
 * ({@code **Flag:**}, {@code **Event:**}, {@code **Tags:**}) is read back.
 */
public final class Challenges {
    private Challenges() {}

    public enum Status { SOLVED, UNSOLVED, UNKNOWN }

    /**
     * One challenge.
     *
     * @param writeup its write-up (WRITEUP.md, else README.md, else another Markdown file), or null
     * @param flag    the flag its write-up gives, or empty
     */
    public record Challenge(Category category, String name, Path dir, Path writeup, String flag, String event,
                            String tags, Status status, List<Path> solvers, int fileCount, long modified) {
        public Path files() { return dir.resolve("files"); }
        public Path output() { return dir.resolve("output"); }
    }

    public static List<Challenge> list(CtfHome home) {
        List<Challenge> out = new ArrayList<>();
        if (!Files.isDirectory(home.challenges())) return out;
        try (Stream<Path> cats = Files.list(home.challenges())) {
            for (Path cat : cats.filter(Files::isDirectory).sorted().toList()) {
                Category c = Category.named(cat.getFileName().toString());
                if (c == null) continue;
                try (Stream<Path> chs = Files.list(cat)) {
                    for (Path ch : chs.filter(Files::isDirectory).sorted().toList()) out.add(read(c, ch));
                }
            }
        } catch (IOException | java.io.UncheckedIOException ignored) { }
        out.sort((a, b) -> Long.compare(b.modified(), a.modified()));
        return out;
    }

    private static final Pattern FLAG = Pattern.compile("(?im)^\\*\\*Flag:\\*\\*\\s*`([^`]*)`(.*)$");
    private static final Pattern EVENT = Pattern.compile("(?i)\\*\\*Event:\\*\\*\\s*([^\\n·*]+)");
    private static final Pattern TAGS = Pattern.compile("(?i)\\*\\*Tags:\\*\\*\\s*([^\\n]+)");

    static Challenge read(Category c, Path dir) {
        Path doc = null;
        for (String n : List.of("WRITEUP.md", "README.md")) if (Files.isRegularFile(dir.resolve(n))) { doc = dir.resolve(n); break; }
        List<Path> solvers = new ArrayList<>();
        Path otherMd = null;
        try (Stream<Path> s = Files.list(dir)) {
            for (Path f : s.sorted().toList()) {
                String n = f.getFileName().toString();
                if (!Files.isRegularFile(f)) continue;
                if (n.startsWith("solve") && n.endsWith(".py")) solvers.add(f);
                if (otherMd == null && n.toLowerCase(Locale.ROOT).endsWith(".md")) otherMd = f;
            }
        } catch (IOException ignored) { }
        if (doc == null) doc = otherMd;

        String flag = "", event = "", tags = "";
        Status status = Status.UNKNOWN;
        if (doc != null) {
            String text;
            try { text = Files.readString(doc, StandardCharsets.UTF_8); } catch (IOException e) { text = ""; }
            Matcher m = FLAG.matcher(text);
            if (m.find()) {
                String f = m.group(1).strip(), rest = m.group(2).toLowerCase(Locale.ROOT);
                if (!f.isEmpty() && !f.equalsIgnoreCase("TODO") && !rest.contains("unsolved")) { flag = f; status = Status.SOLVED; }
                else status = Status.UNSOLVED;
            }
            if (status == Status.UNKNOWN && text.toLowerCase(Locale.ROOT).contains("unsolved")) status = Status.UNSOLVED;
            m = EVENT.matcher(text);
            if (m.find() && !m.group(1).strip().equalsIgnoreCase("TODO")) event = m.group(1).strip();
            m = TAGS.matcher(text);
            if (m.find()) tags = m.group(1).replaceAll("\\s*\\(.*$", "").replace("**", "").strip();
            if (tags.equalsIgnoreCase("TODO")) tags = "";
        }
        int files = 0;
        try (Stream<Path> s = Files.walk(dir.resolve("files"))) { files = (int) s.filter(Files::isRegularFile).count(); }
        catch (IOException | java.io.UncheckedIOException ignored) { }
        long modified = newest(dir);
        return new Challenge(c, dir.getFileName().toString(), dir, doc, flag, event, tags, status, List.copyOf(solvers), files, modified);
    }

    /** The newest change in a challenge's folder and its top-level files: what was worked on last. */
    private static long newest(Path dir) {
        long t = 0;
        try (Stream<Path> s = Files.list(dir)) {
            for (Path f : s.toList()) t = Math.max(t, Files.getLastModifiedTime(f).toMillis());
            t = Math.max(t, Files.getLastModifiedTime(dir).toMillis());
        } catch (IOException | java.io.UncheckedIOException ignored) { }
        return t;
    }
}

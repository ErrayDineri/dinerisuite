package dinerisuite.ctf;

import dinerisuite.core.Category;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * The workspace's readable documents: the guide's chapters, and the READMEs
 * that explain the workspace itself. A chapter belongs to a category when
 * its file is named for it: {@code 01-forensics.md} is Forensics'.
 */
public final class Guides {
    private Guides() {}

    /** One document: where it is, its title (its first heading), and which list it sits in. */
    public record Doc(Path file, String title, String group) { }

    public static List<Doc> list(CtfHome home) {
        List<Doc> out = new ArrayList<>();
        if (Files.isDirectory(home.guide())) {
            try (Stream<Path> s = Files.list(home.guide())) {
                for (Path f : s.filter(Guides::isMarkdown).sorted().toList()) out.add(new Doc(f, titleOf(f), "Guide"));
            } catch (IOException ignored) { }
        }
        Path tools = home.guide().resolve("tools");
        if (Files.isDirectory(tools)) {
            try (Stream<Path> s = Files.list(tools)) {
                for (Path f : s.filter(Guides::isMarkdown).sorted().toList()) out.add(new Doc(f, titleOf(f), "Tools"));
            } catch (IOException ignored) { }
        }
        for (Path f : List.of(home.root().resolve("README.md"), home.catalog().resolve("README.md"), home.wordlists().resolve("README.md"))) {
            if (Files.isRegularFile(f)) out.add(new Doc(f, titleOf(f), "Workspace"));
        }
        return out;
    }

    /** A category's chapter, or null when it has none yet. */
    public static Path chapter(CtfHome home, Category c) {
        if (!Files.isDirectory(home.guide())) return null;
        String want = c.name().toLowerCase(Locale.ROOT);
        try (Stream<Path> s = Files.list(home.guide())) {
            for (Path f : s.filter(Guides::isMarkdown).sorted().toList()) {
                String stem = f.getFileName().toString().replaceFirst("(?i)\\.md$", "").toLowerCase(Locale.ROOT);
                if (stem.replaceFirst("^\\d+[-_ ]*", "").equals(want)) return f;
            }
        } catch (IOException ignored) { }
        return null;
    }

    /** Whether a document mentions {@code query}, ignoring case. */
    public static boolean mentions(Doc d, String query) {
        try { return Files.readString(d.file(), StandardCharsets.UTF_8).toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)); }
        catch (IOException e) { return false; }
    }

    /** A Markdown file's first heading, without its hashes; its name when it has none. */
    static String titleOf(Path f) {
        try (Stream<String> lines = Files.lines(f, StandardCharsets.UTF_8)) {
            for (String l : (Iterable<String>) lines.limit(40)::iterator) {
                if (l.startsWith("# ")) return l.substring(2).strip();
            }
        } catch (IOException | java.io.UncheckedIOException ignored) { }
        return f.getFileName().toString();
    }

    private static boolean isMarkdown(Path f) {
        return Files.isRegularFile(f) && f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".md");
    }
}

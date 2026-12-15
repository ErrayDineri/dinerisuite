package dinerisuite.core;

import java.util.List;
import java.util.Locale;

/**
 * The CTF categories the suite is laid out by. Each has a place on the
 * category rail at the left of the window and a tab strip of its own; a tool
 * names the categories it belongs to through {@link ToolModule#categories()}.
 * A category no tool has joined yet shows a page with what it is for and the
 * tools planned for it.
 *
 * <p>The order here is the rail's order, top to bottom; {@link #bottom} ones
 * sit apart at the rail's foot.
 */
public enum Category {

    WEB("Web", false,
            "Intercept, map, scan and attack web applications.",
            List.of()),
    CRYPTO("Crypto", false,
            "Classical ciphers, broken modern crypto, encodings and hashes.",
            List.of("Classical cipher solver: Caesar, Vigenère, substitution, transposition",
                    "XOR analyser with key-length and key guessing",
                    "RSA toolkit: small exponent, common modulus, Wiener, factoring",
                    "Hash identifier and cracker",
                    "Frequency and index-of-coincidence analysis")),
    FORENSICS("Forensics", false,
            "Files, disk images, memory dumps and network captures.",
            List.of("File identifier and carver from magic bytes",
                    "Packet capture viewer with stream following",
                    "Metadata and EXIF reader",
                    "Disk image browser",
                    "String and artefact search through memory dumps")),
    REVERSE("Reverse", false,
            "Take binaries and bytecode apart to see what they do.",
            List.of("Binary overview: ELF and PE headers, sections, imports",
                    "Strings and entropy view",
                    "Disassembler",
                    "Java, .NET and Python bytecode decompilers",
                    "Hex editor with structure templates")),
    PWN("Pwn", false,
            "Exploit memory corruption and talk to remote services.",
            List.of("Protections summary (checksec)",
                    "Cyclic pattern generator and offset finder",
                    "ROP gadget finder",
                    "Shellcode library and assembler",
                    "Remote service console with scripting",
                    "Format string helper")),
    STEGO("Stego", false,
            "Find what is hidden inside images, audio and text.",
            List.of("Image bit-plane and colour channel viewer",
                    "Least-significant-bit extractor",
                    "Audio spectrogram",
                    "Whitespace and zero-width text decoder",
                    "Front end for common stego tools")),
    OSINT("OSINT", false,
            "Find people, places and accounts from open sources.",
            List.of("Username search across sites",
                    "Image reverse search and geolocation helpers",
                    "Domain, DNS and WHOIS lookups",
                    "Archived page snapshots",
                    "Board for leads and notes")),
    MISC("Misc", false,
            "Everything that fits nowhere else.",
            List.of("Esoteric language interpreters",
                    "QR code and barcode reader",
                    "Python and shell jail helpers",
                    "Scripting scratchpad")),
    UTILITIES("Utilities", true,
            "Tools every category reaches for.",
            List.of("Universal decoder chain",
                    "Hash calculator",
                    "Number base converter and bit operations",
                    "Flag finder for a chosen flag format",
                    "Notes and flag log"));

    private final String title;
    private final boolean bottom;
    private final String summary;
    private final List<String> planned;

    Category(String title, boolean bottom, String summary, List<String> planned) {
        this.title = title;
        this.bottom = bottom;
        this.summary = summary;
        this.planned = planned;
    }

    /** The name the rail and the menus show: "Web", "OSINT". */
    public String title() { return title; }

    /** Whether the rail puts it apart at its foot rather than with the others. */
    public boolean bottom() { return bottom; }

    /** One line on what the category is for. */
    public String summary() { return summary; }

    /** The tools planned for it, for the page it shows while it has none. */
    public List<String> planned() { return planned; }

    /**
     * A tool's list as the shell uses it: without nulls or repeats, in the
     * tool's order, and Web when nothing is left.
     */
    public static List<Category> clean(List<Category> given) {
        java.util.LinkedHashSet<Category> out = new java.util.LinkedHashSet<>();
        if (given != null) for (Category c : given) if (c != null) out.add(c);
        return out.isEmpty() ? List.of(WEB) : List.copyOf(out);
    }

    /** The category of this name, whatever its case, or null. */
    public static Category named(String name) {
        if (name == null) return null;
        String n = name.strip().toLowerCase(Locale.ROOT);
        for (Category c : values()) if (c.title.toLowerCase(Locale.ROOT).equals(n) || c.name().toLowerCase(Locale.ROOT).equals(n)) return c;
        return null;
    }
}

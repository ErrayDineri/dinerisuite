package dinerisuite.ctf;

import dinerisuite.core.Category;
import dinerisuite.testkit.Expect;
import dinerisuite.testkit.Harness;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** The CTF workspace: reading catalogue entries, finding tools, building their commands and running them. */
public final class CtfWorkspaceTest {

    private static Path workspace() throws Exception {
        Path root = Files.createTempDirectory("ctf-ws");
        Files.createDirectories(root.resolve("tools/catalog"));
        Files.createDirectories(root.resolve("tools/third-party/rsatool"));
        Files.createDirectories(root.resolve("envs/main/.venv/bin"));
        Files.createDirectories(root.resolve("challenges/crypto/ev-rsa/files"));
        Files.writeString(root.resolve("envs/main/pyproject.toml"), """
                [project]
                name = "ctf-main"
                description = "General"
                dependencies = [
                    "pwntools>=4.15",   # comment
                    "sympy",
                ]
                """);
        Files.writeString(root.resolve("envs/main/.python-version"), "3.12\n");
        Path py = root.resolve("envs/main/.venv/bin/python");
        Files.writeString(py, "#!/bin/sh\n");
        py.toFile().setExecutable(true);
        Files.writeString(root.resolve("tools/third-party/rsatool/rsa.py"), "print('rsa')\n");
        Files.writeString(root.resolve("tools/catalog/rsatool.toml"), """
                name = "RSA tool"
                category = ["crypto", "utilities"]
                description = "Attacks"
                path = "third-party/rsatool"
                run = "rsa.py"
                isolated = false
                workdir = "tool"
                args = ["--quiet"]

                [[input]]
                name = "n"
                label = "Modulus"
                type = "number"

                [[input]]
                name = "key"
                label = "Key"
                type = "file"
                flag = "-k"
                optional = true

                [[input]]
                name = "fmt"
                label = "Flag format"
                env = "FLAG_RE"
                optional = true

                [source]
                git = "https://example.invalid/rsatool"
                commit = "abc"
                """);
        Files.writeString(root.resolve("tools/triage.sh"), "echo triage \"$@\"\n");
        Files.writeString(root.resolve("tools/loose.py"), "print('loose')\n");
        Files.writeString(root.resolve("tools/README.md"), "not a tool\n");
        Files.writeString(root.resolve("tools/catalog/broken.toml"), "name = \"x\"\ncategory = \"astrology\"\npath = \"triage.sh\"\n");
        Files.writeString(root.resolve("challenges/crypto/ev-rsa/solve.py"), "print('flag{solved_it}')\n");
        return root;
    }

    private interface Body { void run() throws Exception; }

    /** A case whose body may throw: what it throws fails the case. */
    /** Whether some element carries the classes find and current: the search's current match. */
    private static boolean hasMarkedCurrent(org.w3c.dom.Document d) {
        org.w3c.dom.NodeList spans = d.getElementsByTagName("span");
        for (int i = 0; i < spans.getLength(); i++) {
            org.w3c.dom.Node c = spans.item(i).getAttributes().getNamedItem("class");
            org.w3c.dom.Node id = spans.item(i).getAttributes().getNamedItem("id");
            if (c != null && c.getNodeValue().contains("current") && id != null && id.getNodeValue().equals(GuideRender.FIND_ID + "1")) return true;
        }
        return false;
    }

    private static void test(String name, Body body) {
        Harness.test(name, () -> {
            try { body.run(); }
            catch (RuntimeException | Error e) { throw e; }
            catch (Exception e) { throw new RuntimeException(e); }
        });
    }

    public void run() {
        Harness.suite("ctf workspace");

        test("TOML: tables, arrays of tables, multi-line arrays, escapes and dotted keys", () -> {
            Map<String, Object> t = Toml.parse("""
                    # a comment
                    name = "a \\"b\\" \\u00e9"   # trailing comment
                    lit = 'C:\\path'
                    n = 1_000
                    on = true
                    list = [ "x", 'y',
                      "z", ]   # trailing comma
                    a.b = 2
                    [source]
                    git = "g"
                    [[input]]
                    name = "one"
                    [[input]]
                    name = "two"
                    """);
            Expect.equal(Toml.str(t, "name", ""), "a \"b\" \u00e9", "basic string escapes");
            Expect.equal(Toml.str(t, "lit", ""), "C:\\path", "literal string");
            Expect.equal(Toml.get(t, "n"), 1000L, "integer with underscores");
            Expect.isTrue(Toml.bool(t, "on", false), "boolean");
            Expect.isTrue(Toml.strings(t, "list").equals(List.of("x", "y", "z")), "array over lines");
            Expect.equal(Toml.get(t, "a.b"), 2L, "dotted key");
            Expect.equal(Toml.str(t, "source.git", ""), "g", "table");
            Expect.equal(Toml.tables(t, "input").size(), 2, "array of tables");
            Expect.equal(Toml.str(Toml.tables(t, "input").get(1), "name", ""), "two", "second table");
        });

        test("TOML: mistakes name their line", () -> {
            for (String bad : new String[] { "a = \"open", "a = 1\na = 2", "[t\n", "= 3", "a = [1, 2" }) {
                boolean threw = false;
                try { Toml.parse(bad); } catch (Toml.ParseException e) { threw = e.line >= 1; }
                Expect.isTrue(threw, "refused: " + bad.replace("\n", "\\n"));
            }
        });

        test("the catalogue, loose scripts and solve scripts are all found, and a bad entry is reported", () -> {
            CtfHome home = new CtfHome(workspace());
            ToolCatalog.Result r = ToolCatalog.scan(home);
            Map<String, ToolSpec> byId = new HashMap<>();
            for (ToolSpec t : r.tools()) byId.put(t.id(), t);
            Expect.isTrue(byId.containsKey("rsatool"), "the catalogue entry");
            Expect.isTrue(byId.containsKey("triage.sh"), "a shell script nobody describes");
            Expect.isTrue(byId.containsKey("loose.py"), "a Python script nobody describes");
            Expect.isTrue(!byId.containsKey("README.md"), "not a script");
            Expect.isTrue(byId.containsKey("challenges/crypto/ev-rsa/solve.py"), "a challenge's solve script");
            Expect.equal(r.problems().size(), 1, "one problem");
            Expect.isTrue(r.problems().get(0).contains("astrology"), "it names the unknown category: " + r.problems());

            ToolSpec rsa = byId.get("rsatool");
            Expect.isTrue(rsa.categories().equals(List.of(Category.CRYPTO, Category.UTILITIES)), "categories, home first");
            Expect.isTrue(rsa.kind() == ToolSpec.Kind.PYTHON && rsa.env().equals("main"), "Python in main by default");
            Expect.isTrue(!rsa.isolated() && rsa.inTool(), "isolated and workdir read");
            Expect.equal(rsa.inputs().size(), 3, "three inputs");
            Expect.equal(rsa.sourceGit(), "https://example.invalid/rsatool", "its source");

            ToolSpec loose = byId.get("loose.py");
            Expect.isTrue(loose.home() == Category.UTILITIES && loose.env().equals("main"), "a loose script is a utility in main");
            Expect.isTrue(byId.get("triage.sh").kind() == ToolSpec.Kind.SHELL, "bash for a .sh");

            ToolSpec solve = byId.get("challenges/crypto/ev-rsa/solve.py");
            Expect.isTrue(solve.home() == Category.CRYPTO && solve.inTool() && solve.isolated(), "a solver: its category, its folder, isolated");
            Expect.equal(r.in(Category.CRYPTO).size(), 2, "Crypto holds the RSA tool and the solver");
        });

        test("a command puts Python flags, fixed args, flagged, positional and environment inputs in order", () -> {
            CtfHome home = new CtfHome(workspace());
            ToolSpec rsa = null;
            for (ToolSpec t : ToolCatalog.scan(home).tools()) if (t.id().equals("rsatool")) rsa = t;
            Path key = Files.createTempFile("key", ".pem");
            Map<String, String> v = new HashMap<>(Map.of("n", "0x10001", "key", key.toString(), "fmt", "CTF\\{.*\\}"));
            ToolCommand.Launch l = ToolCommand.build(rsa, home, v, "--extra 'two words'", null);
            List<String> c = l.command();
            Expect.isTrue(c.get(0).endsWith("envs/main/.venv/bin/python"), "the environment's python: " + c);
            Expect.isTrue(c.subList(1, 3).equals(List.of("-u", rsa.entry().toString())), "unbuffered, not isolated: " + c);
            Expect.isTrue(c.subList(3, c.size()).equals(List.of("--quiet", "0x10001", "-k", key.toString(), "--extra", "two words")),
                    "args, then inputs, then the extra arguments: " + c);
            Expect.equal(l.environment().get("FLAG_RE"), "CTF\\{.*\\}", "an input passed as a variable");
            Expect.isTrue(l.environment().get("PATH").startsWith(home.root().resolve("envs/main/.venv/bin").toString()), "the env's bin first on PATH");
            Expect.equal(l.workdir(), rsa.folder(), "runs in its own folder");
            ToolSpec loose = null;
            for (ToolSpec t : ToolCatalog.scan(home).tools()) if (t.id().equals("loose.py")) loose = t;
            Expect.equal(ToolCommand.build(loose, home, Map.of(), "", null).workdir(), home.root().resolve("output"), "with no challenge, in ctf/output/");

            v.put("n", "twelve");
            boolean refused = false;
            try { ToolCommand.build(rsa, home, v, "", null); } catch (ToolCommand.Problem p) { refused = p.getMessage().contains("number"); }
            Expect.isTrue(refused, "a number that is not one is refused");
            v.remove("n");
            refused = false;
            try { ToolCommand.build(rsa, home, v, "", null); } catch (ToolCommand.Problem p) { refused = p.getMessage().contains("needed"); }
            Expect.isTrue(refused, "a required input left empty is refused");
        });

        test("a solve script runs isolated in its challenge, and a missing environment is explained", () -> {
            CtfHome home = new CtfHome(workspace());
            ToolSpec solve = null;
            for (ToolSpec t : ToolCatalog.scan(home).tools()) if (t.origin() == ToolSpec.Origin.SOLVER) solve = t;
            ToolCommand.Launch l = ToolCommand.build(solve, home, Map.of(), "", null);
            Expect.isTrue(l.command().subList(1, 3).equals(List.of("-u", "-I")), "-u -I: " + l.command());
            Expect.equal(l.workdir(), home.challenges().resolve("crypto/ev-rsa"), "in its challenge folder");

            ToolSpec other = new ToolSpec("x", "x", List.of(Category.MISC), "", solve.folder(), solve.entry(), ToolSpec.Kind.PYTHON,
                    "nothere", true, false, true, List.of(), List.of(), ToolSpec.Origin.CATALOG, null, "", "", ToolSpec.How.SCRIPT);
            boolean said = false;
            try { ToolCommand.build(other, home, Map.of(), "", null); } catch (ToolCommand.Problem p) { said = p.getMessage().contains("envs/nothere"); }
            Expect.isTrue(said, "names the missing environment");
        });

        test("switches, joined flags, {ctf} defaults, programs and package entries", () -> {
            Path root = workspace();
            Files.createDirectories(root.resolve("tools/third-party/pkgtool/src/pkg"));
            Files.writeString(root.resolve("tools/catalog/cracker.toml"), """
                    name = "cracker"
                    command = "sh"
                    env = "none"
                    [[input]]
                    name = "wordlist"
                    type = "file"
                    flag = "--wordlist="
                    default = "{ctf}/tools/triage.sh"
                    [[input]]
                    name = "show"
                    type = "switch"
                    flag = "--show"
                    [[input]]
                    name = "verbose"
                    type = "switch"
                    flag = "-v"
                    default = "true"
                    """);
            Files.writeString(root.resolve("tools/catalog/pkgtool.toml"), """
                    name = "Pkg tool"
                    path = "third-party/pkgtool"
                    entry = "pkg.main:run"
                    pythonpath = ["src"]
                    """);
            Files.writeString(root.resolve("tools/catalog/missing.toml"), """
                    name = "missing"
                    command = "no-such-program-dineri"
                    env = "none"
                    hint = "apt install it"
                    """);
            CtfHome home = new CtfHome(root);
            Map<String, ToolSpec> byId = new HashMap<>();
            for (ToolSpec t : ToolCatalog.scan(home).tools()) byId.put(t.id(), t);

            ToolCommand.Launch l = ToolCommand.build(byId.get("cracker"), home, Map.of("show", "true"), "", null);
            Expect.isTrue(l.command().get(0).endsWith("/sh"), "the program, found on PATH: " + l.command());
            Expect.isTrue(l.command().subList(1, l.command().size()).equals(List.of("--wordlist=" + root.resolve("tools/triage.sh"), "--show", "-v")),
                    "joined flag with {ctf}, a ticked switch, a switch on by default: " + l.command());
            l = ToolCommand.build(byId.get("cracker"), home, Map.of("verbose", "false"), "", null);
            Expect.isTrue(!l.command().contains("-v") && !l.command().contains("--show"), "unticked switches pass nothing");

            ToolSpec pkg = byId.get("pkgtool");
            Expect.isTrue(pkg.kind() == ToolSpec.Kind.PYTHON && pkg.present(), "a package entry is Python, there when its folder is");
            l = ToolCommand.build(pkg, home, Map.of(), "--help", null);
            int c = l.command().indexOf("-c");
            Expect.isTrue(c > 0 && l.command().get(c + 1).contains("sys.path[0:0] = ['" + root.resolve("tools/third-party/pkgtool/src") + "', ]")
                    && l.command().get(c + 1).contains("import_module('pkg.main'), 'run')"), "the launcher puts src first and calls the function: " + l.command());
            Expect.equal(l.command().get(l.command().size() - 1), "--help", "arguments follow");

            ToolSpec missing = byId.get("missing");
            Expect.isTrue(!missing.present(), "a program that is nowhere is missing");
            boolean said = false;
            try { ToolCommand.build(missing, home, Map.of(), "", null); } catch (ToolCommand.Problem p) { said = p.getMessage().contains("apt install it"); }
            Expect.isTrue(said, "and running it gives its install hint");
        });

        test("a tool's guide is guide/tools/<id>.md, or what its entry names, and a solver's is its write-up", () -> {
            Path root = workspace();
            Files.writeString(root.resolve("tools/other.sh"), "echo other\n");
            Files.writeString(root.resolve("tools/catalog/other.toml"), "name = \"o\"\npath = \"other.sh\"\nguide = \"mine/o.md\"\n");
            Files.writeString(root.resolve("challenges/crypto/ev-rsa/WRITEUP.md"), "# RSA\n");
            CtfHome home = new CtfHome(root);
            Map<String, ToolSpec> byId = new HashMap<>();
            for (ToolSpec t : ToolCatalog.scan(home).tools()) byId.put(t.id(), t);
            Expect.equal(ToolCatalog.guideOf(byId.get("rsatool"), home), root.resolve("guide/tools/rsatool.md"), "the usual place");
            Expect.equal(ToolCatalog.guideOf(byId.get("triage.sh"), home), root.resolve("guide/tools/triage.sh.md"), "a loose script's");
            Expect.equal(ToolCatalog.guideOf(byId.get("other"), home), root.resolve("guide/mine/o.md"), "named by its entry");
            Expect.equal(ToolCatalog.guideOf(byId.get("challenges/crypto/ev-rsa/solve.py"), home), root.resolve("challenges/crypto/ev-rsa/WRITEUP.md"), "a solver's write-up");
            Files.createDirectories(root.resolve("guide/tools"));
            Files.writeString(root.resolve("guide/tools/rsatool.md"), "# RSA tool\n");
            Expect.isTrue(Guides.list(home).stream().anyMatch(d -> d.group().equals("Tools") && d.title().equals("RSA tool")), "listed under Tools in Guides");
        });

        test("forms are remembered per tool and challenge, falling back to the tool's last values", () -> {
            FormMemory m = new FormMemory(Files.createTempDirectory("ctf-mem"));
            m.remember("hashcat", "challenges/crypto/a", Map.of("mode", "0", "hashes", "h|1.txt"));
            Expect.isTrue(m.recall("hashcat", "challenges/crypto/a").equals(Map.of("mode", "0", "hashes", "h|1.txt")), "the challenge's own, | kept");
            Expect.isTrue(m.recall("hashcat", "challenges/crypto/b").equals(Map.of("mode", "0", "hashes", "h|1.txt")), "elsewhere: the last values anywhere");
            m.remember("hashcat", "challenges/crypto/b", Map.of("mode", "1000"));
            Expect.isTrue(m.recall("hashcat", "challenges/crypto/a").get("mode").equals("0"), "a's stay a's");
            Expect.isTrue(m.recall("hashcat", "challenges/crypto/c").equals(Map.of("mode", "1000")), "the newest is the fallback, old fields gone");
            Expect.isTrue(m.recall("john", "challenges/crypto/a").isEmpty(), "another tool knows nothing");
            m.savePreset("hashcat", "ntlm", Map.of("mode", "1000"));
            m.savePreset("hashcat", "a|b", Map.of("mode", "0"));
            Expect.isTrue(m.presets("hashcat").equals(List.of("a|b", "ntlm")), "presets by name: " + m.presets("hashcat"));
            m.deletePreset("hashcat", "ntlm");
            Expect.isTrue(m.presets("hashcat").equals(List.of("a|b")), "deleted");
            m.forgetAll();
            Expect.isTrue(m.recall("hashcat", "challenges/crypto/a").isEmpty() && m.presets("hashcat").size() == 1, "forms forgotten, presets kept");
        });

        test("global defaults fill {wordlist} and friends, and entries ship presets", () -> {
            Path root = workspace();
            Files.writeString(root.resolve("tools/catalog/crack.toml"), """
                    name = "crack"
                    command = "sh"
                    env = "none"
                    args = ["--threads={threads}", "re{1,3}"]
                    [[input]]
                    name = "wordlist"
                    default = "{wordlist}"
                    [[preset]]
                    name = "big"
                    wordlist = "/big.txt"
                    extra = "-O"
                    """);
            Files.writeString(root.resolve("tools/catalog/badpreset.toml"), "name = \"b\"\ncommand = \"sh\"\nenv = \"none\"\n[[preset]]\nname = \"x\"\nnope = \"1\"\n");
            CtfHome home = new CtfHome(root);
            ToolCatalog.Result r = ToolCatalog.scan(home);
            ToolSpec crack = r.tools().stream().filter(t -> t.id().equals("crack")).findFirst().orElseThrow();
            Expect.isTrue(crack.how().presets().get("big").equals(Map.of("wordlist", "/big.txt", FormMemory.EXTRA, "-O")), "a shipped preset");
            Expect.isTrue(r.problems().stream().anyMatch(p -> p.contains("nope")), "a preset naming no input is reported: " + r.problems());
            ToolCommand.Launch l = ToolCommand.build(crack, home, Map.of(), "", null, Map.of("wordlist", "/w.txt", "threads", "4"));
            Expect.isTrue(l.command().subList(1, l.command().size()).equals(List.of("--threads=4", "re{1,3}", "/w.txt")),
                    "placeholders filled, a regex's braces left alone: " + l.command());
        });

        test("arguments split as a shell splits them", () -> {
            Expect.isTrue(ToolCommand.split("a 'b c' \"d \\\"e\\\"\" f\\ g  ").equals(List.of("a", "b c", "d \"e\"", "f g")), "quotes and escapes");
            Expect.isTrue(ToolCommand.split("").isEmpty(), "nothing");
            boolean refused = false;
            try { ToolCommand.split("'open"); } catch (ToolCommand.Problem p) { refused = true; }
            Expect.isTrue(refused, "an open quote");
        });

        test("a run streams output without colour codes, takes input, and gives its exit code", () -> {
            Path dir = Files.createTempDirectory("ctf-run");
            ToolCommand.Launch l = new ToolCommand.Launch(List.of("bash", "-c",
                    "printf '\\033[1;33mname?\\033[0m '; read n; echo \"hi $n\"; echo done >&2; exit 3"), dir, Map.of());
            StringBuffer out = new StringBuffer();
            CountDownLatch ended = new CountDownLatch(1);
            int[] code = { -99 };
            ToolRun r = ToolRun.start(l, out::append, c -> { code[0] = c; ended.countDown(); });
            long until = System.currentTimeMillis() + 5000;
            while (!out.toString().contains("name?") && System.currentTimeMillis() < until) Thread.onSpinWait();
            Expect.isTrue(out.toString().startsWith("name? "), "a prompt with no line end arrives, uncoloured: " + out);
            r.write("ctf\n");
            Expect.isTrue(ended.await(5, TimeUnit.SECONDS), "it ends");
            Expect.equal(code[0], 3, "its exit code");
            Expect.isTrue(out.toString().contains("hi ctf") && out.toString().contains("done"), "output and errors: " + out);
        });

        test("stopping a run ends what it started too", () -> {
            Path dir = Files.createTempDirectory("ctf-stop");
            ToolCommand.Launch l = new ToolCommand.Launch(List.of("bash", "-c", "sleep 60 & wait"), dir, Map.of());
            CountDownLatch ended = new CountDownLatch(1);
            ToolRun r = ToolRun.start(l, s -> { }, c -> ended.countDown());
            Thread.sleep(300);
            List<ProcessHandle> kids = ProcessHandle.of(r.pid()).map(h -> h.descendants().toList()).orElse(List.of());
            r.stop();
            Expect.isTrue(ended.await(5, TimeUnit.SECONDS), "it ends");
            Thread.sleep(200);
            for (ProcessHandle k : kids) Expect.isTrue(!k.isAlive(), "its child " + k.pid() + " is gone too");
            Expect.isTrue(r.stopped(), "marked stopped");
        });

        test("escape sequences cut between pieces are still taken out", () -> {
            ToolRun.Ansi a = new ToolRun.Ansi();
            String s = a.strip("ok \u001b[3") + a.strip("1mred\u001b") + a.strip("[0m end\r\n") + a.strip("bar\r") + a.strip("baz");
            Expect.equal(s, "ok red end\nbar\nbaz", "joined and clean");
        });

        test("Markdown renders tables, anchors, alerts and code, and raw HTML stays text", () -> {
            String html = GuideRender.body("""
                    # Magic bytes

                    | Question | Command |
                    |---|---|
                    | Flag? | `grep -aoE 'FLAG\\{[^}]+\\}' \\| head` |

                    > [!NOTE]
                    > Read the description.

                    - [x] done
                    - [ ] todo

                    <script>alert(1)</script> and <file>
                    """);
            Expect.isTrue(html.contains("id=\"magic-bytes\""), "a heading anchor: " + html);
            Expect.isTrue(html.contains("<table>") && html.contains("<code>grep -aoE 'FLAG\\{[^}]+\\}' | head</code>"), "a table, its \\| kept in the code: " + html);
            Expect.isTrue(html.contains("markdown-alert-note"), "an alert");
            Expect.isTrue(html.contains("type=\"checkbox\""), "task list items");
            Expect.isTrue(!html.contains("<script>") && html.contains("&lt;script&gt;") && html.contains("&lt;file&gt;"), "raw HTML shown as text");
        });

        test("the guide view starts, with everything its renderer needs on the class path, and draws a page", () -> {
            Path dir = Files.createTempDirectory("ctf-view");
            Path md = dir.resolve("g.md");
            Files.writeString(md, "# Guide\n\n## Part two {#two}\n\n```\nls\n```\n");
            GuideView[] v = new GuideView[1];
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                v[0] = new GuideView(true);
                v[0].open(md, null);
                v[0].findNext("ls", false);
                v[0].setSize(800, 600);
                v[0].doLayout();
            });
            Expect.isTrue(v[0].current() != null && v[0].current().file().equals(md.toAbsolutePath().normalize()), "the file is the current place");
            Expect.isTrue(GuideView.LocalOnly.isLocal("jar:file:/x/lib.jar!/resources/css/XhtmlNamespaceHandler.css"), "the renderer's own stylesheet loads");
            Expect.isTrue(GuideView.LocalOnly.isLocal("file:/home/u/ctf/guide/pic.png"), "a local picture loads");
            Expect.isTrue(!GuideView.LocalOnly.isLocal("https://tracker.example/pixel.png") && !GuideView.LocalOnly.isLocal("jar:http://x/a.jar!/a.css"), "nothing from the network");
            javax.swing.SwingUtilities.invokeAndWait(() -> v[0].dispose());
        });

        test("a page for the renderer: well formed, code blocks copyable, boxes as glyphs, matches marked", () -> {
            GuideRender.Page page = GuideRender.page("""
                    # Title

                    Run `nc host 1337` then:

                    ```bash
                    nc host 1337
                    echo flag
                    ```

                    - [x] done
                    - [ ] todo

                    Flag here, FLAG there.
                    """, 1.25, "flag", 1);
            org.w3c.dom.Document d = page.document();
            Expect.equal(d.getDocumentElement().getNamespaceURI(), GuideRender.XHTML, "XHTML, which is all the renderer styles");
            Expect.equal(d.getElementsByTagNameNS(GuideRender.XHTML, "pre").getLength(), 1, "its elements in that namespace too");
            Expect.isTrue(d.getElementsByTagName("pre").getLength() == 1, "one code block");
            Expect.isTrue(page.codeBlocks().equals(List.of("nc host 1337\necho flag")), "its text, for Copy: " + page.codeBlocks());
            org.w3c.dom.NodeList links = d.getElementsByTagName("a");
            Expect.equal(links.item(0).getAttributes().getNamedItem("href").getNodeValue(), GuideRender.COPY_SCHEME + "0", "a Copy link above it");
            Expect.equal(d.getElementsByTagName("input").getLength(), 0, "no form controls for task boxes");
            String text = d.getDocumentElement().getTextContent();
            Expect.isTrue(text.contains("\u2611") && text.contains("\u2610"), "ticked and empty boxes as glyphs");
            Expect.equal(page.matches(), 3, "flag found three times, case aside, Copy links not counted");
            org.w3c.dom.Element current = d.getElementById(GuideRender.FIND_ID + "1");
            Expect.isTrue(current != null || hasMarkedCurrent(d), "the second match is the current one");
            String css = d.getElementsByTagName("style").item(0).getTextContent();
            Expect.isTrue(css.matches("(?s).*font-size: \\d+\\.\\d\\dpx.*"), "sizes written with a dot, whatever the locale");
            Expect.isTrue(GuideRender.page("x", 1, null, 0).matches() == 0, "no search, no marks");
        });

        test("a category's chapter is the guide file named for it", () -> {
            Path root = Files.createTempDirectory("ctf-guide");
            Files.createDirectories(root.resolve("guide"));
            for (String n : List.of("00-methodology.md", "01-forensics.md", "07-osint.md", "tools.md")) Files.writeString(root.resolve("guide").resolve(n), "# T " + n + "\n");
            CtfHome home = new CtfHome(root);
            Expect.equal(Guides.chapter(home, Category.FORENSICS), root.resolve("guide/01-forensics.md"), "Forensics");
            Expect.equal(Guides.chapter(home, Category.OSINT), root.resolve("guide/07-osint.md"), "OSINT");
            Expect.isTrue(Guides.chapter(home, Category.CRYPTO) == null, "no Crypto chapter yet");
            Expect.equal(Guides.list(home).size(), 4, "every chapter is listed");
            Expect.equal(Guides.list(home).get(1).title(), "T 01-forensics.md", "titled by its first heading");
        });

        test("a challenge's write-up gives its flag, event, tags and state", () -> {
            Path root = Files.createTempDirectory("ctf-chal");
            Path solved = root.resolve("challenges/forensics/ev-pcap"), open = root.resolve("challenges/crypto/ev-rsa");
            Files.createDirectories(solved.resolve("files"));
            Files.createDirectories(open);
            Files.writeString(solved.resolve("files/a.pcap"), "x");
            Files.writeString(solved.resolve("WRITEUP.md"), "# Pcap\n\n**Flag:** `CTF{on_time}`\n**Category:** forensics \u00b7 **Event:** Some CTF \u00b7 **Date:** x\n**Tags:** 802.11, AES-CTR (from the pcap)\n");
            Files.writeString(solved.resolve("solve.py"), "");
            Files.writeString(open.resolve("WRITEUP.md"), "# RSA\n\n**Flag:** `TODO` (unsolved)\n**Tags:** TODO\n");
            List<Challenges.Challenge> all = Challenges.list(new CtfHome(root));
            Expect.equal(all.size(), 2, "two challenges");
            Challenges.Challenge s = all.stream().filter(c -> c.name().equals("ev-pcap")).findFirst().orElseThrow();
            Expect.isTrue(s.status() == Challenges.Status.SOLVED && s.flag().equals("CTF{on_time}"), "solved, with its flag");
            Expect.equal(s.event(), "Some CTF", "its event");
            Expect.equal(s.tags(), "802.11, AES-CTR", "its tags, without the note after them");
            Expect.equal(s.fileCount(), 1, "one file");
            Expect.equal(s.solvers().size(), 1, "one solve script");
            Challenges.Challenge o = all.stream().filter(c -> c.name().equals("ev-rsa")).findFirst().orElseThrow();
            Expect.isTrue(o.status() == Challenges.Status.UNSOLVED && o.flag().isEmpty() && o.tags().isEmpty(), "unsolved, TODOs left out");
        });

        test("an extending environment is its base's packages plus its own, kept in step", () -> {
            Path root = Files.createTempDirectory("ctf-ext");
            CtfHome home = new CtfHome(root);
            PyEnvs.create(home, "main", "3.12", "General", List.of("pwntools>=4.15", "sympy"));
            PyEnvs.Env sage = PyEnvs.create(home, "sage", "3.12", "Sage", List.of("passagemath-standard", "sympy==1.14"), "main");
            Expect.isTrue(sage.dependencies().equals(List.of("pwntools>=4.15", "passagemath-standard", "sympy==1.14")),
                    "main's, then its own, its sympy pin taking the place of main's: " + sage.dependencies());
            Expect.equal(sage.base(), "main", "extends main");
            Expect.isTrue(sage.extra().equals(List.of("passagemath-standard", "sympy==1.14")), "its own extra");

            // main gains a package: sage's recipe follows when composed, once.
            Path mp = root.resolve("envs/main/pyproject.toml");
            Files.writeString(mp, PyEnvs.withDependencies(Files.readString(mp), List.of("pwntools>=4.15", "sympy", "z3-solver")));
            Files.writeString(root.resolve("envs/main/.python-version"), "3.13\n");
            Expect.isTrue(PyEnvs.compose(home, PyEnvs.find(home, "sage")), "the recipe changed");
            PyEnvs.Env after = PyEnvs.find(home, "sage");
            Expect.isTrue(after.dependencies().equals(List.of("pwntools>=4.15", "z3-solver", "passagemath-standard", "sympy==1.14")), "follows main: " + after.dependencies());
            Expect.equal(after.python(), "3.13", "and main's Python");
            Expect.isTrue(!PyEnvs.compose(home, after), "composing again changes nothing");
            Expect.isTrue(PyEnvs.extending(home, "main").size() == 1, "main has one environment extending it");
            Expect.isTrue(Files.readString(after.pyproject()).contains("no-build = true"), "the rest of the recipe is kept");
        });

        test("requirements are read without comments or options, Sage becomes passagemath, and recipes are written", () -> {
            Path root = Files.createTempDirectory("ctf-env");
            Path req = root.resolve("requirements.txt");
            Files.writeString(req, "# tools\ngmpy2==2.2.1\n-r other.txt\n\nsagemath_standard==10.5\nsagemath_bliss==10.5\nsympy  # maths\n", StandardCharsets.UTF_8);
            Expect.isTrue(PyEnvs.requirements(req).equals(List.of("gmpy2==2.2.1", "sympy", "passagemath-standard")), "read: " + PyEnvs.requirements(req));

            CtfHome home = new CtfHome(root);
            PyEnvs.Env e = PyEnvs.create(home, "rsa-tool", "3.11", "RSA \"tool\"", List.of("gmpy2==2.2.1", "passagemath-standard"));
            Expect.equal(e.python(), "3.11", "its Python");
            Expect.isTrue(e.dependencies().equals(List.of("gmpy2==2.2.1", "passagemath-standard")), "its packages read back");
            Expect.equal(e.description(), "RSA \"tool\"", "quotes survive");
            String recipe = Files.readString(e.pyproject());
            Expect.isTrue(recipe.contains("requires-python = \">=3.11,<3.12\"") && recipe.contains("no-build = true"), "Python range, and wheels only for Sage");
            Expect.isTrue(!e.built(), "not built until uv syncs it");
            boolean refused = false;
            try { PyEnvs.create(home, "rsa-tool", "3.11", "", List.of()); } catch (java.io.IOException x) { refused = true; }
            Expect.isTrue(refused, "an environment that exists is not made again");
            refused = false;
            try { PyEnvs.create(home, "Bad Name", "3.11", "", List.of()); } catch (java.io.IOException x) { refused = true; }
            Expect.isTrue(refused, "a bad name");
            Expect.equal(PyEnvs.list(home).size(), 1, "listed");
        });
    }
}

package dinerisuite.extensions;

import dinerisuite.engine.ZapEngine;
import dinerisuite.testkit.Expect;
import dinerisuite.testkit.Harness;

import javax.swing.SwingUtilities;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/** Extensions > Installed > Scan engine add-ons. Runs against a throwaway home directory. */
public final class EngineAddonsSectionTest {

    private static void onEdt(Runnable r) {
        Throwable[] thrown = new Throwable[1];
        try { SwingUtilities.invokeAndWait(() -> { try { r.run(); } catch (Throwable t) { thrown[0] = t; } }); }
        catch (Exception e) { throw new RuntimeException(e); }
        if (thrown[0] instanceof Error e) throw e;
        if (thrown[0] instanceof RuntimeException e) throw e;
    }

    private static void addon(Path store, String file, String xml) throws java.io.IOException {
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(Files.newOutputStream(store.resolve(file)))) {
            z.putNextEntry(new java.util.zip.ZipEntry("ZapAddOn.xml"));
            z.write(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    private static String needs(String... ids) {
        StringBuilder b = new StringBuilder("<dependencies><addons>");
        for (String id : ids) b.append("<addon><id>").append(id).append("</id></addon>");
        return b.append("</addons></dependencies>").toString();
    }

    public void run() {
        Harness.suite("scan engine add-ons");

        Harness.test("what an add-on adds to DineriSuite, and what needs it", () -> {
            ZapEngine.Addon jwt = new ZapEngine.Addon("jwt", "JWT Support", "1.0.3", "alpha", 1, 0, List.of("commonlib", "fuzz"));
            ZapEngine.Addon fuzz = new ZapEngine.Addon("fuzz", "Fuzzer", "13.17.0", "beta", 0, 0, List.of("commonlib"));
            ZapEngine.Addon lib = new ZapEngine.Addon("commonlib", "Common Library", "1.45.0", "release", 0, 0, List.of());
            ZapEngine.Addon both = new ZapEngine.Addon("x", "X", "1", "beta", 2, 1, List.of());
            Expect.equal(EngineAddonsSection.adds(jwt), "1 active scan check", "one active");
            Expect.equal(EngineAddonsSection.adds(fuzz), "No scan checks", "none");
            Expect.equal(EngineAddonsSection.adds(both), "2 active and 1 passive scan checks", "both kinds");
            List<ZapEngine.Addon> all = List.of(lib, fuzz, jwt);
            Expect.equal(EngineAddonsSection.neededBy(lib, all), "Fuzzer, JWT Support", "needed by two");
            Expect.equal(EngineAddonsSection.neededBy(jwt, all), "", "needed by none");
            Expect.equal(EngineAddonsSection.state(jwt, null), "Ready", "the engine is not running");
            Expect.equal(EngineAddonsSection.state(jwt, Set.of("jwt")), "In use", "the engine started with it");
            Expect.equal(EngineAddonsSection.state(jwt, Set.of()), "After a restart", "installed after the engine started");
            Expect.equal(EngineAddonsSection.status("alpha"), "Alpha", "status");
        });

        Harness.test("the installed add-ons are listed, and removing one says what it leaves behind", () -> {
            String home = System.getProperty("user.home");
            Path tmp = null;
            try {
                tmp = Files.createTempDirectory("dinerisuite-installed");
                System.setProperty("user.home", tmp.toString());
                Path store = Files.createDirectories(tmp.resolve(".dinerisuite").resolve("engine-addons"));
                EngineAddonsSection[] section = new EngineAddonsSection[1];
                onEdt(() -> section[0] = new EngineAddonsSection());
                onEdt(() -> {
                    Expect.equal(section[0].model.getRowCount(), 0, "none at first");
                    Expect.isTrue(section[0].said.getText().startsWith("None installed"), "says there are none");
                });
                addon(store, "jwt-alpha-1.0.3.zap", "<zapaddon><name>JWT Support</name><version>1.0.3</version><status>alpha</status>"
                        + needs("commonlib", "fuzz") + "<ascanrules><ascanrule>a.B</ascanrule></ascanrules></zapaddon>");
                addon(store, "fuzz-beta-13.17.0.zap", "<zapaddon><name>Fuzzer</name><version>13.17.0</version><status>beta</status>" + needs("commonlib") + "</zapaddon>");
                addon(store, "commonlib-release-1.45.0.zap", "<zapaddon><name>Common Library</name><version>1.45.0</version><status>release</status></zapaddon>");
                onEdt(() -> {
                    EngineAddonsSection s = section[0];
                    s.reload();
                    Expect.equal(s.model.getRowCount(), 3, "three rows");
                    Expect.equal(s.said.getText(), "", "the empty note goes");
                    Expect.equal(List.of(s.model.getValueAt(0, 0), s.model.getValueAt(0, 1), s.model.getValueAt(0, 2), s.model.getValueAt(0, 3), s.model.getValueAt(0, 4)),
                            List.of("JWT Support", "1.0.3", "Alpha", "1 active scan check", ""), "the one chosen comes first");
                    Expect.equal(List.of(s.model.getValueAt(1, 0), s.model.getValueAt(1, 4)), List.of("Common Library", "Fuzzer, JWT Support"), "then those it needs");
                    Expect.equal(List.of(s.model.getValueAt(2, 0), s.model.getValueAt(2, 4)), List.of("Fuzzer", "JWT Support"), "by name");
                    JTableAccess.select(s, 0);
                    JTableAccess.remove(s);
                    Expect.equal(s.model.getRowCount(), 2, "JWT Support removed");
                    Expect.equal(s.said.getText(), "Removed JWT Support. Fuzzer was installed with it, and nothing needs it now.", "says what is left");
                });
                Expect.equal(ZapEngine.installedAddons(), Set.of("commonlib", "fuzz"), "gone from the store");
            } catch (java.io.IOException e) {
                throw new RuntimeException(e);
            } finally {
                System.setProperty("user.home", home);
                if (tmp != null) try (var all = Files.walk(tmp)) { all.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); }
                catch (java.io.IOException ignore) { }
            }
        });
    }

    /** Pick a row and press Remove, as a person would. */
    private static final class JTableAccess {
        static void select(EngineAddonsSection s, int row) { find(s, javax.swing.JTable.class).setRowSelectionInterval(row, row); }
        static void remove(EngineAddonsSection s) {
            for (javax.swing.JButton b : all(s, javax.swing.JButton.class)) if ("Remove".equals(b.getText())) { b.doClick(); return; }
            throw new AssertionError("no Remove button");
        }
        static <T> T find(java.awt.Container c, Class<T> type) { return all(c, type).get(0); }
        static <T> List<T> all(java.awt.Container c, Class<T> type) {
            List<T> out = new java.util.ArrayList<>();
            for (java.awt.Component k : c.getComponents()) {
                if (type.isInstance(k)) out.add(type.cast(k));
                if (k instanceof java.awt.Container inner) out.addAll(all(inner, type));
            }
            return out;
        }
    }
}

package dinerisuite.script;

import dinerisuite.core.HttpMessage;
import dinerisuite.core.HttpService;
import dinerisuite.core.LogEntry;
import dinerisuite.core.Settings;
import dinerisuite.extensions.ScriptLibraryPanel.Function;
import dinerisuite.proxy.HistoryFilter;
import dinerisuite.proxy.HistoryModel;
import dinerisuite.testkit.Expect;
import dinerisuite.testkit.Harness;
import dinerisuite.ui.CustomActionsPanel;
import dinerisuite.ui.TableLayoutMenu;

import javax.swing.JButton;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.table.TableRowSorter;
import java.awt.Component;
import java.awt.Container;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Tests the places that run saved scripts, against a library in a throwaway home directory. */
public final class ScriptUseTest {

    private interface Body { void run() throws Exception; }

    private static void test(String name, Body body) {
        Harness.test(name, () -> {
            String home = System.getProperty("user.home");
            Path tmp = null;
            try {
                tmp = Files.createTempDirectory("dinerisuite-scripts");
                System.setProperty("user.home", tmp.toString());
                body.run();
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                System.setProperty("user.home", home);
                if (tmp != null) try (java.util.stream.Stream<Path> all = Files.walk(tmp)) {
                    all.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
                } catch (Exception ignored) { }
            }
        });
    }

    private static void save(Function f, String name, String text) throws Exception {
        Files.createDirectories(ScriptLibrary.folder(f));
        Files.writeString(ScriptLibrary.folder(f).resolve(name + ".java"), text);
    }

    private static HttpMessage message(String text) { return new HttpMessage(text.getBytes(StandardCharsets.ISO_8859_1)); }

    private static LogEntry entry(String path, int status) {
        LogEntry e = new LogEntry("proxy", new HttpService("example.test", 80, false), message("GET " + path + " HTTP/1.1\r\nHost: example.test\r\n\r\n"));
        if (status > 0) e.setResponse(message("HTTP/1.1 " + status + " X\r\nContent-Type: text/html\r\n\r\nbody"));
        return e;
    }

    private static void onEdt(Body b) throws Exception {
        Throwable[] failed = new Throwable[1];
        SwingUtilities.invokeAndWait(() -> { try { b.run(); } catch (Throwable t) { failed[0] = t; } });
        if (failed[0] instanceof Error e) throw e;
        if (failed[0] instanceof Exception e) throw e;
    }

    private static void await(String what, BooleanSupplier done) throws Exception {
        boolean[] ok = new boolean[1];
        for (int i = 0; i < 200 && !ok[0]; i++) {
            onEdt(() -> ok[0] = done.getAsBoolean());
            if (!ok[0]) Thread.sleep(50);
        }
        Expect.isTrue(ok[0], what);
    }

    private static <T extends Component> List<T> all(Container in, Class<T> type) {
        List<T> out = new ArrayList<>();
        for (Component c : in.getComponents()) {
            if (type.isInstance(c)) out.add(type.cast(c));
            if (c instanceof Container k) out.addAll(all(k, type));
        }
        return out;
    }

    /** The messages a custom action panel is given, with the request it was told to show. */
    private static final class Shown implements CustomActionsPanel.Target {
        HttpMessage request = message("GET / HTTP/1.1\r\nHost: example.test\r\n\r\n"), response = message("HTTP/1.1 200 OK\r\n\r\nhi");
        @Override public dinerisuite.core.SuiteContext context() { return null; }
        @Override public HttpService service() { return new HttpService("example.test", 80, false); }
        @Override public HttpMessage request() { return request; }
        @Override public HttpMessage response() { return response; }
        @Override public void showRequest(byte[] raw) { request = new HttpMessage(raw.clone()); }
    }

    private static String runAction(Shown shown, String name, Body meanwhile) throws Exception {
        CustomActionsPanel[] panel = new CustomActionsPanel[1];
        JTextArea[] output = new JTextArea[1];
        JButton[] run = new JButton[1];
        onEdt(() -> {
            panel[0] = new CustomActionsPanel(shown);
            all(panel[0], JList.class).getFirst().setSelectedValue(name, false);
            output[0] = all(panel[0], JTextArea.class).stream().filter(a -> !a.isEditable() && a.getLineWrap() && a.getFont() == dinerisuite.ui.Ui.MONO).findFirst().orElseThrow();
            run[0] = all(panel[0], JButton.class).stream().filter(b -> "Run".equals(b.getText())).findFirst().orElseThrow();
            run[0].doClick();
            Expect.isTrue(!run[0].isEnabled(), "Run waits for the action");
        });
        if (meanwhile != null) onEdt(meanwhile);
        await("the action ends", () -> run[0].isEnabled());
        String[] text = new String[1];
        onEdt(() -> text[0] = output[0].getText());
        return text[0];
    }

    public void run() {
        Harness.suite("scripts in the tools");

        test("a custom action logs, and its changed request is shown", () -> {
            save(Function.CUSTOM_ACTION, "Mark", "utilities.log(\"status \" + requestResponse.response().statusCode());\nrequestResponse.request().setHeader(\"X-Mark\", \"1\");");
            Shown shown = new Shown();
            String out = runAction(shown, "Mark", null);
            Expect.isTrue(out.contains("status 200") && out.contains("Finished: Mark"), out);
            Expect.equal(shown.request.header("X-Mark"), "1", "the request shown");
        });

        test("what is typed while an action runs is kept", () -> {
            save(Function.CUSTOM_ACTION, "Slow", "Thread.sleep(1500);\nrequestResponse.request().setHeader(\"X-Mark\", \"1\");");
            Shown shown = new Shown();
            String out = runAction(shown, "Slow", () -> shown.request.setHeader("X-Typed", "1"));
            Expect.isTrue(out.contains("was edited while Slow ran"), out);
            Expect.isTrue(shown.request.hasHeader("X-Typed") && !shown.request.hasHeader("X-Mark"), "the typed request stays");
        });

        test("a custom action that fails says why, and changes nothing", () -> {
            save(Function.CUSTOM_ACTION, "Bad", "requestResponse.request().setHeader(\"X-Mark\", \"1\");\nthrow new IllegalStateException(\"no\");");
            Shown shown = new Shown();
            String out = runAction(shown, "Bad", null);
            Expect.isTrue(out.contains("Bad, line 2: java.lang.IllegalStateException: no"), out);
            Expect.isTrue(!shown.request.hasHeader("X-Mark"), "unchanged");
        });

        test("the sample actions compile", () -> {
            onEdt(() -> {
                CustomActionsPanel p = new CustomActionsPanel(new Shown());
                all(p, JButton.class).stream().filter(b -> "Add samples".equals(b.getText())).findFirst().orElseThrow().doClick();
            });
            List<ScriptLibrary.Saved> saved = ScriptLibrary.list(Function.CUSTOM_ACTION);
            Expect.equal(saved.size(), 3, "samples");
            for (ScriptLibrary.Saved s : saved) ScriptLibrary.open(s).close();
        });

        test("a filter script hides the rows it answers false for", () -> {
            save(Function.FILTER, "Only ok", "return requestResponse.response() != null && requestResponse.response().statusCode() == 200;");
            HistoryFilter f = new HistoryFilter();
            f.useScript("Only ok");
            LogEntry late = entry("/late", 0);
            Expect.isTrue(f.test(entry("/a", 200)), "200 is shown");
            Expect.isTrue(!f.test(entry("/b", 404)), "404 is hidden");
            Expect.isTrue(!f.test(late), "no response yet");
            late.setResponse(message("HTTP/1.1 200 OK\r\n\r\n"));
            Expect.isTrue(f.test(late), "asked again once the response arrives");
            Expect.isTrue(!f.isEverything(), "it counts as a filter");
            Expect.isTrue(f.summary().contains("Only ok"), f.summary());
            Expect.isTrue(f.copy().script.equals("Only ok"), "copied");
            f.showAll();
            Expect.isTrue(f.test(entry("/b", 404)) && f.isEverything(), "show all clears it");
        });

        test("a filter script that fails, hangs or is missing hides nothing, and says so", () -> {
            save(Function.FILTER, "Broken", "return requestResponse.response().statusCode() == 200;");
            save(Function.FILTER, "Wrong", "return nonsense;");
            save(Function.FILTER, "Hangs", "while (true) Thread.sleep(50);");
            for (String name : new String[] { "Broken", "Wrong", "Hangs", "Missing" }) {
                HistoryFilter f = new HistoryFilter();
                f.useScript(name);
                long start = System.currentTimeMillis();
                for (int i = 0; i < 5; i++) Expect.isTrue(f.test(entry("/" + i, 0)), name + " shows the row");
                Expect.isTrue(System.currentTimeMillis() - start < 8000, name + " is given up on once");
                Expect.isTrue(f.summary().contains("failed"), f.summary());
            }
        });

        test("only a filter script's name is saved with a project", () -> {
            HistoryFilter f = new HistoryFilter();
            f.useScript("../../evil");
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            new java.io.ObjectOutputStream(bytes).writeObject(f);
            HistoryFilter back = (HistoryFilter) new java.io.ObjectInputStream(new java.io.ByteArrayInputStream(bytes.toByteArray())).readObject();
            Expect.isTrue(back.test(entry("/a", 200)), "a name that is not in the library runs nothing");
            Expect.isTrue(back.summary().contains("not in the script library"), back.summary());
        });

        test("a script cannot send from a filter", () -> {
            save(Function.FILTER, "Sends", "utilities.send(requestResponse.service(), requestResponse.request());\nreturn true;");
            HistoryFilter f = new HistoryFilter();
            f.useScript("Sends");
            f.test(entry("/a", 200));
            Expect.isTrue(f.summary().contains("cannot send requests"), f.summary());
        });

        test("a custom column fills in, sorts by number, and returns next time", () -> {
            save(Function.TABLE_COLUMN, "Path length", "return requestResponse.request().path().length();");
            save(Function.TABLE_COLUMN, "Method", "return requestResponse.request().method();");
            Settings settings = new Settings();
            settings.set("table.test.customColumns", "Path length\nMethod\n");
            HistoryModel model = new HistoryModel("proxy");
            JTable[] table = new JTable[1];
            onEdt(() -> {
                table[0] = new JTable(model);
                table[0].setRowSorter(new TableRowSorter<>(model));
                int own = model.getColumnCount();
                TableLayoutMenu.customColumns(table[0], model.scripts(), settings, "test");
                Expect.equal(model.getColumnCount(), own + 2, "two more in the model");
                Expect.equal(table[0].getColumnCount(), own + 2, "two more in the table");
                for (String p : new String[] { "/aaaaaaaaaaa", "/b", "/cccc" }) model.add(entry(p, 200));
                model.getValueAt(0, own);
            });
            int own = model.getColumnCount() - 2;
            await("values arrive", () -> {
                for (int r = 0; r < 3; r++) if (!(model.getValueAt(r, own) instanceof Integer) || !"GET".equals(model.getValueAt(r, own + 1))) return false;
                return true;
            });
            onEdt(() -> {
                table[0].getRowSorter().toggleSortOrder(own);
                List<Object> shown = new ArrayList<>();
                for (int r = 0; r < 3; r++) shown.add(table[0].getValueAt(r, table[0].getColumnCount() - 2));
                Expect.equal(shown, List.of(2, 5, 12), "by number, not by text");

                JPopupMenu menu = TableLayoutMenu.build(table[0]);
                JMenu remove = null;
                for (Component c : menu.getComponents()) if (c instanceof JMenu m && m.getText().startsWith("Remove")) remove = m;
                Expect.isTrue(remove != null, "a column can be removed");
                ((JMenuItem) remove.getMenuComponent(0)).doClick();
                Expect.equal(model.getColumnCount(), own + 1, "gone from the model");
                Expect.equal(table[0].getValueAt(0, table[0].getColumnCount() - 1), "GET", "the other column keeps its own values");
                Expect.equal(settings.get("table.test.customColumns", ""), "Method\n", "and from the settings");
            });
        });

        test("a table without custom columns does not offer them", () -> onEdt(() -> {
            for (Component c : TableLayoutMenu.build(new JTable(2, 2)).getComponents()) {
                Expect.isTrue(!(c instanceof JMenuItem m) || !m.getText().contains("custom column"), "not offered");
            }
        }));

        test("a scan check is enabled until it is switched off", () -> {
            save(Function.SCAN_CHECK, "One", "return List.of();");
            ScriptLibrary.Saved one = ScriptLibrary.list(Function.SCAN_CHECK).getFirst();
            Expect.isTrue(ScriptLibrary.enabled(one), "at first");
            ScriptLibrary.setEnabled("One", false);
            Expect.isTrue(!ScriptLibrary.enabled(one), "off");
            ScriptLibrary.setEnabled("One", true);
            Expect.isTrue(ScriptLibrary.enabled(one), "on again");
        });

        test("the library panel shows each scan check's box, and says what is wrong with a script", () -> {
            save(Function.SCAN_CHECK, "One", "return List.of();");
            onEdt(() -> {
                var panel = new dinerisuite.extensions.ScriptLibraryPanel(Function.SCAN_CHECK, "t", "b", "e", "e");
                JTable t = all(panel, JTable.class).getFirst();
                Expect.equal(t.getValueAt(0, 4), true, "ticked");
                t.setValueAt(false, 0, 4);
                Expect.isTrue(!ScriptLibrary.enabled(ScriptLibrary.list(Function.SCAN_CHECK).getFirst()), "switched off");
                var other = new dinerisuite.extensions.ScriptLibraryPanel(null, "t", "b", "e", "e");
                Expect.isTrue(!all(other, JTable.class).getFirst().isCellEditable(0, 0), "names are not edited in place");
            });
            var panel = new dinerisuite.extensions.ScriptLibraryPanel[1];
            onEdt(() -> {
                panel[0] = new dinerisuite.extensions.ScriptLibraryPanel(Function.SCAN_CHECK, "t", "b", "e", "e");
                all(panel[0], JTable.class).getFirst().setRowSelectionInterval(0, 0);
                all(panel[0], JTextArea.class).stream().filter(JTextArea::isEditable).findFirst().orElseThrow().setText("return 1;");
                all(panel[0], JButton.class).stream().filter(b -> "Save".equals(b.getText())).findFirst().orElseThrow().doClick();
            });
            await("the mistake is shown", () -> all(panel[0], JTextArea.class).stream().anyMatch(a -> a.getText().contains("Line 1: ")));
        });
    }
}

package dinerisuite.ctf;

import dinerisuite.core.Category;
import dinerisuite.core.Settings;
import dinerisuite.core.ToolModule;

import javax.swing.*;
import java.util.*;
import java.util.regex.Pattern;

/**
 * The CTF workspace as the suite sees it: where it is, the tools found in
 * it, and each tool's run session, shared by every panel that shows the tool
 * so its output and form stay put whichever tab it is opened from.
 *
 * <p>Tools appear in the Utilities toolbox and, for each category that holds
 * any, in a "&lt;category&gt; tools" tab of that category. A rescan that
 * gives a category its first tool, or takes its last, adds or takes down
 * that tab. Used on the event thread.
 */
public final class CtfWorkspace {

    /** Settings key: the flag pattern runs mark, when it is not the usual one. */
    public static final String FLAG_SETTING = "ctf.flagRegex";

    private final Settings settings;
    private CtfHome home;
    private ToolCatalog.Result catalog = new ToolCatalog.Result(List.of(), List.of());
    private final Map<String, ToolSession> sessions = new HashMap<>();
    private final List<Runnable> listeners = new ArrayList<>();
    /** The per-category tabs on screen, by kind and category ("tools:CRYPTO"). */
    private final Map<String, ToolModule> categoryTabs = new LinkedHashMap<>();
    private List<Challenges.Challenge> challenges = List.of();
    private dinerisuite.ui.ToolHost host;

    /** Settings keys of the tools' global defaults. */
    public static final String WORDLIST_SETTING = "ctf.default.wordlist", TIMEOUT_SETTING = "ctf.default.timeout",
            THREADS_SETTING = "ctf.default.threads";

    private final FormMemory memory;

    public CtfWorkspace(Settings settings) {
        this(settings, java.nio.file.Path.of(System.getProperty("user.home"), ".dinerisuite", "ctf"));
    }

    /** @param ownFolder where remembered forms and saved presets are kept */
    public CtfWorkspace(Settings settings, java.nio.file.Path ownFolder) {
        this.memory = new FormMemory(ownFolder);
        this.settings = settings;
        dinerisuite.ui.SettingsDialog.register("CTF workspace", () -> CtfSettingsPages.workspace(this));
        dinerisuite.ui.SettingsDialog.register("CTF tool defaults", () -> CtfSettingsPages.defaults(this));
        // A workspace folder or flag format changed in Settings takes effect at once.
        settings.addListener(key -> {
            if (CtfHome.SETTING.equals(key)) SwingUtilities.invokeLater(() -> { home = CtfHome.resolve(settings); rescan(); });
            else if (FLAG_SETTING.equals(key)) SwingUtilities.invokeLater(this::rescan);
        });
        this.home = CtfHome.resolve(settings);
        this.catalog = ToolCatalog.scan(home);
        this.challenges = Challenges.list(home);
        this.fingerprint = fingerprint();
    }

    /** The kinds of per-category tab: when a category wants one, and how one is made. */
    private enum Kind {
        TOOLS, CHALLENGES, GUIDE;

        boolean wanted(CtfWorkspace ws, Category c) {
            if (c == Category.UTILITIES) return false;
            return switch (this) {
                case TOOLS -> !ws.catalog.in(c).isEmpty();
                case GUIDE -> Guides.chapter(ws.home, c) != null;
                case CHALLENGES -> ws.challenges.stream().anyMatch(ch -> ch.category() == c);
            };
        }

        ToolModule make(CtfWorkspace ws, Category c) {
            return switch (this) {
                case TOOLS -> new ToolboxTool(ws, c);
                case GUIDE -> new GuideTool(ws, c);
                case CHALLENGES -> new ChallengesTool(ws, c);
            };
        }
    }

    /**
     * The tool modules to register at start: in Utilities the toolbox, the
     * challenges, the guides and the environments; in each other category,
     * a tab for its tools, its challenges and its guide chapter, each only
     * when it has some.
     */
    public List<ToolModule> modules() {
        List<ToolModule> out = new ArrayList<>();
        toolbox = new ToolboxTool(this, null);
        out.add(toolbox);
        out.add(new ChallengesTool(this, null));
        out.add(new GuideTool(this, null));
        out.add(new EnvironmentsTool(this));
        for (Category c : Category.values()) for (Kind k : Kind.values()) {
            if (!k.wanted(this, c)) continue;
            ToolModule m = k.make(this, c);
            categoryTabs.put(k + ":" + c, m);
            out.add(m);
        }
        return out;
    }

    public List<Challenges.Challenge> challenges() { return challenges; }

    private ToolboxTool toolbox;

    /**
     * Bring a tool on screen, chosen in its list: in the category's tools tab
     * when there is one, else in the Utilities toolbox.
     */
    void reveal(String toolId, Category category) {
        ToolModule m = category == null ? null : categoryTabs.get(Kind.TOOLS + ":" + category);
        ToolboxTool t = m instanceof ToolboxTool tt ? tt : toolbox;
        if (t == null) return;
        t.select(toolId);
        if (host instanceof dinerisuite.ui.SuiteFrame sf) sf.selectTool(t.name());
    }

    /** Where tools that arrive after start are put on screen. */
    void setHost(dinerisuite.ui.ToolHost host) { if (this.host == null) this.host = host; }

    public Settings settings() { return settings; }
    public CtfHome home() { return home; }
    public ToolCatalog.Result catalog() { return catalog; }

    FormMemory memory() { return memory; }

    /**
     * The global defaults tools take through {wordlist}, {flag_format},
     * {timeout} and {threads}, as set under Settings > CTF > Tool defaults.
     */
    public Map<String, String> defaults() {
        Map<String, String> d = new HashMap<>();
        d.put("wordlist", settings.get(WORDLIST_SETTING, "{ctf}/wordlists/rockyou.txt").replace("{ctf}", home.root().toString()));
        String flag = settings.get(FLAG_SETTING, "");
        d.put("flag_format", flag.isBlank() ? Console.DEFAULT_FLAG : flag);
        d.put("timeout", settings.get(TIMEOUT_SETTING, "60"));
        d.put("threads", settings.get(THREADS_SETTING, String.valueOf(Runtime.getRuntime().availableProcessors())));
        return d;
    }

    public Pattern flagPattern() { return Console.flagPattern(settings.get(FLAG_SETTING, "")); }

    /** Use another folder as the workspace, and remember it. */
    public void moveTo(java.nio.file.Path root) {
        settings.set(CtfHome.SETTING, root.toString());
        home = new CtfHome(root);
        rescan();
    }

    /** Look for tools again, and bring the category tabs in step. */
    public void rescan() {
        catalog = ToolCatalog.scan(home);
        challenges = Challenges.list(home);
        fingerprint = fingerprint();
        Pattern p = flagPattern();
        for (ToolSession s : sessions.values()) s.console().setFlagPattern(p);
        if (host != null) {
            for (Category c : Category.values()) for (Kind k : Kind.values()) {
                String key = k + ":" + c;
                boolean want = k.wanted(this, c);
                ToolModule have = categoryTabs.get(key);
                if (want && have == null) {
                    ToolModule m = k.make(this, c);
                    categoryTabs.put(key, m);
                    host.toolAdded(m);
                } else if (!want && have != null) {
                    categoryTabs.remove(key);
                    host.toolRemoved(have);
                    have.shutdown();
                }
            }
        }
        for (Runnable r : List.copyOf(listeners)) r.run();
    }

    private String fingerprint = "";

    /**
     * Rescan when the workspace changed since the last look: a tool, catalogue
     * entry, challenge, solve script or chapter added, removed or renamed. A
     * cheap look at folder dates, made when a workspace tab comes on screen
     * and when the window is brought back to the front.
     */
    public void rescanIfChanged() {
        String now = fingerprint();
        if (!now.equals(fingerprint)) rescan();
    }

    private String fingerprint() {
        StringBuilder b = new StringBuilder();
        for (java.nio.file.Path d : List.of(home.root(), home.tools(), home.catalog(), home.guide(), home.envs(), home.challenges())) stamp(b, d);
        try (java.util.stream.Stream<java.nio.file.Path> cats = java.nio.file.Files.list(home.challenges())) {
            for (java.nio.file.Path cat : cats.sorted().toList()) {
                stamp(b, cat);
                try (java.util.stream.Stream<java.nio.file.Path> chs = java.nio.file.Files.list(cat)) {
                    for (java.nio.file.Path ch : chs.sorted().toList()) stamp(b, ch);
                } catch (java.io.IOException | java.io.UncheckedIOException ignored) { }
            }
        } catch (java.io.IOException | java.io.UncheckedIOException ignored) { }
        return b.toString();
    }

    private static void stamp(StringBuilder b, java.nio.file.Path d) {
        try { b.append(d).append('@').append(java.nio.file.Files.getLastModifiedTime(d).toMillis()).append(';'); }
        catch (java.io.IOException e) { b.append(d).append("@-;"); }
    }

    /** Be told after a rescan. */
    void addListener(Runnable r) { listeners.add(r); }
    void removeListener(Runnable r) { listeners.remove(r); }

    /** A tool's session, made on first use. */
    ToolSession session(ToolSpec t) { return session(t.id()); }

    /** The session under an id: a tool's, or one of the suite's own, such as the Environments tab's. */
    ToolSession session(String id) {
        return sessions.computeIfAbsent(id, k -> new ToolSession(this, k));
    }

    /** Stop every run, as the suite closes. */
    void stopAll() {
        for (ToolSession s : sessions.values()) if (s.running()) s.stop();
    }

    /** Whether any tool is running: the suite asks before it closes. */
    public boolean anyRunning() {
        for (ToolSession s : sessions.values()) if (s.running()) return true;
        return false;
    }

    static void onEdt(Runnable r) {
        if (SwingUtilities.isEventDispatchThread()) r.run(); else SwingUtilities.invokeLater(r);
    }
}

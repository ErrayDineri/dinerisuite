package dinerisuite.ui;

import dinerisuite.core.SuiteContext;
import javax.swing.SwingUtilities;
import java.nio.file.Path;

/** Registers every tool with the suite shell, in tab order. */
public final class Bootstrap {
    private Bootstrap() {}

    /** Registers every tool with the suite shell, in tab order, and returns the loader that runs extensions loaded at run time. */
    public static dinerisuite.extensions.ExtensionLoader registerTools(SuiteContext ctx, SuiteFrame frame, Path home) throws Exception {
        // Extensions loaded at run time come and go after the window is built; their loader is made here so it lives as long as the shell,
        // and keeps its list under the home folder so the extensions load again next time.
        dinerisuite.extensions.ExtensionLoader extensions =
                new dinerisuite.extensions.ExtensionLoader(ctx, frame, home.resolve("extensions.tsv"));

        // Top-level tabs, one per tool. WebSockets lives
        // under Proxy; session handling is a window from the menu; CSRF PoC and
        // content discovery are right-click engagement tools (registered below).
        frame.register(new dinerisuite.dashboard.DashboardTool());
        frame.register(new dinerisuite.target.TargetTool());
        frame.register(new dinerisuite.proxy.ProxyTool());
        frame.register(new dinerisuite.scanner.ScannerTool());
        frame.register(new dinerisuite.intruder.IntruderTool(ctx));
        frame.register(new dinerisuite.repeater.RepeaterTool());
        frame.register(new dinerisuite.collaborator.CollaboratorTool());
        frame.register(new dinerisuite.sequencer.SequencerTool());
        frame.register(new dinerisuite.decoder.DecoderTool());
        frame.register(new dinerisuite.comparer.ComparerTool());
        frame.register(new dinerisuite.logger.LoggerTool());
        frame.register(new dinerisuite.organizer.OrganizerTool());
        frame.register(new dinerisuite.extensions.ExtensionsTool(extensions));
        frame.register(new dinerisuite.discover.DiscoverTool());

        // The CTF workspace (ctf/): its tools in Utilities and in their own categories, and its Python environments.
        for (dinerisuite.core.ToolModule m : new dinerisuite.ctf.CtfWorkspace(ctx.settings()).modules()) frame.register(m);

        registerEngagementActions(ctx);
        return extensions;
    }

    /**
     * Right-click actions that open their own window (engagement tools),
     * plus the session-macro recorder, all surfaced through the "send to ..."
     * context menu rather than as main tabs.
     */
    private static void registerEngagementActions(SuiteContext ctx) {
        // Registered in the order the submenu lists them.
        ctx.registerSink("find references", (svc, req, resp, cap) -> SwingUtilities.invokeLater(() ->
                new dinerisuite.engagement.FindWindow(ctx, dinerisuite.engagement.FindWindow.Kind.REFERENCES, svc, req).setVisible(true)));
        ctx.registerSink("find comments", (svc, req, resp, cap) -> SwingUtilities.invokeLater(() ->
                new dinerisuite.engagement.FindWindow(ctx, dinerisuite.engagement.FindWindow.Kind.COMMENTS, svc, req).setVisible(true)));
        ctx.registerSink("find scripts", (svc, req, resp, cap) -> SwingUtilities.invokeLater(() ->
                new dinerisuite.engagement.FindWindow(ctx, dinerisuite.engagement.FindWindow.Kind.SCRIPTS, svc, req).setVisible(true)));
        ctx.registerSink("analyse target", (svc, req, resp, cap) -> SwingUtilities.invokeLater(() ->
                new dinerisuite.engagement.AnalysisWindow(ctx, svc, req).setVisible(true)));
        ctx.registerSink("compare site maps", (svc, req, resp, cap) -> SwingUtilities.invokeLater(() ->
                new dinerisuite.engagement.CompareSiteMapsWindow(ctx, svc, req).setVisible(true)));
        ctx.registerSink("CSRF PoC", (svc, req, resp, cap) ->
                SwingUtilities.invokeLater(() -> new dinerisuite.csrf.CsrfWindow(ctx, svc, req).setVisible(true)));
        ctx.registerSink("clickjacking PoC", (svc, req, resp, cap) ->
                SwingUtilities.invokeLater(() -> new dinerisuite.clickjack.ClickjackWindow(ctx, svc, req).setVisible(true)));
        ctx.registerSink("content discovery", (svc, req, resp, cap) ->
                SwingUtilities.invokeLater(() -> new dinerisuite.discovery.DiscoveryWindow(ctx, svc).setVisible(true)));
        ctx.registerSink("session macro", (svc, req, resp, cap) ->
                ctx.sessions().recordToMacro(svc, req));
    }
}

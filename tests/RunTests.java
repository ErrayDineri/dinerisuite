import dinerisuite.testkit.Harness;

/**
 * Entry point for the test run.
 *
 * <p>Suites are listed explicitly so the run order is fixed and a missing suite
 * is a compile error rather than a silently skipped file.
 */
public final class RunTests {

    public static void main(String[] args) {
        System.out.println("DineriSuite tests");
        System.out.println();

        new dinerisuite.core.ParameterParsingTest().run();
        new dinerisuite.core.SettingsTest().run();
        new dinerisuite.core.HttpModeTest().run();
        new dinerisuite.core.UpstreamProxyTest().run();
        new dinerisuite.core.ScanTaskEventsTest().run();
        new dinerisuite.core.ScopeDisplayTest().run();
        new dinerisuite.core.ScopePrefixTest().run();
        new dinerisuite.core.ScopeUrlRegexTest().run();
        new dinerisuite.core.MessageStoreCapTest().run();
        new dinerisuite.core.ProjectStoreTest().run();
        new dinerisuite.core.ProjectStoreCompressionTest().run();
        new dinerisuite.core.ProjectObjectFilterTest().run();
        new dinerisuite.core.MessageStoreDiskTest().run();
        new dinerisuite.core.WebSocketStoreTest().run();
        new dinerisuite.session.SessionTest().run();
        new dinerisuite.intruder.PayloadProcessorTest().run();
        new dinerisuite.intruder.ResponseGrepTest().run();
        new dinerisuite.intruder.PayloadGeneratorsTest().run();
        new dinerisuite.intruder.IntruderOptionsTest().run();
        new dinerisuite.report.ExportTest().run();
        new dinerisuite.report.ReportTest().run();
        new dinerisuite.discovery.DiscoveryTest().run();
        new dinerisuite.engagement.EngagementToolsTest().run();
        new dinerisuite.decoder.DecoderTransformsTest().run();
        new dinerisuite.script.ScriptTest().run();
        new dinerisuite.script.ScriptUseTest().run();
        new dinerisuite.engine.CustomChecksTest().run();
        new dinerisuite.engine.AddonStoreTest().run();
        new dinerisuite.ui.LargeTextTest().run();
        new dinerisuite.ui.MessageEditorJsonTest().run();
        new dinerisuite.core.HttpMessageTitleTest().run();
        new dinerisuite.csrf.CsrfPocTest().run();
        new dinerisuite.sequencer.SequencerStatsTest().run();
        new dinerisuite.sequencer.TokenHandlingTest().run();
        new dinerisuite.organizer.OrganizerTest().run();
        new dinerisuite.engine.EngineMappingTest().run();
        new dinerisuite.proxy.ProxyDefaultsTest().run();
        new dinerisuite.proxy.ProxyOptionsTest().run();
        new dinerisuite.proxy.TlsPassThroughTest().run();
        new dinerisuite.proxy.InterceptExclusionTest().run();
        new dinerisuite.proxy.WebSocketFrameTest().run();
        new dinerisuite.proxy.WsMatchReplaceTest().run();
        new dinerisuite.proxy.HistoryFilterTest().run();
        new dinerisuite.engine.ScanConfigStoreTest().run();
        new dinerisuite.engine.CrawlWatchTest().run();
        new dinerisuite.engine.ScanGateTest().run();
        new dinerisuite.engine.LoopCheckTest().run();
        new dinerisuite.core.MemoryUseTest().run();
        new dinerisuite.core.SiteProgressTest().run();
        new dinerisuite.engine.AlertFeedTest().run();
        new dinerisuite.engine.RuleProgressTest().run();
        new dinerisuite.core.FreezeWatchTest().run();
        new dinerisuite.oast.CollaboratorServersTest().run();
        new dinerisuite.dashboard.PageImageTest().run();
        new dinerisuite.engine.ScanAuthTest().run();
        new dinerisuite.engine.SeenElsewhereTest().run();
        new dinerisuite.ui.SendToComparerTest().run();
        new dinerisuite.ui.ThemePaletteTest().run();
        new dinerisuite.ui.DesktopColorsTest().run();
        new dinerisuite.discover.WrapGridTest().run();
        new dinerisuite.ui.EditorKeysTest().run();
        new dinerisuite.ui.PrettyPrintTest().run();
        new dinerisuite.target.LinkFinderTest().run();
        new dinerisuite.intruder.AttackFileTest().run();
        new dinerisuite.intruder.AttackFilterTest().run();
        new dinerisuite.clickjack.ClickjackPocTest().run();
        new dinerisuite.engagement.SiteMapCompareTest().run();
        new dinerisuite.ui.TabbedPaneListenerTest().run();
        new dinerisuite.ui.CategoryDeckTest().run();
        new dinerisuite.ui.UiScaleTest().run();
        new dinerisuite.ctf.CtfWorkspaceTest().run();
        new dinerisuite.ui.IssueBadgeTest().run();
        new dinerisuite.ui.FieldUniformityTest().run();
        new dinerisuite.ui.SettingsPagesTest().run();
        new dinerisuite.ui.IssueBurstTest().run();
        new dinerisuite.dashboard.ScanWizardTest().run();
        new dinerisuite.dashboard.LiveViewTest().run();
        new dinerisuite.core.MessageCharsetTest().run();
        new dinerisuite.core.BodyEncodingTest().run();
        new dinerisuite.core.IssueAttributionTest().run();
        new dinerisuite.collaborator.CollaboratorPayloadTest().run();
        new dinerisuite.proxy.CertificateModeTest().run();
        new dinerisuite.proxy.CertificateAuthorityIsolationTest().run();
        new dinerisuite.ui.ProjectTasksTest().run();
        new dinerisuite.ui.ProjectSlimTest().run();
        new dinerisuite.ui.ProjectFileTest().run();
        new dinerisuite.ui.FormStateTest().run();
        new dinerisuite.ui.HotkeysTest().run();
        new dinerisuite.ui.ProjectTrustTest().run();
        new dinerisuite.ui.AutoBackupTest().run();
        new dinerisuite.ui.HelpActionsTest().run();
        new dinerisuite.ui.AdvisoryEvidenceTest().run();
        new dinerisuite.ui.SearchWindowTest().run();
        new dinerisuite.core.MigrationTest().run();
        new dinerisuite.proxy.BrowserInstallerTest().run();
        new dinerisuite.proxy.StartPageTest().run();
        dinerisuite.proxy.NewTabPageTest.run();
        new dinerisuite.core.TaskScheduleTest().run();
        new dinerisuite.ui.FontSizingTest().run();
        new dinerisuite.ui.EditorSearchTest().run();
        new dinerisuite.target.IssueDefinitionsTest().run();
        new dinerisuite.target.SiteMapDiffTest().run();
        new dinerisuite.intruder.AttackConfigTextTest().run();
        new dinerisuite.core.HttpClientOptionsTest().run();
        new dinerisuite.core.TrafficLogTest().run();
        new dinerisuite.core.RestApiTest().run();
        new dinerisuite.core.NetworkConfigTest().run();
        new dinerisuite.core.PlatformAuthTest().run();
        new dinerisuite.core.LaunchTest().run();
        new dinerisuite.core.DropOutOfScopeTest().run();
        new dinerisuite.core.ClassificationsTest().run();
        new dinerisuite.ui.RowSelectionTest().run();
        new dinerisuite.ui.ExitPromptTest().run();
        new dinerisuite.ui.EvidenceMarkTest().run();
        new dinerisuite.core.SuiteContextRegistryTest().run();
        new dinerisuite.extensions.ExtensionLoaderTest().run();
        new dinerisuite.extensions.ScriptRuntimeTest().run();
        new dinerisuite.extensions.EngineAddonsSectionTest().run();

        System.exit(Harness.report());
    }
}

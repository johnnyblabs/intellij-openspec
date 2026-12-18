package com.johnnyblabs.openspec.dialogs;

import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.johnnyblabs.openspec.integration.OpenSpecIntegrationTestBase;
import com.johnnyblabs.openspec.services.CapturedLifecycleCli;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.services.LifecycleGate;
import com.johnnyblabs.openspec.services.SchemaService;
import com.johnnyblabs.openspec.settings.OpenSpecSettings;
import com.johnnyblabs.openspec.util.ChangeCreation;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.util.LifecycleBypass;
import com.johnnyblabs.openspec.util.OperationLifecycle;

import java.util.ArrayList;
import java.util.List;

/**
 * New Change and Direct API Propose in a project that links presets ({@code <v>/new-change-presets/}: {@code team} then
 * {@code other}, schemas {@code local-flow} and {@code spec-driven}): what the selector offers, which flags the
 * lifecycle read and {@code new change} then get, and the notice when presets won't apply. Every command the flows
 * run is answered from the capture of that command, so a wrong flag has no capture and fails.
 */
public class NewChangePresetSelectorTest extends OpenSpecIntegrationTestBase {

    private static final String FAMILY = "new-change-presets";
    private final List<String> notices = new ArrayList<>();
    private String savedDefaultSchema;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        savedDefaultSchema = OpenSpecSettings.getInstance(getProject()).getDefaultSchema();
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            LifecycleGate.setRunnerForTest(null);
            LifecycleGate.setChooserForTest(null);
            LifecycleGate.setFinderForTest(null);
            com.johnnyblabs.openspec.actions.NewChangeActionTestHook.setCli(null);
            OpenSpecSettings.getInstance(getProject()).setDefaultSchema(savedDefaultSchema);
        } finally {
            super.tearDown();
        }
    }

    private static List<String> presetReleases() {
        return FixtureVersions.atLeast(FixtureVersions.versionsWith(FAMILY, List.of("2.3.0", "2.4.0", "2.4.1")),
                OperationLifecycle.PRESET_FLOOR);
    }

    /** The captured project on {@code version}: its config.yaml and schemas, the CLI detected as that release. */
    private CapturedLifecycleCli project(String version) throws Exception {
        String config = CliFixtures.text(version + "/" + FAMILY + "/config.yaml");
        VirtualFile file = getConfigFile();
        WriteAction.runAndWait(() -> VfsUtil.saveText(file, config));
        SchemaService schemas = new SchemaService(getProject());
        schemas.seedSchemaListForTest(CliFixtures.text(version + "/" + FAMILY + "/schemas.json"));
        com.intellij.testFramework.ServiceContainerUtil.replaceService(getProject(), SchemaService.class, schemas,
                getTestRootDisposable());
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), version);
        CapturedLifecycleCli cli = new CapturedLifecycleCli(version + "/" + FAMILY);
        LifecycleGate.setRunnerForTest(cli);
        LifecycleGate.setFinderForTest((p, flow) -> null);
        notices.clear();
        LifecycleGate.setChooserForTest((p, parent, prepared) -> {
            notices.add(String.join(", ", ((LifecycleBypass.Skipped) prepared.notice()).titles()));
            return LifecycleGate.Choice.CONTINUE;
        });
        return cli;
    }

    private NewChangeDialog newChange() {
        NewChangeDialog dialog = new NewChangeDialog(getProject());
        Disposer.register(getTestRootDisposable(), dialog.getDisposable());
        dialog.fillForTest("add-export");
        return dialog;
    }

    private static String titles(String version, String stem) {
        return String.join(", ", CapturedLifecycleCli.expectedTitles(version + "/" + FAMILY, stem, LifecycleBypass.CREATE));
    }

    public void testTheDefaultIsTheFirstLinkedPresetAndPassesNoFlag() throws Exception {
        for (String version : presetReleases()) {
            CapturedLifecycleCli cli = project(version);
            OpenSpecSettings.getInstance(getProject()).setDefaultSchema("local-flow");
            NewChangeDialog dialog = newChange();
            assertTrue(version, dialog.isSchemaComboVisible());
            assertEquals(version, "Preset or schema:", dialog.schemaLabelForTest());
            assertEquals(version, List.of("team (default)", "other (preset)", "local-flow (schema, no preset)",
                    "spec-driven (schema, no preset)"), dialog.schemaItemsForTest());
            assertEquals("the Settings default schema doesn't opt out of the preset", ChangeCreation.DEFAULT,
                    dialog.getCreation());
            assertNull(dialog.noticeForTest());
            dialog.clickOkForTest();
            assertEquals(version, List.of("openspec instructions create --json", "openspec lifecycle actions --json"),
                    cli.commands());
            assertEquals(version, List.of(titles(version, "instructions-create")), notices);
            assertTrue(version + " " + notices, notices.get(0).contains("(preset team)"));
            assertEquals(version, List.of("new", "change", "add-export"), created(cli, dialog.getCreation()));
        }
    }

    public void testAnotherPresetPassesPresetToBoth() throws Exception {
        for (String version : presetReleases()) {
            CapturedLifecycleCli cli = project(version);
            NewChangeDialog dialog = newChange();
            dialog.selectForTest("other (preset)");
            assertEquals(new ChangeCreation.Preset("other"), dialog.getCreation());
            dialog.clickOkForTest();
            assertEquals(version, List.of("openspec instructions create --preset other --json"), cli.commands());
            assertEquals("other's create read lists no action: nothing to say", List.of(), notices);
            assertEquals(version, List.of("new", "change", "add-export", "--preset", "other"),
                    created(cli, dialog.getCreation()));
        }
    }

    public void testASchemaPassesSchemaToBothAndNoPreset() throws Exception {
        for (String version : presetReleases()) {
            CapturedLifecycleCli cli = project(version);
            NewChangeDialog dialog = newChange();
            dialog.selectForTest("local-flow (schema, no preset)");
            dialog.clickOkForTest();
            assertEquals(version, "openspec instructions create --schema local-flow --json", cli.commands().get(0));
            assertEquals(version, List.of("new", "change", "add-export", "--schema", "local-flow"),
                    created(cli, dialog.getCreation()));
        }
    }

    public void testProposeWithDirectApiOffersTheSameAndReadsTheSame() throws Exception {
        for (String version : presetReleases()) {
            CapturedLifecycleCli cli = project(version);
            ProposeChangeDialog dialog = new ProposeChangeDialog(getProject(), true, "Propose", "mode");
            Disposer.register(getTestRootDisposable(), dialog.getDisposable());
            dialog.fillForTest("Add CSV export.", "add-export");
            assertTrue(dialog.isSchemaComboVisible());
            assertEquals(ChangeCreation.DEFAULT, dialog.getCreation());
            dialog.clickOkForTest();
            assertEquals(version, "openspec instructions create --json", cli.commands().get(0));
            assertEquals(version, List.of(titles(version, "instructions-create")), notices);
        }
    }

    public void testBelowPresetsTheNoticeNamesThemAndOnlySchemasAreOffered() throws Exception {
        String older = FixtureVersions.below(FixtureVersions.versionsWith(FAMILY), OperationLifecycle.PRESET_FLOOR).getLast();
        project(older);
        LifecycleGate.setRunnerForTest((p, args) -> {
            throw new AssertionError("no lifecycle read on " + older + ": " + args.display());
        });
        NewChangeDialog dialog = newChange();
        assertEquals("Schema:", dialog.schemaLabelForTest());
        // The captured config says schema: spec-driven: the default, passing no flag, then the other schema.
        assertEquals(List.of("spec-driven (default)", "local-flow"), dialog.schemaItemsForTest());
        assertEquals(ChangeCreation.DEFAULT, dialog.getCreation());
        assertTrue(dialog.noticeForTest(), dialog.noticeForTest().startsWith("This project links presets (team, other)."
                + " OpenSpec " + older + " ignores them"));
        assertTrue("the notice is on screen, under the form", dialog.noticeShownForTest().contains(
                "OpenSpec " + older + " ignores them"));
        ProposeChangeDialog propose = new ProposeChangeDialog(getProject(), true, "Propose", "mode");
        Disposer.register(getTestRootDisposable(), propose.getDisposable());
        assertEquals(dialog.noticeForTest(), propose.noticeForTest());
    }

    public void testWithoutTheCliTheScaffoldWritesASchemaAndTheNoticeSaysSo() throws Exception {
        String version = presetReleases().getLast();
        project(version);
        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        OpenSpecSettings.getInstance(getProject()).setDefaultSchema("local-flow");
        NewChangeDialog dialog = newChange();
        assertTrue(dialog.noticeForTest(), dialog.noticeForTest().contains("Without OpenSpec, the plugin creates a plain"
                + " change with a project schema"));
        assertTrue(dialog.noticeShownForTest().contains("Without OpenSpec"));
        // The default, as new change would pick it: the config's schema (spec-driven), not the Settings default.
        assertEquals(ChangeCreation.DEFAULT, dialog.getCreation());
        com.johnnyblabs.openspec.actions.NewChangeActionTestHook.create(getProject(), "add-export", dialog.getCreation());
        VirtualFile metadata = getChangeDir("add-export").findChild(".openspec.yaml");
        assertNotNull(metadata);
        String text = VfsUtil.loadText(metadata);
        assertTrue("the config's schema, not the Settings default: " + text, text.startsWith("schema: spec-driven\n"));
        assertFalse(text, text.contains("preset:"));
    }

    /** A {@code presets} key whose names can't be read still defaults to what OpenSpec chooses: no flag. */
    public void testUnreadablePresetNamesStillDefaultToNoFlag() throws Exception {
        String version = presetReleases().getLast();
        CapturedLifecycleCli cli = project(version);
        VirtualFile file = getConfigFile();
        WriteAction.runAndWait(() -> VfsUtil.saveText(file, "schema: spec-driven\npresets: team\n"));
        NewChangeDialog dialog = newChange();
        assertEquals(List.of("Default (first linked preset)", "local-flow (schema, no preset)",
                "spec-driven (schema, no preset)"), dialog.schemaItemsForTest());
        assertEquals(ChangeCreation.DEFAULT, dialog.getCreation());
        dialog.clickOkForTest();
        assertEquals("openspec instructions create --json", cli.commands().get(0));
    }

    /** With no config.yaml, the root's config.yml is read, as upstream's resolveConfigFilePath does. */
    public void testTheConfigYmlIsReadWhenThereIsNoConfigYaml() throws Exception {
        String version = presetReleases().getLast();
        project(version);
        VirtualFile yaml = getConfigFile();
        String config = VfsUtil.loadText(yaml);
        WriteAction.runAndWait(() -> {
            VirtualFile yml = yaml.getParent().createChildData(this, "config.yml");
            VfsUtil.saveText(yml, config);
            yaml.delete(this);
        });
        assertEquals("team (default)", newChange().schemaItemsForTest().get(0));
    }

    /** A preset chosen while the CLI was there, gone when creating: an error, never a scaffold without the preset. */
    public void testAPresetWithoutTheCliIsAnErrorNotAPlainChange() throws Exception {
        project(presetReleases().getLast());
        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        List<String> errors = new ArrayList<>();
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(com.intellij.notification.Notifications.TOPIC,
                new com.intellij.notification.Notifications() {
                    @Override
                    public void notify(@org.jetbrains.annotations.NotNull com.intellij.notification.Notification n) {
                        errors.add(n.getContent());
                    }
                });
        com.johnnyblabs.openspec.actions.NewChangeActionTestHook.create(getProject(), "add-export",
                new ChangeCreation.Preset("other"));
        com.intellij.testFramework.PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
        assertNull("nothing was created", getChangeDir("add-export"));
        assertTrue(errors.toString(), errors.stream().anyMatch(e -> e.contains("The preset 'other' needs OpenSpec 2.4")));
    }

    /** Runs New Change's create with {@code creation}, answering {@code new change} from its capture; the argv it ran. */
    private List<String> created(CapturedLifecycleCli cli, ChangeCreation creation) throws Exception {
        List<List<String>> runs = new java.util.concurrent.CopyOnWriteArrayList<>();
        com.johnnyblabs.openspec.actions.NewChangeActionTestHook.setCli((p, args) -> {
            runs.add(args.requested());
            return cli.run(p, args);
        });
        com.johnnyblabs.openspec.actions.NewChangeActionTestHook.create(getProject(), "add-export", creation);
        long end = System.currentTimeMillis() + 10_000;
        while (runs.isEmpty() && System.currentTimeMillis() < end) {
            com.intellij.testFramework.PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
        }
        assertEquals(1, runs.size());
        return runs.get(0);
    }
}

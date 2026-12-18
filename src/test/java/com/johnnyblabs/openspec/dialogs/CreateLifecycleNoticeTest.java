package com.johnnyblabs.openspec.dialogs;

import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.util.Disposer;
import com.johnnyblabs.openspec.integration.OpenSpecIntegrationTestBase;
import com.johnnyblabs.openspec.services.AiToolRegistry;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.services.LifecycleGate;
import com.johnnyblabs.openspec.services.WorkflowInvocation;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.LifecycleActions;

import java.util.ArrayList;
import java.util.List;

/**
 * New Change and Propose (Direct API) create the change themselves, which runs OpenSpec directly and so no lifecycle
 * actions: with create actions configured, their OK asks first, over the still-open dialog. The reads come from the
 * 2.3.0 captures.
 */
public class CreateLifecycleNoticeTest extends OpenSpecIntegrationTestBase {

    private final List<String> events = new ArrayList<>();

    @Override
    protected void tearDown() throws Exception {
        try {
            LifecycleGate.setRunnerForTest(null);
            LifecycleGate.setChooserForTest(null);
            LifecycleGate.setHandoffForTest(null);
            LifecycleGate.setFinderForTest(null);
            if (savedDefaultSchema != null) {
                com.johnnyblabs.openspec.settings.OpenSpecSettings.getInstance(getProject()).setDefaultSchema(savedDefaultSchema[0]);
            }
        } finally {
            super.tearDown();
        }
    }

    private void configured(String capture, LifecycleGate.Choice choice) {
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), "2.3.0");
        com.johnnyblabs.openspec.services.CapturedLifecycleCli cli =
                new com.johnnyblabs.openspec.services.CapturedLifecycleCli("2.3.0/lifecycle/" + capture);
        LifecycleGate.setRunnerForTest((p, args) -> {
            events.add("read");
            return cli.run(p, args);
        });
        LifecycleGate.setFinderForTest((p, flow) ->
                new WorkflowInvocation.Found(AiToolRegistry.byName("Claude Code"), "/" + flow.skill()));
        LifecycleGate.setChooserForTest((p, parent, prepared) -> {
            events.add("notice " + prepared.flow());
            return choice;
        });
        LifecycleGate.setHandoffForTest((p, prepared, args) -> events.add("handoff " + prepared.flow().skill() + " " + args));
    }

    private NewChangeDialog newChange() {
        NewChangeDialog dialog = new NewChangeDialog(getProject());
        Disposer.register(getTestRootDisposable(), dialog.getDisposable());
        dialog.fillForTest("add-export");
        return dialog;
    }

    private ProposeChangeDialog propose(boolean directApi) {
        ProposeChangeDialog dialog = new ProposeChangeDialog(getProject(), directApi, "Propose", "mode");
        Disposer.register(getTestRootDisposable(), dialog.getDisposable());
        dialog.fillForTest("Add CSV export.", "add-export");
        return dialog;
    }

    public void testNewChangeContinueCreatesAsBefore() {
        configured("create-only", LifecycleGate.Choice.CONTINUE);
        NewChangeDialog dialog = newChange();
        dialog.clickOkForTest();
        assertEquals(List.of("read", "notice NEW_CHANGE"), events);
        assertEquals(DialogWrapper.OK_EXIT_CODE, dialog.getExitCode());
    }

    public void testNewChangeCancelKeepsTheDialogOpenWithWhatWasTyped() {
        configured("create-only", LifecycleGate.Choice.CANCEL);
        NewChangeDialog dialog = newChange();
        dialog.clickOkForTest();
        assertFalse(dialog.isDisposed());
        assertFalse(dialog.isOK());
        assertEquals("add-export", dialog.getChangeName());
    }

    public void testNewChangeHandoffClosesWithoutCreating() {
        configured("create-only", LifecycleGate.Choice.HANDOFF);
        NewChangeDialog dialog = newChange();
        dialog.clickOkForTest();
        assertEquals(List.of("read", "notice NEW_CHANGE", "handoff openspec-new-change add-export"), events);
        assertEquals("the action creates only on OK", DialogWrapper.CANCEL_EXIT_CODE, dialog.getExitCode());
        assertTrue(dialog.isDisposed());
    }

    public void testNoCreateActionsMeansNoNotice() {
        configured("archive-only", LifecycleGate.Choice.CANCEL);
        NewChangeDialog dialog = newChange();
        dialog.clickOkForTest();
        assertEquals(List.of("read"), events);
        assertEquals(DialogWrapper.OK_EXIT_CODE, dialog.getExitCode());
    }

    public void testProposeWithDirectApiHandsOffToTheProposeWorkflowWithTheDescription() {
        configured("create-only", LifecycleGate.Choice.HANDOFF);
        ProposeChangeDialog dialog = propose(true);
        dialog.clickOkForTest();
        assertEquals(List.of("read", "notice PROPOSE", "handoff openspec-propose Add CSV export. (change name: add-export)"),
                events);
        assertTrue("the dialog closes", dialog.isDisposed());
        assertFalse(dialog.isOK());
    }

    public void testProposeWithDirectApiContinueAndCancel() {
        configured("create-only", LifecycleGate.Choice.CONTINUE);
        ProposeChangeDialog ok = propose(true);
        ok.clickOkForTest();
        assertEquals(DialogWrapper.OK_EXIT_CODE, ok.getExitCode());

        configured("create-only", LifecycleGate.Choice.CANCEL);
        ProposeChangeDialog cancelled = propose(true);
        cancelled.clickOkForTest();
        assertFalse(cancelled.isDisposed());
        assertEquals("Add CSV export.", cancelled.getDescription());
    }

    public void testAProposeHandoffDialogNeverAsks() {
        configured("create-only", LifecycleGate.Choice.CANCEL);
        ProposeChangeDialog dialog = propose(false);
        dialog.clickOkForTest();
        assertEquals("the agent's propose workflow creates the change and handles the actions", List.of(), events);
        assertEquals(DialogWrapper.OK_EXIT_CODE, dialog.getExitCode());
    }

    // ---- 2.4.0+: each create flow reads with the schema its own `new change` will get ----------------------------

    private com.johnnyblabs.openspec.services.CapturedLifecycleCli presetCli(String version) {
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), version);
        com.johnnyblabs.openspec.services.CapturedLifecycleCli cli = new com.johnnyblabs.openspec.services
                .CapturedLifecycleCli(version + "/lifecycle-presets/preset-with-actions");
        LifecycleGate.setRunnerForTest(cli);
        LifecycleGate.setFinderForTest((p, flow) -> null);
        LifecycleGate.setChooserForTest((p, parent, prepared) -> {
            events.add(String.join(", ", ((com.johnnyblabs.openspec.util.LifecycleBypass.Skipped) prepared.notice()).titles()));
            return LifecycleGate.Choice.CANCEL;
        });
        return cli;
    }

    /**
     * The project's schemas, a captured {@code schemas --json} list kept to {@code names}: one hides the selector (no
     * schema passed), two show it with the config's schema as the default. The Settings default is set too, to show it
     * doesn't preselect.
     */
    private String[] savedDefaultSchema;

    private void schemas(String... names) {
        com.google.gson.JsonArray all = com.google.gson.JsonParser.parseString(
                CliFixtures.text("1.14.3/schema-commands/schemas.json")).getAsJsonArray();
        com.google.gson.JsonArray kept = new com.google.gson.JsonArray();
        for (com.google.gson.JsonElement e : all) {
            if (List.of(names).contains(e.getAsJsonObject().get("name").getAsString())) kept.add(e);
        }
        assertEquals(names.length, kept.size());
        com.johnnyblabs.openspec.services.SchemaService service = new com.johnnyblabs.openspec.services.SchemaService(getProject());
        service.seedSchemaListForTest(kept.toString());
        if (savedDefaultSchema == null) {
            savedDefaultSchema = new String[]{com.johnnyblabs.openspec.settings.OpenSpecSettings.getInstance(getProject())
                    .getDefaultSchema()};
        }
        com.johnnyblabs.openspec.settings.OpenSpecSettings.getInstance(getProject()).setDefaultSchema("spec-driven");
        com.intellij.testFramework.ServiceContainerUtil.replaceService(getProject(),
                com.johnnyblabs.openspec.services.SchemaService.class, service, getTestRootDisposable());
    }

    private static List<String> presetReleases() {
        return com.johnnyblabs.openspec.util.FixtureVersions.atLeast(com.johnnyblabs.openspec.util.FixtureVersions
                .versionsWith("lifecycle-presets", List.of("2.4.0", "2.4.1")),
                com.johnnyblabs.openspec.util.OperationLifecycle.PRESET_FLOOR);
    }

    private String expected(String version, String stem) {
        return String.join(", ", com.johnnyblabs.openspec.services.CapturedLifecycleCli.expectedTitles(
                version + "/lifecycle-presets/preset-with-actions", stem, com.johnnyblabs.openspec.util.LifecycleBypass.CREATE));
    }

    public void testOnAPresetReleaseNewChangeReadsWithTheSchemaItWillCreateWith() throws Exception {
        for (String version : presetReleases()) {
            schemas("spec-driven");
            events.clear();
            com.johnnyblabs.openspec.services.CapturedLifecycleCli cli = presetCli(version);
            newChange().clickOkForTest();
            assertEquals(version, List.of("openspec instructions create --json"), cli.commands().subList(0, 1));
            assertEquals(version, List.of(expected(version, "instructions-create")), events);

            schemas("spec-driven", "my-fork");
            events.clear();
            cli = presetCli(version);
            // The config names my-fork, so spec-driven is a schema the user picks, passing --schema.
            WriteAction.runAndWait(() -> com.intellij.openapi.vfs.VfsUtil.saveText(getConfigFile(), "schema: my-fork\n"));
            NewChangeDialog dialog = newChange();
            assertEquals(com.johnnyblabs.openspec.util.ChangeCreation.DEFAULT, dialog.getCreation());
            dialog.selectForTest("spec-driven");
            assertEquals(new com.johnnyblabs.openspec.util.ChangeCreation.Schema("spec-driven"), dialog.getCreation());
            dialog.clickOkForTest();
            assertEquals(version, "openspec instructions create --schema spec-driven --json", cli.commands().get(0));
            assertEquals(version, List.of(expected(version, "instructions-create-schema")), events);
        }
    }

    public void testOnAPresetReleaseProposeReadsWithTheSchemaItWillCreateWith() throws Exception {
        for (String version : presetReleases()) {
            schemas("spec-driven");
            events.clear();
            com.johnnyblabs.openspec.services.CapturedLifecycleCli cli = presetCli(version);
            propose(true).clickOkForTest();
            assertEquals(version, "openspec instructions create --json", cli.commands().get(0));

            schemas("spec-driven", "my-fork");
            events.clear();
            cli = presetCli(version);
            // The config names my-fork, so spec-driven is a schema the user picks, passing --schema.
            WriteAction.runAndWait(() -> com.intellij.openapi.vfs.VfsUtil.saveText(getConfigFile(), "schema: my-fork\n"));
            ProposeChangeDialog dialog = propose(true);
            assertEquals(com.johnnyblabs.openspec.util.ChangeCreation.DEFAULT, dialog.getCreation());
            dialog.selectForTest("spec-driven");
            assertEquals(new com.johnnyblabs.openspec.util.ChangeCreation.Schema("spec-driven"), dialog.getCreation());
            dialog.clickOkForTest();
            assertEquals(version, "openspec instructions create --schema spec-driven --json", cli.commands().get(0));
            assertEquals(version, List.of(expected(version, "instructions-create-schema")), events);
        }
    }
}

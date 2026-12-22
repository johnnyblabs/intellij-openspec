package com.johnnyblabs.openspec.toolwindow;

import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.ServiceContainerUtil;
import com.johnnyblabs.openspec.ai.DirectApiService;
import com.johnnyblabs.openspec.integration.OpenSpecIntegrationTestBase;
import com.johnnyblabs.openspec.model.ArtifactInstruction;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.services.ArtifactOrchestrationService;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;

import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The run Propose and Fast-Forward start in the workflow panel, against real CLI output: a change on a schema with one
 * artifact past the apply gate ({@code fixtures/cli/2.1.1/new-change-past-apply/}). The run generates the
 * apply-required artifacts, stops once the change is ready to apply, says so, and then runs what follows. The fed
 * status follows the files the run writes, so each step reads its captured status. Also the creation step itself:
 * without the CLI, Propose scaffolds the change as {@code openspec new change} does; Fast-Forward, which needs the
 * CLI, reports the failure and creates nothing.
 */
public class ProposeRunPanelTest extends OpenSpecIntegrationTestBase {

    /** The newest release that captured lifecycle/: a re-capture of a newer release moves the replay to it. */
    private static final String NEWEST = com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("lifecycle", java.util.List.of("2.3.0", "2.4.0", "2.4.1")).getLast();

    private static final String CHANGE = "retro-demo";
    private static final String REQUEST = "Add a retro step to every change.";
    private static final String CAPTURED_CHANGE_DIR = "/fixture/demo-project/openspec/changes/retro-demo";

    private Path changeDir;
    private WorkflowActionPanel workflowPanel;
    private final List<String> generated = new ArrayList<>();
    private final List<String> requests = new ArrayList<>();

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        Path root = Files.createTempDirectory("openspec-propose-run").toRealPath();
        com.intellij.openapi.vfs.newvfs.impl.VfsRootAccess.allowRootAccess(getTestRootDisposable(), root.toString());
        changeDir = root.resolve(CHANGE);
        Files.createDirectories(changeDir);
        LocalFileSystem.getInstance().refreshAndFindFileByNioFile(changeDir);

        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        ChangeService changes = mock(ChangeService.class);
        when(changes.getActiveChanges()).thenReturn(List.of(new Change(CHANGE, changeDir.toString())));
        ServiceContainerUtil.replaceService(getProject(), ChangeService.class, changes, getTestRootDisposable());

        String dir = changeDir.toString().replace('\\', '/');
        ArtifactOrchestrationService orchestration = getProject().getService(ArtifactOrchestrationService.class);
        orchestration.setStatusCliForTest((p, cliArgs) -> {
            List<String> args = cliArgs.requested();
            try {
                if (args.get(0).equals("status")) {
                    return new CliRunner.CliResult(0, fixture("status-step" + written() + ".json"), "");
                }
                if (args.get(0).equals("instructions")) {
                    return new CliRunner.CliResult(0,
                            fixture("instructions-" + args.get(1) + ".json").replace(CAPTURED_CHANGE_DIR, dir), "");
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            return new CliRunner.CliResult(1, "", "not fed: " + String.join(" ", args));
        });
        Disposer.register(getTestRootDisposable(), () -> {
            orchestration.setStatusCliForTest(null);
            orchestration.invalidateAllCaches();
        });

        DirectApiService api = mock(DirectApiService.class);
        when(api.isConfigured()).thenReturn(true);
        when(api.generate(any(), any())).thenAnswer(inv -> {
            String id = ((ArtifactInstruction) inv.getArgument(0)).artifactId();
            generated.add(id);
            requests.add(inv.getArgument(1));
            return id.equals("specs") ? "<!-- file: specs/demo/spec.md -->\n## ADDED Requirements\n" : "# " + id + "\n";
        });
        ServiceContainerUtil.replaceService(getProject(), DirectApiService.class, api, getTestRootDisposable());

        DefaultTreeModel model = new DefaultTreeModel(new DefaultMutableTreeNode("OpenSpec"));
        OpenSpecToolWindowPanel panel = new OpenSpecToolWindowPanel(getProject(), () -> model);
        Disposer.register(getTestRootDisposable(), panel);
        waitFor(() -> panel.treeModelForTest() == model);
        workflowPanel = panel.workflowPanelForTest();
        workflowPanel.setActiveChange(CHANGE);
        waitFor(() -> CHANGE.equals(workflowPanel.activeChangeForTest()));
        dispatch();
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            WorkflowActionPanel.setNewChangeCliForTest(null);
            com.johnnyblabs.openspec.services.LifecycleGate.setRunnerForTest(null);
            com.johnnyblabs.openspec.services.LifecycleGate.setChooserForTest(null);
            com.johnnyblabs.openspec.services.LifecycleGate.setHandoffForTest(null);
            com.johnnyblabs.openspec.services.LifecycleGate.setFinderForTest(null);
            if (workflowPanel != null) workflowPanel.disposeForTest();
            if (workflowPanel != null) PanelStatusTestSupport.awaitIdle(workflowPanel);
            if (changeDir != null) {
                deleteTree(changeDir.getParent());
                LocalFileSystem.getInstance().refreshNioFiles(List.of(changeDir.getParent()), false, true, null);
            }
        } finally {
            super.tearDown();
        }
    }

    /** A 2.3 CLI whose lifecycle actions are the capture's, a tool with every workflow, and {@code choice} answered. */
    /** The commands the gate ran, as a user would type them. */
    private com.johnnyblabs.openspec.services.CapturedLifecycleCli gateCli;

    private List<String> gateOn(String capture, com.johnnyblabs.openspec.services.LifecycleGate.Choice choice) {
        List<String> events = new java.util.concurrent.CopyOnWriteArrayList<>();
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), NEWEST);
        gateCli = new com.johnnyblabs.openspec.services.CapturedLifecycleCli(NEWEST + "/lifecycle/" + capture)
                .withChange(CHANGE, "demo");
        com.johnnyblabs.openspec.services.LifecycleGate.setRunnerForTest(gateCli);
        com.johnnyblabs.openspec.services.LifecycleGate.setFinderForTest((p, flow) ->
                new com.johnnyblabs.openspec.services.WorkflowInvocation.Found(
                        com.johnnyblabs.openspec.services.AiToolRegistry.byName("Claude Code"), "/" + flow.skill()));
        com.johnnyblabs.openspec.services.LifecycleGate.setChooserForTest((p, parent, prepared) -> {
            events.add("notice " + prepared.flow());
            return choice;
        });
        com.johnnyblabs.openspec.services.LifecycleGate.setHandoffForTest((p, prepared, args) ->
                events.add("handoff " + prepared.flow().skill() + " " + args));
        return events;
    }

    /** The Fast-Forward form with create actions configured (the 2.3.0 create-only capture), answering {@code choice}. */
    private List<String> ffGo(com.johnnyblabs.openspec.services.LifecycleGate.Choice choice) {
        List<String> events = gateOn("create-only", choice);
        WorkflowActionPanel.setNewChangeCliForTest((p, args) -> {
            events.add("new change");
            return new CliRunner.CliResult(1, "", "stop here");
        });
        workflowPanel.ffGoForTest(REQUEST);
        dispatch();
        return events;
    }

    public void testFastForwardAsksBeforeCreatingAndCancelLeavesTheForm() throws Exception {
        assertEquals(List.of("notice FAST_FORWARD"), ffGo(com.johnnyblabs.openspec.services.LifecycleGate.Choice.CANCEL));
        // On a preset release Fast-Forward reads the create answer for the schema it then creates with (none here).
        assertEquals(List.of("openspec instructions create --json"), gateCli.commands());
        assertTrue("the form still takes input", workflowPanel.ffFormEnabledForTest());
        assertTrue("and is still open", workflowPanel.ffInputActiveForTest());
    }

    public void testFastForwardHandsOffToTheFfWorkflowWithTheDescription() throws Exception {
        List<String> events = ffGo(com.johnnyblabs.openspec.services.LifecycleGate.Choice.HANDOFF);
        assertEquals(List.of("notice FAST_FORWARD", "handoff openspec-ff-change " + REQUEST), events);
        assertFalse("the form closes", workflowPanel.ffInputActiveForTest());
        Thread.sleep(300);
        dispatch();
        assertFalse("nothing is created", events.contains("new change"));
    }

    public void testThePanelsArchiveAsksTheGateFirst() throws Exception {
        List<String> started = new java.util.concurrent.CopyOnWriteArrayList<>();
        com.johnnyblabs.openspec.services.ArchiveDispatch.setStarterForTest((p, change, sync, done, error) ->
                started.add(change.getName()));
        try {
            List<String> events = gateOn("archive-only", com.johnnyblabs.openspec.services.LifecycleGate.Choice.CANCEL);
            workflowPanel.archiveForTest();
            dispatch();
            assertEquals(List.of("notice ARCHIVE"), events);
            assertEquals("the panel reads its own change's archive answer",
                    List.of("openspec instructions archive --change " + CHANGE + " --json"), gateCli.commands());
            assertEquals("Cancel archives nothing", List.of(), started);

            gateOn("archive-only", com.johnnyblabs.openspec.services.LifecycleGate.Choice.CONTINUE);
            workflowPanel.archiveForTest();
            dispatch();
            assertEquals(List.of(CHANGE), started);
        } finally {
            com.johnnyblabs.openspec.services.ArchiveDispatch.setStarterForTest(null);
        }
    }

    /**
     * In a project linking presets on 2.4 ({@code new-change-presets}), the form opened offers them, the default first,
     * and Go reads and creates with no flag, or with {@code --preset} for another preset: each command is answered from
     * its own capture, so a wrong flag has none.
     */
    public void testFastForwardKeepsTheLinkedPresetByDefaultAndPassesAnotherOne() throws Exception {
        String version = com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("new-change-presets").getLast();
        String config = com.johnnyblabs.openspec.util.CliFixtures.text(version + "/new-change-presets/config.yaml");
        com.intellij.openapi.vfs.VirtualFile file = getConfigFile();
        com.intellij.openapi.application.WriteAction.runAndWait(() -> com.intellij.openapi.vfs.VfsUtil.saveText(file, config));
        com.johnnyblabs.openspec.services.SchemaService schemas = new com.johnnyblabs.openspec.services.SchemaService(getProject());
        schemas.seedSchemaListForTest(com.johnnyblabs.openspec.util.CliFixtures.text(version + "/new-change-presets/schemas.json"));
        ServiceContainerUtil.replaceService(getProject(), com.johnnyblabs.openspec.services.SchemaService.class, schemas,
                getTestRootDisposable());
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), version);
        String name = WorkflowActionPanel.deriveKebabName(REQUEST);
        for (int item : new int[]{0, 1}) {
            com.johnnyblabs.openspec.services.CapturedLifecycleCli cli =
                    new com.johnnyblabs.openspec.services.CapturedLifecycleCli(version + "/new-change-presets");
            com.johnnyblabs.openspec.services.LifecycleGate.setRunnerForTest(cli);
            com.johnnyblabs.openspec.services.LifecycleGate.setFinderForTest((p, flow) -> null);
            com.johnnyblabs.openspec.services.LifecycleGate.setChooserForTest((p, parent, prepared) ->
                    com.johnnyblabs.openspec.services.LifecycleGate.Choice.CONTINUE);
            List<List<String>> runs = new java.util.concurrent.CopyOnWriteArrayList<>();
            WorkflowActionPanel.setNewChangeCliForTest((p, args) -> {
                runs.add(args.requested());
                return new CliRunner.CliResult(1, "", "stop here");
            });
            workflowPanel.activateFfInput();
            waitFor(() -> workflowPanel.ffChoiceForTest().combo().getItemCount() > 0
                    && workflowPanel.ffChoiceForTest().combo().getItemAt(0).label().equals("team (default)"));
            dispatch();
            com.johnnyblabs.openspec.dialogs.SchemaChoice choice = workflowPanel.ffChoiceForTest();
            assertEquals("Preset or schema:", choice.label());
            assertEquals("team (default)", choice.combo().getItemAt(0).label());
            choice.combo().setSelectedIndex(item);
            workflowPanel.ffGoForTest(REQUEST);
            waitFor(() -> !runs.isEmpty());
            if (item == 0) {
                assertEquals(List.of("openspec instructions create --json", "openspec lifecycle actions --json"),
                        cli.commands());
                assertEquals(List.of("new", "change", name), runs.get(0));
            } else {
                assertEquals(List.of("openspec instructions create --preset other --json"), cli.commands());
                assertEquals(List.of("new", "change", name, "--preset", "other"), runs.get(0));
            }
            dispatch();
        }
    }

    /**
     * With no presets, the FF form's default is the schema the config names ({@code new-change-schema}'s
     * {@code schema-second}: the change records {@code beta-flow}, listed second), passing no flag, the tooltip says
     * where it comes from, and the Settings default doesn't preselect.
     */
    public void testFastForwardDefaultsToTheConfigsSchema() throws Exception {
        String version = com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("new-change-schema/scenarios.json",
                List.of("2.4.1")).getLast();
        com.google.gson.JsonObject layout = null;
        for (com.google.gson.JsonElement e : com.google.gson.JsonParser.parseString(com.johnnyblabs.openspec.util.CliFixtures
                .text(version + "/new-change-schema/scenarios.json")).getAsJsonObject().getAsJsonArray("layouts")) {
            if (e.getAsJsonObject().get("name").getAsString().equals("schema-second")) layout = e.getAsJsonObject();
        }
        assertNotNull(layout);
        String config = layout.get("config").getAsString();
        com.intellij.openapi.vfs.VirtualFile file = getConfigFile();
        com.intellij.openapi.application.WriteAction.runAndWait(() -> com.intellij.openapi.vfs.VfsUtil.saveText(file, config));
        com.johnnyblabs.openspec.services.SchemaService schemas = new com.johnnyblabs.openspec.services.SchemaService(getProject());
        schemas.seedSchemaListForTest(layout.getAsJsonObject("schemas").get("stdout").getAsString());
        ServiceContainerUtil.replaceService(getProject(), com.johnnyblabs.openspec.services.SchemaService.class, schemas,
                getTestRootDisposable());
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), version);
        com.johnnyblabs.openspec.settings.OpenSpecSettings settings = com.johnnyblabs.openspec.settings.OpenSpecSettings.getInstance(getProject());
        String saved = settings.getDefaultSchema();
        settings.setDefaultSchema("alpha-flow");
        try {
            workflowPanel.activateFfInput();
            waitFor(() -> workflowPanel.ffChoiceForTest().combo().getItemCount() > 0);
            dispatch();
            com.johnnyblabs.openspec.dialogs.SchemaChoice choice = workflowPanel.ffChoiceForTest();
            assertEquals(layout.get("change_schema").getAsString() + " (default)", choice.combo().getItemAt(0).label());
            assertEquals(List.of("beta-flow (default)", "alpha-flow", "spec-driven", "zeta-flow"),
                    java.util.stream.IntStream.range(0, choice.combo().getItemCount())
                            .mapToObj(i -> choice.combo().getItemAt(i).label()).toList());
            assertEquals(com.johnnyblabs.openspec.util.ChangeCreation.DEFAULT, choice.selected());
            assertEquals(com.johnnyblabs.openspec.util.CreationOptions.SCHEMA_TOOLTIP, choice.combo().getToolTipText());
            assertNull(choice.notice());
            choice.selectForTest("alpha-flow");
            assertEquals(new com.johnnyblabs.openspec.util.ChangeCreation.Schema("alpha-flow"), choice.selected());
        } finally {
            settings.setDefaultSchema(saved);
        }
    }

    public void testFastForwardContinueCreatesTheChangeAsBefore() throws Exception {
        List<String> events = ffGo(com.johnnyblabs.openspec.services.LifecycleGate.Choice.CONTINUE);
        waitFor(() -> events.contains("new change"));
        assertEquals(List.of("notice FAST_FORWARD", "new change"), events);
    }

    public void testTheRunStopsOnceTheChangeIsReadyToApplyAndSaysSo() throws Exception {
        AtomicInteger after = new AtomicInteger();
        workflowPanel.startFastForwardGeneration(CHANGE, REQUEST, after::incrementAndGet);
        waitFor(() -> after.get() == 1);
        dispatch();

        assertEquals(List.of("proposal", "specs", "design", "tasks"), generated);
        assertEquals("every artifact of the run carries the request", List.of(REQUEST, REQUEST, REQUEST, REQUEST), requests);
        assertFalse("the artifact past the apply gate is left", Files.exists(changeDir.resolve("retro.md")));
        assertEquals("✓ Ready to apply", workflowPanel.verifyStatusTextForTest());
        assertEquals("what follows runs once", 1, after.get());
    }

    public void testWithoutTheCliProposeScaffoldsTheChangeAndStartsTheRun() throws Exception {
        List<String> errors = new ArrayList<>();
        AtomicInteger created = new AtomicInteger();
        workflowPanel.proposeAndGenerate("add-retro", REQUEST, com.johnnyblabs.openspec.util.ChangeCreation.DEFAULT, true, errors::add, created::incrementAndGet, null);
        waitFor(() -> created.get() == 1);

        assertEquals(List.of(), errors);
        VirtualFile change = OpenSpecFileUtil.getChangesDir(getProject()).findChild("add-retro");
        assertNotNull("the change was created", change);
        assertEquals(List.of(".openspec.yaml"),
                java.util.Arrays.stream(change.getChildren()).map(VirtualFile::getName).toList());
        assertEquals("add-retro", workflowPanel.activeChangeForTest());
        waitFor(() -> !generated.isEmpty());
        assertEquals("the run started with the request", REQUEST, requests.get(0));
    }

    /**
     * A name OpenSpec's new change refuses (captured in {@code new-change-names}) is refused in its words before
     * anything is made, with or without the CLI: no folder, no {@code new change} run, no rewritten name.
     */
    public void testProposeRefusesANameTheCliRefusesAndCreatesNothing() throws Exception {
        List<String> runs = new java.util.concurrent.CopyOnWriteArrayList<>();
        WorkflowActionPanel.setNewChangeCliForTest((p, args) -> {
            runs.add("new change");
            return new CliRunner.CliResult(0, "", "");
        });
        for (boolean cli : List.of(false, true)) {
            if (cli) CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), NEWEST);
            List<String> errors = new java.util.concurrent.CopyOnWriteArrayList<>();
            AtomicInteger created = new AtomicInteger();
            workflowPanel.proposeAndGenerate("Add Auth", REQUEST, com.johnnyblabs.openspec.util.ChangeCreation.DEFAULT,
                    true, errors::add, created::incrementAndGet, null);
            dispatch();
            assertEquals("cli " + cli, List.of("Change name must be lowercase (use kebab-case)"), errors);
            assertEquals(0, created.get());
        }
        assertEquals(List.of(), runs);
        VirtualFile changes = OpenSpecFileUtil.getChangesDir(getProject());
        assertTrue(changes == null || (changes.findChild("Add Auth") == null && changes.findChild("add-auth") == null));
    }

    /** The Fast-Forward form says a refused name in its status line and stays open, before the gate asks anything. */
    public void testFastForwardRefusesANameInTheFormBeforeAsking() throws Exception {
        List<String> events = gateOn("create-only", com.johnnyblabs.openspec.services.LifecycleGate.Choice.CONTINUE);
        WorkflowActionPanel.setNewChangeCliForTest((p, args) -> {
            events.add("new change");
            return new CliRunner.CliResult(1, "", "stop here");
        });
        workflowPanel.ffGoForTest(REQUEST, "add--auth");
        dispatch();
        assertEquals(List.of(), events);
        assertEquals("Change name cannot contain consecutive hyphens", workflowPanel.ffStatusTextForTest());
        assertTrue("the form still takes input", workflowPanel.ffFormEnabledForTest());
        assertTrue("and is still open", workflowPanel.ffInputActiveForTest());
    }

    /** With no name typed, a derived name the release refuses is quoted, with a prompt to type one. */
    public void testFastForwardQuotesARefusedDerivedName() throws Exception {
        List<String> events = gateOn("create-only", com.johnnyblabs.openspec.services.LifecycleGate.Choice.CONTINUE);
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), "1.6.0");
        WorkflowActionPanel.setNewChangeCliForTest((p, args) -> {
            events.add("new change");
            return new CliRunner.CliResult(1, "", "stop here");
        });
        workflowPanel.ffGoForTest("2FA for admins", "");
        dispatch();
        assertEquals(List.of(), events);
        assertEquals("The name derived from your description, \"2fa-for-admins\", isn't valid: Change name must start "
                + "with a letter. Type a name.", workflowPanel.ffStatusTextForTest());
    }

    /** Without the CLI, Propose's scaffold writes the chosen schema, and refuses a chosen preset it can't apply. */
    public void testWithoutTheCliTheScaffoldWritesTheChosenSchemaAndRefusesAPreset() throws Exception {
        List<String> errors = new java.util.concurrent.CopyOnWriteArrayList<>();
        AtomicInteger created = new AtomicInteger();
        workflowPanel.proposeAndGenerate("add-retro", REQUEST, new com.johnnyblabs.openspec.util.ChangeCreation.Schema("with-retro"),
                true, errors::add, created::incrementAndGet, null);
        waitFor(() -> created.get() == 1);
        VirtualFile metadata = OpenSpecFileUtil.getChangesDir(getProject()).findChild("add-retro").findChild(".openspec.yaml");
        assertTrue(com.intellij.openapi.vfs.VfsUtil.loadText(metadata).startsWith("schema: with-retro\n"));

        workflowPanel.proposeAndGenerate("by-preset", REQUEST, new com.johnnyblabs.openspec.util.ChangeCreation.Preset("other"),
                true, errors::add, created::incrementAndGet, null);
        dispatch();
        assertEquals(1, created.get());
        assertTrue(errors.toString(), errors.size() == 1 && errors.get(0).contains("The preset 'other' needs OpenSpec 2.4"));
        assertNull(OpenSpecFileUtil.getChangesDir(getProject()).findChild("by-preset"));
    }

    /** Without a provider and key, the FF form says so and names the Settings… action, as the action's tooltip does. */
    public void testFastForwardWithoutAProviderNamesTheSettingsAction() {
        DirectApiService unconfigured = mock(DirectApiService.class);
        when(unconfigured.isConfigured()).thenReturn(false);
        ServiceContainerUtil.replaceService(getProject(), DirectApiService.class, unconfigured, getTestRootDisposable());
        workflowPanel.activateFfInput();
        dispatch();
        List<String> texts = com.intellij.util.ui.UIUtil.findComponentsOfType(workflowPanel, javax.swing.JLabel.class).stream()
                .map(javax.swing.JLabel::getText).toList();
        assertTrue(texts.toString(), texts.contains(
                "Needs a Direct API provider and API key: set them in OpenSpec \u2192 Settings\u2026"));

        // Once a provider is set, opening the form again drops the reason.
        when(unconfigured.isConfigured()).thenReturn(true);
        workflowPanel.activateFfInput();
        dispatch();
        assertFalse(com.intellij.util.ui.UIUtil.findComponentsOfType(workflowPanel, javax.swing.JLabel.class).stream()
                .map(javax.swing.JLabel::getText).toList().contains(
                        "Needs a Direct API provider and API key: set them in OpenSpec \u2192 Settings\u2026"));
    }

    /** On a release below 2.4 the FF form, once open, shows the won't-apply notice, though it has one schema. */
    public void testFastForwardShowsTheNoticeWhenPresetsWontApply() throws Exception {
        String older = com.johnnyblabs.openspec.util.FixtureVersions.below(
                com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("new-change-presets"),
                com.johnnyblabs.openspec.util.OperationLifecycle.PRESET_FLOOR).getLast();
        String config = com.johnnyblabs.openspec.util.CliFixtures.text(older + "/new-change-presets/config.yaml");
        com.intellij.openapi.vfs.VirtualFile file = getConfigFile();
        com.intellij.openapi.application.WriteAction.runAndWait(() -> com.intellij.openapi.vfs.VfsUtil.saveText(file, config));
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), older);
        workflowPanel.activateFfInput();
        waitFor(() -> workflowPanel.ffChoiceForTest().notice() != null);
        dispatch();
        List<String> notices = com.intellij.util.ui.UIUtil.findComponentsOfType(workflowPanel, javax.swing.JLabel.class).stream()
                .filter(l -> "Preset notice".equals(l.getAccessibleContext().getAccessibleName()))
                .map(javax.swing.JLabel::getText).toList();
        assertEquals(1, notices.size());
        assertTrue(notices.get(0), notices.get(0).contains("OpenSpec " + older + " ignores them"));
    }

    public void testFastForwardNeedsTheCliAndCreatesNothingWithoutIt() throws Exception {
        List<String> errors = new java.util.concurrent.CopyOnWriteArrayList<>();
        AtomicInteger created = new AtomicInteger();
        WorkflowActionPanel.setNewChangeCliForTest((project, args) -> {
            throw new CliRunner.CliException("OpenSpec CLI not found");
        });
        workflowPanel.proposeAndGenerate("ff-without-cli", REQUEST, com.johnnyblabs.openspec.util.ChangeCreation.DEFAULT, false, errors::add, created::incrementAndGet, null);
        waitFor(() -> !errors.isEmpty());
        assertTrue(errors.toString(), errors.get(0).contains("OpenSpec CLI not found"));

        assertEquals(0, created.get());
        VirtualFile changes = OpenSpecFileUtil.getChangesDir(getProject());
        assertNull(changes == null ? null : changes.findChild("ff-without-cli"));
        assertTrue(generated.isEmpty());
    }

    public void testWithTheCliItRunsNewChangeWithTheSchemaThenStartsTheRun() throws Exception {
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), "2.1.1");
        List<List<String>> runs = new java.util.concurrent.CopyOnWriteArrayList<>();
        WorkflowActionPanel.setNewChangeCliForTest((project, args) -> {
            runs.add(args.requested());
            return new CliRunner.CliResult(0, "", "");
        });
        AtomicInteger created = new AtomicInteger();
        workflowPanel.proposeAndGenerate(CHANGE, REQUEST, new com.johnnyblabs.openspec.util.ChangeCreation.Schema("with-retro"), true, e -> fail(e), created::incrementAndGet, null);
        waitFor(() -> created.get() == 1);

        assertEquals(1, runs.size());
        assertTrue(runs.get(0).toString(), runs.get(0).containsAll(List.of("new", "change", CHANGE, "--schema", "with-retro")));
        assertFalse("never --description, which writes a README", runs.get(0).contains("--description"));
        waitFor(() -> !generated.isEmpty());
    }

    // --- helpers ---

    /** How many of the change's artifacts are on disk, in schema order. */
    private int written() throws IOException {
        int n = 0;
        if (Files.exists(changeDir.resolve("proposal.md"))) n++;
        if (Files.exists(changeDir.resolve("specs/demo/spec.md"))) n++;
        if (Files.exists(changeDir.resolve("design.md"))) n++;
        if (Files.exists(changeDir.resolve("tasks.md"))) n++;
        if (Files.exists(changeDir.resolve("retro.md"))) n++;
        return n;
    }

    private static String fixture(String name) throws IOException {
        return Files.readString(Path.of("src/test/resources/fixtures/cli/2.1.1/new-change-past-apply/" + name));
    }

    private static void waitFor(BooleanSupplier condition) throws InterruptedException {
        long end = System.currentTimeMillis() + 15_000;
        while (!condition.getAsBoolean() && System.currentTimeMillis() < end) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
        }
        assertTrue("timed out", condition.getAsBoolean());
    }

    private static void dispatch() {
        for (int i = 0; i < 5; i++) PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        }
    }
}

package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.ai.DeliveryMode;
import com.johnnyblabs.openspec.integration.OpenSpecIntegrationTestBase;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.LifecycleActions;
import com.johnnyblabs.openspec.util.LifecycleBypass;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * {@link LifecycleGate}: when a bypassing flow asks, what each answer does, and that a CLI without
 * {@code lifecycle actions} is never asked. Every read replays a capture found by its command's argv
 * ({@link CapturedLifecycleCli}); the preset cases come from {@code <v>/lifecycle-presets/}, and what each flow should
 * name is computed from the capture of the command it runs.
 */
public class LifecycleGatePlatformTest extends OpenSpecIntegrationTestBase {

    /** The newest release that captured lifecycle/: a re-capture of a newer release moves the replay to it. */
    private static final String NEWEST = com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("lifecycle", java.util.List.of("2.3.0", "2.4.0", "2.4.1")).getLast();

    private CapturedLifecycleCli cli = new CapturedLifecycleCli("none");

    /** Every release that captured lifecycle-presets/: 2.3.0 is the baseline, presets arrive in 2.4.0. */
    private static final List<String> PRESET_CAPTURES = com.johnnyblabs.openspec.util.FixtureVersions.versionsWith(
            "lifecycle-presets", List.of("2.3.0", "2.4.0", "2.4.1"));
    private static final List<String> PRESET_RELEASES = com.johnnyblabs.openspec.util.FixtureVersions.atLeast(
            PRESET_CAPTURES, com.johnnyblabs.openspec.util.OperationLifecycle.PRESET_FLOOR);
    private static final List<String> BEFORE_PRESETS = com.johnnyblabs.openspec.util.FixtureVersions.below(
            PRESET_CAPTURES, com.johnnyblabs.openspec.util.OperationLifecycle.PRESET_FLOOR);
    private final List<LifecycleGate.Prepared> asked = new ArrayList<>();
    private final List<String> handedOff = new ArrayList<>();

    @Override
    protected void tearDown() throws Exception {
        try {
            LifecycleGate.setRunnerForTest(null);
            LifecycleGate.setChooserForTest(null);
            LifecycleGate.setHandoffForTest(null);
        } finally {
            super.tearDown();
        }
    }

    /** A CLI of {@code version} that answers each command with its capture in {@code <version>/lifecycle/<name>/}. */
    private void readsCapture(String version, String name) {
        readsFolder(version, version + "/lifecycle/" + name);
    }

    private void readsFolder(String version, String folder) {
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), version);
        cli = new CapturedLifecycleCli(folder);
        LifecycleGate.setRunnerForTest(cli);
    }

    /** The input each flow's own command takes in these captures: the change {@code demo}, or no schema. */
    private static String input(LifecycleGate.Flow flow) {
        return flow.prefix().equals(LifecycleBypass.CREATE) ? null : "demo";
    }

    private LifecycleGate.Prepared prepare(LifecycleGate.Flow flow) {
        return LifecycleGate.prepare(getProject(), flow, input(flow));
    }

    private void answers(LifecycleGate.Choice choice) {
        LifecycleGate.setChooserForTest((p, parent, prepared) -> {
            asked.add(prepared);
            return choice;
        });
        LifecycleGate.setHandoffForTest((p, prepared, args) -> handedOff.add(prepared.flow().skill() + " " + args));
    }

    private static WorkflowInvocation.Found claude(String skill) {
        return new WorkflowInvocation.Found(AiToolRegistry.byName("Claude Code"), "/" + skill);
    }

    public void testACliWithoutLifecycleActionsIsNeverRead() {
        readsCapture("2.2.0", "archive-only");
        LifecycleGate.Prepared prepared = prepare(LifecycleGate.Flow.ARCHIVE);
        assertEquals(0, cli.commands().size());
        assertFalse(prepared.asks());

        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        assertFalse(prepare(LifecycleGate.Flow.ARCHIVE).asks());
        assertEquals(0, cli.commands().size());
    }

    public void testNothingOnTheBypassedHooksNeverAsks() {
        readsCapture(NEWEST, "create-only");
        answers(LifecycleGate.Choice.CANCEL);
        LifecycleGate.Prepared prepared = prepare(LifecycleGate.Flow.ARCHIVE);
        assertEquals(1, cli.commands().size());
        assertTrue(LifecycleGate.proceed(getProject(), prepared, "demo", null));
        assertTrue(asked.isEmpty());

        readsCapture(NEWEST, "unconfigured");
        assertTrue(LifecycleGate.proceed(getProject(),
                prepare(LifecycleGate.Flow.NEW_CHANGE), "demo", null));
        assertTrue(asked.isEmpty());
    }

    public void testConfiguredActionsAskAndEachAnswerDoesWhatItSays() {
        readsCapture(NEWEST, "archive-only");
        LifecycleGate.Prepared read = prepare(LifecycleGate.Flow.ARCHIVE);
        assertTrue(read.asks());
        assertEquals(List.of("Validate strictly", "Draft release notes"),
                ((LifecycleBypass.Skipped) read.notice()).titles());
        LifecycleGate.Prepared withTool = new LifecycleGate.Prepared(read.flow(), read.notice(),
                claude(WorkflowInvocation.ARCHIVE_SKILL), DeliveryMode.CLIPBOARD);

        answers(LifecycleGate.Choice.CONTINUE);
        assertTrue(LifecycleGate.proceed(getProject(), withTool, "demo", null));
        answers(LifecycleGate.Choice.CANCEL);
        assertFalse(LifecycleGate.proceed(getProject(), withTool, "demo", null));
        assertTrue(handedOff.isEmpty());
        answers(LifecycleGate.Choice.HANDOFF);
        assertFalse(LifecycleGate.proceed(getProject(), withTool, "demo", null));
        assertEquals(List.of("openspec-archive-change demo"), handedOff);
        assertEquals(3, asked.size());
    }

    /** The archive skill {@code version}'s init writes, installed for Claude Code in the project. */
    private void installArchiveSkill(String version) throws Exception {
        String text = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(
                        com.johnnyblabs.openspec.util.FixtureVersions.CLI.resolve(version).resolve("skill-2x/init-texts.json")))
                .getAsJsonObject().getAsJsonObject("cases").getAsJsonObject("all")
                .getAsJsonObject(WorkflowInvocation.ARCHIVE_SKILL).get("text").getAsString();
        writeArchiveSkill(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private void writeArchiveSkill(byte[] content) throws Exception {
        java.nio.file.Path skill = java.nio.file.Path.of(getProject().getBasePath(), ".claude/skills",
                WorkflowInvocation.ARCHIVE_SKILL, "SKILL.md");
        java.nio.file.Files.createDirectories(skill.getParent());
        java.nio.file.Files.write(skill, content);
        com.intellij.openapi.vfs.LocalFileSystem.getInstance().refreshAndFindFileByNioFile(skill);
    }

    /** The newest release whose skills predate lifecycle actions, from the captured init texts. */
    private static String newestBeforeLifecycle() {
        return com.johnnyblabs.openspec.util.FixtureVersions.below(com.johnnyblabs.openspec.util.FixtureVersions.versionsWith(
                "skill-2x/init-texts.json", List.of("2.2.0", "2.3.0")), com.johnnyblabs.openspec.util.LifecycleActions.CLI_FLOOR)
                .getLast();
    }

    public void testAnArchiveSkillThatPredatesLifecycleActionsIsNotOffered() throws Exception {
        try {
            readsCapture(NEWEST, "archive-only");
            installArchiveSkill(newestBeforeLifecycle());
            LifecycleGate.Prepared prepared = prepare(LifecycleGate.Flow.ARCHIVE);

            assertNotNull("Claude Code has the archive workflow", prepared.found());
            assertTrue(prepared.foundPredates());
            assertFalse(prepared.offersHandoff());
            assertEquals(List.of("Archive Here", "Cancel"), com.johnnyblabs.openspec.dialogs.LifecycleNotice.options(prepared));
            answers(LifecycleGate.Choice.HANDOFF);
            assertFalse(LifecycleGate.proceed(getProject(), prepared, "demo", null));
            assertTrue("a handoff that isn't offered is never delivered", handedOff.isEmpty());
        } finally {
            com.johnnyblabs.openspec.LightProjectDisk.delete(getProject(), ".claude");
        }
    }

    public void testAnArchiveSkillThatRunsThemIsOffered() throws Exception {
        try {
            readsCapture(NEWEST, "archive-only");
            installArchiveSkill(NEWEST);
            LifecycleGate.Prepared prepared = prepare(LifecycleGate.Flow.ARCHIVE);

            assertFalse(prepared.foundPredates());
            assertTrue(prepared.offersHandoff());
            assertEquals(List.of("Archive Here", "Archive with Claude Code\u2026", "Cancel"),
                    com.johnnyblabs.openspec.dialogs.LifecycleNotice.options(prepared));
        } finally {
            com.johnnyblabs.openspec.LightProjectDisk.delete(getProject(), ".claude");
        }
    }

    public void testASkillItCantReadKeepsTheOffer() throws Exception {
        try {
            readsCapture(NEWEST, "archive-only");
            writeArchiveSkill(new byte[] {(byte) 0xC3, (byte) 0x28, 'x'}); // not UTF-8
            LifecycleGate.Prepared prepared = prepare(LifecycleGate.Flow.ARCHIVE);

            assertNotNull(prepared.found());
            assertTrue(prepared.offersHandoff());
        } finally {
            com.johnnyblabs.openspec.LightProjectDisk.delete(getProject(), ".claude");
        }
    }

    public void testACommandFileHandoffPredatesLifecycleActions() {
        WorkflowInvocation.Found command = new WorkflowInvocation.Found(AiToolRegistry.byName("Claude Code"),
                "/opsx:archive", java.nio.file.Path.of(getProject().getBasePath(), ".claude/commands/opsx/archive.md"), true);
        assertTrue("only 1.x writes command files", LifecycleGate.predatesLifecycle(command));
        assertFalse("an unknown file keeps the offer", LifecycleGate.predatesLifecycle(
                new WorkflowInvocation.Found(AiToolRegistry.byName("Claude Code"), "/openspec-archive-change")));
    }

    public void testWithNoToolForTheWorkflowThereIsNoHandoff() {
        readsCapture(NEWEST, "archive-only");
        LifecycleGate.Prepared read = prepare(LifecycleGate.Flow.ARCHIVE);
        LifecycleGate.Prepared noTool = new LifecycleGate.Prepared(read.flow(), read.notice(), null, DeliveryMode.CLIPBOARD);
        assertFalse(noTool.offersHandoff());
        answers(LifecycleGate.Choice.HANDOFF);
        assertFalse("a handoff that can't be offered stops the flow", LifecycleGate.proceed(getProject(), noTool, "demo", null));
        assertTrue(handedOff.isEmpty());
    }

    public void testAnInvalidConfigAsksEveryFlowWithoutAHandoff() {
        readsCapture(NEWEST, "bad-custom-hook");
        for (LifecycleGate.Flow flow : LifecycleGate.Flow.values()) {
            LifecycleGate.Prepared read = prepare(flow);
            assertTrue(flow.name(), read.notice() instanceof LifecycleBypass.InvalidConfig);
            assertFalse(flow.name(), new LifecycleGate.Prepared(flow, read.notice(), claude(flow.skill()),
                    DeliveryMode.CLIPBOARD).offersHandoff());
        }
    }

    public void testEachFlowHandsOffToItsOwnWorkflow() {
        assertEquals(WorkflowInvocation.ARCHIVE_SKILL, LifecycleGate.Flow.ARCHIVE.skill());
        assertEquals(WorkflowInvocation.BULK_ARCHIVE_SKILL, LifecycleGate.Flow.BULK_ARCHIVE.skill());
        assertEquals(WorkflowInvocation.NEW_SKILL, LifecycleGate.Flow.NEW_CHANGE.skill());
        assertEquals(WorkflowInvocation.PROPOSE_SKILL, LifecycleGate.Flow.PROPOSE.skill());
        assertEquals(WorkflowInvocation.FF_SKILL, LifecycleGate.Flow.FAST_FORWARD.skill());
        assertEquals(LifecycleBypass.ARCHIVE, LifecycleGate.Flow.BULK_ARCHIVE.prefix());
        assertEquals(LifecycleBypass.CREATE, LifecycleGate.Flow.FAST_FORWARD.prefix());
    }

    public void testAFailingReadRunsTheFlowAsBefore() {
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), NEWEST);
        LifecycleGate.setRunnerForTest((p, args) -> {
            throw new IllegalStateException("boom");
        });
        assertFalse(prepare(LifecycleGate.Flow.ARCHIVE).asks());
        LifecycleGate.setRunnerForTest((p, args) -> {
            throw new CliRunner.CliException("no CLI");
        });
        assertFalse(prepare(LifecycleGate.Flow.ARCHIVE).asks());
        assertFalse(prepare(LifecycleGate.Flow.NEW_CHANGE).asks());
    }

    public void testAskNeverReportsAHandoffThatWasntOffered() {
        readsCapture(NEWEST, "archive-only");
        LifecycleGate.Prepared read = prepare(LifecycleGate.Flow.ARCHIVE);
        LifecycleGate.Prepared noTool = new LifecycleGate.Prepared(read.flow(), read.notice(), null, DeliveryMode.CLIPBOARD);
        answers(LifecycleGate.Choice.HANDOFF);
        assertEquals(LifecycleGate.Choice.CANCEL, LifecycleGate.ask(getProject(), noTool, "demo", null));
        assertTrue(handedOff.isEmpty());
    }

    public void testACancelledReadStopsTheFlowWithoutAsking() {
        answers(LifecycleGate.Choice.CONTINUE);
        LifecycleGate.Prepared cancelled = new LifecycleGate.Prepared(LifecycleGate.Flow.ARCHIVE,
                new LifecycleBypass.None(), null, DeliveryMode.CLIPBOARD, true);
        assertFalse(cancelled.asks());
        assertEquals(LifecycleGate.Choice.CANCEL, LifecycleGate.ask(getProject(), cancelled, "demo", null));
        assertTrue(asked.isEmpty());
    }

    public void testTheRealHandoffCopiesTheWorkflowsInvocation() throws Exception {
        LifecycleGate.Prepared archive = new LifecycleGate.Prepared(LifecycleGate.Flow.ARCHIVE,
                new LifecycleBypass.None(), claude(WorkflowInvocation.ARCHIVE_SKILL), DeliveryMode.CLIPBOARD);
        LifecycleGate.deliver(getProject(), archive, "demo");
        assertEquals("/openspec-archive-change demo", clipboard());

        LifecycleGate.Prepared bulk = new LifecycleGate.Prepared(LifecycleGate.Flow.BULK_ARCHIVE,
                new LifecycleBypass.None(), claude(WorkflowInvocation.BULK_ARCHIVE_SKILL), DeliveryMode.DIRECT_API);
        LifecycleGate.deliver(getProject(), bulk, "a b");
        assertEquals("bulk-archive takes no input: it asks for the changes", "/openspec-bulk-archive-change", clipboard());
    }

    private static String clipboard() throws Exception {
        return (String) com.intellij.openapi.ide.CopyPasteManager.getInstance().getContents()
                .getTransferData(java.awt.datatransfer.DataFlavor.stringFlavor);
    }

    public void testTheNoticeReadOnlyRunsOnACliWithLifecycleActions() {
        readsCapture("2.2.0", "apply-completed-only");
        assertTrue(LifecycleGate.applyNotice(getProject(), "demo") instanceof LifecycleBypass.None);
        assertEquals(0, cli.commands().size());
        readsCapture(NEWEST, "apply-completed-only");
        assertTrue(LifecycleGate.applyNotice(getProject(), "demo") instanceof LifecycleBypass.Skipped);
        assertEquals(1, cli.commands().size());
    }

    public void testACreateHandoffCarriesTheChosenNameAndSchema() {
        assertEquals("Add CSV export. (change name: add-export, schema: research-first)",
                LifecycleGate.createInput("Add CSV export.", "add-export", new com.johnnyblabs.openspec.util.ChangeCreation.Schema("research-first")));
        assertEquals("add-export", LifecycleGate.createInput("add-export", "add-export", com.johnnyblabs.openspec.util.ChangeCreation.DEFAULT));
        assertEquals("add-export (schema: x)", LifecycleGate.createInput("add-export", null, new com.johnnyblabs.openspec.util.ChangeCreation.Schema("x")));
        assertEquals("add-export (preset: other)",
                LifecycleGate.createInput("add-export", null, new com.johnnyblabs.openspec.util.ChangeCreation.Preset("other")));
    }

    // ---- 2.4.0+: the per-operation read, a linked preset's actions and errors ------------------------------------

    private static com.google.gson.JsonObject json(String folder, String stem) {
        return CapturedLifecycleCli.json(folder, stem);
    }

    private static List<String> expectedTitles(String folder, String stem, String prefix) {
        return CapturedLifecycleCli.expectedTitles(folder, stem, prefix);
    }

    private static List<String> titles(LifecycleGate.Prepared prepared) {
        return prepared.notice() instanceof LifecycleBypass.Skipped skipped ? skipped.titles() : List.of();
    }

    private static final List<String> VALID_PRESET_CASES = List.of("preset-with-actions", "preset-only-actions",
            "two-presets", "first-preset-without-lifecycle", "preset-without-lifecycle", "preset-actions-without-triggers",
            "preset-apply-completed", "change-uses-second-preset");

    public void testOnAPresetReleaseEachFlowNamesWhatItsOwnCommandWouldGet() {
        assertFalse(PRESET_RELEASES.isEmpty());
        for (String version : PRESET_RELEASES) {
            for (String name : VALID_PRESET_CASES) {
                String folder = version + "/lifecycle-presets/" + name;
                String where = folder + ": ";
                record Case(LifecycleGate.Flow flow, String input, String stem, String command) {
                }
                for (Case c : List.of(
                        new Case(LifecycleGate.Flow.NEW_CHANGE, null, "instructions-create", "openspec instructions create --json"),
                        new Case(LifecycleGate.Flow.PROPOSE, "spec-driven", "instructions-create-schema",
                                "openspec instructions create --schema spec-driven --json"),
                        new Case(LifecycleGate.Flow.ARCHIVE, "demo", "instructions-archive",
                                "openspec instructions archive --change demo --json"),
                        new Case(LifecycleGate.Flow.BULK_ARCHIVE, "demo-preset", "instructions-archive-preset",
                                "openspec instructions archive --change demo-preset --json"))) {
                    readsFolder(version, folder);
                    LifecycleGate.Prepared prepared = LifecycleGate.prepare(getProject(), c.flow(), c.input());
                    List<String> expected = expectedTitles(folder, c.stem(), c.flow().prefix());
                    assertEquals(where + c.stem(), expected, titles(prepared));
                    assertEquals(where + c.stem(), !expected.isEmpty(), prepared.asks());
                    com.google.gson.JsonObject read = json(folder, c.stem());
                    boolean presetRead = read.has("preset") && read.has("lifecycle");
                    assertEquals(where + c.stem(), presetRead
                            ? List.of(c.command(), "openspec lifecycle actions --json") : List.of(c.command()), cli.commands());
                }
            }
        }
    }

    public void testAPresetTheCliCantUseStopsOnlyTheFlowsThatUseIt() {
        for (String version : PRESET_RELEASES) {
            for (String name : List.of("shared-action-id", "preset-invalid-lifecycle")) {
                String folder = version + "/lifecycle-presets/" + name;
                readsFolder(version, folder);
                LifecycleGate.Prepared create = LifecycleGate.prepare(getProject(), LifecycleGate.Flow.NEW_CHANGE, null);
                LifecycleBypass.InvalidConfig invalid = (LifecycleBypass.InvalidConfig) create.notice();
                assertEquals(folder, "team", invalid.preset());
                com.google.gson.JsonObject error = json(folder, "instructions-create").getAsJsonObject("lifecycleError");
                assertEquals(folder, error.get("fix").getAsString(), invalid.fix());
                assertEquals(folder, error.getAsJsonArray("issues").asList().stream()
                        .map(com.google.gson.JsonElement::getAsString).toList(), invalid.messages());

                readsFolder(version, folder);
                assertEquals(folder, expectedTitles(folder, "instructions-create-schema", LifecycleBypass.CREATE),
                        titles(LifecycleGate.prepare(getProject(), LifecycleGate.Flow.NEW_CHANGE, "spec-driven")));
                readsFolder(version, folder);
                assertFalse(folder, LifecycleGate.prepare(getProject(), LifecycleGate.Flow.ARCHIVE, "demo").notice()
                        instanceof LifecycleBypass.InvalidConfig);
                readsFolder(version, folder);
                assertEquals(folder, "team", ((LifecycleBypass.InvalidConfig) LifecycleGate.prepare(getProject(),
                        LifecycleGate.Flow.ARCHIVE, "demo-preset").notice()).preset());
            }
        }
    }

    public void testTheProjectsOwnInvalidBlockIsNotBlamedOnThePreset() {
        for (String version : PRESET_RELEASES) {
            readsFolder(version, version + "/lifecycle-presets/project-invalid");
            for (LifecycleGate.Flow flow : LifecycleGate.Flow.values()) {
                String input = flow.prefix().equals(LifecycleBypass.CREATE) ? null : "demo-preset";
                LifecycleBypass.InvalidConfig invalid = (LifecycleBypass.InvalidConfig)
                        LifecycleGate.prepare(getProject(), flow, input).notice();
                assertNull(version + " " + flow, invalid.preset());
            }
        }
    }

    public void testAMissingPresetCollectionIsNoNotice() {
        for (String version : PRESET_RELEASES) {
            String folder = version + "/lifecycle-presets/missing-collection";
            for (LifecycleGate.Flow flow : LifecycleGate.Flow.values()) {
                readsFolder(version, folder);
                String input = flow.prefix().equals(LifecycleBypass.CREATE) ? null : "demo-preset";
                assertFalse(folder + " " + flow, LifecycleGate.prepare(getProject(), flow, input).asks());
                assertEquals(folder + " " + flow, 1, cli.commands().size());
            }
        }
    }

    public void testBeforePresetsTheGateReadsLifecycleActions() {
        assertFalse(BEFORE_PRESETS.isEmpty());
        for (String version : BEFORE_PRESETS) {
            String folder = version + "/lifecycle-presets/preset-with-actions";
            readsFolder(version, folder);
            LifecycleGate.Prepared prepared = LifecycleGate.prepare(getProject(), LifecycleGate.Flow.ARCHIVE, "demo-preset");
            assertEquals(List.of("openspec lifecycle actions --json"), cli.commands());
            // 2.3 ignores the preset: the project's own archive actions, as its archive read lists them.
            assertEquals(expectedTitles(folder, "instructions-archive", LifecycleBypass.ARCHIVE), titles(prepared));
        }
    }

    public void testTheApplyNoticeReadsTheChangesOwnApplyAnswer() {
        for (String version : PRESET_RELEASES) {
            String folder = version + "/lifecycle-presets/preset-apply-completed";
            readsFolder(version, folder);
            LifecycleBypass.Notice notice = LifecycleGate.applyNotice(getProject(), "demo-preset");
            assertEquals(expectedTitles(folder, "instructions-apply-preset", LifecycleBypass.APPLY),
                    ((LifecycleBypass.Skipped) notice).titles());
            assertTrue(((LifecycleBypass.Skipped) notice).on("change.apply.completed"));
            assertEquals("openspec instructions apply --change demo-preset --json", cli.commands().get(0));
        }
    }

    public void testWhenThePresetListCantBeReadTheTitlesShowUnmarked() {
        for (String version : PRESET_RELEASES) {
            String folder = version + "/lifecycle-presets/preset-with-actions";
            CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), version);
            CapturedLifecycleCli captured = new CapturedLifecycleCli(folder);
            LifecycleGate.setRunnerForTest((p, args) -> {
                if (args.requested().get(0).equals("lifecycle")) throw new CliRunner.CliException("no list");
                return captured.run(p, args);
            });
            LifecycleGate.Prepared prepared = LifecycleGate.prepare(getProject(), LifecycleGate.Flow.ARCHIVE, "demo-preset");
            List<String> plain = new ArrayList<>();
            com.google.gson.JsonObject lifecycle = json(folder, "instructions-archive-preset").getAsJsonObject("lifecycle");
            for (String checkpoint : List.of("before", "completed")) {
                if (!lifecycle.has(checkpoint)) continue;
                for (com.google.gson.JsonElement a : lifecycle.getAsJsonArray(checkpoint)) {
                    plain.add(a.getAsJsonObject().get("title").getAsString());
                }
            }
            assertEquals(version, plain, titles(prepared));
        }
    }

    public void testAnApplyNoticeThatCantBeReadIsNoNotice() {
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), NEWEST);
        LifecycleGate.setRunnerForTest((p, args) -> {
            throw new IllegalStateException("boom");
        });
        assertTrue(LifecycleGate.applyNotice(getProject(), "demo") instanceof LifecycleBypass.None);
    }
}

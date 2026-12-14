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
 * {@code lifecycle actions} is never asked. The lifecycle reads come from the 2.3.0 captures.
 */
public class LifecycleGatePlatformTest extends OpenSpecIntegrationTestBase {

    /** The newest release that captured lifecycle/: a re-capture of a newer release moves the replay to it. */
    private static final String NEWEST = com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("lifecycle", java.util.List.of("2.3.0", "2.4.0", "2.4.1")).getLast();

    private final AtomicInteger reads = new AtomicInteger();
    private final List<LifecycleGate.Prepared> asked = new ArrayList<>();
    private final List<String> handedOff = new ArrayList<>();

    @Override
    protected void tearDown() throws Exception {
        try {
            LifecycleGate.setReaderForTest(null);
            LifecycleGate.setChooserForTest(null);
            LifecycleGate.setHandoffForTest(null);
        } finally {
            super.tearDown();
        }
    }

    private static LifecycleActions.Result captured(String name) {
        String base = NEWEST + "/lifecycle/" + name + "/lifecycle-actions";
        return LifecycleActions.read(new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(base + ".exit").strip()),
                CliFixtures.text(base + ".json"), ""));
    }

    private void readsCapture(String version, String name) {
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), version);
        LifecycleGate.setReaderForTest(p -> {
            reads.incrementAndGet();
            return captured(name);
        });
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
        LifecycleGate.Prepared prepared = LifecycleGate.prepare(getProject(), LifecycleGate.Flow.ARCHIVE);
        assertEquals(0, reads.get());
        assertFalse(prepared.asks());

        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        assertFalse(LifecycleGate.prepare(getProject(), LifecycleGate.Flow.ARCHIVE).asks());
        assertEquals(0, reads.get());
    }

    public void testNothingOnTheBypassedHooksNeverAsks() {
        readsCapture(NEWEST, "create-only");
        answers(LifecycleGate.Choice.CANCEL);
        LifecycleGate.Prepared prepared = LifecycleGate.prepare(getProject(), LifecycleGate.Flow.ARCHIVE);
        assertEquals(1, reads.get());
        assertTrue(LifecycleGate.proceed(getProject(), prepared, "demo", null));
        assertTrue(asked.isEmpty());

        readsCapture(NEWEST, "unconfigured");
        assertTrue(LifecycleGate.proceed(getProject(),
                LifecycleGate.prepare(getProject(), LifecycleGate.Flow.NEW_CHANGE), "demo", null));
        assertTrue(asked.isEmpty());
    }

    public void testConfiguredActionsAskAndEachAnswerDoesWhatItSays() {
        readsCapture(NEWEST, "archive-only");
        LifecycleGate.Prepared read = LifecycleGate.prepare(getProject(), LifecycleGate.Flow.ARCHIVE);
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

    public void testWithNoToolForTheWorkflowThereIsNoHandoff() {
        readsCapture(NEWEST, "archive-only");
        LifecycleGate.Prepared read = LifecycleGate.prepare(getProject(), LifecycleGate.Flow.ARCHIVE);
        LifecycleGate.Prepared noTool = new LifecycleGate.Prepared(read.flow(), read.notice(), null, DeliveryMode.CLIPBOARD);
        assertFalse(noTool.offersHandoff());
        answers(LifecycleGate.Choice.HANDOFF);
        assertFalse("a handoff that can't be offered stops the flow", LifecycleGate.proceed(getProject(), noTool, "demo", null));
        assertTrue(handedOff.isEmpty());
    }

    public void testAnInvalidConfigAsksEveryFlowWithoutAHandoff() {
        readsCapture(NEWEST, "bad-custom-hook");
        for (LifecycleGate.Flow flow : LifecycleGate.Flow.values()) {
            LifecycleGate.Prepared read = LifecycleGate.prepare(getProject(), flow);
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
        LifecycleGate.setReaderForTest(p -> {
            throw new IllegalStateException("boom");
        });
        assertFalse(LifecycleGate.prepare(getProject(), LifecycleGate.Flow.ARCHIVE).asks());
    }

    public void testAskNeverReportsAHandoffThatWasntOffered() {
        readsCapture(NEWEST, "archive-only");
        LifecycleGate.Prepared read = LifecycleGate.prepare(getProject(), LifecycleGate.Flow.ARCHIVE);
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
        assertTrue(LifecycleGate.notice(getProject(), LifecycleBypass.APPLY) instanceof LifecycleBypass.None);
        assertEquals(0, reads.get());
        readsCapture(NEWEST, "apply-completed-only");
        assertTrue(LifecycleGate.notice(getProject(), LifecycleBypass.APPLY) instanceof LifecycleBypass.Skipped);
        assertEquals(1, reads.get());
    }

    public void testACreateHandoffCarriesTheChosenNameAndSchema() {
        assertEquals("Add CSV export. (change name: add-export, schema: research-first)",
                LifecycleGate.createInput("Add CSV export.", "add-export", "research-first"));
        assertEquals("add-export", LifecycleGate.createInput("add-export", "add-export", null));
        assertEquals("add-export (schema: x)", LifecycleGate.createInput("add-export", null, "x"));
    }
}

package com.johnnyblabs.openspec.actions;

import com.intellij.notification.Notification;
import com.intellij.notification.Notifications;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.testFramework.HeavyPlatformTestCase;
import com.intellij.testFramework.PlatformTestUtil;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.services.AiToolRegistry;
import com.johnnyblabs.openspec.services.WorkflowInvocation;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.util.ApplyState;
import com.johnnyblabs.openspec.util.PluginVersions;
import com.johnnyblabs.openspec.util.TaskProgressCaptures;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;

/**
 * Apply with no CLI on a real disk, over the target release's captured {@code task-progress/tracks-paths} project: the
 * state {@link OpenSpecApplyAction#applyState} gives the action for a schema the target release refuses, and for a
 * folder at the tracked path. A null state with no CLI is the no-answer notice ({@code ApplyActionStateTest} pins its
 * text and that nothing is delivered).
 */
public class ApplyPathRulesOnDiskTest extends HeavyPlatformTestCase {

    private Path base;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        base = Path.of(getProject().getBasePath());
        Path from = TaskProgressCaptures.dir(PluginVersions.targetCliVersion(), TaskProgressCaptures.PATHS);
        assertTrue("the target release captured " + from, Files.isDirectory(from));
        try (Stream<Path> files = Files.walk(from)) {
            for (Path p : files.toList()) {
                String rel = from.relativize(p).toString();
                if (rel.startsWith("apply") || rel.endsWith(".json") || rel.endsWith(".exit")) continue;
                Path target = base.resolve(rel);
                if (Files.isDirectory(p)) Files.createDirectories(target);
                else Files.copy(p, target);
            }
        }
        VfsUtil.markDirtyAndRefresh(false, true, true, LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base));
        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            OpenSpecApplyAction.setForTest(null, null, null);
            OpenSpecApplyAction.setHandoffForTest(null);
            getProject().getService(com.johnnyblabs.openspec.services.ArtifactOrchestrationService.class)
                    .setStatusCliForTest(null);
        } finally {
            super.tearDown();
        }
    }

    /**
     * Runs the Apply action on {@code change} with no CLI and an apply workflow available, and returns the notices it
     * showed; {@code delivered} and {@code handedOff} collect what went on.
     */
    private List<String> runApply(String change, List<String> delivered, List<String> handedOff) throws Exception {
        List<String> notices = new CopyOnWriteArrayList<>();
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(Notifications.TOPIC, new Notifications() {
            @Override
            public void notify(@org.jetbrains.annotations.NotNull Notification n) {
                notices.add(n.getContent());
            }
        });
        // The artifact check runs `openspec status` whatever detection says: no CLI answers it here either, so a CLI
        // installed on the machine running the test can't decide the outcome.
        com.johnnyblabs.openspec.services.ArtifactOrchestrationService orchestration =
                getProject().getService(com.johnnyblabs.openspec.services.ArtifactOrchestrationService.class);
        orchestration.setStatusCliForTest((p, args) -> {
            throw new com.johnnyblabs.openspec.util.CliRunner.CliException("no CLI in this test");
        });
        OpenSpecApplyAction.setForTest((p, args) -> {
                    throw new AssertionError("no CLI is run");
                },
                p -> new WorkflowInvocation.Found(AiToolRegistry.byName("Claude Code"), "/openspec-apply-change"),
                (p, name) -> delivered.add(name));
        OpenSpecApplyAction.setHandoffForTest((p, name, found) -> handedOff.add(name));
        new OpenSpecApplyAction().applyForTest(getProject(),
                new Change(change, base.resolve("openspec/changes").resolve(change).toString()));
        long end = System.currentTimeMillis() + 10_000;
        while (notices.isEmpty() && delivered.isEmpty() && handedOff.isEmpty() && System.currentTimeMillis() < end) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(20);
        }
        return notices;
    }

    /**
     * The action itself, with no CLI, on a schema the target release refuses ({@code apply.tracks: ../outside.md}, the
     * file there, tasks.md in the change, a workflow available): the no-answer notice naming the schema, and nothing
     * delivered or handed off. A folder at the tracked path is blocked instead, as the target release reports it.
     */
    public void testApplyOnARefusedSchemaSaysNoStateAndDeliversNothing() throws Exception {
        List<String> delivered = new CopyOnWriteArrayList<>();
        List<String> handedOff = new CopyOnWriteArrayList<>();
        assertEquals(List.of("OpenSpec would give no apply state for \"p-tracks-outside\": it refuses the change file or "
                        + "its schema, or stops on a linked preset. Install OpenSpec to see why."),
                runApply("p-tracks-outside", delivered, handedOff));
        assertTrue(delivered + " " + handedOff, delivered.isEmpty() && handedOff.isEmpty());
        // The target release answers blocked, its tasks artifact missing (captured), as the port reads it.
        assertEquals(List.of("Finish tasks for \"p-tracks-folder\" first."),
                runApply("p-tracks-folder", delivered, handedOff));
        assertTrue(delivered + " " + handedOff, delivered.isEmpty() && handedOff.isEmpty());
    }

    private ApplyState applyState(String change) {
        return OpenSpecApplyAction.applyState(getProject(), change, base.resolve("openspec/changes").resolve(change).toString());
    }

    private static String applyExit(String change) throws Exception {
        return Files.readString(TaskProgressCaptures.dir(PluginVersions.targetCliVersion(), TaskProgressCaptures.PATHS)
                .resolve("apply").resolve(change + ".exit")).strip();
    }

    /**
     * {@code apply.tracks: ../outside.md}, with that file there and tasks.md in the change: the target release refuses
     * the schema, so there is no state, not "blocked, file missing" and not a count of either file.
     */
    public void testASchemaPathOutsideTheChangeGivesNoState() throws Exception {
        assertEquals("the target release fails the run", "1", applyExit("p-tracks-outside"));
        assertTrue(Files.isRegularFile(base.resolve("openspec/changes/outside.md")));
        assertNull(applyState("p-tracks-outside"));
        assertNull("another artifact's generates outside its folder", applyState("p-generates-abs"));
    }

    /**
     * A detected CLI whose version can't be read (its {@code --version} output isn't a version): read by the target
     * release, marked so the path rule stays off.
     */
    public void testADetectedCliWithNoReadableVersionIsMarkedUnknown() {
        CliDetectionService detection = getProject().getService(CliDetectionService.class);
        CliDetectionTestSupport.fakeAvailable(detection, "not-a-version");
        assertTrue("detected", detection.isAvailable());
        com.johnnyblabs.openspec.util.TaskFiles.Reading reading = com.johnnyblabs.openspec.util.TaskFiles.Reading.detected(detection);
        assertTrue(reading.versionUnknown());
        assertEquals(PluginVersions.targetCliVersion(), reading.release());
        CliDetectionTestSupport.fakeAvailable(detection, "1.7.0");
        assertFalse(com.johnnyblabs.openspec.util.TaskFiles.Reading.detected(detection).versionUnknown());
    }

    /** A folder at the tracked path: the target release reads it as a missing file, so the change is blocked. */
    public void testAFolderAtTheTrackedPathIsBlocked() throws Exception {
        assertEquals("the target release answers", "0", applyExit("p-tracks-folder"));
        ApplyState state = applyState("p-tracks-folder");
        assertNotNull(state);
        assertEquals(ApplyState.State.BLOCKED, state.state());
    }
}

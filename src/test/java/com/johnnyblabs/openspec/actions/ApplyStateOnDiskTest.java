package com.johnnyblabs.openspec.actions;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.testFramework.HeavyPlatformTestCase;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.util.ApplyState;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.util.PluginVersions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Apply's count on a real disk, with the captured {@code task-progress/presets} project (the same files in every
 * release): a detected CLI's answer or none, never the plugin's own reading of the files, which is only for no CLI.
 */
public class ApplyStateOnDiskTest extends HeavyPlatformTestCase {

    private static final String CHANGE = "p-collection-schema";

    private Path base;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        base = Path.of(getProject().getBasePath());
        Path from = FixtureVersions.CLI.resolve("2.3.0/task-progress/presets");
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
        OpenSpecApplyAction.setForTest((project, args) -> {
            throw new CliRunner.CliException("the run failed");
        }, null, null);
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            OpenSpecApplyAction.setForTest(null, null, null);
            CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        } finally {
            super.tearDown();
        }
    }

    private static JsonObject answer(String release) throws Exception {
        return JsonParser.parseString(Files.readString(FixtureVersions.CLI.resolve(release)
                .resolve("task-progress/presets/apply").resolve(CHANGE + ".json"))).getAsJsonObject();
    }

    private ApplyState applyState() {
        return OpenSpecApplyAction.applyState(getProject(), CHANGE, base.resolve("openspec/changes").resolve(CHANGE).toString());
    }

    private static void assertCountsAs(JsonObject answer, ApplyState state) {
        assertNotNull(state);
        assertEquals(answer.get("state").getAsString(), state.state().name().toLowerCase(Locale.ROOT));
        assertEquals(answer.getAsJsonObject("progress").get("total").getAsInt(), state.total());
    }

    /** What the files would count with no CLI: proves "no count" below isn't just an empty disk. */
    private void assertTheDiskWouldCount() throws Exception {
        assertNotNull("the files hold a count", OpenSpecApplyAction.diskState(
                base.resolve("openspec/changes").resolve(CHANGE), base.resolve("openspec"),
                com.johnnyblabs.openspec.util.TaskFiles.Reading.target()));
    }

    /** A detected CLI whose run fails has no count, as the workflow panel and Verify have none: the files aren't read. */
    public void testADetectedCliWhoseRunFailsGivesNoCount() throws Exception {
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), "2.3.0");
        assertTheDiskWouldCount();
        assertNull(applyState());
    }

    /** The CLI ran but its answer can't be read: no count either. */
    public void testAnUnreadableAnswerGivesNoCount() throws Exception {
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), "2.3.0");
        OpenSpecApplyAction.setForTest((project, args) -> new CliRunner.CliResult(1, "", "boom"), null, null);
        assertTheDiskWouldCount();
        assertNull(applyState());
    }

    /** With no CLI, the files are counted as the target release's CLI counted them. */
    public void testWithNoCliTheTargetReleaseCounts() throws Exception {
        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        assertCountsAs(answer(PluginVersions.targetCliVersion()), applyState());
    }
}

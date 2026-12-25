package com.johnnyblabs.openspec.actions;

import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.testFramework.HeavyPlatformTestCase;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.services.CliMachineEnvironment;
import com.johnnyblabs.openspec.util.ApplyState;
import com.johnnyblabs.openspec.util.FixtureVersions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Apply with no CLI reads a change's git preset from the data dir of the CLI run in the project. The 2.4.1
 * {@code preset-repo} capture (a project linking a repo whose commit is downloaded in the CLI's data dir) is placed in
 * the project with that data dir at a relative {@code XDG_DATA_HOME}, so it resolves only in the project.
 */
public class ApplyPresetDataDirOnDiskTest extends HeavyPlatformTestCase {

    private static final Path CAPTURE = FixtureVersions.CLI.resolve("2.4.1/task-progress/preset-repo");
    private Path base;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        base = Path.of(getProject().getBasePath());
        copy(CAPTURE.resolve("openspec"), base.resolve("openspec"));
        copy(CAPTURE.resolve("data"), base.resolve("rel/data/openspec"));
        VfsUtil.markDirtyAndRefresh(false, true, true, LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base));
        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        CliMachineEnvironment.setCurrentForTest(cwd -> new CliMachineEnvironment(Map.of("XDG_DATA_HOME", "rel/data"),
                java.io.File.separatorChar == '\\', base.resolve("home").toString(), cwd));
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            CliMachineEnvironment.setCurrentForTest(null);
        } finally {
            super.tearDown();
        }
    }

    private static void copy(Path from, Path to) throws Exception {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path p : files.toList()) {
                Path target = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(target);
                else Files.copy(p, target);
            }
        }
    }

    /** The captured answer for the change on the collection's schema: ready, 1 of 3 tasks. */
    public void testTheCollectionsSchemaIsReadFromTheDataDirInTheProject() {
        String change = "p-collection-schema";
        ApplyState state = OpenSpecApplyAction.applyState(getProject(), change,
                base.resolve("openspec/changes").resolve(change).toString());
        assertNotNull("OpenSpec answers this change", state);
        assertEquals(ApplyState.State.READY, state.state());
        assertEquals(3, state.total());
        assertEquals(1, state.complete());
    }
}

package com.johnnyblabs.openspec.coordination;

import com.intellij.testFramework.HeavyPlatformTestCase;
import com.johnnyblabs.openspec.services.CliMachineEnvironment;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.services.SpecSyncService;
import com.johnnyblabs.openspec.services.TaskProgress;
import com.johnnyblabs.openspec.services.RetirementMarkers;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Every reader of the data dir that has a project reads it as the CLI run in that project does: a relative
 * {@code XDG_DATA_HOME} resolves in the project, not in the IDE's folder. The CLI's environment is replaced
 * ({@link CliMachineEnvironment#setCurrentForTest}) so the test JVM's own can't decide it.
 */
public class DataDirInProjectPlatformTest extends HeavyPlatformTestCase {

    private Path base;
    private Path dataDir;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        base = Path.of(getProject().getBasePath());
        dataDir = base.resolve("rel").resolve("data").resolve("openspec");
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

    public void testTheCoordinationReadersReadTheDataDirInTheProject() {
        assertEquals(dataDir, CoordinationPaths.forProject(getProject()).globalDataDir());
        assertEquals(dataDir, getProject().getService(CoordinationService.class).paths().globalDataDir());
    }

    public void testTaskFileReadingsReadTheDataDirInTheProject() {
        assertEquals(dataDir, TaskProgress.targetIn(getProject()).dataDir());
        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        assertEquals(dataDir, TaskProgress.reading(getProject()).dataDir());
        CliDetectionTestSupport.fakeAvailable(getProject().getService(CliDetectionService.class), "2.4.1");
        assertEquals(dataDir, TaskProgress.reading(getProject()).dataDir());
    }

    /** A schema saved only in the user's schemas (under the data dir) is one the marker check knows. */
    public void testTheUserSchemaLookupReadsTheDataDirInTheProject() throws Exception {
        CliDetectionTestSupport.fakeUnavailable(getProject().getService(CliDetectionService.class));
        Files.createDirectories(base.resolve("openspec"));
        RetirementMarkers.SchemaCheck check = getProject().getService(SpecSyncService.class).schemaCheck();
        assertEquals(RetirementMarkers.SchemaVerdict.UNKNOWN, check.check("mine"));
        Path schema = dataDir.resolve("schemas").resolve("mine").resolve("schema.yaml");
        Files.createDirectories(schema.getParent());
        Files.writeString(schema, "name: mine\n");
        // There, with no CLI to load it: a schema OpenSpec would look at, whose loading can't be checked.
        assertEquals(RetirementMarkers.SchemaVerdict.CANNOT_LOAD,
                getProject().getService(SpecSyncService.class).schemaCheck().check("mine"));
    }
}

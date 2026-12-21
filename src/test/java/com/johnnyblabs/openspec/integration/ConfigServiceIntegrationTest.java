package com.johnnyblabs.openspec.integration;

import java.util.List;
import com.johnnyblabs.openspec.model.OpenSpecConfig;
import com.johnnyblabs.openspec.services.ConfigService;

/**
 * Integration tests for ConfigService with a real IntelliJ project.
 * Verifies config loading from the virtual filesystem.
 */
public class ConfigServiceIntegrationTest extends OpenSpecIntegrationTestBase {

    public void testConfigServiceLoadsFromProject() {
        ConfigService configService = getProject().getService(ConfigService.class);
        assertNotNull("ConfigService should be available", configService);

        configService.reload();
        assertTrue("Config should be loaded", configService.isConfigLoaded());

        OpenSpecConfig config = configService.getConfig();
        assertNotNull("Config should not be null", config);
        assertEquals("spec-driven", config.getSchema());
        assertEquals("1.2.0", config.getVersion());
    }

    /**
     * The captured config whose only YAML problem is an alias with no anchor inside the {@code lifecycle:} block. 2.3.0
     * here is a sample, the first release with the relaxed lifecycle parse: the tests set the version and read the
     * config as input.
     */
    private static final String ALIAS_IN_BLOCK =
            com.johnnyblabs.openspec.util.CliFixtures.text("2.3.0/lifecycle/unresolved-alias/config.yaml");

    private com.johnnyblabs.openspec.services.CliDetectionService detectAt(String version) {
        com.johnnyblabs.openspec.services.CliDetectionService detection =
                new com.johnnyblabs.openspec.services.CliDetectionService(getProject());
        com.intellij.testFramework.ServiceContainerUtil.replaceService(getProject(),
                com.johnnyblabs.openspec.services.CliDetectionService.class, detection, getTestRootDisposable());
        com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeAvailable(detection, version);
        return detection;
    }

    private void writeConfig(String text) throws Exception {
        com.intellij.openapi.vfs.VirtualFile file = getConfigFile();
        com.intellij.openapi.application.WriteAction.run(() ->
                file.setBinaryContent(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    /** The first load reads as the detected CLI does: 2.2.0 refuses the file, 2.3.0 reads past the block. */
    public void testTheFirstLoadReadsAsTheDetectedRelease() throws Exception {
        writeConfig(ALIAS_IN_BLOCK);
        ConfigService service = getProject().getService(ConfigService.class);

        detectAt("2.2.0");
        ConfigService.LoadResult on22 = service.current();
        assertNotNull(on22.problem());
        assertEquals(ConfigService.ProblemKind.UNPARSEABLE, on22.problem().kind());

        detectAt("2.3.0");
        ConfigService.LoadResult on23 = service.current();
        assertNull("the cached 2.2.0 reading is read again for 2.3.0", on23.problem());
        assertEquals("Demo project context.\n", on23.config().getContext());
    }

    /** A run that follows another release doesn't leave its reading behind for the project's other readers. */
    public void testAPinnedReloadIsReadAgainForTheFollowedRelease() throws Exception {
        writeConfig(ALIAS_IN_BLOCK);
        ConfigService service = getProject().getService(ConfigService.class);
        detectAt("2.3.0");

        assertNotNull(service.reload("2.2.0").problem());
        assertNull(service.current().problem());
    }

    /** Off the UI thread the reload runs in a read action, and still reads as the release it is given. */
    public void testAReloadOffTheUiThreadReadsAsItsRelease() throws Exception {
        writeConfig(ALIAS_IN_BLOCK);
        ConfigService service = getProject().getService(ConfigService.class);

        ConfigService.LoadResult on22 = offEdt(() -> service.reload("2.2.0"));
        ConfigService.LoadResult on23 = offEdt(() -> service.reload("2.3.0"));

        assertNotNull(on22.problem());
        assertNull(on23.problem());
    }

    public void testConfigServiceReturnsProfile() {
        ConfigService configService = getProject().getService(ConfigService.class);
        configService.reload();
        OpenSpecConfig config = configService.getConfig();

        assertNotNull(config.getProfile());
        assertEquals("TestProject", config.getProfile().get("name"));
        assertEquals("A test project for integration testing", config.getProfile().get("description"));
    }

    public void testConfigServiceReturnsRules() {
        ConfigService configService = getProject().getService(ConfigService.class);
        configService.reload();
        OpenSpecConfig config = configService.getConfig();

        assertNotNull(config.getRules());
        assertEquals(1, config.getRules().size());
        assertEquals(List.of("All tests SHALL pass"), config.getRules().get("testing"));
    }

    public void testConfigServiceReloadsAfterChange() {
        ConfigService configService = getProject().getService(ConfigService.class);
        configService.reload();
        assertNotNull(configService.getConfig());

        // Reload again should not fail
        configService.reload();
        assertTrue(configService.isConfigLoaded());
    }
}

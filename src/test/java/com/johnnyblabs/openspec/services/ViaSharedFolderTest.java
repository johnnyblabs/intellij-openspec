package com.johnnyblabs.openspec.services;

import com.google.gson.JsonParser;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.johnnyblabs.openspec.services.AiToolDetectionService.ToolInfo;
import com.johnnyblabs.openspec.services.AiToolDetectionService.ToolStatus;
import com.johnnyblabs.openspec.util.FixtureLayout;
import com.johnnyblabs.openspec.util.FixtureVersions;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The "via shared .agents skills" line, on the captured 2.1.1 {@code init --tools claude,codex,cursor --scope project}
 * project: Cursor reaches its skills only through the shared copy; Claude links them into its own folder; Codex's own
 * folder is {@code .agents}.
 */
public class ViaSharedFolderTest extends BasePlatformTestCase {

    private Path home;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        home = Files.createTempDirectory("via-home");
        AiToolDetectionService.setHomeForTest(home);
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            AiToolDetectionService.setHomeForTest(null);
            service().setCliVersionForTest(null);
            Path base = Path.of(getProject().getBasePath());
            File[] files = base.toFile().listFiles();
            if (files != null) for (File f : files) FileUtil.delete(f);
            FileUtil.delete(home.toFile());
        } finally {
            super.tearDown();
        }
    }

    private AiToolDetectionService service() {
        return getProject().getService(AiToolDetectionService.class);
    }

    private ToolInfo row(String id) {
        String name = AiToolRegistry.byId(id).name();
        return service().getAllToolsWithStatus().stream().filter(t -> t.name().equals(name)).findFirst().orElseThrow();
    }

    private void layOut(String version, FixtureLayout.LinkMode mode) throws Exception {
        FixtureLayout.materialize(JsonParser.parseString(Files.readString(
                        FixtureVersions.CLI.resolve(version).resolve("detect/scope-project/layout.json"))).getAsJsonObject(),
                Path.of(getProject().getBasePath()), home, mode);
    }

    public void testOnlyASkillsOnlyToolSaysItReadsTheSharedFolder() throws Exception {
        layOut("2.1.1", FixtureLayout.LinkMode.SYMLINK_OR_COPY);
        service().setCliVersionForTest(() -> "2.1.1");
        service().detect();
        assertEquals(ToolStatus.CONFIGURED, row("cursor").status());
        assertTrue("Cursor has no folder of its own here", row("cursor").viaShared());
        assertEquals(ToolStatus.CONFIGURED, row("claude").status());
        assertFalse("Claude links into its own folder", row("claude").viaShared());
        assertFalse("Codex's own folder is the shared one", row("codex").viaShared());
    }

    /** A link Git checked out as a text file still counts as the tool's own. */
    public void testALinkAsTextIsStillTheToolsOwn() throws Exception {
        layOut("2.1.1", FixtureLayout.LinkMode.LINK_TEXT);
        service().setCliVersionForTest(() -> "2.1.1");
        service().detect();
        assertFalse(row("claude").viaShared());
        assertTrue(row("cursor").viaShared());
    }

    public void testNotOn1x() throws Exception {
        layOut("2.1.1", FixtureLayout.LinkMode.SYMLINK_OR_COPY);
        service().setCliVersionForTest(() -> "1.17.0");
        service().detect();
        for (ToolInfo info : service().getAllToolsWithStatus()) assertFalse(info.name(), info.viaShared());
    }

    private void layOutCase(String version, String name) throws Exception {
        Path base = Path.of(getProject().getBasePath());
        File[] files = base.toFile().listFiles();
        if (files != null) for (File f : files) FileUtil.delete(f);
        FixtureLayout.materialize(JsonParser.parseString(Files.readString(
                        FixtureVersions.CLI.resolve(version).resolve("detect").resolve(name).resolve("layout.json"))).getAsJsonObject(),
                base, home, FixtureLayout.LinkMode.SYMLINK_OR_COPY);
        service().setCliVersionForTest(() -> version);
        service().detect();
    }

    /**
     * The hint is the plugin's own wording, not CLI output: its expectation is the release's skill names (pinned per
     * release by {@code SkillNamesContractTest}) applied to the captured layout, where the CLI counts Claude as set up.
     */
    public void testTheHintCountsOnlyTheReleasesSkillNames() throws Exception {
        // Only the router in the shared folder: a skill to 2.2.0, nothing to 2.1.1.
        layOutCase("2.1.1", "router-listed-shared-only");
        assertEquals(ToolStatus.CONFIGURED, row("claude").status());
        assertFalse("2.1.1: the shared folder holds no skill it knows", row("claude").viaShared());
        layOutCase("2.2.0", "router-listed-shared-only");
        assertEquals(ToolStatus.CONFIGURED, row("claude").status());
        assertTrue("2.2.0: the shared router is Claude's only skill", row("claude").viaShared());
        // A shared workflow skill, and a dangling router link as Claude's only entry: its own to 2.2.0 only.
        layOutCase("2.1.1", "router-own-beside-shared-skill");
        assertTrue("2.1.1: the router link isn't an OpenSpec entry", row("claude").viaShared());
        layOutCase("2.2.0", "router-own-beside-shared-skill");
        assertFalse("2.2.0: Claude links the router into its own folder", row("claude").viaShared());
    }
}

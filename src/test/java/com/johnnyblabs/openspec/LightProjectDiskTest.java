package com.johnnyblabs.openspec;

import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.johnnyblabs.openspec.integration.OpenSpecIntegrationTestBase;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A light test that writes {@code openspec/} at the shared base path leaves nothing a later test finds as its OpenSpec
 * root once it deletes it through {@link LightProjectDisk#delete}.
 */
public class LightProjectDiskTest extends OpenSpecIntegrationTestBase {

    private Path base;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        base = Path.of(getProject().getBasePath());
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            LightProjectDisk.delete(getProject(), "openspec");
        } finally {
            super.tearDown();
        }
    }

    /** An {@code openspec/specs} at the base path, as a test running the CLI writes it, seen by the VFS. */
    private VirtualFile writeAtBase() throws Exception {
        Files.createDirectories(base.resolve("openspec/specs"));
        LocalFileSystem.getInstance().refreshAndFindFileByNioFile(base.resolve("openspec/specs"));
        VirtualFile seen = OpenSpecFileUtil.getOpenSpecRoot(getProject());
        assertTrue("sanity: an openspec/ at the base path comes before the fixture's",
                seen != null && seen.isInLocalFileSystem());
        return seen;
    }

    public void testDeletingOnDiskAloneLeavesTheDeletedFolderAsTheRoot() throws Exception {
        VirtualFile atBase = writeAtBase();
        com.intellij.openapi.util.io.FileUtil.delete(base.resolve("openspec"));

        assertFalse(Files.exists(base.resolve("openspec")));
        assertEquals("the VFS still has it until a refresh", atBase, OpenSpecFileUtil.getOpenSpecRoot(getProject()));
    }

    public void testDeletingThroughTheHelperGivesTheFixtureBack() throws Exception {
        writeAtBase();
        LightProjectDisk.delete(getProject(), "openspec");

        assertFalse(Files.exists(base.resolve("openspec")));
        assertEquals("the fixture's openspec/ is the root again", getOpenSpecRoot(),
                OpenSpecFileUtil.getOpenSpecRoot(getProject()));
    }

    public void testTheIntegrationBaseClearsWhatAnotherTestLeft() throws Exception {
        writeAtBase();
        com.intellij.openapi.util.io.FileUtil.delete(base.resolve("openspec"));

        clearOpenSpecAtBasePath();

        assertEquals(getOpenSpecRoot(), OpenSpecFileUtil.getOpenSpecRoot(getProject()));
    }
}

package com.johnnyblabs.openspec.toolwindow;

import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.testFramework.HeavyPlatformTestCase;
import com.johnnyblabs.openspec.services.TaskProgress;
import com.johnnyblabs.openspec.util.CliRunner;

import javax.swing.tree.DefaultMutableTreeNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;

/**
 * The change node shows the task count {@code list} gives: the CLI's own when one is detected, so a release that
 * counts differently from the plugin's target is shown as that release counts. A project on disk (heavy), since
 * changes are read from it.
 */
public class TreeTaskCountPlatformTest extends HeavyPlatformTestCase {

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        Path change = Path.of(getProject().getBasePath(), "openspec/changes/c");
        Files.createDirectories(change);
        Files.writeString(change.getParent().getParent().resolve("config.yaml"), "schema: spec-driven\n");
        Files.writeString(change.resolve("proposal.md"), "## Why\n\nA change.\n");
        Files.writeString(change.resolve("tasks.md"), "- [x] a\n- [ ] b\n");
        LocalFileSystem.getInstance().refreshAndFindFileByNioFile(Path.of(getProject().getBasePath()));
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            TaskProgress.setForTest(null, null);
        } finally {
            super.tearDown();
        }
    }

    public void testTheChangeNodeShowsTheCountListGives() {
        TaskProgress.setForTest((p, args) -> new CliRunner.CliResult(0,
                "{\"changes\":[{\"name\":\"c\",\"completedTasks\":3,\"totalTasks\":7}]}", ""), true);
        assertEquals("the CLI's count, not tasks.md's 1/2", "c 3/7", changeLabel());
    }

    public void testWithNoCliTheChangeNodeShowsTheTargetsCount() {
        TaskProgress.setForTest((p, args) -> {
            throw new AssertionError("no CLI is run");
        }, false);
        assertEquals("c 1/2", changeLabel());
    }

    public void testADetectedCliWhoseAnswerCantBeReadShowsNoCount() {
        TaskProgress.setForTest((p, args) -> new CliRunner.CliResult(1, "", "boom"), true);
        assertEquals("c", changeLabel());
    }

    private String changeLabel() {
        DefaultMutableTreeNode root = (DefaultMutableTreeNode) new SpecTreeModel(getProject()).buildModel().getRoot();
        for (Enumeration<?> e = root.depthFirstEnumeration(); e.hasMoreElements(); ) {
            if (((DefaultMutableTreeNode) e.nextElement()).getUserObject() instanceof SpecTreeModel.TreeNodeData d
                    && "c".equals(d.changeName()) && d.artifactId() == null && d.changeParts() != null) {
                return d.label();
            }
        }
        fail("no change node");
        return null;
    }
}

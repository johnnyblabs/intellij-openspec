package com.johnnyblabs.openspec.toolwindow;

import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.testFramework.PlatformTestUtil;
import com.johnnyblabs.openspec.integration.OpenSpecIntegrationTestBase;
import com.johnnyblabs.openspec.toolwindow.SpecTreeModel.TreeNodeData;
import com.johnnyblabs.openspec.toolwindow.SpecTreeModel.TreeNodeType;
import com.johnnyblabs.openspec.util.CliArgs;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.ConfigYaml;
import com.johnnyblabs.openspec.util.LifecycleActions;

import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Where the {@code Lifecycle actions} node goes in the real tree build and tool window: the CLI gate, its place after
 * {@code Changes}, a run that fails, first-load expansion, double-click and the preview. The CLI is a recorded fake fed
 * with captured 2.3.0 runs.
 */
public class LifecycleTreePlatformTest extends OpenSpecIntegrationTestBase {

    /** A CLI that answers with one captured run and records what it was asked. */
    private static final class FakeCli implements SpecTreeModel.CliAccess {
        final boolean available;
        final String version;
        final CliRunner.CliResult answer;
        final RuntimeException failure;
        final List<List<String>> runs = new ArrayList<>();

        FakeCli(boolean available, String version, CliRunner.CliResult answer, RuntimeException failure) {
            this.available = available;
            this.version = version;
            this.answer = answer;
            this.failure = failure;
        }

        @Override
        public boolean available() {
            return available;
        }

        @Override
        public String version() {
            return version;
        }

        @Override
        public CliRunner.CliResult run(CliArgs args) {
            runs.add(args.requested());
            if (failure != null) throw failure;
            return answer;
        }
    }

    /** A light fixture's files aren't on disk, so the "may the config hold a block" check is stood in. */
    private static final java.util.function.BiPredicate<com.johnnyblabs.openspec.root.RootResolution, Path> ALWAYS = (r, b) -> true;

    private static String fixtureVersion(String version) {
        return CliFixtures.text(version + "/lifecycle/version.txt").strip();
    }

    private static CliRunner.CliResult captured(String name) {
        String base = "2.3.0/lifecycle/" + name + "/lifecycle-actions";
        return new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(base + ".exit").strip()),
                CliFixtures.text(base + ".json"), "");
    }

    private List<String> rootChildTypes(DefaultTreeModel model) {
        DefaultMutableTreeNode root = (DefaultMutableTreeNode) model.getRoot();
        List<String> types = new ArrayList<>();
        for (int i = 0; i < root.getChildCount(); i++) {
            Object o = ((DefaultMutableTreeNode) root.getChildAt(i)).getUserObject();
            types.add(o instanceof TreeNodeData d ? d.type().name() : String.valueOf(o));
        }
        return types;
    }

    // ---- The build ------------------------------------------------------------------------------------------------

    public void testTheNodeFollowsChangesWithACliThatHasTheCommand() {
        FakeCli cli = new FakeCli(true, fixtureVersion("2.3.0"), captured("ok"), null);
        List<String> types = rootChildTypes(new SpecTreeModel(getProject(), cli, ALWAYS).buildModel());
        assertEquals(List.of("lifecycle", "actions", "--json"), cli.runs.get(0));
        assertEquals(1, cli.runs.size());
        assertTrue(types.toString(), types.indexOf("CHANGES") >= 0 && types.indexOf("LIFECYCLE") == types.indexOf("CHANGES") + 1);
    }

    public void testNoCliOrAnOlderOneIsNeverAsked() {
        FakeCli none = new FakeCli(false, fixtureVersion("2.3.0"), captured("ok"), null);
        FakeCli older = new FakeCli(true, fixtureVersion("2.2.0"), captured("ok"), null);
        FakeCli unknown = new FakeCli(true, null, captured("ok"), null);
        for (FakeCli cli : List.of(none, older, unknown)) {
            List<String> types = rootChildTypes(new SpecTreeModel(getProject(), cli, ALWAYS).buildModel());
            assertEquals("never invoked", List.of(), cli.runs);
            assertFalse(types.contains("LIFECYCLE"));
            assertTrue(types.contains("CHANGES"));
        }
    }

    public void testNoBlockInAnyConfigSkipsTheRun() {
        FakeCli cli = new FakeCli(true, "2.3.0", captured("ok"), null);
        List<String> types = rootChildTypes(new SpecTreeModel(getProject(), cli, (r, b) -> false).buildModel());
        assertEquals("never invoked", List.of(), cli.runs);
        assertFalse(types.contains("LIFECYCLE"));
    }

    public void testAFailedOrEmptyRunLeavesTheTreeAsBefore() {
        List<String> without = rootChildTypes(new SpecTreeModel(getProject(),
                new FakeCli(false, null, null, null), ALWAYS).buildModel());
        for (FakeCli cli : List.of(new FakeCli(true, "2.3.0", null, new IllegalStateException("CLI crashed")),
                new FakeCli(true, "2.3.0", new CliRunner.CliResult(1, "not json", ""), null),
                new FakeCli(true, "2.3.0", captured("unconfigured"), null))) {
            assertEquals(without, rootChildTypes(new SpecTreeModel(getProject(), cli, ALWAYS).buildModel()));
            assertEquals(1, cli.runs.size());
        }
    }

    // ---- The tool window ------------------------------------------------------------------------------------------

    private DefaultTreeModel modelWith(DefaultMutableTreeNode lifecycle) {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("OpenSpec");
        root.add(new DefaultMutableTreeNode(new TreeNodeData("Changes", TreeNodeType.CHANGES, null, null, null, "Active changes")));
        root.add(lifecycle);
        return new DefaultTreeModel(root);
    }

    private OpenSpecToolWindowPanel panel(DefaultTreeModel model) {
        OpenSpecToolWindowPanel panel = new OpenSpecToolWindowPanel(getProject(), () -> model);
        Disposer.register(getTestRootDisposable(), panel);
        waitFor(() -> panel.treeModelForTest() == model, "the model is shown");
        return panel;
    }

    private static TreePath lifecyclePath(DefaultTreeModel model) {
        DefaultMutableTreeNode root = (DefaultMutableTreeNode) model.getRoot();
        return new TreePath(((DefaultMutableTreeNode) root.getChildAt(1)).getPath());
    }

    public void testAValidListStartsCollapsedAndARefusedBlockStartsExpanded() {
        DefaultTreeModel listed = modelWith(SpecTreeModel.lifecycleNode(LifecycleActions.read(captured("ok")), null, 0));
        assertFalse(panel(listed).treeForTest().isExpanded(lifecyclePath(listed)));

        DefaultTreeModel invalid = modelWith(SpecTreeModel.lifecycleNode(LifecycleActions.read(captured("unknown-hook")), null, 0));
        java.util.concurrent.atomic.AtomicInteger builds = new java.util.concurrent.atomic.AtomicInteger();
        OpenSpecToolWindowPanel panel = new OpenSpecToolWindowPanel(getProject(), () -> {
            builds.incrementAndGet();
            return invalid;
        });
        Disposer.register(getTestRootDisposable(), panel);
        waitFor(() -> panel.treeModelForTest() == invalid, "the model is shown");
        assertTrue(panel.treeForTest().isExpanded(lifecyclePath(invalid)));
        assertEquals(lifecyclePath(invalid), OpenSpecToolWindowPanel.invalidLifecyclePath(invalid));
        assertNull(OpenSpecToolWindowPanel.invalidLifecyclePath(listed));

        panel.treeForTest().collapsePath(lifecyclePath(invalid));
        int before = builds.get();
        panel.refresh();
        waitFor(() -> builds.get() > before, "the rebuild ran");
        settle(300); // the swap is applied on the EDT after the build
        assertFalse("a collapse survives a rebuild while the refusal stays", panel.treeForTest().isExpanded(lifecyclePath(invalid)));

        // A refusal that appears in a later build (after detection, or when the block breaks) opens too.
        DefaultTreeModel[] next = {listed};
        OpenSpecToolWindowPanel later = new OpenSpecToolWindowPanel(getProject(), () -> next[0]);
        Disposer.register(getTestRootDisposable(), later);
        waitFor(() -> later.treeModelForTest() == listed, "the valid list is shown");
        DefaultTreeModel broken = modelWith(SpecTreeModel.lifecycleNode(LifecycleActions.read(captured("unknown-hook")), null, 0));
        next[0] = broken;
        later.refresh();
        waitFor(() -> later.treeModelForTest() == broken, "the refused block is shown");
        settle(200);
        assertTrue("a refusal new to the tree opens", later.treeForTest().isExpanded(lifecyclePath(broken)));
    }

    private static CliRunner.CliResult presetCapture(String name) {
        String version = com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("lifecycle-presets",
                java.util.List.of("2.4.0", "2.4.1")).getLast();
        String base = version + "/lifecycle-presets/" + name + "/lifecycle-actions";
        return new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(base + ".exit").strip()),
                CliFixtures.text(base + ".json"), "");
    }

    /** The {@code Preset: team} node of {@code model}'s lifecycle group. */
    private static TreePath presetPath(DefaultTreeModel model) {
        return OpenSpecToolWindowPanel.presetErrorPaths(model).values().iterator().next();
    }

    /** A preset's error is a problem to see: its preset opens when the error first shows, and a collapse is kept after. */
    public void testAPresetErrorOpensWhenItFirstShowsAndACollapseIsKept() {
        DefaultTreeModel valid = modelWith(SpecTreeModel.lifecycleNode(LifecycleActions.read(
                presetCapture("preset-with-actions")), null, 0, true));
        DefaultTreeModel broken = modelWith(SpecTreeModel.lifecycleNode(LifecycleActions.read(
                presetCapture("shared-action-id")), null, 0, true));
        DefaultTreeModel[] next = {valid};
        java.util.concurrent.atomic.AtomicInteger builds = new java.util.concurrent.atomic.AtomicInteger();
        OpenSpecToolWindowPanel panel = new OpenSpecToolWindowPanel(getProject(), () -> {
            builds.incrementAndGet();
            return next[0];
        });
        Disposer.register(getTestRootDisposable(), panel);
        waitFor(() -> panel.treeModelForTest() == valid, "the valid presets are shown");
        assertTrue(OpenSpecToolWindowPanel.presetErrorPaths(valid).isEmpty());
        assertFalse("a valid list stays collapsed", panel.treeForTest().isExpanded(lifecyclePath(valid)));

        next[0] = broken;
        panel.refresh();
        waitFor(() -> panel.treeModelForTest() == broken, "the preset error is shown");
        settle(200);
        assertTrue("an error new to the tree opens its preset", panel.treeForTest().isExpanded(presetPath(broken)));

        panel.treeForTest().collapsePath(presetPath(broken));
        DefaultTreeModel again = modelWith(SpecTreeModel.lifecycleNode(LifecycleActions.read(
                presetCapture("shared-action-id")), null, 0, true));
        next[0] = again;
        int before = builds.get();
        panel.refresh();
        waitFor(() -> builds.get() > before && panel.treeModelForTest() == again, "the rebuild ran");
        settle(300);
        assertFalse("a collapse survives a rebuild while the error stays", panel.treeForTest().isExpanded(presetPath(again)));
    }

    public void testDoubleClickOnTheInvalidRowOpensTheConfigAtItsLifecycleLine() throws Exception {
        File dir = FileUtil.createTempDirectory("lifecycle-config", null, true);
        Path config = Files.writeString(dir.toPath().resolve("config.yaml"),
                CliFixtures.text("2.3.0/lifecycle/unknown-hook/config.yaml"));
        LocalFileSystem.getInstance().refreshAndFindFileByNioFile(config);
        int line = ConfigYaml.lifecycleKeyLine(Files.readString(config));
        assertTrue("capture precondition", line > 1);
        DefaultMutableTreeNode group = SpecTreeModel.lifecycleNode(LifecycleActions.read(captured("unknown-hook")), config, line);
        OpenSpecToolWindowPanel panel = panel(modelWith(group));

        // A real double-click on the row, through the tree's own mouse listener.
        TreePath row = new TreePath(((DefaultMutableTreeNode) group.getChildAt(0)).getPath());
        javax.swing.JTree tree = panel.treeForTest();
        tree.expandPath(row.getParentPath());
        tree.setSelectionPath(row);
        java.awt.Rectangle bounds = tree.getPathBounds(row);
        assertNotNull("the row is laid out", bounds);
        tree.dispatchEvent(new java.awt.event.MouseEvent(tree, java.awt.event.MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(),
                0, bounds.x + 2, bounds.y + 2, 2, false, java.awt.event.MouseEvent.BUTTON1));
        waitFor(() -> FileEditorManager.getInstance(getProject()).getSelectedTextEditor() != null, "an editor opens");
        Editor editor = FileEditorManager.getInstance(getProject()).getSelectedTextEditor();
        assertEquals("config.yaml", editor.getVirtualFile().getName());
        assertEquals(line - 1, editor.getCaretModel().getLogicalPosition().line);
    }

    public void testNoOtherLifecycleNodeOpensRunsOrOffersAnything() {
        DefaultMutableTreeNode group = SpecTreeModel.lifecycleNode(LifecycleActions.read(captured("ok")), null, 0);
        DefaultMutableTreeNode invalid = SpecTreeModel.lifecycleNode(LifecycleActions.read(captured("unknown-hook")), null, 0);
        OpenSpecToolWindowPanel panel = panel(modelWith(group));
        List<TreeNodeData> nodes = new ArrayList<>();
        nodes.add((TreeNodeData) group.getUserObject());
        DefaultMutableTreeNode hook = (DefaultMutableTreeNode) group.getChildAt(0);
        nodes.add((TreeNodeData) hook.getUserObject());
        nodes.add((TreeNodeData) ((DefaultMutableTreeNode) hook.getChildAt(0)).getUserObject());
        nodes.add((TreeNodeData) ((DefaultMutableTreeNode) invalid.getChildAt(0)).getUserObject()); // no file found
        for (TreeNodeData data : nodes) {
            panel.openLifecycleConfig(data);
            assertEquals(data.label(), 0, panel.contextMenuFor(data).getChildrenCount());
        }
        settle(200);
        assertEquals("nothing opened", 0, FileEditorManager.getInstance(getProject()).getOpenFiles().length);
    }

    public void testSelectingAnActionShowsItsInstructions() {
        DefaultMutableTreeNode group = SpecTreeModel.lifecycleNode(LifecycleActions.read(captured("ok")), null, 0);
        DefaultTreeModel model = modelWith(group);
        OpenSpecToolWindowPanel panel = panel(model);
        DefaultMutableTreeNode action = (DefaultMutableTreeNode) group.getChildAt(0).getChildAt(0);
        LifecycleActions.Action detail = ((SpecTreeModel.LifecycleDetail.ActionDetail)
                ((TreeNodeData) action.getUserObject()).lifecycle()).action();

        TreePath path = new TreePath(action.getPath());
        OpenSpecToolWindowPanel.PreviewSelection selection = OpenSpecToolWindowPanel.snapshotSelection(path);
        assertEquals(SpecPreviewRenderer.PreviewKind.LIFECYCLE, selection.kind());

        panel.treeForTest().setSelectionPath(path);
        waitFor(() -> panel.previewHtmlForTest().contains(detail.instructions()), "the action's instructions show");
        assertEquals(OpenSpecToolWindowPanel.PREVIEW_LIFECYCLE_ACTION_NAME, panel.previewAccessibleNameForTest());

        panel.treeForTest().setSelectionPath(new TreePath(group.getPath()));
        waitFor(() -> OpenSpecToolWindowPanel.PREVIEW_LIFECYCLE_NAME.equals(panel.previewAccessibleNameForTest()), "the node's preview");
        // JEditorPane re-serializes its HTML with line wraps: compare with whitespace collapsed.
        assertTrue(panel.previewHtmlForTest().replaceAll("\\s+", " ").contains("This plugin never runs them."));
    }

    // ---- Rebuilds ---------------------------------------------------------------------------------------------------

    public void testADetectionResultRebuildsTheTreeOnlyWhenItChanges() {
        java.util.concurrent.atomic.AtomicInteger builds = new java.util.concurrent.atomic.AtomicInteger();
        DefaultTreeModel model = modelWith(new DefaultMutableTreeNode(new TreeNodeData("x", TreeNodeType.HINT, null)));
        OpenSpecToolWindowPanel panel = new OpenSpecToolWindowPanel(getProject(), () -> {
            builds.incrementAndGet();
            return model;
        });
        Disposer.register(getTestRootDisposable(), panel);
        waitFor(() -> panel.treeModelForTest() == model, "the first model is shown");
        settle(300);
        // The panel's own handler, not the project-wide topic: the root resolver listens there too, and a re-resolve
        // racing the light fixture's teardown deadlocks it.
        java.util.function.BiConsumer<Boolean, String> publisher = panel::onDetection;

        int before = builds.get();
        publisher.accept(true, "2.3.0");
        waitFor(() -> builds.get() > before, "the first detection result rebuilds the tree");
        settle(800);
        int afterFirst = builds.get();
        publisher.accept(true, "2.3.0");
        settle(800);
        assertEquals("the same answer again doesn't rebuild", afterFirst, builds.get());
        publisher.accept(true, "2.2.0");
        waitFor(() -> builds.get() > afterFirst, "a changed release rebuilds the tree");
    }

    public void testTheProjectsOwnConfigIsWatchedEvenWhenTheRootIsAStore() {
        assertTrue(OpenSpecToolWindowPanel.isProjectConfig("/p/openspec/config.yaml", "/p"));
        assertTrue(OpenSpecToolWindowPanel.isProjectConfig("/p/openspec/config.yml", "/p"));
        assertTrue(OpenSpecToolWindowPanel.isProjectConfig("C:/p/openspec/config.yaml", "C:\\p"));
        assertFalse(OpenSpecToolWindowPanel.isProjectConfig("/p/openspec/changes/x/config.yaml", "/p"));
        assertFalse(OpenSpecToolWindowPanel.isProjectConfig("/p/sub/openspec/config.yaml", "/p"));
        assertFalse(OpenSpecToolWindowPanel.isProjectConfig("/p/openspec/config.yaml", null));
    }

    public void testSelectingAHookOrTheInvalidRowRoutesToItsPreview() {
        DefaultMutableTreeNode group = SpecTreeModel.lifecycleNode(LifecycleActions.read(captured("ok")), null, 0);
        OpenSpecToolWindowPanel panel = panel(modelWith(group));
        DefaultMutableTreeNode hook = (DefaultMutableTreeNode) group.getChildAt(0);
        panel.treeForTest().setSelectionPath(new TreePath(hook.getPath()));
        waitFor(() -> OpenSpecToolWindowPanel.PREVIEW_LIFECYCLE_NAME.equals(panel.previewAccessibleNameForTest())
                && panel.previewHtmlForTest().contains(((TreeNodeData) hook.getUserObject()).label()), "the hook's preview");

        DefaultMutableTreeNode invalid = SpecTreeModel.lifecycleNode(LifecycleActions.read(captured("unknown-hook")), null, 0);
        OpenSpecToolWindowPanel other = panel(modelWith(invalid));
        other.treeForTest().setSelectionPath(new TreePath(((DefaultMutableTreeNode) invalid.getChildAt(0)).getPath()));
        waitFor(() -> OpenSpecToolWindowPanel.PREVIEW_LIFECYCLE_INVALID_NAME.equals(other.previewAccessibleNameForTest()),
                "the invalid row's preview");
    }

    public void testAFileChangeRebuildsTheTreeUnderTheRootOrAtTheProjectsOwnConfig() {
        assertTrue(OpenSpecToolWindowPanel.affectsTree(true, "/store/openspec/specs/x/spec.md", "/p"));
        assertTrue("a store's pointer config, outside the resolved root",
                OpenSpecToolWindowPanel.affectsTree(false, "/p/openspec/config.yaml", "/p"));
        assertFalse(OpenSpecToolWindowPanel.affectsTree(false, "/p/src/Main.java", "/p"));
    }

    public void testOnlyADetectionThatCanChangeTheLifecycleNodeRebuilds() {
        assertTrue("first result with the command", OpenSpecToolWindowPanel.detectionChangesTree(null, true, "2.3.0"));
        assertFalse("first result without a CLI", OpenSpecToolWindowPanel.detectionChangesTree(null, false, null));
        assertFalse("first result with an older CLI", OpenSpecToolWindowPanel.detectionChangesTree(null, true, "2.2.0"));
        assertFalse("same answer", OpenSpecToolWindowPanel.detectionChangesTree("true@2.3.0", true, "2.3.0"));
        assertTrue("to an older CLI", OpenSpecToolWindowPanel.detectionChangesTree("true@2.3.0", true, "2.2.0"));
        assertTrue("to a newer one", OpenSpecToolWindowPanel.detectionChangesTree("true@2.3.0", true, "2.4.0"));
        assertTrue("the CLI appears", OpenSpecToolWindowPanel.detectionChangesTree("false@null", true, "2.3.0"));
        assertFalse("older to none", OpenSpecToolWindowPanel.detectionChangesTree("true@2.2.0", false, null));
    }

    private static void waitFor(BooleanSupplier condition, String what) {
        long end = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < end && !condition.getAsBoolean()) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        }
        assertTrue("timed out waiting: " + what, condition.getAsBoolean());
    }

    private static void settle(long millis) {
        long end = System.currentTimeMillis() + millis;
        while (System.currentTimeMillis() < end) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        }
    }
}

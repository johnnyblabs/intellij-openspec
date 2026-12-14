package com.johnnyblabs.openspec.toolwindow;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.toolwindow.SpecTreeModel.LifecycleDetail;
import com.johnnyblabs.openspec.toolwindow.SpecTreeModel.TreeNodeData;
import com.johnnyblabs.openspec.toolwindow.SpecTreeModel.TreeNodeType;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.CliOutputParser;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.LifecycleActions;
import org.junit.jupiter.api.Test;

import javax.swing.tree.DefaultMutableTreeNode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The {@code Lifecycle actions} subtree ({@link SpecTreeModel#lifecycleNode}) and its preview
 * ({@link SpecPreviewRenderer#renderLifecycle}) on captured 2.3.0 runs. Labels are checked against the CLI's own text
 * output for the same project, and every other value is read from the capture.
 */
@CliFixtureSuite
class LifecycleTreeContractTest {

    /** Every captured release from the one the replayed behaviour arrived in. */
    static final java.util.List<String> LIFECYCLE = com.johnnyblabs.openspec.util.FixtureVersions.atLeast(com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("lifecycle", java.util.List.of("2.3.0", "2.4.0", "2.4.1")), "2.3.0");

    private static final Pattern ROW = Pattern.compile("^\\s+\\d+\\. (.+)$");

    private static CliRunner.CliResult run(String version, String folder, String name) {
        String base = version + "/" + folder + "/" + name + "/lifecycle-actions";
        return new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(base + ".exit").strip()),
                CliFixtures.text(base + ".json"), "");
    }

    private static LifecycleActions.Result read(String version, String folder, String name) {
        return LifecycleActions.read(run(version, folder, name));
    }

    private static TreeNodeData data(DefaultMutableTreeNode node) {
        return (TreeNodeData) node.getUserObject();
    }

    private static List<DefaultMutableTreeNode> children(DefaultMutableTreeNode node) {
        List<DefaultMutableTreeNode> out = new ArrayList<>();
        for (int i = 0; i < node.getChildCount(); i++) out.add((DefaultMutableTreeNode) node.getChildAt(i));
        return out;
    }

    /** The CLI's text output as {hooks, rows}: hook headers at column 0, numbered rows indented under them. */
    private static List<List<String>> textOutline(String version, String folder, String name) {
        List<String> hooks = new ArrayList<>(), rows = new ArrayList<>();
        for (String line : CliFixtures.text(version + "/" + folder + "/" + name + "/lifecycle-actions.txt").split("\n")) {
            Matcher row = ROW.matcher(line);
            if (row.matches()) rows.add(row.group(1));
            else if (!line.isBlank() && !Character.isWhitespace(line.charAt(0)) && !line.startsWith("Lifecycle actions (")
                    && !line.startsWith("Show one hook")) hooks.add(line.strip());
        }
        return List.of(hooks, rows);
    }

    @Test
    void labelsAndOrderAreTheClisOwnTextOutput() {

        for (String v : LIFECYCLE) {
            for (String[] c : List.of(new String[]{"lifecycle", "ok"}, new String[]{"lifecycle", "markup-instructions"},
                    new String[]{"lifecycle-store", "store-with-valid-block"},
                    new String[]{"lifecycle-store", "global-default-store-with-valid-block"})) {
                DefaultMutableTreeNode group = SpecTreeModel.lifecycleNode(read(v, c[0], c[1]), null, 0);
                assertNotNull(group, c[1]);
                List<String> hooks = new ArrayList<>(), rows = new ArrayList<>();
                for (DefaultMutableTreeNode hook : children(group)) {
                    assertEquals(TreeNodeType.LIFECYCLE_HOOK, data(hook).type());
                    hooks.add(data(hook).label());
                    for (DefaultMutableTreeNode action : children(hook)) {
                        assertEquals(TreeNodeType.LIFECYCLE_ACTION, data(action).type());
                        rows.add(data(action).label());
                    }
                }
                assertEquals(textOutline(v, c[0], c[1]), List.of(hooks, rows), c[1]);
                assertEquals(TreeNodeType.LIFECYCLE, data(group).type());
                assertEquals("Lifecycle actions \u00b7 " + rows.size(), data(group).label(), c[1]);
            }

        }

    }

    @Test
    void nothingToShowGivesNoNode() {

        for (String v : LIFECYCLE) {
            for (String name : List.of("unconfigured", "empty-block", "null-block", "actions-without-triggers")) {
                assertNull(SpecTreeModel.lifecycleNode(read(v, "lifecycle", name), null, 0), name);
            }
            for (String name : List.of("unknown-store", "pointer-syntax-error-with-block")) {
                assertNull(SpecTreeModel.lifecycleNode(read(v, "lifecycle-store", name), null, 0), name);
            }
            assertNull(SpecTreeModel.lifecycleNode(new LifecycleActions.Unavailable("x"), null, 0));

        }

    }

    @Test
    void aRefusedBlockIsOneWarningRow() {

        for (String v : LIFECYCLE) {
            LifecycleActions.Invalid invalid = (LifecycleActions.Invalid) read(v, "lifecycle", "many-problems");
            Path config = Path.of("/p/openspec/config.yaml");
            DefaultMutableTreeNode found = SpecTreeModel.lifecycleNode(invalid, config, 4);
            assertEquals("Lifecycle actions", data(found).label());
            assertEquals(1, found.getChildCount());
            TreeNodeData row = data(children(found).get(0));
            assertEquals(TreeNodeType.LIFECYCLE_INVALID, row.type());
            assertEquals("Lifecycle configuration is invalid. Double-click to open config.yaml", row.label());
            assertEquals(invalid.messages().get(0) + " and " + (invalid.messages().size() - 1) + " more", row.tooltip());
            LifecycleDetail.InvalidDetail detail = (LifecycleDetail.InvalidDetail) row.lifecycle();
            assertEquals(invalid.messages(), detail.messages());
            String captured = JsonParser.parseString(run(v, "lifecycle", "many-problems").stdout()).getAsJsonObject()
                    .getAsJsonArray("status").get(0).getAsJsonObject().get("fix").getAsString();
            assertEquals(captured, detail.fix(), "the CLI's own fix, kept");
            assertEquals("/p/openspec/config.yaml", detail.configFile());
            assertEquals(4, detail.line());

            TreeNodeData none = data(children(SpecTreeModel.lifecycleNode(invalid, null, 0)).get(0));
            assertEquals("Lifecycle configuration is invalid. Run Validate for details.", none.label());
            LifecycleActions.Invalid one = (LifecycleActions.Invalid) read(v, "lifecycle", "unknown-hook");
            assertEquals(1, one.messages().size(), "capture precondition");
            assertEquals(one.messages().get(0), data(children(SpecTreeModel.lifecycleNode(one, null, 0)).get(0)).tooltip());

        }

    }

    @Test
    void idsSurviveACountModeOrTitleChange() {

        for (String v : LIFECYCLE) {
            DefaultMutableTreeNode group = SpecTreeModel.lifecycleNode(read(v, "lifecycle", "ok"), null, 0);
            assertEquals("lifecycle", data(group).getPathElementId());
            List<String> ids = new ArrayList<>();
            for (DefaultMutableTreeNode hook : children(group)) {
                ids.add(data(hook).getPathElementId());
                for (DefaultMutableTreeNode action : children(hook)) ids.add(data(action).getPathElementId());
            }
            assertEquals(ids.size(), ids.stream().distinct().count(), "start-issue under two hooks gives two ids: " + ids);
            assertTrue(ids.contains("lifecycle-action:change.apply.before/start-issue"), ids.toString());

            LifecycleActions.Action a = new LifecycleActions.Action("x", "auto", "One", null, "Do.");
            LifecycleActions.Action b = new LifecycleActions.Action("x", "suggest", "Two", "d", "Do it.");
            assertEquals(new TreeNodeData("x (auto): One", TreeNodeType.LIFECYCLE_ACTION, null, null, null, null, null, null,
                            new LifecycleDetail.ActionDetail("h", a)).getPathElementId(),
                    new TreeNodeData("x (suggest): Two", TreeNodeType.LIFECYCLE_ACTION, null, null, null, null, null, null,
                            new LifecycleDetail.ActionDetail("h", b)).getPathElementId());
            assertEquals("lifecycle", new TreeNodeData("Lifecycle actions \u00b7 9", TreeNodeType.LIFECYCLE, null).getPathElementId());
            assertEquals("lifecycle-invalid", new TreeNodeData("any", TreeNodeType.LIFECYCLE_INVALID, null).getPathElementId());

        }

    }

    // ---- Preview ----------------------------------------------------------------------------------------------------

    private static LifecycleDetail detailOf(DefaultMutableTreeNode node) {
        return data(node).lifecycle();
    }

    @Test
    void theGroupNamesTheClisRootAndWhoHandlesTheActions() {

        for (String v : LIFECYCLE) {
            for (String[] c : List.of(new String[]{"lifecycle", "ok", "the project's own openspec/"},
                    new String[]{"lifecycle-store", "store-with-valid-block", "a store the project declares"},
                    new String[]{"lifecycle-store", "global-default-store-with-valid-block", "the global default store"})) {
                String html = SpecPreviewRenderer.renderLifecycle(detailOf(SpecTreeModel.lifecycleNode(read(v, c[0], c[1]), null, 0)));
                JsonObject root = JsonParser.parseString(run(v, c[0], c[1]).stdout()).getAsJsonObject().getAsJsonObject("root");
                assertTrue(html.contains("configured for <code>" + root.get("path").getAsString() + "</code> (" + c[2] + ")"),
                        c[1] + ": " + html);
                assertTrue(html.contains(SpecPreviewRenderer.LIFECYCLE_WHO), c[1]);
                assertTrue(html.contains("once the agent's OpenSpec skills come from OpenSpec 2.3 or later"), c[1]);
                assertTrue(html.contains("This plugin never runs them. Its New Change, Archive and Bulk Archive, and Propose and"
                        + " Fast-Forward with Direct API, skip them, and say so before they run"));
                assertFalse(html.contains("<a "), "nothing to click: " + html);
            }
            // Sources no capture produces: input derived from a capture with the source replaced.
            CliOutputParser.ValidateRoot captured = ((LifecycleActions.Listed) read(v, "lifecycle", "ok")).root();
            for (String[] s : List.of(new String[]{"implicit", "no OpenSpec root found, the working directory"},
                    new String[]{"store", "a store named on the command line"}, new String[]{"later_source", "later_source"})) {
                String html = SpecPreviewRenderer.renderLifecycle(new LifecycleDetail.Group(
                        new CliOutputParser.ValidateRoot(captured.path(), s[0], null)));
                assertTrue(html.contains("(" + s[1] + ")"), s[0] + ": " + html);
            }

        }

    }

    @Test
    void anActionShowsEveryFieldAndWhatItsModeMeans() {

        for (String v : LIFECYCLE) {
            LifecycleActions.Listed ok = (LifecycleActions.Listed) read(v, "lifecycle", "ok");
            int auto = 0, suggest = 0;
            for (LifecycleActions.Hook hook : ok.hooks()) {
                for (LifecycleActions.Action action : hook.actions()) {
                    String html = SpecPreviewRenderer.renderLifecycle(new LifecycleDetail.ActionDetail(hook.hook(), action));
                    String escaped = action.instructions().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
                    assertTrue(html.contains(hook.hook()) && html.contains(action.id()) && html.contains(action.title())
                            && html.contains("<pre>" + escaped + "</pre>"), html);
                    if (action.description() != null) assertTrue(html.contains(action.description()), html);
                    if (action.mode().equals("auto")) {
                        auto++;
                        assertTrue(html.contains("without asking first; its normal tool permissions still apply"), html);
                    } else {
                        suggest++;
                        assertTrue(html.contains("waits for your answer, then follows it only if you accept"), html);
                    }
                    assertTrue(html.contains("Mode for this hook"), html);
                    assertFalse(html.contains("<a "), html);
                }
            }
            assertTrue(auto > 0 && suggest > 0, "capture precondition: both modes");

        }

    }

    @Test
    void markupIsShownVerbatimNotRendered() {

        for (String v : LIFECYCLE) {
            LifecycleActions.Listed listed = (LifecycleActions.Listed) read(v, "lifecycle", "markup-instructions");
            LifecycleActions.Action action = listed.hooks().get(0).actions().get(0);
            assertTrue(action.instructions().contains("<i>") && action.instructions().contains("&"), "capture precondition");
            String html = SpecPreviewRenderer.renderLifecycle(new LifecycleDetail.ActionDetail(listed.hooks().get(0).hook(), action));
            String escaped = action.instructions().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
            assertTrue(html.contains("<pre>" + escaped + "</pre>"), html);
            assertFalse(html.contains("<i>") || html.contains("<b>bold"), html);
            assertTrue(html.contains("**markdown**") && html.contains("[a link](https://example.com)"), "markdown stays text: " + html);

        }

    }

    /** Forward-compatibility probe, not a contract: the CLI refuses an unknown mode today ({@code bad-mode}). */
    @Test
    void anUnknownModeIsShownWithoutAMeaning() {
        for (String v : LIFECYCLE) {
            LifecycleActions.Action captured = ((LifecycleActions.Listed) read(v, "lifecycle", "ok")).hooks().get(0).actions().get(0);
            LifecycleActions.Action later = new LifecycleActions.Action(captured.id(), "later", captured.title(),
                    captured.description(), captured.instructions());
            String html = SpecPreviewRenderer.renderLifecycle(new LifecycleDetail.ActionDetail("change.apply.before", later));
            assertTrue(html.contains("<code>later</code></td>"), html);
            assertFalse(html.contains("without asking") || html.contains("waits for your answer"), html);
        }
    }

    @Test
    void aCustomHookSaysItIsHandledOnlyWhenInvoked() {

        for (String v : LIFECYCLE) {
            LifecycleActions.Listed ok = (LifecycleActions.Listed) read(v, "lifecycle", "ok");
            LifecycleActions.Hook custom = ok.hooks().stream().filter(h -> h.hook().startsWith("custom.")).findFirst().orElseThrow();
            LifecycleActions.Hook builtIn = ok.hooks().get(0);
            String html = SpecPreviewRenderer.renderLifecycle(new LifecycleDetail.HookDetail(custom.hook(), custom.actions().size()));
            assertTrue(html.contains("handled only when something invokes it"), html);
            assertFalse(html.contains(" runs"), html);
            String single = SpecPreviewRenderer.renderLifecycle(new LifecycleDetail.HookDetail(builtIn.hook(), 1));
            assertFalse(single.contains("handled only when"));
            assertTrue(single.contains("1 action."), single);
            assertTrue(SpecPreviewRenderer.renderLifecycle(new LifecycleDetail.HookDetail(builtIn.hook(), 2)).contains("2 actions."));

        }

    }

    @Test
    void anInvalidBlockListsEveryProblemAndTheConsequence() {

        for (String v : LIFECYCLE) {
            LifecycleActions.Invalid invalid = (LifecycleActions.Invalid) read(v, "lifecycle", "many-problems");
            String html = SpecPreviewRenderer.renderLifecycle(detailOf(children(SpecTreeModel.lifecycleNode(invalid, null, 0)).get(0)));
            for (String message : invalid.messages()) {
                assertTrue(html.contains("<li>" + message.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;") + "</li>"),
                        message);
            }
            assertTrue(html.contains(SpecPreviewRenderer.LIFECYCLE_INVALID_CONSEQUENCE), html);
            assertTrue(html.contains("<b>The CLI says:</b> " + invalid.fix().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")), html);
            assertFalse(SpecPreviewRenderer.renderLifecycle(new LifecycleDetail.Group(null)).contains("configured for"),
                    "a refused block's group names no root");
            assertFalse(html.contains("<a "), html);

        }

    }

    // ---- Skipping the run when no config holds a block --------------------------------------------------------------

    private static Path config(Path root, String text) throws java.io.IOException {
        java.nio.file.Files.createDirectories(root.resolve("openspec"));
        return java.nio.file.Files.writeString(root.resolve("openspec/config.yaml"), text);
    }

    private static com.johnnyblabs.openspec.root.RootResolution rootAt(Path root) {
        return new com.johnnyblabs.openspec.root.RootResolution(root, com.johnnyblabs.openspec.root.RootResolution.Source.NEAREST,
                null, null, null);
    }

    @Test
    void theRunIsSkippedOnlyWhenEveryConfigReadsCleanlyWithoutABlock(@org.junit.jupiter.api.io.TempDir Path tmp) throws Exception {
        for (String v : LIFECYCLE) {
            Path project = tmp.resolve("project"), store = tmp.resolve("store");
            config(project, CliFixtures.text(v + "/lifecycle/unconfigured/config.yaml"));
            assertFalse(SpecTreeModel.mayHaveLifecycleBlock(rootAt(project), project), "no block anywhere");
            assertFalse(SpecTreeModel.mayHaveLifecycleBlock(com.johnnyblabs.openspec.root.RootResolution.none(), tmp.resolve("nowhere")));

            config(project, CliFixtures.text(v + "/lifecycle/ok/config.yaml"));
            assertTrue(SpecTreeModel.mayHaveLifecycleBlock(rootAt(project), project), "the root's config holds one");

            config(project, CliFixtures.text(v + "/lifecycle/syntax-error-in-block/config.yaml"));
            assertTrue(SpecTreeModel.mayHaveLifecycleBlock(rootAt(project), project), "unreadable YAML: the CLI may still answer");

            config(project, "store: demo\n" + "lifecycle:\n  actions: {}\n");
            config(store, CliFixtures.text(v + "/lifecycle/unconfigured/config.yaml"));
            assertTrue(SpecTreeModel.mayHaveLifecycleBlock(rootAt(store), project), "a block beside the pointer counts");
        }
    }
}

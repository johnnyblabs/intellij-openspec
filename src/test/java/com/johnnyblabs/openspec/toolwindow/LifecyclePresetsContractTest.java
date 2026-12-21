package com.johnnyblabs.openspec.toolwindow;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.toolwindow.SpecTreeModel.LifecycleDetail;
import com.johnnyblabs.openspec.toolwindow.SpecTreeModel.TreeNodeData;
import com.johnnyblabs.openspec.toolwindow.SpecTreeModel.TreeNodeType;
import com.johnnyblabs.openspec.util.ApplyState;
import com.johnnyblabs.openspec.util.CliCommands;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.ConfigYaml;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.util.LifecycleActions;
import com.johnnyblabs.openspec.util.LifecycleBypass;
import com.johnnyblabs.openspec.util.OperationLifecycle;
import org.junit.jupiter.api.Test;

import javax.swing.tree.DefaultMutableTreeNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Lifecycle actions from linked presets (CLI 2.4.0), on the {@code <v>/lifecycle-presets/} captures
 * ({@code scripts/capture-lifecycle.py}): the {@code presets} read and the tree, checked against the CLI's own text
 * output; the per-operation read, against each {@code instructions} answer; and the plugin's commands, against the
 * capture script's. 2.3.0 is the baseline, which ignores presets.
 */
@CliFixtureSuite
class LifecyclePresetsContractTest {

    static final List<String> CAPTURED = FixtureVersions.versionsWith("lifecycle-presets", List.of("2.3.0", "2.4.0", "2.4.1"));
    static final List<String> PRESET_RELEASES = FixtureVersions.atLeast(CAPTURED, OperationLifecycle.PRESET_FLOOR);
    static final List<String> BASELINE = FixtureVersions.below(CAPTURED, OperationLifecycle.PRESET_FLOOR);
    static final List<String> LIFECYCLE = FixtureVersions.atLeast(
            FixtureVersions.versionsWith("lifecycle", List.of("2.3.0", "2.4.0", "2.4.1")), "2.3.0");

    /** Every case the script captures, as it names them. */
    static final Set<String> CASES = new TreeSet<>(List.of("preset-with-actions", "preset-only-actions",
            "preset-without-lifecycle", "preset-actions-without-triggers", "two-presets", "first-preset-without-lifecycle",
            "preset-apply-completed", "shared-action-id", "preset-invalid-lifecycle", "project-invalid",
            "missing-collection", "add-invalid-lifecycle", "change-uses-second-preset", "project-and-preset-invalid",
            "repo-preset-invalid-lifecycle", "repo-shared-action-id"));
    /** The cases whose project and presets the CLI can read. */
    static final List<String> READABLE = List.of("preset-with-actions", "preset-only-actions", "preset-without-lifecycle",
            "preset-actions-without-triggers", "two-presets", "first-preset-without-lifecycle", "preset-apply-completed",
            "shared-action-id", "preset-invalid-lifecycle", "change-uses-second-preset");

    private static final Pattern ROW = Pattern.compile("^\\s+\\d+\\. (.+)$");

    private static String folder(String v, String name) {
        return v + "/lifecycle-presets/" + name;
    }

    private static CliRunner.CliResult run(String base) {
        return new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(base + ".exit").strip()),
                CliFixtures.text(base + ".json"), "");
    }

    private static JsonObject json(String base) {
        return JsonParser.parseString(CliFixtures.text(base + ".json")).getAsJsonObject();
    }

    private static List<String> strings(JsonArray array) {
        List<String> out = new ArrayList<>();
        for (JsonElement e : array) out.add(e.getAsString());
        return out;
    }

    @Test
    void everyCaseIsCapturedOnEveryRelease() throws IOException {
        assertFalse(PRESET_RELEASES.isEmpty());
        assertFalse(BASELINE.isEmpty());
        for (String v : CAPTURED) {
            Set<String> found = new TreeSet<>();
            try (Stream<Path> dirs = Files.list(FixtureVersions.CLI.resolve(v).resolve("lifecycle-presets"))) {
                dirs.filter(Files::isDirectory).forEach(d -> found.add(d.getFileName().toString()));
            }
            assertEquals(CASES, found, v);
        }
    }

    /** The CLI's text output under each {@code Preset:} heading, as lines: hooks, rows ({@code id (mode): title}), errors. */
    private static List<String> textAfterPresets(String base) {
        List<String> out = new ArrayList<>();
        boolean inPreset = false;
        for (String line : CliFixtures.text(base + ".txt").split("\n")) {
            if (line.startsWith("Preset: ")) inPreset = true;
            if (!inPreset || line.isBlank() || line.startsWith("Show one hook") || line.startsWith("  Fix: ")) continue;
            Matcher row = ROW.matcher(line);
            if (row.matches()) out.add(row.group(1));
            else if (line.startsWith("  Error: ")) out.add(line.strip());
            else if (!Character.isWhitespace(line.charAt(0))) out.add(line.strip());
        }
        return out;
    }

    /** The tree's labels under its preset children, in order, as {@link #textAfterPresets} lists them. */
    private static List<String> treeAfterPresets(DefaultMutableTreeNode group) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < group.getChildCount(); i++) {
            DefaultMutableTreeNode child = (DefaultMutableTreeNode) group.getChildAt(i);
            if (((TreeNodeData) child.getUserObject()).type() != TreeNodeType.LIFECYCLE_PRESET) continue;
            java.util.Enumeration<javax.swing.tree.TreeNode> all = child.preorderEnumeration();
            while (all.hasMoreElements()) out.add(((TreeNodeData) ((DefaultMutableTreeNode) all.nextElement()).getUserObject()).label());
        }
        return out;
    }

    @Test
    void thePresetsReadAndTheTreeAreTheClisOwnTextOutput() {
        for (String v : PRESET_RELEASES) {
            for (String name : READABLE) {
                String base = folder(v, name) + "/lifecycle-actions";
                LifecycleActions.Listed listed = assertInstanceOf(LifecycleActions.Listed.class, LifecycleActions.read(run(base)), base);
                JsonArray presets = json(base).getAsJsonArray("presets");
                assertNotNull(presets, base + ": a linked preset always gives the key");
                assertEquals(presets.size(), listed.presets().size(), base);
                for (int i = 0; i < presets.size(); i++) {
                    JsonObject p = presets.get(i).getAsJsonObject();
                    LifecycleActions.Preset read = listed.presets().get(i);
                    assertEquals(p.get("name").getAsString(), read.name(), base);
                    if (p.has("error")) {
                        JsonObject e = p.getAsJsonObject("error");
                        assertEquals(e.get("message").getAsString(), read.error().message(), base);
                        assertEquals(strings(e.getAsJsonArray("issues")), read.error().issues(), base);
                        assertEquals(e.get("fix").getAsString(), read.error().fix(), base);
                        assertTrue(read.hooks().isEmpty(), base);
                    } else {
                        assertNull(read.error(), base);
                    }
                }
                DefaultMutableTreeNode group = SpecTreeModel.lifecycleNode(listed, null, 0, true);
                if (listed.isEmpty()) {
                    assertNull(group, base);
                    continue;
                }
                assertNotNull(group, base);
                assertEquals(textAfterPresets(base), treeAfterPresets(group), base);
                // The project's hooks come first, then the presets, as the text output prints them.
                boolean seenPreset = false;
                for (int i = 0; i < group.getChildCount(); i++) {
                    TreeNodeType type = ((TreeNodeData) ((DefaultMutableTreeNode) group.getChildAt(i)).getUserObject()).type();
                    if (type == TreeNodeType.LIFECYCLE_PRESET) seenPreset = true;
                    else assertFalse(seenPreset, base + ": a project hook after a preset");
                }
            }
        }
    }

    @Test
    void aPresetOnlyProjectStillHasANodeAndAPresetWithoutActionsHasNoChild() {
        for (String v : PRESET_RELEASES) {
            String only = folder(v, "preset-only-actions") + "/lifecycle-actions";
            LifecycleActions.Listed listed = (LifecycleActions.Listed) LifecycleActions.read(run(only));
            assertTrue(listed.hooks().isEmpty(), only);
            assertNotNull(SpecTreeModel.lifecycleNode(listed, null, 0, true), only);
            for (String name : List.of("preset-without-lifecycle", "preset-actions-without-triggers")) {
                String base = folder(v, name) + "/lifecycle-actions";
                LifecycleActions.Listed none = (LifecycleActions.Listed) LifecycleActions.read(run(base));
                assertTrue(none.presets().isEmpty(), base);
                assertFalse(treeAfterPresets(SpecTreeModel.lifecycleNode(none, null, 0, true)).contains("Preset: team"), base);
            }
        }
    }

    @Test
    void aPresetErrorKeepsTheProjectsHooksAndItsRowOpensNothing() {
        for (String v : PRESET_RELEASES) {
            for (String name : List.of("shared-action-id", "preset-invalid-lifecycle")) {
                String base = folder(v, name) + "/lifecycle-actions";
                LifecycleActions.Listed listed = (LifecycleActions.Listed) LifecycleActions.read(run(base));
                assertFalse(listed.hooks().isEmpty(), base);
                DefaultMutableTreeNode group = SpecTreeModel.lifecycleNode(listed, null, 0, true);
                DefaultMutableTreeNode preset = (DefaultMutableTreeNode) group.getChildAt(group.getChildCount() - 1);
                DefaultMutableTreeNode row = (DefaultMutableTreeNode) preset.getChildAt(0);
                TreeNodeData data = (TreeNodeData) row.getUserObject();
                assertEquals(TreeNodeType.LIFECYCLE_PRESET_ERROR, data.type(), base);
                LifecycleDetail.PresetErrorDetail detail = (LifecycleDetail.PresetErrorDetail) data.lifecycle();
                String html = SpecPreviewRenderer.renderLifecycle(detail);
                JsonObject error = json(base).getAsJsonArray("presets").get(0).getAsJsonObject().getAsJsonObject("error");
                for (String issue : strings(error.getAsJsonArray("issues"))) assertTrue(html.contains(escape(issue)), base);
                assertTrue(html.contains(escape(error.get("fix").getAsString())), base);
                assertTrue(html.contains(SpecPreviewRenderer.LIFECYCLE_PRESET_ERROR_CONSEQUENCE.substring(0, 40)), base);
                assertFalse(data.lifecycle() instanceof LifecycleDetail.InvalidDetail, "only the invalid-block row opens a file");
            }
        }
    }

    /** The panel opens a preset whose error is new: it finds exactly the presets holding an error row. */
    @Test
    void thePanelFindsEachPresetThatHoldsAnError() {
        for (String v : PRESET_RELEASES) {
            for (String name : READABLE) {
                String base = folder(v, name) + "/lifecycle-actions";
                LifecycleActions.Listed listed = (LifecycleActions.Listed) LifecycleActions.read(run(base));
                DefaultMutableTreeNode group = SpecTreeModel.lifecycleNode(listed, null, 0, true);
                if (group == null) continue;
                DefaultMutableTreeNode root = new DefaultMutableTreeNode("root");
                root.add(group);
                java.util.Map<String, javax.swing.tree.TreePath> paths =
                        OpenSpecToolWindowPanel.presetErrorPaths(new javax.swing.tree.DefaultTreeModel(root));
                List<String> withError = listed.presets().stream().filter(p -> p.error() != null)
                        .map(p -> "lifecycle-preset:" + p.name()).toList();
                assertEquals(withError, List.copyOf(paths.keySet()), base);
            }
        }
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    @Test
    void aPresetsActionNamesItsPresetAndKeepsItsOwnId() {
        for (String v : PRESET_RELEASES) {
            String base = folder(v, "preset-with-actions") + "/lifecycle-actions";
            DefaultMutableTreeNode group = SpecTreeModel.lifecycleNode(LifecycleActions.read(run(base)), null, 0, true);
            Set<String> ids = new java.util.HashSet<>();
            java.util.Enumeration<javax.swing.tree.TreeNode> all = group.preorderEnumeration();
            int presetActions = 0;
            while (all.hasMoreElements()) {
                TreeNodeData data = (TreeNodeData) ((DefaultMutableTreeNode) all.nextElement()).getUserObject();
                assertTrue(ids.add(data.getPathElementId()), base + ": duplicate id " + data.getPathElementId());
                if (data.lifecycle() instanceof LifecycleDetail.ActionDetail a && a.preset() != null) {
                    presetActions++;
                    assertTrue(SpecPreviewRenderer.renderLifecycle(a).contains("<td><b>Preset</b></td><td>team</td>"), base);
                }
            }
            assertTrue(presetActions > 0, base);
            assertTrue(SpecPreviewRenderer.renderLifecycle(((TreeNodeData) group.getUserObject()).lifecycle())
                    .contains(SpecPreviewRenderer.LIFECYCLE_PRESETS), base);
        }
    }

    @Test
    void failuresAreTheirOwnAnswers() {
        for (String v : PRESET_RELEASES) {
            assertInstanceOf(LifecycleActions.Invalid.class,
                    LifecycleActions.read(run(folder(v, "project-invalid") + "/lifecycle-actions")), v);
            LifecycleActions.Result missing = LifecycleActions.read(run(folder(v, "missing-collection") + "/lifecycle-actions"));
            assertInstanceOf(LifecycleActions.Unavailable.class, missing, v);
            assertNull(SpecTreeModel.lifecycleNode(missing, null, 0, true), v);
            for (String stem : List.of("instructions-create", "instructions-archive-preset", "instructions-apply")) {
                assertInstanceOf(OperationLifecycle.Unavailable.class,
                        OperationLifecycle.read(run(folder(v, "missing-collection") + "/" + stem)), v + " " + stem);
            }
        }
        for (String v : BASELINE) {
            LifecycleActions.Listed listed = (LifecycleActions.Listed)
                    LifecycleActions.read(run(folder(v, "preset-with-actions") + "/lifecycle-actions"));
            assertTrue(listed.presets().isEmpty(), v + ": no presets before 2.4.0");
        }
    }

    // ---- the per-operation read -----------------------------------------------------------------------------------

    private static List<String> titles(JsonObject read, String checkpoint) {
        List<String> out = new ArrayList<>();
        if (!read.has("lifecycle") || !read.getAsJsonObject("lifecycle").has(checkpoint)) return out;
        for (JsonElement a : read.getAsJsonObject("lifecycle").getAsJsonArray(checkpoint)) {
            out.add(a.getAsJsonObject().get("title").getAsString());
        }
        return out;
    }

    @Test
    void theOperationReadIsEachInstructionsAnswer() {
        List<String> stems = List.of("instructions-create", "instructions-create-schema", "instructions-apply",
                "instructions-apply-preset", "instructions-archive", "instructions-archive-preset");
        int read = 0;
        for (String v : PRESET_RELEASES) {
            for (String name : READABLE) {
                for (String stem : stems) {
                    String base = folder(v, name) + "/" + stem;
                    OperationLifecycle.Read r = assertInstanceOf(OperationLifecycle.Read.class,
                            OperationLifecycle.read(run(base)), base);
                    JsonObject json = json(base);
                    assertEquals(json.has("preset") ? json.get("preset").getAsString() : null, r.preset(), base);
                    assertEquals(titles(json, "before"), r.before().stream().map(LifecycleActions.Action::title).toList(), base);
                    assertEquals(titles(json, "completed"), r.completed().stream().map(LifecycleActions.Action::title).toList(), base);
                    if (json.has("lifecycleError")) {
                        JsonObject e = json.getAsJsonObject("lifecycleError");
                        assertEquals(e.get("message").getAsString(), r.error().message(), base);
                        assertEquals(strings(e.getAsJsonArray("issues")), r.error().issues(), base);
                        assertEquals(e.get("fix").getAsString(), r.error().fix(), base);
                    } else {
                        assertNull(r.error(), base);
                    }
                    read++;
                }
            }
        }
        assertTrue(read >= READABLE.size() * stems.size() * 2, "every readable case on both 2.4 releases");
    }

    @Test
    void theCreateReadUsesThePresetNewChangeRecords() {
        for (String v : PRESET_RELEASES) {
            for (String name : READABLE) {
                String f = folder(v, name);
                String recorded = CliFixtures.text(f + "/new-change.openspec.yaml");
                JsonObject create = json(f + "/instructions-create");
                assertTrue(recorded.contains("preset: " + create.get("preset").getAsString() + "\n"), f);
                assertFalse(CliFixtures.text(f + "/new-change-schema.openspec.yaml").contains("preset:"), f);
                assertFalse(json(f + "/instructions-create-schema").has("preset"), f);
            }
        }
    }

    /** On a release with no presets, the gate's {@code lifecycle actions} path names what the agent's reads list. */
    @Test
    void lifecycleActionsAndTheOperationReadsAgreeWithoutPresets() throws IOException {
        int compared = 0;
        for (String v : LIFECYCLE) {
            try (Stream<Path> dirs = Files.list(FixtureVersions.CLI.resolve(v).resolve("lifecycle"))) {
                for (Path dir : dirs.filter(Files::isDirectory).sorted().toList()) {
                    String f = v + "/lifecycle/" + dir.getFileName();
                    if (!CliFixtures.exists(f + "/instructions-archive.json")) continue;
                    LifecycleActions.Result actions = LifecycleActions.read(run(f + "/lifecycle-actions"));
                    for (String[] op : List.of(new String[]{"instructions-archive", LifecycleBypass.ARCHIVE},
                            new String[]{"instructions-create", LifecycleBypass.CREATE},
                            new String[]{"instructions-apply", LifecycleBypass.APPLY})) {
                        LifecycleBypass.Notice fromActions = LifecycleBypass.select(actions, op[1]);
                        LifecycleBypass.Notice fromRead = LifecycleBypass.select(OperationLifecycle.read(run(f + "/" + op[0])),
                                op[1], null);
                        if (!(fromActions instanceof LifecycleBypass.InvalidConfig)
                                && !(actions instanceof LifecycleActions.Listed)) {
                            continue; // the root couldn't be read: neither answers with actions
                        }
                        assertEquals(fromActions.getClass(), fromRead.getClass(), f + " " + op[0]);
                        if (fromActions instanceof LifecycleBypass.Skipped s) {
                            assertEquals(s.titles(), ((LifecycleBypass.Skipped) fromRead).titles(), f + " " + op[0]);
                        }
                        compared++;
                    }
                }
            }
        }
        assertTrue(compared > 100, "compared " + compared);
    }

    @Test
    void applyStateKeepsTheChangesOwnLifecycle() {
        for (String v : PRESET_RELEASES) {
            for (String stem : List.of("instructions-apply", "instructions-apply-preset")) {
                String base = folder(v, "preset-apply-completed") + "/" + stem;
                ApplyState state = ApplyState.read(run(base));
                assertNotNull(state, base);
                assertEquals(titles(json(base), "completed"),
                        state.lifecycle().completed().stream().map(LifecycleActions.Action::title).toList(), base);
            }
        }
        for (String v : LIFECYCLE) {
            String base = v + "/lifecycle/apply-completed-only/instructions-apply";
            assertEquals(titles(json(base), "completed"),
                    ApplyState.read(run(base)).lifecycle().completed().stream().map(LifecycleActions.Action::title).toList(), base);
        }
    }

    @Test
    void thePluginsCommandsAreTheCapturedOnes() throws IOException {
        String script = Files.readString(Path.of("scripts/capture-lifecycle.py"));
        for (com.johnnyblabs.openspec.util.CliArgs args : List.of(CliCommands.createInstructions(com.johnnyblabs.openspec.util.ChangeCreation.DEFAULT),
                CliCommands.createInstructions(new com.johnnyblabs.openspec.util.ChangeCreation.Schema("spec-driven")), CliCommands.instructions("archive", "demo-preset"),
                CliCommands.instructions("apply", "demo-preset"), CliCommands.lifecycleActions())) {
            String literal = "[" + String.join(", ", args.requested().stream().map(a -> "\"" + a + "\"").toList()) + "]";
            assertTrue(script.contains(literal), "not a captured command: " + literal);
        }
        assertEquals(List.of("instructions", "create", "--json"), CliCommands.createInstructions(com.johnnyblabs.openspec.util.ChangeCreation.ofSchema(" ")).requested());
    }

    /** A config with no {@code lifecycle} key, whose linked preset the CLI lists actions for, is never skipped. */
    @Test
    void thePrefilterLetsAPresetOnlyProjectThrough(@org.junit.jupiter.api.io.TempDir Path tmp) throws IOException {
        for (String v : PRESET_RELEASES) {
            String f = folder(v, "preset-only-actions");
            JsonObject layout = JsonParser.parseString(CliFixtures.text(f + "/layout.json")).getAsJsonObject();
            String config = layout.getAsJsonObject("files").get("/fixture/demo-project/openspec/config.yaml").getAsString();
            assertEquals(Boolean.FALSE, ConfigYaml.hasLifecycleKey(config), f);
            assertFalse(((LifecycleActions.Listed) LifecycleActions.read(run(f + "/lifecycle-actions"))).isEmpty(), f);
            Path project = tmp.resolve(v);
            Files.createDirectories(project.resolve("openspec"));
            Files.writeString(project.resolve("openspec/config.yaml"), config);
            assertTrue(SpecTreeModel.mayHaveLifecycleBlock(new com.johnnyblabs.openspec.root.RootResolution(project,
                    com.johnnyblabs.openspec.root.RootResolution.Source.NEAREST, null, null, null), project), f);
        }
    }

    @Test
    void aPresetsKeyIsSeenWhereTheCliReadsOne() {
        for (String v : PRESET_RELEASES) {
            for (String name : READABLE) {
                JsonObject layout = JsonParser.parseString(CliFixtures.text(folder(v, name) + "/layout.json")).getAsJsonObject();
                String config = layout.getAsJsonObject("files").get("/fixture/demo-project/openspec/config.yaml").getAsString();
                assertEquals(Boolean.TRUE, ConfigYaml.hasPresetsKey(config), name);
            }
        }
        for (String v : LIFECYCLE) {
            String config = CliFixtures.text(v + "/lifecycle/ok/config.yaml");
            assertEquals(Boolean.FALSE, ConfigYaml.hasPresetsKey(config), v);
            assertEquals(Boolean.TRUE, ConfigYaml.hasLifecycleKey(config), v);
        }
    }

    // ---- what the readers refuse: a capture with one part made unreadable -----------------------------------------

    private static CliRunner.CliResult perturbed(String base, java.util.function.Consumer<JsonObject> change) {
        JsonObject json = json(base);
        change.accept(json);
        return new CliRunner.CliResult(0, json.toString(), "");
    }

    private static JsonObject firstPreset(JsonObject json) {
        return json.getAsJsonArray("presets").get(0).getAsJsonObject();
    }

    @Test
    void aPresetsEntryTheReaderCantReadMakesTheRunUnavailable() {
        for (String v : PRESET_RELEASES) {
            String ok = folder(v, "preset-with-actions") + "/lifecycle-actions";
            String error = folder(v, "shared-action-id") + "/lifecycle-actions";
            List<java.util.function.Consumer<JsonObject>> breaks = List.of(
                    j -> j.addProperty("presets", "team"),
                    j -> firstPreset(j).remove("name"),
                    j -> firstPreset(j).remove("hooks"),
                    j -> firstPreset(j).getAsJsonArray("hooks").get(0).getAsJsonObject().remove("actions"),
                    j -> j.getAsJsonArray("presets").set(0, new com.google.gson.JsonPrimitive("team")));
            for (int i = 0; i < breaks.size(); i++) {
                assertInstanceOf(LifecycleActions.Unavailable.class, LifecycleActions.read(perturbed(ok, breaks.get(i))),
                        ok + " break " + i);
            }
            List<java.util.function.Consumer<JsonObject>> errorBreaks = List.of(
                    j -> firstPreset(j).addProperty("error", "broken"),
                    j -> firstPreset(j).getAsJsonObject("error").remove("message"),
                    j -> firstPreset(j).getAsJsonObject("error").remove("issues"),
                    j -> firstPreset(j).getAsJsonObject("error").getAsJsonArray("issues").set(0, new com.google.gson.JsonPrimitive(1)));
            for (int i = 0; i < errorBreaks.size(); i++) {
                assertInstanceOf(LifecycleActions.Unavailable.class, LifecycleActions.read(perturbed(error, errorBreaks.get(i))),
                        error + " break " + i);
            }
            // An error with no fix keeps it null: the fix is the CLI's, never invented.
            LifecycleActions.Listed noFix = (LifecycleActions.Listed) LifecycleActions.read(
                    perturbed(error, j -> firstPreset(j).getAsJsonObject("error").remove("fix")));
            assertNull(noFix.presets().get(0).error().fix(), error);
        }
    }

    @Test
    void anOperationLifecycleTheReaderCantReadIsUnavailable() {
        for (String v : PRESET_RELEASES) {
            String base = folder(v, "preset-with-actions") + "/instructions-archive-preset";
            for (java.util.function.Consumer<JsonObject> b : List.<java.util.function.Consumer<JsonObject>>of(
                    j -> j.addProperty("lifecycle", "x"),
                    j -> j.getAsJsonObject("lifecycle").addProperty("before", "x"),
                    j -> j.getAsJsonObject("lifecycle").getAsJsonArray("before").get(0).getAsJsonObject().remove("instructions"))) {
                assertInstanceOf(OperationLifecycle.Unavailable.class, OperationLifecycle.read(perturbed(base, b)), base);
            }
            assertInstanceOf(OperationLifecycle.Unavailable.class,
                    OperationLifecycle.read(new CliRunner.CliResult(0, "[]", "")), "not an object");
        }
    }

    @Test
    void anErrorWithNoIssuesIsNamedByItsMessage() {
        for (String v : PRESET_RELEASES) {
            String base = folder(v, "shared-action-id") + "/instructions-create";
            JsonObject json = json(base);
            String message = json.getAsJsonObject("lifecycleError").get("message").getAsString();
            LifecycleBypass.Notice notice = LifecycleBypass.select(OperationLifecycle.read(perturbed(base,
                    j -> j.getAsJsonObject("lifecycleError").add("issues", new JsonArray()))), LifecycleBypass.CREATE, null);
            assertEquals(List.of(message), ((LifecycleBypass.InvalidConfig) notice).messages(), base);
        }
    }

    @Test
    void theGroupCountsEveryActionShownAndNoneWhenOnlyAnErrorIsListed() {
        for (String v : PRESET_RELEASES) {
            for (String name : READABLE) {
                String base = folder(v, name) + "/lifecycle-actions";
                DefaultMutableTreeNode group = SpecTreeModel.lifecycleNode(LifecycleActions.read(run(base)), null, 0, true);
                if (group == null) continue;
                long rows = java.util.Arrays.stream(CliFixtures.text(base + ".txt").split("\n"))
                        .filter(l -> ROW.matcher(l).matches()).count();
                assertEquals(rows == 0 ? "Lifecycle actions" : "Lifecycle actions \u00b7 " + rows,
                        ((TreeNodeData) group.getUserObject()).label(), base);
            }
            String error = folder(v, "shared-action-id") + "/lifecycle-actions";
            DefaultMutableTreeNode onlyError = SpecTreeModel.lifecycleNode(LifecycleActions.read(
                    perturbed(error, j -> j.add("hooks", new JsonArray()))), null, 0, true);
            assertEquals("Lifecycle actions", ((TreeNodeData) onlyError.getUserObject()).label(), error);
        }
    }
}

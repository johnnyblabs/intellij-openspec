package com.johnnyblabs.openspec.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link LifecycleActions} on every captured {@code lifecycle actions --json} run: the 2.3.0 and 2.2.0
 * {@code lifecycle/} and {@code lifecycle-store/} cases. Each run is fed from the capture (stdout, stderr and exit
 * code), and every expected value is read from the capture's own JSON, never retyped.
 */
@CliFixtureSuite
class LifecycleActionsContractTest {

    /** The newest release that captured lifecycle/: a re-capture of a newer release moves the replay to it. */
    private static final String NEWEST = com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("lifecycle", java.util.List.of("2.3.0", "2.4.0", "2.4.1")).getLast();

    private static final List<String> VERSIONS = FixtureVersions.versionsWith("lifecycle", List.of("2.2.0", "2.3.0", "2.4.0", "2.4.1"));
    private static final List<String> FOLDERS = List.of("lifecycle", "lifecycle-store");
    /** Store cases whose root can't be resolved: the root's envelope, not a lifecycle one. */
    private static final Set<String> ROOT_ERRORS = Set.of("unknown-store", "pointer-syntax-error-with-block");
    /** Configs with a block that attaches no action to a hook (configs with no block list none either). */
    private static final Set<String> EMPTY = Set.of("unconfigured", "empty-block", "null-block", "actions-without-triggers");

    private static CliRunner.CliResult run(String version, String folder, String name) {
        String base = version + "/" + folder + "/" + name + "/lifecycle-actions";
        String stderr = Files.exists(FixtureVersions.CLI.resolve(base + ".stderr")) ? CliFixtures.text(base + ".stderr") : "";
        return new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(base + ".exit").strip()),
                CliFixtures.text(base + ".json"), stderr);
    }

    private static List<String> cases(String version, String folder) throws IOException {
        try (Stream<Path> dirs = Files.list(FixtureVersions.CLI.resolve(version).resolve(folder))) {
            return dirs.filter(Files::isDirectory).map(d -> d.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void everyCaseHasACapturedRun() throws IOException {
        for (String version : VERSIONS) {
            List<String> project = cases(version, "lifecycle"), store = cases(version, "lifecycle-store");
            assertTrue(project.size() >= 54, version + " project cases: " + project.size());
            assertEquals(new TreeSet<>(Set.of("store-pointer-with-block", "store-with-broken-block",
                    "store-pointer-and-store-blocks", "store-pointer-null-block", "store-pointer-yml",
                    "global-default-store-broken-block", "planning-root-beside-pointer", "pointer-syntax-error-with-block",
                    "store-pointer-local-tag-with-block", "store-with-valid-block", "global-default-store-with-valid-block",
                    "unknown-store")), new TreeSet<>(store), version);
            for (String folder : FOLDERS) {
                for (String name : cases(version, folder)) {
                    assertTrue(Files.exists(FixtureVersions.CLI.resolve(version + "/" + folder + "/" + name
                            + "/lifecycle-actions.json")), version + " " + folder + "/" + name);
                }
            }
        }
    }

    @Test
    void releasesWithoutTheCommandReadAsUnavailable() throws IOException {
        for (String folder : FOLDERS) {
            for (String name : cases("2.2.0", folder)) {
                CliRunner.CliResult run = run("2.2.0", folder, name);
                assertTrue(run.stderr().contains("unknown command 'lifecycle'"), "capture precondition: " + name);
                assertInstanceOf(LifecycleActions.Unavailable.class, LifecycleActions.read(run), "2.2.0 " + name);
            }
        }
    }

    @Test
    void eachRunIsReadAsTheCaptureCarriesIt() throws IOException {
        // The command arrived in 2.3.0: every release from there replays.
        for (String version : FixtureVersions.atLeast(VERSIONS, "2.3.0")) {
            int listed = 0, invalid = 0, unavailable = 0, actions = 0;
            for (String folder : FOLDERS) {
                for (String name : cases(version, folder)) {
                    CliRunner.CliResult run = run(version, folder, name);
                    JsonObject json = JsonParser.parseString(run.stdout()).getAsJsonObject();
                    LifecycleActions.Result result = LifecycleActions.read(run);
                    String label = version + " " + folder + "/" + name;
                    if (json.has("status")) {
                        List<JsonObject> status = json.getAsJsonArray("status").asList().stream().map(JsonElement::getAsJsonObject).toList();
                        boolean allInvalid = status.stream().allMatch(s -> s.get("code").getAsString().equals("invalid_lifecycle_config"));
                        assertEquals(ROOT_ERRORS.contains(name), !allInvalid, label + ": capture precondition");
                        if (allInvalid) {
                            LifecycleActions.Invalid read = assertInstanceOf(LifecycleActions.Invalid.class, result, label);
                            assertEquals(status.stream().map(s -> s.get("message").getAsString()).toList(), read.messages(), label);
                            assertEquals(status.get(0).get("fix").getAsString(), read.fix(), label);
                            invalid++;
                        } else {
                            assertInstanceOf(LifecycleActions.Unavailable.class, result, label);
                            unavailable++;
                        }
                        continue;
                    }
                    LifecycleActions.Listed read = assertInstanceOf(LifecycleActions.Listed.class, result, label);
                    JsonObject root = json.getAsJsonObject("root");
                    assertEquals(root.get("path").getAsString(), read.root().path(), label);
                    assertEquals(root.get("source").getAsString(), read.root().source(), label);
                    assertEquals(root.has("store_id") ? root.get("store_id").getAsString() : null, read.root().storeId(), label);
                    assertEquals(expectedHooks(json), read.hooks(), label);
                    if (EMPTY.contains(name)) assertEquals(List.of(), read.hooks(), label + ": no action attached to a hook");
                    if (name.equals("ok")) assertFalse(read.hooks().isEmpty(), label);
                    actions += read.hooks().stream().mapToInt(h -> h.actions().size()).sum();
                    listed++;
                }
            }
            LifecycleActions.Invalid many = (LifecycleActions.Invalid) LifecycleActions.read(run(version, "lifecycle", "many-problems"));
            assertTrue(many.messages().size() > 1, version + " many-problems keeps every message: " + many.messages());
            assertTrue(listed >= 8 && invalid >= 20 && unavailable == ROOT_ERRORS.size() && actions >= 12,
                    version + " listed " + listed + ", invalid " + invalid + ", unavailable " + unavailable + ", actions " + actions);
        }
    }

    /** The hooks as the capture's JSON gives them, walked generically. */
    private static List<LifecycleActions.Hook> expectedHooks(JsonObject json) {
        List<LifecycleActions.Hook> hooks = new ArrayList<>();
        for (JsonElement h : json.getAsJsonArray("hooks")) {
            JsonObject hook = h.getAsJsonObject();
            List<LifecycleActions.Action> actions = new ArrayList<>();
            for (JsonElement a : hook.getAsJsonArray("actions")) {
                JsonObject action = a.getAsJsonObject();
                actions.add(new LifecycleActions.Action(action.get("id").getAsString(), action.get("mode").getAsString(),
                        action.get("title").getAsString(),
                        action.has("description") ? action.get("description").getAsString() : null,
                        action.get("instructions").getAsString()));
            }
            hooks.add(new LifecycleActions.Hook(hook.get("hook").getAsString(), actions));
        }
        return hooks;
    }

    @Test
    void outputThatCantBeReadIsUnavailable() {
        String ok = CliFixtures.text(NEWEST + "/lifecycle/ok/lifecycle-actions.json");
        // Malformed shapes derived from the captured run, so they track its real fields.
        JsonObject noSource = JsonParser.parseString(ok).getAsJsonObject();
        noSource.getAsJsonObject("root").remove("source");
        JsonObject noInstructions = JsonParser.parseString(ok).getAsJsonObject();
        noInstructions.getAsJsonArray("hooks").get(0).getAsJsonObject().getAsJsonArray("actions").get(0).getAsJsonObject()
                .remove("instructions");
        JsonObject noHooks = JsonParser.parseString(ok).getAsJsonObject();
        noHooks.remove("hooks");
        for (String stdout : List.of(CliFixtures.truncated(ok), "", "not json", "[]", noSource.toString(),
                noInstructions.toString(), noHooks.toString())) {
            assertInstanceOf(LifecycleActions.Unavailable.class, LifecycleActions.read(new CliRunner.CliResult(0, stdout, "")),
                    stdout.length() > 60 ? stdout.substring(0, 60) : stdout);
        }
    }
}

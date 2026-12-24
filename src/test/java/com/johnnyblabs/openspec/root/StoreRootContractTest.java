package com.johnnyblabs.openspec.root;

import com.johnnyblabs.openspec.util.KnownGaps;
import com.johnnyblabs.openspec.CliFixtureSuite;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.coordination.CoordinationPaths;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Replays every captured {@code openspec context --json} run (scripts/capture-store-root.py) against
 * {@link RootResolver}: the world is rebuilt in a temp directory with the registry and global config the CLI wrote
 * for that scenario's phase, and the resolver must report the same root path, source, store id and problem code,
 * judged by the captured release's rules.
 */
@CliFixtureSuite
class StoreRootContractTest {

    private static final String WORLD = "store-root/world.json";
    /** CLI errors that mean "not set up" to the plugin, which offers init instead of showing a problem. */
    private static final List<String> NOT_SET_UP = List.of("no_openspec_root", "no_root_with_registered_stores");

    static List<String> versions() {
        return FixtureVersions.versionsWith(WORLD);
    }

    static Stream<Object[]> scenarios() throws IOException {
        List<Object[]> out = new ArrayList<>();
        for (String version : versions()) {
            JsonArray scenarios = json(FixtureVersions.CLI.resolve(version).resolve("store-root/scenarios.json"))
                    .getAsJsonArray();
            for (JsonElement s : scenarios) {
                out.add(new Object[]{version, s.getAsJsonObject().get("name").getAsString(), s.getAsJsonObject()});
            }
        }
        return out.stream();
    }

    @Test
    void everyReleaseTheResolverGatesOnIsCaptured() {
        List<String> captured = versions();
        for (String required : List.of("1.5.0", "1.6.0", "1.7.0", "1.13.0", "1.13.1", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1")) {
            assertTrue(captured.contains(required), "missing store-root capture for " + required + ": " + captured);
        }
    }

    /** The store-marker layouts, captured on every release: their answers change at 1.13.1. */
    static final List<String> MARKER_SCENARIOS = List.of("store-marker-in-changes", "store-marker-in-changes-from-subdir",
            "store-marker-in-specs", "store-marker-beside-pointer", "store-marker-below-a-planning-tree",
            "store-marker-with-plain-specs", "store-marker-with-config", "store-marker-beside-unknown-pointer",
            "store-marker-beside-malformed-pointer", "global-default-beside-store-marker");

    @Test
    void everyReleaseHasTheStoreMarkerLayoutsAndTheyChangeAt1131() throws IOException {
        for (String version : versions()) {
            List<String> names = new ArrayList<>();
            for (JsonElement s : json(FixtureVersions.CLI.resolve(version).resolve("store-root/scenarios.json")).getAsJsonArray()) {
                names.add(s.getAsJsonObject().get("name").getAsString());
            }
            assertTrue(names.containsAll(MARKER_SCENARIOS), version + " lacks store-marker layouts: " + names);
        }
        // Without this, two identical captures would pass: the layouts must resolve differently on each side.
        for (String name : List.of("store-marker-beside-pointer", "store-marker-below-a-planning-tree",
                "store-marker-in-changes", "global-default-beside-store-marker")) {
            assertNotEquals(root("1.13.0", name), root("1.13.1", name), name + " resolves the same on 1.13.0 and 1.13.1");
        }
        assertEquals(root("1.13.0", "store-marker-with-plain-specs"), root("1.13.1", "store-marker-with-plain-specs"),
                "a plain specs/ beside the marker qualifies on both sides");
    }

    /** A pointer beside a {@code lifecycle:} block, captured on every release: the alias case changes at 2.3.0. */
    @Test
    void aPointerBesideALifecycleBlockResolvesFrom230() throws IOException {
        for (String version : versions()) {
            boolean apart = com.johnnyblabs.openspec.util.CliVersion.atLeast(version, "2.3.0");
            assertEquals(apart ? "<W>/stores/demo declared" : "none", root(version, "pointer-beside-lifecycle-alias"), version);
            assertEquals("none", root(version, "pointer-beside-lifecycle-syntax-error"), version);
        }
        assertTrue(versions().contains("2.2.0") && versions().contains("2.3.0"), "both sides of 2.3.0 are captured");
    }

    /** The store map layouts, captured on every release: malformed before 2.4.0, read as 2.4 reads them from it. */
    static final List<String> MAP_SCENARIOS = List.of("map-id-only", "map-id-only-from-subdir", "map-shared",
            "map-dedicated-unbound", "map-dedicated-unbound-unregistered-store", "map-unknown-key",
            "map-unknown-checkout", "map-null-checkout", "map-without-id", "map-numeric-id", "map-empty",
            "map-invalid-store-id", "map-dedicated-invalid-store-id", "map-unknown-store",
            "map-dedicated-beside-planning", "map-dedicated-local-is-a-file");

    /** The dedicated-checkout layouts and {@code --store} runs, captured from 2.4.0 only. */
    static final List<String> DEDICATED_SCENARIOS = List.of("dedicated-bound", "dedicated-bound-from-subdir",
            "dedicated-bound-inside-project", "dedicated-unbound-after-refused-bind", "dedicated-nested-git-checkout",
            "dedicated-nested-git-checkout-from-subdir", "dedicated-unbound-above-nested-git-checkout",
            "binding-unparseable", "binding-missing-fields", "binding-is-a-directory", "binding-for-another-store",
            "binding-project-moved", "binding-in-original-project", "binding-checkout-missing",
            "binding-checkout-of-another-store", "binding-checkout-unhealthy", "binding-checkout-not-a-store",
            "dedicated-unbound-after-unbind", "store-flag-inside-a-checkout", "store-flag-inside-the-registered-checkout",
            "store-flag-inside-another-stores-checkout", "store-flag-in-a-dedicated-project",
            "store-flag-in-an-unbound-dedicated-project", "store-flag-in-a-broken-dedicated-project",
            "store-flag-in-a-string-pointer-project", "store-flag-in-a-shared-map-project",
            "store-flag-past-a-malformed-pointer", "store-flag-past-an-invalid-map",
            "store-flag-other-store-in-a-dedicated-project", "unbound-hint-with-registry-remote",
            "unbound-hint-with-metadata-remote", "binding-checkout-metadata-unreadable", "binding-checkout-is-a-file",
            "binding-empty", "binding-non-string-store", "binding-non-string-path", "binding-empty-project",
            "binding-relative-path", "dedicated-bound-through-a-link", "binding-folder-unreadable", "unbound-hint-with-unreadable-registry",
            "bound-with-unreadable-registry");

    /** Stores whose {@code openspec/} lacks or misshapes a planning folder: the health rule changes at 1.6.0. */
    static final List<String> HEALTH_SCENARIOS = List.of("store-health-config-only", "store-health-no-archive",
            "store-health-archive-is-a-file", "store-health-no-changes", "store-health-changes-is-a-file",
            "store-health-three-reasons");

    /** Before 1.6.0 a store with only a config is refused; from 1.6.0 it resolves: both sides are captured. */
    @Test
    void theStoreHealthRuleChangesAt160() throws IOException {
        for (String name : List.of("store-health-config-only", "store-health-no-archive", "store-health-no-changes")) {
            assertNotEquals(exit("1.5.0", name), exit("1.6.0", name), name);
        }
    }

    private static int exit(String version, String name) throws IOException {
        for (var e : JsonParser.parseString(Files.readString(FixtureVersions.CLI.resolve(version)
                .resolve("store-root/scenarios.json"))).getAsJsonArray()) {
            JsonObject s = e.getAsJsonObject();
            if (s.get("name").getAsString().equals(name)) return s.get("exit").getAsInt();
        }
        throw new AssertionError(version + " has no " + name);
    }

    /** Every release before 2.4.0 has one name set holding the map layouts; from 2.4.0 it gains exactly the dedicated ones. */
    @Test
    void eachReleaseHasExactlyItsScenarios() throws IOException {
        Set<String> before = null;
        for (String version : versions()) {
            Set<String> names = names(version);
            if (com.johnnyblabs.openspec.util.CliVersion.atLeast(version, "2.4.0")) continue;
            if (before == null) before = names;
            assertEquals(before, names, version + " has another set of scenarios than the releases before 2.4.0");
        }
        assertNotNull(before);
        assertTrue(before.size() >= 60 && before.containsAll(MAP_SCENARIOS) && before.containsAll(HEALTH_SCENARIOS),
                before.toString());
        for (String version : versions()) {
            if (!com.johnnyblabs.openspec.util.CliVersion.atLeast(version, "2.4.0")) continue;
            Set<String> expected = new LinkedHashSet<>(before);
            expected.addAll(DEDICATED_SCENARIOS);
            assertEquals(expected, names(version), version);
        }
    }

    /** The map layouts are malformed before 2.4.0 and read as maps from it, so the two sides must differ. */
    @Test
    void theMapFormChangesAt240() throws IOException {
        assertEquals("none", root("2.3.0", "map-id-only"));
        assertEquals("<W>/stores/demo declared", root("2.4.0", "map-id-only"));
        assertEquals("non_string-words", reasonWords("2.3.0", "map-unknown-key"));
        assertEquals("invalid_map-words", reasonWords("2.4.0", "map-unknown-key"));
    }

    /** The {@code --store} runs are captured, and they are the only scenarios the replay skips. */
    @Test
    void onlyTheStoreFlagRunsAreSkipped() throws IOException {
        for (String version : versions()) {
            for (JsonElement s : json(FixtureVersions.CLI.resolve(version).resolve("store-root/scenarios.json")).getAsJsonArray()) {
                JsonObject o = s.getAsJsonObject();
                assertEquals(o.get("name").getAsString().startsWith("store-flag-"), storeFlag(o), version + " " + o.get("name"));
            }
        }
        assertTrue(names("2.4.0").stream().filter(n -> n.startsWith("store-flag-")).count() >= 11);
    }

    private static String reasonWords(String version, String name) throws IOException {
        for (JsonElement s : json(FixtureVersions.CLI.resolve(version).resolve("store-root/scenarios.json")).getAsJsonArray()) {
            JsonObject o = s.getAsJsonObject();
            if (!o.get("name").getAsString().equals(name)) continue;
            String message = o.getAsJsonObject("context").getAsJsonArray("status").get(0).getAsJsonObject()
                    .get("message").getAsString();
            if (message.endsWith("the store key must be a single store id string.")) return "non_string-words";
            if (message.contains("a store map needs an id")) return "invalid_map-words";
            return message;
        }
        throw new AssertionError(version + " has no scenario " + name);
    }

    static Set<String> names(String version) throws IOException {
        Set<String> names = new LinkedHashSet<>();
        for (JsonElement s : json(FixtureVersions.CLI.resolve(version).resolve("store-root/scenarios.json")).getAsJsonArray()) {
            names.add(s.getAsJsonObject().get("name").getAsString());
        }
        return names;
    }

    /** A run that passed {@code --store}: the plugin resolves from the project directory and never passes it. */
    static boolean storeFlag(JsonObject scenario) {
        JsonElement flag = scenario.get("store_flag");
        return flag != null && !flag.isJsonNull();
    }

    static String root(String version, String name) throws IOException {
        for (JsonElement s : json(FixtureVersions.CLI.resolve(version).resolve("store-root/scenarios.json")).getAsJsonArray()) {
            JsonObject o = s.getAsJsonObject();
            if (!o.get("name").getAsString().equals(name)) continue;
            JsonElement root = o.getAsJsonObject("context").get("root");
            return root == null || root.isJsonNull() ? "none" : root.getAsJsonObject().get("path").getAsString()
                    + " " + root.getAsJsonObject().get("source").getAsString();
        }
        throw new AssertionError(version + " has no scenario " + name);
    }

    @Test
    void eachCaptureIsFromTheReleaseItIsFiledUnder() throws IOException {
        for (String version : versions()) {
            JsonObject world = json(FixtureVersions.CLI.resolve(version).resolve(WORLD)).getAsJsonObject();
            assertEquals(version, world.get("cli_version").getAsString(), "openspec --version of the " + version + " capture");
            assertTrue(world.get("integrity").getAsString().startsWith("sha512-"), version);
        }
    }

    @Test
    void theReleaseBeforeTheDefaultStoreReallyHadOneSet() throws IOException {
        // Without this the 1.5.0 "default store ignored" scenario would pass even if 1.5.0 honored the key.
        JsonObject world = json(FixtureVersions.CLI.resolve("1.5.0").resolve(WORLD)).getAsJsonObject();
        String config = world.getAsJsonObject("phases").getAsJsonObject("default").get("global_config").getAsString();
        assertTrue(config.contains("\"defaultStore\": \"demo\""), config);
    }

    @ParameterizedTest(name = "{0}/{1}")
    @MethodSource("scenarios")
    void resolvesAsTheCliDid(String version, String name, JsonObject scenario, @TempDir Path tmp) throws Throwable {
        org.junit.jupiter.api.Assumptions.assumeFalse(storeFlag(scenario), "the plugin never resolves with --store");
        KnownGaps.check(version, "store-root", name, () -> replay(version, scenario, tmp));
    }

    private static void replay(String version, JsonObject scenario, Path tmp) throws IOException {
        Path w = tmp.toRealPath();
        JsonObject world = json(FixtureVersions.CLI.resolve(version).resolve(WORLD)).getAsJsonObject();
        List<String> missingLinks = build(world, scenario.get("phase").getAsString(), w);
        String cwd = scenario.get("cwd").getAsString();
        org.junit.jupiter.api.Assumptions.assumeTrue(missingLinks.stream().noneMatch(l -> cwd.equals(l) || cwd.startsWith(l + "/")),
                "this file system can't make the directory link the scenario runs in");
        JsonObject xdg = world.getAsJsonObject("xdg");
        Path dataHome = w.resolve(xdg.get("data").getAsString());
        Path configHome = w.resolve(xdg.get("config").getAsString());
        RootResolver.Inputs inputs = new RootResolver.Inputs(
                GlobalConfigPaths.configFile(Map.of("XDG_CONFIG_HOME", configHome.toString())::get, false, null),
                CoordinationPaths.resolve(Map.of("XDG_DATA_HOME", dataHome.toString())::get, false, null),
                version);

        RootResolution actual;
        JsonElement unreadable = scenario.get("local_unreadable");
        if (unreadable != null && unreadable.getAsBoolean()) {
            // The capture ran with openspec/.local unreadable; replay it so, where the file system has permissions.
            Path local = w.resolve(cwd).resolve("openspec/.local");
            org.junit.jupiter.api.Assumptions.assumeTrue(
                    Files.getFileStore(local).supportsFileAttributeView(java.nio.file.attribute.PosixFileAttributeView.class),
                    "no POSIX permissions here");
            Files.setPosixFilePermissions(local, java.util.Set.of());
            try {
                org.junit.jupiter.api.Assumptions.assumeFalse(Files.isReadable(local), "this user reads it anyway");
                actual = RootResolver.resolve(w.resolve(cwd), inputs);
            } finally {
                Files.setPosixFilePermissions(local, java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x"));
            }
        } else {
            actual = RootResolver.resolve(w.resolve(cwd), inputs);
        }

        JsonObject context = scenario.getAsJsonObject("context");
        JsonElement root = context.get("root");
        if (root != null && root.isJsonObject()) {
            JsonObject r = root.getAsJsonObject();
            assertTrue(actual.resolved(), "expected a root, got " + actual);
            assertEquals(Path.of(r.get("path").getAsString().replace("<W>", w.toString())).toRealPath(),
                    actual.root(), "root path");
            assertNotNull(actual.source());
            assertEquals(r.get("source").getAsString(), actual.source().cliName(), "source");
            assertEquals(r.has("store_id") ? r.get("store_id").getAsString() : null, actual.storeId(), "store id");
            assertEquals(r.has("binding") ? norm(r.get("binding").getAsString().replace("<W>", w.toString())) : null,
                    actual.binding() == null ? null : norm(actual.binding().toString()), "binding");
            assertNull(actual.problem(), "no problem expected");
        } else {
            String code = context.getAsJsonArray("status").get(0).getAsJsonObject().get("code").getAsString();
            assertFalse(actual.resolved(), "expected no root (" + code + "), got " + actual.root());
            if (NOT_SET_UP.contains(code)) {
                assertNull(actual.problem(), "the CLI's " + code + " is 'not set up' to the plugin");
            } else {
                JsonObject status = context.getAsJsonArray("status").get(0).getAsJsonObject();
                assertNotNull(actual.problem(), "expected problem " + code);
                assertEquals(code, actual.problem().code(), "problem code");
                // The message and fix are what the tool window shows, so they must read as the CLI's.
                String message = norm(status.get("message").getAsString().replace("<W>", w.toString()));
                String detailAfter = PARSER_DETAIL.get(scenario.get("name").getAsString());
                if (detailAfter == null && PARSER_DETAIL_CODES.contains(code)) detailAfter = PARSER_PREFIX;
                if (detailAfter != null) {
                    // The detail after the prefix comes from upstream's YAML and schema libraries.
                    String prefix = message.substring(0, message.indexOf(detailAfter) + detailAfter.length());
                    String ours = norm(actual.problem().message());
                    assertTrue(ours.startsWith(prefix), ours + "\n(expected it to start with: " + prefix + ")");
                    assertFalse(ours.substring(prefix.length()).isBlank(), "the parser's detail is missing: " + ours);
                    if (!message.contains("\n")) {
                        // A one-line message (the binding's) stays one line, closed as the CLI closes it.
                        assertFalse(ours.contains("\n"), "the parser's detail runs past one line: " + ours);
                        String close = message.substring(message.length() - 2);
                        assertTrue(ours.endsWith(close), ours + "\n(expected it to end with: " + close + ")");
                    }
                } else {
                    assertEquals(message, norm(actual.problem().message()), "problem message");
                }
                JsonElement fix = status.get("fix");
                assertEquals(fix == null || fix.isJsonNull() ? null : norm(fix.getAsString().replace("<W>", w.toString())),
                        actual.problem().fix() == null ? null : norm(actual.problem().fix()), "problem fix");
                JsonElement recovery = status.get("recovery");
                assertEquals(recovery == null || recovery.isJsonNull() ? null : recovery.getAsString(),
                        actual.problem().recovery(), "problem recovery");
            }
        }
        String stderr = scenario.get("stderr").getAsString();
        // Beside a planning tree the pointer is read but not followed: an accepted value is ignored, a refused one
        // dropped, each with its own warning, which the resolver carries word for word.
        // Where the run stops (no root), a refused value is the problem above, not a warning, though the CLI's stderr
        // may still carry readProjectConfig's line.
        if (actual.root() == null) {
            assertNull(actual.warning(), "no pointer warning without a root");
            return;
        }
        String expectedWarning = stderr.lines()
                .filter(l -> l.contains("the declaration is ignored") || l.contains("ignoring invalid store: field"))
                .findFirst().map(l -> norm(l.replace("<W>", w.toString()))).orElse(null);
        assertEquals(expectedWarning, actual.warning() == null ? null : norm(actual.warning()), "pointer-ignored warning");
    }

    /** Codes whose message ends in a parser's own words; compared up to {@link #PARSER_PREFIX}. */
    private static final List<String> PARSER_DETAIL_CODES = List.of("invalid_store_metadata");
    private static final String PARSER_PREFIX = "Invalid store metadata state: ";
    /** Scenarios whose message ends in a parser's own words, compared up to the text given. */
    private static final Map<String, String> PARSER_DETAIL = Map.of(
            "binding-unparseable", "cannot be read (",
            "binding-checkout-metadata-unreadable", PARSER_PREFIX);

    /** Separators as the fixtures write them, so a Windows path compares equal. */
    private static String norm(String s) {
        return s.replace('\\', '/');
    }

    /**
     * Recreates the captured world under {@code w}, with the registry and global config of {@code phase}. Returns the
     * directory links of the world that can't be made here (Windows without the privilege).
     */
    static List<String> build(JsonObject world, String phase, Path w) throws IOException {
        for (JsonElement d : world.getAsJsonArray("dirs")) {
            Files.createDirectories(w.resolve(d.getAsString()));
        }
        for (Map.Entry<String, JsonElement> f : world.getAsJsonObject("files").entrySet()) {
            write(w.resolve(f.getKey()), f.getValue().getAsString(), w);
        }
        JsonObject xdg = world.getAsJsonObject("xdg");
        JsonObject p = world.getAsJsonObject("phases").getAsJsonObject(phase);
        Path registry = w.resolve(xdg.get("data").getAsString()).resolve("openspec/stores/registry.yaml");
        Path config = w.resolve(xdg.get("config").getAsString()).resolve("openspec/config.json");
        if (p.get("registry").isJsonPrimitive()) write(registry, p.get("registry").getAsString(), w);
        if (p.get("global_config").isJsonPrimitive()) write(config, p.get("global_config").getAsString(), w);
        List<String> missing = new ArrayList<>();
        if (world.has("links")) {
            for (Map.Entry<String, JsonElement> link : world.getAsJsonObject("links").entrySet()) {
                try {
                    Files.createSymbolicLink(w.resolve(link.getKey()), Path.of(link.getValue().getAsString()));
                } catch (IOException | UnsupportedOperationException e) {
                    missing.add(link.getKey());
                }
            }
        }
        return missing;
    }

    private static void write(Path file, String content, Path w) throws IOException {
        Files.createDirectories(file.getParent());
        // Forward slashes keep a Windows path a plain YAML scalar.
        Files.writeString(file, content.replace("<W>", w.toString().replace('\\', '/')));
    }

    private static JsonElement json(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file));
    }
}

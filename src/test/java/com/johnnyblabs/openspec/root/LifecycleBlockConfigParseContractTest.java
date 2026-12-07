package com.johnnyblabs.openspec.root;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.model.OpenSpecConfig;
import com.johnnyblabs.openspec.services.ConfigService;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * How the plugin's config readers ({@link ConfigService#load(ConfigService.Source, String)} and the store-pointer
 * read) take every config the lifecycle captures hold ({@code fixtures/cli/<v>/lifecycle/}), against the release's own
 * parse verdict: {@code validate --specs} fails with {@code unparseable_config} exactly when the CLI can't parse the
 * file. 2.3.0 parses it without the root mapping's {@code lifecycle} pairs ({@code project-config.js}
 * {@code parseConfigYaml}); 2.2.0 parses the whole file. Each reader follows the release it's given.
 *
 * <p>Where the plugin's YAML loader and the CLI's parser still differ, the difference is listed in {@link #DIFFERENT},
 * and the replay must find exactly those: each is recorded under Known gaps in docs/cli-parity.md.
 */
@CliFixtureSuite
class LifecycleBlockConfigParseContractTest {

    private static final List<String> RELEASES = List.of("2.2.0", "2.3.0");
    private static final int MIN_CASES = 53;

    /**
     * The cases where the plugin's verdict differs from the release's, by release and case: {@code stricter} where
     * the plugin refuses a file the CLI parses, {@code laxer} the reverse.
     */
    private static final Map<String, String> DIFFERENT = new TreeMap<>(Map.ofEntries(
            // YAML 1.1 against the CLI's YAML 1.2 parser, on every release: a tag it can't resolve is a warning there.
            Map.entry("2.2.0/local-tag-outside", "stricter"),
            Map.entry("2.3.0/local-tag-outside", "stricter"),
            Map.entry("2.2.0/int-tag-outside", "stricter"),
            Map.entry("2.3.0/int-tag-outside", "stricter"),
            Map.entry("2.2.0/merge-scalar-outside", "stricter"),
            Map.entry("2.3.0/merge-scalar-outside", "stricter"),
            Map.entry("2.2.0/unknown-tag-in-block", "stricter"),
            // Duplicate keys: the plugin's loader accepts them on every release.
            Map.entry("2.2.0/duplicate-key-outside-block", "laxer"),
            Map.entry("2.3.0/duplicate-key-outside-block", "laxer"),
            Map.entry("2.2.0/duplicate-key-in-block", "laxer"),
            Map.entry("2.2.0/duplicate-action-id", "laxer"),
            Map.entry("2.2.0/duplicate-lifecycle-key", "laxer"),
            // The CLI's parser refuses many aliases in one document; SnakeYAML's limit is higher.
            Map.entry("2.2.0/alias-bomb-in-block", "laxer"),
            Map.entry("2.2.0/alias-bomb-outside", "laxer"),
            Map.entry("2.3.0/alias-bomb-outside", "laxer")));

    /** Configs whose only problem is a {@code !!int} on a non-number: SnakeYAML throws without a mark there. */
    private static final Set<String> UNMARKED = Set.of("2.2.0/int-tag-outside", "2.3.0/int-tag-outside",
            "2.2.0/unknown-tag-in-block");

    private static Path dir(String release) {
        return FixtureVersions.CLI.resolve(release).resolve("lifecycle");
    }

    private static Set<String> cases(String release) throws IOException {
        try (Stream<Path> dirs = Files.list(dir(release))) {
            return new TreeSet<>(dirs.filter(Files::isDirectory).map(d -> d.getFileName().toString()).toList());
        }
    }

    /** The release's own verdict: whether {@code validate --specs} parsed the config. */
    private static boolean cliParses(String release, String name) throws IOException {
        Path base = dir(release).resolve(name);
        String exit = Files.readString(base.resolve("validate-specs.exit")).strip();
        JsonObject json = JsonParser.parseString(Files.readString(base.resolve("validate-specs.json"))).getAsJsonObject();
        boolean configError = json.has("status") && json.getAsJsonArray("status").asList().stream()
                .anyMatch(s -> "unparseable_config".equals(s.getAsJsonObject().get("code").getAsString()));
        assertEquals(configError ? "1" : "0", exit, release + "/" + name + ": exit 1 only for the config error");
        return !configError;
    }

    private static Path config(String release, String name) {
        return dir(release).resolve(name).resolve("config.yaml");
    }

    private static ConfigService.LoadResult load(String release, String name) {
        Path file = config(release, name);
        return ConfigService.load(() -> Files.newInputStream(file), release);
    }

    /** The plugin's verdict, from the store-pointer read, which refuses on any exception the parse throws. */
    private static boolean pluginParses(String release, String name) {
        return !"unparseable".equals(RootResolver.readPointer(config(release, name), release).malformed());
    }

    @Test
    void bothReleasesCapturedTheSameCases() throws IOException {
        Set<String> older = cases("2.2.0");
        assertEquals(older, cases("2.3.0"));
        assertTrue(older.size() >= MIN_CASES, "a lost case can't shrink the replay: " + older.size());
        for (String release : RELEASES) {
            for (String name : older) {
                assertEquals(Files.readString(config("2.2.0", name)), Files.readString(config(release, name)), name);
            }
        }
    }

    @Test
    void eachReaderFollowsTheReleaseItIsGiven() throws IOException {
        Map<String, String> found = new TreeMap<>();
        for (String release : RELEASES) {
            for (String name : cases(release)) {
                boolean cli = cliParses(release, name);
                boolean plugin = pluginParses(release, name);
                if (cli != plugin) found.put(release + "/" + name, plugin ? "laxer" : "stricter");
                ConfigService.LoadResult loaded = load(release, name);
                boolean unparseable = loaded.problem() != null
                        && loaded.problem().kind() == ConfigService.ProblemKind.UNPARSEABLE;
                if (!UNMARKED.contains(release + "/" + name)) {
                    assertEquals(!plugin, unparseable, release + "/" + name + ": the config reader agrees with the pointer read");
                }
            }
        }
        assertEquals(DIFFERENT, found, "the plugin's verdict matches each release's except where recorded");
    }

    /** {@code !!int abc} throws a construction error SnakeYAML doesn't mark; the config reader falls back to defaults. */
    @Test
    void anUnconstructableValueFallsBackToDefaultsWithNoProblem() {
        String defaults = new OpenSpecConfig().getContext();
        for (String key : UNMARKED) {
            String[] parts = key.split("/");
            ConfigService.LoadResult loaded = load(parts[0], parts[1]);
            assertNull(loaded.problem(), key);
            assertEquals(defaults, loaded.config().getContext(), key + ": defaults, the recorded difference");
            assertTrue(DIFFERENT.containsKey(key), key + " is a recorded difference");
        }
    }

    /** What 2.3.0 read from each config it parsed: {@code instructions create} reports its {@code context}. */
    @Test
    void theValuesReadOn230AreTheCliOwn() throws IOException {
        int checked = 0;
        for (String name : cases("2.3.0")) {
            if (!cliParses("2.3.0", name) || DIFFERENT.containsKey("2.3.0/" + name)) continue;
            JsonObject create = JsonParser.parseString(
                    Files.readString(dir("2.3.0").resolve(name).resolve("instructions-create.json"))).getAsJsonObject();
            String context = create.has("context") ? create.get("context").getAsString() : null;
            assertEquals(context, load("2.3.0", name).config().getContext(), name);
            checked++;
        }
        assertTrue(checked >= 30, "most cases parse on 2.3.0: " + checked);
    }

    /** The cases that decide the rule: the releases disagree, and the plugin follows each. */
    @Test
    void theReleasesDisagreeWhereTheRuleChanged() throws IOException {
        for (String name : List.of("unresolved-alias", "lifecycle-first", "alias-block-first", "flow-root",
                "complex-key-before-block", "value-named-lifecycle")) {
            assertFalse(cliParses("2.2.0", name), name);
            assertTrue(cliParses("2.3.0", name), name);
            assertFalse(pluginParses("2.2.0", name), name);
            assertTrue(pluginParses("2.3.0", name), name);
        }
        for (String name : List.of("anchor-in-block-alias-outside", "merge-key-from-block", "anchored-key-used-outside")) {
            assertTrue(cliParses("2.2.0", name), name + ": 2.3.0 is the stricter release here");
            assertFalse(cliParses("2.3.0", name), name);
            assertTrue(pluginParses("2.2.0", name), name);
            assertFalse(pluginParses("2.3.0", name), name);
        }
    }

    /** A missing release reads as the newest, so the replay's 2.3.0 verdicts are what a version-less read gives. */
    @Test
    void noReleaseReadsAsTheNewest() throws IOException {
        for (String name : cases("2.3.0")) {
            Path file = config("2.3.0", name);
            assertEquals(pluginParses("2.3.0", name),
                    !"unparseable".equals(RootResolver.readPointer(file, null).malformed()), name);
        }
    }
}

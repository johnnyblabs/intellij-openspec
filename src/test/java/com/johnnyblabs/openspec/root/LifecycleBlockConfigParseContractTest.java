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
 * <p>The plugin reads YAML with the CLI's rules ({@link com.johnnyblabs.openspec.util.CliYaml}), so no case differs:
 * {@link #DIFFERENT} is empty, and the replay must find no difference.
 */
@CliFixtureSuite
class LifecycleBlockConfigParseContractTest {

    /** Every captured release from the one the replayed behaviour arrived in. */
    static final java.util.List<String> LIFECYCLE = com.johnnyblabs.openspec.util.FixtureVersions.atLeast(com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("lifecycle", java.util.List.of("2.3.0", "2.4.0", "2.4.1")), "2.3.0");

    private static final List<String> RELEASES = FixtureVersions.versionsWith("lifecycle", List.of("2.2.0", "2.3.0", "2.4.0", "2.4.1"));
    private static final int MIN_CASES = 53;

    /**
     * The cases where the plugin's verdict differs from the release's, by release and case: {@code stricter} where
     * the plugin refuses a file the CLI parses, {@code laxer} the reverse.
     */
    private static final Map<String, String> DIFFERENT = new TreeMap<>();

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
        for (String release : RELEASES) assertEquals(older, cases(release), release);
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
                assertEquals(!plugin, unparseable, release + "/" + name + ": the config reader agrees with the pointer read");
            }
        }
        assertEquals(DIFFERENT, found, "the plugin's verdict matches each release's except where recorded");
    }

    /** What 2.3.0 read from each config it parsed: {@code instructions create} reports its {@code context}. */
    @Test
    void theValuesReadOn230AreTheCliOwn() throws IOException {
        for (String v : LIFECYCLE) {
            int checked = 0;
            for (String name : cases(v)) {
                if (!cliParses(v, name) || DIFFERENT.containsKey(v + "/" + name)) continue;
                JsonObject create = JsonParser.parseString(
                        Files.readString(dir(v).resolve(name).resolve("instructions-create.json"))).getAsJsonObject();
                String context = create.has("context") ? create.get("context").getAsString() : null;
                assertEquals(context, load(v, name).config().getContext(), name);
                checked++;
            }
            assertTrue(checked >= 30, "most cases parse on " + v + ": " + checked);
        }
    }

    /** The cases that decide the rule: the releases disagree, and the plugin follows each. */
    @Test
    void theReleasesDisagreeWhereTheRuleChanged() throws IOException {
        for (String v : LIFECYCLE) {
            for (String name : List.of("unresolved-alias", "lifecycle-first", "alias-block-first", "flow-root",
                    "complex-key-before-block", "value-named-lifecycle")) {
                assertFalse(cliParses("2.2.0", name), name);
                assertTrue(cliParses(v, name), name);
                assertFalse(pluginParses("2.2.0", name), name);
                assertTrue(pluginParses(v, name), name);
            }
            for (String name : List.of("anchor-in-block-alias-outside", "merge-key-from-block", "anchored-key-used-outside")) {
                assertTrue(cliParses("2.2.0", name), name + ": 2.3.0 is the stricter release here");
                assertFalse(cliParses(v, name), name);
                assertTrue(pluginParses("2.2.0", name), name);
                assertFalse(pluginParses(v, name), name);
            }
        }
    }

    /** A missing release reads as the newest, so the replay's 2.3.0 verdicts are what a version-less read gives. */
    @Test
    void noReleaseReadsAsTheNewest() throws IOException {
        for (String v : LIFECYCLE) {
            for (String name : cases(v)) {
                Path file = config(v, name);
                assertEquals(pluginParses(v, name),
                        !"unparseable".equals(RootResolver.readPointer(file, null).malformed()), name);
            }
        }
    }
}

package com.johnnyblabs.openspec.root;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.model.ChangeMetadataParser;
import com.johnnyblabs.openspec.services.ConfigService;
import com.johnnyblabs.openspec.util.FixtureVersions;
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
 * Contract test: the plugin reads each captured config and change metadata as that release's CLI read it
 * ({@code fixtures/cli/<v>/config-yaml/}, from {@code scripts/capture-config-yaml.py}): where YAML 1.1 and the CLI's
 * YAML 1.2 parser differ (boolean words, duplicate keys, merge keys, tags, the alias limit). The CLI's verdicts:
 * <ul>
 *   <li>a config it can't parse is ignored with a warning ("could not parse", "Failed to parse" before 2.3);</li>
 *   <li>otherwise {@code instructions proposal --json} reports the {@code context} it read;</li>
 *   <li>{@code store: on} points at a store named "on" (from 1.5, when the store pointer arrived);</li>
 *   <li>a change's metadata with a duplicate key is invalid YAML (from 1.4.1).</li>
 * </ul>
 */
@CliFixtureSuite
class ConfigYamlReleaseContractTest {

    static final List<String> RELEASES = FixtureVersions.versionsWith("config-yaml",
            List.of("1.3.0", "1.4.1", "1.5.0", "1.15.0", "1.16.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1"));

    static final Set<String> CASES = new TreeSet<>(List.of("plain", "bool-words-context", "bool-words-rules",
            "bool-words-store", "duplicate-key", "merge-map", "local-tag", "int-tag", "alias-bomb", "yaml-1-1-directive",
            "number-forms", "alias-flat-99", "alias-flat-100", "alias-flat-101", "alias-two-anchors-99-each",
            "alias-collection-60", "alias-nested-8", "alias-nested-9", "meta-plain", "meta-skip-specs-yes",
            "meta-duplicate-key", "rules-list", "rules-scalar", "rules-mixed-list", "rules-empty-strings",
            "rules-empty-list", "rules-not-map", "rules-number-key", "rules-odd-keys"));

    /**
     * The recorded differences, each in docs/cli-parity.md: a {@code %YAML 1.1} directive switches the CLI's parser to
     * YAML 1.1 (so {@code context: on} is a boolean and dropped), which the plugin's YAML 1.2 reader doesn't; and 1.3.0
     * still read metadata with a duplicate key.
     */
    static final Set<String> DIFFERENT = Set.of("yaml-1-1-directive", "1.3.0/meta-duplicate-key");

    private static Path dir(String v) {
        return FixtureVersions.CLI.resolve(v).resolve("config-yaml");
    }

    private static String read(Path p) throws IOException {
        return Files.readString(p);
    }

    private static String stderr(Path c) throws IOException {
        Path err = c.resolve("instructions-proposal.stderr");
        return Files.exists(err) ? read(err) : "";
    }

    @Test
    void everyReleaseCapturedEveryCase() throws IOException {
        for (String v : RELEASES) {
            assertEquals(v, read(dir(v).resolve("version.txt")).strip(), v);
            try (Stream<Path> dirs = Files.list(dir(v))) {
                assertEquals(CASES, new TreeSet<>(dirs.filter(Files::isDirectory).map(d -> d.getFileName().toString()).toList()), v);
            }
        }
    }

    @Test
    void theConfigIsReadAsEachReleaseReadIt() throws IOException {
        List<String> wrong = new ArrayList<>();
        int compared = 0;
        for (String v : RELEASES) {
            for (String name : CASES) {
                if (name.startsWith("meta-") || name.equals("bool-words-store") || DIFFERENT.contains(name)) continue;
                Path c = dir(v).resolve(name);
                Path config = c.resolve("config.yaml");
                ConfigService.LoadResult loaded = ConfigService.load(() -> Files.newInputStream(config), v);
                boolean cliRefused = stderr(c).contains("could not parse") || stderr(c).contains("Failed to parse");
                boolean pluginRefused = loaded.problem() != null && loaded.problem().kind() == ConfigService.ProblemKind.UNPARSEABLE;
                if (cliRefused != pluginRefused) wrong.add(v + "/" + name + ": the CLI refused " + cliRefused + ", the plugin " + pluginRefused);
                if (!cliRefused) {
                    JsonObject json = JsonParser.parseString(read(c.resolve("instructions-proposal.json"))).getAsJsonObject();
                    String context = json.has("context") && !json.get("context").isJsonNull() ? json.get("context").getAsString() : null;
                    String plugin = loaded.config().getContext();
                    if (!java.util.Objects.equals(context == null ? null : context.strip(), plugin == null || plugin.isEmpty() ? null : plugin.strip())) {
                        wrong.add(v + "/" + name + ": the CLI read context " + context + ", the plugin " + plugin);
                    }
                    // The CLI's rules for the artifact it was asked about (null when it keeps none).
                    List<String> cliRules = json.has("rules") && json.get("rules").isJsonArray()
                            ? json.getAsJsonArray("rules").asList().stream().map(com.google.gson.JsonElement::getAsString).toList() : null;
                    List<String> pluginRules = loaded.config().getRules().get("proposal");
                    if (!java.util.Objects.equals(cliRules, pluginRules)) {
                        wrong.add(v + "/" + name + ": the CLI read proposal rules " + cliRules + ", the plugin " + pluginRules);
                    }
                    // Every other key the CLI kept rules for, in its order: it warns about each one that names no
                    // artifact. A key that is a list or mapping, which the CLI turns into text, the plugin leaves out.
                    List<String> cliKeys = new ArrayList<>();
                    java.util.regex.Matcher unknown = java.util.regex.Pattern.compile("Unknown artifact ID in rules: \"([^\"]*)\"").matcher(stderr(c));
                    while (unknown.find()) if (!unknown.group(1).matches("[\\[{].*")) cliKeys.add(unknown.group(1));
                    List<String> pluginKeys = loaded.config().getRules().keySet().stream()
                            .filter(k -> !Set.of("proposal", "design", "specs", "tasks").contains(k)).toList();
                    if (!cliKeys.equals(pluginKeys)) wrong.add(v + "/" + name + ": the CLI kept rules for " + cliKeys + ", the plugin " + pluginKeys);
                }
                compared++;
            }
        }
        assertTrue(compared >= 8 * 16, "configs compared: " + compared);
        assertEquals(List.of(), wrong, String.join("\n", wrong));
    }

    @Test
    void aStorePointerNamedLikeABooleanIsAPointer() throws IOException {
        for (String v : RELEASES) {
            Path c = dir(v).resolve("bool-words-store");
            String out = read(c.resolve("instructions-proposal.json")) + stderr(c);
            boolean hasPointer = com.johnnyblabs.openspec.util.CliVersion.atLeast(v, "1.5.0");
            assertEquals(hasPointer, out.contains("store 'on'"), v + ": capture precondition");
            if (!hasPointer) continue;
            RootResolver.Pointer pointer = RootResolver.readPointer(c.resolve("config.yaml"), v);
            assertEquals("on", pointer.value(), v);
            assertNull(pointer.malformed(), v);
        }
    }

    @Test
    void changeMetadataIsReadAsEachReleaseReadIt() throws IOException {
        for (String v : RELEASES) {
            for (String name : List.of("meta-plain", "meta-skip-specs-yes", "meta-duplicate-key")) {
                Path c = dir(v).resolve(name);
                String status = read(c.resolve("status.json")) + (Files.exists(c.resolve("status.stderr")) ? read(c.resolve("status.stderr")) : "");
                boolean cliInvalidYaml = status.contains("Invalid YAML in metadata");
                boolean pluginMalformed = ChangeMetadataParser.parse(read(c.resolve("openspec.yaml"))).isMalformed();
                if (DIFFERENT.contains(v + "/" + name)) {
                    assertNotEquals(cliInvalidYaml, pluginMalformed, v + "/" + name + ": the recorded difference still holds");
                    continue;
                }
                assertEquals(cliInvalidYaml, pluginMalformed, v + "/" + name);
            }
        }
    }

    /** The one recorded config difference: under {@code %YAML 1.1} the CLI drops {@code context: on}; the plugin reads "on". */
    @Test
    void theYaml11DirectiveIsTheRecordedDifference() throws IOException {
        for (String v : RELEASES) {
            Path c = dir(v).resolve("yaml-1-1-directive");
            assertFalse(read(c.resolve("instructions-proposal.json")).contains("\"context\": \"on\""), v + ": capture precondition");
            Path config = c.resolve("config.yaml");
            assertEquals("on", ConfigService.load(() -> Files.newInputStream(config), v).config().getContext(), v);
        }
    }
}

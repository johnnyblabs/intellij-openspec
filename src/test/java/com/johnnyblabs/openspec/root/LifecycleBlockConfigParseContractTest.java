package com.johnnyblabs.openspec.root;

import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.services.ConfigService;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * How the plugin's config readers ({@link ConfigService#load} and the store-pointer read) take the config files 2.3.0
 * parses without their {@code lifecycle:} block ({@code fixtures/cli/2.3.0/lifecycle/}). 2.3.0 accepts all four (three
 * duplicate-key cases and an unresolved alias); the plugin's YAML loader accepts duplicate keys but refuses the alias, the one case still to follow, recorded
 * under Known gaps in docs/cli-parity.md. When the plugin follows 2.3.0, flip the alias assertions.
 */
@CliFixtureSuite
class LifecycleBlockConfigParseContractTest {

    private static final Path DIR = FixtureVersions.CLI.resolve("2.3.0").resolve("lifecycle");

    @TempDir
    Path tmp;

    private static ConfigService.LoadResult load(String name) {
        Path config = DIR.resolve(name).resolve("config.yaml");
        return ConfigService.load(() -> Files.newInputStream(config));
    }

    /** The capture's own verdict: 2.3.0's `validate --specs` passes, so the rest of the config parsed. */
    private static void assertTwoThreeAccepts(String name) throws IOException {
        assertEquals("0", Files.readString(DIR.resolve(name).resolve("validate-specs.exit")).strip(),
                "capture precondition: 2.3.0 accepts " + name);
    }

    @Test
    void duplicateKeysInOrOfTheBlockAreReadAsTwoThreeReadsThem() throws IOException {
        for (String name : List.of("duplicate-key-in-block", "duplicate-action-id", "duplicate-lifecycle-key")) {
            assertTwoThreeAccepts(name);
            ConfigService.LoadResult result = load(name);
            assertNull(result.problem(), name);
            assertEquals("spec-driven", result.config().getSchema(), name);
            assertEquals("Demo project context.\n", result.config().getContext(), name);
            assertNull(RootResolver.readPointer(DIR.resolve(name).resolve("config.yaml")).malformed(), name);
        }
    }

    @Test
    void anUnresolvedAliasInTheBlockIsStillRefusedTheKnownGap() throws IOException {
        assertTwoThreeAccepts("unresolved-alias");
        ConfigService.LoadResult result = load("unresolved-alias");
        assertNotNull(result.problem(), "the gap: 2.3.0 accepts this config, the plugin's reader doesn't yet");
        assertEquals(ConfigService.ProblemKind.UNPARSEABLE, result.problem().kind());
        Path config = tmp.resolve("config.yaml");
        Files.writeString(config, "store: demo\n" + Files.readString(DIR.resolve("unresolved-alias").resolve("config.yaml")));
        assertEquals("unparseable", RootResolver.readPointer(config).malformed(),
                "the gap: a store pointer beside the block reads as unparseable");
    }
}

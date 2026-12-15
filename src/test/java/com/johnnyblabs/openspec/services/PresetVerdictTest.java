package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.model.SpecSyncResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The plugin's judgment of a change's preset from the root's files ({@link SpecSyncService#presetVerdict}), branch by
 * branch, and what the sync does with a whole-change refusal. These inputs are the plugin's own reading of the user's
 * files, not CLI output; the CLI's side is held by {@code RetirementContractTest} and
 * {@code ChangeMetadataPresetContractTest} over the captures.
 */
class PresetVerdictTest {

    @TempDir
    Path root;

    private RetirementMarkers.PresetVerdict verdict(String config, String name) throws Exception {
        Files.createDirectories(root.resolve("openspec"));
        if (config != null) Files.writeString(root.resolve("openspec/config.yaml"), config);
        return SpecSyncService.presetVerdict(name, root.resolve("openspec"));
    }

    private void preset(String collection, String name, String text) throws Exception {
        Path f = root.resolve(collection).resolve("presets").resolve(name + ".yaml");
        Files.createDirectories(f.getParent());
        Files.writeString(f, text);
    }

    private static final String LINK = "presets:\n  - path: ../collection\n    use: [team]\n";

    @Test
    void aLinkedPresetWithAValidFileLoads() throws Exception {
        preset("collection", "team", "schema: spec-driven\n");
        assertEquals(RetirementMarkers.PresetKind.LOADS, verdict(LINK, "team").kind());
    }

    @Test
    void anAbsolutePathLinkLoadsToo() throws Exception {
        preset("elsewhere", "team", "schema: spec-driven\n");
        String link = "presets:\n  - path: " + root.resolve("elsewhere") + "\n    use: [team]\n";
        assertEquals(RetirementMarkers.PresetKind.LOADS, verdict(link, "team").kind());
    }

    @Test
    void noConfigOrNoPresetsLinksNothing() throws Exception {
        assertEquals(new RetirementMarkers.PresetVerdict(RetirementMarkers.PresetKind.NOT_LINKED, List.of()), verdict(null, "team"));
        assertEquals(RetirementMarkers.PresetKind.NOT_LINKED, verdict("schema: spec-driven\n", "team").kind());
        assertEquals(RetirementMarkers.PresetKind.NOT_LINKED, verdict("schema: [x\n", "team").kind(),
                "unparseable, no presets key: links nothing");
    }

    @Test
    void anotherNameIsNotLinkedWithTheLinkedNames() throws Exception {
        preset("collection", "team", "schema: spec-driven\n");
        assertEquals(new RetirementMarkers.PresetVerdict(RetirementMarkers.PresetKind.NOT_LINKED, List.of("team")),
                verdict(LINK, "nope"));
    }

    /** What the CLI stops on before any command (preset_link_invalid and friends): the plugin can't tell. */
    @Test
    void linksTheCliRefusesCantBeChecked() throws Exception {
        for (String config : List.of(
                "presets: [x\n",                                                         // a presets key that doesn't parse
                "presets: team\n",                                                       // not a list
                "presets:\n  - path: ../collection\n    use: team\n",                    // use not a list
                "presets:\n  - path: ../collection\n    use: [Team]\n",                  // not kebab-case
                "presets:\n  - path: ../collection\n    use: [team, team]\n",            // listed twice
                "presets:\n  - path: ../a\n    use: [team]\n  - path: ../b\n    use: [team]\n", // two links, one name
                "presets:\n  - path: ../collection\n    sha: abc\n    use: [team]\n",    // sha with a path
                "presets:\n  - path: ../collection\n    extra: 1\n    use: [team]\n",    // an unknown key
                "presets:\n  - path: \"~/presets\"\n    use: [team]\n",                  // ~ needs a shell
                "presets:\n  - use: [team]\n")) {                                        // neither repo nor path
            assertEquals(RetirementMarkers.PresetKind.CANNOT_LOAD, verdict(config, "team").kind(), config);
        }
    }

    @Test
    void aRepoLinkOrAPresetFileThatWouldntLoadCantBeChecked() throws Exception {
        assertEquals(RetirementMarkers.PresetKind.CANNOT_LOAD, verdict(
                "presets:\n  - repo: https://example.com/p.git\n    sha: \"0123456789012345678901234567890123456789\"\n    use: [team]\n",
                "team").kind(), "a repo checkout only the CLI downloads");
        assertEquals(RetirementMarkers.PresetKind.CANNOT_LOAD, verdict(LINK, "team").kind(), "no preset file");
        preset("collection", "team", "context: x\n");
        assertEquals(RetirementMarkers.PresetKind.CANNOT_LOAD, verdict(LINK, "team").kind(), "no schema");
        preset("collection", "team", "schema: spec-driven\nunknown: 1\n");
        assertEquals(RetirementMarkers.PresetKind.CANNOT_LOAD, verdict(LINK, "team").kind(), "a field a preset can't set");
        preset("collection", "team", "schema: no-such\n");
        assertEquals(RetirementMarkers.PresetKind.CANNOT_LOAD, verdict(LINK, "team").kind(), "a schema neither there nor built in");
        Path schema = root.resolve("collection/schemas/no-such/schema.yaml");
        Files.createDirectories(schema.getParent());
        Files.writeString(schema, "name: no-such\n");
        assertEquals(RetirementMarkers.PresetKind.LOADS, verdict(LINK, "team").kind(), "the collection's own schema");
    }

    @Test
    void aFileNamedInAnotherCaseIsNotThePreset() throws Exception {
        preset("collection", "Team", "schema: spec-driven\n");
        assertEquals(RetirementMarkers.PresetKind.CANNOT_LOAD, verdict(LINK, "team").kind());
    }

    /** A marker on a preset the plugin can't check isn't honored, with no reason, as for a schema it can't check. */
    @Test
    void aMarkerOnAnUncheckablePresetIsNotHonored() throws Exception {
        SpecMerge.RetirementMarker marker = RetirementMarkers.parse("preset: team\nretire_capabilities: true\n",
                SpecSyncService.schemaCheck(root.resolve("openspec"), root.resolve("no-user"), n -> false), RetirementMarkers.KEY, "2.4.1");
        assertFalse(marker.declared());
        assertNull(marker.invalidReason());
    }

    /** When the plugin merges itself, a preset refusal refuses every capability; when the CLI merged, its outcome stands. */
    @Test
    void aPresetRefusalRefusesEveryCapabilityOnlyWhenThePluginMerges() {
        Map<String, String> deltas = Map.of("foo", "## ADDED Requirements\n\n### Requirement: A\nThe system SHALL a.\n\n"
                + "#### Scenario: a\n- **WHEN** x\n- **THEN** y\n", "bar", "## ADDED Requirements\n\n### Requirement: B\n"
                + "The system SHALL b.\n\n#### Scenario: b\n- **WHEN** x\n- **THEN** y\n");
        String refusal = "Change 'c' uses the preset 'nope', which isn't linked. This project doesn't link any presets."
                + " Link it again with: openspec preset add nope <repo-or-path>";
        List<SpecSyncResult> plugin = SpecSyncService.results("c", deltas, cap -> null, cap -> "openspec/specs/" + cap + "/spec.md",
                "2.4.1", SpecMerge.RetirementMarker.NONE, null, refusal);
        assertEquals(2, plugin.size());
        assertTrue(plugin.stream().allMatch(r -> r.refusals().equals(List.of(refusal)) && !r.retired()
                && r.projectedContent() == null), plugin.toString());
        List<SpecSyncResult> none = SpecSyncService.results("c", deltas, cap -> null, cap -> "openspec/specs/" + cap + "/spec.md",
                "2.4.1", SpecMerge.RetirementMarker.NONE, null, null);
        assertTrue(none.stream().allMatch(r -> r.refusals().isEmpty()), "no refusal, the merge as before");
    }
}

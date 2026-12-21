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
        // A valid preset file where every link points, so only the link's shape decides.
        for (String folder : List.of("collection", "a", "b")) preset(folder, "team", "schema: spec-driven\n");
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
        assertEquals(RetirementMarkers.PresetKind.CANNOT_LOAD, verdict(LINK, "team").kind(), "linked, no preset file");
        SpecMerge.RetirementMarker marker = RetirementMarkers.parse("preset: team\nretire_capabilities: true\n",
                SpecSyncService.schemaCheck(root.resolve("openspec"), root.resolve("no-user"), n -> false), RetirementMarkers.KEY, "2.4.1");
        assertFalse(marker.declared());
        assertNull(marker.invalidReason());
    }

    /**
     * From 2.4 a schema beside a preset is still checked: it must be a non-empty string (zod's issue order, confirmed by
     * running upstream's schema; the wording is pinned by the captured skip-specs-empty-schema case).
     */
    @Test
    void anEmptySchemaBesideAPresetStillFails() throws Exception {
        preset("collection", "team", "schema: spec-driven\n");
        verdict(LINK, "team");
        RetirementMarkers.SchemaCheck check = SpecSyncService.schemaCheck(root.resolve("openspec"), root.resolve("no-user"), n -> false);
        SpecMerge.RetirementMarker marker = RetirementMarkers.parse("schema: \"\"\npreset: team\nretire_capabilities: true\n",
                check, RetirementMarkers.KEY, "2.4.1");
        assertFalse(marker.declared());
        assertEquals("schema: schema is required", marker.invalidReason());
        assertTrue(RetirementMarkers.parse("preset: team\nretire_capabilities: true\n", check, RetirementMarkers.KEY, "2.4.1")
                .declared(), "without the schema key the preset decides");
        // An empty preset fails its own field (zod's min(1) message in schema.js), before the refinement.
        SpecMerge.RetirementMarker empty = RetirementMarkers.parse("preset: \"\"\nskip_specs: true\n", check,
                RetirementMarkers.SKIP_SPECS, "2.4.1");
        assertFalse(empty.declared());
        assertEquals("preset: preset must not be empty", empty.invalidReason());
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

    /** The fix's own check follows the release: a preset-only change can carry a marker only from 2.4.0. */
    @Test
    void theMarkerFixFollowsTheRelease() throws Exception {
        preset("collection", "team", "schema: spec-driven\n");
        verdict(LINK, "team");
        RetirementMarkers.SchemaCheck check = SpecSyncService.schemaCheck(root.resolve("openspec"), root.resolve("no-user"), n -> false);
        String hint = "This change removes the last requirement 'foo' has. To retire the capability and delete its spec, add"
                + " `retire_capabilities: true` to the change's .openspec.yaml, then rerun.";
        assertNotNull(RetireMarkerFix.decide("c", List.of(hint), "preset: team\n", check, () -> List.of("foo"), "2.4.1"));
        assertNull(RetireMarkerFix.decide("c", List.of(hint), "preset: team\n", check, () -> List.of("foo"), "2.3.0"),
                "2.3 requires a schema");
    }

    /** Upstream's sanitizeInline: control runs become a space, JavaScript's trim, at most 100 characters then "…". */
    @Test
    void namesInTheRefusalAreSanitizedAsUpstreamDoes() {
        assertEquals("a".repeat(100) + "…", RetirementMarkers.inline("a".repeat(150)));
        assertEquals("a b", RetirementMarkers.inline("\u00a0a\u0007\u0008b\ufeff"));
    }

    /**
     * A project opened through a symbolic link at another depth: a link climbing out of it resolves from the project's
     * real folder, as the CLI does (task-progress/preset-symlinked-project), not from the path as opened, where nothing
     * is. Both callers (the sync and the built-in validator) pass the folder as opened.
     */
    @Test
    void aProjectOpenedThroughALinkResolvesFromTheRealProject() throws Exception {
        com.johnnyblabs.openspec.util.SymlinkProbe.requireLinks(root);
        Path project = root.resolve("real/demo-project");
        Files.createDirectories(project.resolve("openspec"));
        String config = "presets:\n  - path: ../../team-presets\n    use: [team]\n";
        Files.writeString(project.resolve("openspec/config.yaml"), config);
        preset("real/team-presets", "team", "schema: spec-driven\n");
        Path via = Files.createDirectories(root.resolve("via/nested")).resolve("demo-project");
        Files.createSymbolicLink(via, project);
        assertEquals(RetirementMarkers.PresetKind.LOADS,
                SpecSyncService.presetVerdict("team", via.resolve("openspec")).kind(), "the sync's reading");
        assertEquals(RetirementMarkers.PresetKind.LOADS,
                SpecSyncService.presetVerdict("team", config, via.resolve("openspec")).kind(), "the validator's reading");
    }

    /**
     * {@code openspec/} itself a symbolic link to a folder elsewhere: the CLI joins the config path without resolving that
     * folder ({@code resolveConfigFilePath}), so {@code ../collection} names the folder beside it in the project.
     */
    @Test
    void anOpenspecFolderThatIsALinkIsNotResolved() throws Exception {
        com.johnnyblabs.openspec.util.SymlinkProbe.requireLinks(root);
        Path project = Files.createDirectories(root.resolve("project"));
        Path elsewhere = Files.createDirectories(root.resolve("elsewhere/kept/openspec"));
        String config = "presets:\n  - path: ../collection\n    use: [team]\n";
        Files.writeString(elsewhere.resolve("config.yaml"), config);
        Files.createSymbolicLink(project.resolve("openspec"), elsewhere);
        preset("project/collection", "team", "schema: spec-driven\n");
        assertEquals(RetirementMarkers.PresetKind.LOADS,
                SpecSyncService.presetVerdict("team", project.resolve("openspec")).kind());
    }
}

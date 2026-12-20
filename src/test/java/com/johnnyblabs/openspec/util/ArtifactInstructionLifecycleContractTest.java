package com.johnnyblabs.openspec.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.model.ArtifactInstruction;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The plugin's artifact-instruction read ({@code instructions <artifact> --change X --json}, parsed by
 * {@link CliOutputParser#parseArtifactInstruction}) under a project with lifecycle actions. Upstream merges
 * {@code lifecycle}/{@code lifecycleError} only into {@code instructions create|apply|archive}, so the artifact read is
 * the same with or without a block, and a custom schema's artifact named {@code create} still reads as an artifact
 * when {@code --change} is given. Every expectation comes from the captures in {@code lifecycle/} and
 * {@code lifecycle-apply/}.
 */
@CliFixtureSuite
class ArtifactInstructionLifecycleContractTest {

    /** Every captured release from the one the replayed behaviour arrived in. */
    static final java.util.List<String> LIFECYCLE = com.johnnyblabs.openspec.util.FixtureVersions.atLeast(com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("lifecycle", java.util.List.of("2.3.0", "2.4.0", "2.4.1")), "2.3.0");

    private static final List<String> VERSIONS = FixtureVersions.versionsWith("lifecycle/ok", List.of("2.2.0", "2.3.0", "2.4.0", "2.4.1"));

    private static JsonObject json(String path) {
        return JsonParser.parseString(CliFixtures.text(path)).getAsJsonObject();
    }

    private static ArtifactInstruction parse(String path) {
        return CliOutputParser.parseArtifactInstruction(CliFixtures.text(path));
    }

    @Test
    void anArtifactReadIsTheSameWithAndWithoutALifecycleBlock() {
        for (String version : VERSIONS) {
            for (String artifact : List.of("proposal", "tasks")) {
                String file = "/instructions-" + artifact + ".json";
                JsonObject configured = json(version + "/lifecycle/ok" + file);
                JsonObject unconfigured = json(version + "/lifecycle/unconfigured" + file);
                assertFalse(configured.has("lifecycle") || configured.has("lifecycleError"), version + " " + artifact);
                assertEquals(artifact, configured.get("artifactId").getAsString(), "capture precondition");

                ArtifactInstruction withBlock = parse(version + "/lifecycle/ok" + file);
                assertEquals(parse(version + "/lifecycle/unconfigured" + file), withBlock, version + " " + artifact);
                assertEquals(configured.get("outputPath").getAsString(), withBlock.outputPath());
                assertEquals(configured.get("instruction").getAsString(), withBlock.instruction());
                assertEquals(unconfigured.get("template").getAsString(), withBlock.template());
            }
        }
    }

    @Test
    void anArtifactNamedCreateReadsAsAnArtifact() {
        for (String v : LIFECYCLE) {
            String path = v + "/lifecycle-apply/custom-create-artifact/instructions-create-artifact.json";
            assertEquals("0", CliFixtures.text(v + "/lifecycle-apply/custom-create-artifact/instructions-create-artifact.exit").strip());
            JsonObject raw = json(path);
            assertFalse(raw.has("lifecycle") || raw.has("lifecycleError"), "an artifact read, not the create surface");

            ArtifactInstruction read = parse(path);
            assertEquals("create", read.artifactId());
            assertEquals(raw.get("outputPath").getAsString(), read.outputPath());
            assertEquals(raw.get("instruction").getAsString(), read.instruction());
        }
    }

    @Test
    void theCreateSurfaceIsNotAnArtifactRead() {
        for (String v : LIFECYCLE) {
            // The negative control: without --change, `instructions create` is the project check, whose shape has no
            // artifact. A reader that took it for an artifact read would get no artifact id or instruction.
            JsonObject surface = json(v + "/lifecycle/ok/instructions-create.json");
            assertTrue(surface.has("root") && surface.has("lifecycle"), "capture precondition");
            ArtifactInstruction misread = parse(v + "/lifecycle/ok/instructions-create.json");
            assertNull(misread.artifactId());
            assertNull(misread.instruction());
        }
    }
}

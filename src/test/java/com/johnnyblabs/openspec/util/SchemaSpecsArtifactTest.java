package com.johnnyblabs.openspec.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link SchemaSpecsArtifact}'s path rule and lookup. The normalize answers are Node's own, captured into
 * {@code fixtures/node/posix-normalize.json} by {@code scripts/capture-posix-normalize.py}; the captured CLI cases
 * are replayed through New Change by {@code NewChangeSkipSpecsContractTest}.
 */
class SchemaSpecsArtifactTest {

    private static JsonArray nodeCases() throws IOException {
        JsonArray cases = JsonParser.parseString(Files.readString(
                Path.of("src/test/resources/fixtures/node/posix-normalize.json"))).getAsJsonObject().getAsJsonArray("cases");
        assertTrue(cases.size() >= 20, "sanity: " + cases.size());
        return cases;
    }

    @Test
    void normalizesAsNodeDoes() throws IOException {
        for (JsonElement e : nodeCases()) {
            JsonObject c = e.getAsJsonObject();
            String input = c.get("input").getAsString();
            assertEquals(c.get("normalized").getAsString(), SchemaSpecsArtifact.posixNormalize(input), input);
        }
    }

    @Test
    void aSpecsPathIsOneThatNormalizesUnderSpecsWithBackslashesAsSlashes() throws IOException {
        for (JsonElement e : nodeCases()) {
            JsonObject c = e.getAsJsonObject();
            String input = c.get("input").getAsString();
            assertEquals(c.get("specs").getAsBoolean(), SchemaSpecsArtifact.isSpecsPath(input), input);
        }
    }

    @Test
    void aGeneratesPathIsRelativeAndInsideAsUpstreamChecksIt() {
        for (String ok : new String[]{"tasks.md", "specs/**/*.md", "./specs/x.md", "a..b/x.md", "specs\\x.md"}) {
            assertTrue(SchemaSpecsArtifact.relativeInside(ok), ok);
        }
        for (String bad : new String[]{"", "/abs/x.md", "\\abs\\x.md", "C:x.md", "c:/x.md", "x/../specs/a", "..\\x",
                "a\\..\\b", "x\0.md"}) {
            assertFalse(SchemaSpecsArtifact.relativeInside(bad), bad);
        }
        assertFalse(SchemaSpecsArtifact.skipsSpecs("artifacts:\n  - generates: /abs/x.md\n"), "the CLI refuses the schema");
    }

    @Test
    void onlyAWellFormedSchemaWithNoSpecsArtifactSkipsSpecs() {
        assertTrue(SchemaSpecsArtifact.skipsSpecs("artifacts:\n  - generates: proposal.md\n  - generates: tasks.md\n"));
        assertFalse(SchemaSpecsArtifact.skipsSpecs("artifacts:\n  - generates: proposal.md\n  - generates: specs/**/*.md\n"));
        assertFalse(SchemaSpecsArtifact.skipsSpecs("artifacts: [\n"), "unparseable");
        assertFalse(SchemaSpecsArtifact.skipsSpecs("name: x\n"), "no artifacts");
        assertFalse(SchemaSpecsArtifact.skipsSpecs("artifacts: []\n"), "no artifact");
        assertFalse(SchemaSpecsArtifact.skipsSpecs("artifacts: x\n"), "not a list");
        assertFalse(SchemaSpecsArtifact.skipsSpecs("artifacts:\n  - generates: tasks.md\n  - id: x\n"), "one without generates");
        assertFalse(SchemaSpecsArtifact.skipsSpecs("artifacts:\n  - generates: ''\n"), "an empty generates");
        assertFalse(SchemaSpecsArtifact.skipsSpecs("artifacts:\n  - generates: 3\n"), "generates that isn't text");
        assertFalse(SchemaSpecsArtifact.skipsSpecs("artifacts:\n  - x\n"), "an entry that isn't a mapping");
        assertFalse(SchemaSpecsArtifact.skipsSpecs("- a\n"), "not a mapping");
    }

    private static final String NO_SPECS = "artifacts:\n  - generates: tasks.md\n";
    private static final String SPECS = "artifacts:\n  - generates: specs/**/*.md\n";

    private static SchemaSpecsArtifact.Location at(Map<String, String> texts) {
        return name -> texts.containsKey(name) ? new SchemaSpecsArtifact.Found(texts.get(name)) : null;
    }

    @Test
    void theFirstLocationWithTheSchemaDecides() {
        SchemaSpecsArtifact.Location none = name -> null;
        assertTrue(SchemaSpecsArtifact.skipsSpecs("a", at(Map.of("a", NO_SPECS)), none), "the project's");
        assertTrue(SchemaSpecsArtifact.skipsSpecs("a", none, at(Map.of("a", NO_SPECS))), "the user's");
        assertFalse(SchemaSpecsArtifact.skipsSpecs("a", at(Map.of("a", SPECS)), at(Map.of("a", NO_SPECS))),
                "the project's shadows the user's");
        assertFalse(SchemaSpecsArtifact.skipsSpecs("a", name -> new SchemaSpecsArtifact.Found(null),
                at(Map.of("a", NO_SPECS))), "an unreadable project schema isn't passed over");
        assertFalse(SchemaSpecsArtifact.skipsSpecs("spec-driven", none, none), "the built-in schema has specs");
        assertFalse(SchemaSpecsArtifact.skipsSpecs("missing", none, none), "no schema");
    }

    @Test
    void aNameThatIsntOneFolderIsNoSchema() {
        SchemaSpecsArtifact.Location any = name -> new SchemaSpecsArtifact.Found(NO_SPECS);
        assertTrue(SchemaSpecsArtifact.skipsSpecs("a.yaml", any, any), "looked up as written");
        assertTrue(SchemaSpecsArtifact.skipsSpecs("a..b", any, any), "two dots inside a name are a name");
        for (String bad : new String[]{"", ".", "..", "a/b", "a\\b", "C:x", "/a"}) {
            assertFalse(SchemaSpecsArtifact.skipsSpecs(bad, any, any), bad);
        }
    }
}

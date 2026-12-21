package com.johnnyblabs.openspec.model;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for model classes that back the OpenSpec data model.
 * Verifies constructors, defaults, and business logic.
 */
class ModelTest {

    @Nested
    class ChangeTest {

        @Test
        void constructorSetsNameAndPath() {
            Change change = new Change("my-feature", "/project/openspec/changes/my-feature");
            assertEquals("my-feature", change.getName());
            assertEquals("/project/openspec/changes/my-feature", change.getPath());
        }

        @Test
        void artifactFilesStartsEmpty() {
            Change change = new Change("test", "/path");
            assertNotNull(change.getArtifactFiles());
            assertTrue(change.getArtifactFiles().isEmpty());
        }

        @Test
        void metadataIsNullByDefault() {
            Change change = new Change("test", "/path");
            assertNull(change.getMetadata());
        }

        @Test
        void canAddArtifactFiles() {
            Change change = new Change("test", "/path");
            change.getArtifactFiles().add("proposal.md");
            change.getArtifactFiles().add("design.md");
            change.getArtifactFiles().add("tasks.md");
            assertEquals(3, change.getArtifactFiles().size());
            assertTrue(change.getArtifactFiles().contains("proposal.md"));
        }
    }

    @Nested
    class ChangeMetadataTest {

        @Test
        void defaultConstructorHasNullFields() {
            ChangeMetadata meta = new ChangeMetadata();
            assertNull(meta.getSchema());
            assertNull(meta.getCreated());
        }

        @Test
        void settersAndGettersWork() {
            ChangeMetadata meta = new ChangeMetadata();
            meta.setSchema("spec-driven");
            meta.setCreated("2026-03-06");

            assertEquals("spec-driven", meta.getSchema());
            assertEquals("2026-03-06", meta.getCreated());
        }

        @Test
        void newReadOnlyFieldsRoundTrip() {
            ChangeMetadata meta = new ChangeMetadata();
            meta.setGoal("g");
            meta.setAffectedAreas(java.util.List.of("a", "b"));
            meta.setInitiative(java.util.Map.of("store", "s", "id", "i"));
            meta.setSkipSpecs(Boolean.TRUE);

            assertEquals("g", meta.getGoal());
            assertEquals(java.util.List.of("a", "b"), meta.getAffectedAreas());
            assertEquals("s", meta.getInitiative().get("store"));
            assertEquals(Boolean.TRUE, meta.getSkipSpecs());
            assertTrue(meta.isSkipSpecs());
        }

        @Test
        void newFieldsDefaultSafe() {
            ChangeMetadata meta = new ChangeMetadata();
            assertNull(meta.getGoal());
            assertNull(meta.getSkipSpecs());
            assertFalse(meta.isSkipSpecs());
            assertTrue(meta.getAffectedAreas().isEmpty());
            assertTrue(meta.getInitiative().isEmpty());
        }
    }

    @Nested
    class OpenSpecConfigTest {

        @Test
        void defaultConstructorProvidesNullsafeDefaults() {
            OpenSpecConfig config = new OpenSpecConfig();
            assertNotNull(config.getProfile(), "profile must default to empty map");
            assertTrue(config.getProfile().isEmpty());
            assertEquals("", config.getContext(), "context must default to empty string");
            assertNotNull(config.getRules(), "rules must default to empty map");
            assertTrue(config.getRules().isEmpty());
        }

        @Test
        void contextIsString_notList() {
            OpenSpecConfig config = new OpenSpecConfig();
            config.setContext("IntelliJ plugin context");
            assertEquals("IntelliJ plugin context", config.getContext());
        }

        @Test
        void rulesMapEachArtifactToItsList() {
            OpenSpecConfig config = new OpenSpecConfig();
            config.setRules(Map.of("services", List.of("SHALL be registered"), "testing", List.of("SHALL pass", "SHALL run")));
            assertEquals(2, config.getRules().size());
            assertEquals(List.of("SHALL pass", "SHALL run"), config.getRules().get("testing"));
        }

        /** Shapes the captures (config-yaml/rules-*) show every release reading the same way. */
        @Test
        void rulesAreReadAsTheCliReadsThem() {
            java.util.Map<Object, Object> raw = new java.util.LinkedHashMap<>();
            raw.put("proposal", List.of("Keep it short.", "", "Name the users."));
            raw.put("design", "a scalar");
            raw.put("specs", List.of("ok", 3));
            raw.put("tasks", List.of());
            raw.put(1, List.of("Numbered."));
            raw.put(List.of("x"), List.of("A key that isn't text."));
            Map<String, List<String>> rules = OpenSpecConfig.fromMap(Map.of("rules", raw)).getRules();
            assertEquals(Map.of("proposal", List.of("Keep it short.", "Name the users."), "1", List.of("Numbered.")), rules);
            assertEquals(List.of("1", "proposal"), List.copyOf(rules.keySet()), "an integer-like key first, as in a JavaScript object");
            assertTrue(OpenSpecConfig.fromMap(Map.of("rules", List.of("Keep it short."))).getRules().isEmpty());
        }

        /** JavaScript's {@code String(number)}, which names a numeric key; the captures hold 0, 2, 7, 10 and 1.5. */
        @Test
        void numericKeysAreNamedAsJavaScriptNamesThem() {
            assertEquals("0", OpenSpecConfig.jsKey(-0.0));
            assertEquals("7", OpenSpecConfig.jsKey(7L));
            assertEquals("1.5", OpenSpecConfig.jsKey(1.50));
            assertEquals("1000", OpenSpecConfig.jsKey(1e3));
            assertEquals("-2.5", OpenSpecConfig.jsKey(-2.5));
            assertEquals("0.000001", OpenSpecConfig.jsKey(1e-6));
            assertEquals("1e-7", OpenSpecConfig.jsKey(1e-7));
            assertEquals("1.5e+21", OpenSpecConfig.jsKey(1.5e21));
            assertEquals("100000000000000000000", OpenSpecConfig.jsKey(1e20));
            assertEquals("Infinity", OpenSpecConfig.jsKey(Double.POSITIVE_INFINITY));
            assertEquals("NaN", OpenSpecConfig.jsKey(Double.NaN));
            assertEquals("true", OpenSpecConfig.jsKey(Boolean.TRUE));
            assertEquals("", OpenSpecConfig.jsKey(null));
            assertNull(OpenSpecConfig.jsKey(List.of("x")));
        }

        /** Only a canonical array index moves first: "07", "-1" and 4294967295 keep their place. */
        @Test
        void onlyArrayIndexKeysMoveFirst() {
            java.util.Map<Object, Object> raw = new java.util.LinkedHashMap<>();
            for (Object k : List.of("07", "-1", 4294967295L, "b", 4294967294L, "3")) raw.put(k, List.of("r"));
            assertEquals(List.of("3", "4294967294", "07", "-1", "4294967295", "b"),
                    List.copyOf(OpenSpecConfig.fromMap(Map.of("rules", raw)).getRules().keySet()));
        }
    }

    @Nested
    class SpecFileTest {

        @Test
        void constructorSetsDomainAndPath() {
            SpecFile spec = new SpecFile("authentication", "/specs/auth/spec.md");
            assertEquals("authentication", spec.getDomain());
            assertEquals("/specs/auth/spec.md", spec.getFilePath());
        }

        @Test
        void requirementsStartEmpty() {
            SpecFile spec = new SpecFile("auth", "/path");
            assertNotNull(spec.getRequirements());
            assertTrue(spec.getRequirements().isEmpty());
        }

        @Test
        void canAddRequirements() {
            SpecFile spec = new SpecFile("auth", "/path");
            spec.addRequirement(new Requirement("Login"));
            spec.addRequirement(new Requirement("Logout"));
            assertEquals(2, spec.getRequirements().size());
        }
    }

    @Nested
    class RequirementTest {

        @Test
        void constructorSetsName() {
            Requirement req = new Requirement("Login Required");
            assertEquals("Login Required", req.getName());
            assertEquals("", req.getBody());
            assertTrue(req.getScenarios().isEmpty());
        }

        @Test
        void canSetKeyword() {
            Requirement req = new Requirement("Test");
            req.setKeyword("SHALL");
            assertEquals("SHALL", req.getKeyword());
        }

        @Test
        void canAddScenarios() {
            Requirement req = new Requirement("Test");
            req.addScenario(new Scenario("Happy path"));
            req.addScenario(new Scenario("Error case"));
            assertEquals(2, req.getScenarios().size());
        }
    }

    @Nested
    class ScenarioTest {

        @Test
        void constructorSetsName() {
            Scenario scenario = new Scenario("User logs in");
            assertEquals("User logs in", scenario.getName());
            assertTrue(scenario.getClauses().isEmpty());
        }

        @Test
        void canAddGivenWhenThenClauses() {
            Scenario scenario = new Scenario("Test");
            scenario.addClause("GIVEN a user");
            scenario.addClause("WHEN they log in");
            scenario.addClause("THEN they see dashboard");
            assertEquals(3, scenario.getClauses().size());
            assertTrue(scenario.getClauses().get(0).startsWith("GIVEN"));
            assertTrue(scenario.getClauses().get(1).startsWith("WHEN"));
            assertTrue(scenario.getClauses().get(2).startsWith("THEN"));
        }
    }

    @Nested
    class ArtifactInfoTest {

        @Test
        void defaultsAreNullsafe() {
            ArtifactInfo info = new ArtifactInfo(null, null, null, null);
            assertEquals(ArtifactStatus.UNKNOWN, info.status());
            assertNotNull(info.missingDeps());
            assertTrue(info.missingDeps().isEmpty());
        }

        @Test
        void fullConstructorWorks() {
            ArtifactInfo info = new ArtifactInfo("design", "/path/design.md",
                    ArtifactStatus.READY, List.of("proposal"));
            assertEquals("design", info.id());
            assertEquals("/path/design.md", info.outputPath());
            assertEquals(ArtifactStatus.READY, info.status());
            assertEquals(List.of("proposal"), info.missingDeps());
        }
    }

    @Nested
    class ArtifactInstructionTest {

        @Test
        void defaultsAreNullsafe() {
            ArtifactInstruction inst = new ArtifactInstruction(null, null, null, null, null, null, null, null);
            assertNotNull(inst.dependencies());
            assertTrue(inst.dependencies().isEmpty());
            assertNotNull(inst.unlocks());
            assertTrue(inst.unlocks().isEmpty());
        }

        @Test
        void buildPrompt_withInstructionOnly() {
            ArtifactInstruction inst = new ArtifactInstruction(null, null, null, null,
                    "Write the design document", null, null, null);
            assertEquals("Write the design document", inst.buildPrompt());
        }

        @Test
        void buildPrompt_withInstructionAndTemplate() {
            ArtifactInstruction inst = new ArtifactInstruction(null, null, null, null,
                    "Write the design", "# Design\n## Approach", null, null);
            String prompt = inst.buildPrompt();
            assertTrue(prompt.contains("Write the design"));
            assertTrue(prompt.contains("---"));
            assertTrue(prompt.contains("Template:"));
            assertTrue(prompt.contains("# Design"));
        }

        @Test
        void buildPrompt_withDependencies() {
            ArtifactInstruction.Dependency dep = new ArtifactInstruction.Dependency(
                    "proposal", false, "proposal.md", "Proposal content");
            ArtifactInstruction inst = new ArtifactInstruction(null, null, null, null,
                    "Write tasks", null, List.of(dep), null);
            String prompt = inst.buildPrompt();
            assertTrue(prompt.contains("Dependencies:"));
            assertTrue(prompt.contains("### proposal"));
            assertTrue(prompt.contains("Proposal content"));
        }

        @Test
        void buildPrompt_emptyIsEmpty() {
            ArtifactInstruction inst = new ArtifactInstruction(null, null, null, null,
                    null, null, null, null);
            assertEquals("", inst.buildPrompt());
        }

        @Test
        void buildPrompt_includesChangeNameHeader() {
            ArtifactInstruction inst = new ArtifactInstruction("my-change", "design", "/some/dir", "design.md",
                    "Write the design", null, null, null);
            String prompt = inst.buildPrompt();
            assertTrue(prompt.startsWith("# Change: my-change\n\n"));
            assertTrue(prompt.contains("Write the design"));
        }

        @Test
        void buildPrompt_omitsHeaderWhenChangeNameNull() {
            ArtifactInstruction inst = new ArtifactInstruction(null, "design", null, "design.md",
                    "Write the design", null, null, null);
            String prompt = inst.buildPrompt();
            assertFalse(prompt.contains("# Change:"));
            assertEquals("Write the design", prompt);
        }

        @Test
        void buildPrompt_inlinesDependencyContent(@TempDir Path tempDir) throws IOException {
            Path proposalFile = tempDir.resolve("proposal.md");
            Files.writeString(proposalFile, "# Proposal\nThis is the proposal content.");

            ArtifactInstruction.Dependency dep = new ArtifactInstruction.Dependency(
                    "proposal", true, "proposal.md", "The proposal");
            ArtifactInstruction inst = new ArtifactInstruction("test-change", "design",
                    tempDir.toString(), "design.md",
                    "Write the design", null, List.of(dep), null);

            String prompt = inst.buildPrompt();
            assertTrue(prompt.contains("```\n# Proposal\nThis is the proposal content.\n```"));
            assertFalse(prompt.contains("Path: proposal.md"));
        }

        @Test
        void buildPrompt_fallsBackToPathWhenFileMissing() {
            ArtifactInstruction.Dependency dep = new ArtifactInstruction.Dependency(
                    "proposal", true, "proposal.md", null);
            ArtifactInstruction inst = new ArtifactInstruction("test-change", "design",
                    "/nonexistent/dir", "design.md",
                    "Write the design", null, List.of(dep), null);

            String prompt = inst.buildPrompt();
            assertTrue(prompt.contains("Path: proposal.md"));
            assertFalse(prompt.contains("```"));
        }

        @Test
        void buildPrompt_showsNotYetCompletedForPendingDeps() {
            ArtifactInstruction.Dependency dep = new ArtifactInstruction.Dependency(
                    "specs", false, "specs/**/*.md", "Specification files");
            ArtifactInstruction inst = new ArtifactInstruction("test-change", "tasks",
                    "/some/dir", "tasks.md",
                    "Write tasks", null, List.of(dep), null);

            String prompt = inst.buildPrompt();
            assertTrue(prompt.contains("specs/**/*.md (not yet completed)"));
        }

        @Test
        void buildPrompt_skipsInlineWhenChangeDirNull() {
            ArtifactInstruction.Dependency dep = new ArtifactInstruction.Dependency(
                    "proposal", true, "proposal.md", "The proposal");
            ArtifactInstruction inst = new ArtifactInstruction("test-change", "design",
                    null, "design.md",
                    "Write the design", null, List.of(dep), null);

            String prompt = inst.buildPrompt();
            // changeDir is null so even though dep is done, can't read file — falls through
            assertFalse(prompt.contains("```"));
            assertTrue(prompt.contains("Path: proposal.md (not yet completed)"));
        }

        // GitHub #20: a completed dependency whose declared path is a glob (the CLI emits
        // "specs/**/*.md" for the specs dependency) must not be resolved to a filesystem path; it is
        // matched against the change's files instead.

        @Test
        void buildPrompt_globDependencyInlinesEachMatchingFile(@TempDir Path tempDir) throws IOException {
            // A glob names a set of files: each existing match is inlined under its relative path, in path order.
            Files.createDirectories(tempDir.resolve("specs/user-auth"));
            Files.createDirectories(tempDir.resolve("specs/billing/invoices"));
            Files.writeString(tempDir.resolve("specs/user-auth/spec.md"), "AUTH-SPEC");
            Files.writeString(tempDir.resolve("specs/billing/invoices/spec.md"), "INVOICE-SPEC");
            Files.writeString(tempDir.resolve("specs/notes.txt"), "NOT-A-SPEC");

            ArtifactInstruction.Dependency dep = new ArtifactInstruction.Dependency(
                    "specs", true, "specs/**/*.md", "Detailed specifications for the change");
            ArtifactInstruction inst = new ArtifactInstruction("test-change", "tasks",
                    tempDir.toString(), "tasks.md", "Write tasks", null, List.of(dep), null);

            String prompt = assertDoesNotThrow(() -> inst.buildPrompt());
            int invoices = prompt.indexOf("#### specs/billing/invoices/spec.md\n\n```\nINVOICE-SPEC\n```");
            int auth = prompt.indexOf("#### specs/user-auth/spec.md\n\n```\nAUTH-SPEC\n```");
            assertTrue(invoices >= 0 && auth > invoices, "both specs inlined, labeled, in path order: " + prompt);
            assertFalse(prompt.contains("NOT-A-SPEC"), "a file that doesn't match the glob is not inlined");
            assertFalse(prompt.contains("Path: specs/**/*.md"), "with matches there is no path-only fallback");
        }

        @Test
        void buildPrompt_globDependencyWithNoMatchFallsBackToPath(@TempDir Path tempDir) {
            ArtifactInstruction.Dependency dep = new ArtifactInstruction.Dependency(
                    "specs", true, "specs/**/*.md", "Detailed specifications for the change");
            ArtifactInstruction inst = new ArtifactInstruction("test-change", "tasks",
                    tempDir.toString(), "tasks.md", "Write tasks", null, List.of(dep), null);

            String prompt = assertDoesNotThrow(() -> inst.buildPrompt());
            assertTrue(prompt.contains("Path: specs/**/*.md"), "no match keeps the path-only reference");
        }

        @Test
        void buildDirectApiPrompt_addsTheMultiFileFormatOnlyForGlobOutputs(@TempDir Path tempDir) {
            ArtifactInstruction specs = new ArtifactInstruction("c", "specs", tempDir.toString(), "specs/**/*.md",
                    "Write specs", null, List.of(), null);
            ArtifactInstruction design = new ArtifactInstruction("c", "design", tempDir.toString(), "design.md",
                    "Write the design", null, List.of(), null);

            assertTrue(specs.buildDirectApiPrompt().contains("<!-- file: <path> -->"));
            assertFalse(specs.buildPrompt().contains("<!-- file:"), "copied prompts never get the Direct API format");
            assertEquals(design.buildPrompt(), design.buildDirectApiPrompt(), "a single-file artifact is unchanged");
        }

        @Test
        void buildPrompt_survivesAnInvalidPathThatIsNotAGlob(@TempDir Path tempDir) {
            // An embedded NUL makes Path.of throw InvalidPathException on EVERY OS, and it is a
            // RuntimeException — so the old catch (IOException) missed it and generation aborted.
            ArtifactInstruction.Dependency dep = new ArtifactInstruction.Dependency(
                    "proposal", true, "bad\u0000name.md", "The proposal");
            ArtifactInstruction inst = new ArtifactInstruction("test-change", "design",
                    tempDir.toString(), "design.md",
                    "Write the design", null, List.of(dep), null);

            String prompt = assertDoesNotThrow(() -> inst.buildPrompt(),
                    "InvalidPathException (a RuntimeException) must be caught, not propagate past the IOException catch");
            assertTrue(prompt.contains("Path: bad\u0000name.md"),
                    "an unresolvable path falls back to a path-only reference");
        }
    }

    @Nested
    class ChangeArtifactDagTest {

        @Test
        void defaultsAreNullsafe() {
            ChangeArtifactDag dag = new ChangeArtifactDag();
            assertNotNull(dag.getApplyRequires());
            assertTrue(dag.getApplyRequires().isEmpty());
            assertNotNull(dag.getArtifacts());
            assertTrue(dag.getArtifacts().isEmpty());
        }

        @Test
        void getReadyArtifacts_filtersCorrectly() {
            ChangeArtifactDag dag = new ChangeArtifactDag();
            dag.setArtifacts(List.of(
                    new ArtifactInfo("proposal", "/p.md", ArtifactStatus.DONE, List.of()),
                    new ArtifactInfo("design", "/d.md", ArtifactStatus.READY, List.of()),
                    new ArtifactInfo("tasks", "/t.md", ArtifactStatus.BLOCKED, List.of("design")),
                    new ArtifactInfo("specs", "/s.md", ArtifactStatus.READY, List.of())
            ));

            List<ArtifactInfo> ready = dag.getReadyArtifacts();
            assertEquals(2, ready.size());
            assertTrue(ready.stream().allMatch(a -> a.status() == ArtifactStatus.READY));
            assertTrue(ready.stream().anyMatch(a -> "design".equals(a.id())));
            assertTrue(ready.stream().anyMatch(a -> "specs".equals(a.id())));
        }

        @Test
        void getReadyArtifacts_emptyWhenNoneReady() {
            ChangeArtifactDag dag = new ChangeArtifactDag();
            dag.setArtifacts(List.of(
                    new ArtifactInfo("proposal", "/p.md", ArtifactStatus.DONE, List.of()),
                    new ArtifactInfo("design", "/d.md", ArtifactStatus.BLOCKED, List.of("proposal"))
            ));
            assertTrue(dag.getReadyArtifacts().isEmpty());
        }
    }
}

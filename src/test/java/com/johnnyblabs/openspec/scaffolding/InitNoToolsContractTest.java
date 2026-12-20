package com.johnnyblabs.openspec.scaffolding;

import com.johnnyblabs.openspec.CliFixtureSuite;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Initialize's init as the real CLI ran it on every 2.1+ release: the project scope through
 * {@code OPENSPEC_SKILLS_SCOPE} alone, never {@code --scope}, so CLI 2.4.1 records nothing in the config. With no tool
 * detected ({@code skills-scope/tools-none-env}) it is accepted and writes no skills anywhere; with a tool
 * ({@code skills-scope/env-project}) the skills go into the project only.
 */
@CliFixtureSuite
class InitNoToolsContractTest {

    private static final List<String> RELEASES = List.of("2.1.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1");

    @TestFactory
    Stream<DynamicTest> theWizardsNoToolsInitIsAcceptedAndWritesNoSkills() {
        return FixtureVersions.versionsWith("skills-scope/tools-none-env", RELEASES)
                .stream().map(v -> DynamicTest.dynamicTest(v, () -> {
            var args = ScaffoldingService.initArgs(List.of());
            assertEquals(List.of("init", "--tools", "none"), args.resolve(v).argv(), "the command the capture ran");
            assertEquals(java.util.Map.of("OPENSPEC_SKILLS_SCOPE", "project"), args.env(), "with the capture's variable");
            Path dir = FixtureVersions.CLI.resolve(v).resolve("skills-scope/tools-none-env");
            assertEquals("0", Files.readString(dir.resolve("exit")).strip());
            JsonObject layout = JsonParser.parseString(Files.readString(dir.resolve("layout.json"))).getAsJsonObject();
            assertEquals(0, layout.getAsJsonObject("project").size(), "no skills in the project");
            assertEquals(0, layout.getAsJsonObject("home").size(), "and none for the machine");
            assertFalse(Files.readString(dir.resolve("config.yaml")).contains("skillsScope"), "nothing recorded");
        }));
    }

    @TestFactory
    Stream<DynamicTest> aProjectInitWithAToolInstallsIntoTheProjectOnly() {
        return FixtureVersions.versionsWith("skills-scope/env-project", RELEASES)
                .stream().map(v -> DynamicTest.dynamicTest(v, () -> {
            var args = com.johnnyblabs.openspec.util.CliCommands.initInProject("claude");
            assertEquals(List.of("init", "--tools", "claude"), args.resolve(v).argv(), "the command the capture ran");
            assertEquals(java.util.Map.of("OPENSPEC_SKILLS_SCOPE", "project"), args.env(), "with the capture's variable");
            JsonObject layout = JsonParser.parseString(Files.readString(
                    FixtureVersions.CLI.resolve(v).resolve("skills-scope/env-project/layout.json"))).getAsJsonObject();
            assertTrue(layout.getAsJsonObject("project").keySet().stream().anyMatch(k -> k.contains("skills/openspec-")),
                    "skills in the project");
            assertTrue(layout.getAsJsonObject("home").keySet().stream().noneMatch(k -> k.contains("skills/openspec-")),
                    "none for the machine");
        }));
    }
}

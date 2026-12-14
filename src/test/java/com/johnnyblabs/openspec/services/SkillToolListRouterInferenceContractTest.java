package com.johnnyblabs.openspec.services;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.FixtureLayout;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The tool list's inference for an unlisted shared folder holding only the router ({@link SkillToolList#listed}),
 * against the CLI's captured detection, which rests on that inference alone in these layouts: a {@code skills-lock.json}
 * recording only the router names {@code agents} on 2.2.0 and nothing before, and 2.2.0's released router names no
 * tool on any release.
 */
@CliFixtureSuite
class SkillToolListRouterInferenceContractTest {

    @TempDir
    Path tmp;

    @TestFactory
    List<DynamicTest> theInferenceReadsTheReleasesSkillNames() {
        List<DynamicTest> tests = new ArrayList<>();
        for (String v : FixtureVersions.versionsWith("detect/router-skills-lock",
                List.of("2.0.0", "2.1.0", "2.1.1", "2.2.0", "2.3.0"))) {
            for (String name : List.of("router-skills-lock", "router-released-shared-unlisted")) {
                tests.add(DynamicTest.dynamicTest(v + "/" + name, () -> {
                    Path dir = FixtureVersions.CLI.resolve(v).resolve("detect").resolve(name);
                    Path project = tmp.resolve(v).resolve(name);
                    Files.createDirectories(project);
                    FixtureLayout.materialize(JsonParser.parseString(Files.readString(dir.resolve("layout.json"))).getAsJsonObject(),
                            project, tmp.resolve(v).resolve(name + "-home"), FixtureLayout.LinkMode.SYMLINK_OR_COPY);
                    List<String> detected = new ArrayList<>();
                    for (JsonElement e : JsonParser.parseString(Files.readString(dir.resolve("detected.json"))).getAsJsonArray()) {
                        detected.add(e.getAsString());
                    }
                    assertEquals(detected, SkillToolList.listed(project, v));
                }));
            }
        }
        return tests;
    }
}

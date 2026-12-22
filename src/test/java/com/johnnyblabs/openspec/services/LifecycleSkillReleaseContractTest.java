package com.johnnyblabs.openspec.services;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.util.LifecycleActions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Whether a gated flow's workflow predates lifecycle actions, on the real skill texts each 2.x release's {@code init}
 * writes ({@code <version>/skill-2x/init-texts.json}): every release before {@link LifecycleActions#CLI_FLOOR} predates
 * them, every release from it runs them, for every flow's skill in every captured profile that has it.
 */
@CliFixtureSuite
class LifecycleSkillReleaseContractTest {

    private static final String INIT_TEXTS = "skill-2x/init-texts.json";
    private static final List<String> CAPTURED = FixtureVersions.versionsWith(INIT_TEXTS,
            List.of("2.0.0", "2.1.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1"));

    private static JsonObject cases(String version) throws Exception {
        return JsonParser.parseString(Files.readString(FixtureVersions.CLI.resolve(version).resolve(INIT_TEXTS)))
                .getAsJsonObject().getAsJsonObject("cases");
    }

    /** Checks every flow's skill text of {@code versions}; returns how many it checked. */
    private static int check(List<String> versions, boolean predates) throws Exception {
        int checked = 0;
        for (String version : versions) {
            JsonObject all = cases(version).getAsJsonObject("all");
            assertNotNull(all, version + ": the capture with every workflow");
            for (LifecycleGate.Flow flow : LifecycleGate.Flow.values()) {
                assertTrue(all.has(flow.skill()), version + " has " + flow.skill());
            }
            for (Map.Entry<String, com.google.gson.JsonElement> profile : cases(version).entrySet()) {
                JsonObject skills = profile.getValue().getAsJsonObject();
                for (LifecycleGate.Flow flow : LifecycleGate.Flow.values()) {
                    if (!skills.has(flow.skill())) continue;
                    String text = skills.getAsJsonObject(flow.skill()).get("text").getAsString();
                    assertEquals(predates, LifecycleGate.predatesLifecycle(text),
                            version + " " + profile.getKey() + " " + flow.skill());
                    checked++;
                }
            }
        }
        return checked;
    }

    @Test
    void everyReleaseBeforeTheFloorPredatesLifecycleActions() throws Exception {
        List<String> before = FixtureVersions.below(CAPTURED, LifecycleActions.CLI_FLOOR);
        assertFalse(before.isEmpty());
        assertTrue(check(before, true) >= before.size() * LifecycleGate.Flow.values().length);
    }

    @Test
    void everyReleaseFromTheFloorRunsThem() throws Exception {
        List<String> from = FixtureVersions.atLeast(CAPTURED, LifecycleActions.CLI_FLOOR);
        assertFalse(from.isEmpty());
        assertTrue(check(from, false) >= from.size() * LifecycleGate.Flow.values().length);
    }
}

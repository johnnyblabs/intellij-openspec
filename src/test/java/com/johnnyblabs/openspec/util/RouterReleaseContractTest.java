package com.johnnyblabs.openspec.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Both router boundaries, against the layout each captured release writes for a project ({@code detect/zed}): the
 * router skill exists from 2.2.0, and its project-config reference (a lasting rule saved without asking again) from
 * 2.4.1.
 */
@CliFixtureSuite
class RouterReleaseContractTest {

    private static final String ROUTER = ".agents/skills/openspec/";
    private static final List<String> RELEASES = FixtureVersions.versionsWith("detect/zed/layout.json",
            List.of("2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1"));

    @Test
    void eachReleaseIsJudgedAsItsLayout(@TempDir Path dir) throws IOException {
        int routers = 0, savingUnasked = 0;
        for (String release : RELEASES) {
            JsonObject project = JsonParser.parseString(Files.readString(FixtureVersions.CLI.resolve(release)
                    .resolve("detect/zed/layout.json"))).getAsJsonObject().getAsJsonObject("project");
            boolean router = project.has(ROUTER + "SKILL.md");
            boolean reference = project.has(ROUTER + RouterRelease.PROJECT_CONFIG_REFERENCE);
            assertEquals(router, RouterRelease.offered(release), release + ": offered when the release writes a router");
            if (!release.startsWith("1.")) {
                assertEquals(reference, RouterRelease.savesRulesUnasked(release, () -> null),
                        release + ": with no router found, the release decides as it writes the project-config reference");
            }

            // The installed router decides on an older CLI: materialize this release's router folder.
            Path root = Files.createDirectories(dir.resolve(release));
            for (String path : project.keySet()) {
                if (!path.startsWith(ROUTER)) continue;
                Path file = root.resolve(path);
                Files.createDirectories(file.getParent());
                Files.writeString(file, "");
            }
            Path skill = router ? root.resolve(ROUTER + "SKILL.md") : null;
            if (router) {
                // A router that is found decides, whichever CLI is detected: an older one, a newer one, or none.
                assertEquals(reference, RouterRelease.savesRulesUnasked("2.2.0", () -> skill), release + "'s router, CLI 2.2.0");
                assertEquals(reference, RouterRelease.savesRulesUnasked("2.4.1", () -> skill), release + "'s router, CLI 2.4.1");
                assertEquals(reference, RouterRelease.savesRulesUnasked(null, () -> skill), release + "'s router, no CLI");
            }
            if (router) routers++;
            if (reference) savingUnasked++;
        }
        assertTrue(RELEASES.size() >= 4, "the captured releases");
        assertTrue(routers >= 3 && savingUnasked >= 1 && routers > savingUnasked, "both sides of each boundary");
    }

    @Test
    void withNoRouterFoundTheCliDecides() {
        assertTrue(RouterRelease.offered(null));
        assertTrue(RouterRelease.offered(""));
        assertTrue(RouterRelease.savesRulesUnasked(null, () -> null), "no CLI, no router found");
        assertTrue(RouterRelease.savesRulesUnasked("", () -> null), "a blank version, no router found");
        assertTrue(RouterRelease.savesRulesUnasked("2.5.0", () -> null));
        assertFalse(RouterRelease.savesRulesUnasked("2.4.0", () -> null), "no router found on 2.4.0");
    }
}

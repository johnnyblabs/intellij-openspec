package com.johnnyblabs.openspec.services;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Where each release puts its global data directory ({@code getGlobalDataDir}), captured per case by
 * {@code scripts/capture-global-data-dir.py}: the plugin's port ({@link CliMachineEnvironment#globalDataDirString})
 * gives the release's own string for every case, the Windows ones included (from 1.4.0 the release joins with
 * {@code path.win32}, so those strings are real Windows paths even when captured elsewhere).
 */
@CliFixtureSuite
class GlobalDataDirContractTest {

    static final List<String> RELEASES = FixtureVersions.versionsWith("global-data-dir",
            List.of("1.3.0", "1.4.0", "1.13.1", "2.3.0", "2.4.1"));
    static final Set<String> CASES = Set.of("posix-default", "posix-xdg-set", "posix-xdg-empty", "posix-xdg-spaces",
            "posix-xdg-trailing-slash", "posix-xdg-dotdot", "posix-xdg-relative", "posix-xdg-leading-dotdot", "posix-xdg-double-slash", "posix-home-empty",
            "posix-localappdata-ignored", "darwin-default", "win-lad-set", "win-lad-empty", "win-lad-unset",
            "win-lad-spaces", "win-lad-forward-slashes", "win-lad-trailing-separator", "win-lad-dotdot", "win-lad-unc", "win-lad-three-backslashes", "win-lad-unc-no-share", "win-lad-drive-relative", "win-lad-relative-dotdot",
            "win-xdg-over-lad", "win-xdg-posix-path", "win-xdg-empty", "win-home-empty", "win-home-forward-slashes", "win-home-backslash", "win-home-forward-slash",
            "win-lad-double-slash-only");
    /** The function's source from 1.4.0 (the options form); 1.3.0 and 1.3.1 have the no-argument form. */
    static final String OPTIONS_FORM = "c8324ef457a5";
    static final String NO_ARGUMENT_FORM = "ed7966178b3b";

    static JsonObject cases(String version) throws IOException {
        Path file = FixtureVersions.CLI.resolve(version).resolve("global-data-dir/cases.json");
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }

    static CliMachineEnvironment machine(JsonObject c) {
        Map<String, String> env = new HashMap<>();
        for (Map.Entry<String, JsonElement> e : c.getAsJsonObject("env").entrySet()) env.put(e.getKey(), e.getValue().getAsString());
        return new CliMachineEnvironment(env, c.get("platform").getAsString().equals("win32"), c.get("home").getAsString(), null);
    }

    /** A POSIX reading of a Windows string: {@code \\} as {@code /}, normalized, as 1.3.x's host join leaves it. */
    static String posixShape(String path) {
        return CliMachineEnvironment.posixNormalize(path.replace('\\', '/'));
    }

    @Test
    void everyReleaseHasEveryCaseAndTheFunctionChangedOnlyAt140() throws IOException {
        assertTrue(RELEASES.size() >= 30, "releases captured: " + RELEASES);
        for (String v : RELEASES) {
            JsonObject doc = cases(v);
            assertEquals(CASES, doc.getAsJsonObject("cases").keySet(), v);
            String sha = doc.get("functionSha256").getAsString().substring(0, 12);
            assertEquals(FixtureVersions.compare(v, "1.4.0") >= 0 ? OPTIONS_FORM : NO_ARGUMENT_FORM, sha,
                    v + ": a release that changes getGlobalDataDir needs its port re-read");
        }
    }

    @Test
    void thePortGivesEachReleasesOwnString() throws IOException {
        int compared = 0;
        for (String v : RELEASES) {
            boolean options = FixtureVersions.compare(v, "1.4.0") >= 0;
            for (Map.Entry<String, JsonElement> e : cases(v).getAsJsonObject("cases").entrySet()) {
                JsonObject c = e.getValue().getAsJsonObject();
                String port = machine(c).globalDataDirString();
                String what = v + " " + e.getKey();
                String defaults = c.get("defaults").getAsString();
                if (options) {
                    assertEquals(c.get("options").getAsString(), port, what);
                    assertEquals(defaults, port, what + " (as a real run calls it)");
                } else if (c.get("platform").getAsString().equals("win32")) {
                    // 1.3.x joins with the host's path, POSIX where captured: its branch is compared through the POSIX
                    // shape of both strings, and the Windows string is 1.4.0's for the case, the same branches joined
                    // by path.win32 as a Windows run of 1.3.x joins them.
                    assertTrue(c.get("options").isJsonNull(), what);
                    assertEquals(posixShape(defaults), posixShape(port), what);
                    assertEquals(cases("1.4.0").getAsJsonObject("cases").getAsJsonObject(e.getKey()).get("options").getAsString(),
                            port, what);
                } else {
                    assertEquals(defaults, port, what);
                }
                compared++;
            }
        }
        assertEquals(RELEASES.size() * CASES.size(), compared);
    }

    /** A relative string (an empty home, a white-space or relative XDG_DATA_HOME) resolves against the CLI's folder. */
    @Test
    void aRelativeDataDirResolvesAgainstTheWorkingFolder() throws IOException {
        Path project = Path.of("/work/project");
        JsonObject all = cases("2.4.1").getAsJsonObject("cases");
        // Java's Windows paths refuse a segment ending in a space, so the white-space case runs off Windows only.
        boolean windowsHost = java.io.File.separatorChar == '\\';
        for (String name : windowsHost ? List.of("posix-home-empty", "posix-xdg-relative")
                : List.of("posix-home-empty", "posix-xdg-relative", "posix-xdg-spaces")) {
            JsonObject c = all.getAsJsonObject(name);
            CliMachineEnvironment m = machine(c);
            CliMachineEnvironment inProject = new CliMachineEnvironment(m.env(), false, m.home(), project);
            assertEquals(project.resolve(c.get("options").getAsString()).normalize(), inProject.globalDataDir(), name);
        }
    }
}

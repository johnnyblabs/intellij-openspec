package com.johnnyblabs.openspec.root;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.coordination.CoordinationPaths;
import com.johnnyblabs.openspec.util.FixtureVersions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A {@code store:} key beside a planning tree, replayed against {@link RootResolver} for every captured layout and
 * release ({@code config-schema-default/scenarios.json}, from {@code scripts/capture-config-schema-default.py}): the
 * root stays the project's own; the warning the resolver carries is the one {@code new change} printed, word for
 * word; and what the tree hint and notification say comes from {@code doctor}: the id it calls ignored, or the reason
 * it gives for a value it can't use.
 */
@CliFixtureSuite
class IgnoredStorePointerContractTest {

    private static final String FIXTURE = "config-schema-default/scenarios.json";
    private static final Pattern IGNORED = Pattern.compile(
            "^Warning: .+ declares store '.*', but this directory is a real OpenSpec root; the declaration is ignored\\.$",
            Pattern.MULTILINE);
    private static final Pattern REFUSED = Pattern.compile("^Warning: ignoring invalid store: field in .+\\.$",
            Pattern.MULTILINE);
    private static final Pattern DOCTOR_IGNORED = Pattern.compile(
            "declares store '(.*)', but this directory is a real OpenSpec root");
    private static final Pattern DOCTOR_REFUSED = Pattern.compile(
            "declares a store: pointer that cannot be used \\((.*)\\)\\.$", Pattern.MULTILINE);
    /**
     * doctor's reason for a config it can't parse at all, whether or not it has a store: key (before 2.3.0 that
     * includes the lifecycle alias). new change reports that config as unreadable, not its pointer as refused, and
     * the editor marks the YAML error, so the plugin doesn't show it as an ignored pointer.
     */
    private static final String UNREADABLE = "the config file could not be read as YAML";

    /** The releases either side of each rule the warnings turn on: 1.5.0 pointers, 1.13.1 store folders, 2.3.0 the
     * lifecycle block read apart, 2.4.0 the map form. */
    private static final List<String> REQUIRED = List.of("1.3.0", "1.5.0", "1.13.0", "1.13.1", "2.2.0", "2.3.0", "2.4.0");

    static Stream<Object[]> layouts() throws IOException {
        List<Object[]> out = new ArrayList<>();
        for (String version : FixtureVersions.versionsWith(FIXTURE, REQUIRED)) {
            JsonObject root = JsonParser.parseString(Files.readString(FixtureVersions.CLI.resolve(version).resolve(FIXTURE)))
                    .getAsJsonObject();
            for (JsonElement e : root.getAsJsonArray("layouts")) {
                JsonObject layout = e.getAsJsonObject();
                if (layout.get("planning").isJsonNull()) continue;   // config-only: StoreRootContractTest's ground
                out.add(new Object[]{version, layout.get("name").getAsString(), layout});
            }
        }
        return out.stream();
    }

    @Test
    void everyReleaseTheRulesTurnOnIsCaptured() throws IOException {
        // versionsWith fails unless every required release is captured.
        assertTrue(layouts().count() >= 8 * 38, "layouts beside a planning tree: " + layouts().count());
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("layouts")
    void theResolverSaysWhatTheCliSaid(String version, String name, JsonObject layout, @TempDir Path tmp) throws IOException {
        Path w = tmp.toRealPath();
        Path project = w.resolve(name);
        Files.createDirectories(project.resolve("openspec"));
        Files.writeString(project.resolve("openspec/config.yaml"), layout.get("config").getAsString());
        String[] planning = layout.get("planning").getAsString().split("\\+");
        Files.createDirectories(project.resolve("openspec").resolve(planning[0]));
        if (planning.length > 1) {
            Path marker = project.resolve("openspec").resolve(planning[0]).resolve(".openspec-store");
            Files.createDirectories(marker);
            Files.writeString(marker.resolve("store.yaml"), "version: 1\nid: demo\n");
        }
        RootResolver.Inputs inputs = new RootResolver.Inputs(w.resolve("config/openspec/config.json"),
                CoordinationPaths.resolve(Map.of("XDG_DATA_HOME", w.resolve("data").toString())::get, false, null),
                version);

        RootResolution actual = RootResolver.resolve(project, inputs);

        List<JsonObject> runs = new ArrayList<>();
        layout.getAsJsonArray("runs").forEach(r -> runs.add(r.getAsJsonObject()));
        JsonObject create = runs.get(0);
        String created = create.get("stderr").getAsString() + "\n" + create.get("stdout").getAsString();
        if (!"project".equals(layout.get("change_in").isJsonNull() ? null : layout.get("change_in").getAsString())) {
            // The CLI followed the pointer (a store kept at specs/ or changes/, from 1.13.1) or stopped on it: no
            // ignored pointer and no warning. Where it stopped, the resolver resolves nothing either; where it
            // followed, StoreRootContractTest holds the store root (this test registers no store).
            assertNull(actual.ignoredStoreId(), "ignored id where the CLI didn't stay local");
            assertNull(actual.refusedPointer(), "refused value where the CLI didn't stay local");
            assertNull(actual.warning(), "a pointer warning where the CLI didn't stay local");
            // A layout with no store: key that made no change failed for another reason (a schema it doesn't have).
            boolean pointer = Pattern.compile("(?m)^store:").matcher(layout.get("config").getAsString()).find();
            if (layout.get("change_in").isJsonNull() && pointer) {
                assertFalse(actual.resolved(), "the CLI stopped, but the resolver found " + actual.root());
            }
            return;
        }
        assertEquals(project, actual.root(), "the root stays the project's own");

        Matcher ignored = IGNORED.matcher(created);
        Matcher refused = REFUSED.matcher(created);
        String expectedWarning = ignored.find() ? ignored.group() : refused.find() ? refused.group() : null;
        assertEquals(expectedWarning == null ? null : expectedWarning.replace("<W>", w.toString()).replace('\\', '/'),
                actual.warning() == null ? null : actual.warning().replace('\\', '/'), "the warning new change printed");

        String doctor = runs.stream().filter(r -> r.getAsJsonArray("args").get(0).getAsString().equals("doctor"))
                .map(r -> r.get("stdout").getAsString()).findFirst().orElse("");
        Matcher doctorIgnored = DOCTOR_IGNORED.matcher(doctor);
        Matcher doctorRefused = DOCTOR_REFUSED.matcher(doctor);
        String expectedId = doctorIgnored.find() ? doctorIgnored.group(1) : null;
        String expectedReason = doctorRefused.find() && !doctorRefused.group(1).equals(UNREADABLE)
                ? doctorRefused.group(1) : null;
        assertEquals(expectedId, actual.ignoredStoreId(), "the id doctor calls ignored");
        assertEquals(expectedReason, actual.refusedPointer(), "doctor's reason for a value it can't use");

        String hint = RootProvenance.ignoredPointerText(actual);
        if (expectedReason != null) {
            assertTrue(hint.contains("(" + expectedReason + ")"), hint);
        } else if (expectedId != null) {
            assertTrue(hint.startsWith("config.yaml names store '" + expectedId + "'"), hint);
        } else {
            assertNull(hint);
        }
    }

    /**
     * The recorded difference stays as narrow as recorded: doctor calls the config unreadable exactly where it can't
     * be parsed (the lifecycle alias before 2.3.0, and the config captured as unparseable), from 1.5.0.
     */
    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("layouts")
    void doctorCallsTheConfigUnreadableOnlyWhereItCantBeParsed(String version, String name, JsonObject layout) {
        boolean unreadable = false;
        for (JsonElement r : layout.getAsJsonArray("runs")) {
            if (r.getAsJsonObject().get("stdout").getAsString().contains("(" + UNREADABLE + ")")) unreadable = true;
        }
        boolean unparseable = name.startsWith("unparseable-")
                || name.startsWith("beside-lifecycle-") && FixtureVersions.compare(version, "2.3.0") < 0;
        assertEquals(unparseable && FixtureVersions.compare(version, "1.5.0") >= 0, unreadable, version + " " + name);
    }
}

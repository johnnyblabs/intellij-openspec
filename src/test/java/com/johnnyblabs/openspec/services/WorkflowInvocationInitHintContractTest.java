package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.util.FixtureVersions;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Contract test: what a real {@code openspec init --tools <tool>} printed as its start hint, per tool and delivery
 * ({@code fixtures/cli/<version>/init-hints/}, by {@code scripts/capture-init-hints.py}). Before 1.7 every tool gets the
 * same fixed line, which the plugin deliberately doesn't follow (docs/cli-parity.md); from 1.7 each tool's line is the
 * invocation {@code workflow-invocations.json} records for it, so the matrix the plugin is tested against is what init
 * really tells the user.
 */
@CliFixtureSuite
class WorkflowInvocationInitHintContractTest {

    private static final Path CLI = Path.of("src/test/resources/fixtures/cli");
    static final Map<String, Set<String>> TOOLS = Map.of(
            "1.3.0", Set.of("claude", "cursor", "opencode", "amazon-q", "windsurf", "codex"),
            "1.6.0", Set.of("claude", "cursor", "opencode", "amazon-q", "windsurf", "codex", "kimi"),
            "1.7.0", Set.of("claude", "cursor", "opencode", "amazon-q", "devin", "codex", "kimi"),
            "1.14.0", Set.of("rovodev", "codeassistant", "gsd"),
            "2.0.0", Set.of("claude", "cursor", "opencode", "devin", "codex", "kimi"));
    private static final String FIXED = "Start your first change: /opsx:propose \"your idea\"";

    private static List<String> deliveries(String version) {
        return version.startsWith("2.") ? List.of("skills") : List.of("both", "skills", "commands");
    }

    private static String hint(String version, String tool, String delivery) throws IOException {
        return Files.readString(CLI.resolve(version).resolve("init-hints").resolve(tool + "-" + delivery + ".txt"))
                .lines().filter(l -> l.startsWith("hint: ")).findFirst().orElseThrow().substring("hint: ".length());
    }

    /** Every release that captured init hints. */
    static final List<String> RELEASES = FixtureVersions.versionsWith("init-hints", TOOLS.keySet());

    @Test
    void everyCapturedReleaseHasARow() {
        assertEquals(new TreeSet<>(RELEASES), new TreeSet<>(TOOLS.keySet()), "add a TOOLS row for each captured release");
    }

    @Test
    void theCapturesAreExactlyTheMatrix() throws IOException {
        for (var e : TOOLS.entrySet()) {
            Set<String> found = new TreeSet<>();
            try (Stream<Path> files = Files.list(CLI.resolve(e.getKey()).resolve("init-hints"))) {
                files.forEach(p -> found.add(p.getFileName().toString()));
            }
            Set<String> expected = new TreeSet<>();
            for (String t : e.getValue()) for (String d : deliveries(e.getKey())) expected.add(t + "-" + d + ".txt");
            assertEquals(expected, found, e.getKey());
        }
    }

    @Test
    void before17EveryToolAndDeliveryGetsTheSameFixedLine() throws IOException {
        for (String v : FixtureVersions.below(RELEASES, "1.7.0")) {
            for (String tool : TOOLS.get(v)) {
                for (String d : deliveries(v)) assertEquals(FIXED, hint(v, tool, d), v + " " + tool + "/" + d);
            }
        }
    }

    /** The propose invocation upstream's matrix records for the tool and delivery, or {@code null} for none. */
    private static String matrixInvocation(String version, String tool, String delivery) throws IOException {
        Path matrix = CLI.resolve(version).resolve("workflow-invocations.json");
        for (JsonElement el : JsonParser.parseString(Files.readString(matrix)).getAsJsonObject().getAsJsonArray("rows")) {
            JsonObject row = el.getAsJsonObject();
            if (row.get("workflow").getAsString().equals("propose") && row.get("tool").getAsString().equals(tool)
                    && row.get("delivery").getAsString().equals(delivery)) {
                return row.get("invocation").isJsonNull() ? null : row.get("invocation").getAsString();
            }
        }
        throw new AssertionError(version + ": no propose row for " + tool + "/" + delivery);
    }

    @TestFactory
    Stream<DynamicTest> from17EachToolsPrintedLineIsTheMatrixInvocation() {
        return FixtureVersions.atLeast(RELEASES, "1.7.0").stream().flatMap(v -> TOOLS.get(v).stream().sorted()
                .flatMap(tool -> deliveries(v).stream().map(d -> DynamicTest.dynamicTest(v + " " + tool + "/" + d, () -> {
                    String hint = hint(v, tool, d);
                    String invocation = matrixInvocation(v, tool, d);
                    if (invocation == null) {
                        assertTrue(hint.startsWith("(none)"), "the matrix has no invocation, so init printed none: " + hint);
                        return;
                    }
                    assertTrue(hint.contains(invocation), "printed: " + hint + "\nmatrix: " + invocation);
                }))));
    }
}

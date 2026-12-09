package com.johnnyblabs.openspec.util;

import com.johnnyblabs.openspec.CliFixtureSuite;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Where Validate points a lifecycle config problem: {@link ConfigYaml#lifecycleKeyLine} on the 2.3.0 lifecycle
 * captures' own {@code config.yaml}. The CLI reports no line for the {@code lifecycle} config item, so the expected
 * lines are the plugin's choice and are typed here; each is guarded against the fixture, so a re-capture that moves
 * the key fails here rather than passing on a stale number.
 */
@CliFixtureSuite
class LifecycleKeyLineContractTest {

    /** Case -> the line of its first top-level {@code lifecycle} key, or 0 for none. */
    private static final Map<String, Integer> LINES = new TreeMap<>(Map.ofEntries(
            Map.entry("unknown-hook", 4),
            Map.entry("quoted-key", 4),
            Map.entry("explicit-key", 4),
            Map.entry("tagged-key", 4),
            Map.entry("flow-root", 1),
            Map.entry("bom", 4),
            Map.entry("lifecycle-first", 1),
            Map.entry("duplicate-lifecycle-key", 4), // the first of two
            Map.entry("complex-key-before-block", 6),
            Map.entry("doc-end", 4),
            Map.entry("null-block", 4),
            Map.entry("value-named-lifecycle", 5), // the key, not the value `lifecycle` on the line before
            Map.entry("anchored-root", 5), // the key, not the anchored root mapping on line 1
            Map.entry("unconfigured", 0),
            Map.entry("alias-key", 0))); // an alias key isn't the block

    private static String config(String name) {
        return CliFixtures.text("2.3.0/lifecycle/" + name + "/config.yaml");
    }

    @Test
    void theLineIsTheFirstTopLevelLifecycleKey() {
        LINES.forEach((name, line) -> assertEquals(line, ConfigYaml.lifecycleKeyLine(config(name)), name));
    }

    @Test
    void eachExpectedLineHoldsTheKeyInTheFixture() {
        LINES.forEach((name, line) -> {
            String[] lines = config(name).split("\n", -1);
            if (line == 0) {
                assertFalse(java.util.Arrays.stream(lines).anyMatch(l -> l.matches("^\\W?\"?lifecycle\"?\\s*:.*")),
                        name + ": no line starts with a plain lifecycle key");
            } else {
                assertTrue(lines[line - 1].contains("lifecycle"), name + ": line " + line + " is '" + lines[line - 1] + "'");
            }
        });
    }
}

package com.johnnyblabs.openspec.actions;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.intellij.openapi.util.text.StringUtil;
import com.johnnyblabs.openspec.util.ApplyState;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.LifecycleActions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The all-done notice against OpenSpec 2.3.0's own {@code instructions apply --json}, captured for every lifecycle config
 * in {@code fixtures/cli/2.3.0/lifecycle/}: a config the CLI refuses carries {@code lifecycleError} beside
 * {@code state: all_done}, which the apply workflow reports before it stops. The same config's
 * {@code lifecycle actions --json} is a second oracle for the issues and the fix.
 */
class ApplyGateContractTest {

    private static final Path LIFECYCLE = Path.of("src/test/resources/fixtures/cli/2.3.0/lifecycle");

    /** Every captured config the CLI refuses; a new capture of one must be added here, so none is skipped silently. */
    private static final TreeSet<String> INVALID = new TreeSet<>(List.of(
            "alias-block-first", "alias-bomb-in-block", "alias-in-block-to-anchor-outside", "alias-outside-block",
            "anchored-root", "bad-action-id", "bad-custom-hook", "bad-mode", "bom", "complex-key-before-block",
            "complex-key-valued-lifecycle", "doc-end", "duplicate-action-id", "duplicate-key-in-block",
            "duplicate-lifecycle-key", "duplicate-trigger", "empty-instructions", "explicit-key", "flow-root",
            "lifecycle-first", "many-problems", "missing-action", "multiple-documents", "multiple-documents-clean",
            "not-a-mapping", "policy-key", "quoted-key", "syntax-error-in-block", "tab-indent-in-block", "tagged-key",
            "two-blocks-one-broken", "unknown-hook", "unknown-key", "unknown-tag-in-block", "unresolved-alias",
            "value-named-lifecycle"));

    private static ApplyState applyState(String base) {
        return ApplyState.read(new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(base + ".exit").strip()),
                CliFixtures.text(base + ".json"), ""));
    }

    private static List<String> cases() throws IOException {
        try (Stream<Path> dirs = Files.list(LIFECYCLE)) {
            return dirs.filter(d -> Files.isRegularFile(d.resolve("instructions-apply.json")))
                    .map(d -> d.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void everyConfigTheCliRefusesWarnsWithItsMessageIssuesAndFix() throws IOException {
        TreeSet<String> withError = new TreeSet<>();
        for (String name : cases()) {
            String base = "2.3.0/lifecycle/" + name + "/instructions-apply";
            JsonObject oracle = JsonParser.parseString(CliFixtures.text(base + ".json")).getAsJsonObject();
            assertEquals("all_done", oracle.get("state").getAsString(), name);
            if (!oracle.has("lifecycleError")) continue;
            withError.add(name);
            ApplyState state = applyState(base);
            assertNotNull(state, name);
            String message = ApplyGate.allDoneMessage("demo", state);

            JsonObject error = oracle.getAsJsonObject("lifecycleError");
            assertTrue(message.startsWith("\"demo\": All tracked tasks are complete. Review or verify the change as "
                    + "appropriate before archiving.<br><br>"), name + ": " + message);
            assertTrue(message.contains(StringUtil.escapeXmlEntities(error.get("message").getAsString())
                    + " Your agent's OpenSpec 2.3 create, apply and archive workflows stop until it's fixed."), name);

            // The second oracle: lifecycle actions --json reports the same problems for the same config.
            String actionsBase = "2.3.0/lifecycle/" + name + "/lifecycle-actions";
            LifecycleActions.Invalid invalid = assertInstanceOf(LifecycleActions.Invalid.class, LifecycleActions.read(
                    new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(actionsBase + ".exit").strip()),
                            CliFixtures.text(actionsBase + ".json"), "")), name);
            List<String> issues = strings(error.getAsJsonArray("issues"));
            assertEquals(invalid.messages(), issues, name);
            assertEquals(invalid.fix(), error.get("fix").getAsString(), name);

            int at = 0;
            for (String issue : issues.subList(0, Math.min(ApplyGate.MAX_ISSUES, issues.size()))) {
                int found = message.indexOf("<br>• " + StringUtil.escapeXmlEntities(issue), at);
                assertTrue(found > at, name + ": issue in order: " + issue);
                at = found;
            }
            if (issues.size() > ApplyGate.MAX_ISSUES) {
                assertTrue(message.contains("<br>and " + (issues.size() - ApplyGate.MAX_ISSUES) + " more<br>"), name);
                assertFalse(message.contains(StringUtil.escapeXmlEntities(issues.get(ApplyGate.MAX_ISSUES))), name);
            }
            assertTrue(message.endsWith("<br>Fix: " + StringUtil.escapeXmlEntities(error.get("fix").getAsString())),
                    name + ": " + message);
        }
        assertEquals(INVALID, withError, "the captured configs the CLI refuses");
    }

    @Test
    void aConfigTheCliAcceptsKeepsThePlainNotice() throws IOException {
        int valid = 0;
        for (String name : cases()) {
            if (INVALID.contains(name)) continue;
            valid++;
            assertEquals("\"demo\": All tracked tasks are complete. Review or verify the change as appropriate before "
                    + "archiving.", ApplyGate.allDoneMessage("demo", applyState("2.3.0/lifecycle/" + name
                    + "/instructions-apply")), name);
        }
        assertTrue(valid >= 20, "valid cases replayed: " + valid);
    }

    @Test
    void releasesBefore2_3HaveNoLifecycleErrorAndUseTheirOwnInstruction() {
        // 2.2.0 reads the same refused config as plain: it has no lifecycle concept.
        assertEquals("\"demo\": All tracked tasks are complete. Review or verify the change as appropriate before "
                + "archiving.", ApplyGate.allDoneMessage("demo", applyState("2.2.0/lifecycle/bad-mode/instructions-apply")));
        assertEquals("\"demo\": All tasks are complete! This change is ready to be archived. Consider running tests and "
                        + "reviewing the changes before archiving.",
                ApplyGate.allDoneMessage("demo", applyState("1.3.0/lifecycle-apply/all-done/instructions-apply")));
    }

    @Test
    void withNoCliThePluginsWordingIsUsed() {
        assertEquals("\"demo\": All tasks complete. Review or verify it before archiving.",
                ApplyGate.allDoneMessage("demo", ApplyState.fromTasks("- [x] 1.1 Done\n")));
    }

    @Test
    void theClisTextIsEscaped() {
        ApplyState state = new ApplyState(ApplyState.State.ALL_DONE, 1, 1, List.of(), "Done <b>now</b>",
                new ApplyState.LifecycleError("Bad <config>", List.of("a & b"), "Fix <it>"));
        String message = ApplyGate.allDoneMessage("demo", state);
        assertFalse(message.contains("<b>") || message.contains("<config>") || message.contains("<it>"), message);
        assertTrue(ApplyGate.allDoneMessage("a<b>", state).startsWith("\"a&lt;b&gt;\": "));
        assertTrue(message.contains("Done &lt;b&gt;now&lt;/b&gt;") && message.contains("a &amp; b"), message);
    }

    /**
     * The plugin's own robustness, not the CLI's shape (every captured error has a message, string issues and a fix):
     * a partial {@code lifecycleError} still gives a readable warning.
     */
    @Test
    void aPartialLifecycleErrorStillReads() {
        ApplyState state = ApplyState.read(new CliRunner.CliResult(0,
                "{\"state\":\"all_done\",\"lifecycleError\":{\"issues\":[\"one\",7,{\"x\":1}]}}", ""));
        assertNotNull(state);
        assertEquals(new ApplyState.LifecycleError("Invalid lifecycle config.", List.of("one"), null), state.lifecycleError());
        String message = ApplyGate.allDoneMessage("demo", state);
        assertTrue(message.endsWith("<br><br>Invalid lifecycle config. Your agent's OpenSpec 2.3 create, apply and archive "
                + "workflows stop until it's fixed.<br>\u2022 one"), message);
    }

    private static List<String> strings(JsonArray array) {
        List<String> out = new ArrayList<>();
        for (JsonElement e : array) out.add(e.getAsString());
        return out;
    }
}

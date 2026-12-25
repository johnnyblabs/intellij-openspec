package com.johnnyblabs.openspec.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The CLI's refusal and error line, from the shapes its runs give (captured forms in {@code ApplyAnswerContractTest}). */
class CliRefusalTest {

    private static CliRunner.CliResult run(int exit, String stdout, String stderr) {
        return new CliRunner.CliResult(exit, stdout, stderr);
    }

    @Test
    void theEnvelopeIsARefusal() {
        String envelope = "{\"status\":[{\"severity\":\"error\",\"code\":\"change_error\",\"message\":\"Bad schema\","
                + "\"fix\":\"Fix it.\"}]}";
        assertEquals("Bad schema Fix it.", CliRefusal.of(run(1, envelope, "")));
    }

    @Test
    void theOwnErrorLineWithANonZeroExitIsARefusal() {
        assertEquals("EISDIR: read\nmore", CliRefusal.of(run(1, "", "\u001b[31m✖ Error: EISDIR: read\u001b[0m\nmore\n")));
        assertEquals("no unicode", CliRefusal.of(run(1, "", "× Error: no unicode")));
        assertNull(CliRefusal.of(run(0, "", "✖ Error: but exit 0")), "only with a non-zero exit");
        assertNull(CliRefusal.ownError("✖ Error:   "), "an empty message");
        assertNull(CliRefusal.ownError(null));
    }

    @Test
    void aCrashIsNoRefusalButHasAnErrorLine() {
        CliRunner.CliResult crash = run(1, "", "update available\nTypeError: x is undefined\n    at y");
        assertNull(CliRefusal.of(crash));
        assertEquals("TypeError: x is undefined", CliRefusal.errorLine(crash.stderr()));
        assertNull(CliRefusal.errorLine("update available"));
        assertNull(CliRefusal.errorLine(null));
    }
}

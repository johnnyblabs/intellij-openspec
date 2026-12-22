package com.johnnyblabs.openspec.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link ChangeNames} against every {@code openspec new change <name>} the capture ran
 * ({@code fixtures/cli/<v>/new-change-names/cases.json}, {@code scripts/capture-new-change-names.py}): a name the
 * release accepts and creates has no problem, and a refused one gets the release's own message, read from its
 * {@code ✖ Error:} line. A name starting with {@code -} passed as is is refused by the argument parser, before the
 * check; after {@code --} it reaches the check, and that run is the oracle.
 */
@CliFixtureSuite
class ChangeNamesContractTest {

    /** Both sides of the release that changed the check, and the newest. */
    private static final List<String> RELEASES = FixtureVersions.versionsWith("new-change-names", List.of("1.6.0", "1.7.0"));
    private static final Pattern ERROR = Pattern.compile("(?m)^✖ Error: (.*)$");
    private static final Pattern UNKNOWN_OPTION = Pattern.compile("(?m)^error: unknown option '");

    private static List<JsonObject> rows(String release) throws IOException {
        JsonObject capture = JsonParser.parseString(Files.readString(
                FixtureVersions.CLI.resolve(release).resolve("new-change-names/cases.json"))).getAsJsonObject();
        assertEquals(release, capture.get("cliVersion").getAsString());
        List<JsonObject> out = new ArrayList<>();
        for (JsonElement e : capture.getAsJsonArray("names")) out.add(e.getAsJsonObject());
        return out;
    }

    private static List<String> args(JsonObject row) {
        List<String> out = new ArrayList<>();
        row.getAsJsonArray("args").forEach(a -> out.add(a.getAsString()));
        return out;
    }

    @Test
    void everyCapturedNameIsJudgedAsItsReleaseJudgedIt() throws IOException {
        List<String> wrong = new ArrayList<>();
        int judged = 0;
        int parserRefusals = 0;
        for (String release : RELEASES) {
            for (JsonObject row : rows(release)) {
                String name = row.get("name").getAsString();
                String at = release + " " + args(row);
                String stderr = row.get("stderr").getAsString();
                List<String> created = new ArrayList<>();
                row.getAsJsonArray("created").forEach(c -> created.add(c.getAsString()));
                if (UNKNOWN_OPTION.matcher(stderr).find()) {
                    // Refused by the argument parser before the check; the check itself refuses it too.
                    assertNotEquals(0, row.get("exit").getAsInt(), at);
                    assertNotNull(ChangeNames.problem(name, release), at);
                    parserRefusals++;
                    continue;
                }
                String problem = ChangeNames.problem(name, release);
                if (row.get("exit").getAsInt() == 0) {
                    assertEquals(List.of(name), created, at + ": the accepted name is created as is");
                    if (problem != null) wrong.add(at + ": accepted, plugin says " + problem);
                } else {
                    assertEquals(List.of(), created, at + ": a refused name creates nothing");
                    Matcher m = ERROR.matcher(stderr);
                    assertTrue(m.find(), at + ": " + stderr);
                    if (!m.group(1).equals(problem)) wrong.add(at + ": CLI says " + m.group(1) + ", plugin says " + problem);
                }
                judged++;
            }
        }
        assertEquals(List.of(), wrong, String.join("\n", wrong));
        assertTrue(RELEASES.size() >= 9, "releases: " + RELEASES);
        assertEquals(RELEASES.size() * 2, parserRefusals, "-add and -Add, as typed, on every release");
        assertTrue(judged >= RELEASES.size() * 30, "judged " + judged);
    }

    /** The cases hold what they are meant to, so a re-capture that loses one can't pass on nothing. */
    @Test
    void theCapturesHoldEachRule() throws IOException {
        Set<String> names = new TreeSet<>();
        for (JsonObject row : rows(RELEASES.getLast())) names.add(row.get("name").getAsString());
        assertTrue(names.containsAll(List.of("Add Auth", "add_auth", "add--auth", "add-", "-add", "café", "2fa-login",
                "add\u00a0auth", "add\u2028auth", "a".repeat(199) + "\uD83D\uDE00")), names.toString());
        Set<Integer> exits16 = new TreeSet<>();
        Set<Integer> exits17 = new TreeSet<>();
        for (JsonObject row : rows("1.6.0")) if (row.get("name").getAsString().equals("2fa-login")) exits16.add(row.get("exit").getAsInt());
        for (JsonObject row : rows("1.7.0")) if (row.get("name").getAsString().equals("2fa-login")) exits17.add(row.get("exit").getAsInt());
        assertEquals(Set.of(1), exits16, "1.6.0 refuses a leading digit");
        assertEquals(Set.of(0), exits17, "1.7.0 accepts it");
        String tooLong = "a".repeat(199) + "\uD83D\uDE00";
        assertEquals(201, tooLong.length(), "UTF-16 units, as JavaScript counts");
        assertEquals("Change name is too long (200 characters max)", ChangeNames.problem(tooLong, "1.7.0"));
        assertEquals("Change name can only contain lowercase letters, numbers, and hyphens", ChangeNames.problem(tooLong, "1.6.0"));
    }

    /**
     * A CLI whose version can't be read: only what every release refuses is refused. A leading digit (refused before
     * 1.7.0) and more than 200 units (refused from it) are left to the CLI, which accepts one or the other.
     */
    @Test
    void anUnknownReleaseRefusesOnlyWhatEveryReleaseRefuses() {
        for (String unknown : java.util.Arrays.asList(null, "", "dev", "unknown")) {
            assertNull(ChangeNames.problem("2fa-login", unknown), unknown);
            assertNull(ChangeNames.problem("a".repeat(201), unknown), unknown);
            assertEquals("Change name must be lowercase (use kebab-case)", ChangeNames.problem("Add Auth", unknown), unknown);
            assertEquals("Change name cannot contain consecutive hyphens", ChangeNames.problem("add--auth", unknown), unknown);
        }
        assertEquals("Change name cannot be empty", ChangeNames.problem("", "2.4.1"));
    }

    @Test
    void aDerivedNameIsQuotedWithAPromptToTypeOne() {
        assertNull(ChangeNames.problem("add-auth", true, "2.4.1"));
        assertEquals("Change name must start with a letter", ChangeNames.problem("2fa", false, "1.6.0"));
        assertEquals("The name derived from your description, \"2fa\", isn't valid: Change name must start with a letter. "
                + "Type a name.", ChangeNames.problem("2fa", true, "1.6.0"));
    }
}

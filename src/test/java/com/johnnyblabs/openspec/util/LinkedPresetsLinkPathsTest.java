package com.johnnyblabs.openspec.util;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link LinkedPresets#withAbsoluteLinkPaths}: a copied config's relative {@code path:} links made absolute as
 * {@code resolveFolder} resolves them from the project's config folder, every other byte kept, and the text left as
 * written wherever the CLI would refuse the list before resolving a folder.
 */
class LinkedPresetsLinkPathsTest {

    static final String SHA = "0123456789abcdef0123456789abcdef01234567";

    @TempDir
    Path tmp;

    Path configDir;
    /** {@code ../../team} from {@link #configDir}, as the rewrite should spell it. */
    String team;

    @BeforeEach
    void layOut() {
        configDir = tmp.resolve("project").resolve("openspec");
        team = LinkedPresets.doubleQuoted(tmp.resolve("team").toString());
    }

    String rewrite(String text) {
        return LinkedPresets.withAbsoluteLinkPaths(text, configDir);
    }

    /** The {@code path} of each link, as the CLI's parser reads the text. */
    static List<Object> paths(String text) {
        var map = (Map<?, ?>) ConfigYaml.load(text, true);
        return ((List<?>) map.get("presets")).stream().<Object>map(e -> ((Map<?, ?>) e).get("path")).toList();
    }

    @Test
    void aRelativeLinkBecomesTheFolderItNamesFromTheConfigsFolder() {
        String text = "schema: spec-driven\npresets:\n  - path: ../../team\n    use: [a]\n";
        String out = rewrite(text);
        assertEquals("schema: spec-driven\npresets:\n  - path: " + team + "\n    use: [a]\n", out);
        assertEquals(List.of(tmp.resolve("team").toString()), paths(out));
    }

    @Test
    void backslashesReadAsSlashes() {
        assertEquals("presets:\n  - path: " + team + "\n    use: [a]\n",
                rewrite("presets:\n  - path: '..\\..\\team'\n    use: [a]\n"));
    }

    @Test
    void everyLinkIsRewrittenAndAPathDownIntoTheConfigFolderToo() {
        String text = "presets:\n  - path: ../../team\n    use: [a]\n  - path: shared\n    use: [b]\n";
        String inside = LinkedPresets.doubleQuoted(configDir.resolve("shared").toString());
        assertEquals("presets:\n  - path: " + team + "\n    use: [a]\n  - path: " + inside + "\n    use: [b]\n", rewrite(text));
    }

    @Test
    void absolutePathsOfEitherPlatformStayAsWritten() {
        for (String path : List.of("/srv/team", "'C:\\team'", "'C:/team'", "'\\team'")) {
            String text = "presets:\n  - path: " + path + "\n    use: [a]\n";
            assertEquals(text, rewrite(text), path);
        }
    }

    @Test
    void aRepoLinkStaysAsWritten() {
        String text = "presets:\n  - repo: https://example.com/team.git\n    sha: " + SHA + "\n    use: [a]\n";
        assertEquals(text, rewrite(text));
    }

    @Test
    void aListTheCliRefusesStaysAsWritten() {
        for (String text : List.of(
                "presets:\n  - path: ../../team\n    use: [a]\n  - path: ../../other\n    use: [a]\n", // name conflict
                "presets:\n  - path: ../../team\n    use: [a]\n  - path: ~/x\n    use: [b]\n", // a tilde path
                "presets:\n  - path: ../../team\n    use: [a]\n  - path: 5\n    use: [b]\n", // not text
                "presets:\n  - path: ''\n    use: [a]\n",
                "presets:\n  - path: ../../team\n    repo: https://example.com/x.git\n    use: [a]\n",
                "presets:\n  - path: ../../team\n    use: [Bad]\n",
                "presets:\n  - path: ../../team\n    use: [a]\n    extra: 1\n",
                "presets: ../../team\n")) {
            assertEquals(text, rewrite(text), text);
        }
    }

    @Test
    void textWithoutLinksOrThatDoesntParseStaysAsWritten() {
        for (String text : List.of("schema: spec-driven\n", "presets:\n", "presets: []\n", "presets: [\n",
                "presets:\n  - path: ../../team\n    use: [a]\npresets: []\n", // duplicate key
                "presets:\n  - path: ../../team\n    use: [a]\n---\nschema: x\n", "- a\n- b\n", "")) {
            assertEquals(text, rewrite(text), text);
        }
    }

    @Test
    void commentsOtherKeysAndLineEndsAreKept() {
        String text = "# the team's links\r\nschema: spec-driven   # mine\r\npresets:\r\n  - path: ../../team  # beside us\r\n"
                + "    use: [a]\r\ncontext: |\r\n  Hello\r\n";
        assertEquals(text.replace("../../team", team), rewrite(text));
    }

    @Test
    void anEarlierCommentWithCharactersBeyondTheBasicPlaneDoesntShiftTheValue() {
        String text = "# links 🎉🎉 for the team\npresets:\n  - path: ../../team\n    use: [a]\n";
        assertEquals(text.replace("../../team", team), rewrite(text));
    }

    @Test
    void aByteOrderMarkIsKept() {
        String text = "\uFEFFpresets:\n  - path: ../../team\n    use: [a]\n";
        assertEquals(text.replace("../../team", team), rewrite(text));
    }

    @Test
    void quotedValuesAreReplacedWholeWithTheirQuotes() {
        assertEquals("presets:\n  - path: " + team + "\n    use: [a]\n", rewrite("presets:\n  - path: '../../team'\n    use: [a]\n"));
        assertEquals("presets:\n  - path: " + team + "\n    use: [a]\n", rewrite("presets:\n  - path: \"../../te\\x61m\"\n    use: [a]\n"));
    }

    @Test
    void aBlockValueKeepsTheNextKeyOnItsOwnLine() {
        String out = rewrite("presets:\n  - path: |-\n      ../../team\n    use: [a]\n");
        assertEquals("presets:\n  - path: " + team + "\n    use: [a]\n", out);
    }

    @Test
    void aFlowListIsRewrittenInPlace() {
        String out = rewrite("presets: [{path: ../../team, use: [a]}]\n");
        assertEquals("presets: [{path: " + team + ", use: [a]}]\n", out);
        assertEquals(List.of(tmp.resolve("team").toString()), paths(out));
    }

    @Test
    void aTaggedValueLosesItsTagWithTheOldText() {
        assertEquals("presets:\n  - path: " + team + "\n    use: [a]\n", rewrite("presets:\n  - path: !!str ../../team\n    use: [a]\n"));
    }

    @Test
    void anAnchoredValueKeepsItsAnchorAndItsAliasesNameTheSameFolder() {
        String text = "presets:\n  - path: &p ../../team\n    use: [a]\n  - path: *p\n    use: [b]\n";
        String out = rewrite(text);
        assertEquals("presets:\n  - path: &p " + team + "\n    use: [a]\n  - path: *p\n    use: [b]\n", out);
        assertEquals(List.of(tmp.resolve("team").toString(), tmp.resolve("team").toString()), paths(out));
    }

    @Test
    void aLinkGivenByAliasRewritesTheValueItNames() {
        String text = "base: &p ../../team\npresets:\n  - path: *p\n    use: [a]\n";
        String out = rewrite(text);
        assertEquals("base: &p " + team + "\npresets:\n  - path: *p\n    use: [a]\n", out);
        assertEquals(List.of(tmp.resolve("team").toString()), paths(out));
    }

    @Test
    void valuesAreReplacedByWhereTheyAreInTheTextNotByLinkOrder() {
        String text = "base: &p ../../team\npresets:\n  - path: ../../other\n    use: [a]\n  - path: *p\n    use: [b]\n";
        String other = LinkedPresets.doubleQuoted(tmp.resolve("other").toString());
        assertEquals("base: &p " + team + "\npresets:\n  - path: " + other + "\n    use: [a]\n  - path: *p\n    use: [b]\n",
                rewrite(text));
    }

    @Test
    void anAliasNamesTheNearestEarlierAnchor() {
        String text = "a: &p ../../old\nb: &p ../../team\npresets:\n  - path: *p\n    use: [a]\n";
        assertEquals("a: &p ../../old\nb: &p " + team + "\npresets:\n  - path: *p\n    use: [a]\n", rewrite(text));
    }

    @Test
    void theValueIsUsedAsWrittenNotTrimmed() {
        Assumptions.assumeFalse(System.getProperty("os.name").startsWith("Windows"), "Windows paths can't end in a space");
        String out = rewrite("presets:\n  - path: '../../team '\n    use: [a]\n");
        assertEquals(List.of(tmp.resolve("team ").toString()), paths(out));
    }

    @Test
    void lineSeparatorsAndOtherInvisibleCharactersReadBackAsWritten() {
        String odd = "a\u0085b\u2028c\u2029d\u007fe\uFEFFf\u0001g";
        assertEquals(List.of(odd), paths("presets:\n  - path: " + LinkedPresets.doubleQuoted(odd) + "\n    use: [a]\n"));
        assertFalse(LinkedPresets.doubleQuoted(odd).chars().anyMatch(c -> c == 0x85 || c == 0x2028 || c == 0x2029
                || c == 0x7f || c == 0xFEFF || c == 1), "each is escaped");
    }

    @Test
    void aDoubleQuotedValueEscapesWhatYamlWouldRead() {
        assertEquals("\"C:\\\\a\\\"b\\u0009c\"", LinkedPresets.doubleQuoted("C:\\a\"b\tc"));
        String text = "presets:\n  - path: " + LinkedPresets.doubleQuoted("C:\\Users\\x \"q\"\t") + "\n    use: [a]\n";
        assertEquals(List.of("C:\\Users\\x \"q\"\t"), paths(text));
    }
}

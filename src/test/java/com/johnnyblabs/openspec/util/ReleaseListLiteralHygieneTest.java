package com.johnnyblabs.openspec.util;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A test that replays captured CLI releases reads them from the captures ({@link FixtureVersions}), so a newly captured
 * release joins every replay without anyone editing a list. A hand-written list of releases would leave the new capture
 * out while the test stays green.
 * <p>
 * A literal holding two or more versions is allowed only as the {@code required} floor of a lookup (a direct argument
 * of {@code versionsWith}, {@code versionsUnder} or {@code containsAll}, or a constant used only there), or in
 * {@link #EXEMPT} with the reason it must name its releases.
 */
class ReleaseListLiteralHygieneTest {

    static final Path TESTS = Path.of("src/test/java");

    /**
     * Literals that must name their releases, keyed {@code SimpleClassName|versions} ({@code SimpleClassName|*} for a
     * whole class), with the reason.
     */
    static final Map<String, String> EXEMPT = Map.ofEntries(
            Map.entry("FixtureVersionsTest|*", "the lookups' own tests: version samples, not captures"),
            Map.entry("CliVersionAtLeastTest|*", "version-comparison samples, not captures"),
            Map.entry("VersionSupportTest|*", "config-format version samples, not captures"),
            Map.entry("CliDetectionServiceTest|1.15.0,1.16.0", "the standalone binary was captured on these two only"),
            Map.entry("CliCommandsTest|1.3.0,1.17.0,2.0.0", "flag-gating samples on each side of --scope, not captures"),
            Map.entry("CliCommandsTest|2.1.0,2.1.1,2.2.0,2.3.0,2.4.0,2.4.1", "flag-gating samples from 2.1.0, not captures"),
            Map.entry("CliCommandsTest|1.3.0,2.0.0,2.1.0,2.3.0,2.4.0,2.4.1",
                    "samples on each side of --scope: the environment-only init never passes it, not captures"),
            Map.entry("InitRecordsContractTest|2.4.0,2.4.1",
                    "the floor for versionsWith: init-records exists only where init records the choice (2.4.1) and the release before"),
            Map.entry("CliCommandsTest|2.0.0,2.1.0,2.1.1,2.2.0,2.3.0", "flag-gating samples across 2.x, not captures"),
            Map.entry("UpdatePreviewServiceTest|1.14.3,1.14.99,1.3.0", "version-gate samples (1.14.99 was never released)"),
            Map.entry("UpdatePreviewServiceTest|1.15.0,1.15.2,1.16.0,2.0.0", "version-gate samples, not captures"),
            Map.entry("RenamedVerdictContractTest|1.14.3,1.3.0", "the two generations the class pins as its references"),
            Map.entry("LegacyCleanupDialogTest|2.1.0,2.1.1,2.2.0,2.3.0", "gate samples over one 1.14.3 capture"),
            Map.entry("WorkflowProfileServiceTest|1.6.0,1.9.0,1.15.0,2.0.0", "profile-gate samples, not captures"),
            Map.entry("SkillToolListReleaseContractTest|1.3.0,1.7.0", "releases before the tool list existed: no capture to read"),
            Map.entry("AiToolServiceBehaviourTest|2.0.0,2.1.1,2.2.0,2.3.0", "samples over one fixed layout, not captures"),
            Map.entry("ProjectSkillsScopeContractTest|2.0.0,1.17.0", "the releases before init had a scope: samples"),
            Map.entry("SkillLookupContractTest|2.1.0,2.1.1", "pins that 2.1.x's tool detection is 2.2.0's file"),
            Map.entry("ArchiveRulesContractTest|1.3.1,1.4.1,1.5.0,1.6.0,1.7.0,1.8.0,1.14.3",
                    "1.x: one release on each side of each archive-rule change, not every capture"),
            Map.entry("CoordinationServiceWindowTest|1.3.0,1.3.9", "version-gate samples, not captures"),
            Map.entry("CoordinationServiceWindowTest|1.4.0,1.4.9", "version-gate samples, not captures"),
            Map.entry("CoordinationServiceWindowTest|1.5.0,1.6.0", "version-gate samples, not captures"),
            Map.entry("FailedInitNoticeContractTest|2.0.0,2.1.1,2.2.0,1.17.0", "releases the 2.1.0-only hint must skip: samples"),
            Map.entry("LegacyCleanupDialogTest|2.0.0,1.17.0", "releases before the 2.1 prompt: gate samples"),
            Map.entry("StoreRootContractTest|1.5.0,1.6.0,1.7.0,1.13.0,1.13.1,2.1.1,2.2.0,2.3.0,2.4.0,2.4.1",
                    "the required floor, checked one release at a time"),
            Map.entry("HelpSweepContractTest|1.3.1,1.4.1,1.5.0,1.6.0,1.7.0,1.8.0,1.9.0,1.10.0,1.11.0,1.12.0,1.13.2,1.14.3,1.15.0,"
                    + "1.16.1,1.17.0,2.0.0,2.1.0,2.1.1,2.2.0,2.3.0,2.4.0,2.4.1", "the required floor, also named in its failure message"),
            Map.entry("ValidatorVerdictVersionStabilityTest|1.6.0,1.7.0,1.8.0,1.9.0,1.10.0,1.11.0,1.12.0,1.13.2,1.14.3,1.15.0,"
                    + "1.16.0,1.16.1,1.17.0,2.0.0,2.1.0,2.1.1,2.2.0,2.3.0,2.4.0,2.4.1", "the required floor, also named in its failure message"),
            Map.entry("ExplorePathsContractTest|1.3.0,1.4.0,1.6.0,1.7.0,1.8.0,1.9.0,1.10.0,1.11.0,1.12.0,1.13.1,1.13.2,1.14.0,1.14.3,"
                    + "1.15.0,1.16.0,1.16.1,1.17.0,2.0.0,2.1.0,2.1.1,2.2.0,2.3.0,2.4.0,2.4.1", "the required floor of its lookup, compared with it"));

    private static final Pattern SITE = Pattern.compile(
            "(?<![\\w.])(?:java\\.util\\.)?(?:List|Set|Stream)\\.of\\(|(?<![\\w.])(?:java\\.util\\.)?Arrays\\.asList\\("
                    + "|new String\\[]\\s*\\{|@ValueSource\\(\\s*strings\\s*=\\s*\\{");
    private static final Pattern VERSION = Pattern.compile("\"(\\d+\\.\\d+\\.\\d+)\"");
    private static final Set<String> FLOOR_CALLS = Set.of("versionsWith", "versionsUnder", "containsAll");

    record Site(String key, int line) {
    }

    /** The release-list literals in {@code source} that aren't a lookup's floor, as {@code Class|versions} keys. */
    static List<Site> sites(String className, String source) {
        String s = stripComments(source);
        List<Site> out = new ArrayList<>();
        boolean[] inLiteral = literalMask(s);
        Matcher m = SITE.matcher(s);
        while (m.find()) {
            if (inLiteral[m.start()]) continue;
            int open = m.end() - 1;
            int close = matching(s, open);
            if (close < 0) continue;
            List<String> versions = new ArrayList<>();
            Matcher v = VERSION.matcher(s.substring(open, close));
            while (v.find()) versions.add(v.group(1));
            if (new HashSet<>(versions).size() < 2) continue;
            if (isFloorCall(enclosingCall(s, m.start()))) continue;
            String constant = assignedTo(s, m.start());
            if (constant != null && usedOnlyAsFloor(s, constant)) continue;
            out.add(new Site(className + "|" + String.join(",", versions), lineOf(s, m.start())));
        }
        return out;
    }

    @Test
    void noTestLoopsOverAHandWrittenReleaseList() throws IOException {
        List<String> found = new ArrayList<>();
        for (Path f : javaFiles()) {
            for (Site site : sites(className(f), Files.readString(f))) {
                if (!exempt(site.key())) found.add(TESTS.relativize(f) + ":" + site.line() + " " + site.key());
            }
        }
        assertEquals(List.of(), found, "read the releases with FixtureVersions (the list as its required floor), "
                + "or add the literal to EXEMPT with the reason it must name its releases");
    }

    @Test
    void everyExemptionStillExists() throws IOException {
        Set<String> keys = new HashSet<>();
        for (Path f : javaFiles()) {
            for (Site site : sites(className(f), Files.readString(f))) {
                keys.add(site.key());
                keys.add(site.key().substring(0, site.key().indexOf('|')) + "|*");
            }
        }
        assertEquals(Set.of(), stale(EXEMPT.keySet(), keys), "stale exemptions: remove them");
    }

    /** The exemptions no site uses any more. */
    static Set<String> stale(Set<String> exempt, Set<String> siteKeys) {
        Set<String> out = new TreeSet<>(exempt);
        out.removeAll(siteKeys);
        return out;
    }

    @Test
    void anExemptionNoSiteUsesIsStale() {
        assertEquals(Set.of("A|1.0.0,2.0.0"), stale(Set.of("A|1.0.0,2.0.0", "B|*"), Set.of("B|1.0.0,1.1.0", "B|*")));
    }

    @Test
    void theScannerFlagsEveryShapeOfAHandWrittenList() {
        String flagged = """
                class A {
                    static final List<String> RELEASES = List.of("2.1.0", "2.2.0");
                    void a() { for (String v : RELEASES) run(v); }
                    void b() { for (String v : java.util.List.of("1.3.0", "1.4.0")) run(v); }
                    Stream<X> c() { return Stream.of("2.0.0", "2.1.0").map(this::t); }
                    void d() {
                        for (String v : List.of("1.6.0",
                                "1.7.0")) run(v);
                    }
                    void e() { for (String v : new String[]{"1.3.0", "1.5.0"}) run(v); }
                    @ParameterizedTest
                    @ValueSource(strings = {"1.17.0", "2.1.1"})
                    void f(String v) { run(v); }
                    char quote = '"'; String path = "C:\\\\"; String url = "http://x";
                    void g() { for (String v : List.of("2.0.0", "2.2.0")) run(v); }
                    String esc = "a\\"b"; void h() { for (String v : List.of("2.1.0", "2.3.0")) run(v); }
                }
                """;
        assertEquals(List.of("A|2.1.0,2.2.0", "A|1.3.0,1.4.0", "A|2.0.0,2.1.0", "A|1.6.0,1.7.0", "A|1.3.0,1.5.0",
                        "A|1.17.0,2.1.1", "A|2.0.0,2.2.0", "A|2.1.0,2.3.0"),
                sites("A", flagged).stream().map(Site::key).toList());
    }

    @Test
    void theScannerAllowsLookupFloorsAndSingleVersions() {
        String allowed = """
                class B {
                    static final Set<String> REQUIRED = Set.of("2.0.0", "2.1.0");
                    static final List<String> A = Captures.versionsWith("x", REQUIRED);
                    static final List<String> B2 = Captures.atLeast(Captures.versionsWith("y",
                            List.of("1.6.0", "1.7.0")), "1.6.0");
                    static final List<String> C = Captures.versionsUnder(ROOT, "archive-", List.of("2.1.0", "2.2.0"));
                    void d() { assertTrue(found.containsAll(List.of("2.2.0", "2.3.0"))); }
                    void e() { for (String v : List.of("2.3.0")) run(v); }
                    Object o = EnumSet.of("1.0.0", "2.0.0"); Object p = MyStream.of("1.0.0", "2.0.0");
                    String block = \"""
                        for (String v : List.of("9.8.0", "9.8.1")) a text block's content
                        \"""; String after = "x";
                    // for (String v : List.of("9.9.0", "9.9.1")) is a comment
                }
                """;
        assertEquals(List.of(), sites("B", allowed));
    }

    @Test
    void aConstantUsedOutsideAFloorIsFlagged() {
        String mixed = """
                class C {
                    static final Set<String> REQUIRED = Set.of("2.0.0", "2.1.0");
                    static final List<String> A = Captures.versionsWith("x", REQUIRED);
                    void loop() { for (String v : REQUIRED) run(v); }
                }
                """;
        assertEquals(List.of("C|2.0.0,2.1.0"), sites("C", mixed).stream().map(Site::key).toList());
    }

    private static boolean exempt(String key) {
        return EXEMPT.containsKey(key) || EXEMPT.containsKey(key.substring(0, key.indexOf('|')) + "|*");
    }

    private static boolean isFloorCall(String name) {
        return name != null && FLOOR_CALLS.contains(name);
    }

    /** The name of the call whose argument list holds {@code at}, or null at top level. */
    static String enclosingCall(String s, int at) {
        int depth = 0;
        for (int i = at - 1; i >= 0; i--) {
            char c = s.charAt(i);
            if (c == ')' || c == ']' || c == '}') depth++;
            else if (c == '(' || c == '[' || c == '{') {
                if (depth == 0) {
                    if (c != '(') return null;
                    int end = i;
                    int start = end;
                    while (start > 0 && Character.isJavaIdentifierPart(s.charAt(start - 1))) start--;
                    return s.substring(start, end);
                }
                depth--;
            } else if (c == ';' && depth == 0) {
                return null;
            }
        }
        return null;
    }

    /** The constant a site initialises ({@code NAME = List.of(...)}), or null. */
    private static String assignedTo(String s, int at) {
        Matcher m = Pattern.compile("(\\w+)\\s*=\\s*$").matcher(s.substring(Math.max(0, at - 120), at));
        return m.find() ? m.group(1) : null;
    }

    private static boolean usedOnlyAsFloor(String s, String constant) {
        Matcher use = Pattern.compile("\\b" + Pattern.quote(constant) + "\\b(?!\\s*=[^=])").matcher(s);
        int uses = 0;
        while (use.find()) {
            uses++;
            if (!isFloorCall(enclosingCall(s, use.start()))) return false;
        }
        return uses > 0;
    }

    private static int matching(String s, int open) {
        char o = s.charAt(open), c = o == '(' ? ')' : '}';
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            int literalEnd = literalEnd(s, i);
            if (literalEnd >= 0) {
                i = literalEnd - 1;
                continue;
            }
            char ch = s.charAt(i);
            if (ch == o) depth++;
            else if (ch == c && --depth == 0) return i;
        }
        return -1;
    }

    /**
     * Where the string, text block or char literal starting at {@code i} ends (the index after it), or -1 when none
     * starts there. Escapes are honoured; an unterminated literal runs to the end of the source.
     */
    static int literalEnd(String s, int i) {
        char c = s.charAt(i);
        if (c == '"' && s.startsWith("\"\"\"", i)) {
            int end = s.indexOf("\"\"\"", i + 3);
            while (end > 0 && escaped(s, end)) end = s.indexOf("\"\"\"", end + 1);
            return end < 0 ? s.length() : end + 3;
        }
        if (c != '"' && c != '\'') return -1;
        for (int k = i + 1; k < s.length(); k++) {
            char ch = s.charAt(k);
            if (ch == '\\') k++;
            else if (ch == c || ch == '\n') return k + 1;
        }
        return s.length();
    }

    /** Which characters of {@code s} sit inside a string, text block or char literal. */
    private static boolean[] literalMask(String s) {
        boolean[] mask = new boolean[s.length() + 1];
        for (int i = 0; i < s.length(); ) {
            int end = literalEnd(s, i);
            if (end < 0) {
                i++;
                continue;
            }
            for (int k = i; k < end; k++) mask[k] = true;
            i = end;
        }
        return mask;
    }

    /** Whether the character at {@code at} is preceded by an odd run of backslashes. */
    private static boolean escaped(String s, int at) {
        int n = 0;
        for (int k = at - 1; k >= 0 && s.charAt(k) == '\\'; k--) n++;
        return n % 2 == 1;
    }

    /** Comments become spaces, keeping offsets and line numbers. */
    static String stripComments(String s) {
        StringBuilder out = new StringBuilder(s);
        int i = 0;
        while (i < s.length()) {
            int literalEnd = literalEnd(s, i);
            if (literalEnd >= 0) {
                i = literalEnd;
            } else if (s.startsWith("//", i)) {
                int end = s.indexOf('\n', i);
                end = end < 0 ? s.length() : end;
                for (int k = i; k < end; k++) out.setCharAt(k, ' ');
                i = end;
            } else if (s.startsWith("/*", i)) {
                int end = s.indexOf("*/", i + 2);
                end = end < 0 ? s.length() : end + 2;
                for (int k = i; k < end; k++) if (s.charAt(k) != '\n') out.setCharAt(k, ' ');
                i = end;
            } else {
                i++;
            }
        }
        return out.toString();
    }

    private static int lineOf(String s, int at) {
        int line = 1;
        for (int i = 0; i < at; i++) if (s.charAt(i) == '\n') line++;
        return line;
    }

    private static String className(Path f) {
        String n = f.getFileName().toString();
        return n.substring(0, n.length() - ".java".length());
    }

    private static List<Path> javaFiles() throws IOException {
        try (Stream<Path> all = Files.walk(TESTS)) {
            return all.filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !p.getFileName().toString().equals("ReleaseListLiteralHygieneTest.java")).toList();
        }
    }
}

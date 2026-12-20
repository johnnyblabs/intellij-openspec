package com.johnnyblabs.openspec.root;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.CliOutputParser;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.ConfigYaml;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.validation.ValidationIssue;
import com.johnnyblabs.openspec.validation.ValidationResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Which config file Validate shows a lifecycle config problem at, replayed against the CLI's own answer: the 2.3.0
 * {@code lifecycle/} captures (a project root) and {@code lifecycle-store/} captures (a store beside a pointer, with
 * their layout), with 2.2.0 as the baseline. Each capture's tree is rebuilt in a temporary directory and its output fed
 * through {@link CliOutputParser#parseJsonOutput}, {@link CliOutputParser#readRoot} and {@link LifecycleConfigLocator}.
 * The expected file comes from the capture: the file the CLI's message names, or the one file holding the problem the
 * message quotes (each file of a store case carries a different broken block).
 */
@CliFixtureSuite
class LifecycleConfigLocatorContractTest {

    /** Every captured release from the one the replayed behaviour arrived in. */
    static final java.util.List<String> LIFECYCLE = com.johnnyblabs.openspec.util.FixtureVersions.atLeast(com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("lifecycle", java.util.List.of("2.3.0", "2.4.0", "2.4.1")), "2.3.0");

    /** Every release that captured the store cases; 2.2.0 reads no store config, 2.3.0 on does. */
    private static final List<String> STORE_RELEASES = FixtureVersions.versionsWith("lifecycle-store", List.of("2.2.0", "2.3.0", "2.4.0", "2.4.1"));

    /** Every captured store case: an exact guard, so a lost case can't shrink the replay. */
    private static final Set<String> STORE_CASES = Set.of("store-pointer-with-block", "store-with-broken-block",
            "store-pointer-and-store-blocks", "store-pointer-null-block", "store-pointer-yml",
            "global-default-store-broken-block", "planning-root-beside-pointer", "pointer-syntax-error-with-block",
            "store-pointer-local-tag-with-block", "store-with-valid-block", "global-default-store-with-valid-block",
            "unknown-store");
    /** The store cases the CLI answers with a root envelope, not a verdict: case to its code. */
    private static final Map<String, String> ENVELOPES = Map.of("pointer-syntax-error-with-block", "invalid_store_pointer",
            "unknown-store", "unknown_store");
    /** The store cases whose block is valid: they pass on every release. */
    private static final Set<String> VALID_STORE = Set.of("store-with-valid-block", "global-default-store-with-valid-block");
    /** A valid block: a passing item, so nothing to locate. */
    private static final List<String> VALID = List.of("ok", "empty-block", "null-block", "actions-without-triggers");
    private static final Pattern POINTER_MESSAGE = Pattern.compile("^(\\S+) only points at store '");
    private static final Pattern QUOTED = Pattern.compile("'([^']+)'");

    private static CliRunner.CliResult run(String version, String folder, String name, Path project, Path home) {
        String base = version + "/" + folder + "/" + name + "/validate-all";
        return new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(base + ".exit").strip()),
                rewrite(CliFixtures.text(base + ".json"), project, home), "");
    }

    private static String rewrite(String text, Path project, Path home) {
        // Forward slashes: the text may be JSON, where a Windows backslash would be an escape.
        return text.replace("/fixture/demo-project", project.toString().replace('\\', '/'))
                .replace("/fixture/home", home.toString().replace('\\', '/'));
    }

    /** Rebuilds a store case's layout under {@code tmp}; returns the directory the CLI ran in. */
    private static Path buildStore(String version, String name, Path tmp) throws IOException {
        Path project = tmp.resolve("demo-project"), home = tmp.resolve("home");
        JsonObject layout = JsonParser.parseString(CliFixtures.text(version + "/lifecycle-store/" + name + "/layout.json"))
                .getAsJsonObject();
        Files.createDirectories(project);
        for (JsonElement dir : layout.getAsJsonArray("dirs")) {
            Files.createDirectories(Path.of(rewrite(dir.getAsString(), project, home)));
        }
        for (Map.Entry<String, JsonElement> file : layout.getAsJsonObject("files").entrySet()) {
            Path target = Path.of(rewrite(file.getKey(), project, home));
            Files.createDirectories(target.getParent());
            Files.writeString(target, rewrite(file.getValue().getAsString(), project, home));
        }
        return Path.of(rewrite(layout.get("cwd").getAsString(), project, home));
    }

    /** The file the CLI read the block from, from its message: named outright, or the one config holding the problem. */
    private static Path expectedFile(String message, Path tmp) throws IOException {
        Matcher named = POINTER_MESSAGE.matcher(message);
        if (named.find()) return Path.of(named.group(1));
        List<Path> configs;
        try (Stream<Path> files = Files.walk(tmp)) {
            configs = files.filter(f -> f.getFileName().toString().matches("config\\.ya?ml")).toList();
        }
        if (configs.size() == 1) return configs.get(0);
        Matcher quoted = QUOTED.matcher(message);
        assertTrue(quoted.find(), "the message quotes its problem: " + message);
        String token = quoted.group(1);
        List<Path> holding = new ArrayList<>();
        for (Path f : configs) {
            if (Files.readString(f).contains(token)) holding.add(f);
        }
        assertEquals(1, holding.size(), "exactly one config holds '" + token + "': " + holding);
        return holding.get(0);
    }

    private static List<ValidationIssue> configIssues(ValidationResult result) {
        return result.issues().stream().filter(i -> i.rule().equals("cli")
                && (i.filePath().equals(LifecycleConfigLocator.PSEUDO_PATH) || i.filePath().contains("config.y"))).toList();
    }

    /** Replays one failing capture; asserts every config issue lands at the CLI's file and the key's line, once. */
    private static void assertLocated(String label, CliRunner.CliResult run, Path base, Path tmp) throws IOException {
        ValidationResult parsed = CliOutputParser.parseJsonOutput(run);
        CliOutputParser.ValidateRoot root = CliOutputParser.readRoot(run);
        assertNotNull(root, label);
        ValidationResult located = LifecycleConfigLocator.locate(parsed, root, base, null);
        assertEquals(parsed.passed(), located.passed(), label);
        assertEquals(parsed.issues().size(), located.issues().size(), label + ": each issue appears once");
        List<ValidationIssue> before = parsed.issues().stream()
                .filter(i -> i.filePath().equals(LifecycleConfigLocator.PSEUDO_PATH)).toList();
        assertFalse(before.isEmpty(), label + ": capture precondition, a config item with issues");
        assertTrue(located.issues().stream().noneMatch(i -> i.filePath().equals(LifecycleConfigLocator.PSEUDO_PATH)),
                label + ": nothing left at the pseudo-path");
        for (ValidationIssue issue : configIssues(located)) {
            Path expected = expectedFile(issue.message(), tmp);
            assertTrue(Files.isSameFile(expected, Path.of(issue.filePath())), label + ": " + issue.filePath()
                    + " is the CLI's " + expected);
            assertEquals(ConfigYaml.lifecycleKeyLine(Files.readString(expected)), issue.line(), label);
            assertTrue(issue.line() > 0, label + ": the key's line is found");
        }
        assertEquals(before.stream().map(ValidationIssue::message).toList(),
                configIssues(located).stream().map(ValidationIssue::message).toList(), label);
    }

    // ---- The captures ---------------------------------------------------------------------------------------------

    @Test
    void theCapturedStoreCasesAreExactlyTheSet() throws IOException {
        for (String version : STORE_RELEASES) {
            try (Stream<Path> dirs = Files.list(FixtureVersions.CLI.resolve(version).resolve("lifecycle-store"))) {
                assertEquals(new TreeSet<>(STORE_CASES),
                        new TreeSet<>(dirs.filter(Files::isDirectory).map(d -> d.getFileName().toString()).toList()), version);
            }
        }
    }

    @Test
    void eachStoreCaseFailsOnlyThroughOneConfigItemOn230AndPassesOn220() {
        Path project = Path.of("/p"), home = Path.of("/h");
        for (String name : STORE_CASES) {
            for (String version : STORE_RELEASES) {
                CliRunner.CliResult run = run(version, "lifecycle-store", name, project, home);
                String label = version + " " + name;
                if (ENVELOPES.containsKey(name)) {
                    assertEquals(ENVELOPES.get(name), JsonParser.parseString(run.stdout()).getAsJsonObject()
                            .getAsJsonArray("status").get(0).getAsJsonObject().get("code").getAsString(), label);
                    assertThrows(CliOutputParser.CliErrorResponseException.class, () -> CliOutputParser.parseJsonOutput(run),
                            label + ": not a config error, so Validate falls back");
                    assertNull(CliOutputParser.readRoot(run), label);
                    continue;
                }
                ValidationResult result = CliOutputParser.parseJsonOutput(run);
                List<ValidationIssue> config = result.issues().stream()
                        .filter(i -> i.filePath().equals(LifecycleConfigLocator.PSEUDO_PATH)).toList();
                if (FixtureVersions.compare(version, "2.3.0") < 0 || VALID_STORE.contains(name)) {
                    assertTrue(result.passed(), label);
                    assertEquals(List.of(), result.issues(), label + ": no config item before 2.3");
                } else {
                    assertFalse(result.passed(), label);
                    assertEquals(1, config.size(), label);
                    assertEquals(config, result.issues(), label + ": only the config item fails");
                }
            }
        }
    }

    // ---- The root reader ------------------------------------------------------------------------------------------

    @Test
    void theRootIsReadAsTheCaptureCarriesIt() throws IOException {
        List<Path> captures = new ArrayList<>();
        List<Path> dirs = new ArrayList<>(List.of(FixtureVersions.CLI.resolve("2.2.0").resolve("lifecycle-store")));
        for (String v : LIFECYCLE) {
            dirs.add(FixtureVersions.CLI.resolve(v).resolve("lifecycle-store"));
            dirs.add(FixtureVersions.CLI.resolve(v).resolve("lifecycle"));
        }
        for (Path dir : dirs) {
            try (Stream<Path> files = Files.walk(dir)) {
                captures.addAll(files.filter(f -> f.getFileName().toString().equals("validate-all.json")).toList());
            }
        }
        captures.add(FixtureVersions.CLI.resolve("1.15.0").resolve("validate-change").resolve("warning-change.json"));
        int read = 0;
        for (Path capture : captures) {
            String stdout = Files.readString(capture);
            JsonObject json = JsonParser.parseString(stdout).getAsJsonObject();
            CliOutputParser.ValidateRoot root = CliOutputParser.readRoot(new CliRunner.CliResult(1, stdout, ""));
            if (!json.has("items")) {
                assertNull(root, capture + ": no verdict, no root");
                continue;
            }
            JsonObject expected = json.getAsJsonObject("root");
            assertEquals(expected.get("path").getAsString(), root.path(), capture.toString());
            assertEquals(expected.get("source").getAsString(), root.source(), capture.toString());
            assertEquals(expected.has("store_id") ? expected.get("store_id").getAsString() : null, root.storeId(),
                    capture.toString());
            read++;
        }
        assertTrue(read > STORE_CASES.size() * 2, "read " + read);
    }

    @Test
    void anOutputWithoutARootReadsNoRoot() {
        assertNull(CliOutputParser.readRoot(new CliRunner.CliResult(0, "{\"items\": []}", "")));
        assertNull(CliOutputParser.readRoot(new CliRunner.CliResult(0, "{\"items\": [], \"root\": {\"path\": 1}}", "")));
        assertNull(CliOutputParser.readRoot(new CliRunner.CliResult(1, "not json", "")));
        assertNull(CliOutputParser.readRoot(new CliRunner.CliResult(0, "{\"items\": [], \"root\": {\"path\": \"/p\"}}", "")),
                "a root with no source");
    }

    // ---- The locator ----------------------------------------------------------------------------------------------

    @Test
    void aStoreCaseIssueLandsAtTheFileTheCliRead(@TempDir Path tmp) throws IOException {
        for (String v : LIFECYCLE) {
            for (String name : STORE_CASES) {
                if (ENVELOPES.containsKey(name) || VALID_STORE.contains(name)) continue;
                Path dir = Files.createDirectories(tmp.resolve(v).resolve(name));
                Path cwd = buildStore(v, name, dir);
                assertLocated(name, run(v, "lifecycle-store", name, dir.resolve("demo-project"), dir.resolve("home")),
                        cwd, dir);
            }
        }
    }

    @Test
    void aProjectRootCaseIssueLandsAtItsConfig(@TempDir Path tmp) throws IOException {
        for (String v : LIFECYCLE) {
            int checked = 0;
            try (Stream<Path> cases = Files.list(FixtureVersions.CLI.resolve(v).resolve("lifecycle"))) {
                for (Path c : cases.filter(Files::isDirectory).sorted().toList()) {
                    String name = c.getFileName().toString();
                    Path dir = Files.createDirectories(tmp.resolve(v).resolve(name));
                    Path project = dir.resolve("demo-project");
                    CliRunner.CliResult run = run(v, "lifecycle", name, project, dir.resolve("home"));
                    ValidationResult parsed;
                    try {
                        parsed = CliOutputParser.parseJsonOutput(run);
                    } catch (CliOutputParser.CliErrorResponseException e) {
                        continue; // unparseable config: reported at the config file by configErrorResult (OpenSpecValidateCliErrorFallbackTest)
                    }
                    if (parsed.issues().stream().noneMatch(i -> i.filePath().equals(LifecycleConfigLocator.PSEUDO_PATH))) {
                        continue;
                    }
                    Files.createDirectories(project.resolve("openspec"));
                    Files.writeString(project.resolve("openspec/config.yaml"), CliFixtures.text(v + "/lifecycle/" + name + "/config.yaml"));
                    assertLocated(name, run, project, dir);
                    checked++;
                }
            }
            assertTrue(checked >= 20, "replayed " + checked);
        }
    }

    @Test
    void aValidBlockLeavesNothingToLocate(@TempDir Path tmp) {
        for (String v : LIFECYCLE) {
            for (String name : VALID) {
                CliRunner.CliResult run = run(v, "lifecycle", name, tmp, tmp);
                ValidationResult parsed = CliOutputParser.parseJsonOutput(run);
                ValidationResult located = LifecycleConfigLocator.locate(parsed, CliOutputParser.readRoot(run), tmp, null);
                assertTrue(located.passed(), name);
                assertEquals(List.of(), located.issues(), name);
            }
        }
    }

    /** Before 2.3 there is no config item, so the locator changes nothing. */
    @Test
    void the220BaselineIsUnchanged(@TempDir Path tmp) throws IOException {
        int checked = 0;
        for (String folder : List.of("lifecycle", "lifecycle-store")) {
            try (Stream<Path> cases = Files.list(FixtureVersions.CLI.resolve("2.2.0").resolve(folder))) {
                for (Path c : cases.filter(Files::isDirectory).toList()) {
                    CliRunner.CliResult run = run("2.2.0", folder, c.getFileName().toString(), tmp, tmp);
                    ValidationResult parsed;
                    try {
                        parsed = CliOutputParser.parseJsonOutput(run);
                    } catch (CliOutputParser.CliErrorResponseException e) {
                        continue;
                    }
                    CliOutputParser.ValidateRoot root = CliOutputParser.readRoot(run);
                    assertNotNull(root, c.toString());
                    assertEquals(parsed, LifecycleConfigLocator.locate(parsed, root, tmp, tmp.toString()), c.toString());
                    checked++;
                }
            }
        }
        assertTrue(checked >= 30, "checked " + checked); // 32 on the current captures
    }

    /**
     * The file the tree's invalid row opens comes from the plugin's view of the root ({@code LifecycleConfigLocator});
     * the CLI's own answer names the file in its {@code fix} ("Fix lifecycle: in <file>, ..."). They must agree on every
     * refused store block. (Production ignores the prose; the test uses it as the oracle.)
     */
    @Test
    void theInvalidRowsFileIsTheOneTheClisFixNames(@TempDir Path tmp) throws IOException {
        for (String v : LIFECYCLE) {
            Pattern fixFile = Pattern.compile("^Fix lifecycle: in (\\S+), then");
            int checked = 0;
            for (String name : STORE_CASES) {
                if (ENVELOPES.containsKey(name) || VALID_STORE.contains(name)) continue;
                Path dir = Files.createDirectories(tmp.resolve(v).resolve(name));
                Path cwd = buildStore(v, name, dir);
                Path project = dir.resolve("demo-project"), home = dir.resolve("home");
                String base = v + "/lifecycle-store/" + name + "/lifecycle-actions.json";
                JsonObject status = JsonParser.parseString(rewrite(CliFixtures.text(base), project, home)).getAsJsonObject()
                        .getAsJsonArray("status").get(0).getAsJsonObject();
                assertEquals("invalid_lifecycle_config", status.get("code").getAsString(), name + ": capture precondition");
                Matcher m = fixFile.matcher(status.get("fix").getAsString());
                assertTrue(m.find(), name + ": " + status.get("fix"));
                // The resolution the tree passes, as the plugin's resolver gives it for this layout: the root, its source
                // and store id (the resolver matches the CLI's on store layouts, StoreRootContractTest), here taken from
                // the run's own root. The production conversion (SpecTreeModel.invalidConfigFile) does the rest.
                CliOutputParser.ValidateRoot cliRoot = CliOutputParser.readRoot(run(v, "lifecycle-store", name, project, home));
                assertNotNull(cliRoot, name);
                RootResolution resolution = new RootResolution(Path.of(cliRoot.path()), switch (cliRoot.source()) {
                    case "declared" -> RootResolution.Source.DECLARED;
                    case "global_default" -> RootResolution.Source.GLOBAL_DEFAULT;
                    default -> RootResolution.Source.NEAREST;
                }, cliRoot.storeId(), null, null);
                Path picked = com.johnnyblabs.openspec.toolwindow.SpecTreeModel.invalidConfigFile(resolution, cwd);
                assertNotNull(picked, name);
                assertTrue(Files.isSameFile(Path.of(m.group(1)), picked), name + ": " + picked + " vs " + m.group(1));
                checked++;
            }
            assertTrue(checked >= 8, "checked " + checked);
        }
    }
}

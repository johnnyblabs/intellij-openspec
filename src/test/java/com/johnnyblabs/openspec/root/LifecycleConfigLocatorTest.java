package com.johnnyblabs.openspec.root;

import com.johnnyblabs.openspec.util.CliOutputParser.ValidateRoot;
import com.johnnyblabs.openspec.validation.ValidationIssue;
import com.johnnyblabs.openspec.validation.ValidationResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link LifecycleConfigLocator}'s choices on layouts built on disk. The layouts the CLI was captured on are replayed
 * by {@link LifecycleConfigLocatorContractTest}; these cover the branches a capture can't isolate.
 */
class LifecycleConfigLocatorTest {

    private static final String BLOCK = "lifecycle:\n  actions: *nope\n";
    private static final ValidationIssue SPEC_ISSUE =
            new ValidationIssue(ValidationIssue.Severity.ERROR, "spec/cap-a", 0, "spec problem", "cli");

    private static ValidationResult cli() {
        return new ValidationResult(false, List.of(SPEC_ISSUE,
                new ValidationIssue(ValidationIssue.Severity.ERROR, LifecycleConfigLocator.PSEUDO_PATH, 0, "bad hook", "cli")),
                "cli");
    }

    private static Path write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        return Files.writeString(file, text);
    }

    private static ValidationIssue located(ValidationResult result) {
        List<ValidationIssue> moved = result.issues().stream().filter(i -> i.message().equals("bad hook")).toList();
        assertEquals(1, moved.size());
        assertEquals(SPEC_ISSUE, result.issues().get(0), "other issues are untouched");
        return moved.get(0);
    }

    private static ValidationIssue locate(ValidateRoot root, Path base) {
        return located(LifecycleConfigLocator.locate(cli(), root, base, null));
    }

    private static void assertAt(Path expected, int line, ValidationIssue issue) throws IOException {
        assertAt(expected, line, issue, "");
    }

    private static void assertAt(Path expected, int line, ValidationIssue issue, String why) throws IOException {
        assertTrue(Files.isSameFile(expected, Path.of(issue.filePath())), why + ": " + issue.filePath());
        assertEquals(line, issue.line(), why);
    }

    // ---- A root of its own ----------------------------------------------------------------------------------------

    @Test
    void theRootsConfigYaml(@TempDir Path tmp) throws IOException {
        Path config = write(tmp.resolve("openspec/config.yaml"), "schema: s\n" + BLOCK);
        write(tmp.resolve("openspec/config.yml"), BLOCK);
        assertAt(config, 2, locate(new ValidateRoot(tmp.toString(), "nearest", null), tmp));
    }

    @Test
    void theRootsConfigYmlWhenOnlyThatExists(@TempDir Path tmp) throws IOException {
        Path config = write(tmp.resolve("openspec/config.yml"), BLOCK);
        assertAt(config, 1, locate(new ValidateRoot(tmp.toString(), "nearest", null), tmp));
    }

    @Test
    void aConfigTheScannerRefusesIsStillTheFileWithNoLine(@TempDir Path tmp) throws IOException {
        Path config = write(tmp.resolve("openspec/config.yaml"), "lifecycle:\n\tactions: {}\n");
        assertAt(config, 0, locate(new ValidateRoot(tmp.toString(), "nearest", null), tmp));
    }

    @Test
    void noConfigFileOrNoRootLeavesTheIssuesAsTheyAre(@TempDir Path tmp) throws IOException {
        Files.createDirectories(tmp.resolve("openspec"));
        ValidationResult cli = cli();
        assertSame(cli, LifecycleConfigLocator.locate(cli, new ValidateRoot(tmp.toString(), "nearest", null), tmp, null));
        assertSame(cli, LifecycleConfigLocator.locate(cli, null, tmp, null), "no root in the output");
        assertSame(cli, LifecycleConfigLocator.locate(cli, new ValidateRoot(tmp.toString(), "nearest", null), null, null),
                "no base path");
        assertSame(cli, LifecycleConfigLocator.locate(cli, new ValidateRoot("\0bad", "nearest", null), tmp, null),
                "a path that isn't one");
    }

    @Test
    void aResultWithoutTheItemIsReturnedAsIs(@TempDir Path tmp) throws IOException {
        write(tmp.resolve("openspec/config.yaml"), BLOCK);
        ValidationResult cli = new ValidationResult(false, List.of(SPEC_ISSUE), "cli");
        assertSame(cli, LifecycleConfigLocator.locate(cli, new ValidateRoot(tmp.toString(), "nearest", null), tmp, null));
    }

    // ---- A store ----------------------------------------------------------------------------------------------------

    @Test
    void aDeclaredStoreWithABlockBesideThePointerIsThePointersConfig(@TempDir Path tmp) throws IOException {
        Path project = tmp.resolve("project"), store = tmp.resolve("store");
        Path pointer = write(project.resolve("openspec/config.yaml"), "store: demo\n" + BLOCK);
        write(store.resolve("openspec/config.yaml"), BLOCK);
        assertAt(pointer, 2, locate(new ValidateRoot(store.toString(), "declared", "demo"), project));
        assertAt(pointer, 2, locate(new ValidateRoot(store.toString(), "declared", "demo"),
                Files.createDirectories(project.resolve("src/deep"))), "from a subdirectory, as the CLI walks");
    }

    @Test
    void aDeclaredStoreWithNoBlockBesideThePointerIsTheStoresConfig(@TempDir Path tmp) throws IOException {
        Path project = tmp.resolve("project"), store = tmp.resolve("store");
        write(project.resolve("openspec/config.yaml"), "store: demo\nnotes: lifecycle\n");
        Path storeConfig = write(store.resolve("openspec/config.yaml"), "schema: s\n" + BLOCK);
        assertAt(storeConfig, 2, locate(new ValidateRoot(store.toString(), "declared", "demo"), project));
    }

    @Test
    void aDeclaredStoreBesideAPlanningRootIsTheStoresConfig(@TempDir Path tmp) throws IOException {
        Path project = tmp.resolve("project"), store = tmp.resolve("store");
        write(project.resolve("openspec/config.yaml"), "store: demo\n" + BLOCK);
        Files.createDirectories(project.resolve("openspec/specs"));
        Path storeConfig = write(store.resolve("openspec/config.yaml"), BLOCK);
        assertAt(storeConfig, 1, locate(new ValidateRoot(store.toString(), "declared", "demo"), project));
    }

    /** From 1.13.1, so on every release that emits the item, a {@code changes/} folder holding store metadata isn't planning. */
    @Test
    void aStoreMarkerBesideThePointerIsNotAPlanningShape(@TempDir Path tmp) throws IOException {
        Path project = tmp.resolve("project"), store = tmp.resolve("store");
        Path pointer = write(project.resolve("openspec/config.yaml"), "store: demo\n" + BLOCK);
        write(project.resolve("openspec/changes/" + RootResolver.STORE_METADATA), "version: 1\nid: changes\n");
        Path storeConfig = write(store.resolve("openspec/config.yaml"), BLOCK);
        ValidateRoot root = new ValidateRoot(store.toString(), "declared", "demo");
        assertAt(pointer, 2, located(LifecycleConfigLocator.locate(cli(), root, project, null)),
                "whatever release the plugin follows: only 2.3+ emits the item");
    }

    @Test
    void aPointerConfigWithAConstructSnakeYamlRefusesIsStillPicked(@TempDir Path tmp) throws IOException {
        Path project = tmp.resolve("project"), store = tmp.resolve("store");
        Path pointer = write(project.resolve("openspec/config.yaml"), "store: demo\nnotes: !foo Demo.\n" + BLOCK);
        write(store.resolve("openspec/config.yaml"), BLOCK);
        assertAt(pointer, 3, locate(new ValidateRoot(store.toString(), "declared", "demo"), project));
    }

    /** The global default applies only with no root on the walk, so the store's own config is read. */
    @Test
    void aGlobalDefaultStoreIsReadAsItsOwnRoot(@TempDir Path tmp) throws IOException {
        Path project = Files.createDirectories(tmp.resolve("project")), store = tmp.resolve("store");
        Path storeConfig = write(store.resolve("openspec/config.yaml"), "schema: s\n" + BLOCK);
        assertAt(storeConfig, 2, locate(new ValidateRoot(store.toString(), "global_default", "demo"), project));
    }

    /** Upstream keys the pointer check on a store id (isStoreSelectedRoot), not on the source. */
    @Test
    void aRootWithNoStoreIdIsNeverAPointerCheck(@TempDir Path tmp) throws IOException {
        Path project = tmp.resolve("project"), other = tmp.resolve("other");
        write(project.resolve("openspec/config.yaml"), "store: demo\n" + BLOCK);
        Path otherConfig = write(other.resolve("openspec/config.yaml"), BLOCK);
        assertAt(otherConfig, 1, locate(new ValidateRoot(other.toString(), "declared", null), project));
    }

    @Test
    void theWalkStartsFromTheBasePathsRealDirectory(@TempDir Path tmp) throws IOException {
        Path project = tmp.resolve("project"), store = tmp.resolve("store");
        Path pointer = write(project.resolve("openspec/config.yaml"), "store: demo\n" + BLOCK);
        write(store.resolve("openspec/config.yaml"), BLOCK);
        Path deep = Files.createDirectories(project.resolve("src/deep"));
        Path link = symlink(Files.createDirectories(tmp.resolve("elsewhere")).resolve("cwd"), deep);
        assertAt(pointer, 2, locate(new ValidateRoot(store.toString(), "declared", "demo"), link),
                "the link's own parents hold no openspec/; the real ones do");
    }

    @Test
    void theIssueKeepsItsSeverityRuleAndMessage(@TempDir Path tmp) throws IOException {
        write(tmp.resolve("openspec/config.yaml"), BLOCK);
        ValidationIssue warning = new ValidationIssue(ValidationIssue.Severity.WARNING, LifecycleConfigLocator.PSEUDO_PATH,
                0, "a warning", "other-rule");
        ValidationResult result = LifecycleConfigLocator.locate(new ValidationResult(true, List.of(warning), "cli-x"),
                new ValidateRoot(tmp.toString(), "nearest", null), tmp, null);
        ValidationIssue moved = result.issues().get(0);
        assertEquals(ValidationIssue.Severity.WARNING, moved.severity());
        assertEquals("other-rule", moved.rule());
        assertEquals("a warning", moved.message());
        assertTrue(result.passed());
        assertEquals("cli-x", result.source());
    }

    // ---- The path string ------------------------------------------------------------------------------------------

    /** The CLI reports canonical paths; the plugin's openspec path may be a link to the same directory. */
    @Test
    void aFileInTheOpenspecDirectoryIsNamedWithTheOpenspecPath(@TempDir Path tmp) throws IOException {
        Path real = tmp.resolve("real");
        write(real.resolve("openspec/config.yaml"), BLOCK);
        Path link = symlink(tmp.resolve("link"), real);
        String openspecPath = link.resolve("openspec").toString();
        ValidationIssue issue = located(LifecycleConfigLocator.locate(cli(),
                new ValidateRoot(real.toRealPath().toString(), "nearest", null), link, openspecPath));
        assertEquals(openspecPath + "/config.yaml", issue.filePath());
        assertEquals(1, issue.line());
    }

    @Test
    void aConfigYmlInTheOpenspecDirectoryIsNamedWithTheOpenspecPath(@TempDir Path tmp) throws IOException {
        write(tmp.resolve("openspec/config.yml"), BLOCK);
        String openspecPath = tmp.resolve("openspec").toString().replace('\\', '/');
        ValidationIssue issue = located(LifecycleConfigLocator.locate(cli(), new ValidateRoot(tmp.toString(), "nearest", null),
                tmp, openspecPath));
        assertEquals(openspecPath + "/config.yml", issue.filePath());
    }

    @Test
    void aFileOutsideTheOpenspecDirectoryIsNamedWithForwardSlashes(@TempDir Path tmp) throws IOException {
        write(tmp.resolve("openspec/config.yaml"), BLOCK);
        ValidationIssue issue = locate(new ValidateRoot(tmp.toString(), "nearest", null), tmp);
        assertFalse(issue.filePath().contains("\\"), issue.filePath());
    }

    /** A symbolic link, or the test is skipped where the platform won't make one (Windows without the privilege). */
    private static Path symlink(Path link, Path target) throws IOException {
        try {
            return Files.createSymbolicLink(link, target);
        } catch (UnsupportedOperationException | java.nio.file.FileSystemException e) {
            org.junit.jupiter.api.Assumptions.assumeTrue(false, "no symbolic links here: " + e);
            throw e;
        }
    }

    @Test
    void aFileOutsideTheOpenspecDirectoryKeepsItsOwnPath(@TempDir Path tmp) throws IOException {
        Path project = tmp.resolve("project"), store = tmp.resolve("store");
        Path pointer = write(project.resolve("openspec/config.yaml"), "store: demo\n" + BLOCK);
        write(store.resolve("openspec/config.yaml"), BLOCK);
        ValidationIssue issue = located(LifecycleConfigLocator.locate(cli(), new ValidateRoot(store.toString(), "declared",
                "demo"), project, store.resolve("openspec").toString()));
        assertTrue(Files.isSameFile(pointer, Path.of(issue.filePath())));
        assertFalse(issue.filePath().startsWith(store.toString()), issue.filePath());
    }
    // ---- A linked preset's own problem (2.4+) ---------------------------------------------------------------------

    private static final String PRESET_BLOCK = "schema: spec-driven\nlifecycle:\n  actions: {}\n";

    private static List<ValidationIssue> locateAll(Path base, String... messages) {
        List<ValidationIssue> issues = java.util.Arrays.stream(messages).map(m ->
                new ValidationIssue(ValidationIssue.Severity.ERROR, LifecycleConfigLocator.PSEUDO_PATH, 0, m, "cli")).toList();
        return LifecycleConfigLocator.locate(new ValidationResult(false, issues, "cli"),
                new ValidateRoot(base.toString(), "nearest", null), base, null).issues();
    }

    @Test
    void aPresetsProblemAndTheProjectsEachKeepTheirOwnFile(@TempDir Path tmp) throws IOException {
        Path config = write(tmp.resolve("project/openspec/config.yaml"), "schema: s\n" + BLOCK);
        Path preset = write(tmp.resolve("collection/presets/team.yaml"), PRESET_BLOCK);
        List<ValidationIssue> located = locateAll(tmp.resolve("project"), "bad hook",
                "Preset 'team' (" + preset + "): bad mode");
        assertAt(config, 2, located.get(0), "the project's own problem");
        assertAt(preset, 2, located.get(1), "the preset's problem");
        assertEquals("Preset 'team' (" + preset + "): bad mode", located.get(1).message(), "the CLI's message, unchanged");
    }

    @Test
    void aPresetsProblemIsPlacedWhenTheProjectsConfigIsntFound(@TempDir Path tmp) throws IOException {
        Path preset = write(tmp.resolve("collection/presets/team.yaml"), PRESET_BLOCK);
        Files.createDirectories(tmp.resolve("project/openspec"));
        List<ValidationIssue> located = locateAll(tmp.resolve("project"), "bad hook",
                "Preset 'team' (" + preset + "): bad mode");
        assertEquals(LifecycleConfigLocator.PSEUDO_PATH, located.get(0).filePath());
        assertAt(preset, 2, located.get(1));
    }

    @Test
    void aProblemHoldingTheSeparatorDoesntCutThePath(@TempDir Path tmp) throws IOException {
        write(tmp.resolve("project/openspec/config.yaml"), BLOCK);
        Path preset = write(tmp.resolve("odd) dir/presets/team.yaml"), PRESET_BLOCK);
        List<ValidationIssue> located = locateAll(tmp.resolve("project"),
                "Preset 'team' (" + preset + "): Could not parse " + preset + " (line 2): bad indent.");
        assertAt(preset, 2, located.get(0));
    }

    /** A folder named with the separator itself; Windows allows no colon in a name, so other systems only. */
    @Test
    @org.junit.jupiter.api.condition.DisabledOnOs(org.junit.jupiter.api.condition.OS.WINDOWS)
    void aFolderHoldingTheSeparatorDoesntCutThePath(@TempDir Path tmp) throws IOException {
        write(tmp.resolve("project/openspec/config.yaml"), BLOCK);
        Path preset = write(tmp.resolve("odd): dir/presets/team.yaml"), PRESET_BLOCK);
        List<ValidationIssue> located = locateAll(tmp.resolve("project"), "Preset 'team' (" + preset + "): bad mode");
        assertAt(preset, 2, located.get(0));
    }

    @Test
    void aPresetFileThatIsntThereStaysUnanchored(@TempDir Path tmp) throws IOException {
        write(tmp.resolve("project/openspec/config.yaml"), BLOCK);
        Path gone = tmp.resolve("collection/presets/team.yaml");
        // There, but not the named preset's file: `team` names presets/team.yaml.
        write(tmp.resolve("other/presets/else.yaml"), PRESET_BLOCK);
        List<ValidationIssue> located = locateAll(tmp.resolve("project"), "Preset 'team' (" + gone + "): bad mode",
                "Preset 'team' (collection/presets/team.yaml): a relative path",
                "Preset 'team' (" + tmp.resolve("other/presets/else.yaml") + "): not the named preset's file");
        for (ValidationIssue issue : located) {
            assertEquals(LifecycleConfigLocator.PSEUDO_PATH, issue.filePath(), "never the project's config: " + issue.message());
            assertEquals(0, issue.line());
        }
    }
}

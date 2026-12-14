package com.johnnyblabs.openspec.actions;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.testFramework.HeavyPlatformTestCase;
import com.intellij.testFramework.PlatformTestUtil;
import com.johnnyblabs.openspec.coordination.CoordinationPaths;
import com.johnnyblabs.openspec.root.LifecycleConfigLocator;
import com.johnnyblabs.openspec.root.OpenSpecRootResolver;
import com.johnnyblabs.openspec.root.RootResolver;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.CliOutputParser;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.ConfigYaml;
import com.johnnyblabs.openspec.util.OpenSpecFileUtil;
import com.johnnyblabs.openspec.validation.BuiltInValidator;
import com.johnnyblabs.openspec.validation.ValidationIssue;
import com.johnnyblabs.openspec.validation.ValidationResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Validate's whole-project run on a CLI 2.3 {@code lifecycle} config item, through the action's own routing
 * ({@link OpenSpecValidateAction#cliOrFallback}) with captured CLI output and the real built-in config check, to the
 * console's render plan. On disk (a heavy project): the locator reads files with {@code java.nio}, which a light
 * fixture's {@code temp://} files aren't.
 */
public class LifecycleValidatePlatformTest extends HeavyPlatformTestCase {

    /** The newest release that captured lifecycle/: a re-capture of a newer release moves the replay to it. */
    private static final String NEWEST = com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("lifecycle", java.util.List.of("2.3.0", "2.4.0", "2.4.1")).getLast();

    private static final String UNKNOWN_HOOK = CliFixtures.text(NEWEST + "/lifecycle/unknown-hook/config.yaml")
            .replace("schema: spec-driven\n", ""); // no schema: the built-in check reports at the same file

    private Path machine;
    private Path base;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        machine = Files.createTempDirectory("osp-lifecycle-validate-test").toRealPath();
        com.intellij.openapi.vfs.newvfs.impl.VfsRootAccess.allowRootAccess(getTestRootDisposable(), machine.toString());
        base = Path.of(getProject().getBasePath());
        OpenSpecRootResolver.getInstance(getProject()).setInputsForTests(release -> new RootResolver.Inputs(
                machine.resolve("config/openspec/config.json"),
                CoordinationPaths.resolve(Map.of("XDG_DATA_HOME", machine.resolve("data").toString())::get, false, null),
                release));
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            VirtualFile dir = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(machine);
            if (dir != null) WriteAction.run(() -> dir.delete(this));
            FileUtil.delete(machine.toFile());
        } finally {
            super.tearDown();
        }
    }

    /** A captured run of the newest release, its sanitized paths pointed at this test's project and machine directory. */
    private CliRunner.CliResult capture(String path) throws Exception {
        String stdout = CliFixtures.text(NEWEST + "/" + path + "/validate-all.json")
                // Forward slashes: this is JSON text, where a Windows backslash would be an escape.
                .replace("/fixture/demo-project", base.toRealPath().toString().replace('\\', '/'))
                .replace("/fixture/home", machine.toString().replace('\\', '/'));
        return new CliRunner.CliResult(Integer.parseInt(CliFixtures.text(NEWEST + "/" + path + "/validate-all.exit").strip()),
                stdout, "");
    }

    private ValidationResult route(CliRunner.CliResult run) {
        return OpenSpecValidateAction.cliOrFallback(getProject(), getProject().getService(BuiltInValidator.class),
                ValidateTarget.wholeProject(), () -> run);
    }

    private Path write(Path file, String text) throws Exception {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
        VirtualFile dir = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(file.getParent());
        if (dir != null) VfsUtil.markDirtyAndRefresh(false, true, true, dir);
        return file;
    }

    private static List<ValidationConsoleFormatter.FileGroup> configGroups(ValidationResult result) {
        return ValidationConsoleFormatter.format(result, "whole project", null).groups().stream()
                .filter(g -> g.path().endsWith("/config.yaml")).toList();
    }

    /** The CLI's own config item issues, read from the capture rather than retyped. */
    private static List<String> cliMessages(CliRunner.CliResult run) {
        return CliOutputParser.parseJsonOutput(run).issues().stream()
                .filter(i -> i.filePath().equals(LifecycleConfigLocator.PSEUDO_PATH)).map(ValidationIssue::message).toList();
    }

    // ---- The root's config ----------------------------------------------------------------------------------------

    public void testALifecycleIssueGroupsWithTheBuiltInConfigIssueAtTheSameFile() throws Exception {
        Path config = write(base.resolve("openspec/config.yaml"), UNKNOWN_HOOK);
        Files.createDirectories(base.resolve("openspec/specs"));
        CliRunner.CliResult run = capture("lifecycle/unknown-hook");

        ValidationResult result = route(run);

        String expectedPath = OpenSpecFileUtil.openspecPath(getProject()) + "/config.yaml";
        ValidationResult builtIn = getProject().getService(BuiltInValidator.class).validateConfig();
        assertFalse("precondition: the built-in check reports at the config", builtIn.issues().isEmpty());
        assertEquals("the built-in check names the file as the locator does", expectedPath,
                builtIn.issues().get(0).filePath());

        List<ValidationConsoleFormatter.FileGroup> groups = configGroups(result);
        assertEquals("one heading for the file: " + groups, 1, groups.size());
        ValidationConsoleFormatter.FileGroup group = groups.get(0);
        assertTrue(group.resolvable());
        int line = ConfigYaml.lifecycleKeyLine(Files.readString(config));
        assertTrue(line > 0);
        List<String> cli = cliMessages(run);
        assertEquals(cli, group.rows().stream().filter(r -> r.line() == line && r.severity() == ValidationIssue.Severity.ERROR)
                .map(ValidationConsoleFormatter.IssueRow::message).toList());
        assertTrue("the built-in issue is in the same group",
                group.rows().stream().anyMatch(r -> r.severity() != ValidationIssue.Severity.ERROR));
        assertTrue("nothing left at the pseudo-path", result.issues().stream()
                .noneMatch(i -> i.filePath().equals(LifecycleConfigLocator.PSEUDO_PATH)));

        List<ValidationConsoleFormatter.RenderOp> ops = ValidationConsoleFormatter.toRenderOps(
                ValidationConsoleFormatter.format(result, "whole project", null));
        assertTrue("the row links to the key's line", ops.stream().anyMatch(o -> o.hyperlink()
                && o.text().equals("L" + line) && o.path().equals(expectedPath) && o.oneBasedLine() == line));

        assertEquals("counts are the item's issues, once", cli.size(), result.errorCount());
        assertTrue(OpenSpecValidateAction.summaryText("whole project", result, false)
                .startsWith("whole project failed (" + ValidationConsoleFormatter.count(cli.size(), "error") + ", "));
    }

    public void testASingleTargetIsLeftAsTheCliReportedIt() throws Exception {
        write(base.resolve("openspec/config.yaml"), UNKNOWN_HOOK);
        CliRunner.CliResult run = capture("lifecycle/unknown-hook");
        ValidationResult parsed = CliOutputParser.parseJsonOutput(run);
        String openspec = OpenSpecFileUtil.openspecPath(getProject());
        assertEquals(parsed, OpenSpecValidateAction.combineWithCli(getProject().getService(BuiltInValidator.class),
                ValidateTarget.change("demo"), parsed, CliOutputParser.readRoot(run), base, openspec));
        assertEquals(parsed, OpenSpecValidateAction.combineWithCli(getProject().getService(BuiltInValidator.class),
                ValidateTarget.spec("cap-a"), parsed, CliOutputParser.readRoot(run), base, openspec));
    }

    // ---- A store ----------------------------------------------------------------------------------------------------

    public void testABlockBesideAStorePointerIsItsOwnHeading() throws Exception {
        Path store = machine.resolve("home/stores/demo");
        Files.createDirectories(store.resolve(".openspec-store"));
        Files.writeString(store.resolve(".openspec-store/store.yaml"), "version: 1\nid: demo\n");
        Files.createDirectories(store.resolve("openspec/specs"));
        Files.writeString(store.resolve("openspec/config.yaml"), "context: Store.\n"); // no schema: a built-in issue
        Path registry = machine.resolve("data/openspec/stores/registry.yaml");
        Files.createDirectories(registry.getParent());
        Files.writeString(registry, "version: 1\nstores:\n  demo:\n    backend:\n      type: git\n      local_path: "
                + store.toString().replace('\\', '/') + "\n");
        Path pointer = write(base.resolve("openspec/config.yaml"), "store: demo\n" + UNKNOWN_HOOK);
        OpenSpecRootResolver resolver = OpenSpecRootResolver.getInstance(getProject());
        var work = ApplicationManager.getApplication().executeOnPooledThread(resolver::resolveNow);
        waitFor(work::isDone);
        work.get();
        assertEquals("precondition: the plugin resolves the store", store.resolve("openspec").toString().replace('\\', '/'),
                OpenSpecFileUtil.openspecPath(getProject()));

        CliRunner.CliResult run = capture("lifecycle-store/store-pointer-with-block");
        ValidationResult result = route(run);

        List<ValidationConsoleFormatter.FileGroup> groups = configGroups(result);
        assertEquals("the pointer's config and the store's are two headings: " + groups, 2, groups.size());
        ValidationConsoleFormatter.FileGroup pointerGroup = groups.stream()
                .filter(g -> g.rows().stream().anyMatch(r -> r.severity() == ValidationIssue.Severity.ERROR)).findFirst()
                .orElseThrow();
        assertTrue(Files.isSameFile(pointer, Path.of(pointerGroup.path())));
        assertEquals(cliMessages(run), pointerGroup.rows().stream().map(ValidationConsoleFormatter.IssueRow::message).toList());
        assertEquals(ConfigYaml.lifecycleKeyLine(Files.readString(pointer)), pointerGroup.rows().get(0).line());
    }

    // ---- What the CLI refuses before any item -------------------------------------------------------------------

    public void testASyntaxErrorInTheBlockIsAlreadyReportedAtTheConfigFile() throws Exception {
        write(base.resolve("openspec/config.yaml"), CliFixtures.text(NEWEST + "/lifecycle/syntax-error-in-block/config.yaml"));
        ValidationResult result = route(capture("lifecycle/syntax-error-in-block"));
        assertFalse(result.passed());
        String expected = OpenSpecFileUtil.openspecPath(getProject()) + "/config.yaml";
        assertFalse(result.issues().isEmpty());
        assertTrue("at the config file: " + result.issues(),
                result.issues().stream().allMatch(i -> i.filePath().equals(expected)));
    }

    public void testAPointerThatDoesntParseFallsBackToTheBuiltInValidator() throws Exception {
        write(base.resolve("openspec/config.yaml"), "context: x\n");
        ValidationResult result = route(capture("lifecycle-store/pointer-syntax-error-with-block"));
        assertFalse("not the CLI's verdict: " + result.source(), "cli".equals(result.source()));
        assertEquals("the built-in validator's full result", getProject().getService(BuiltInValidator.class)
                .validateAll().issues(), result.issues());
        assertTrue(result.issues().stream().noneMatch(i -> i.filePath().equals(LifecycleConfigLocator.PSEUDO_PATH)));
    }

    private static void waitFor(BooleanSupplier condition) throws InterruptedException {
        long end = System.currentTimeMillis() + 10_000;
        while (!condition.getAsBoolean() && System.currentTimeMillis() < end) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            Thread.sleep(10);
        }
        assertTrue("timed out", condition.getAsBoolean());
    }
}

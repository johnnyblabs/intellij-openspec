package com.johnnyblabs.openspec.integration;

import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;

import com.johnnyblabs.openspec.util.FixtureVersions;
import com.intellij.codeInspection.InspectionManager;
import com.intellij.codeInspection.ProblemDescriptor;
import com.intellij.codeInspection.ProblemHighlightType;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiManager;
import com.johnnyblabs.openspec.validation.ConfigValidationInspection;

import java.util.List;
import java.nio.charset.StandardCharsets;

/**
 * Integration tests for ConfigValidationInspection.
 * Verifies that config.yaml validation issues are detected.
 */
public class ConfigValidationInspectionTest extends OpenSpecIntegrationTestBase {

    /** The newest release that captured config-yaml/: a re-capture of a newer release moves the replay to it. */
    private static final String NEWEST_CONFIG_YAML = com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("config-yaml", java.util.List.of("2.3.0", "2.4.0", "2.4.1")).getLast();

    public void testValidConfigHasNoErrors() {
        // The inspection checks parent dir name is "openspec", so we use the fixture file
        PsiFile file = myFixture.configureByFile("openspec/config.yaml");

        ConfigValidationInspection inspection = new ConfigValidationInspection();
        ProblemDescriptor[] problems = inspection.checkFile(file,
                InspectionManager.getInstance(getProject()), false);

        assertEquals("Valid config should have no problems", 0, problems.length);
    }

    public void testNonOpenspecConfigIsSkipped() {
        // A config.yaml not parented under openspec/ short-circuits the field-level checks.
        PsiFile file = myFixture.configureByText("config.yaml",
                "profile:\n  name: Test\n");

        ConfigValidationInspection inspection = new ConfigValidationInspection();
        ProblemDescriptor[] problems = inspection.checkFile(file,
                InspectionManager.getInstance(getProject()), false);

        assertEquals("Non-openspec config.yaml should be skipped", 0, problems.length);
    }

    public void testNonConfigFileIsSkipped() {
        PsiFile file = myFixture.configureByText("other.yaml",
                "some: value\n");

        ConfigValidationInspection inspection = new ConfigValidationInspection();
        ProblemDescriptor[] problems = inspection.checkFile(file,
                InspectionManager.getInstance(getProject()), false);

        assertEquals("Non-config files should be skipped", 0, problems.length);
    }

    public void testMissingProfileProducesNoProblem() throws Exception {
        // The profile nag is removed: an openspec/config.yaml with a schema but no `profile:` must
        // produce ZERO problems. `profile` is the global workflow profile, never a project config field.
        PsiFile file = writeOpenspecConfig("schema: spec-driven\n");

        ProblemDescriptor[] problems = new ConfigValidationInspection().checkFile(file,
                InspectionManager.getInstance(getProject()), false);

        assertEquals("no profile nag; schema present -> zero problems", 0, problems.length);
    }

    /** The nudges the inspection gives {@code config} while the detected CLI is {@code release}. */
    private int nudges(String release, String config) throws Exception {
        CliDetectionService detection = getProject().getService(CliDetectionService.class);
        try {
            CliDetectionTestSupport.fakeAvailable(detection, release);
            PsiFile file = writeOpenspecConfig(config);
            return new ConfigValidationInspection().checkFile(file, InspectionManager.getInstance(getProject()), false).length;
        } finally {
            CliDetectionTestSupport.fakeUnavailable(detection);
        }
    }

    private static String presetsNoSchema() {
        return com.johnnyblabs.openspec.util.CliFixtures.text("2.4.1/new-change-presets/presets-no-schema/config.yaml");
    }

    /**
     * From 2.4.0 linked presets stand in for the schema (captured: new-change-presets/presets-no-schema, where a new
     * change gets `preset: other`): no nudge.
     */
    public void testLinkedPresetsStandInForTheSchemaFrom24() throws Exception {
        assertEquals(0, nudges("2.4.1", presetsNoSchema()));
    }

    /** 2.3 ignores presets, so a new change defaults to spec-driven: the nudge stays. */
    public void testBefore24TheNudgeStaysWithPresets() throws Exception {
        assertEquals(1, nudges("2.3.0", presetsNoSchema()));
    }

    /** An empty presets list links nothing (captured: new-change-presets/presets-empty). */
    public void testAnEmptyPresetsListKeepsTheNudge() throws Exception {
        assertEquals(1, nudges("2.4.1", "context: x\npresets: []\n"));
    }

    public void testMissingSchemaIsInformationNudge() throws Exception {
        // The schema-absent nudge is demoted to INFORMATION (advisory), never a WARNING squiggle —
        // `openspec validate` is clean on a missing schema, so a warning would be stricter than the CLI.
        PsiFile file = writeOpenspecConfig("context: An IntelliJ plugin.\n");

        ProblemDescriptor[] problems = new ConfigValidationInspection().checkFile(file,
                InspectionManager.getInstance(getProject()), false);

        assertEquals("exactly one problem: the schema nudge", 1, problems.length);
        assertEquals("schema nudge must be INFORMATION, not WARNING",
                ProblemHighlightType.INFORMATION, problems[0].getHighlightType());
    }

    public void testAPointerOnlyConfigIsNotNudgedForASchema() throws Exception {
        // A config-only openspec/ folder: the CLI follows the pointer, and the store's own config sets the schema.
        follow("2.4.1");
        assertEquals("no schema nudge on a pointer-only config", 0, inspect(configIn("pointer-only", "store: demo\n")).length);
    }

    /** Beside specs/ or changes/ the CLI reads the pointer but doesn't follow it, and the schema defaults. */
    public void testAPointerBesideAPlanningTreeIsNudged() throws Exception {
        follow("2.4.1");
        assertEquals(1, nudges(inspect(configIn("pointer-beside-changes", "store: demo\n", "changes"))));
        assertEquals(1, nudges(inspect(configIn("pointer-beside-specs", "store: demo\n", "specs"))));
    }

    /** The advisories among {@code problems}: other checks (the store key's warning) may mark the same config. */
    private static long nudges(ProblemDescriptor[] problems) {
        return java.util.Arrays.stream(problems)
                .filter(p -> p.getDescriptionTemplate().startsWith("OpenSpec config.yaml has no 'schema' field")).count();
    }

    /** The store key beside a planning tree carries the CLI's warning, on its own line, as a WARNING. */
    public void testAPointerBesideAPlanningTreeIsMarkedOnItsKey() throws Exception {
        follow("2.4.1");
        ProblemDescriptor[] problems = inspect(configIn("store-mark", "schema: spec-driven\ncontext: x\nstore: demo\n",
                "changes"));
        assertEquals(1, problems.length);
        assertEquals("openspec/config.yaml declares store 'demo', but this directory is a real OpenSpec root; the"
                + " declaration is ignored.", problems[0].getDescriptionTemplate());
        assertEquals(ProblemHighlightType.WARNING, problems[0].getHighlightType());
        assertEquals("on the store key's line", 2, problems[0].getLineNumber());
    }

    /** A value the release refuses: before 2.4.0 a map is one, and the CLI names a single id. */
    public void testARefusedPointerGetsTheReleasesWarning() throws Exception {
        String map = "schema: spec-driven\n\"store\":\n  id: demo\n";
        follow("2.3.0");
        ProblemDescriptor[] problems = inspect(configIn("store-map-230", map, "specs"));
        assertEquals(1, problems.length);
        assertEquals("ignoring invalid store: field in openspec/config.yaml (must be a single store id string).",
                problems[0].getDescriptionTemplate());
        assertEquals("a quoted key is the same key", 1, problems[0].getLineNumber());
        follow("2.4.1");
        problems = inspect(configIn("store-map-241", map, "specs"));
        assertEquals(1, problems.length);
        assertTrue("from 2.4.0 the map is accepted: " + problems[0].getDescriptionTemplate(),
                problems[0].getDescriptionTemplate().startsWith("openspec/config.yaml declares store 'demo'"));
        problems = inspect(configIn("store-number-241", "schema: spec-driven\nstore: 42\n", "changes"));
        assertEquals("ignoring invalid store: field in openspec/config.yaml (must be a store id, or a map with id and"
                + " checkout).", problems[0].getDescriptionTemplate());
    }

    /** In a config-only folder the CLI follows the pointer or stops on it: no mark. Before 1.5.0, an unknown key. */
    public void testAConfigOnlyPointerAndAnOldReleaseAreNotMarked() throws Exception {
        follow("2.4.1");
        assertEquals(0, inspect(configIn("store-only-ok", "schema: spec-driven\nstore: demo\n")).length);
        assertEquals(0, inspect(configIn("store-only-bad", "schema: spec-driven\nstore: 42\n")).length);
        follow("1.3.0");
        assertEquals(0, inspect(configIn("store-130", "schema: spec-driven\nstore: 42\n", "changes")).length);
    }

    /** With no CLI detected the editor follows the target release, which reads store pointers. */
    public void testWithNoCliTheTargetReleaseDecides() throws Exception {
        CliDetectionService detection = new CliDetectionService(getProject());
        com.intellij.testFramework.ServiceContainerUtil.replaceService(getProject(), CliDetectionService.class,
                detection, getTestRootDisposable());
        CliDetectionTestSupport.fakeUnavailable(detection);
        assertEquals(0, inspect(configIn("no-cli-pointer-only", "store: demo\n")).length);
        assertEquals(1, nudges(inspect(configIn("no-cli-pointer-beside-changes", "store: demo\n", "changes"))));
    }

    /** A pointer beside a planning tree with linked presets: from 2.4.0 the presets exempt it, before they don't. */
    public void testAPointerAndPresetsBesideAPlanningTree() throws Exception {
        String config = "store: demo\n" + presetsNoSchema();
        follow("2.4.1");
        assertEquals(0, nudges(inspect(configIn("presets-pointer-241", config, "changes"))));
        follow("2.3.0");
        assertEquals(1, nudges(inspect(configIn("presets-pointer-230", config, "changes"))));
    }

    /** A schema the CLI can't use gets its warning on the key, in place of the nudge. */
    public void testAnEmptySchemaGetsTheClisWarningAndNoNudge() throws Exception {
        follow("2.4.1");
        ProblemDescriptor[] problems = inspect(configIn("empty-schema", "context: x\nschema: \"\"\n", "changes"));
        assertEquals(1, problems.length);
        assertEquals("Invalid 'schema' field in config (must be non-empty string)", problems[0].getDescriptionTemplate());
        assertEquals(ProblemHighlightType.WARNING, problems[0].getHighlightType());
        assertEquals("on the schema key's line", 1, problems[0].getLineNumber());
    }

    /** A quoted key is the same key: the warning is still on its line. */
    public void testAQuotedSchemaKeyIsWarnedOnItsLine() throws Exception {
        follow("2.4.1");
        ProblemDescriptor[] problems = inspect(configIn("quoted-schema", "context: x\n\"schema\": 3\n", "changes"));
        assertEquals(1, problems.length);
        assertEquals(1, problems[0].getLineNumber());
    }

    /** A list is no more a schema name than an empty string: the CLI's z.string() refuses it too. */
    public void testAListSchemaGetsTheClisWarning() throws Exception {
        follow("2.4.1");
        ProblemDescriptor[] problems = inspect(configIn("list-schema", "schema: [a, b]\n", "changes"));
        assertEquals(java.util.List.of("Invalid 'schema' field in config (must be non-empty string)"),
                java.util.Arrays.stream(problems).map(ProblemDescriptor::getDescriptionTemplate).toList());
    }

    /** A config that isn't a mapping carries no schema and no pointer: the CLI defaults the schema. */
    public void testAConfigThatIsAListIsNudged() throws Exception {
        follow("2.4.1");
        ProblemDescriptor[] problems = inspect(configIn("list-config", "- store\n- demo\n"));
        assertEquals(1, problems.length);
        assertEquals(ProblemHighlightType.INFORMATION, problems[0].getHighlightType());
    }

    public void testOperationsAndRulesConfigProducesNoProblems() throws Exception {
        // A real 1.7 config.yaml with `operations` (apply/archive guidance) and list-shaped `rules`
        // — optional keys the CLI accepts (validate clean) and the plugin's reader ignores. The
        // inspection must not false-flag them: the plugin is never stricter than the client.
        PsiFile file = writeOpenspecConfig(fixture("1.7.0/config-validation/operations-and-rules.config.yaml"));

        ProblemDescriptor[] problems = new ConfigValidationInspection().checkFile(file,
                InspectionManager.getInstance(getProject()), false);

        assertEquals("1.7 operations/rules config must raise no inspection problems", 0, problems.length);
    }

    private static String fixture(String name) {
        String path = "/fixtures/cli/" + name;
        try (java.io.InputStream is = ConfigValidationInspectionTest.class.getResourceAsStream(path)) {
            if (is == null) throw new IllegalStateException("Fixture not found: " + path);
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    /** Overwrite the fixture's openspec/config.yaml and return its PsiFile (parented under openspec/). */
    // ---- skillsScope (CLI 2.1+), against the captured configs and warning ----

    private ProblemDescriptor[] check(String content) throws Exception {
        return new ConfigValidationInspection().checkFile(writeOpenspecConfig(content),
                InspectionManager.getInstance(getProject()), false);
    }

    public void testAnInvalidSkillsScopeIsWarnedAboutWithTheCliText() throws Exception {
        for (String v : FixtureVersions.versionsWith("skills-scope/team-warning.stderr", List.of("2.1.0", "2.1.1", "2.2.0"))) {
            String warning = fixture(v + "/skills-scope/team-warning.stderr").strip();
            ProblemDescriptor[] problems = check(fixture(v + "/skills-scope/config-team.yaml"));
            assertEquals(v, 1, problems.length);
            assertEquals(v, warning, problems[0].getDescriptionTemplate());
            assertEquals(v, ProblemHighlightType.WARNING, problems[0].getHighlightType());
            assertEquals(v + ": highlighted on the skillsScope line (the third)", 2, problems[0].getLineNumber());
        }
    }

    public void testAnEmptySkillsScopeIsWarnedAboutAsUpstreamDoes() throws Exception {
        for (String v : FixtureVersions.versionsWith("skills-scope/config-empty.yaml", List.of("2.1.0", "2.1.1", "2.2.0"))) {
            ProblemDescriptor[] problems = check(fixture(v + "/skills-scope/config-empty.yaml"));
            assertEquals(v, 1, problems.length);
            assertEquals(v, fixture(v + "/skills-scope/empty-warning.stderr").strip(), problems[0].getDescriptionTemplate());
        }
    }

    public void testValidOrMissingSkillsScopeIsClean() throws Exception {
        for (String v : FixtureVersions.versionsWith("skills-scope/remembered-config.yaml", List.of("2.1.0", "2.1.1", "2.2.0"))) {
            assertEquals(v, 0, check(fixture(v + "/skills-scope/remembered-config.yaml")).length);
        }
        assertEquals(0, check("schema: spec-driven\nskillsScope: global\n").length);
        assertEquals(0, check("schema: spec-driven\n").length);
    }

    /** Makes the project follow {@code version}, as a detected CLI of that release. */
    private void follow(String version) {
        com.johnnyblabs.openspec.services.CliDetectionService detection =
                new com.johnnyblabs.openspec.services.CliDetectionService(getProject());
        com.intellij.testFramework.ServiceContainerUtil.replaceService(getProject(),
                com.johnnyblabs.openspec.services.CliDetectionService.class, detection, getTestRootDisposable());
        com.johnnyblabs.openspec.services.CliDetectionTestSupport.fakeAvailable(detection, version);
    }

    private ProblemDescriptor[] inspect(PsiFile file) {
        return new ConfigValidationInspection().checkFile(file, InspectionManager.getInstance(getProject()), false);
    }

    private static java.util.List<String> errors(ProblemDescriptor[] problems) {
        return java.util.Arrays.stream(problems).filter(p -> p.getHighlightType() == ProblemHighlightType.ERROR)
                .map(ProblemDescriptor::getDescriptionTemplate).toList();
    }

    /**
     * 2.3.0 parses a config whose only YAML problem is an alias with no anchor inside the lifecycle: block. 2.3.0 is a
     * sample here, the first release with the relaxed parse: the test sets the version and reads the config as input.
     */
    public void testAnAliasOnlyTheLifecycleBlockHoldsIsNoSyntaxErrorOn230() throws Exception {
        follow("2.3.0");
        PsiFile file = writeOpenspecConfig(fixture("2.3.0/lifecycle/unresolved-alias/config.yaml"));

        assertEquals(java.util.List.of(), java.util.Arrays.stream(inspect(file))
                .map(ProblemDescriptor::getDescriptionTemplate).toList());
    }

    /** 2.2.0 refuses the whole file, so the editor following 2.2.0 still marks it. */
    public void testTheSameConfigIsASyntaxErrorOn220() throws Exception {
        follow("2.2.0");
        PsiFile file = writeOpenspecConfig(fixture("2.2.0/lifecycle/unresolved-alias/config.yaml"));

        java.util.List<String> errors = errors(inspect(file));
        assertEquals(errors.toString(), 1, errors.size());
        assertTrue(errors.get(0), errors.get(0).startsWith("YAML syntax error: found undefined alias"));
    }

    /** A syntax error inside the block is still one on 2.3.0; the parser's end-of-file mark stays on the last line. */
    public void testASyntaxErrorInsideTheBlockIsMarkedOnItsLineOn230() throws Exception {
        follow("2.3.0");
        String text = fixture("2.3.0/lifecycle/syntax-error-in-block/config.yaml");
        PsiFile file = writeOpenspecConfig(text);

        ProblemDescriptor[] problems = inspect(file);
        assertEquals(errors(problems).toString(), 1, errors(problems).size());
        int bracketLine = (int) text.substring(0, text.indexOf("[unclosed")).chars().filter(c -> c == '\n').count();
        assertEquals("highlighted on the unclosed bracket's line, not the top of the file",
                bracketLine, problems[0].getLineNumber());
    }

    /** The removal is config.yaml's only: a change's metadata with a lifecycle: key is parsed whole. */
    public void testChangeMetadataIsParsedWholeOn230() {
        follow("2.3.0");
        PsiFile file = myFixture.configureByText(".openspec.yaml", "schema: spec-driven\nlifecycle: *nope\n");

        java.util.List<String> errors = errors(inspect(file));
        assertEquals(errors.toString(), 1, errors.size());
    }

    /** A store pointer beside a broken block hands a config-only folder to the store on 2.3.0: no nudge. */
    public void testAPointerBesideABrokenBlockIsNotNudgedOn230() throws Exception {
        follow("2.3.0");
        PsiFile file = configIn("broken-block-pointer", "store: demo\nlifecycle:\n  actions: *nope\n");

        assertEquals(0, inspect(file).length);
    }

    /** CLI 2.2.0 refuses the file, so the editor marks the syntax error and stops there. */
    public void testAPointerBesideABrokenBlockIsASyntaxErrorOn220() throws Exception {
        follow("2.2.0");
        PsiFile file = writeOpenspecConfig("store: demo\nlifecycle:\n  actions: *nope\n");

        ProblemDescriptor[] problems = inspect(file);
        assertEquals(1, problems.length);
        assertEquals(1, errors(problems).size());
    }

    /** {@code !!int abc} keeps its text, as the CLI's parser only warns about it: no error here. */
    public void testAnUnconstructableValueIsNoSyntaxErrorAndDoesNotThrow() throws Exception {
        follow("2.2.0");
        PsiFile file = writeOpenspecConfig(fixture("2.2.0/lifecycle/int-tag-outside/config.yaml"));

        assertEquals(java.util.List.of(), errors(inspect(file)));
    }

    /**
     * Too many aliases, as the CLI's parser counts them: refused with no position, still a syntax error. The configs
     * are the captured ones: 100 aliases to one anchor every release refuses, 60 to a collection every release reads.
     */
    public void testTooManyAliasesIsASyntaxErrorAsTheCliCountsThem() throws Exception {
        follow("2.3.0");
        java.nio.file.Path captures = com.johnnyblabs.openspec.util.FixtureVersions.CLI.resolve(NEWEST_CONFIG_YAML + "/config-yaml");
        PsiFile file = writeOpenspecConfig(java.nio.file.Files.readString(captures.resolve("alias-flat-100/config.yaml")));
        java.util.List<String> errors = errors(inspect(file));
        assertEquals(errors.toString(), 1, errors.size());
        assertEquals("no position: the CLI's parser gives none",
                "YAML syntax error: Excessive alias count indicates a resource exhaustion attack", errors.get(0));
    }

    /** A duplicate key, as the CLI's parser refuses it, is a syntax error at the repeated key's line and column. */
    public void testADuplicateKeyIsASyntaxErrorWhereTheKeyRepeats() throws Exception {
        follow("2.3.0");
        java.nio.file.Path captures = com.johnnyblabs.openspec.util.FixtureVersions.CLI.resolve(NEWEST_CONFIG_YAML + "/config-yaml");
        PsiFile file = writeOpenspecConfig(java.nio.file.Files.readString(captures.resolve("duplicate-key/config.yaml")));
        java.util.List<String> errors = errors(inspect(file));
        assertEquals(errors.toString(), 1, errors.size());
        assertTrue(errors.get(0), errors.get(0).endsWith("(line 3, column 1)"));
    }

    public void testAliasesWithinTheClisLimitAreNoError() throws Exception {
        follow("2.3.0");
        java.nio.file.Path captures = com.johnnyblabs.openspec.util.FixtureVersions.CLI.resolve(NEWEST_CONFIG_YAML + "/config-yaml");
        PsiFile file = writeOpenspecConfig(java.nio.file.Files.readString(captures.resolve("alias-collection-60/config.yaml")));
        assertEquals(java.util.List.of(), errors(inspect(file)));
    }

    /** Only the root's {@code schema} counts: one inside the lifecycle: block leaves the nudge in place. */
    public void testASchemaKeyInsideTheBlockIsNotTheRootSchema() throws Exception {
        follow("2.3.0");
        PsiFile file = writeOpenspecConfig("context: x\nlifecycle:\n  actions:\n    a:\n      instructions: 'schema: y'\n");

        ProblemDescriptor[] problems = inspect(file);
        assertEquals(1, problems.length);
        assertEquals(ProblemHighlightType.INFORMATION, problems[0].getHighlightType());
    }

    /** SnakeYAML's mark counts code points; a character outside the BMP before the error must not shift it. */
    public void testAMarkAfterAWideCharacterStaysOnItsLine() throws Exception {
        follow("2.3.0");
        // 20 rockets: two UTF-16 units each, one code point each. The tab starts the next line, column 0, so a mark
        // read as a UTF-16 index would land 20 characters early, on the rockets' line.
        String text = "schema: spec-driven\ncontext: " + "\uD83D\uDE80".repeat(20) + "\n\tnotes: x\n";
        PsiFile file = writeOpenspecConfig(text);

        ProblemDescriptor[] problems = inspect(file);
        assertEquals(1, errors(problems).size());
        int markLine = Integer.parseInt(errors(problems).get(0).replaceAll(".*\\(line (\\d+),.*", "$1")) - 1;
        assertEquals("the highlight is on the line the parser names", markLine, problems[0].getLineNumber());
    }

    /** {@code <dir>/openspec/config.yaml} holding {@code content}, beside empty {@code planning} folders. */
    private PsiFile configIn(String dir, String content, String... planning) throws Exception {
        for (String folder : planning) myFixture.getTempDirFixture().findOrCreateDir(dir + "/openspec/" + folder);
        return myFixture.addFileToProject(dir + "/openspec/config.yaml", content);
    }

    private PsiFile writeOpenspecConfig(String content) throws Exception {
        VirtualFile vf = myFixture.findFileInTempDir("openspec/config.yaml");
        assertNotNull("openspec/config.yaml should exist in the test project", vf);
        WriteAction.run(() -> vf.setBinaryContent(content.getBytes(StandardCharsets.UTF_8)));
        PsiFile file = PsiManager.getInstance(getProject()).findFile(vf);
        assertNotNull(file);
        return file;
    }
}

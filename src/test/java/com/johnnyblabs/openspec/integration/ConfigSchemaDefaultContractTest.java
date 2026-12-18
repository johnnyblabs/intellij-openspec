package com.johnnyblabs.openspec.integration;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.intellij.codeInspection.InspectionManager;
import com.intellij.codeInspection.ProblemDescriptor;
import com.intellij.codeInspection.ProblemHighlightType;
import com.intellij.psi.PsiFile;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.FixtureVersions;
import com.johnnyblabs.openspec.validation.ConfigValidationInspection;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The config inspection's missing-schema advisory and schema warning, held to what each captured release does with a
 * config that has no usable schema ({@code config-schema-default/scenarios.json}, from
 * {@code scripts/capture-config-schema-default.py}).
 *
 * <p>The advisory says the schema defaults to spec-driven: the capture shows it did exactly when the new change landed
 * in the project itself and {@code status} reported {@code spec-driven} (the capture's store names its own schema,
 * {@code store-flow}). The warning is the CLI's own: some captured command printed it. Each layout gets its own folder,
 * outside the test project's {@code openspec/} (which has {@code specs/} and {@code changes/}), so the inspection must
 * classify the config's own folder.
 */
public class ConfigSchemaDefaultContractTest extends OpenSpecIntegrationTestBase {

    private static final List<String> RELEASES = List.of("1.3.0", "1.5.0", "1.13.0", "1.13.1", "2.2.0", "2.3.0", "2.4.0",
            "2.4.1");
    private static final String ADVISORY = "OpenSpec config.yaml has no 'schema' field";
    private static final String CLI_WARNING = "Invalid 'schema' field in config (must be non-empty string)";
    /** The one case the plugin flags though no command warns: each stops on the pointer first (through 2.2.x). */
    private static final String UNWARNED_BAD_POINTER = "schema-empty-bad-pointer-config-only";

    /** The advisories each of these releases' layouts call for, as captured: a guard against a re-capture that changed outcomes. */
    private static final Map<String, Integer> ADVISORIES = Map.of("1.3.0", 47, "1.5.0", 33, "1.13.0", 33,
            "1.13.1", 30, "2.2.0", 30, "2.3.0", 32, "2.4.0", 32, "2.4.1", 32);

    private static List<String> versions() {
        return FixtureVersions.versionsWith("config-schema-default/scenarios.json", RELEASES);
    }

    private static List<JsonObject> layouts(String version) {
        JsonObject root = JsonParser.parseString(CliFixtures.text(version + "/config-schema-default/scenarios.json"))
                .getAsJsonObject();
        assertEquals(version, root.get("version").getAsString());
        List<JsonObject> out = new ArrayList<>();
        for (JsonElement e : root.getAsJsonArray("layouts")) out.add(e.getAsJsonObject());
        return out;
    }

    private void follow(String version) {
        CliDetectionService detection = new CliDetectionService(getProject());
        com.intellij.testFramework.ServiceContainerUtil.replaceService(getProject(), CliDetectionService.class,
                detection, getTestRootDisposable());
        CliDetectionTestSupport.fakeAvailable(detection, version);
    }

    /** The layout's project, built in its own folder: the config, and its planning folder with any store metadata. */
    private PsiFile build(String dir, JsonObject layout) throws Exception {
        if (!layout.get("planning").isJsonNull()) {
            String[] planning = layout.get("planning").getAsString().split("\\+");
            if (planning.length > 1) {
                myFixture.addFileToProject(dir + "/openspec/" + planning[0] + "/.openspec-store/store.yaml",
                        "version: 1\nid: demo\n");
            } else {
                myFixture.getTempDirFixture().findOrCreateDir(dir + "/openspec/" + planning[0]);
            }
        }
        return myFixture.addFileToProject(dir + "/openspec/config.yaml", layout.get("config").getAsString());
    }

    private static boolean defaulted(JsonObject layout) {
        if (!"project".equals(layout.has("change_in") && !layout.get("change_in").isJsonNull()
                ? layout.get("change_in").getAsString() : null)) return false;
        JsonObject status = layout.getAsJsonArray("runs").get(1).getAsJsonObject();
        if (status.get("exit").getAsInt() != 0) return false;
        return "spec-driven".equals(JsonParser.parseString(status.get("stdout").getAsString()).getAsJsonObject()
                .get("schemaName").getAsString());
    }

    private static boolean hasSchemaKey(String config) {
        return config.lines().anyMatch(l -> l.startsWith("schema:"));
    }

    private static boolean cliWarned(JsonObject layout) {
        for (JsonElement run : layout.getAsJsonArray("runs")) {
            JsonObject r = run.getAsJsonObject();
            if ((r.get("stderr").getAsString() + r.get("stdout").getAsString()).contains(CLI_WARNING)) return true;
        }
        return false;
    }

    public void testEveryReleaseCapturedTheSameLayouts() {
        List<String> names = null;
        for (String version : versions()) {
            List<String> these = layouts(version).stream().map(l -> l.get("name").getAsString()).toList();
            assertEquals(version, 58, these.size());
            if (names == null) names = these;
            assertEquals(version, names, these);
        }
    }

    public void testTheAdvisoryAndTheWarningFollowWhatEachReleaseDid() throws Exception {
        for (String version : versions()) {
            follow(version);
            Map<String, String> wrong = new LinkedHashMap<>();
            int advisories = 0;
            for (JsonObject layout : layouts(version)) {
                String name = layout.get("name").getAsString();
                String config = layout.get("config").getAsString();
                ProblemDescriptor[] problems = new ConfigValidationInspection().checkFile(
                        build(version + "-" + name, layout), InspectionManager.getInstance(getProject()), false);
                List<String> errors = Arrays.stream(problems)
                        .filter(p -> p.getHighlightType() == ProblemHighlightType.ERROR)
                        .map(ProblemDescriptor::getDescriptionTemplate).toList();
                if (!errors.isEmpty()) {
                    // Only the lifecycle alias, before 2.3.0 reads the config without the block, and the config
                    // captured as unparseable on purpose are unreadable.
                    boolean unreadable = name.startsWith("beside-lifecycle-")
                            && FixtureVersions.compare(version, "2.3.0") < 0 || name.startsWith("unparseable-");
                    if (!unreadable) wrong.put(name, "unexpected syntax error " + errors);
                    continue;
                }
                boolean advisory = Arrays.stream(problems).anyMatch(p -> p.getHighlightType() == ProblemHighlightType.INFORMATION
                        && p.getDescriptionTemplate().startsWith(ADVISORY));
                boolean warning = Arrays.stream(problems).anyMatch(p -> p.getHighlightType() == ProblemHighlightType.WARNING
                        && p.getDescriptionTemplate().equals(CLI_WARNING));
                boolean expectAdvisory = !hasSchemaKey(config) && defaulted(layout);
                boolean expectWarning = cliWarned(layout)
                        || name.equals(UNWARNED_BAD_POINTER) && FixtureVersions.compare(version, "2.3.0") < 0
                                && FixtureVersions.compare(version, "1.5.0") >= 0;
                if (advisory != expectAdvisory) wrong.put(name, "advisory " + advisory + ", the CLI defaulted " + expectAdvisory);
                if (warning != expectWarning) wrong.put(name + " (warning)", "warning " + warning + ", the CLI warned " + expectWarning);
                if (advisory) advisories++;
            }
            assertEquals(version + ": " + wrong, Map.of(), wrong);
            // A release captured later has no count here yet: the oracle above still holds it to its capture.
            if (ADVISORIES.containsKey(version)) {
                assertEquals(version + " advisories", ADVISORIES.get(version).intValue(), advisories);
            }
        }
    }

    private static final java.util.regex.Pattern IGNORED = java.util.regex.Pattern.compile(
            "^Warning: \\S+ declares store '(.*)', but this directory is a real OpenSpec root; the declaration is ignored\\.$",
            java.util.regex.Pattern.MULTILINE);
    private static final java.util.regex.Pattern REFUSED = java.util.regex.Pattern.compile(
            "^Warning: ignoring invalid store: field in \\S+ (\\(.*\\))\\.$", java.util.regex.Pattern.MULTILINE);

    /**
     * The store warning {@code new change} printed, as the editor words it (no prefix, the project's file name), or
     * null. {@code new change} warns wherever the pointer is read and not followed; where it's followed or stops the
     * run, it prints neither (only {@code update} still warns about a refused value there, from 2.3.0).
     */
    private static String storeWarning(JsonObject layout) {
        JsonObject create = layout.getAsJsonArray("runs").get(0).getAsJsonObject();
        String out = create.get("stderr").getAsString() + "\n" + create.get("stdout").getAsString();
        java.util.regex.Matcher ignored = IGNORED.matcher(out);
        if (ignored.find()) return "openspec/config.yaml declares store '" + ignored.group(1)
                + "', but this directory is a real OpenSpec root; the declaration is ignored.";
        java.util.regex.Matcher refused = REFUSED.matcher(out);
        if (refused.find()) return "ignoring invalid store: field in openspec/config.yaml " + refused.group(1) + ".";
        return null;
    }

    /** The store warnings each release's layouts call for, as captured: a guard against a re-capture that changed outcomes. */
    private static final Map<String, Integer> STORE_WARNINGS = Map.of("1.3.0", 0, "1.5.0", 32, "1.13.0", 32,
            "1.13.1", 29, "2.2.0", 29, "2.3.0", 31, "2.4.0", 31, "2.4.1", 31);

    /**
     * The editor marks the store: key exactly where {@code new change} warned, with its words: each layout, each
     * release. The key is the element marked, as a WARNING.
     */
    public void testTheStoreKeyIsMarkedWhereTheCliWarned() throws Exception {
        for (String version : versions()) {
            follow(version);
            Map<String, String> wrong = new LinkedHashMap<>();
            int marked = 0;
            for (JsonObject layout : layouts(version)) {
                String name = layout.get("name").getAsString();
                PsiFile file = build("store-" + version + "-" + name, layout);
                ProblemDescriptor[] problems = new ConfigValidationInspection().checkFile(
                        file, InspectionManager.getInstance(getProject()), false);
                List<ProblemDescriptor> store = Arrays.stream(problems)
                        .filter(p -> p.getDescriptionTemplate().contains("store")).toList();
                String expected = storeWarning(layout);
                String actual = store.isEmpty() ? null : store.get(0).getDescriptionTemplate();
                if (store.size() > 1) wrong.put(name, "marked " + store.size() + " times");
                if (!java.util.Objects.equals(expected, actual)) wrong.put(name, actual + " | the CLI: " + expected);
                if (!store.isEmpty()) {
                    marked++;
                    ProblemDescriptor p = store.get(0);
                    if (p.getHighlightType() != ProblemHighlightType.WARNING) wrong.put(name + " (type)", "" + p.getHighlightType());
                    if (!p.getPsiElement().getText().startsWith("store")) {
                        wrong.put(name + " (element)", p.getPsiElement().getText());
                    }
                }
            }
            assertEquals(version + ": " + wrong, Map.of(), wrong);
            if (STORE_WARNINGS.containsKey(version)) {
                assertEquals(version + " store warnings", STORE_WARNINGS.get(version).intValue(), marked);
            }
        }
    }

    /** The recorded difference stays as narrow as recorded: from 2.3.0 the CLI's update warns there too. */
    public void testTheUnwarnedBadPointerCaseIsOnlyBefore23() {
        for (String version : versions()) {
            JsonObject layout = layouts(version).stream()
                    .filter(l -> l.get("name").getAsString().equals(UNWARNED_BAD_POINTER)).findFirst().orElseThrow();
            boolean stores = FixtureVersions.compare(version, "1.5.0") >= 0;
            boolean warned = cliWarned(layout);
            assertEquals(version, !stores || FixtureVersions.compare(version, "2.3.0") >= 0, warned);
            JsonArray runs = layout.getAsJsonArray("runs");
            if (stores) assertEquals(version + ": the pointer stops new change", 1,
                    runs.get(0).getAsJsonObject().get("exit").getAsInt());
        }
    }
}

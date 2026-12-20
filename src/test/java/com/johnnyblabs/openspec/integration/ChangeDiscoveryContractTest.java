package com.johnnyblabs.openspec.integration;

import com.johnnyblabs.openspec.util.FixtureVersions;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.johnnyblabs.openspec.actions.OpenSpecListAction;
import com.johnnyblabs.openspec.model.Change;
import com.johnnyblabs.openspec.services.ChangeService;
import com.johnnyblabs.openspec.validation.BuiltInValidator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Contract test: the change folders the plugin finds, against what each release found in the same tree
 * ({@code fixtures/cli/<v>/change-discovery/cases.json}, from {@code scripts/capture-change-discovery.py}).
 * <ul>
 *   <li>the active list equals {@code list --json}'s changes: hidden ones kept;</li>
 *   <li>the archived list equals {@code list --archived --json}'s archived changes (1.14.0+; earlier releases refuse
 *       the option, and their refusal is checked);</li>
 *   <li>the changes the built-in validator's run over every change visits, following the release, equal
 *       {@code validate --all --json}'s change items: hidden ones skipped, and before 1.6.0 one with no proposal.</li>
 * </ul>
 * A platform test, since {@link ChangeService} reads the VFS; it runs in the plain suite, like the other platform
 * contract tests.
 */
public class ChangeDiscoveryContractTest extends OpenSpecIntegrationTestBase {

    static final List<String> RELEASES = FixtureVersions.versionsWith("change-discovery",
            List.of("1.3.0", "1.5.0", "1.6.0", "1.7.0", "1.13.2", "1.14.0", "2.3.0", "2.4.0", "2.4.1"));
    static final Set<String> CASES = Set.of("mixed", "archive-hidden-only");
    static final String ARCHIVED_FLAG_SINCE = "1.14.0";

    private static JsonObject cases(String release) throws IOException {
        JsonObject capture = JsonParser.parseString(Files.readString(
                Path.of("src/test/resources/fixtures/cli", release, "change-discovery", "cases.json"))).getAsJsonObject();
        assertEquals(release, capture.get("cliVersion").getAsString());
        return capture.getAsJsonObject("cases");
    }

    /** The case's input tree, written as the whole {@code openspec/} folder. */
    private void materialize(JsonObject files) throws IOException {
        VirtualFile openspec = myFixture.findFileInTempDir("openspec");
        if (openspec != null) {
            WriteAction.runAndWait(() -> {
                for (VirtualFile child : openspec.getChildren()) child.delete(this);
            });
        }
        for (Map.Entry<String, JsonElement> f : files.entrySet()) {
            myFixture.addFileToProject(f.getKey(), f.getValue().getAsString());
        }
        VfsUtil.markDirtyAndRefresh(false, true, true, myFixture.findFileInTempDir("openspec"));
    }

    private static JsonObject run(JsonObject c, String name) {
        return c.getAsJsonObject("runs").getAsJsonObject(name);
    }

    private static Set<String> names(JsonObject run, boolean archived) {
        Set<String> out = new TreeSet<>();
        for (JsonElement e : JsonParser.parseString(run.get("stdout").getAsString()).getAsJsonObject()
                .getAsJsonArray("changes")) {
            JsonObject change = e.getAsJsonObject();
            boolean isArchived = change.has("archived") && change.get("archived").getAsBoolean();
            if (isArchived == archived) out.add(change.get("name").getAsString());
        }
        return out;
    }

    private static Set<String> validatedChanges(JsonObject run) {
        Set<String> out = new TreeSet<>();
        for (JsonElement e : JsonParser.parseString(run.get("stdout").getAsString()).getAsJsonObject()
                .getAsJsonArray("items")) {
            JsonObject item = e.getAsJsonObject();
            if ("change".equals(item.get("type").getAsString())) out.add(item.get("id").getAsString());
        }
        return out;
    }

    private static Set<String> namesOf(List<Change> changes) {
        Set<String> out = new TreeSet<>();
        changes.forEach(c -> out.add(c.getName()));
        return out;
    }

    public void testEveryReleaseFindsTheChangesThePluginFinds() throws IOException {
        Map<String, JsonObject> files = new TreeMap<>();
        for (String release : RELEASES) {
            JsonObject cases = cases(release);
            assertEquals(release, CASES, cases.keySet());
            for (String name : CASES) {
                JsonObject tree = cases.getAsJsonObject(name).getAsJsonObject("files");
                JsonObject first = files.putIfAbsent(name, tree);
                assertEquals(name + ": every release captured the same tree", first == null ? tree : first, tree);
            }
        }

        ChangeService service = getProject().getService(ChangeService.class);
        List<String> wrong = new ArrayList<>();
        int compared = 0;
        for (String name : CASES) {
            materialize(files.get(name));
            Set<String> active = namesOf(service.getActiveChanges());
            Set<String> archived = namesOf(service.getArchivedChanges());
            for (String release : RELEASES) {
                JsonObject c = cases(release).getAsJsonObject(name);
                String at = release + "/" + name;

                Set<String> listed = names(run(c, "list"), false);
                if (!listed.equals(active)) wrong.add(at + " list: " + listed + " vs " + active);

                JsonObject listArchived = run(c, "listArchived");
                if (com.johnnyblabs.openspec.util.CliVersion.atLeast(release, ARCHIVED_FLAG_SINCE)) {
                    Set<String> cli = names(listArchived, true);
                    if (!cli.equals(archived)) wrong.add(at + " list --archived: " + cli + " vs " + archived);
                } else {
                    assertTrue(at + ": refuses --archived", listArchived.get("exit").getAsInt() != 0
                            && listArchived.get("stderr").getAsString().contains("--archived"));
                }

                Set<String> validated = new TreeSet<>();
                for (Change change : service.getActiveChanges()) {
                    if (BuiltInValidator.validatedByAll(change, release)) validated.add(change.getName());
                }
                Set<String> cli = validatedChanges(run(c, "validateAll"));
                if (!cli.equals(validated)) wrong.add(at + " validate --all: " + cli + " vs " + validated);
                compared++;
            }
        }
        assertEquals(String.join("\n", wrong), List.of(), wrong);
        assertEquals(RELEASES.size() * CASES.size(), compared);
    }

    /** The cases hold what they are meant to, so a re-capture that loses one can't pass on nothing. */
    public void testTheCapturesHoldEachRule() throws IOException {
        JsonObject newest = cases(RELEASES.getLast()).getAsJsonObject("mixed");
        assertTrue(names(run(newest, "list"), false).contains(".draft"));
        assertEquals(Set.of("2026-01-01-archived"), names(run(newest, "listArchived"), true));
        assertEquals(Set.of("add-visible", "no-proposal"), validatedChanges(run(newest, "validateAll")));
        assertEquals(Set.of("add-visible"), validatedChanges(run(cases("1.5.0").getAsJsonObject("mixed"), "validateAll")));
        for (String release : RELEASES) {
            JsonObject draft = run(cases(release).getAsJsonObject("mixed"), "validateDraft");
            assertEquals(release + ": a named hidden change is validated", Set.of(".draft"), validatedChanges(draft));
        }
    }

    public void testTheListActionShowsHiddenActiveChangesButNotHiddenArchivedFolders() throws IOException {
        materialize(cases(RELEASES.getLast()).getAsJsonObject("mixed").getAsJsonObject("files"));
        String listing = OpenSpecListAction.listing(getProject());
        String active = listing.substring(listing.indexOf("=== Active Changes ==="), listing.indexOf("=== Archive ==="));
        String archive = listing.substring(listing.indexOf("=== Archive ==="));
        assertTrue(listing, active.contains("  .draft\n"));
        assertTrue(listing, archive.contains("  2026-01-01-archived\n"));
        assertFalse(listing, archive.contains(".trash"));
    }
}

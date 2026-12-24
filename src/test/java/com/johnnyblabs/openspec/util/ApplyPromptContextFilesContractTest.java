package com.johnnyblabs.openspec.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.services.TaskProgress;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The full apply prompt built from every captured {@code instructions apply --json} answer in {@code lifecycle-apply/},
 * on each release that has them. Each case's project is rebuilt from its {@code layout.json} and the answer's paths are
 * mapped onto it, so the prompt reads the files the CLI listed. File contents, order, instruction and state come from
 * the capture; only the tracked task files of a ready change are an expected table.
 */
@CliFixtureSuite
class ApplyPromptContextFilesContractTest {

    private static final String FIXTURE_ROOT = "/fixture/demo-project";
    private static final List<String> RELEASES = List.of("1.3.0", "1.8.0", "1.14.0", "2.1.1", "2.2.0", "2.3.0", "2.4.0", "2.4.1");
    private static final List<String> CASES = List.of("ready", "all-done", "requires-missing", "tasks-no-checkbox",
            "full-spec-driven", "custom-tracks-file", "custom-tracks-all-done", "custom-tracks-decoy-tasks",
            "tracks-missing", "tracks-glob", "tracks-glob-all-done", "no-tracks", "custom-create-artifact");

    /** Where a ready change's tasks are marked: the tracked files, relative to the change. */
    private static final Map<String, List<String>> TRACKED_WHEN_READY = Map.of(
            "ready", List.of("tasks.md"),
            "full-spec-driven", List.of("tasks.md"),
            "custom-tracks-file", List.of("todo.md"),
            "custom-tracks-decoy-tasks", List.of("todo.md"),
            "tracks-glob", List.of("todo/a.md", "todo/b.md"),
            "no-tracks", List.of(),
            "custom-create-artifact", List.of("create.md"));

    /** Files in some cases that the schema neither lists nor tracks. */
    private static final List<String> STRAYS = List.of("Stray notes.", "- [ ] decoy");

    @TempDir
    Path temp;

    private record Case(String release, String name, Path changeDir, ApplyContext context, ApplyState state,
                        String prompt, JsonObject answer, JsonObject files) {
    }

    private Case replay(String release, String name) throws IOException {
        String dir = release + "/lifecycle-apply/" + name + "/";
        Path root = Files.createDirectories(temp.resolve(release).resolve(name));
        String rootText = root.toString().replace('\\', '/');
        JsonObject layout = JsonParser.parseString(CliFixtures.text(dir + "layout.json")).getAsJsonObject();
        JsonObject files = layout.getAsJsonObject("files");
        for (Map.Entry<String, JsonElement> f : files.entrySet()) {
            Path target = Path.of(rootText + f.getKey().substring(FIXTURE_ROOT.length()));
            Files.createDirectories(target.getParent());
            Files.writeString(target, f.getValue().getAsString());
        }
        String answerText = CliFixtures.text(dir + "instructions-apply.json").replace(FIXTURE_ROOT, rootText);
        JsonObject answer = JsonParser.parseString(answerText).getAsJsonObject();
        Path changeDir = root.resolve("openspec/changes/demo");
        ApplyContext context = TaskProgress.withTrackedFiles(ApplyContext.of(answer), changeDir, root.resolve("openspec"),
                TaskFiles.Reading.at(release));
        ApplyState state = ApplyState.read(new CliRunner.CliResult(0, answerText, ""));
        String prompt = ApplyPromptBuilder.build("demo", changeDir.toString(), ApplyInputs.of(answer), true, context);
        return new Case(release, name, changeDir, context, state, prompt, answer, files);
    }

    private List<Case> everyCase() throws IOException {
        List<Case> cases = new ArrayList<>();
        for (String release : FixtureVersions.versionsWith("lifecycle-apply", RELEASES)) {
            for (String name : CASES) cases.add(replay(release, name));
        }
        return cases;
    }

    private static String content(Case c, String relative) {
        return c.files.get(FIXTURE_ROOT + "/openspec/changes/demo/" + relative).getAsString();
    }

    @Test
    void everyListedFileIsIncludedUnderItsArtifactInTheAnswersOrder() throws IOException {
        int files = 0;
        for (Case c : everyCase()) {
            String at = c.release + " " + c.name;
            JsonObject listed = c.answer.getAsJsonObject("contextFiles");
            int from = 0;
            for (Map.Entry<String, JsonElement> artifact : listed.entrySet()) {
                int heading = c.prompt.indexOf("## " + artifact.getKey() + "\n", from);
                assertTrue(heading >= from, at + ": " + artifact.getKey() + " in the answer's order\n" + c.prompt);
                from = heading + 1;
                List<String> paths = new ArrayList<>();
                if (artifact.getValue().isJsonArray()) {
                    artifact.getValue().getAsJsonArray().forEach(p -> paths.add(p.getAsString()));
                } else {
                    // 1.3.0: one path per artifact, a glob for specs, which the prompt expands.
                    paths.addAll(TaskFiles.matching(c.changeDir, artifact.getValue().getAsString()
                            .substring(c.changeDir.toString().replace('\\', '/').length() + 1)).stream()
                            .map(Path::toString).toList());
                    assertFalse(paths.isEmpty(), at + ": the 1.3.0 path names files");
                }
                for (String path : paths) {
                    String relative = ApplyPromptBuilder.label(path, c.changeDir.toString());
                    assertTrue(c.prompt.contains("### " + relative + "\n\n" + content(c, relative)), at + ": " + relative);
                    files++;
                }
            }
            for (String stray : STRAYS) assertFalse(c.prompt.contains(stray), at + ": no file the CLI doesn't name");
        }
        assertTrue(files >= 150, "context files checked: " + files);
    }

    @Test
    void the130GlobIsReadAsEveryCapabilityInOrder() throws IOException {
        Case c = replay("1.3.0", "full-spec-driven");
        assertTrue(c.answer.getAsJsonObject("contextFiles").get("specs").isJsonPrimitive(), "1.3.0 gives a pattern");
        int a = c.prompt.indexOf("### specs/cap-a/spec.md");
        int b = c.prompt.indexOf("### specs/cap-b/spec.md");
        assertTrue(a > 0 && b > a, c.prompt);
    }

    @Test
    void theInstructionIsCarriedAsOpenSpecsAndTheClosingFollowsTheState() throws IOException {
        int ready = 0;
        for (Case c : everyCase()) {
            String at = c.release + " " + c.name;
            String instruction = c.answer.get("instruction").getAsString().strip();
            int heading = c.prompt.indexOf(ApplyPromptBuilder.INSTRUCTION_HEADING);
            assertTrue(heading > 0, at);
            assertTrue(c.prompt.indexOf("don't replace it.\n\n" + instruction + "\n\n", heading) > heading, at);
            String closing = c.prompt.substring(c.prompt.lastIndexOf("---\n\n") + 5);
            switch (c.state.state()) {
                // As the apply workflow does: blocked pauses, all done reports; neither implements or marks tasks.
                case BLOCKED -> assertTrue(closing.startsWith("OpenSpec reports that this change can't be applied yet. "
                        + "Follow its instruction above: don't implement anything or mark tasks"), at + "\n" + closing);
                case ALL_DONE -> assertTrue(closing.startsWith("OpenSpec reports that every tracked task is done. Follow "
                        + "its instruction above: don't implement further or mark tasks."), at + "\n" + closing);
                case READY -> {
                    List<String> tracked = TRACKED_WHEN_READY.get(c.name);
                    assertNotNull(tracked, at + ": a ready case the table doesn't cover");
                    assertEquals(tracked, ApplyPromptBuilder.trackedNames(c.context, c.changeDir.toString()), at);
                    assertFalse(closing.contains("implement anything"), at);
                    if (tracked.isEmpty()) {
                        assertTrue(closing.contains("tracks no tasks"), at + "\n" + closing);
                    } else {
                        assertTrue(closing.contains("in " + ApplyPromptBuilder.joinedNames(tracked) + " as you finish"),
                                at + "\n" + closing);
                    }
                    ready++;
                }
            }
        }
        assertTrue(ready >= 40, "ready cases: " + ready);
    }

    @Test
    void aTrackedFileTheCliDoesntListIsIncludedOnceUnderTasks() throws IOException {
        for (String release : FixtureVersions.versionsWith("lifecycle-apply", RELEASES)) {
            Case custom = replay(release, "custom-tracks-decoy-tasks");
            int tasks = custom.prompt.indexOf(ApplyPromptBuilder.TASKS_HEADING + "\n");
            assertTrue(tasks > 0, release + "\n" + custom.prompt);
            assertTrue(custom.prompt.indexOf("### todo.md\n\n" + content(custom, "todo.md"), tasks) > tasks, release);

            Case spec = replay(release, "full-spec-driven");
            assertEquals(1, count(spec.prompt, "### tasks.md\n"), release + ": tasks.md, a context file, isn't repeated");
        }
    }

    private static String rebuilt(Case c) {
        return ApplyPromptBuilder.build("demo", c.changeDir.toString(), ApplyInputs.of(c.answer), true, c.context);
    }

    @Test
    void aListedFileThatsGoneBeforeThePromptIsNamedNotDropped() throws IOException {
        Case c = replay("2.4.1", "ready");
        Files.delete(c.changeDir.resolve("proposal.md"));
        String prompt = rebuilt(c);
        assertTrue(prompt.contains("## proposal\n\n" + ApplyPromptBuilder.notIncluded("proposal.md", "it no longer exists")),
                prompt);
    }

    @Test
    void the130GlobMatchesASpecDirectlyUnderSpecs() throws IOException {
        // `**/` is zero or more folders, as 1.3.0's own check and later releases' glob library read it.
        Case c = replay("1.3.0", "full-spec-driven");
        Files.writeString(c.changeDir.resolve("specs/top.md"), "Top-level spec.\n");
        assertTrue(rebuilt(c).contains("### specs/top.md\n\nTop-level spec.\n"), rebuilt(c));
    }

    /**
     * Before 1.13.2 the CLI reads a glob {@code apply.tracks} as one path and tracks nothing (blocked, the file is
     * missing), so the prompt includes and names none of the glob's files; from 1.14.0 the tasks' {@code sourcePath}
     * names them.
     */
    @Test
    void aGlobTracksBefore1132IsntNamedOrIncluded() throws IOException {
        int before = 0;
        int after = 0;
        for (String release : FixtureVersions.versionsWith("lifecycle-apply", RELEASES)) {
            Case c = replay(release, "tracks-glob");
            List<String> named = ApplyPromptBuilder.trackedNames(c.context, c.changeDir.toString());
            if (CliVersion.atLeast(release, "1.13.2")) {
                assertEquals(List.of("todo/a.md", "todo/b.md"), named, release);
                assertTrue(c.prompt.contains("### todo/a.md\n"), release + "\n" + c.prompt);
                after++;
            } else {
                assertEquals(ApplyState.State.BLOCKED, c.state.state(), release);
                assertEquals(List.of(), c.context.trackedFiles(), release);
                assertEquals(List.of(), named, release);
                assertFalse(c.prompt.contains("todo/a.md"), release + "\n" + c.prompt);
                assertFalse(c.prompt.contains("todo/b.md"), release + "\n" + c.prompt);
                before++;
            }
        }
        assertTrue(before >= 2 && after >= 6, before + " before 1.13.2, " + after + " after");
    }

    @Test
    void theSavePathHintNamesTheTrackedFiles() throws IOException {
        Case custom = replay("2.4.1", "custom-tracks-decoy-tasks");
        List<String> tracked = ApplyPromptBuilder.trackedNames(custom.context, custom.changeDir.toString());
        assertTrue(ApplyPromptBuilder.appendSavePathHint("p", "/c", tracked).endsWith("Save task progress to: /c/todo.md"));
        Case glob = replay("2.4.1", "tracks-glob");
        assertTrue(ApplyPromptBuilder.appendSavePathHint("p", "/c",
                        ApplyPromptBuilder.trackedNames(glob.context, glob.changeDir.toString()))
                .endsWith("Save task progress to: /c/todo/a.md, /c/todo/b.md"));
        Case none = replay("2.4.1", "no-tracks");
        assertEquals("p", ApplyPromptBuilder.appendSavePathHint("p", "/c",
                ApplyPromptBuilder.trackedNames(none.context, none.changeDir.toString())));
        assertEquals(List.of("tasks.md"), ApplyPromptBuilder.trackedNames(null, "/c"), "no answer: tasks.md, as before");
    }

    @Test
    void aPatternThatMatchesNothingNowIsNamed() throws IOException {
        Case c = replay("1.3.0", "full-spec-driven");
        try (java.util.stream.Stream<Path> specs = Files.walk(c.changeDir.resolve("specs"))) {
            for (Path p : specs.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
        }
        assertTrue(rebuilt(c).contains("## specs\n\n" + ApplyPromptBuilder.notIncluded("specs/**/*.md",
                "it matches no file now")), rebuilt(c));
    }

    @Test
    void aPatternOutsideTheChangeIsNamedNotExpanded() throws IOException {
        Case c = replay("1.3.0", "full-spec-driven");
        String outside = temp.resolve("elsewhere").toString().replace('\\', '/') + "/**/*.md";
        ApplyContext moved = new ApplyContext(c.context.state(), c.context.instruction(), c.context.changeDir(),
                List.of(new ApplyContext.Entry("specs", List.of(outside), true)), c.context.taskSources(),
                c.context.trackingConfigured(), c.context.trackedFiles());
        String prompt = ApplyPromptBuilder.build("demo", c.changeDir.toString(), null, true, moved);
        assertTrue(prompt.contains(ApplyPromptBuilder.notIncluded(outside, "it's outside the change, so it isn't expanded")),
                prompt);
    }

    @Test
    void aListedFileThatCantBeReadIsNamed() throws IOException {
        org.junit.jupiter.api.Assumptions.assumeTrue(
                java.nio.file.FileSystems.getDefault().supportedFileAttributeViews().contains("posix"), "POSIX permissions");
        Case c = replay("2.4.1", "ready");
        Path proposal = c.changeDir.resolve("proposal.md");
        Files.setPosixFilePermissions(proposal, java.util.Set.of());
        try {
            org.junit.jupiter.api.Assumptions.assumeFalse(Files.isReadable(proposal), "running as a user who reads anything");
            assertTrue(rebuilt(c).contains(ApplyPromptBuilder.notIncluded("proposal.md", "it can't be read")), rebuilt(c));
        } finally {
            Files.setPosixFilePermissions(proposal, java.nio.file.attribute.PosixFilePermissions.fromString("rw-r--r--"));
        }
    }

    @Test
    void anArtifactListedWithNoPathIsSkippedAndThePromptStillBuilds() throws IOException {
        Case c = replay("2.4.1", "ready");
        JsonObject answer = c.answer.deepCopy();
        answer.getAsJsonObject("contextFiles").add("design", new com.google.gson.JsonArray());
        ApplyContext context = ApplyContext.of(answer);
        assertEquals(List.of("proposal", "specs", "tasks"),
                context.contextFiles().stream().map(ApplyContext.Entry::artifactId).toList());
        assertFalse(ApplyPromptBuilder.build("demo", c.changeDir.toString(), null, true, context).contains("## design"));
    }

    @Test
    void theTrackedFileThroughASymbolicLinkIsTheSameFile() throws IOException {
        // The plugin opens the project through a link; the CLI answers with the real path (1.8.0, no sourcePath).
        Case c = replay("1.8.0", "full-spec-driven");
        Path root = temp.resolve("1.8.0").resolve("full-spec-driven");
        Path link = Files.createSymbolicLink(temp.resolve("linked"), root);
        Path linkedChange = link.resolve("openspec/changes/demo");
        ApplyContext context = TaskProgress.withTrackedFiles(ApplyContext.of(c.answer), linkedChange,
                link.resolve("openspec"), TaskFiles.Reading.at("1.8.0"));
        String prompt = ApplyPromptBuilder.build("demo", linkedChange.toString(), null, true, context);
        assertEquals(1, count(prompt, "### tasks.md\n"), prompt);
        assertEquals(List.of("tasks.md"), ApplyPromptBuilder.trackedNames(context, linkedChange.toString()));
        assertTrue(prompt.contains("in tasks.md as you finish it"), prompt);
        // From 1.8.0 the listed files are canonical while the change folder the CLI names can go through the link, so
        // the tasks file resolved from that folder is the listed one in another form: still one file.
        JsonObject throughLink = c.answer.deepCopy();
        throughLink.addProperty("changeDir", linkedChange.toString().replace('\\', '/'));
        ApplyContext mixed = TaskProgress.withTrackedFiles(ApplyContext.of(throughLink), linkedChange,
                link.resolve("openspec"), TaskFiles.Reading.at("1.8.0"));
        String mixedPrompt = ApplyPromptBuilder.build("demo", linkedChange.toString(), null, true, mixed);
        assertEquals(1, count(mixedPrompt, "### tasks.md\n"), mixedPrompt);
        assertTrue(mixedPrompt.contains("in tasks.md as you finish it"), mixedPrompt);
    }

    @Test
    void contextFilesInTheRealPathFormAreLabelledByTheChangeTheAnswerNames() throws IOException {
        // From 2.x the CLI canonicalizes the files it lists; the change folder it names can still go through a link.
        Case c = replay("2.4.1", "ready");
        Path link = Files.createSymbolicLink(temp.resolve("linked-2.4.1"), temp.resolve("2.4.1").resolve("ready"));
        JsonObject answer = c.answer.deepCopy();
        String linkedChange = link.resolve("openspec/changes/demo").toString().replace('\\', '/');
        answer.addProperty("changeDir", linkedChange);
        ApplyContext context = ApplyContext.of(answer);
        String prompt = ApplyPromptBuilder.build("demo", linkedChange, null, true, context);
        assertTrue(prompt.contains("### proposal.md\n\n" + content(c, "proposal.md")), prompt);
        assertTrue(prompt.contains("in tasks.md as you finish it"), prompt);
    }

    @Test
    void withNoTrackedFileFoundTheClosingNamesTheTasksFile() {
        // Before 1.14.0 an answer doesn't say; when the schema can't be read either, the workflow's own words.
        assertTrue(ApplyPromptBuilder.closing(ApplyState.State.READY, List.of(), false).contains("in the tasks file as you"));
        assertTrue(ApplyPromptBuilder.closing(ApplyState.State.READY, List.of(), true).contains("tracks no tasks"));
    }

    @Test
    void anAbsoluteTrackedPathIsGivenAsIs() {
        assertTrue(ApplyPromptBuilder.appendSavePathHint("p", "/c", List.of("/elsewhere/todo.md"))
                .endsWith("Save task progress to: /elsewhere/todo.md"));
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + 1)) n++;
        return n;
    }
}

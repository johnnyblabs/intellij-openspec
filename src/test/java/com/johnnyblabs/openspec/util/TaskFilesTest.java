package com.johnnyblabs.openspec.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The no-CLI port's rules the captures don't reach: where the schema name comes from, names that leave
 * {@code schemas/}, and the glob forms ({@code ?}, {@code **} not followed by a slash, dot names). The captured
 * layouts are compared with 2.3.0 in {@code TaskProgressContractTest}.
 */
class TaskFilesTest {

    @TempDir
    Path root;

    private Path openspec() {
        return root.resolve("openspec");
    }

    private Path change(String name) throws IOException {
        return Files.createDirectories(openspec().resolve("changes").resolve(name));
    }

    private void schema(String name, String tracks) throws IOException {
        Path dir = Files.createDirectories(openspec().resolve("schemas").resolve(name));
        Files.writeString(dir.resolve("schema.yaml"), "name: " + name + "\nversion: 1\nartifacts:\n"
                + "  - id: tasks\n    generates: \"" + tracks + "\"\napply:\n  tracks: \"" + tracks + "\"\n");
    }

    private static Path write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        return Files.writeString(file, text);
    }

    @Test
    void theProjectsSchemaIsUsedWhenTheChangeNamesNone() throws IOException {
        schema("todo", "todo.md");
        write(openspec().resolve("config.yaml"), "schema: todo\n");
        Path c = change("c");
        write(c.resolve("todo.md"), "- [x] a\n- [ ] b\n");
        assertArrayEquals(new int[]{1, 2}, TaskFiles.count(TaskFiles.applySide(c, openspec()).files()));
        assertArrayEquals(new int[]{1, 2}, TaskFiles.count(TaskFiles.listSide(c, openspec())));
    }

    @Test
    void theChangesSchemaWinsOverTheProjects() throws IOException {
        schema("todo", "todo.md");
        write(openspec().resolve("config.yaml"), "schema: spec-driven\n");
        Path c = change("c");
        write(c.resolve(".openspec.yaml"), "schema: todo\n");
        write(c.resolve("todo.md"), "- [ ] a\n");
        write(c.resolve("tasks.md"), "- [x] t\n- [x] u\n");
        assertArrayEquals(new int[]{0, 1}, TaskFiles.count(TaskFiles.applySide(c, openspec()).files()));
    }

    /** A reading at the target release whose global data folder is the test's own (no user schemas). */
    private TaskFiles.Reading reading() throws IOException {
        return new TaskFiles.Reading(PluginVersions.targetCliVersion(), Files.createDirectories(root.resolve("data")));
    }

    @Test
    void aConfigsTrailingYamlExtensionIsDropped() throws IOException {
        schema("todo", "todo.md");
        write(openspec().resolve("config.yaml"), "schema: todo.yaml\n");
        Path c = change("c");
        write(c.resolve("todo.md"), "- [ ] a\n");
        assertEquals(List.of(c.resolve("todo.md")), TaskFiles.applySide(c, openspec(), reading()).files());
    }

    /** From 1.4.0 a change's own name is used as written, and no schema is named todo.yaml: the CLI refuses it. */
    @Test
    void aChangesTrailingYamlExtensionIsRefused() throws IOException {
        schema("todo", "todo.md");
        Path c = change("c");
        write(c.resolve(".openspec.yaml"), "schema: todo.yaml\n");
        write(c.resolve("todo.md"), "- [ ] a\n");
        assertFalse(TaskFiles.applySide(c, openspec(), reading()).answered());
        assertEquals(List.of(c.resolve("tasks.md")), TaskFiles.listSide(c, openspec(), reading()));
    }

    @Test
    void aConfigNameThatLeavesSchemasIsNoSchema() throws IOException {
        Files.createDirectories(openspec().resolve("schemas")); // so the ".." path would resolve without the guard
        Files.createDirectories(root.resolve("outside"));
        Files.writeString(root.resolve("outside/schema.yaml"), "name: x\napply:\n  tracks: todo.md\n");
        write(openspec().resolve("config.yaml"), "schema: ../../outside\n");
        Path c = change("c");
        write(c.resolve("todo.md"), "- [ ] a\n");
        write(c.resolve("tasks.md"), "- [x] t\n");
        assertNull(TaskFiles.schema(c, openspec()));
        assertEquals(List.of(c.resolve("tasks.md")), TaskFiles.applySide(c, openspec(), reading()).files(),
                "unresolvable: tasks.md");
        assertEquals(List.of(c.resolve("tasks.md")), TaskFiles.listSide(c, openspec(), reading()));
    }

    @Test
    void aChangeNameThatLeavesSchemasIsRefused() throws IOException {
        Files.createDirectories(root.resolve("outside"));
        Files.writeString(root.resolve("outside/schema.yaml"), "name: x\napply:\n  tracks: todo.md\n");
        Path c = change("c");
        write(c.resolve(".openspec.yaml"), "schema: ../../outside\n");
        write(c.resolve("tasks.md"), "- [x] t\n");
        assertFalse(TaskFiles.applySide(c, openspec(), reading()).answered());
        assertEquals(List.of(c.resolve("tasks.md")), TaskFiles.listSide(c, openspec(), reading()));
    }

    /** A change naming no schema there is: refused, unless the user's global schemas have it (not read: tasks.md). */
    @Test
    void anUnknownChangeSchemaIsRefusedUnlessTheUserHasIt() throws IOException {
        Path c = change("c");
        write(c.resolve(".openspec.yaml"), "schema: nowhere\n");
        write(c.resolve("tasks.md"), "- [x] t\n");
        TaskFiles.Reading reading = reading();
        assertFalse(TaskFiles.applySide(c, openspec(), reading).answered());
        write(reading.dataDir().resolve("schemas/nowhere/schema.yaml"), "name: nowhere\n");
        assertArrayEquals(new int[]{1, 1}, TaskFiles.count(TaskFiles.applySide(c, openspec(), reading).files()));
    }

    @Test
    void aMissingFileCountsNothing() throws IOException {
        Path c = change("c");
        assertArrayEquals(new int[]{0, 0}, TaskFiles.count(List.of(c.resolve("tasks.md"))));
        assertNull(TaskFiles.count(null));
    }

    @Test
    void aPathOutsideTheChangeIsReadBefore180AndRefusedFromIt() throws IOException {
        schema("escape", "../other/tasks.md");
        Path c = change("c");
        write(c.resolve(".openspec.yaml"), "schema: escape\n");
        write(change("other").resolve("tasks.md"), "- [ ] a\n");
        // From 1.8.0 (the target too) the schema doesn't load: no answer, and list counts tasks.md.
        assertFalse(TaskFiles.applySide(c, openspec()).answered());
        assertFalse(TaskFiles.applySide(c, openspec(), at("1.8.0")).answered());
        assertEquals(List.of(c.resolve("tasks.md")), TaskFiles.listSide(c, openspec(), at("1.8.0")));
        // Before it, path.join reads the file outside the change, on both sides.
        Path outside = openspec().resolve("changes/other/tasks.md").normalize();
        assertEquals(List.of(outside), TaskFiles.applySide(c, openspec(), at("1.7.0")).files());
        assertEquals(List.of(outside), TaskFiles.listSide(c, openspec(), at("1.7.0")));
        assertEquals(List.of("../other/tasks.md"), TaskFiles.trackedTaskFiles(c, openspec(), at("1.7.0")));
    }

    /**
     * A drive-letter value before 1.8.0: Node's POSIX {@code path.join} keeps it as a name in the change, its win32 one
     * makes a path that can't exist, so on Windows it names no file.
     */
    @Test
    void aDriveLetterTracksIsANameOnPosixAndNoFileOnWindows() throws IOException {
        schema("drive", "C:\\\\todo.md");
        Path c = change("c");
        write(c.resolve(".openspec.yaml"), "schema: drive\n");
        write(c.resolve("todo.md"), "- [ ] a\n");
        if (java.io.File.separatorChar == '\\') {
            assertEquals(List.of(), TaskFiles.applySide(c, openspec(), at("1.7.0")).files());
            // A drive path to a file that exists is still no file: win32 path.join puts it under the change.
            Path real = write(openspec().resolve("real.md"), "- [ ] real\n");
            schema("drive", real.toAbsolutePath().toString().replace("\\", "\\\\"));
            assertEquals(List.of(), TaskFiles.applySide(c, openspec(), at("1.7.0")).files());
        } else {
            write(c.resolve("C:\\todo.md"), "- [ ] literal\n");
            assertEquals(List.of(c.resolve("C:\\todo.md")), TaskFiles.applySide(c, openspec(), at("1.7.0")).files());
        }
        assertFalse(TaskFiles.applySide(c, openspec(), at("1.8.0")).answered(), "refused from 1.8.0");
    }

    /**
     * A detected CLI whose version can't be read is read by the target release, but without the 1.8.0 path rule: the
     * CLI it runs may track {@code /todo.md}, so the plugin joins it rather than refuse a schema that CLI may accept.
     */
    @Test
    void anUnknownCliVersionDoesNotRefuseAPathField() throws IOException {
        schema("abs", "/todo.md");
        Path c = change("c");
        write(c.resolve(".openspec.yaml"), "schema: abs\n");
        write(c.resolve("todo.md"), "- [ ] a\n");
        assertFalse(TaskFiles.applySide(c, openspec()).answered(), "the target release refuses it");
        TaskFiles.Reading unknown = new TaskFiles.Reading(PluginVersions.targetCliVersion(), openspec().resolve("data"), true);
        assertEquals(List.of(c.resolve("todo.md")), TaskFiles.applySide(c, openspec(), unknown).files());
        assertEquals(List.of(c.resolve("todo.md")), TaskFiles.listSide(c, openspec(), unknown));
    }

    /**
     * A leading backslash before 1.8.0: win32 {@code path.join} drops it, so on Windows {@code \\todo.md} is
     * {@code todo.md} in the change; on POSIX it's a name of its own, which no file has here (blocked).
     */
    @Test
    void aLeadingBackslashIsDroppedOnlyOnWindows() throws IOException {
        schema("backslash", "\\\\todo.md");
        Path c = change("c");
        write(c.resolve(".openspec.yaml"), "schema: backslash\n");
        write(c.resolve("todo.md"), "- [ ] a\n");
        List<Path> files = TaskFiles.applySide(c, openspec(), at("1.7.0")).files();
        if (java.io.File.separatorChar == '\\') assertEquals(List.of(c.resolve("todo.md")), files);
        else assertEquals(List.of(), files);
        assertFalse(TaskFiles.applySide(c, openspec(), at("1.8.0")).answered(), "refused from 1.8.0");
    }

    /** A project schema named by {@code config.yaml} (the change names none) is checked too: refused from 1.8.0. */
    @Test
    void theConfigsSchemaIsCheckedToo() throws IOException {
        schema("cfg-outside", "../x.md");
        write(openspec().resolve("config.yaml"), "schema: cfg-outside\n");
        Path c = change("c");
        write(c.resolve("tasks.md"), "- [ ] a\n");
        write(openspec().resolve("changes/x.md"), "- [ ] outside\n");
        assertFalse(TaskFiles.applySide(c, openspec(), at("1.8.0")).answered());
        assertEquals(List.of(c.resolve("tasks.md")), TaskFiles.listSide(c, openspec(), at("1.8.0")));
        assertEquals(List.of(openspec().resolve("changes/x.md").normalize()),
                TaskFiles.applySide(c, openspec(), at("1.7.0")).files());
    }

    /** A reading for a CLI run in a folder reads a relative data dir there, detected CLI or not. */
    @Test
    void aReadingForAFolderReadsARelativeDataDirThere() {
        Path project = openspec().resolve("project");
        com.johnnyblabs.openspec.services.CliMachineEnvironment.setCurrentForTest(cwd ->
                new com.johnnyblabs.openspec.services.CliMachineEnvironment(java.util.Map.of("XDG_DATA_HOME", "rel"),
                        java.io.File.separatorChar == '\\', "home", cwd));
        try {
            Path data = project.resolve("rel").resolve("openspec");
            assertEquals(data, TaskFiles.Reading.at("2.4.1", project).dataDir());
            assertEquals(data, TaskFiles.Reading.detected(null, project).dataDir());
            assertEquals(PluginVersions.targetCliVersion(), TaskFiles.Reading.detected(null, project).release());
        } finally {
            com.johnnyblabs.openspec.services.CliMachineEnvironment.setCurrentForTest(null);
        }
    }

    /** An empty {@code apply.tracks}: before 1.8.0 no tracking ({@code if (tracksFile)}), from it a refused schema. */
    @Test
    void anEmptyTracksIsNoTrackingBefore180() throws IOException {
        Path dir = Files.createDirectories(openspec().resolve("schemas/empty"));
        Files.writeString(dir.resolve("schema.yaml"), "name: empty\nversion: 1\nartifacts:\n"
                + "  - id: tasks\n    generates: tasks.md\napply:\n  tracks: \"\"\n");
        Path c = change("c");
        write(c.resolve(".openspec.yaml"), "schema: empty\n");
        write(c.resolve("tasks.md"), "- [ ] a\n");
        TaskFiles.ApplySide before = TaskFiles.applySide(c, openspec(), at("1.7.0"));
        assertTrue(before.answered());
        assertNull(before.files(), "no task tracking, not a missing file");
        assertFalse(TaskFiles.applySide(c, openspec(), at("1.8.0")).answered());
    }

    private static TaskFiles.Reading at(String release) {
        return TaskFiles.Reading.at(release);
    }

    /** Before 1.13.2 apply reads {@code apply.tracks} as one path (1.13.1 {@code instructions.js:401-402}). */
    @Test
    void aGlobTracksIsOnePathBefore1132() throws IOException {
        schema("glob", "work/*.md");
        Path c = change("c");
        write(c.resolve(".openspec.yaml"), "schema: glob\n");
        write(c.resolve("work/a.md"), "- [x] a\n");
        write(c.resolve("work/b.md"), "- [ ] b\n");
        TaskFiles.ApplySide before = TaskFiles.applySide(c, openspec(), at("1.13.1"));
        assertTrue(before.answered());
        assertEquals(List.of(), before.files(), "tracked, and the file is missing: not untracked");
        assertEquals("tasks.md", TaskFiles.trackedTaskFile(c, openspec(), at("1.13.1")));
        assertEquals(List.of(), TaskFiles.trackedTaskFiles(c, openspec(), at("1.13.1")), "a handoff names no file");
        assertEquals(List.of("work/a.md", "work/b.md"), TaskFiles.trackedTaskFiles(c, openspec(), at("1.13.2")));
        assertEquals(List.of(c.resolve("work/a.md"), c.resolve("work/b.md")),
                TaskFiles.applySide(c, openspec(), at("1.13.2")).files());
        assertEquals("work/a.md", TaskFiles.trackedTaskFile(c, openspec(), at("1.13.2")));
    }

    /** A file named with the wildcard itself is the one path the release reads ({@code existsSync}). */
    @Test
    void aFileNamedAsTheGlobIsTheTrackedFileBefore1132() throws IOException {
        org.junit.jupiter.api.Assumptions.assumeFalse(
                System.getProperty("os.name").toLowerCase(java.util.Locale.ROOT).contains("win"),
                "Windows can't name a file with *");
        schema("glob", "work/*.md");
        Path c = change("c");
        write(c.resolve(".openspec.yaml"), "schema: glob\n");
        write(c.resolve("work/a.md"), "- [x] a\n");
        write(c.resolve("work/*.md"), "- [ ] star\n");
        assertEquals(List.of(c.resolve("work/*.md")), TaskFiles.applySide(c, openspec(), at("1.13.1")).files());
        assertEquals("work/*.md", TaskFiles.trackedTaskFile(c, openspec(), at("1.13.1")));
    }

    /**
     * A name no file can have (a NUL; {@code *} on Windows) is a missing file, not a failure, as 1.3.0–1.7.0's
     * {@code existsSync} reports it. From 1.8.0 the CLI refuses a schema with a NUL ({@code relativePathSchema}).
     */
    @Test
    void aNameNoFileCanHaveIsAMissingFile() throws IOException {
        for (String tracks : List.of("work/*\\0.md", "a\\0.md")) {
            schema("nul", tracks);
            Path c = change("c");
            write(c.resolve(".openspec.yaml"), "schema: nul\n");
            for (String release : List.of("1.7.0")) {
                TaskFiles.ApplySide side = TaskFiles.applySide(c, openspec(), at(release));
                assertTrue(side.answered(), tracks + " at " + release);
                assertEquals(List.of(), side.files(), tracks + " at " + release);
            }
            assertFalse(TaskFiles.applySide(c, openspec(), at("1.8.0")).answered(), tracks + ": refused from 1.8.0");
        }
    }

    @Test
    void theGlobForms() {
        assertTrue(TaskFiles.globPattern("**/tasks.md").matcher("tasks.md").matches(), "** is zero folders too");
        assertTrue(TaskFiles.globPattern("**/tasks.md").matcher("a/b/tasks.md").matches());
        assertFalse(TaskFiles.globPattern("**/tasks.md").matcher(".hidden/tasks.md").matches(), "no dot folders");
        assertTrue(TaskFiles.globPattern("work/*.md").matcher("work/a.md").matches());
        assertFalse(TaskFiles.globPattern("work/*.md").matcher("work/sub/a.md").matches(), "* stays in one folder");
        assertFalse(TaskFiles.globPattern("work/*.md").matcher("work/.a.md").matches(), "* skips dot names");
        assertTrue(TaskFiles.globPattern("task?.md").matcher("task1.md").matches());
        assertFalse(TaskFiles.globPattern("task?.md").matcher("task/.md").matches(), "? isn't a separator");
        assertTrue(TaskFiles.globPattern("work/**").matcher("work/a/b.md").matches(), "** without a slash spans folders");
        assertFalse(TaskFiles.globPattern("a.md").matcher("aXmd").matches(), "the rest is literal");
        assertTrue(TaskFiles.isGlob("t?.md") && TaskFiles.isGlob("*.md") && !TaskFiles.isGlob("{a,b}.md"));
    }
}

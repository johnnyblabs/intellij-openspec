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

    private static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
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
    void aPathOutsideTheChangeIsNotRead() throws IOException {
        schema("escape", "../other/tasks.md");
        Path c = change("c");
        write(c.resolve(".openspec.yaml"), "schema: escape\n");
        write(change("other").resolve("tasks.md"), "- [ ] a\n");
        assertEquals(List.of(), TaskFiles.applySide(c, openspec()).files());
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

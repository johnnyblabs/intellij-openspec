package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.util.CliArgs;
import com.johnnyblabs.openspec.util.CliFixtures;
import com.johnnyblabs.openspec.util.CliRunner;
import com.johnnyblabs.openspec.util.SymlinkProbe;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** The CLI-computed merge's copy and reading, with a fake CLI: what is copied, what is read back, what is left. */
class CliArchiveMergeTest {

    @TempDir
    Path tmp;

    Path project;
    Path os;

    void layOut() throws IOException {
        project = Files.createDirectories(tmp.resolve("project"));
        os = Files.createDirectories(project.resolve("openspec"));
        Files.writeString(os.resolve("config.yaml"), "schema: spec-driven\n");
        write("schemas/mine/schema.yaml", "name: mine\n");
        write("specs/demo/spec.md", "# demo\n");
        write("specs/nested/inner/spec.md", "# inner\n");
        write("changes/c1/.openspec.yaml", "schema: spec-driven\n");
        write("changes/c1/specs/demo/spec.md", "## ADDED Requirements\n");
        write("changes/other/proposal.md", "other\n");
        write("changes/archive/2026-01-01-old/proposal.md", "old\n");
    }

    void write(String rel, String text) throws IOException {
        Path p = os.resolve(rel);
        Files.createDirectories(p.getParent());
        Files.writeString(p, text);
    }

    /** Each file under {@code root}, keyed by its relative path with {@code /} separators on every OS. */
    static Map<String, String> tree(Path root) throws IOException {
        Map<String, String> out = new TreeMap<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path f : files.filter(Files::isRegularFile).toList()) {
                out.put(root.relativize(f).toString().replace('\\', '/'), Files.readString(f));
            }
        }
        return out;
    }

    /** {@code s} as a JSON string may legally spell it: backslashes doubled and every {@code /} escaped as well. */
    static String jsonSpelled(String s) {
        return s.replace("\\", "\\\\").replace("/", "\\/");
    }

    /** A fake CLI that records the copy it was given, then archives it: writes the spec, moves the change. */
    record Seen(List<Map<String, String>> copies, List<List<String>> argv) {
    }

    CliArchiveMerge.Launcher archiving(Seen seen, String newSpec) {
        return (dir, args) -> {
            seen.argv().add(args.resolve("2.2.0").argv());
            try {
                seen.copies().add(tree(dir.resolve("openspec")));
                Files.writeString(dir.resolve("openspec/specs/demo/spec.md"), newSpec);
                Path archive = Files.createDirectories(dir.resolve("openspec/changes/archive"));
                Files.move(dir.resolve("openspec/changes/c1"), archive.resolve("2026-12-01-c1"));
            } catch (IOException e) {
                throw new CliRunner.CliException(e.getMessage(), e);
            }
            return new CliRunner.CliResult(0, "{\"archive\":{\"change\":\"c1\",\"archivedAs\":\"2026-12-01-c1\",\"specsUpdated\":true}}", "");
        };
    }

    @Test
    void theCopyHoldsExactlyWhatTheArchiveReadsAndTheProjectIsUntouched() throws Exception {
        layOut();
        Map<String, String> before = tree(project);
        Seen seen = new Seen(new ArrayList<>(), new ArrayList<>());
        var out = CliArchiveMerge.merge(os, "c1", List.of("demo"), "2.2.0", Map.of(), false, archiving(seen, "# merged\n"));
        assertEquals(new TreeSet<>(List.of("config.yaml", "schemas/mine/schema.yaml", "specs/demo/spec.md",
                "specs/nested/inner/spec.md", "changes/c1/.openspec.yaml", "changes/c1/specs/demo/spec.md")),
                seen.copies().get(0).keySet(), "no other change and no archive folder");
        assertEquals(List.of("archive", "c1", "--yes", "--json"), seen.argv().get(0));
        assertEquals("# merged\n", out.specs().get("demo"));
        assertFalse(out.refused());
        assertEquals(before, tree(project), "the project is untouched");
    }

    @Test
    void unsavedEditorTextIsWhatIsCopied() throws Exception {
        layOut();
        Seen seen = new Seen(new ArrayList<>(), new ArrayList<>());
        Path delta = os.resolve("changes/c1/specs/demo/spec.md").toAbsolutePath().normalize();
        CliArchiveMerge.merge(os, "c1", List.of("demo"), "2.2.0", Map.of(delta, "## MODIFIED Requirements\n"), false,
                archiving(seen, "x"));
        assertEquals("## MODIFIED Requirements\n", seen.copies().get(0).get("changes/c1/specs/demo/spec.md"));
    }

    @Test
    void theMarkerIsWrittenIntoTheCopyOnly() throws Exception {
        layOut();
        Seen seen = new Seen(new ArrayList<>(), new ArrayList<>());
        CliArchiveMerge.merge(os, "c1", List.of("demo"), "2.2.0", Map.of(), true, archiving(seen, "x"));
        assertTrue(seen.copies().get(0).get("changes/c1/.openspec.yaml").contains("retire_capabilities: true"));
        assertFalse(Files.readString(os.resolve("changes/c1/.openspec.yaml")).contains("retire_capabilities"));
    }

    @Test
    void aSpecTheRunDeletedIsReportedDeleted() throws Exception {
        layOut();
        CliArchiveMerge.Launcher retiring = (dir, args) -> {
            try {
                Files.delete(dir.resolve("openspec/specs/demo/spec.md"));
                Path archive = Files.createDirectories(dir.resolve("openspec/changes/archive"));
                Files.move(dir.resolve("openspec/changes/c1"), archive.resolve("x-c1"));
            } catch (IOException e) {
                throw new CliRunner.CliException(e.getMessage(), e);
            }
            return new CliRunner.CliResult(0, "{\"archive\":{\"change\":\"c1\",\"archivedAs\":\"x-c1\",\"specsUpdated\":true}}", "");
        };
        var out = CliArchiveMerge.merge(os, "c1", List.of("demo"), "2.2.0", Map.of(), false, retiring);
        assertTrue(out.specs().containsKey("demo"));
        assertNull(out.specs().get("demo"));
    }

    @Test
    void aValidationRefusalRunsAgainWithoutValidationAndSaysSo() throws Exception {
        layOut();
        List<List<String>> argv = new ArrayList<>();
        CliArchiveMerge.Launcher launcher = (dir, args) -> {
            List<String> a = args.resolve("2.2.0").argv();
            argv.add(a);
            if (!a.contains("--no-validate")) {
                return new CliRunner.CliResult(1, "{\"archive\":null,\"status\":[{\"severity\":\"error\",\"code\":\""
                        + CliArchiveMerge.VALIDATION_FAILED_CODE + "\",\"message\":\"Validation failed for change 'c1'.\"}]}", "");
            }
            return new CliRunner.CliResult(1, "{\"archive\":null,\"status\":[{\"severity\":\"error\",\"code\":"
                    + "\"archive_spec_update_failed\",\"message\":\"demo MODIFIED failed\"}]}", "");
        };
        var out = CliArchiveMerge.merge(os, "c1", List.of("demo"), "2.2.0", Map.of(), false, launcher);
        assertEquals(2, argv.size());
        assertTrue(argv.get(1).contains("--no-validate"));
        assertTrue(out.validationSkipped());
        assertEquals("demo MODIFIED failed", out.refusal());
    }

    @Test
    void before15ARefusalIsTheTextBeforeAborted() {
        String out = "Task status: ✓ Complete\n\nSpecs to update:\n  demo: update\ndemo MODIFIED failed for header "
                + "\"### Requirement: Missing\" - not found\nAborted. No files were changed.\n";
        assertEquals("demo MODIFIED failed for header \"### Requirement: Missing\" - not found",
                CliArchiveMerge.humanReason(out, 0));
        assertEquals("Archive 'x' already exists.", CliArchiveMerge.humanReason("✖ Error: Archive 'x' already exists.\n", 1));
    }

    @Test
    void before15AnUnmovedChangeIsARefusalEvenWithExitZero() throws Exception {
        layOut();
        CliArchiveMerge.Launcher refusing = (dir, args) -> {
            assertFalse(args.resolve("1.4.1").argv().contains("--json"), "no --json before 1.5");
            return new CliRunner.CliResult(0, "Specs to update:\n  demo: update\ndemo ADDED failed - already exists\n"
                    + "Aborted. No files were changed.\n", "");
        };
        var out = CliArchiveMerge.merge(os, "c1", List.of("demo"), "1.4.1", Map.of(), false, refusing);
        assertEquals("demo ADDED failed - already exists", out.refusal());
    }

    @Test
    void theTemporaryFolderIsRemovedAfterAFailedRun() throws Exception {
        layOut();
        List<Path> dirs = new ArrayList<>();
        CliArchiveMerge.Launcher failing = (dir, args) -> {
            dirs.add(dir);
            throw new CliRunner.CliException("node not found");
        };
        assertThrows(CliRunner.CliException.class,
                () -> CliArchiveMerge.merge(os, "c1", List.of("demo"), "2.2.0", Map.of(), false, failing));
        assertFalse(Files.exists(dirs.get(0)), "deleted in finally");
    }

    @Test
    void theCopysPathsAreShownAsTheProjects() {
        // The copy's folder, as the run printed it, becomes the project's (macOS's /private/var form included).
        Path copy = this.tmp.resolve("copy");
        Path project = this.tmp.resolve("project");
        assertEquals("see " + project + " and " + project,
                CliArchiveMerge.paths("see " + copy + " and " + copy, copy, project));
        if (copy.toString().startsWith("/var/")) {
            assertEquals("at " + project, CliArchiveMerge.paths("at /private" + copy, copy, project));
        }
    }

    @Test
    void aRefusalNamesTheProjectsPathsNotTheCopys() throws Exception {
        layOut();
        CliArchiveMerge.Launcher refusing = (dir, args) -> new CliRunner.CliResult(1, "{\"archive\":null,\"status\":[{"
                + "\"severity\":\"error\",\"code\":\"archive_spec_update_failed\",\"message\":\"cannot write "
                + dir.resolve("openspec/specs/demo/spec.md").toString().replace("\\", "\\\\") + "\"}]}", "");
        var out = CliArchiveMerge.merge(os, "c1", List.of("demo"), "2.2.0", Map.of(), false, refusing);
        assertEquals("cannot write " + project.resolve("openspec/specs/demo/spec.md"), out.refusal());
    }

    @Test
    void theCopysPathIsRecognisedOnlyOnceTheJsonIsDecoded() throws Exception {
        // A JSON string may spell the copy's path with escapes (Windows backslashes always are), so the plain path
        // appears only after parsing. "\/" makes this hold on every OS, not just Windows.
        layOut();
        CliArchiveMerge.Launcher refusing = (dir, args) -> new CliRunner.CliResult(1, "{\"archive\":null,\"status\":[{"
                + "\"severity\":\"error\",\"code\":\"archive_spec_update_failed\",\"message\":\"cannot write "
                + jsonSpelled(dir.resolve("openspec/specs/demo/spec.md").toString()) + "\"}]}", "");
        var out = CliArchiveMerge.merge(os, "c1", List.of("demo"), "2.2.0", Map.of(), false, refusing);
        assertEquals("cannot write " + project.resolve("openspec/specs/demo/spec.md"), out.refusal());
    }

    @Test
    void aWarningNamesTheProjectsPathsNotTheCopys() throws Exception {
        layOut();
        CliArchiveMerge.Launcher warning = (dir, args) -> {
            try {
                Path archive = Files.createDirectories(dir.resolve("openspec/changes/archive"));
                Files.move(dir.resolve("openspec/changes/c1"), archive.resolve("x-c1"));
            } catch (IOException e) {
                throw new CliRunner.CliException(e.getMessage(), e);
            }
            return new CliRunner.CliResult(0, "{\"archive\":{\"change\":\"c1\",\"archivedAs\":\"x-c1\",\"specsUpdated\":true,"
                    + "\"warnings\":[\"skipped " + jsonSpelled(dir.resolve("openspec/specs/demo").toString()) + "\"]}}", "");
        };
        var out = CliArchiveMerge.merge(os, "c1", List.of("demo"), "2.2.0", Map.of(), false, warning);
        assertEquals(List.of("skipped " + project.resolve("openspec/specs/demo")), out.warnings());
    }

    @Test
    void aJsonEscapedCopyPathInRawOutputBecomesTheProjectsEscapedPath() {
        // A folder name holding a backslash: on Windows a separator, elsewhere part of the name. Either way the raw
        // JSON spells it with the backslash doubled, and the project's path is spelled the same way.
        Path copy = this.tmp.resolve("copy\\run");
        Path project = this.tmp.resolve("project\\x");
        String raw = "{\"message\":\"at " + CliArchiveMerge.jsonEscaped(copy.toString()) + "\"}";
        assertEquals("{\"message\":\"at " + CliArchiveMerge.jsonEscaped(project.toString()) + "\"}",
                CliArchiveMerge.paths(raw, copy, project));
        assertEquals("at " + project, CliArchiveMerge.paths("at " + copy, copy, project), "the plain form still maps");
    }

    @Test
    void aValidationRefusalBefore15KeepsItsErrorsForTheNote() throws Exception {
        layOut();
        String validationRefusal = CliFixtures.text("archive-1.3.0/dup-removed/archive-human.txt");
        CliArchiveMerge.Launcher launcher = (dir, args) -> args.resolve("1.3.0").argv().contains("--no-validate")
                ? new CliRunner.CliResult(0, "Specs to update:\n  demo: update\nboom\nAborted. No files were changed.\n", "")
                : new CliRunner.CliResult(0, validationRefusal, "");
        var out = CliArchiveMerge.merge(os, "c1", List.of("demo"), "1.3.0", Map.of(), false, launcher);
        assertTrue(out.validationSkipped());
        assertEquals("Duplicate requirement in REMOVED: \"Works\"", out.validationReason());
    }

    @Test
    void aLinkedSpecsFolderIsCopiedAsItsContents() throws Exception {
        layOut();
        Path real = Files.createDirectories(tmp.resolve("elsewhere/specs/demo"));
        Files.writeString(real.resolve("spec.md"), "# linked\n");
        deleteSpecs();
        SymlinkProbe.requireLinks(tmp);
        Files.createSymbolicLink(os.resolve("specs"), tmp.resolve("elsewhere/specs"));
        Seen seen = new Seen(new ArrayList<>(), new ArrayList<>());
        CliArchiveMerge.merge(os, "c1", List.of("demo"), "2.2.0", Map.of(), false, archiving(seen, "x"));
        assertEquals("# linked\n", seen.copies().get(0).get("specs/demo/spec.md"));
    }

    void deleteSpecs() throws IOException {
        CliArchiveMerge.deleteTree(os.resolve("specs"));
    }

    @Test
    void aLinkedChangeIsRefusedFrom18AsTheCliRefusesIt() throws Exception {
        layOut();
        SymlinkProbe.requireLinks(tmp);
        Path real = tmp.resolve("real-c1");
        Files.move(os.resolve("changes/c1"), real);
        Files.createSymbolicLink(os.resolve("changes/c1"), real);
        CliArchiveMerge.Launcher none = (dir, args) -> { throw new AssertionError("no run"); };
        var out = CliArchiveMerge.merge(os, "c1", List.of("demo"), "1.8.0", Map.of(), false, none);
        assertEquals("Change 'c1' is a symbolic link. Replace it with a real directory before archiving.", out.refusal());
        Seen seen = new Seen(new ArrayList<>(), new ArrayList<>());
        CliArchiveMerge.merge(os, "c1", List.of("demo"), "1.7.0", Map.of(), false, archiving(seen, "x"));
        assertTrue(seen.copies().get(0).containsKey("changes/c1/specs/demo/spec.md"), "before 1.8 the CLI follows it");
    }

    static final String LINKED = "schema: spec-driven\npresets:\n  - path: ../../team\n    use: [a]\n";

    /** {@code ../../team} from the project's real config folder, double-quoted: the copy's spelling. */
    String team() throws IOException {
        return "\"" + tmp.toRealPath().resolve("team").toString().replace("\\", "\\\\") + "\"";
    }

    Map<String, String> copied(String release, Map<Path, String> unsaved) throws Exception {
        Seen seen = new Seen(new ArrayList<>(), new ArrayList<>());
        CliArchiveMerge.merge(os, "c1", List.of("demo"), release, unsaved, false, archiving(seen, "x"));
        return seen.copies().get(0);
    }

    @Test
    void before24TheConfigIsCopiedByteForByte() throws Exception {
        layOut();
        Files.writeString(os.resolve("config.yaml"), LINKED);
        assertEquals(LINKED, copied("2.3.0", Map.of()).get("config.yaml"));
    }

    @Test
    void from24ARelativeLinkNamesTheProjectsFolder() throws Exception {
        layOut();
        Files.writeString(os.resolve("config.yaml"), LINKED);
        assertEquals(LINKED.replace("../../team", team()), copied("2.4.0", Map.of()).get("config.yaml"));
        assertEquals(LINKED, Files.readString(os.resolve("config.yaml")), "the project's config is untouched");
    }

    @Test
    void aConfigYmlIsRewrittenToo() throws Exception {
        layOut();
        Files.delete(os.resolve("config.yaml"));
        Files.writeString(os.resolve("config.yml"), LINKED);
        assertEquals(LINKED.replace("../../team", team()), copied("2.4.1", Map.of()).get("config.yml"));
    }

    @Test
    void unsavedConfigTextIsRewritten() throws Exception {
        layOut();
        var out = copied("2.4.1", Map.of(os.resolve("config.yaml").toAbsolutePath().normalize(), LINKED));
        assertEquals(LINKED.replace("../../team", team()), out.get("config.yaml"));
    }

    @Test
    void aConfigThatIsntUtf8IsReadAsTheCliReadsItAndKeptWhenNothingChanges() throws Exception {
        layOut();
        byte[] latin1 = (LINKED + "# caf\u00e9\n").getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        byte[] plain = "schema: spec-driven\n# caf\u00e9\n".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        assertEquals(LINKED.replace("../../team", team()) + "# caf\uFFFD\n",
                new String(copiedBytes(latin1), java.nio.charset.StandardCharsets.UTF_8), "a byte that isn't UTF-8 reads as U+FFFD, as Node reads it");
        assertArrayEquals(plain, copiedBytes(plain), "no link to rewrite: the bytes as they are");
    }

    byte[] copiedBytes(byte[] config) throws Exception {
        Files.write(os.resolve("config.yaml"), config);
        byte[][] seen = new byte[1][];
        CliArchiveMerge.Launcher bytesSeen = (dir, args) -> {
            try {
                seen[0] = Files.readAllBytes(dir.resolve("openspec/config.yaml"));
            } catch (IOException e) {
                throw new CliRunner.CliException(e.getMessage(), e);
            }
            return new CliRunner.CliResult(1, "{\"archive\":null,\"status\":[{\"severity\":\"error\",\"code\":\"x\","
                    + "\"message\":\"stop\"}]}", "");
        };
        CliArchiveMerge.merge(os, "c1", List.of("demo"), "2.4.1", Map.of(), false, bytesSeen);
        return seen[0];
    }

    @Test
    void aLinkedConfigIsCopiedAsWhatItHolds() throws Exception {
        layOut();
        SymlinkProbe.requireLinks(tmp);
        Path real = tmp.resolve("elsewhere/config.yaml");
        Files.createDirectories(real.getParent());
        Files.writeString(real, LINKED);
        Files.delete(os.resolve("config.yaml"));
        Files.createSymbolicLink(os.resolve("config.yaml"), real);
        assertEquals(LINKED.replace("../../team", team()), copied("2.4.1", Map.of()).get("config.yaml"));
        assertEquals(LINKED, copied("2.3.0", Map.of()).get("config.yaml"));
    }

    @Test
    void aConfigFolderIsCopiedAsAFolder() throws Exception {
        layOut();
        Files.delete(os.resolve("config.yaml"));
        Files.createDirectories(os.resolve("config.yaml"));
        Files.writeString(os.resolve("config.yml"), "schema: spec-driven\n");
        boolean[] folder = new boolean[1];
        Seen seen = new Seen(new ArrayList<>(), new ArrayList<>());
        CliArchiveMerge.merge(os, "c1", List.of("demo"), "2.4.1", Map.of(), false, (dir, args) -> {
            folder[0] = Files.isDirectory(dir.resolve("openspec/config.yaml"));
            return archiving(seen, "x").run(dir, args);
        });
        assertTrue(folder[0], "the CLI reads config.yaml whenever it exists, so the copy keeps it");
    }

    @Test
    void theConfigFolderIsTheProjectsRealPathThenOpenspec() throws Exception {
        layOut();
        SymlinkProbe.requireLinks(tmp);
        Path link = tmp.resolve("alias/deeper/project-link");
        Files.createDirectories(link.getParent());
        Files.createSymbolicLink(link, project);
        assertEquals(project.toRealPath().resolve("openspec"), com.johnnyblabs.openspec.util.LinkedPresets.configDir(link.resolve("openspec")));
    }
}

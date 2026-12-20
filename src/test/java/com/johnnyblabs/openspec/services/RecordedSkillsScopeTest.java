package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.CliFixtureSuite;
import com.johnnyblabs.openspec.util.ConfigYaml;
import com.johnnyblabs.openspec.util.ConfigYaml.SkillsScopeEdit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The recorded {@code skillsScope} beyond the captured cases (InitRecordsContractTest replays those): the edit
 * decision on shapes the captures don't hold, which file is read and named, and the release gates.
 */
@CliFixtureSuite
class RecordedSkillsScopeTest {

    @Test
    void theEditIsDecidedAsRememberProjectSkillsDecidesIt() {
        assertEquals(SkillsScopeEdit.SAVES, ConfigYaml.skillsScopeEdit(""), "an empty file gets the key");
        assertEquals(SkillsScopeEdit.SAVES, ConfigYaml.skillsScopeEdit("schema: spec-driven\n"));
        assertEquals(SkillsScopeEdit.SAVES, ConfigYaml.skillsScopeEdit("skillsScope: [a]\n"), "a plain list is replaced");
        assertEquals(SkillsScopeEdit.SAVES, ConfigYaml.skillsScopeEdit("skillsScope: Project\n"), "the value is exact");
        assertEquals(SkillsScopeEdit.ALREADY_PROJECT, ConfigYaml.skillsScopeEdit("skillsScope: 'project'\n"));
        assertEquals(SkillsScopeEdit.ALREADY_PROJECT, ConfigYaml.skillsScopeEdit("a: &x project\nskillsScope: *x\n"));
        assertEquals(SkillsScopeEdit.REFUSED, ConfigYaml.skillsScopeEdit("a: &x global\nskillsScope: *x\n"));
        assertEquals(SkillsScopeEdit.REFUSED, ConfigYaml.skillsScopeEdit("skillsScope: &x [a]\n"), "an anchored list");
        assertEquals(SkillsScopeEdit.REFUSED, ConfigYaml.skillsScopeEdit("- a\n- b\n"), "a list root isn't a mapping");
        assertEquals(SkillsScopeEdit.REFUSED, ConfigYaml.skillsScopeEdit("schema: [\n"), "invalid YAML");
        assertEquals(SkillsScopeEdit.SAVES, ConfigYaml.skillsScopeEdit("nested:\n  skillsScope: project\n"),
                "only the top-level key counts");
    }

    @Test
    void aConfigYmlIsReadAndNamedWhenThereIsNoConfigYaml(@TempDir Path base) throws IOException {
        Files.createDirectories(base.resolve("openspec"));
        Files.writeString(base.resolve("openspec/config.yml"), "schema: spec-driven\nskillsScope: project\n");
        assertTrue(RecordedSkillsScope.recordsProject(base, "2.4.1"));
        assertTrue(RecordedSkillsScope.keepsProject(base, "2.4.1"));
        assertFalse(RecordedSkillsScope.keepsProject(base, "2.4.0"), "2.4.0's init doesn't read it");
        assertFalse(RecordedSkillsScope.keepsProject(base, null), "no CLI, no init");

        Files.writeString(base.resolve("openspec/config.yml"), "schema: spec-driven\n");
        assertEquals("openspec/config.yml", RecordedSkillsScope.installSaves(base, "2.4.1"));
        Files.writeString(base.resolve("openspec/config.yaml"), "schema: spec-driven\nskillsScope: project\n");
        assertNull(RecordedSkillsScope.installSaves(base, "2.4.1"), "config.yaml wins, and already says project");
    }

    @Test
    void withNoConfigInitCreatesConfigYaml(@TempDir Path base) {
        assertEquals("openspec/config.yaml", RecordedSkillsScope.installSaves(base, "2.4.1"));
        assertNull(RecordedSkillsScope.installSaves(base, "2.4.0"));
        assertNull(RecordedSkillsScope.installSaves(base, null));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void aLinkedConfigIsNamedByTheFileBehindIt(@TempDir Path base) throws IOException {
        Files.createDirectories(base.resolve("openspec"));
        Files.createDirectories(base.resolve("shared"));
        Files.writeString(base.resolve("shared/team.yaml"), "schema: spec-driven\n");
        Files.createSymbolicLink(base.resolve("openspec/config.yaml"), base.resolve("shared/team.yaml"));
        assertEquals("shared/team.yaml", RecordedSkillsScope.installSaves(base, "2.4.1"));
    }

    /** The report is read from the CLI's captured stdout (init-records on 2.4.1), not from typed lines. */
    @Test
    void theReportIsReadFromTheCliLines() throws IOException {
        Path cases = com.johnnyblabs.openspec.util.FixtureVersions.CLI.resolve("2.4.1/init-records");
        var saved = InitScopeReport.from(Files.readString(cases.resolve("config-yml/init.stdout")));
        assertNotNull(saved);
        assertTrue(saved.saved());
        assertEquals("openspec/config.yml", saved.file());

        var failed = InitScopeReport.from(Files.readString(cases.resolve("read-only/init.stdout")));
        assertNotNull(failed);
        assertFalse(failed.saved());
        assertNull(failed.file());
        assertTrue(failed.text().contains("not writable. Update may ask again."), failed.text());

        var skipped = InitScopeReport.from(Files.readString(cases.resolve("store-pointer/init.stdout")));
        assertNotNull(skipped);
        assertFalse(skipped.saved());
        assertTrue(skipped.text().startsWith("Skipped saving the skills choice"), skipped.text());

        assertNull(InitScopeReport.from(Files.readString(cases.resolve("already/init.stdout"))), "nothing to save");
        assertNull(InitScopeReport.from(null));
    }
}

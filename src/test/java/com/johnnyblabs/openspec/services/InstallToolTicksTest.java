package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.services.AiToolRegistry.AiTool;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The install list's ticks and order, branch by branch, as the CLI's init picker sets them (the captured screens are
 * replayed by {@code InstallPickerContractTest}): set-up tools ticked first, detected tools next and ticked only in a
 * first-time setup, then the rest.
 */
class InstallToolTicksTest {

    static final String CLI = "2.2.0";

    @TempDir
    Path tmp;
    Path project;
    Path home;

    @BeforeEach
    void dirs() throws IOException {
        project = Files.createDirectories(tmp.resolve("project"));
        home = Files.createDirectories(tmp.resolve("home"));
    }

    static List<String> ticked(List<InstallToolTicks.Row> rows) {
        return rows.stream().filter(InstallToolTicks.Row::ticked).map(r -> r.tool().id()).toList();
    }

    static List<String> detected(List<InstallToolTicks.Row> rows) {
        return rows.stream().filter(InstallToolTicks.Row::detected).map(r -> r.tool().id()).toList();
    }

    private List<InstallToolTicks.Row> rows() {
        return InstallToolTicks.rows(project, MachineEnvForTest.in(home, project), CLI);
    }

    private void extendMode() throws IOException {
        Files.createDirectories(project.resolve("openspec"));
    }

    @Test
    void nothingAnywhereTicksNothing() {
        List<InstallToolTicks.Row> rows = rows();
        assertEquals(List.of(), ticked(rows));
        assertFalse(rows.isEmpty(), "every tool is still listed");
    }

    @Test
    void aFirstTimeSetupTicksTheDetectedTools() throws IOException {
        Files.createDirectories(home.resolve(".claude"));
        Files.createDirectories(project.resolve(".cursor"));
        List<InstallToolTicks.Row> rows = rows();
        assertEquals(List.of("claude", "cursor"), ticked(rows));
        assertEquals(List.of("claude", "cursor"), detected(rows));
    }

    @Test
    void withAnOpenSpecFolderTheDetectedToolsAreListedFirstUnticked() throws IOException {
        extendMode();
        Files.createDirectories(home.resolve(".claude"));
        Files.createDirectories(project.resolve(".cursor"));
        List<InstallToolTicks.Row> rows = rows();
        assertEquals(List.of(), ticked(rows));
        assertEquals(List.of("claude", "cursor"), rows.subList(0, 2).stream().map(r -> r.tool().id()).toList());
        assertEquals(List.of("claude", "cursor"), detected(rows));
    }

    /** openspec/ counts only as a folder, as init's extendMode is directoryExists. */
    @Test
    void anOpenSpecFileIsNotTheFolder() throws IOException {
        Files.writeString(project.resolve("openspec"), "");
        Files.createDirectories(project.resolve(".cursor"));
        assertEquals(List.of("cursor"), ticked(rows()));
    }

    @Test
    void aSetUpToolIsTickedAndKeepsDetectedToolsUnticked() throws IOException {
        Files.createDirectories(project.resolve(".claude/skills/openspec-explore"));
        Files.writeString(project.resolve(".claude/skills/openspec-explore/SKILL.md"), "Run /openspec-explore.\n");
        Files.createDirectories(project.resolve(".cursor"));
        List<InstallToolTicks.Row> rows = rows();
        assertEquals(List.of("claude"), ticked(rows));
        assertEquals("claude", rows.get(0).tool().id());
        assertFalse(rows.get(0).detected(), "a set-up row isn't marked detected");
        assertEquals(List.of("cursor"), detected(rows));
    }

    /** A command file alone doesn't set a tool up for the picker (getToolStates reads skills and the list only). */
    @Test
    void aCommandFileAloneIsNotSetUp() throws IOException {
        extendMode();
        Files.createDirectories(project.resolve(".claude/commands/opsx"));
        Files.writeString(project.resolve(".claude/commands/opsx/propose.md"), "Propose.\n");
        assertEquals(List.of(), ticked(rows()));
    }

    /** The router counts as a skill only from 2.2.0. */
    @Test
    void theSetUpCheckReadsTheReleasesSkillNames() throws IOException {
        extendMode();
        Files.createDirectories(project.resolve(".claude/skills/openspec"));
        Files.writeString(project.resolve(".claude/skills/openspec/SKILL.md"), "Run /openspec.\n");
        assertEquals(List.of("claude"), ticked(InstallToolTicks.rows(project, MachineEnvForTest.at(home), "2.2.0")));
        assertEquals(List.of(), ticked(InstallToolTicks.rows(project, MachineEnvForTest.at(home), "2.1.1")));
    }

    @Test
    void onlyTheReleasesToolsAreListed() {
        List<String> ids = rows().stream().map(r -> r.tool().id()).toList();
        assertFalse(ids.contains("amazon-q"), "2.0 retired Amazon Q");
        assertTrue(InstallToolTicks.rows(project, MachineEnvForTest.at(home), "2.1.0").stream()
                .noneMatch(r -> r.tool().id().equals("amazon-q")));
    }

    /**
     * With no CLI (only while one is re-detected: the install needs 2.1+) the plugin's target release applies, a 2.x
     * one: its tools, rules and names, so a set-up tool is ticked and a 1.x-only tool isn't listed.
     */
    @Test
    void noCliFollowsTheTargetRelease() throws IOException {
        Files.createDirectories(project.resolve(".cursor"));
        assertEquals(List.of("cursor"), ticked(InstallToolTicks.rows(project, MachineEnvForTest.in(home, project), null)));
        extendMode();
        Files.createDirectories(project.resolve(".claude/skills/openspec-explore"));
        Files.writeString(project.resolve(".claude/skills/openspec-explore/SKILL.md"), "Run /openspec-explore.\n");
        List<InstallToolTicks.Row> rows = InstallToolTicks.rows(project, MachineEnvForTest.in(home, project), null);
        assertEquals(List.of("claude"), ticked(rows));
        assertTrue(rows.stream().noneMatch(r -> r.tool().id().equals("amazon-q")));
    }

    /** CODEX_HOME moves Codex's marker: the moved folder detects it, and ~/.codex no longer does. */
    @Test
    void aMarkerMovedByItsVariableIsReadThere() throws IOException {
        Path moved = Files.createDirectories(home.resolveSibling("moved-codex"));
        CliMachineEnvironment machine = new CliMachineEnvironment(java.util.Map.of("CODEX_HOME", moved.toString()), false,
                home.toString(), project);
        assertTrue(detected(InstallToolTicks.rows(project, machine, CLI)).contains("codex"));
        Files.delete(moved);
        Files.createDirectories(home.resolve(".codex"));
        assertFalse(detected(InstallToolTicks.rows(project, machine, CLI)).contains("codex"));
    }

    /** The installer's project checks: a .jazz folder; agent/ only with an eve dependency. */
    @Test
    void theInstallersProjectChecksDetect() throws IOException {
        extendMode();
        Files.createDirectories(project.resolve(".jazz"));
        Files.createDirectories(project.resolve("agent"));
        assertTrue(detected(rows()).contains("jazz"));
        assertFalse(detected(rows()).contains("eve"), "agent/ alone");
        Files.writeString(project.resolve("package.json"), "{\"devDependencies\": {\"eve\": \"^1\"}}\n");
        assertTrue(detected(rows()).contains("eve"));
        Files.writeString(project.resolve("package.json"), "{\"dependencies\": {\"eve\": \"\"}}\n");
        assertFalse(detected(rows()).contains("eve"), "an empty version is falsy, as in JavaScript");
    }

    @Test
    void theUniversalEntryIsNeverDetectedFromTheHomeFolder() throws IOException {
        Files.createDirectories(home.resolve(".agents/skills/openspec-explore"));
        Files.writeString(home.resolve(".agents/skills/openspec-explore/SKILL.md"), "x\n");
        assertFalse(detected(rows()).contains("agents"));
    }

    @Test
    void eachGroupKeepsRegistryOrder() throws IOException {
        extendMode();
        Files.createDirectories(home.resolve(".cursor"));
        Files.createDirectories(home.resolve(".claude"));
        List<String> order = rows().stream().map(r -> r.tool().id()).toList();
        assertEquals(List.of("claude", "cursor"), order.subList(0, 2));
        List<String> rest = order.subList(2, order.size());
        List<String> registry = AiToolRegistry.all().stream().map(AiTool::id).filter(rest::contains).toList();
        assertEquals(registry, rest);
    }

    @Test
    void theToolsArgumentIsInRegistryOrderWithCliIds() {
        AiTool claude = AiToolRegistry.byId("claude");
        AiTool cursor = AiToolRegistry.byId("cursor");
        int ci = AiToolRegistry.all().indexOf(claude), ui = AiToolRegistry.all().indexOf(cursor);
        String expected = ci < ui ? claude.cliId() + "," + cursor.cliId() : cursor.cliId() + "," + claude.cliId();
        assertEquals(expected, InstallToolTicks.toolsArg(List.of(cursor, claude)));
    }

    /** The installer's packageJsonHasDependency: JSON.parse's strict reading, then JavaScript truthiness. */
    @Test
    void theDependencyCheckIsTheInstallers() throws IOException {
        Path pj = project.resolve("package.json");
        record Case(String json, boolean has) {
        }
        for (Case c : List.of(new Case("{\"dependencies\": {\"eve\": \"^1\"}}", true),
                new Case("{\"devDependencies\": {\"eve\": true}}", true),
                new Case("{\"dependencies\": {\"eve\": 1}}", true),
                new Case("{\"dependencies\": {\"eve\": false}}", false),
                new Case("{\"dependencies\": {\"eve\": 0}}", false),
                new Case("{\"dependencies\": {\"eve\": null}}", false),
                new Case("{\"dependencies\": {\"eve\": {}}}", true),
                new Case("{\"dependencies\": {}}", false),
                new Case("{dependencies: {eve: 1}}", false),
                new Case("{\"dependencies\": {\"eve\": 1}} trailing", false),
                new Case("[1]", false),
                new Case("not json", false),
                new Case("\uFEFF{\"dependencies\": {\"eve\": 1}}", false),
                new Case("{\"description\": \"a\tb\", \"dependencies\": {\"eve\": 1}}", false),
                new Case("{\"description\": \"it\\'s\", \"dependencies\": {\"eve\": 1}}", false),
                new Case("{\"description\": \"tab\\tand \\u00e9\", \"dependencies\": {\"eve\": 1}}", true))) {
            Files.writeString(pj, c.json());
            assertEquals(c.has(), MachineToolMarkers.hasDependency(pj, "eve"), c.json());
        }
        Files.delete(pj);
        assertFalse(MachineToolMarkers.hasDependency(pj, "eve"), "no package.json");
    }

    /** With no working directory the project markers name nothing: a .jazz folder isn't looked for. */
    @Test
    void projectMarkersNeedTheWorkingDirectory() throws IOException {
        Files.createDirectories(project.resolve(".jazz"));
        assertNull(MachineEnvForTest.at(home).resolve("project", ".jazz"));
        assertNull(MachineEnvForTest.at(home).resolve("projectDependency:eve", "agent"));
        assertFalse(MachineToolMarkers.installed(MachineEnvForTest.at(home)).contains("jazz"));
        assertTrue(MachineToolMarkers.installed(MachineEnvForTest.in(home, project)).contains("jazz"));
    }
}

package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.CliFixtureSuite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The readers of {@code .agents/skills/.openspec-target} follow the detected release where a wrong reading changes
 * what the user sees (the readings themselves are replayed in {@link SkillToolListReleaseContractTest}).
 */
@CliFixtureSuite
class ToolListReadersTest {

    @TempDir
    Path tmp;

    private Path project(String list, String sharedSkill) throws IOException {
        Path p = tmp.resolve("p" + Math.abs((list + sharedSkill).hashCode()));
        Files.createDirectories(SkillToolList.path(p).getParent());
        Files.writeString(SkillToolList.path(p), list);
        Path skill = p.resolve(".agents/skills").resolve(sharedSkill).resolve("SKILL.md");
        Files.createDirectories(skill.getParent());
        Files.writeString(skill, "Run.\n");
        return p;
    }

    /** 1.17 reads two lines as one id that names no tool: Claude gets no shared skill; 2.x lists Claude. */
    @Test
    void skillLookupReadsTheListByTheRelease() throws IOException {
        Path p = project("claude\ncursor\n", WorkflowInvocation.EXPLORE_SKILL);
        AiToolRegistry.AiTool claude = AiToolRegistry.byId("claude");
        assertNull(SkillLocator.find(p, HomeSkills.NONE, claude, WorkflowInvocation.EXPLORE_SKILL, "1.17.0", () -> true));
        assertNotNull(SkillLocator.find(p, HomeSkills.NONE, claude, WorkflowInvocation.EXPLORE_SKILL, "2.2.0", () -> true));
        assertNull(SkillLocator.find(p, HomeSkills.NONE, claude, WorkflowInvocation.EXPLORE_SKILL, "1.7.0", () -> true),
                "before 1.8 nothing reads it");
    }

    /** 2.0 resolves no aliases: a {@code windsurf} line lists nothing; 2.1 maps it to Devin. */
    @Test
    void aWorkflowInvocationReadsTheListByTheRelease() throws IOException {
        Path p = project("windsurf\n", WorkflowInvocation.APPLY_SKILL);
        List<AiToolRegistry.AiTool> devin = List.of(AiToolRegistry.byId("devin"));
        assertNull(WorkflowInvocation.find(p, "2.0.0", devin, WorkflowInvocation.APPLY, WorkflowInvocation.APPLY_SKILL));
        assertNotNull(WorkflowInvocation.find(p, "2.1.0", devin, WorkflowInvocation.APPLY, WorkflowInvocation.APPLY_SKILL));
    }

    /** With no CLI the list reads as before: any id the plugin knows, a retired tool's included; a 2.x CLI drops it. */
    @Test
    void withNoCliTheListReadsAsBefore() throws IOException {
        Path p = project("amazon-q\n", WorkflowInvocation.EXPLORE_SKILL);
        assertEquals(List.of("amazon-q"), SkillToolList.listed(p, null));
        assertEquals(List.of(), SkillToolList.listed(p, "2.2.0"), "2.0 retired Amazon Q (captured in tool-list.json)");
    }

    /**
     * The readers keep an id when the exact release has the tool; detection's line rules ({@link DetectionRules#knows})
     * must give the same answer on every captured release, so a tool arriving inside a release line fails here first.
     */
    @Test
    void theLineRulesEqualTheExactReleaseOnEveryCapturedRelease() {
        List<String> differ = new ArrayList<>();
        for (String v : com.johnnyblabs.openspec.util.FixtureVersions.versionsWith("ai-tools.json")) {
            DetectionRules rules = DetectionRules.forVersion(v);
            if (rules == null || !rules.is2x()) continue;
            for (AiToolRegistry.AiTool tool : AiToolRegistry.all()) {
                if (rules.knows(tool) != AiToolRegistry.acceptedBy(tool, v)) differ.add(v + " " + tool.id());
            }
        }
        assertEquals(List.of(), differ);
    }

    /** Only adding a tool without the CLI reads the list with no release; every other reader passes one. */
    @Test
    void onlyTheBuiltInAddReadsWithoutARelease() throws IOException {
        Pattern call = Pattern.compile("SkillToolList\\.listed\\(([^;]*?)\\)");
        List<String> noRelease = new ArrayList<>();
        int calls = 0;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path f : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                Matcher m = call.matcher(Files.readString(f));
                while (m.find()) {
                    calls++;
                    if (m.group(1).replaceAll("\\s", "").endsWith(",null")) noRelease.add(f.getFileName().toString());
                }
            }
        }
        assertEquals(List.of("AiToolRegistry.java"), noRelease);
        // The handoff and Explore read the list through SkillLocator.Lookup (Detector2x.Context, SkillToolList.listed).
        assertTrue(calls >= 4, "sanity: " + calls + " readers");
    }
}

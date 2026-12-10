package com.johnnyblabs.openspec.services;

import com.intellij.openapi.project.Project;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExplorePromptServiceTest {

    @Mock Project project;
    @Mock ExploreContextService contextService;

    private ExplorePromptService service;

    @BeforeEach
    void setUp() {
        service = new ExplorePromptService(project);
        service.setCliVersionForTest(() -> null);
        // Every tool, as the lookup ends with, without Settings or detection; the order has its own tests.
        service.setCandidateToolsForTest(AiToolRegistry::all);
    }

    @Nested
    class SkillFileLoading {

        @TempDir
        Path tempDir;

        @Test
        void skillsEraPathWinsOverLegacyCommandPath() throws IOException {
            when(project.getBasePath()).thenReturn(tempDir.toString());

            // Skills-era file (1.5+ layout) with 1.6-style stamped frontmatter.
            Path skillsDir = tempDir.resolve(".claude/skills/openspec-explore");
            Files.createDirectories(skillsDir);
            Files.writeString(skillsDir.resolve("SKILL.md"),
                    "---\nname: openspec-explore\nallowed-tools: Bash(openspec:*)\ngeneratedBy: 1.6.0\n---\nSkills-era explore instructions.");
            // Legacy command file also present — must lose to the skills-era file.
            Path legacyDir = tempDir.resolve(".claude/commands/opsx");
            Files.createDirectories(legacyDir);
            Files.writeString(legacyDir.resolve("explore.md"), "Legacy explore instructions.");

            String instructions = service.loadSkillInstructions();

            assertEquals("Skills-era explore instructions.", instructions);
        }

        @Test
        void loadsClaudeSkillFile() throws IOException {
            when(project.getBasePath()).thenReturn(tempDir.toString());

            Path skillDir = tempDir.resolve(".claude/commands/opsx");
            Files.createDirectories(skillDir);
            Files.writeString(skillDir.resolve("explore.md"),
                    "---\nname: Explore\n---\nCustom explore instructions here.");

            String instructions = service.loadSkillInstructions();

            assertEquals("Custom explore instructions here.", instructions);
        }

        @Test
        void loadsAugmentSkillFile_whenClaudeFileMissing() throws IOException {
            when(project.getBasePath()).thenReturn(tempDir.toString());

            Path skillDir = tempDir.resolve(".augment/commands");
            Files.createDirectories(skillDir);
            Files.writeString(skillDir.resolve("opsx-explore.md"),
                    "Augment explore instructions.");

            String instructions = service.loadSkillInstructions();

            assertEquals("Augment explore instructions.", instructions);
        }

        @Test
        void fallsBackToDefault_whenNoSkillFilesExist() {
            when(project.getBasePath()).thenReturn(tempDir.toString());

            String instructions = service.loadSkillInstructions();

            assertEquals(ExplorePromptService.DEFAULT_EXPLORE_PROMPT, instructions);
        }

        @Test
        void fallsBackToDefault_whenBasePathIsNull() {
            when(project.getBasePath()).thenReturn(null);

            String instructions = service.loadSkillInstructions();

            assertEquals(ExplorePromptService.DEFAULT_EXPLORE_PROMPT, instructions);
        }

        @Test
        void stripsYamlFrontmatter() throws IOException {
            when(project.getBasePath()).thenReturn(tempDir.toString());

            Path skillDir = tempDir.resolve(".claude/commands/opsx");
            Files.createDirectories(skillDir);
            Files.writeString(skillDir.resolve("explore.md"),
                    "---\nname: Explore\ntags: [workflow]\n---\nThe actual content.");

            String instructions = service.loadSkillInstructions();

            assertEquals("The actual content.", instructions);
            assertFalse(instructions.contains("name:"));
            assertFalse(instructions.contains("tags:"));
        }
    }

    @Nested
    class PromptAssembly {

        @Test
        void includesThreeSections() {
            when(project.getBasePath()).thenReturn("/nonexistent");
            when(project.getService(ExploreContextService.class)).thenReturn(contextService);
            // The skill lookup asks for the machine-wide skills cache and the preferred tool; neither exists here.
            org.mockito.Mockito.lenient().when(project.getService(GlobalSkillsCache.class)).thenReturn(null);
            // With the built-in default, the cause of the missing explore workflow is read: no CLI here.
            org.mockito.Mockito.lenient().when(project.getService(CliDetectionService.class)).thenReturn(null);
            org.mockito.Mockito.lenient().when(project.getService(WorkflowProfileService.class)).thenReturn(null);
            org.mockito.Mockito.lenient().when(project.getService(com.johnnyblabs.openspec.settings.OpenSpecSettings.class))
                    .thenReturn(null);
            when(contextService.assembleContext()).thenReturn("# Project Context\n\nSome context.");

            String prompt = service.buildPrompt("How should we handle auth?");

            // Three sections separated by ---
            assertTrue(prompt.contains("---"));
            // Contains explore instructions (default since no skill file)
            assertTrue(prompt.contains("Enter explore mode"));
            // Contains project context
            assertTrue(prompt.contains("# Project Context"));
            assertTrue(prompt.contains("Some context."));
            // Contains topic
            assertTrue(prompt.contains("**Topic:** How should we handle auth?"));
        }

        @Test
        void blankTopicUsesDefaultText() {
            when(project.getBasePath()).thenReturn("/nonexistent");
            when(project.getService(ExploreContextService.class)).thenReturn(contextService);
            // The skill lookup asks for the machine-wide skills cache and the preferred tool; neither exists here.
            org.mockito.Mockito.lenient().when(project.getService(GlobalSkillsCache.class)).thenReturn(null);
            // With the built-in default, the cause of the missing explore workflow is read: no CLI here.
            org.mockito.Mockito.lenient().when(project.getService(CliDetectionService.class)).thenReturn(null);
            org.mockito.Mockito.lenient().when(project.getService(WorkflowProfileService.class)).thenReturn(null);
            org.mockito.Mockito.lenient().when(project.getService(com.johnnyblabs.openspec.settings.OpenSpecSettings.class))
                    .thenReturn(null);
            when(contextService.assembleContext()).thenReturn("context");

            String prompt = service.buildPrompt("");

            assertTrue(prompt.contains("**Topic:** Open exploration"));
        }

        @Test
        void nullTopicUsesDefaultText() {
            when(project.getBasePath()).thenReturn("/nonexistent");
            when(project.getService(ExploreContextService.class)).thenReturn(contextService);
            // The skill lookup asks for the machine-wide skills cache and the preferred tool; neither exists here.
            org.mockito.Mockito.lenient().when(project.getService(GlobalSkillsCache.class)).thenReturn(null);
            // With the built-in default, the cause of the missing explore workflow is read: no CLI here.
            org.mockito.Mockito.lenient().when(project.getService(CliDetectionService.class)).thenReturn(null);
            org.mockito.Mockito.lenient().when(project.getService(WorkflowProfileService.class)).thenReturn(null);
            org.mockito.Mockito.lenient().when(project.getService(com.johnnyblabs.openspec.settings.OpenSpecSettings.class))
                    .thenReturn(null);
            when(contextService.assembleContext()).thenReturn("context");

            String prompt = service.buildPrompt(null);

            assertTrue(prompt.contains("**Topic:** Open exploration"));
        }

        @Test
        void topicIsTrimmed() {
            when(project.getBasePath()).thenReturn("/nonexistent");
            when(project.getService(ExploreContextService.class)).thenReturn(contextService);
            // The skill lookup asks for the machine-wide skills cache and the preferred tool; neither exists here.
            org.mockito.Mockito.lenient().when(project.getService(GlobalSkillsCache.class)).thenReturn(null);
            // With the built-in default, the cause of the missing explore workflow is read: no CLI here.
            org.mockito.Mockito.lenient().when(project.getService(CliDetectionService.class)).thenReturn(null);
            org.mockito.Mockito.lenient().when(project.getService(WorkflowProfileService.class)).thenReturn(null);
            org.mockito.Mockito.lenient().when(project.getService(com.johnnyblabs.openspec.settings.OpenSpecSettings.class))
                    .thenReturn(null);
            when(contextService.assembleContext()).thenReturn("context");

            String prompt = service.buildPrompt("  auth system  ");

            assertTrue(prompt.contains("**Topic:** auth system"));
            assertFalse(prompt.contains("  auth system  "));
        }
    }

    @Nested
    class DefaultPromptContent {

        @Test
        void defaultPromptCoversKeyElements() {
            String prompt = ExplorePromptService.DEFAULT_EXPLORE_PROMPT;

            assertTrue(prompt.contains("explore mode"));
            assertTrue(prompt.contains("thinking, not implementing"));
            assertTrue(prompt.contains("Curious, not prescriptive"));
            assertTrue(prompt.contains("Guardrails"));
            assertTrue(prompt.contains("Don't implement"));
        }
    }
}

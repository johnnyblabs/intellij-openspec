package com.johnnyblabs.openspec.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The full apply prompt's sections for the CLI's apply inputs: present, empty, and not available. */
class ApplyPromptBuilderTest {

    @TempDir
    Path change;

    private String build(ApplyInputs inputs) throws Exception {
        return build(inputs, true);
    }

    private String build(ApplyInputs inputs, boolean cliDetected) throws Exception {
        Files.writeString(change.resolve("tasks.md"), "- [ ] 1.1 Do it\n");
        return ApplyPromptBuilder.build("demo", change.toString(), inputs, cliDetected);
    }

    @Test
    void theInputsArePresentedAsTheApplyWorkflowTreatsThem() throws Exception {
        String prompt = build(new ApplyInputs("Use tabs.\n", List.of("Run the linter.", "Run the linter.")));
        String context = ApplyPromptBuilder.CONTEXT_HEADING + "\n\n";
        assertTrue(prompt.contains(context), prompt);
        String contextSection = prompt.substring(prompt.indexOf(context), prompt.indexOf(ApplyPromptBuilder.GUIDANCE_HEADING));
        assertTrue(contextSection.contains("not evidence of task completion"), contextSection);
        assertTrue(contextSection.contains("an explicit user choice or a value OpenSpec controls, report the conflict and keep the controlling value"), contextSection);
        assertTrue(contextSection.contains("Don't copy this context into implementation files or planning artifacts "
                + "unless the user asks."), contextSection);
        assertTrue(contextSection.endsWith("asks.\n\nUse tabs.\n\n\n"), contextSection);
        String guidanceSection = prompt.substring(prompt.indexOf(ApplyPromptBuilder.GUIDANCE_HEADING), prompt.indexOf("## Tasks"));
        assertTrue(guidanceSection.contains("Read and consider every entry"), guidanceSection);
        assertTrue(guidanceSection.contains("say why when one doesn't apply or conflicts"), guidanceSection);
        assertTrue(guidanceSection.contains("not evidence of task completion"), guidanceSection);
        assertTrue(guidanceSection.contains("permit going past a blocked task"), guidanceSection);
        assertTrue(guidanceSection.endsWith("- Run the linter.\n- Run the linter.\n\n"), "no dedupe: " + guidanceSection);
        assertFalse(prompt.contains(ApplyPromptBuilder.LEFT_OUT), prompt);
    }

    @Test
    void onlyTheSectionTheClisAnswerHas() throws Exception {
        String contextOnly = build(new ApplyInputs("Use tabs.", List.of()));
        assertTrue(contextOnly.contains(ApplyPromptBuilder.CONTEXT_HEADING));
        assertFalse(contextOnly.contains(ApplyPromptBuilder.GUIDANCE_HEADING));
        String guidanceOnly = build(new ApplyInputs(null, List.of("Run the linter.")));
        assertFalse(guidanceOnly.contains(ApplyPromptBuilder.CONTEXT_HEADING));
        assertTrue(guidanceOnly.contains(ApplyPromptBuilder.GUIDANCE_HEADING));
    }

    @Test
    void anAnswerWithNeitherAddsNothing() throws Exception {
        String prompt = build(new ApplyInputs(null, List.of()));
        assertFalse(prompt.contains("## Project Context"), prompt);
        assertFalse(prompt.contains("## Operation Guidance"), prompt);
        assertFalse(prompt.contains(ApplyPromptBuilder.LEFT_OUT), "the CLI gave none: no note");
    }

    @Test
    void anAnswerItCantReadSaysHowToSeeWhy() throws Exception {
        String prompt = build(null, true);
        assertTrue(prompt.endsWith("\n\nThis prompt leaves out the project's context and apply guidance from OpenSpec: "
                + "its apply instructions for \"demo\" couldn't be read. Run `openspec instructions apply --change demo "
                + "--json` to see why."), prompt);
        assertFalse(prompt.contains("## Project Context"), prompt);
    }

    @Test
    void noCliSaysToInstallIt() throws Exception {
        String prompt = build(null, false);
        assertTrue(prompt.endsWith("\n\nThis prompt leaves out the project's context and apply guidance from OpenSpec: "
                + "OpenSpec isn't installed to give them. Install OpenSpec to include them."), prompt);
    }
}

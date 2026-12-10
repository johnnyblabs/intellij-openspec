package com.johnnyblabs.openspec.services;

import com.johnnyblabs.openspec.services.MissingWorkflow.Cause;
import com.johnnyblabs.openspec.services.MissingWorkflow.Notice;
import org.junit.jupiter.api.Test;

import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/** The cause of a missing workflow and the notice for each: the remedy that cause needs, and at most one button. */
class MissingWorkflowTest {

    private static final BooleanSupplier YES = () -> true;
    private static final BooleanSupplier NO = () -> false;
    private static final BooleanSupplier NOT_ASKED = () -> {
        throw new AssertionError("asked a question that doesn't decide the cause");
    };

    @Test
    void theCauseIsTheFirstThatHolds() {
        // Picking the tool that has it needs no CLI, so that comes first.
        assertEquals(Cause.OTHER_TOOL, MissingWorkflow.cause(false, true, NOT_ASKED, NOT_ASKED, NOT_ASKED));
        assertEquals(Cause.NO_CLI, MissingWorkflow.cause(false, false, NOT_ASKED, NOT_ASKED, NOT_ASKED));
        assertEquals(Cause.NO_PROFILE, MissingWorkflow.cause(true, false, NO, YES, NOT_ASKED));
        assertEquals(Cause.PROFILE_LACKS, MissingWorkflow.cause(true, false, YES, NOT_ASKED, NO));
        assertEquals(Cause.NOT_GENERATED, MissingWorkflow.cause(true, false, YES, NOT_ASKED, YES));
    }

    @Test
    void withNoSavedProfileMachineSkillsAreRestoredByUpdate() {
        // update's migration scans only the project's own tools; machine-wide skills get the default profile
        // (profile-migration/machine-unsaved), so Update adds the workflow there.
        assertEquals(Cause.NOT_GENERATED, MissingWorkflow.cause(true, false, NO, NO, YES));
        assertEquals(Cause.PROFILE_LACKS, MissingWorkflow.cause(true, false, NO, NO, NO));
    }

    @Test
    void anotherToolHavingItSaysToSetThisToolUp() {
        Notice n = MissingWorkflow.message("Apply", "apply", Cause.OTHER_TOOL, "Cursor");
        assertTrue(n.text().startsWith("Apply needs the apply workflow, which Cursor isn't set up with."), n.text());
        assertTrue(n.text().contains("Manage AI Tools…, or pick a tool that has it"), n.text());
        assertEquals("Manage AI Tools…", n.actionText());
        assertEquals("OpenSpec.ManageTools", n.actionId());
    }

    @Test
    void noSavedProfileSaysToChooseWorkflowsFirstAndOffersNoUpdate() {
        Notice n = MissingWorkflow.message("Apply", "apply", Cause.NO_PROFILE, "Claude Code");
        // Update alone would save a profile of what's installed, without apply (profile-migration/unsaved).
        assertTrue(n.text().contains("No OpenSpec profile is saved, so Update OpenSpec… alone would save one without apply."), n.text());
        assertTrue(n.text().contains("Choose your workflows first in Settings → Tools → OpenSpec → Config Profile"), n.text());
        assertEquals("settings", n.actionId(), "Settings, not Update: Update alone would lock the gap in");
        assertEquals("Open Settings", n.actionText());
    }

    @Test
    void aProfileThatLeavesItOutSaysToAddItThenUpdate() {
        Notice n = MissingWorkflow.message("Explore", "explore", Cause.PROFILE_LACKS, null);
        assertEquals("Explore needs your AI tool's explore workflow, which your OpenSpec profile leaves out. Add it in "
                + "Settings → Tools → OpenSpec → Config Profile, then update.", n.text());
        assertEquals("settings", n.actionId(), "the profile changes first; Update alone adds nothing");
        assertEquals("Open Settings", n.actionText());
    }

    @Test
    void aProfileThatHasItSaysUpdateAddsIt() {
        Notice n = MissingWorkflow.message("Apply", "apply", Cause.NOT_GENERATED, null);
        assertTrue(n.text().contains("doesn't have yet. Update OpenSpec… adds it"), n.text());
        assertEquals("OpenSpec.Update", n.actionId());
    }

    @Test
    void withoutACliItSaysTheCliIsNeededAndOffersNoUpdate() {
        Notice n = MissingWorkflow.message("Apply", "apply", Cause.NO_CLI, "Claude Code");
        assertTrue(n.text().endsWith("Adding it needs the OpenSpec CLI."), n.text());
        assertFalse(n.text().contains("Update OpenSpec"), n.text());
        assertNull(n.actionId());
    }

    @Test
    void anUnnamedToolIsCalledTheSelectedTool() {
        assertTrue(MissingWorkflow.message("Apply", "apply", Cause.OTHER_TOOL, " ").text()
                .contains("which the selected tool isn't set up with"));
    }
}

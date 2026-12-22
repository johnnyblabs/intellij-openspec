package com.johnnyblabs.openspec.toolwindow;

import javax.swing.*;
import java.util.Set;

/**
 * The panel's Verify is the plugin's readiness check, so on the core profile, which leaves out the verify workflow,
 * it is still enabled for a change whose artifacts are complete, and its tooltip says what it checks.
 */
public class VerifyIconButtonTest extends ContinueIconButtonTestBase {

    @Override
    String statusFixture() {
        return "1.7.0/status-complete.json";
    }

    public void testOnTheCoreProfileVerifyRunsAndSaysItIsTheReadinessCheck() {
        workflowPanel.setProfileStateForTest(false, Set.of());
        JButton verify = workflowPanel.verifyIconButtonForTest();

        assertTrue("every artifact is complete", verify.isEnabled());
        assertEquals(WorkflowActionPanel.verifyTooltip(CHANGE, true), verify.getToolTipText());
        assertTrue(verify.getToolTipText(), verify.getToolTipText().contains("readiness check"));
    }
}

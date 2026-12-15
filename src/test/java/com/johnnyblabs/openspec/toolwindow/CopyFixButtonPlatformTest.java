package com.johnnyblabs.openspec.toolwindow;

import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.johnnyblabs.openspec.root.RootResolution;

import java.awt.datatransfer.DataFlavor;

/** The Getting Started card's Copy Fix: the CLI's fix, word for word, only for a problem the CLI gives a recovery. */
public class CopyFixButtonPlatformTest extends BasePlatformTestCase {

    private static final String FIX = "Create a new, separate checkout of the demo repository for this directory."
            + " If you cannot create it, stop and tell the user.";

    public void testAnAgentRecoveryCopiesTheCliFixVerbatim() throws Exception {
        RootResolution.Problem unbound = new RootResolution.Problem("store_checkout_unbound",
                "This project needs its own checkout of 'demo'.", FIX, "demo", RootResolution.Problem.AGENT);

        var button = GettingStartedPanel.copyFixButton(unbound);

        assertNotNull(button);
        assertEquals("Copy Fix", button.getText());
        button.doClick();
        assertEquals(FIX, CopyPasteManager.getInstance().getContents(DataFlavor.stringFlavor));
    }

    public void testAUserRecoveryHasNoneAsItsFixTellsAnAgentToStop() {
        assertNull(GettingStartedPanel.copyFixButton(new RootResolution.Problem("store_checkout_binding_invalid",
                "This project's store checkout is unavailable: x.", "Stop and tell the user.", "demo",
                RootResolution.Problem.USER)));
    }

    public void testAProblemWithoutARecoveryHasNone() {
        assertNull(GettingStartedPanel.copyFixButton(new RootResolution.Problem("unknown_store", "Unknown store 'x'.",
                "Register it.", "x")));
    }
}

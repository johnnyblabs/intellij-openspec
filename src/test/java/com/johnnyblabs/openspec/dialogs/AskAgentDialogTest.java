package com.johnnyblabs.openspec.dialogs;

import com.intellij.openapi.util.Disposer;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;

/** The request field: OK only once something is typed, upstream's examples as the placeholder, the text trimmed. */
public class AskAgentDialogTest extends BasePlatformTestCase {

    public void testOkOnlyForARequestAndTheTextAsTyped() {
        AskAgentDialog dialog = new AskAgentDialog(getProject(), false);
        try {
            assertFalse("blank: nothing to send", dialog.okEnabledForTest());
            dialog.setRequestForTest("  where does add-auth stand?  ");
            assertTrue(dialog.okEnabledForTest());
            assertEquals("where does add-auth stand?", dialog.getRequest());
            dialog.setRequestForTest("   ");
            assertFalse(dialog.okEnabledForTest());
            assertTrue(AskAgentDialog.PLACEHOLDER.contains("where does add-auth stand?"));
            assertTrue(AskAgentDialog.PLACEHOLDER.contains("verify add-auth, then archive it"));
        } finally {
            Disposer.dispose(dialog.getDisposable());
        }
    }

    /** A router that saves a lasting rule without asking again: the dialog says so, beside what the router does. */
    public void testTheHintSaysARuleIsSavedWithoutAskingAgain() {
        AskAgentDialog dialog = new AskAgentDialog(getProject(), true);
        try {
            String shown = dialog.shownTextForTest();
            assertTrue(shown, shown.contains("asks when your request is unclear"));
            assertTrue(shown, shown.contains("If you ask for a lasting project rule, it saves it as project guidance in "
                    + "openspec/config.yaml without asking again"));
            assertTrue(shown, shown.contains("for a store, it asks first unless you said the rule is for the whole store"));
        } finally {
            Disposer.dispose(dialog.getDisposable());
        }
    }

    /** An older router asks before it edits the config: no mention of it, and no claim it asks when it isn't sure. */
    public void testAnOlderRouterGetsNoConfigLine() {
        AskAgentDialog dialog = new AskAgentDialog(getProject(), false);
        try {
            String shown = dialog.shownTextForTest();
            assertTrue(shown, shown.contains("asks when your request is unclear"));
            assertFalse(shown, shown.contains("config.yaml"));
            assertFalse(shown, shown.contains("isn't sure"));
        } finally {
            Disposer.dispose(dialog.getDisposable());
        }
    }
}

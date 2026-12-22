package com.johnnyblabs.openspec.dialogs;

import com.intellij.openapi.ui.ValidationInfo;
import com.intellij.openapi.util.Disposer;
import com.johnnyblabs.openspec.integration.OpenSpecIntegrationTestBase;
import com.johnnyblabs.openspec.services.CliDetectionService;
import com.johnnyblabs.openspec.services.CliDetectionTestSupport;
import com.johnnyblabs.openspec.toolwindow.WorkflowActionPanel;

/**
 * New Change and Propose (Direct API) refuse a name {@code openspec new change} refuses, in its words, on the field,
 * for the followed release: the detected CLI's, else the target's. The messages and the release split are the
 * {@code new-change-names} captures' ({@code ChangeNamesContractTest}).
 */
public class ChangeNameValidationTest extends OpenSpecIntegrationTestBase {

    private CliDetectionService detection() {
        return getProject().getService(CliDetectionService.class);
    }

    private ValidationInfo newChange(String name) {
        NewChangeDialog dialog = new NewChangeDialog(getProject());
        Disposer.register(getTestRootDisposable(), dialog.getDisposable());
        dialog.fillForTest(name);
        return dialog.validateForTest();
    }

    private ValidationInfo propose(boolean directApi, String description, String name) {
        ProposeChangeDialog dialog = new ProposeChangeDialog(getProject(), directApi, "Propose", "mode");
        Disposer.register(getTestRootDisposable(), dialog.getDisposable());
        dialog.fillForTest(description, name);
        return dialog.validateForTest();
    }

    public void testNewChangeShowsTheCliReasonOnTheNameField() {
        CliDetectionTestSupport.fakeUnavailable(detection());
        ValidationInfo info = newChange("Add Auth");
        assertNotNull(info);
        assertEquals("Change name must be lowercase (use kebab-case)", info.message);
        assertNotNull("on the field", info.component);
        assertEquals("Change name cannot contain consecutive hyphens", newChange("add--auth").message);
        assertNull(newChange("add-auth"));
        assertEquals("Change name is required", newChange("  ").message);
    }

    public void testALeadingDigitFollowsTheDetectedRelease() {
        CliDetectionTestSupport.fakeAvailable(detection(), "1.6.0");
        assertEquals("Change name must start with a letter", newChange("2fa-login").message);
        CliDetectionTestSupport.fakeAvailable(detection(), "1.7.0");
        assertNull(newChange("2fa-login"));
        CliDetectionTestSupport.fakeUnavailable(detection());
        assertNull("no CLI follows the target release, which accepts it", newChange("2fa-login"));
    }

    public void testProposeRefusesATypedNameWithDirectApi() {
        CliDetectionTestSupport.fakeUnavailable(detection());
        ValidationInfo info = propose(true, "Add CSV export.", "add_auth");
        assertNotNull(info);
        assertEquals("Change name cannot contain underscores (use hyphens instead)", info.message);
        assertNull(propose(true, "Add CSV export.", "add-export"));
    }

    public void testProposeQuotesARefusedDerivedName() {
        CliDetectionTestSupport.fakeAvailable(detection(), "1.6.0");
        String derived = WorkflowActionPanel.deriveKebabName("2FA for admins");
        assertEquals("2fa-for-admins", derived);
        ValidationInfo info = propose(true, "2FA for admins", "");
        assertNotNull(info);
        assertEquals("The name derived from your description, \"2fa-for-admins\", isn't valid: Change name must start "
                + "with a letter. Type a name.", info.message);
        CliDetectionTestSupport.fakeAvailable(detection(), "1.7.0");
        assertNull(propose(true, "2FA for admins", ""));
    }

    /** In handoff mode the agent names the change, so the dialog checks no name. */
    public void testProposeHandoffChecksNoName() {
        CliDetectionTestSupport.fakeUnavailable(detection());
        assertNull(propose(false, "Add CSV export.", "Add Auth"));
    }
}

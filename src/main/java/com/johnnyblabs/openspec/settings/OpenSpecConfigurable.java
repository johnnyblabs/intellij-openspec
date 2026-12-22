package com.johnnyblabs.openspec.settings;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.options.Configurable;
import com.intellij.openapi.options.ConfigurationException;
import com.intellij.openapi.project.Project;
import com.johnnyblabs.openspec.ai.AiConfigListener;
import com.johnnyblabs.openspec.ai.AiCredentialStore;
import com.johnnyblabs.openspec.ai.AiProvider;
import com.johnnyblabs.openspec.services.WorkflowProfileSwitchService;
import org.jetbrains.annotations.Nls;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;

public class OpenSpecConfigurable implements Configurable {

    private static final Logger LOG = Logger.getInstance(OpenSpecConfigurable.class);

    /**
     * Where a hint sends the user to set something on this page: the OpenSpec menu's Settings… action, which opens it
     * in one click. Hints that name a field on the page itself may still give the full Settings path.
     */
    public static final String MENU_ROUTE = "OpenSpec \u2192 Settings\u2026";

    private final Project project;
    private OpenSpecSettingsPanel panel;

    public OpenSpecConfigurable(Project project) {
        this.project = project;
    }

    @Nls(capitalization = Nls.Capitalization.Title)
    @Override
    public String getDisplayName() {
        return "OpenSpec";
    }

    @Override
    public @Nullable JComponent createComponent() {
        panel = new OpenSpecSettingsPanel(project);
        reset();
        return panel.getPanel();
    }

    @Override
    public boolean isModified() {
        if (panel == null) return false;
        // D6 Apply gate: while an orphan preset is selected, Apply stays disabled
        // regardless of other field changes. The user is forced to pick a non-orphan
        // value first — eliminates the silent no-op trap where clicking Apply with
        // orphan selected used to do nothing visible.
        if (panel.isWorkflowProfileOrphanSelected()) return false;
        OpenSpecSettings settings = OpenSpecSettings.getInstance(project);
        return !panel.getCliPath().equals(safe(settings.getCliPath()))
                || !panel.getProfile().equals(effectiveProfile(settings))
                || panel.isAutoRefresh() != settings.isAutoRefresh()
                || panel.getCliTimeout() != settings.getCliTimeoutSeconds()
                || !panel.getAiProvider().equals(safe(settings.getAiProvider(), "NONE"))
                || !panel.getAiModel().equals(safe(settings.getAiModel()))
                || !panel.getAiWorkspaceId().equals(settings.getAiWorkspaceId())
                || !panel.getAiOpenAiOrganization().equals(settings.getAiOpenAiOrganization())
                || !panel.getAiOpenAiProject().equals(settings.getAiOpenAiProject())
                || !panel.getDefaultSchema().equals(safe(settings.getDefaultSchema()))
                || isApiKeyModified();
    }

    /** The saved profile, or the one a background switch is moving to: Settings isn't modified while it runs. */
    private String effectiveProfile(OpenSpecSettings settings) {
        WorkflowProfileSwitchService switchService = project.getService(WorkflowProfileSwitchService.class);
        String inFlight = switchService == null ? null : switchService.profileInFlight();
        return inFlight != null ? inFlight : safe(settings.getProfile());
    }

    private boolean isApiKeyModified() {
        if (panel == null) return false;
        String key = panel.getApiKey();
        return key != null && !key.isBlank() && !key.equals("\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022");
    }

    @Override
    public void apply() throws ConfigurationException {
        if (panel == null) return;
        // Validate before any setter runs, so a rejected Apply leaves every setting untouched. The Workspace
        // ID is checked only when Claude is selected — it is hidden (and never sent) for other providers.
        if (AiProvider.fromString(panel.getAiProvider()) == AiProvider.CLAUDE) {
            String workspaceError = OpenSpecSettingsPanel.validateWorkspaceId(panel.getAiWorkspaceId());
            if (workspaceError != null) {
                throw new ConfigurationException(workspaceError, "Invalid Workspace ID");
            }
        }
        OpenSpecSettings settings = OpenSpecSettings.getInstance(project);

        // Handle profile change via CLI delegation
        String newProfile = panel.getProfile();
        String oldProfile = safe(settings.getProfile());
        // A switch to this profile already running (Apply, then OK) is not a second change.
        if (!newProfile.equals(oldProfile) && !newProfile.equals(effectiveProfile(settings))) {
            applyProfileChange(settings, newProfile, oldProfile);
        }

        settings.setCliPath(panel.getCliPath());
        settings.setAutoRefresh(panel.isAutoRefresh());
        settings.setCliTimeoutSeconds(panel.getCliTimeout());
        settings.setAiProvider(panel.getAiProvider());
        settings.setAiModel(panel.getAiModel());
        settings.setAiWorkspaceId(panel.getAiWorkspaceId());
        // Saved as entered: an unexpected OpenAI ID prefix only warns in the form.
        settings.setAiOpenAiOrganization(panel.getAiOpenAiOrganization());
        settings.setAiOpenAiProject(panel.getAiOpenAiProject());
        settings.setDefaultSchema(panel.getDefaultSchema());
        // Store API key securely via PasswordSafe. set() is blocking (@RequiresBackgroundThread) and
        // apply() runs on the EDT, so persist off the EDT; the has-key cache is updated inside storeApiKey.
        String apiKey = panel.getApiKey();
        AiProvider provider = AiProvider.fromString(panel.getAiProvider());
        if (apiKey != null && !apiKey.isBlank() && !apiKey.equals("\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022")) {
            AiCredentialStore.markHasApiKey(provider, true);
            ApplicationManager.getApplication().executeOnPooledThread(
                    () -> AiCredentialStore.storeApiKey(provider, apiKey));
        }

        // The AI config just changed: tell open tool-window surfaces so the Direct API delivery
        // option (and its model selector) appears/withdraws immediately, not only on the next
        // unrelated refresh. markHasApiKey above is synchronous, so isConfigured() is already current.
        project.getMessageBus().syncPublisher(AiConfigListener.TOPIC).aiConfigChanged();

        // D3 fallback refresh: a Settings apply is a likely moment for the user's CLI
        // state to have drifted from cached state (manual CLI switch in another terminal,
        // or a customize handshake the user closed before clicking "I'm done").
        scheduleProfileRefresh();
    }

    /**
     * Delegates profile switch to {@link WorkflowProfileSwitchService}. On CLI failure
     * reverts the panel to the previous value; on success refreshes the Config Profile
     * section and prompts the user to run {@code openspec update} (the OpenSpec
     * two-step profile change process).
     */
    private void applyProfileChange(OpenSpecSettings settings, String newProfile, String oldProfile) {
        WorkflowProfileSwitchService switchService = project.getService(WorkflowProfileSwitchService.class);
        if (switchService == null) {
            LOG.warn("WorkflowProfileSwitchService unavailable; falling back to local persist");
            settings.setProfile(newProfile);
            return;
        }
        // The CLI can take seconds, so the switch runs off the EDT; the result comes back while Settings is open.
        switchService.switchProfileInBackground(newProfile, result -> onProfileSwitched(switchService, newProfile, oldProfile, result));
    }

    /** The switch finished. EDT; the panel may be gone if Settings closed meanwhile. */
    private void onProfileSwitched(WorkflowProfileSwitchService switchService, String newProfile, String oldProfile,
                                   WorkflowProfileSwitchService.SwitchResult result) {
        OpenSpecSettingsPanel panel = this.panel;
        if (panel == null) {
            if (result.outcome() == WorkflowProfileSwitchService.Outcome.SWITCHED) {
                switchService.promptAndRunUpdateIfConfirmed(newProfile);
            }
            return;
        }
        switch (result.outcome()) {
            case SWITCHED -> {
                panel.refreshConfigProfileSection();
                switchService.promptAndRunUpdateIfConfirmed(newProfile);
            }
            case CLI_UNAVAILABLE -> panel.refreshConfigProfileSection();
            case CLI_FAILURE -> {
                panel.setProfile(oldProfile);
                if (result.error() != null) {
                    com.johnnyblabs.openspec.util.OpenSpecNotifier.warn(project, "Profile Switch",
                            "Failed to apply profile: " + result.error());
                }
            }
        }
    }

    @Override
    public void reset() {
        if (panel == null) return;
        OpenSpecSettings settings = OpenSpecSettings.getInstance(project);
        panel.setCliPath(settings.getCliPath());
        panel.setProfile(settings.getProfile());
        panel.setAutoRefresh(settings.isAutoRefresh());
        panel.setCliTimeout(settings.getCliTimeoutSeconds());
        panel.setAiProvider(settings.getAiProvider());
        panel.setAiModel(settings.getAiModel());
        panel.setAiWorkspaceId(settings.getAiWorkspaceId());
        panel.setAiOpenAiOrganization(settings.getAiOpenAiOrganization());
        panel.setAiOpenAiProject(settings.getAiOpenAiProject());
        panel.setDefaultSchema(settings.getDefaultSchema());

        // D3 fallback refresh: catches the case where the user customized via the CLI
        // (or terminal handshake), closed Settings without confirming, and reopens.
        scheduleProfileRefresh();
    }

    /**
     * D3 fallback refresh trigger: re-renders the Config Profile section from the CLI — catching the
     * case where the user customized via the CLI/terminal, closed Settings without confirming, and
     * reopens. Delegates to {@link OpenSpecSettingsPanel#refreshConfigProfileSection()}, which does the
     * CLI read (`config list --json`) on a pooled thread via {@code WorkflowProfileService} and
     * re-renders on the EDT. This method must NOT refresh the service itself: the panel already does,
     * and doing both ran the CLI command twice per Settings Apply/Reset.
     */
    private void scheduleProfileRefresh() {
        if (panel != null) {
            panel.refreshConfigProfileSection();
        }
    }

    @Override
    public void disposeUIResources() {
        panel = null;
    }

    private static String safe(@Nullable String value) {
        return value != null ? value : "";
    }

    private static String safe(@Nullable String value, String defaultValue) {
        return value != null ? value : defaultValue;
    }
}

## Why

An action whose workflow isn't in the OpenSpec profile is disabled with a "(custom)" suffix, and its tooltip says "Change in Settings → Tools → OpenSpec": a place to find, not something to click. The plugin already has a one-click route, OpenSpec → Settings… (also on the tool window toolbar), but the disabled action never points to it, and on the toolbar a disabled button shows no reason at all.

The workflow panel's Verify runs on every profile while the menu and toolbar Verify are disabled without the `verify` workflow. Both run the plugin's own readiness check (completeness, validation, spec sync); only the report's "Verify with <tool>…" handoff needs OpenSpec's verify skill. Neither surface says so, so the two look inconsistent.

## What Changes

- A profile-disabled action's reason names the Settings… action: on the core profile "Not in your OpenSpec profile: add it with Customize workflows… in OpenSpec → Settings… (your profile becomes custom)"; on the custom profile "Not in your custom profile: add it with Customize workflows… in OpenSpec → Settings…". The action stays disabled with its "(custom)" suffix, as IntelliJ shows unavailable actions; an enabled action that only explains itself would look runnable in Find Action and keymaps.
- On the tool window toolbar, a workflow action shows that reason as its tooltip.
- Every "open the OpenSpec settings" route (the notices' Open Settings button, the profile status bar widget) uses the Settings… action's opener.
- The workflow panel's Verify tooltip says it is the plugin's readiness check and runs on every profile; the menu Verify, when disabled by the profile, adds that the panel's Verify still runs it. The report's agent handoff stays as it is: offered only when the verify skill is installed.
- Apply and Archive stay off the tool window toolbar: they act on one change, and the workflow panel shows them beside that change's state; the toolbar holds starting points and project-wide actions. Recorded in the feature reference.

## Capabilities

### New Capabilities

### Modified Capabilities
- `profile-visibility`: a profile-disabled action names the Settings… action that enables it, including on the toolbar.
- `workflow`: the workflow panel's Verify says it is the plugin's readiness check.

## Impact

- `actions/OpenSpecBaseAction`, `actions/OpenSpecVerifyAction`, `actions/OpenSpecOpenSettingsAction`, `util/OpenSpecNotifier`, the profile status bar widget, `toolwindow/WorkflowActionPanel`.
- `docs/feature-reference.md`. Sync Specs is not profile-gated (it is the plugin's own merge), so it is unaffected.
- UI change: joins the v2.4.0 uiSmoke sitting.

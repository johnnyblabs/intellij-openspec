package com.johnnyblabs.openspec.dialogs;

import com.johnnyblabs.openspec.services.CliMachineEnvironment;

/** Test access to {@link ManageAiToolsDialog}'s package-private helpers from other packages. */
public final class ManageAiToolsDialogTestSupport {

    private ManageAiToolsDialogTestSupport() {
    }

    public static CliMachineEnvironment installEnvironment(String basePath) {
        return ManageAiToolsDialog.installEnvironment(basePath);
    }
}

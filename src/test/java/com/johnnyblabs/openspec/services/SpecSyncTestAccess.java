package com.johnnyblabs.openspec.services;

/** Test access to {@link SpecSyncService}'s CLI-merge seam from other packages. */
public final class SpecSyncTestAccess {
    private SpecSyncTestAccess() {
    }

    public static void setLauncher(SpecSyncService service, CliArchiveMerge.Launcher launcher) {
        service.setCliMergeLauncherForTest(launcher);
    }
}

package com.johnnyblabs.openspec.dialogs;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.VisibleForTesting;

/**
 * The question asked before archiving a change that has delta specs, merged into the main specs already or not (the
 * plugin can't tell). The workflow panel, the Archive menu and Verify all ask it, so the choices and their wording are
 * the same everywhere.
 */
public final class ArchiveSyncPrompt {

    private ArchiveSyncPrompt() {
    }

    /**
     * {@code TRUE} to archive and merge the delta specs, {@code FALSE} to archive without merging them, {@code null} to
     * archive nothing. A change with no delta specs has nothing to merge, so it is archived without asking. Must run on
     * the EDT.
     */
    @Nullable
    public static Boolean choose(@Nullable Project project, String changeName, boolean hasDeltaSpecs) {
        return choose(project, changeName, hasDeltaSpecs, java.util.List.of());
    }

    /** {@link #choose(Project, String, boolean)}, naming the specs a sync would delete ({@code retiring} capabilities). */
    @Nullable
    public static Boolean choose(@Nullable Project project, String changeName, boolean hasDeltaSpecs,
                                 java.util.List<String> retiring) {
        if (!hasDeltaSpecs) {
            return Boolean.TRUE;
        }
        int choice = asker.ask(project, message(changeName, retiring), TITLE,
                "Sync and Archive", "Archive Without Syncing", "Cancel");
        return fromChoice(choice);
    }

    /** Shows the three-option question and returns the {@link Messages} choice. */
    @FunctionalInterface
    @VisibleForTesting
    interface Asker {
        int ask(@Nullable Project project, String message, String title, String yes, String no, String cancel);
    }

    private static final Asker DIALOG = (project, message, title, yes, no, cancel) ->
            Messages.showYesNoCancelDialog(project, message, title, yes, no, cancel, Messages.getWarningIcon());

    private static Asker asker = DIALOG;

    /** Replaces the dialog in tests; {@code null} restores it. */
    @VisibleForTesting
    static void setAskerForTest(@Nullable Asker test) {
        asker = test == null ? DIALOG : test;
    }

    /** The dialog's title: the change has delta specs, synced already or not. */
    @VisibleForTesting
    static final String TITLE = "Archive With Delta Specs";

    @VisibleForTesting
    static String message(String changeName) {
        return message(changeName, java.util.List.of());
    }

    /** The prompt's text; when the sync retires capabilities, it names the spec files it deletes. */
    @VisibleForTesting
    static String message(String changeName, java.util.List<String> retiring) {
        String deletes = retiring.isEmpty() ? "" : "\n\nSync and Archive also deletes spec file(s): "
                + String.join(", ", retiring.stream().map(id -> "specs/" + id + "/spec.md").toList())
                + " (the change retires them). Restore a committed one with git checkout.";
        return "\"" + changeName + "\" has delta specs.\n\n"
                + "Sync and Archive merges them into the main specs, then archives the change.\n"
                + "Archive Without Syncing archives the change and leaves the main specs as they are. Choose it if "
                + "you have already merged these deltas, for example with Sync Specs."
                + deletes;
    }

    @VisibleForTesting
    static @Nullable Boolean fromChoice(int choice) {
        if (choice == Messages.YES) {
            return Boolean.TRUE;
        }
        if (choice == Messages.NO) {
            return Boolean.FALSE;
        }
        return null;
    }
}

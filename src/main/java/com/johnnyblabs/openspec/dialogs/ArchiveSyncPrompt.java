package com.johnnyblabs.openspec.dialogs;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.johnnyblabs.openspec.services.SyncAssessment;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.VisibleForTesting;

import java.util.List;

/**
 * The question asked before archiving a change that has delta specs. The workflow panel, the Archive menu and Verify
 * all ask it, so the choices and their wording are the same everywhere. It follows the change's sync state, as the
 * archive workflow does (2.3.0 {@code archive-change.js}, step 4): a change that needs syncing is asked whether to sync;
 * one with a sync-blocked capability can only be archived without syncing; one already synced is offered Archive Now
 * or Sync Anyway.
 */
public final class ArchiveSyncPrompt {

    private ArchiveSyncPrompt() {
    }

    /** At most this many blocked capabilities are named; a dialog doesn't scroll. */
    static final int MAX_BLOCKED = 5;

    /**
     * {@code TRUE} to archive and merge the delta specs, {@code FALSE} to archive without merging them, {@code null} to
     * archive nothing. A change with no delta specs has nothing to merge, so it is archived without asking. Must run on
     * the EDT.
     */
    @Nullable
    public static Boolean choose(@Nullable Project project, String changeName, boolean hasDeltaSpecs) {
        return choose(project, changeName, hasDeltaSpecs, SyncAssessment.NONE);
    }

    /** {@link #choose(Project, String, boolean)}, asking the question the change's sync {@code assessment} calls for. */
    @Nullable
    public static Boolean choose(@Nullable Project project, String changeName, boolean hasDeltaSpecs,
                                 SyncAssessment assessment) {
        if (!hasDeltaSpecs) {
            return Boolean.TRUE;
        }
        Question question = question(changeName, assessment);
        int choice = asker.ask(project, question.message(), question.title(), question.buttons().toArray(String[]::new),
                question.defaultButton());
        return question.answer(choice);
    }

    /** One variant of the question: its text, its buttons in order, the default one, and what each button means. */
    @VisibleForTesting
    record Question(String title, String message, List<String> buttons, int defaultButton, List<Boolean> answers) {
        /** The answer for the button at {@code choice}; closing the dialog ({@code -1}) archives nothing. */
        @Nullable Boolean answer(int choice) {
            return choice >= 0 && choice < answers.size() ? answers.get(choice) : null;
        }
    }

    /** Shows the question with its buttons and returns the chosen button's index, or {@code -1} when closed. */
    @FunctionalInterface
    @VisibleForTesting
    interface Asker {
        int ask(@Nullable Project project, String message, String title, String[] buttons, int defaultButton);
    }

    private static final Asker DIALOG = (project, message, title, buttons, defaultButton) ->
            Messages.showDialog(project, message, title, buttons, defaultButton, Messages.getWarningIcon());

    private static Asker asker = DIALOG;

    /** Replaces the dialog in tests; {@code null} restores it. */
    @VisibleForTesting
    static void setAskerForTest(@Nullable Asker test) {
        asker = test == null ? DIALOG : test;
    }

    /** The title when the change needs syncing. */
    @VisibleForTesting
    static final String TITLE = "Archive With Delta Specs";
    @VisibleForTesting
    static final String BLOCKED_TITLE = "Sync Blocked";
    @VisibleForTesting
    static final String SYNCED_TITLE = "Specs Already Synced";

    static final String SYNC_AND_ARCHIVE = "Sync and Archive";
    static final String ARCHIVE_WITHOUT_SYNCING = "Archive Without Syncing";
    static final String ARCHIVE_NOW = "Archive Now";
    static final String SYNC_ANYWAY = "Sync Anyway";
    static final String CANCEL = "Cancel";

    @VisibleForTesting
    static Question question(String changeName, SyncAssessment assessment) {
        return switch (assessment.state()) {
            case BLOCKED -> new Question(BLOCKED_TITLE, blockedMessage(changeName, assessment.blocked()),
                    // Cancel is the default: the only way on leaves the main specs unmerged.
                    List.of(ARCHIVE_WITHOUT_SYNCING, CANCEL), 1, java.util.Arrays.asList(Boolean.FALSE, null));
            case ALREADY_SYNCED -> new Question(SYNCED_TITLE, syncedMessage(changeName),
                    List.of(ARCHIVE_NOW, SYNC_ANYWAY, CANCEL), 0, java.util.Arrays.asList(Boolean.FALSE, Boolean.TRUE, null));
            case NEEDS_SYNC -> new Question(TITLE, assessment.refusals().isEmpty() ? message(changeName, assessment.retiring())
                    : refusedMessage(changeName, assessment.refusals().getFirst()),
                    List.of(SYNC_AND_ARCHIVE, ARCHIVE_WITHOUT_SYNCING, CANCEL), 0,
                    java.util.Arrays.asList(Boolean.TRUE, Boolean.FALSE, null));
        };
    }

    @VisibleForTesting
    static String message(String changeName) {
        return message(changeName, List.of());
    }

    /** The question when the change needs syncing; when the sync retires capabilities, it names the files it deletes. */
    @VisibleForTesting
    static String message(String changeName, List<String> retiring) {
        String deletes = retiring.isEmpty() ? "" : "\n\nSync and Archive also deletes spec file(s): "
                + String.join(", ", retiring.stream().map(id -> "specs/" + id + "/spec.md").toList())
                + " (the change retires them). Restore a committed one with git checkout.";
        return "\"" + changeName + "\" has delta specs that a sync would apply to the main specs.\n\n"
                + "Sync and Archive merges them into the main specs, then archives the change.\n"
                + "Archive Without Syncing archives the change and leaves the main specs as they are."
                + deletes;
    }

    /**
     * The question when OpenSpec would refuse the sync as the change stands (a conflict, or before 1.7 a delta already
     * in the main specs): its reason, and the way on when the deltas are merged already.
     */
    @VisibleForTesting
    static String refusedMessage(String changeName, String refusal) {
        return "\"" + changeName + "\" has delta specs, but OpenSpec would refuse to sync them as they stand:\n\n"
                + refusal + "\n\n"
                + "Sync and Archive tries the sync, and nothing is archived if OpenSpec refuses it.\n"
                + "Archive Without Syncing archives the change and leaves the main specs as they are. Choose it if you "
                + "have already merged these deltas, for example with Sync Specs.";
    }

    /** The question when a capability can't be synced: each one and why, then the only way on. */
    @VisibleForTesting
    static String blockedMessage(String changeName, List<SyncAssessment.Blocked> blocked) {
        StringBuilder text = new StringBuilder("Can't sync \"").append(changeName).append("\" into the main specs:\n");
        for (SyncAssessment.Blocked b : blocked.subList(0, Math.min(MAX_BLOCKED, blocked.size()))) {
            text.append("\n• ").append(b.capability()).append(": ").append(b.reason());
        }
        if (blocked.size() > MAX_BLOCKED) text.append("\nand ").append(blocked.size() - MAX_BLOCKED).append(" more");
        return text.append("\n\nArchive Without Syncing archives the change and leaves the main specs as they are. ")
                .append("To sync, fix the delta specs, then archive again.").toString();
    }

    /** The question when a sync would change no main spec. */
    @VisibleForTesting
    static String syncedMessage(String changeName) {
        return "\"" + changeName + "\" has delta specs, but a sync would change no main spec: there is nothing to apply.\n\n"
                + "Archive Now archives the change without syncing, with the same result.\n"
                + "Sync Anyway runs the sync, then archives the change.";
    }
}

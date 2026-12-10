package com.johnnyblabs.openspec.dialogs;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.ToIntFunction;

/** Test access to {@link ArchiveSyncPrompt}'s dialog from other packages. */
public final class ArchiveSyncPromptTestSupport {

    private ArchiveSyncPromptTestSupport() {
    }

    /** What the dialog was asked: its title, message and buttons in order. */
    public record Asked(String title, String message, List<String> buttons, int defaultButton) {
    }

    /**
     * Replaces the dialog: each question is recorded in {@code asked}, and {@code answer} picks the button index (or
     * {@code -1} to close it). {@code null} restores the dialog.
     */
    public static void answer(@Nullable List<Asked> asked, @Nullable ToIntFunction<Asked> answer) {
        if (answer == null) {
            ArchiveSyncPrompt.setAskerForTest(null);
            return;
        }
        ArchiveSyncPrompt.setAskerForTest((project, message, title, buttons, defaultButton) -> {
            Asked a = new Asked(title, message, List.of(buttons), defaultButton);
            if (asked != null) asked.add(a);
            return answer.applyAsInt(a);
        });
    }
}
